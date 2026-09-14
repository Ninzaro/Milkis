package `in`.saajhakhata.api.ledger

import com.fasterxml.jackson.databind.ObjectMapper
import `in`.saajhakhata.domain.id.UuidV7
import `in`.saajhakhata.persist.entity.IntentEntity
import `in`.saajhakhata.persist.entity.SkipWindowEntity
import `in`.saajhakhata.persist.repository.DebtorRepository
import `in`.saajhakhata.persist.repository.IntentRepository
import `in`.saajhakhata.persist.repository.ItemRepository
import `in`.saajhakhata.persist.repository.SkipWindowRepository
import `in`.saajhakhata.persist.repository.SyncEventRepository
import `in`.saajhakhata.persist.repository.TenantRepository
import `in`.saajhakhata.security.jwt.AuthenticatedUser
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import org.springframework.web.server.ResponseStatusException
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.util.UUID

@Service
class SkipIntentService(
    private val skipWindowRepository: SkipWindowRepository,
    private val intentRepository: IntentRepository,
    private val debtorRepository: DebtorRepository,
    private val itemRepository: ItemRepository,
    private val tenantRepository: TenantRepository,
    private val syncEventRepository: SyncEventRepository,
    private val objectMapper: ObjectMapper,
    @Autowired(required = false)
    private val transactionManager: PlatformTransactionManager? = null,
    private val clock: Clock = Clock.systemUTC()
) {
    private val txTemplate = transactionManager?.let { TransactionTemplate(it) }
    private val istZone = ZoneId.of("Asia/Kolkata")

    private fun <T> runInTx(block: () -> T): T {
        return txTemplate?.execute { block() } ?: block()
    }

    /**
     * Creates a skip/vacation window for a debtor (§10, §11).
     * Span <= 60 days; from_date >= today - 1; from_date <= to_date.
     */
    fun createSkipWindow(
        tenantId: UUID,
        user: AuthenticatedUser,
        userRole: String,
        boundDebtorId: UUID?,
        debtorId: UUID,
        request: CreateSkipRequest
    ): SkipResponse = runInTx {
        verifyDebtorAccess(tenantId, boundDebtorId, userRole, debtorId)

        val nowInstant = clock.instant()
        val todayIst = ZonedDateTime.ofInstant(nowInstant, istZone).toLocalDate()

        if (request.from_date < todayIst.minusDays(1)) {
            throw ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Skip from_date cannot be earlier than yesterday (${todayIst.minusDays(1)})"
            )
        }

        if (request.from_date > request.to_date) {
            throw ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "from_date (${request.from_date}) cannot be after to_date (${request.to_date})"
            )
        }

        val spanDays = ChronoUnit.DAYS.between(request.from_date, request.to_date)
        if (spanDays > 60) {
            throw ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Skip window span cannot exceed 60 days (got $spanDays days)"
            )
        }

        val skip = SkipWindowEntity(
            id = UuidV7.newId(),
            tenantId = tenantId,
            debtorId = debtorId,
            fromDate = request.from_date,
            toDate = request.to_date,
            note = request.note,
            createdBy = user.userId,
            createdAt = nowInstant,
            updatedAt = nowInstant
        )
        skipWindowRepository.save(skip)

        emitSyncEvent(tenantId, debtorId, "DEBTOR", "UPSERT_SKIP", skip.id, skip, nowInstant)

        SkipResponse(
            id = skip.id,
            tenant_id = skip.tenantId,
            debtor_id = skip.debtorId,
            from_date = skip.fromDate,
            to_date = skip.toDate,
            note = skip.note,
            created_by = skip.createdBy,
            created_at = skip.createdAt
        )
    }

    /**
     * Deletes a skip window. Emits DELETE_SKIP event.
     */
    fun deleteSkipWindow(
        tenantId: UUID,
        user: AuthenticatedUser,
        userRole: String,
        boundDebtorId: UUID?,
        skipId: UUID
    ): Unit = runInTx {
        val skip = skipWindowRepository.findByTenantIdAndId(tenantId, skipId)
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Skip window $skipId not found")

        verifyDebtorAccess(tenantId, boundDebtorId, userRole, skip.debtorId)

        val nowInstant = clock.instant()
        skipWindowRepository.delete(skip)

        emitSyncEvent(tenantId, skip.debtorId, "DEBTOR", "DELETE_SKIP", skip.id, mapOf("id" to skip.id), nowInstant)
    }

    /**
     * Lists active and future skip windows for a debtor.
     */
    fun getDebtorSkips(
        tenantId: UUID,
        user: AuthenticatedUser,
        userRole: String,
        boundDebtorId: UUID?,
        debtorId: UUID
    ): List<SkipResponse> {
        verifyDebtorAccess(tenantId, boundDebtorId, userRole, debtorId)

        return skipWindowRepository.findAllByTenantIdAndDebtorId(tenantId, debtorId).map {
            SkipResponse(
                id = it.id,
                tenant_id = it.tenantId,
                debtor_id = it.debtorId,
                from_date = it.fromDate,
                to_date = it.toDate,
                note = it.note,
                created_by = it.createdBy,
                created_at = it.createdAt
            )
        }
    }

    /**
     * Upserts an Intent for next round (§9, §10, §11).
     * Valid within [today, today + 14 days]. Last write wins for (debtor, item, date).
     */
    fun createIntent(
        tenantId: UUID,
        user: AuthenticatedUser,
        userRole: String,
        boundDebtorId: UUID?,
        debtorId: UUID,
        request: CreateIntentRequest
    ): IntentResponse = runInTx {
        verifyDebtorAccess(tenantId, boundDebtorId, userRole, debtorId)

        if (request.qty_milli < 0) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, "qty_milli must be non-negative, got ${request.qty_milli}")
        }

        // Validate item
        val item = itemRepository.findByTenantIdAndId(tenantId, request.item_id)
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Item ${request.item_id} not found")

        val nowInstant = clock.instant()
        val todayIst = ZonedDateTime.ofInstant(nowInstant, istZone).toLocalDate()

        if (request.service_date < todayIst || request.service_date > todayIst.plusDays(14)) {
            throw ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Intent service_date must be within [today, today+14] (allowed: $todayIst to ${todayIst.plusDays(14)})"
            )
        }

        val existing = intentRepository.findByTenantIdAndDebtorIdAndItemIdAndServiceDate(
            tenantId = tenantId,
            debtorId = debtorId,
            itemId = request.item_id,
            serviceDate = request.service_date
        )

        val intent = if (existing != null) {
            existing.copy(
                qtyMilli = request.qty_milli,
                source = "APP",
                updatedAt = nowInstant
            )
        } else {
            IntentEntity(
                id = UuidV7.newId(),
                tenantId = tenantId,
                debtorId = debtorId,
                itemId = request.item_id,
                serviceDate = request.service_date,
                qtyMilli = request.qty_milli,
                source = "APP",
                createdAt = nowInstant,
                updatedAt = nowInstant
            )
        }

        intentRepository.save(intent)
        emitSyncEvent(tenantId, debtorId, "DEBTOR", "UPSERT_INTENT", intent.id, intent, nowInstant)

        IntentResponse(
            id = intent.id,
            tenant_id = intent.tenantId,
            debtor_id = intent.debtorId,
            item_id = intent.itemId,
            service_date = intent.serviceDate,
            qty_milli = intent.qtyMilli,
            source = intent.source,
            created_at = intent.createdAt
        )
    }

    /**
     * Lists intents for a debtor.
     */
    fun getDebtorIntents(
        tenantId: UUID,
        user: AuthenticatedUser,
        userRole: String,
        boundDebtorId: UUID?,
        debtorId: UUID
    ): List<IntentResponse> {
        verifyDebtorAccess(tenantId, boundDebtorId, userRole, debtorId)

        return intentRepository.findAllByTenantIdAndDebtorId(tenantId, debtorId).map {
            IntentResponse(
                id = it.id,
                tenant_id = it.tenantId,
                debtor_id = it.debtorId,
                item_id = it.itemId,
                service_date = it.serviceDate,
                qty_milli = it.qtyMilli,
                source = it.source,
                created_at = it.createdAt
            )
        }
    }

    private fun verifyDebtorAccess(
        tenantId: UUID,
        boundDebtorId: UUID?,
        userRole: String,
        debtorId: UUID
    ) {
        val debtor = debtorRepository.findByTenantIdAndId(tenantId, debtorId)
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Debtor $debtorId not found")

        if (userRole == "HOUSEHOLD") {
            if (boundDebtorId == null || boundDebtorId != debtorId) {
                throw ResponseStatusException(HttpStatus.FORBIDDEN, "Cross-debtor operation forbidden")
            }
        }
    }

    private fun emitSyncEvent(
        tenantId: UUID,
        debtorId: UUID,
        visibility: String,
        op: String,
        rowPk: UUID,
        payloadObj: Any,
        createdAt: Instant
    ) {
        val rev = tenantRepository.incrementSyncRev(tenantId)
        val payloadJson = objectMapper.writeValueAsString(payloadObj)
        syncEventRepository.insertSyncEvent(
            tenantId = tenantId,
            rev = rev,
            debtorId = debtorId,
            visibility = visibility,
            op = op,
            rowPk = rowPk,
            payload = payloadJson,
            createdAt = createdAt
        )
    }
}

