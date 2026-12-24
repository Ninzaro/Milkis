package `in`.saajhakhata.api.sync

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ArrayNode
import com.fasterxml.jackson.databind.node.ObjectNode
import `in`.saajhakhata.api.debtor.DebtorService
import `in`.saajhakhata.api.notify.SyncNotifier
import `in`.saajhakhata.domain.id.UuidV7
import `in`.saajhakhata.domain.money.MoneyMath
import `in`.saajhakhata.persist.entity.DebtorEntity
import `in`.saajhakhata.persist.entity.IntentEntity
import `in`.saajhakhata.persist.entity.LedgerEntryEntity
import `in`.saajhakhata.persist.entity.PaymentEntity
import `in`.saajhakhata.persist.entity.SkipWindowEntity
import `in`.saajhakhata.persist.repository.DebtorItemRepository
import `in`.saajhakhata.persist.repository.DebtorRepository
import `in`.saajhakhata.persist.repository.IntentRepository
import `in`.saajhakhata.persist.repository.ItemRepository
import `in`.saajhakhata.persist.repository.LedgerEntryRepository
import `in`.saajhakhata.persist.repository.MembershipRepository
import `in`.saajhakhata.persist.repository.MutationAckRepository
import `in`.saajhakhata.api.route.RouteService
import `in`.saajhakhata.persist.repository.PaymentRepository
import `in`.saajhakhata.persist.repository.SkipWindowRepository
import `in`.saajhakhata.persist.repository.SyncEventRepository
import `in`.saajhakhata.persist.repository.TenantRepository
import `in`.saajhakhata.security.guard.SecurityRuleException
import `in`.saajhakhata.security.jwt.AuthenticatedUser
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.stereotype.Service
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.security.MessageDigest
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.UUID

