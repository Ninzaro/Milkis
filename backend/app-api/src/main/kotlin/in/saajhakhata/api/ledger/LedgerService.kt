package `in`.saajhakhata.api.ledger

import com.fasterxml.jackson.databind.ObjectMapper
import `in`.saajhakhata.domain.id.UuidV7
import `in`.saajhakhata.domain.money.MoneyMath
import `in`.saajhakhata.persist.entity.IntentEntity
import `in`.saajhakhata.persist.entity.LedgerEntryEntity
import `in`.saajhakhata.persist.entity.SyncEventEntity
import `in`.saajhakhata.persist.repository.DebtorItemRepository
import `in`.saajhakhata.persist.repository.DebtorRepository
import `in`.saajhakhata.persist.repository.IntentRepository
import `in`.saajhakhata.persist.repository.ItemRepository
import `in`.saajhakhata.persist.repository.LedgerEntryRepository
import `in`.saajhakhata.persist.repository.PaymentRepository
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
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.UUID
import kotlin.math.abs

@Service
class LedgerService(
    private val ledgerEntryRepository: LedgerEntryRepository,
    private val paymentRepository: PaymentRepository,
    private val tenantRepository: TenantRepository,
    private val syncEventRepository: SyncEventRepository,
    private val debtorRepository: DebtorRepository,
    private val itemRepository: ItemRepository,
    private val debtorItemRepository: DebtorItemRepository,
    private val intentRepository: IntentRepository,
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
     * Confirms a delivery actual (§9).
     * - Bare confirm: sets confirm_state = 'CONFIRMED', confirmed_via = 'TAP'.
     * - Quantity-bearing confirm:
     *   - If |parsed_qty_milli - entry.qty_milli| <= 1: confirms that entry.
     *   - If > 1: writes Intent for next round; confirm_state unchanged. Never dispute on qty mismatch.
     */
    fun confirmEntry(
        tenantId: UUID,
        user: AuthenticatedUser,
        userRole: String,
        boundDebtorId: UUID?,
        entryId: UUID,
        request: ConfirmEntryRequest
    ): ConfirmEntryResponse = runInTx {
        val entry = ledgerEntryRepository.findByTenantIdAndId(tenantId, entryId)
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Entry $entryId not found")

        // Household callers may only confirm their own entries
        if (userRole == "HOUSEHOLD") {
            if (boundDebtorId == null || boundDebtorId != entry.debtorId) {
                throw ResponseStatusException(HttpStatus.FORBIDDEN, "Cross-debtor entry confirmation forbidden")
            }
        }

        // Idempotent return if already confirmed
        if (entry.confirmState == "CONFIRMED" || entry.confirmState == "AUTO_CONFIRMED") {
            return@runInTx ConfirmEntryResponse(
                entry_id = entry.id,
                confirm_state = entry.confirmState,
                confirmed = true
            )
        }

        if (entry.confirmState != "PENDING_CONFIRM") {
            throw ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Entry is in state ${entry.confirmState} and cannot be confirmed"
            )
        }

        val nowInstant = clock.instant()

        // Quantity-bearing check (§9)
        if (request.qty_milli != null) {
            val delta = abs(request.qty_milli - entry.qtyMilli)
            if (delta <= 1L) {
                // Exact match within 1 milli-unit tolerance confirms the line
                val confirmed = entry.copy(
                    confirmState = "CONFIRMED",
                    confirmedVia = "TAP",
                    updatedAt = nowInstant
                )
                ledgerEntryRepository.save(confirmed)
                emitSyncEvent(tenantId, entry.debtorId, "DEBTOR", "CONFIRM_ENTRY", entry.id, confirmed, nowInstant)

                return@runInTx ConfirmEntryResponse(
                    entry_id = entry.id,
                    confirm_state = "CONFIRMED",
                    confirmed = true
                )
            } else {
                // Mismatch writes Intent for next round; confirm_state remains PENDING_CONFIRM (§9)
                val nextDate = entry.serviceDate.plusDays(1)
                val intent = IntentEntity(
                    id = UuidV7.newId(),
                    tenantId = tenantId,
                    debtorId = entry.debtorId,
                    itemId = entry.itemId,
                    serviceDate = nextDate,
                    qtyMilli = request.qty_milli,
                    source = "APP",
                    createdAt = nowInstant,
                    updatedAt = nowInstant
                )
                intentRepository.save(intent)
                emitSyncEvent(tenantId, entry.debtorId, "DEBTOR", "UPSERT_INTENT", intent.id, intent, nowInstant)

                return@runInTx ConfirmEntryResponse(
                    entry_id = entry.id,
                    confirm_state = entry.confirmState,
                    confirmed = false,
                    intent_created = true
                )
            }
        }

        // Bare confirm
        val confirmed = entry.copy(
            confirmState = "CONFIRMED",
            confirmedVia = "TAP",
            updatedAt = nowInstant
        )
        ledgerEntryRepository.save(confirmed)
        emitSyncEvent(tenantId, entry.debtorId, "DEBTOR", "CONFIRM_ENTRY", entry.id, confirmed, nowInstant)

        ConfirmEntryResponse(
            entry_id = entry.id,
            confirm_state = "CONFIRMED",
            confirmed = true
        )
    }

    /**
     * Disputes a delivery actual (§9).
     * Allowed iff dispute_count == 0 and now <= dispute_until.
     */
    fun disputeEntry(
        tenantId: UUID,
        user: AuthenticatedUser,
        userRole: String,
        boundDebtorId: UUID?,
        entryId: UUID,
        request: DisputeEntryRequest
    ): DisputeEntryResponse = runInTx {
        val entry = ledgerEntryRepository.findByTenantIdAndId(tenantId, entryId)
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Entry $entryId not found")

        if (userRole == "HOUSEHOLD") {
            if (boundDebtorId == null || boundDebtorId != entry.debtorId) {
                throw ResponseStatusException(HttpStatus.FORBIDDEN, "Cross-debtor entry dispute forbidden")
            }
        }

        if (entry.confirmState == "DISPUTED") {
            return@runInTx DisputeEntryResponse(
                entry_id = entry.id,
                confirm_state = "DISPUTED",
                dispute_count = entry.disputeCount
            )
        }

        if (entry.confirmState !in listOf("PENDING_CONFIRM", "CONFIRMED", "AUTO_CONFIRMED")) {
            throw ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Entry is in state ${entry.confirmState} and cannot be disputed"
            )
        }

        val nowInstant = clock.instant()
        if (nowInstant.isAfter(entry.disputeUntil)) {
            throw ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Dispute window expired on ${entry.disputeUntil}"
            )
        }

        if (entry.disputeCount > 0) {
            throw ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Entry has already been disputed once and cannot be re-disputed"
            )
        }

        val disputed = entry.copy(
            confirmState = "DISPUTED",
            disputeCount = entry.disputeCount + 1,
            updatedAt = nowInstant
        )
        ledgerEntryRepository.save(disputed)
        emitSyncEvent(tenantId, entry.debtorId, "DEBTOR", "DISPUTE_ENTRY", entry.id, disputed, nowInstant)

        DisputeEntryResponse(
            entry_id = entry.id,
            confirm_state = "DISPUTED",
            dispute_count = disputed.disputeCount
        )
    }

    /**
     * Resolves a disputed entry (§9, §22).
     * Action:
     * - "accept": marks old row VOIDED (excluded from local and server balance).
     * - "reject": marks CONFIRMED with confirmed_via = 'VENDOR_REJECT' and forbids re-dispute.
     * Owner only.
     */
    fun resolveDispute(
        tenantId: UUID,
        user: AuthenticatedUser,
        userRole: String,
        entryId: UUID,
        request: ResolveDisputeRequest
    ): ResolveDisputeResponse = runInTx {
        if (userRole != "OWNER") {
            throw ResponseStatusException(HttpStatus.FORBIDDEN, "Only owners can resolve entry disputes")
        }

        val entry = ledgerEntryRepository.findByTenantIdAndId(tenantId, entryId)
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Entry $entryId not found")

        if (entry.confirmState != "DISPUTED") {
            throw ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Entry is in state ${entry.confirmState} and cannot be resolved (must be DISPUTED)"
            )
        }

        val nowInstant = clock.instant()

        when (request.action.lowercase()) {
            "accept" -> {
                val voided = entry.copy(
                    confirmState = "VOIDED",
                    updatedAt = nowInstant
                )
                ledgerEntryRepository.save(voided)
                emitSyncEvent(tenantId, entry.debtorId, "DEBTOR", "VOID_ENTRY", entry.id, voided, nowInstant)

                ResolveDisputeResponse(
                    entry_id = entry.id,
                    confirm_state = "VOIDED"
                )
            }
            "reject" -> {
                val confirmed = entry.copy(
                    confirmState = "CONFIRMED",
                    confirmedVia = "VENDOR_REJECT",
                    updatedAt = nowInstant
                )
                ledgerEntryRepository.save(confirmed)
                emitSyncEvent(tenantId, entry.debtorId, "DEBTOR", "CONFIRM_ENTRY", entry.id, confirmed, nowInstant)

                ResolveDisputeResponse(
                    entry_id = entry.id,
                    confirm_state = "CONFIRMED",
                    confirmed_via = "VENDOR_REJECT"
                )
            }
            else -> throw ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Invalid resolve action '${request.action}'; must be 'accept' or 'reject'"
            )
        }
    }

    /**
     * Corrects a delivered line via single atomic mechanism (VOIDED old row + new row) (§9, §22).
     * Server snapshots rate from debtor_item (fallback item).
     * Owner only.
     */
    fun correctEntry(
        tenantId: UUID,
        user: AuthenticatedUser,
        userRole: String,
        entryId: UUID,
        request: CorrectEntryRequest
    ): CorrectEntryResponse = runInTx {
        if (userRole != "OWNER") {
            throw ResponseStatusException(HttpStatus.FORBIDDEN, "Only owners can perform entry corrections")
        }

        if (request.qty_milli < 0) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, "qty_milli must be non-negative, got ${request.qty_milli}")
        }

        val entry = ledgerEntryRepository.findByTenantIdAndId(tenantId, entryId)
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Entry $entryId not found")

        if (entry.confirmState in listOf("VOIDED", "SUPERSEDED")) {
            throw ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Cannot correct an entry that is already ${entry.confirmState}"
            )
        }

        val nowInstant = clock.instant()
        val nowIst = ZonedDateTime.ofInstant(nowInstant, istZone)

        // 1. Mark old row VOIDED
        val voided = entry.copy(
            confirmState = "VOIDED",
            updatedAt = nowInstant
        )
        ledgerEntryRepository.save(voided)
        emitSyncEvent(tenantId, entry.debtorId, "DEBTOR", "VOID_ENTRY", entry.id, voided, nowInstant)

        // 2. Determine rate from catalog
        val item = itemRepository.findByTenantIdAndId(tenantId, entry.itemId)
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Item ${entry.itemId} not found")
        val debtorItem = debtorItemRepository.findByTenantIdAndDebtorIdAndItemId(tenantId, entry.debtorId, entry.itemId)
        val ratePaise = debtorItem?.ratePaise ?: item.defaultRatePaise
        val amountPaise = MoneyMath.amountPaise(request.qty_milli, ratePaise, item.maxQtyMilli)

        // 3. Calculate auto_confirm_at and dispute_until using K8 rule
        val (autoConfirmAt, disputeUntil) = computeAutoConfirmAndDisputeUntil(entry.serviceDate, nowIst)

        val newEntry = LedgerEntryEntity(
            id = UuidV7.newId(),
            tenantId = tenantId,
            debtorId = entry.debtorId,
            itemId = entry.itemId,
            serviceDate = entry.serviceDate,
            qtyMilli = request.qty_milli,
            ratePaise = ratePaise,
            amountPaise = amountPaise,
            confirmState = "PENDING_CONFIRM",
            autoConfirmAt = autoConfirmAt,
            disputeUntil = disputeUntil,
            confirmedVia = null,
            disputeCount = 0,
            supersedesId = entry.id,
            recorderUserId = user.userId,
            recorderRole = "OWNER",
            clientUuid = UuidV7.newId(),
            rowVersion = entry.rowVersion + 1,
            createdAt = nowInstant,
            updatedAt = nowInstant
        )
        ledgerEntryRepository.save(newEntry)
        emitSyncEvent(tenantId, entry.debtorId, "DEBTOR", "UPSERT_ENTRY", newEntry.id, newEntry, nowInstant)

        CorrectEntryResponse(
            old_entry_id = entry.id,
            new_entry_id = newEntry.id,
            confirm_state = "PENDING_CONFIRM",
            qty_milli = newEntry.qtyMilli,
            rate_paise = newEntry.ratePaise,
            amount_paise = newEntry.amountPaise
        )
    }

    /**
     * Resolves OTHER_RECORDER_LIVE conflict (§22, line 1061).
     * - keep=mine: requires qty_milli (422 if missing or < 0). Sets live row SUPERSEDED, inserts owner actual.
     * - keep=theirs: ignores qty_milli; live helper/other row stays billed.
     * Owner only. Helpers get 403 Forbidden.
     */
    fun takeoverEntry(
        tenantId: UUID,
        user: AuthenticatedUser,
        userRole: String,
        entryId: UUID,
        request: TakeoverEntryRequest
    ): TakeoverEntryResponse = runInTx {
        if (userRole != "OWNER") {
            throw ResponseStatusException(HttpStatus.FORBIDDEN, "Only owners can resolve takeover conflicts")
        }

        val live = ledgerEntryRepository.findByTenantIdAndId(tenantId, entryId)
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Entry $entryId not found")

        if (live.confirmState != "PENDING_CONFIRM") {
            throw ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Entry is in state ${live.confirmState} and cannot be taken over"
            )
        }

        val nowInstant = clock.instant()

        when (request.keep.lowercase()) {
            "mine" -> {
                val qtyMilli = request.qty_milli
                if (qtyMilli == null || qtyMilli < 0) {
                    throw ResponseStatusException(
                        HttpStatus.UNPROCESSABLE_ENTITY,
                        "qty_milli is required and must be non-negative when keep=mine"
                    )
                }

                // 1. Mark live row SUPERSEDED
                val superseded = live.copy(
                    confirmState = "SUPERSEDED",
                    updatedAt = nowInstant
                )
                ledgerEntryRepository.save(superseded)
                emitSyncEvent(tenantId, live.debtorId, "DEBTOR", "SUPERSEDE_ENTRY", live.id, superseded, nowInstant)

                // 2. Snapshot rate from catalog
                val item = itemRepository.findByTenantIdAndId(tenantId, live.itemId)
                    ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Item ${live.itemId} not found")
                val debtorItem = debtorItemRepository.findByTenantIdAndDebtorIdAndItemId(tenantId, live.debtorId, live.itemId)
                val ratePaise = debtorItem?.ratePaise ?: item.defaultRatePaise
                val amountPaise = MoneyMath.amountPaise(qtyMilli, ratePaise, item.maxQtyMilli)

                // 3. Write owner actual
                val ownerEntry = LedgerEntryEntity(
                    id = UuidV7.newId(),
                    tenantId = tenantId,
                    debtorId = live.debtorId,
                    itemId = live.itemId,
                    serviceDate = live.serviceDate,
                    qtyMilli = qtyMilli,
                    ratePaise = ratePaise,
                    amountPaise = amountPaise,
                    confirmState = "PENDING_CONFIRM",
                    autoConfirmAt = live.autoConfirmAt,
                    disputeUntil = live.disputeUntil,
                    confirmedVia = null,
                    disputeCount = 0,
                    supersedesId = live.id,
                    recorderUserId = user.userId,
                    recorderRole = "OWNER",
                    clientUuid = UuidV7.newId(),
                    rowVersion = live.rowVersion + 1,
                    createdAt = nowInstant,
                    updatedAt = nowInstant
                )
                ledgerEntryRepository.save(ownerEntry)
                emitSyncEvent(tenantId, live.debtorId, "DEBTOR", "UPSERT_ENTRY", ownerEntry.id, ownerEntry, nowInstant)

                TakeoverEntryResponse(
                    entry_id = live.id,
                    keep = "mine",
                    live_entry_id = ownerEntry.id,
                    confirm_state = "PENDING_CONFIRM",
                    amount_paise = amountPaise
                )
            }
            "theirs" -> {
                // Live helper/other row remains billed and live
                TakeoverEntryResponse(
                    entry_id = live.id,
                    keep = "theirs",
                    live_entry_id = live.id,
                    confirm_state = live.confirmState,
                    amount_paise = live.amountPaise
                )
            }
            else -> throw ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Invalid keep option '${request.keep}'; must be 'mine' or 'theirs'"
            )
        }
    }

    /**
     * Voids any pending entry. Owner only.
     */
    fun voidPendingEntry(
        tenantId: UUID,
        user: AuthenticatedUser,
        userRole: String,
        entryId: UUID
    ): ResolveDisputeResponse = runInTx {
        if (userRole != "OWNER") {
            throw ResponseStatusException(HttpStatus.FORBIDDEN, "Only owners can void pending entries")
        }

        val entry = ledgerEntryRepository.findByTenantIdAndId(tenantId, entryId)
            ?: throw ResponseStatusException(HttpStatus.NOT_FOUND, "Entry $entryId not found")

        if (entry.confirmState != "PENDING_CONFIRM") {
            throw ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Entry is in state ${entry.confirmState} and cannot be voided directly"
            )
        }

        val nowInstant = clock.instant()
        val voided = entry.copy(
            confirmState = "VOIDED",
            updatedAt = nowInstant
        )
        ledgerEntryRepository.save(voided)
        emitSyncEvent(tenantId, entry.debtorId, "DEBTOR", "VOID_ENTRY", entry.id, voided, nowInstant)

        ResolveDisputeResponse(
            entry_id = entry.id,
            confirm_state = "VOIDED"
        )
    }

    /**
     * Retrieves ledger statement entries and live balance for a debtor.
     */
    fun getDebtorLedger(
        tenantId: UUID,
        user: AuthenticatedUser,
        userRole: String,
        boundDebtorId: UUID?,
        debtorId: UUID
    ): DebtorLedgerResponse {
        if (userRole == "HOUSEHOLD") {
            if (boundDebtorId == null || boundDebtorId != debtorId) {
                throw ResponseStatusException(HttpStatus.FORBIDDEN, "Cross-debtor ledger inspection forbidden")
            }
        }

        val entries = ledgerEntryRepository.findAllByTenantIdAndDebtorIdOrderByServiceDateDesc(tenantId, debtorId)

        val billedStates = setOf("PENDING_CONFIRM", "CONFIRMED", "AUTO_CONFIRMED", "DISPUTED", "LOCKED")
        val billedPaise = entries.filter { it.confirmState in billedStates }.sumOf { it.amountPaise }
        val paidPaise = paymentRepository.sumPostedByDebtor(tenantId, debtorId)
        val balancePaise = billedPaise - paidPaise

        val dtos = entries.map {
            LedgerEntryDto(
                id = it.id,
                debtor_id = it.debtorId,
                item_id = it.itemId,
                service_date = it.serviceDate,
                qty_milli = it.qtyMilli,
                rate_paise = it.ratePaise,
                amount_paise = it.amountPaise,
                confirm_state = it.confirmState,
                auto_confirm_at = it.autoConfirmAt,
                dispute_until = it.disputeUntil,
                confirmed_via = it.confirmedVia,
                dispute_count = it.disputeCount,
                supersedes_id = it.supersedesId,
                recorder_user_id = it.recorderUserId,
                recorder_role = it.recorderRole,
                row_version = it.rowVersion,
                created_at = it.createdAt
            )
        }

        return DebtorLedgerResponse(
            debtor_id = debtorId,
            balance_paise = balancePaise,
            entries = dtos
        )
    }

    private fun emitSyncEvent(
        tenantId: UUID,
        debtorId: UUID?,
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

    private fun computeAutoConfirmAndDisputeUntil(
        serviceDate: LocalDate,
        nowIst: ZonedDateTime
    ): Pair<Instant, Instant> {
        val standardAutoConfirm = serviceDate.plusDays(1).atTime(LocalTime.of(21, 0)).atZone(istZone).toInstant()
        val standardDisputeUntil = serviceDate.plusDays(7).atTime(LocalTime.of(21, 0)).atZone(istZone).toInstant()

        val autoConfirmAt = if (nowIst.toInstant().isAfter(standardAutoConfirm)) {
            nowIst.toInstant().plus(Duration.ofHours(24))
        } else {
            standardAutoConfirm
        }

        val disputeUntil = if (standardDisputeUntil.isAfter(autoConfirmAt)) {
            standardDisputeUntil
        } else {
            autoConfirmAt.plus(Duration.ofDays(6))
        }

        return Pair(autoConfirmAt, disputeUntil)
    }
}