@Service
class SyncService(
    private val tenantRepository: TenantRepository,
    private val ledgerEntryRepository: LedgerEntryRepository,
    private val mutationAckRepository: MutationAckRepository,
    private val syncEventRepository: SyncEventRepository,
    private val debtorRepository: DebtorRepository,
    private val itemRepository: ItemRepository,
    private val debtorItemRepository: DebtorItemRepository,
    private val paymentRepository: PaymentRepository,
    private val membershipRepository: MembershipRepository,
    private val debtorService: DebtorService,
    private val syncNotifier: SyncNotifier,
    private val objectMapper: ObjectMapper,
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private val transactionManager: PlatformTransactionManager? = null,
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private val routeService: RouteService? = null,
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private val skipWindowRepository: SkipWindowRepository? = null,
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private val intentRepository: IntentRepository? = null,
    private val clock: Clock = Clock.systemUTC()
) {

    private val txTemplate = transactionManager?.let { TransactionTemplate(it) }
    private val istZone = ZoneId.of("Asia/Kolkata")

    fun pushMutations(
        tenantId: UUID,
        user: AuthenticatedUser,
        userRole: String,
        mutations: List<MutationDto>
    ): PushResponse {
        val nowInstant = clock.instant()
        val nowIst = ZonedDateTime.ofInstant(nowInstant, istZone)
        val todayIst = nowIst.toLocalDate()

        val results = mutations.map { mutation ->
            val result = processSingleMutation(tenantId, user, userRole, mutation, nowInstant, nowIst, todayIst)
            if (result.result == "APPLIED" || result.result == "DUPLICATE") {
                mutation.service_date?.let { routeService?.invalidateRouteCache(tenantId, it) }
            }
            result
        }

        syncNotifier.afterPush(tenantId, user, userRole, mutations, results)

        val tenant = tenantRepository.findById(tenantId).orElseThrow()

        return PushResponse(
            results = results,
            server_time = nowInstant,
            ist_today = todayIst,
            tenant_rev = tenant.syncRev
        )
    }

    private fun processSingleMutation(
        tenantId: UUID,
        user: AuthenticatedUser,
        userRole: String,
        mutation: MutationDto,
        nowInstant: Instant,
        nowIst: ZonedDateTime,
        todayIst: LocalDate
    ): MutationResult {
        val payloadHash = canonicalPayloadHash(mutation.payload)

        val executeBlock = {
            // 1. Insert or get from mutation_ack
            val initialAck = mutationAckRepository.upsertAckOnConflict(
                tenantId = tenantId,
                clientUuid = mutation.client_uuid,
                mutationType = mutation.mutation_type,
                serviceDate = mutation.service_date,
                payloadHash = payloadHash,
                result = "PENDING",
                serverId = null,
                createdAt = nowInstant
            )

            // 2. Check for hash mismatch
            if (initialAck.payloadHash != payloadHash) {
                MutationResult(
                    client_uuid = mutation.client_uuid,
                    result = "REJECTED",
                    error_code = "IDEMPOTENCY_PAYLOAD_MISMATCH",
                    message = "Payload differs from previously received mutation"
                )
            } else if (initialAck.serverId != null) {
                // 3. Check for committed duplicate
                MutationResult(
                    client_uuid = mutation.client_uuid,
                    result = "DUPLICATE",
                    server_id = initialAck.serverId
                )
            } else if (initialAck.result == "CONFLICT" || initialAck.result == "REJECTED") {
                // 4. Check for prior conflict/rejection
                MutationResult(
                    client_uuid = mutation.client_uuid,
                    result = initialAck.result,
                    server_id = initialAck.serverId,
                    error_code = initialAck.result
                )
            } else {
                // 5. Route to handler based on mutation_type
                when (mutation.mutation_type) {
                    "ENTRY_ACTUAL" -> processEntryActual(
                        tenantId, user, userRole, mutation, nowInstant, nowIst, todayIst
                    )
                    "ENTRY_CONFIRM" -> processEntryConfirm(
                        tenantId, user, userRole, mutation, nowInstant
                    )
                    "ENTRY_DISPUTE" -> processEntryDispute(
                        tenantId, user, userRole, mutation, nowInstant
                    )
                    "SKIP_UPSERT" -> processSkipUpsert(
                        tenantId, user, userRole, mutation, nowInstant
                    )
                    "INTENT_UPSERT" -> processIntentUpsert(
                        tenantId, user, userRole, mutation, nowInstant
                    )
                    "SKIP_DELETE" -> processSkipDelete(tenantId, user, userRole, mutation, nowInstant)
                    "INTENT_DELETE" -> processIntentDelete(tenantId, user, userRole, mutation, nowInstant)
                    "PAYMENT_CASH" -> processPaymentCash(
                        tenantId, user, userRole, mutation, nowInstant
                    )
                    "ENTRY_VOID" -> processEntryVoid(tenantId, user, userRole, mutation, nowInstant, todayIst)
                    "DEBTOR_CREATE" -> processDebtorCreate(tenantId, userRole, mutation)
                    "DEBTOR_DELETE" -> processDebtorDelete(tenantId, user, userRole, mutation)
                    else -> {
                        mutationAckRepository.updateResult(tenantId, mutation.client_uuid, "REJECTED")
                        MutationResult(
                            client_uuid = mutation.client_uuid,
                            result = "REJECTED",
                            error_code = "UNKNOWN_MUTATION_TYPE",
                            message = "Mutation type ${mutation.mutation_type} not supported"
                        )
                    }
                }
            }
        }

        // A failed mutation is rolled back and answered on its own, so it cannot hold up the rest of the batch.
        // Nothing is stored for it, so the phone may send it again, for example after a plan upgrade.
        return try {
            txTemplate?.execute { executeBlock() } ?: executeBlock()
        } catch (e: SecurityRuleException) {
            MutationResult(
                client_uuid = mutation.client_uuid, result = "REJECTED", error_code = e.errorCode, message = e.message
            )
        } catch (e: Exception) {
            if (generateSequence<Throwable>(e) { it.cause }.none { it is DataIntegrityViolationException }) throw e
            MutationResult(
                client_uuid = mutation.client_uuid,
                result = "REJECTED",
                error_code = "INVALID_DATA",
                message = "The change does not fit the database rules"
            )
        }
    }

    private fun reject(tenantId: UUID, mutation: MutationDto, errorCode: String, message: String): MutationResult {
        mutationAckRepository.updateResult(tenantId, mutation.client_uuid, "REJECTED")
        return MutationResult(
            client_uuid = mutation.client_uuid, result = "REJECTED", error_code = errorCode, message = message
        )
    }

    /** A household added while the phone was offline. The phone uses the mutation id as the household id. */
    private fun processDebtorCreate(tenantId: UUID, userRole: String, mutation: MutationDto): MutationResult {
        if (userRole != "OWNER") {
            return reject(tenantId, mutation, "FORBIDDEN", "Only OWNER can add a household")
        }
        val payload = try {
            objectMapper.treeToValue(mutation.payload, DebtorCreatePayload::class.java)
        } catch (e: Exception) {
            return reject(tenantId, mutation, "INVALID_PAYLOAD", "Failed to parse DebtorCreatePayload")
        }

        val debtor = debtorService.create(
            tenantId = tenantId,
            role = userRole,
            id = mutation.client_uuid,
            name = payload.name,
            phone = payload.phone,
            routeSeq = payload.route_seq,
            address = payload.address,
            notes = payload.notes
        )
        mutationAckRepository.updateResult(tenantId, mutation.client_uuid, "APPLIED", debtor.id)
        return MutationResult(client_uuid = mutation.client_uuid, result = "APPLIED", server_id = debtor.id)
    }

    /** Already gone counts as done, so a repeated delete is not an error. */
    private fun processDebtorDelete(
        tenantId: UUID,
        user: AuthenticatedUser,
        userRole: String,
        mutation: MutationDto
    ): MutationResult {
        if (userRole != "OWNER") {
            return reject(tenantId, mutation, "FORBIDDEN", "Only OWNER can delete a household")
        }
        val payload = try {
            objectMapper.treeToValue(mutation.payload, DebtorDeletePayload::class.java)
        } catch (e: Exception) {
            return reject(tenantId, mutation, "INVALID_PAYLOAD", "Failed to parse DebtorDeletePayload")
        }

        debtorService.delete(tenantId, payload.debtor_id, user.userId)
        mutationAckRepository.updateResult(tenantId, mutation.client_uuid, "APPLIED", payload.debtor_id)
        return MutationResult(client_uuid = mutation.client_uuid, result = "APPLIED", server_id = payload.debtor_id)
    }

    /** Cancels a delivery. A helper may cancel only their own, on the same day, before it is confirmed (§8). */
    private fun processEntryVoid(
        tenantId: UUID,
        user: AuthenticatedUser,
        userRole: String,
        mutation: MutationDto,
        nowInstant: Instant,
        todayIst: LocalDate
    ): MutationResult {
        val payload = try {
            objectMapper.treeToValue(mutation.payload, EntryVoidPayload::class.java)
        } catch (e: Exception) {
            return reject(tenantId, mutation, "INVALID_PAYLOAD", "Failed to parse EntryVoidPayload")
        }

        val entry = ledgerEntryRepository.findByTenantIdAndId(tenantId, payload.entry_id)
            ?: ledgerEntryRepository.findByTenantIdAndClientUuidAndServiceDate(tenantId, payload.entry_id, payload.service_date)
            ?: return reject(tenantId, mutation, "ENTRY_NOT_FOUND", "Entry ${payload.entry_id} not found")

        val allowed = userRole == "OWNER" || (
            userRole == "HELPER" && entry.recorderUserId == user.userId &&
                entry.confirmState == "PENDING_CONFIRM" && entry.serviceDate == todayIst
            )
        if (!allowed) {
            return reject(tenantId, mutation, "FORBIDDEN", "Not allowed to cancel this entry")
        }

        if (entry.confirmState !in setOf("VOIDED", "SUPERSEDED")) {
            val voided = entry.copy(confirmState = "VOIDED", rowVersion = entry.rowVersion + 1, updatedAt = nowInstant)
            ledgerEntryRepository.save(voided)
            val rev = tenantRepository.incrementSyncRev(tenantId)
            insertSyncEventSafe(tenantId, rev, entry.debtorId, "DEBTOR", "VOID_ENTRY", entry.id, voided, nowInstant)
        }

        mutationAckRepository.updateResult(tenantId, mutation.client_uuid, "APPLIED", entry.id)
        return MutationResult(
            client_uuid = mutation.client_uuid, result = "APPLIED", server_id = entry.id, confirm_state = "VOIDED"
        )
    }

    /** One order per household, item and day: a new quantity replaces the earlier one. */
    private fun saveIntent(
        tenantId: UUID,
        debtorId: UUID,
        itemId: UUID,
        serviceDate: LocalDate,
        qtyMilli: Long,
        now: Instant
    ): IntentEntity {
        val intent = intentRepository
            ?.findByTenantIdAndDebtorIdAndItemIdAndServiceDate(tenantId, debtorId, itemId, serviceDate)
            ?.copy(qtyMilli = qtyMilli, source = "APP", updatedAt = now)
            ?: IntentEntity(
                id = UuidV7.newId(),
                tenantId = tenantId,
                debtorId = debtorId,
                itemId = itemId,
                serviceDate = serviceDate,
                qtyMilli = qtyMilli,
                source = "APP",
                createdAt = now,
                updatedAt = now
            )
        intentRepository?.save(intent)
        val rev = tenantRepository.incrementSyncRev(tenantId)
        insertSyncEventSafe(tenantId, rev, debtorId, "DEBTOR", "UPSERT_INTENT", intent.id, intent, now)
        return intent
    }

    private fun processEntryActual(
        tenantId: UUID,
        user: AuthenticatedUser,
        userRole: String,
        mutation: MutationDto,
        nowInstant: Instant,
        nowIst: ZonedDateTime,
        todayIst: LocalDate
    ): MutationResult {
        val payload = try {
            objectMapper.treeToValue(mutation.payload, EntryActualPayload::class.java)
        } catch (e: Exception) {
            mutationAckRepository.updateResult(tenantId, mutation.client_uuid, "REJECTED")
            return MutationResult(
                client_uuid = mutation.client_uuid,
                result = "REJECTED",
                error_code = "INVALID_PAYLOAD",
                message = "Failed to parse EntryActualPayload: ${e.message}"
            )
        }

        // Service date validation
        if (payload.service_date > todayIst) {
            mutationAckRepository.updateResult(tenantId, mutation.client_uuid, "REJECTED")
            return MutationResult(
                client_uuid = mutation.client_uuid,
                result = "REJECTED",
                error_code = "FUTURE_SERVICE_DATE",
                message = "Cannot record actuals for future date"
            )
        }

        if (userRole == "HELPER") {
            val isYesterday = payload.service_date == todayIst.minusDays(1)
            val isToday = payload.service_date == todayIst
            if (!isToday && (!isYesterday || nowIst.hour >= 11)) {
                mutationAckRepository.updateResult(tenantId, mutation.client_uuid, "REJECTED")
                return MutationResult(
                    client_uuid = mutation.client_uuid,
                    result = "REJECTED",
                    error_code = "SERVICE_DATE_OUTSIDE_WINDOW",
                    message = "Helper can only record for today, or yesterday before 11:00 AM IST"
                )
            }
        } else if (userRole == "OWNER") {
            if (payload.service_date < todayIst.minusDays(31)) {
                mutationAckRepository.updateResult(tenantId, mutation.client_uuid, "REJECTED")
                return MutationResult(
                    client_uuid = mutation.client_uuid,
                    result = "REJECTED",
                    error_code = "SERVICE_DATE_OUTSIDE_WINDOW",
                    message = "Owner can only record backdated actuals within past 31 days"
                )
            }
        }

        // Validate debtor
        val debtor = debtorRepository.findByTenantIdAndId(tenantId, payload.debtor_id)
        if (debtor == null) {
            mutationAckRepository.updateResult(tenantId, mutation.client_uuid, "REJECTED")
            return MutationResult(
                client_uuid = mutation.client_uuid,
                result = "REJECTED",
                error_code = "DEBTOR_NOT_FOUND",
                message = "Debtor ${payload.debtor_id} does not exist in this tenant"
            )
        }

        // Validate item and determine rate
        val item = itemRepository.findByTenantIdAndId(tenantId, payload.item_id)
        if (item == null) {
            mutationAckRepository.updateResult(tenantId, mutation.client_uuid, "REJECTED")
            return MutationResult(
                client_uuid = mutation.client_uuid,
                result = "REJECTED",
                error_code = "ITEM_NOT_FOUND",
                message = "Item ${payload.item_id} does not exist in this tenant"
            )
        }

        val debtorItem = debtorItemRepository.findByTenantIdAndDebtorIdAndItemId(tenantId, payload.debtor_id, payload.item_id)
        val ratePaise = debtorItem?.ratePaise ?: item.defaultRatePaise
        val amountPaise = MoneyMath.amountPaise(payload.qty_milli, ratePaise)

        // Rate conflict checks
        if (payload.rate_paise != null && payload.rate_paise != ratePaise) {
            mutationAckRepository.updateResult(tenantId, mutation.client_uuid, "CONFLICT")
            return MutationResult(
                client_uuid = mutation.client_uuid,
                result = "CONFLICT",
                conflict_rule = "RATE_CHANGED",
                rate_paise = ratePaise,
                amount_paise = amountPaise,
                error_code = "RATE_CHANGED",
                message = "Rate changed; current server rate is ₹${ratePaise / 100.0}/unit"
            )
        }

        if (payload.amount_paise != null && payload.amount_paise != amountPaise) {
            mutationAckRepository.updateResult(tenantId, mutation.client_uuid, "CONFLICT")
            return MutationResult(
                client_uuid = mutation.client_uuid,
                result = "CONFLICT",
                conflict_rule = "RATE_CHANGED",
                rate_paise = ratePaise,
                amount_paise = amountPaise,
                error_code = "RATE_CHANGED",
                message = "Calculated amount does not match server rate"
            )
        }

        // Concurrency check for existing live entry
        val live = ledgerEntryRepository.findLiveForUpdate(tenantId, payload.debtor_id, payload.item_id, payload.service_date)
        if (live != null) {
            if (live.confirmState != "PENDING_CONFIRM") {
                mutationAckRepository.updateResult(tenantId, mutation.client_uuid, "CONFLICT")
                return MutationResult(
                    client_uuid = mutation.client_uuid,
                    result = "CONFLICT",
                    conflict_rule = "NEEDS_CORRECTION",
                    server_id = live.id,
                    message = "Live entry is in state ${live.confirmState} and cannot be overwritten without correction"
                )
            }

            if (live.recorderUserId != user.userId) {
                mutationAckRepository.updateResult(tenantId, mutation.client_uuid, "CONFLICT")
                return MutationResult(
                    client_uuid = mutation.client_uuid,
                    result = "CONFLICT",
                    conflict_rule = "OTHER_RECORDER_LIVE",
                    server_id = live.id,
                    message = "Another recorder already submitted an actual for this door/date"
                )
            }

            // Same-recorder LWW: supersede old entry, insert new entry
            val superseded = live.copy(
                confirmState = "SUPERSEDED",
                updatedAt = nowInstant
            )
            ledgerEntryRepository.save(superseded)

            val rev1 = tenantRepository.incrementSyncRev(tenantId)
            insertSyncEventSafe(
                tenantId = tenantId,
                rev = rev1,
                debtorId = payload.debtor_id,
                visibility = "DEBTOR",
                op = "SUPERSEDE_ENTRY",
                rowPk = superseded.id,
                payloadObj = mapOf(
                    "id" to superseded.id,
                    "confirm_state" to superseded.confirmState,
                    "superseded_by_client_uuid" to mutation.client_uuid
                ),
                createdAt = nowInstant
            )

            val autoConfirmAt = computeAutoConfirmAt(payload.service_date, nowInstant, istZone)
            val disputeUntil = computeDisputeUntil(payload.service_date, autoConfirmAt, istZone)

            val newEntry = LedgerEntryEntity(
                id = UuidV7.newId(),
                tenantId = tenantId,
                debtorId = payload.debtor_id,
                itemId = payload.item_id,
                serviceDate = payload.service_date,
                qtyMilli = payload.qty_milli,
                ratePaise = ratePaise,
                amountPaise = amountPaise,
                confirmState = "PENDING_CONFIRM",
                autoConfirmAt = autoConfirmAt,
                disputeUntil = disputeUntil,
                confirmedVia = null,
                disputeCount = 0,
                supersedesId = superseded.id,
                recorderUserId = user.userId,
                recorderRole = userRole,
                clientUuid = mutation.client_uuid,
                rowVersion = superseded.rowVersion + 1,
                createdAt = nowInstant,
                updatedAt = nowInstant
            )
            ledgerEntryRepository.save(newEntry)

            val rev2 = tenantRepository.incrementSyncRev(tenantId)
            insertSyncEventSafe(
                tenantId = tenantId,
                rev = rev2,
                debtorId = payload.debtor_id,
                visibility = "DEBTOR",
                op = "UPSERT_ENTRY",
                rowPk = newEntry.id,
                payloadObj = newEntry,
                createdAt = nowInstant
            )

            mutationAckRepository.updateResult(tenantId, mutation.client_uuid, "APPLIED", newEntry.id)

            return MutationResult(
                client_uuid = mutation.client_uuid,
                result = "APPLIED",
                server_id = newEntry.id,
                new_row_version = newEntry.rowVersion,
                superseded_id = superseded.id,
                ist_service_date = newEntry.serviceDate,
                confirm_state = newEntry.confirmState,
                amount_paise = newEntry.amountPaise,
                rate_paise = newEntry.ratePaise
            )
        }

        // New live entry
        val autoConfirmAt = computeAutoConfirmAt(payload.service_date, nowInstant, istZone)
        val disputeUntil = computeDisputeUntil(payload.service_date, autoConfirmAt, istZone)

        val newEntry = LedgerEntryEntity(
            id = UuidV7.newId(),
            tenantId = tenantId,
            debtorId = payload.debtor_id,
            itemId = payload.item_id,
            serviceDate = payload.service_date,
            qtyMilli = payload.qty_milli,
            ratePaise = ratePaise,
            amountPaise = amountPaise,
            confirmState = "PENDING_CONFIRM",
            autoConfirmAt = autoConfirmAt,
            disputeUntil = disputeUntil,
            confirmedVia = null,
            disputeCount = 0,
            supersedesId = null,
            recorderUserId = user.userId,
            recorderRole = userRole,
            clientUuid = mutation.client_uuid,
            rowVersion = 1,
            createdAt = nowInstant,
            updatedAt = nowInstant
        )
        ledgerEntryRepository.save(newEntry)

        val rev = tenantRepository.incrementSyncRev(tenantId)
        insertSyncEventSafe(
            tenantId = tenantId,
            rev = rev,
            debtorId = payload.debtor_id,
            visibility = "DEBTOR",
            op = "UPSERT_ENTRY",
            rowPk = newEntry.id,
            payloadObj = newEntry,
            createdAt = nowInstant
        )

        mutationAckRepository.updateResult(tenantId, mutation.client_uuid, "APPLIED", newEntry.id)

        return MutationResult(
            client_uuid = mutation.client_uuid,
            result = "APPLIED",
            server_id = newEntry.id,
            new_row_version = 1,
            ist_service_date = newEntry.serviceDate,
            confirm_state = newEntry.confirmState,
            amount_paise = newEntry.amountPaise,
            rate_paise = newEntry.ratePaise
        )
    }

    private fun processEntryConfirm(
        tenantId: UUID,
        user: AuthenticatedUser,
        userRole: String,
        mutation: MutationDto,
        nowInstant: Instant
    ): MutationResult {
        val payload = try {
            objectMapper.treeToValue(mutation.payload, EntryConfirmPayload::class.java)
        } catch (e: Exception) {
            mutationAckRepository.updateResult(tenantId, mutation.client_uuid, "REJECTED")
            return MutationResult(
                client_uuid = mutation.client_uuid,
                result = "REJECTED",
                error_code = "INVALID_PAYLOAD",
                message = "Failed to parse EntryConfirmPayload: ${e.message}"
            )
        }

        val entry = ledgerEntryRepository.findByTenantIdAndId(tenantId, payload.entry_id)
        if (entry == null) {
            mutationAckRepository.updateResult(tenantId, mutation.client_uuid, "REJECTED")
            return MutationResult(
                client_uuid = mutation.client_uuid,
                result = "REJECTED",
                error_code = "ENTRY_NOT_FOUND",
                message = "Entry ${payload.entry_id} not found"
            )
        }

        if (userRole == "HOUSEHOLD") {
            val userDebtorId = user.roles.firstOrNull { it.tenant_id == tenantId.toString() }?.debtor_id
            if (userDebtorId == null || userDebtorId != entry.debtorId.toString()) {
                mutationAckRepository.updateResult(tenantId, mutation.client_uuid, "REJECTED")
                return MutationResult(
                    client_uuid = mutation.client_uuid,
                    result = "REJECTED",
                    error_code = "FORBIDDEN",
                    message = "Cross-debtor entry confirmation forbidden"
                )
            }
        }

        if (entry.confirmState == "CONFIRMED" || entry.confirmState == "AUTO_CONFIRMED") {
            mutationAckRepository.updateResult(tenantId, mutation.client_uuid, "APPLIED", entry.id)
            return MutationResult(
                client_uuid = mutation.client_uuid,
                result = "APPLIED",
                server_id = entry.id,
                confirm_state = entry.confirmState
            )
        }

        if (entry.confirmState != "PENDING_CONFIRM") {
            mutationAckRepository.updateResult(tenantId, mutation.client_uuid, "CONFLICT")
            return MutationResult(
                client_uuid = mutation.client_uuid,
                result = "CONFLICT",
                error_code = "INVALID_STATE",
                message = "Entry is in state ${entry.confirmState} and cannot be confirmed"
            )
        }

        // Quantity-bearing check (§9)
        if (payload.qty_milli != null) {
            val delta = kotlin.math.abs(payload.qty_milli - entry.qtyMilli)
            if (delta > 1L) {
                saveIntent(
                    tenantId, entry.debtorId, entry.itemId, entry.serviceDate.plusDays(1), payload.qty_milli, nowInstant
                )
                mutationAckRepository.updateResult(tenantId, mutation.client_uuid, "APPLIED", entry.id)
                return MutationResult(
                    client_uuid = mutation.client_uuid,
                    result = "APPLIED",
                    server_id = entry.id,
                    confirm_state = entry.confirmState
                )
            }
        }

        val confirmed = entry.copy(
            confirmState = "CONFIRMED",
            confirmedVia = "TAP",
            updatedAt = nowInstant
        )
        ledgerEntryRepository.save(confirmed)

        val rev = tenantRepository.incrementSyncRev(tenantId)
        insertSyncEventSafe(tenantId, rev, entry.debtorId, "DEBTOR", "CONFIRM_ENTRY", entry.id, confirmed, nowInstant)

        mutationAckRepository.updateResult(tenantId, mutation.client_uuid, "APPLIED", entry.id)
        return MutationResult(
            client_uuid = mutation.client_uuid,
            result = "APPLIED",
            server_id = entry.id,
            confirm_state = "CONFIRMED"
        )
    }

    private fun processEntryDispute(
        tenantId: UUID,
        user: AuthenticatedUser,
        userRole: String,
        mutation: MutationDto,
        nowInstant: Instant
    ): MutationResult {
        val payload = try {
            objectMapper.treeToValue(mutation.payload, EntryDisputePayload::class.java)
        } catch (e: Exception) {
            mutationAckRepository.updateResult(tenantId, mutation.client_uuid, "REJECTED")
            return MutationResult(
                client_uuid = mutation.client_uuid,
                result = "REJECTED",
                error_code = "INVALID_PAYLOAD",
                message = "Failed to parse EntryDisputePayload: ${e.message}"
            )
        }

        val entry = ledgerEntryRepository.findByTenantIdAndId(tenantId, payload.entry_id)
        if (entry == null) {
            mutationAckRepository.updateResult(tenantId, mutation.client_uuid, "REJECTED")
            return MutationResult(
                client_uuid = mutation.client_uuid,
                result = "REJECTED",
                error_code = "ENTRY_NOT_FOUND",
                message = "Entry ${payload.entry_id} not found"
            )
        }

        if (userRole == "HOUSEHOLD") {
            val userDebtorId = user.roles.firstOrNull { it.tenant_id == tenantId.toString() }?.debtor_id
            if (userDebtorId == null || userDebtorId != entry.debtorId.toString()) {
                mutationAckRepository.updateResult(tenantId, mutation.client_uuid, "REJECTED")
                return MutationResult(
                    client_uuid = mutation.client_uuid,
                    result = "REJECTED",
                    error_code = "FORBIDDEN",
                    message = "Cross-debtor entry dispute forbidden"
                )
            }
        }

        if (entry.confirmState == "DISPUTED") {
            mutationAckRepository.updateResult(tenantId, mutation.client_uuid, "APPLIED", entry.id)
            return MutationResult(
                client_uuid = mutation.client_uuid,
                result = "APPLIED",
                server_id = entry.id,
                confirm_state = "DISPUTED"
            )
        }

        if (entry.confirmState !in listOf("PENDING_CONFIRM", "CONFIRMED", "AUTO_CONFIRMED")) {
            mutationAckRepository.updateResult(tenantId, mutation.client_uuid, "CONFLICT")
            return MutationResult(
                client_uuid = mutation.client_uuid,
                result = "CONFLICT",
                error_code = "INVALID_STATE",
                message = "Entry is in state ${entry.confirmState} and cannot be disputed"
            )
        }

        if (nowInstant.isAfter(entry.disputeUntil)) {
            mutationAckRepository.updateResult(tenantId, mutation.client_uuid, "REJECTED")
            return MutationResult(
                client_uuid = mutation.client_uuid,
                result = "REJECTED",
                error_code = "DISPUTE_WINDOW_EXPIRED",
                message = "Dispute window expired on ${entry.disputeUntil}"
            )
        }

        if (entry.disputeCount >= 1) {
            mutationAckRepository.updateResult(tenantId, mutation.client_uuid, "REJECTED")
            return MutationResult(
                client_uuid = mutation.client_uuid,
                result = "REJECTED",
                error_code = "ALREADY_DISPUTED",
                message = "Entry has already been disputed once and cannot be re-disputed"
            )
        }

        val disputed = entry.copy(
            confirmState = "DISPUTED",
            disputeCount = entry.disputeCount + 1,
            updatedAt = nowInstant
        )
        ledgerEntryRepository.save(disputed)

        val rev = tenantRepository.incrementSyncRev(tenantId)
        insertSyncEventSafe(tenantId, rev, entry.debtorId, "DEBTOR", "DISPUTE_ENTRY", entry.id, disputed, nowInstant)

        mutationAckRepository.updateResult(tenantId, mutation.client_uuid, "APPLIED", entry.id)
        return MutationResult(
            client_uuid = mutation.client_uuid,
            result = "APPLIED",
            server_id = entry.id,
            confirm_state = "DISPUTED"
        )
    }

    private fun processSkipUpsert(
        tenantId: UUID,
        user: AuthenticatedUser,
        userRole: String,
        mutation: MutationDto,
        nowInstant: Instant
    ): MutationResult {
        val payload = try {
            objectMapper.treeToValue(mutation.payload, SkipUpsertPayload::class.java)
        } catch (e: Exception) {
            mutationAckRepository.updateResult(tenantId, mutation.client_uuid, "REJECTED")
            return MutationResult(
                client_uuid = mutation.client_uuid,
                result = "REJECTED",
                error_code = "INVALID_PAYLOAD",
                message = "Failed to parse SkipUpsertPayload: ${e.message}"
            )
        }

        if (userRole == "HOUSEHOLD") {
            val userDebtorId = user.roles.firstOrNull { it.tenant_id == tenantId.toString() }?.debtor_id
            if (userDebtorId == null || userDebtorId != payload.debtor_id.toString()) {
                mutationAckRepository.updateResult(tenantId, mutation.client_uuid, "REJECTED")
                return MutationResult(
                    client_uuid = mutation.client_uuid,
                    result = "REJECTED",
                    error_code = "FORBIDDEN",
                    message = "Cross-debtor skip window creation forbidden"
                )
            }
        }

        if (debtorRepository.findByTenantIdAndId(tenantId, payload.debtor_id) == null) {
            return reject(tenantId, mutation, "DEBTOR_NOT_FOUND", "Debtor ${payload.debtor_id} does not exist in this tenant")
        }

        val skip = SkipWindowEntity(
            id = mutation.client_uuid, // the phone already shows it under this id
            tenantId = tenantId,
            debtorId = payload.debtor_id,
            fromDate = payload.from_date,
            toDate = payload.to_date,
            note = payload.note,
            createdBy = user.userId,
            createdAt = nowInstant,
            updatedAt = nowInstant
        )
        skipWindowRepository?.save(skip)

        val rev = tenantRepository.incrementSyncRev(tenantId)
        insertSyncEventSafe(tenantId, rev, payload.debtor_id, "DEBTOR", "UPSERT_SKIP", skip.id, skip, nowInstant)

        mutationAckRepository.updateResult(tenantId, mutation.client_uuid, "APPLIED", skip.id)
        return MutationResult(
            client_uuid = mutation.client_uuid,
            result = "APPLIED",
            server_id = skip.id
        )
    }

    private fun mayChangePlans(user: AuthenticatedUser, userRole: String, tenantId: UUID, debtorId: UUID): Boolean =
        userRole != "HOUSEHOLD" ||
            user.roles.firstOrNull { it.tenant_id == tenantId.toString() }?.debtor_id == debtorId.toString()

    /** Ends a holiday early. Deleting one that is already gone is fine. */
    private fun processSkipDelete(
        tenantId: UUID,
        user: AuthenticatedUser,
        userRole: String,
        mutation: MutationDto,
        nowInstant: Instant
    ): MutationResult {
        val payload = try {
            objectMapper.treeToValue(mutation.payload, SkipDeletePayload::class.java)
        } catch (e: Exception) {
            return reject(tenantId, mutation, "INVALID_PAYLOAD", "Failed to parse SkipDeletePayload")
        }
        val skip = skipWindowRepository?.findByTenantIdAndId(tenantId, payload.skip_id)
        if (!mayChangePlans(user, userRole, tenantId, skip?.debtorId ?: payload.debtor_id)) {
            return reject(tenantId, mutation, "FORBIDDEN", "Cross-debtor skip window deletion forbidden")
        }
        if (skip != null) {
            skipWindowRepository?.delete(skip)
            val rev = tenantRepository.incrementSyncRev(tenantId)
            insertSyncEventSafe(tenantId, rev, skip.debtorId, "DEBTOR", "DELETE_SKIP", skip.id, skip, nowInstant)
        }
        mutationAckRepository.updateResult(tenantId, mutation.client_uuid, "APPLIED", payload.skip_id)
        return MutationResult(client_uuid = mutation.client_uuid, result = "APPLIED", server_id = payload.skip_id)
    }

    /** Takes back what a home asked for on one day, so its usual quantity counts again. */
    private fun processIntentDelete(
        tenantId: UUID,
        user: AuthenticatedUser,
        userRole: String,
        mutation: MutationDto,
        nowInstant: Instant
    ): MutationResult {
        val payload = try {
            objectMapper.treeToValue(mutation.payload, IntentDeletePayload::class.java)
        } catch (e: Exception) {
            return reject(tenantId, mutation, "INVALID_PAYLOAD", "Failed to parse IntentDeletePayload")
        }
        if (!mayChangePlans(user, userRole, tenantId, payload.debtor_id)) {
            return reject(tenantId, mutation, "FORBIDDEN", "Cross-debtor intent deletion forbidden")
        }
        val intent = intentRepository?.findByTenantIdAndDebtorIdAndItemIdAndServiceDate(
            tenantId, payload.debtor_id, payload.item_id, payload.service_date
        )
        if (intent != null) {
            intentRepository?.delete(intent)
            val rev = tenantRepository.incrementSyncRev(tenantId)
            insertSyncEventSafe(tenantId, rev, intent.debtorId, "DEBTOR", "DELETE_INTENT", intent.id, intent, nowInstant)
        }
        val serverId = intent?.id ?: mutation.client_uuid
        mutationAckRepository.updateResult(tenantId, mutation.client_uuid, "APPLIED", serverId)
        return MutationResult(client_uuid = mutation.client_uuid, result = "APPLIED", server_id = serverId)
    }

    private fun processIntentUpsert(
        tenantId: UUID,
        user: AuthenticatedUser,
        userRole: String,
        mutation: MutationDto,
        nowInstant: Instant
    ): MutationResult {
        val payload = try {
            objectMapper.treeToValue(mutation.payload, IntentUpsertPayload::class.java)
        } catch (e: Exception) {
            mutationAckRepository.updateResult(tenantId, mutation.client_uuid, "REJECTED")
            return MutationResult(
                client_uuid = mutation.client_uuid,
                result = "REJECTED",
                error_code = "INVALID_PAYLOAD",
                message = "Failed to parse IntentUpsertPayload: ${e.message}"
            )
        }

        if (userRole == "HOUSEHOLD") {
            val userDebtorId = user.roles.firstOrNull { it.tenant_id == tenantId.toString() }?.debtor_id
            if (userDebtorId == null || userDebtorId != payload.debtor_id.toString()) {
                mutationAckRepository.updateResult(tenantId, mutation.client_uuid, "REJECTED")
                return MutationResult(
                    client_uuid = mutation.client_uuid,
                    result = "REJECTED",
                    error_code = "FORBIDDEN",
                    message = "Cross-debtor intent creation forbidden"
                )
            }
        }

        if (debtorRepository.findByTenantIdAndId(tenantId, payload.debtor_id) == null) {
            return reject(tenantId, mutation, "DEBTOR_NOT_FOUND", "Debtor ${payload.debtor_id} does not exist in this tenant")
        }
        if (itemRepository.findByTenantIdAndId(tenantId, payload.item_id) == null) {
            return reject(tenantId, mutation, "ITEM_NOT_FOUND", "Item ${payload.item_id} does not exist in this tenant")
        }

        val intent = saveIntent(
            tenantId, payload.debtor_id, payload.item_id, payload.service_date, payload.qty_milli, nowInstant
        )

        mutationAckRepository.updateResult(tenantId, mutation.client_uuid, "APPLIED", intent.id)
        return MutationResult(
            client_uuid = mutation.client_uuid,
            result = "APPLIED",
            server_id = intent.id
        )
    }

    fun pullEvents(
        tenantId: UUID,
        userRole: String,
        ownDebtorId: UUID?,
        sinceRev: Long,
        limit: Int = 500
    ): PullResponse {
        val boundedLimit = limit.coerceIn(1, 500)
        val events = if (userRole == "HOUSEHOLD") {
            val debtorId = ownDebtorId ?: return PullResponse(emptyList(), sinceRev, false)
            syncEventRepository.pullEventsForHousehold(tenantId, debtorId, sinceRev, boundedLimit)
        } else {
            syncEventRepository.pullEventsForTenant(tenantId, sinceRev, boundedLimit)
        }

        val dtoList = events.map { event ->
            SyncEventDto(
                rev = event.rev,
                debtor_id = event.debtorId,
                visibility = event.visibility,
                op = event.op,
                row_pk = event.rowPk,
                payload = if (event.op == "UPSERT_DEBTOR") {
                    debtorRepository.findByTenantIdAndId(tenantId, event.rowPk)?.let { debtorSnapshots(tenantId, listOf(it)).single() }
                        ?: objectMapper.readTree(event.payload) // deleted since
                } else {
                    objectMapper.readTree(event.payload)
                },
                created_at = event.createdAt
            )
        }

        val latestRev = dtoList.lastOrNull()?.rev ?: sinceRev
        val hasMore = dtoList.size == boundedLimit

        return PullResponse(
            events = dtoList,
            latest_rev = latestRev,
            has_more = hasMore
        )
    }

    fun getSnapshot(
        tenantId: UUID,
        userRole: String,
        ownDebtorId: UUID?
    ): SnapshotResponse {
        val tenant = tenantRepository.findById(tenantId).orElseThrow()
        val nowInstant = clock.instant()
        val todayIst = ZonedDateTime.ofInstant(nowInstant, istZone).toLocalDate()
        val since62Days = todayIst.minusDays(62)

        val items = itemRepository.findAllByTenantId(tenantId).map {
            ItemSnapshotDto(
                id = it.id,
                sku = it.sku,
                name = it.name,
                unit_code = it.unitCode,
                step_milli = it.stepMilli,
                max_qty_milli = it.maxQtyMilli,
                default_rate_paise = it.defaultRatePaise
            )
        }

        val debtors = debtorSnapshots(
            tenantId,
            if (userRole == "HOUSEHOLD") {
                listOfNotNull(ownDebtorId?.let { debtorRepository.findByTenantIdAndId(tenantId, it) })
            } else {
                debtorRepository.findAllByTenantIdOrderByRouteSeqAscNameAsc(tenantId)
            }
        )

        val entries = if (userRole == "HOUSEHOLD") {
            if (ownDebtorId != null) {
                ledgerEntryRepository.findRecentForDebtor(tenantId, ownDebtorId, since62Days)
            } else {
                emptyList()
            }
        } else {
            ledgerEntryRepository.findRecentForTenant(tenantId, since62Days)
        }.map {
            EntrySnapshotDto(
                id = it.id,
                debtor_id = it.debtorId,
                item_id = it.itemId,
                service_date = it.serviceDate,
                qty_milli = it.qtyMilli,
                rate_paise = it.ratePaise,
                amount_paise = it.amountPaise,
                confirm_state = it.confirmState,
                recorder_user_id = it.recorderUserId,
                recorder_role = it.recorderRole,
                row_version = it.rowVersion
            )
        }

        // A day ahead, because a phone's clock can run fast
        val paymentsFrom = since62Days.atStartOfDay(istZone).toInstant()
        val paymentsTo = nowInstant.plus(Duration.ofDays(1))
        val payments = if (userRole == "HOUSEHOLD") {
            if (ownDebtorId != null) {
                paymentRepository.findDebtorPaymentsBetween(tenantId, ownDebtorId, paymentsFrom, paymentsTo)
            } else {
                emptyList()
            }
        } else {
            paymentRepository.findTenantPaymentsBetween(tenantId, paymentsFrom, paymentsTo)
        }.map {
            PaymentSnapshotDto(
                id = it.id,
                debtor_id = it.debtorId,
                amount_paise = it.amountPaise,
                status = it.status,
                method = it.method,
                note = it.note,
                posted_at = it.postedAt
            )
        }

        fun isVisible(debtorId: UUID) = userRole != "HOUSEHOLD" || debtorId == ownDebtorId
        val skips = skipWindowRepository?.findAllByTenantIdAndToDateGreaterThanEqual(tenantId, todayIst).orEmpty()
            .filter { isVisible(it.debtorId) }
            .map { SkipSnapshotDto(it.id, it.debtorId, it.fromDate, it.toDate, it.note) }
        val intents = intentRepository?.findAllByTenantIdAndServiceDateGreaterThanEqual(tenantId, todayIst).orEmpty()
            .filter { isVisible(it.debtorId) }
            .map { IntentSnapshotDto(it.id, it.debtorId, it.itemId, it.serviceDate, it.qtyMilli) }

        return SnapshotResponse(
            tenant_id = tenantId,
            sync_rev = tenant.syncRev,
            server_time = nowInstant,
            ist_today = todayIst,
            items = items,
            debtors = debtors,
            entries = entries,
            payments = payments,
            skips = skips,
            intents = intents
        )
    }

    private fun debtorSnapshots(tenantId: UUID, debtors: List<DebtorEntity>): List<DebtorSnapshotDto> {
        if (debtors.isEmpty()) return emptyList()
        val phones = membershipRepository.findAllById(debtors.map { it.primaryMembershipId }).associate { it.id to it.phone }
        val balances = debtorRepository.findBalances(tenantId, debtors.map { it.id }).associate { it.debtorId to it.balancePaise }
        return debtors.map {
            DebtorSnapshotDto(
                id = it.id,
                name = it.name,
                route_seq = it.routeSeq,
                phone = phones[it.primaryMembershipId],
                address = it.address,
                balance_paise = balances[it.id] ?: 0
            )
        }
    }

    fun insertSyncEventSafe(
        tenantId: UUID,
        rev: Long,
        debtorId: UUID?,
        visibility: String,
        op: String,
        rowPk: UUID,
        payloadObj: Any,
        createdAt: Instant
    ) {
        val payloadJson = objectMapper.writeValueAsString(payloadObj)
        if (visibility == "TENANT") {
            require(debtorId == null) { "TENANT visibility events cannot have debtorId" }
            val node = objectMapper.readTree(payloadJson)
            require(!node.hasNonNull("debtor_id") && !node.hasNonNull("debtorId")) {
                "TENANT visibility events cannot contain debtor_id in payload"
            }
        }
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

    fun canonicalPayloadHash(node: JsonNode): String {
        val sortedNode = sortJsonNode(node)
        val canonicalString = objectMapper.writeValueAsString(sortedNode)
        val digest = MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest(canonicalString.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun sortJsonNode(n: JsonNode): JsonNode {
        return when (n) {
            is ObjectNode -> {
                val sorted = objectMapper.createObjectNode()
                val fieldNames = n.fieldNames().asSequence().toList().sorted()
                for (field in fieldNames) {
                    sorted.set<JsonNode>(field, sortJsonNode(n.get(field)))
                }
                sorted
            }
            is ArrayNode -> {
                val arr = objectMapper.createArrayNode()
                for (item in n) {
                    arr.add(sortJsonNode(item))
                }
                arr
            }
            else -> n
        }
    }

    private fun processPaymentCash(
        tenantId: UUID,
        user: AuthenticatedUser,
        userRole: String,
        mutation: MutationDto,
        nowInstant: Instant
    ): MutationResult {
        val payload = try {
            objectMapper.treeToValue(mutation.payload, PaymentCashPayload::class.java)
        } catch (e: Exception) {
            mutationAckRepository.updateResult(tenantId, mutation.client_uuid, "REJECTED")
            return MutationResult(
                client_uuid = mutation.client_uuid,
                result = "REJECTED",
                error_code = "INVALID_PAYLOAD",
                message = "Failed to parse PaymentCashPayload: ${e.message}"
            )
        }

        if (payload.amount_paise <= 0) {
            mutationAckRepository.updateResult(tenantId, mutation.client_uuid, "REJECTED")
            return MutationResult(
                client_uuid = mutation.client_uuid,
                result = "REJECTED",
                error_code = "INVALID_AMOUNT",
                message = "Payment amount must be strictly positive"
            )
        }

        // Role authorization (§7, §14)
        if (userRole != "OWNER" && userRole != "HELPER") {
            mutationAckRepository.updateResult(tenantId, mutation.client_uuid, "REJECTED")
            return MutationResult(
                client_uuid = mutation.client_uuid,
                result = "REJECTED",
                error_code = "FORBIDDEN",
                message = "Only OWNER or HELPER can record cash payments"
            )
        }

        if (userRole == "HELPER") {
            val tenant = tenantRepository.findById(tenantId).orElse(null)
            if (tenant == null || !tenant.helperCanCash) {
                mutationAckRepository.updateResult(tenantId, mutation.client_uuid, "REJECTED")
                return MutationResult(
                    client_uuid = mutation.client_uuid,
                    result = "REJECTED",
                    error_code = "HELPER_CASH_DISABLED",
                    message = "Helper cash recording is disabled for this tenant"
                )
            }
        }

        val debtor = debtorRepository.findByTenantIdAndId(tenantId, payload.debtor_id)
        if (debtor == null) {
            mutationAckRepository.updateResult(tenantId, mutation.client_uuid, "REJECTED")
            return MutationResult(
                client_uuid = mutation.client_uuid,
                result = "REJECTED",
                error_code = "DEBTOR_NOT_FOUND",
                message = "Debtor ${payload.debtor_id} not found in tenant"
            )
        }

        val existing = paymentRepository.findByTenantIdAndClientUuid(tenantId, mutation.client_uuid)
        if (existing != null) {
            mutationAckRepository.updateResult(tenantId, mutation.client_uuid, "APPLIED", existing.id)
            return MutationResult(
                client_uuid = mutation.client_uuid,
                result = "APPLIED",
                server_id = existing.id,
                amount_paise = existing.amountPaise
            )
        }

        val paymentId = UuidV7.newId()
        val postedAt = payload.collected_at ?: nowInstant
        val payment = PaymentEntity(
            id = paymentId,
            tenantId = tenantId,
            debtorId = payload.debtor_id,
            amountPaise = payload.amount_paise,
            status = "POSTED",
            method = "CASH",
            clientUuid = mutation.client_uuid,
            collectedByUserId = user.userId,
            note = payload.note,
            postedAt = postedAt,
            createdAt = nowInstant,
            updatedAt = nowInstant
        )
        paymentRepository.save(payment)
        mutationAckRepository.updateResult(tenantId, mutation.client_uuid, "APPLIED", payment.id)

        val rev = tenantRepository.incrementSyncRev(tenantId)
        insertSyncEventSafe(
            tenantId = tenantId,
            rev = rev,
            debtorId = payload.debtor_id,
            visibility = "DEBTOR",
            op = "PAYMENT_POSTED",
            rowPk = payment.id,
            payloadObj = payment,
            createdAt = nowInstant
        )

        return MutationResult(
            client_uuid = mutation.client_uuid,
            result = "APPLIED",
            server_id = payment.id,
            amount_paise = payment.amountPaise
        )
    }

    private fun computeAutoConfirmAt(serviceDate: LocalDate, now: Instant, istZone: ZoneId): Instant {
        val dPlus1At21 = serviceDate.plusDays(1).atTime(21, 0).atZone(istZone).toInstant()
        return if (dPlus1At21.isAfter(now)) {
            dPlus1At21
        } else {
            now.plusSeconds(24 * 3600)
        }
    }

    private fun computeDisputeUntil(serviceDate: LocalDate, autoConfirmAt: Instant, istZone: ZoneId): Instant {
        val dPlus7At21 = serviceDate.plusDays(7).atTime(21, 0).atZone(istZone).toInstant()
        return if (dPlus7At21.isAfter(autoConfirmAt)) {
            dPlus7At21
        } else {
            autoConfirmAt.plusSeconds(24 * 3600)
        }
    }
}
