package `in`.saajhakhata.app.sync

import android.content.Context
import `in`.saajhakhata.app.data.local.SaajhaKhataDatabase
import `in`.saajhakhata.app.data.local.entity.DebtorEntity
import `in`.saajhakhata.app.data.local.entity.IntentEntity
import `in`.saajhakhata.app.data.local.entity.ItemEntity
import `in`.saajhakhata.app.data.local.entity.LedgerEntryEntity
import `in`.saajhakhata.app.data.local.entity.PaymentEntity
import `in`.saajhakhata.app.data.local.entity.SkipEntity
import `in`.saajhakhata.app.data.local.entity.SyncMutationEntity
import `in`.saajhakhata.app.data.local.entity.SyncStateEntity
import `in`.saajhakhata.app.network.ApiClient
import `in`.saajhakhata.app.network.api.SyncApiService
import `in`.saajhakhata.app.network.model.IntentSnapshotDto
import `in`.saajhakhata.app.network.model.ItemSnapshotDto
import `in`.saajhakhata.app.network.model.MutationDto
import `in`.saajhakhata.app.network.model.PushRequest
import `in`.saajhakhata.app.network.model.SkipSnapshotDto
import `in`.saajhakhata.app.session.SessionManager
import `in`.saajhakhata.app.util.HashUtils
import `in`.saajhakhata.app.util.MoneyMath
import `in`.saajhakhata.app.util.UuidV7
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class SyncEngine(
    private val database: SaajhaKhataDatabase,
    private val syncApiService: SyncApiService,
    private val sessionManager: SessionManager
) {
    private val mutationDao = database.syncMutationDao()
    private val ledgerEntryDao = database.ledgerEntryDao()
    private val itemDao = database.itemDao()
    private val debtorDao = database.debtorDao()
    private val paymentDao = database.paymentDao()
    private val syncStateDao = database.syncStateDao()
    private val homePlanDao = database.homePlanDao()

    /**
     * Records a morning route actual optimistically before UI success (§11, K7, K16).
     *
     * 1. Generates UUIDv7 client_uuid.
     * 2. Reads rate from item catalog to calculate local amount.
     * 3. Writes optimistic row to ledger_entry (PENDING_SYNC, is_dirty=true).
     * 4. Enqueues mutation in sync_mutation table.
     */
    suspend fun recordActualOptimistic(
        tenantId: String,
        debtorId: String,
        itemId: String,
        serviceDate: String,
        qtyMilli: Long,
        recordedByMembershipId: String? = null
    ): String {
        val clientUuid = UuidV7.newString()
        val now = System.currentTimeMillis()

        // Written again before the home answered: the new quantity replaces the old one, as it will on the server
        ledgerEntryDao.findLiveByDebtorItemAndDate(tenantId, debtorId, itemId, serviceDate)
            ?.takeIf { it.clientUuid != null && it.confirmState in UNANSWERED }
            ?.let { old ->
                restoreStock(tenantId, old)
                ledgerEntryDao.supersede(old.id, now)
            }

        // Read rate from cached catalog item
        val item = itemDao.findById(tenantId, itemId)
        item?.stockQtyMilli?.let { itemDao.updateStock(tenantId, itemId, maxOf(0L, it - qtyMilli)) }
        val ratePaise = item?.defaultRatePaise ?: 0L
        val amountPaise = if (ratePaise > 0L) {
            MoneyMath.amountPaise(qtyMilli, ratePaise)
        } else {
            0L
        }

        // 1. Optimistic entry
        val entry = LedgerEntryEntity(
            id = clientUuid,
            tenantId = tenantId,
            debtorId = debtorId,
            itemId = itemId,
            serviceDate = serviceDate,
            qtyMilli = qtyMilli,
            ratePaise = ratePaise,
            amountPaise = amountPaise,
            confirmState = LedgerEntryEntity.STATE_PENDING,
            rowVersion = 1L,
            clientUuid = clientUuid,
            recordedByMembershipId = recordedByMembershipId,
            syncStatus = LedgerEntryEntity.SYNC_STATUS_PENDING_SYNC,
            isDirty = true,
            createdAt = now,
            updatedAt = now
        )
        ledgerEntryDao.upsert(entry)

        // 2. Offline mutation log
        val payload = buildJsonObject {
            put("debtor_id", debtorId)
            put("item_id", itemId)
            put("service_date", serviceDate)
            put("qty_milli", qtyMilli)
            put("occurred_at", formatIsoUtc(now))
        }
        val payloadJson = payload.toString()
        val payloadHash = HashUtils.sha256Hex(payloadJson)

        val mutation = SyncMutationEntity(
            clientUuid = clientUuid,
            tenantId = tenantId,
            mutationType = SyncMutationEntity.TYPE_ENTRY_ACTUAL,
            serviceDate = serviceDate,
            payloadJson = payloadJson,
            payloadHash = payloadHash,
            baseRowVersion = null,
            clientTs = now,
            status = SyncMutationEntity.STATUS_PENDING,
            createdAt = now,
            updatedAt = now
        )
        mutationDao.insert(mutation)

        return clientUuid
    }

    /**
     * Confirms one or more delivery entries optimistically (§8, §11).
     * Updates Room state to CONFIRMED and enqueues ENTRY_CONFIRM mutations.
     */
    suspend fun confirmEntriesOptimistic(
        tenantId: String,
        debtorId: String,
        entryIds: List<String>
    ): List<String> {
        val now = System.currentTimeMillis()
        val clientUuids = mutableListOf<String>()

        ledgerEntryDao.markConfirmed(entryIds, now)

        for (entryId in entryIds) {
            val clientUuid = UuidV7.newString()
            clientUuids.add(clientUuid)

            val payload = buildJsonObject {
                put("entry_id", entryId)
                put("debtor_id", debtorId)
                put("occurred_at", formatIsoUtc(now))
            }
            val payloadJson = payload.toString()
            val payloadHash = HashUtils.sha256Hex(payloadJson)

            val mutation = SyncMutationEntity(
                clientUuid = clientUuid,
                tenantId = tenantId,
                mutationType = SyncMutationEntity.TYPE_ENTRY_CONFIRM,
                serviceDate = null,
                payloadJson = payloadJson,
                payloadHash = payloadHash,
                baseRowVersion = null,
                clientTs = now,
                status = SyncMutationEntity.STATUS_PENDING,
                createdAt = now,
                updatedAt = now
            )
            mutationDao.insert(mutation)
        }

        return clientUuids
    }

    /**
     * Disputes a delivery entry optimistically (§8, §11).
     * Updates Room state to DISPUTED and enqueues ENTRY_DISPUTE mutation.
     */
    suspend fun disputeEntryOptimistic(
        tenantId: String,
        debtorId: String,
        entryId: String,
        reason: String? = null
    ): String {
        val now = System.currentTimeMillis()
        val clientUuid = UuidV7.newString()

        ledgerEntryDao.markDisputed(entryId, now)

        val payload = buildJsonObject {
            put("entry_id", entryId)
            put("debtor_id", debtorId)
            put("reason", reason ?: "")
            put("occurred_at", formatIsoUtc(now))
        }
        val payloadJson = payload.toString()
        val payloadHash = HashUtils.sha256Hex(payloadJson)

        val mutation = SyncMutationEntity(
            clientUuid = clientUuid,
            tenantId = tenantId,
            mutationType = SyncMutationEntity.TYPE_ENTRY_DISPUTE,
            serviceDate = null,
            payloadJson = payloadJson,
            payloadHash = payloadHash,
            baseRowVersion = null,
            clientTs = now,
            status = SyncMutationEntity.STATUS_PENDING,
            createdAt = now,
            updatedAt = now
        )
        mutationDao.insert(mutation)

        return clientUuid
    }

    /** A home's holiday. The dairy sees it after the next sync. */
    suspend fun recordSkipOptimistic(tenantId: String, debtorId: String, fromDate: String, toDate: String) {
        val payloadJson = buildJsonObject {
            put("debtor_id", debtorId)
            put("from_date", fromDate)
            put("to_date", toDate)
        }.toString()
        val id = enqueue(tenantId, SyncMutationEntity.TYPE_SKIP_UPSERT, payloadJson, fromDate)
        homePlanDao.upsertSkips(listOf(SkipEntity(id, tenantId, debtorId, fromDate, toDate)))
    }

    suspend fun deleteSkipOptimistic(skip: SkipEntity) {
        homePlanDao.deleteSkip(skip.id)
        val payloadJson = buildJsonObject {
            put("debtor_id", skip.debtorId)
            put("skip_id", skip.id)
        }.toString()
        enqueue(skip.tenantId, SyncMutationEntity.TYPE_SKIP_DELETE, payloadJson)
    }

    /** What a home wants on one day. A second order for the same item and day replaces the first. */
    suspend fun recordIntentOptimistic(
        tenantId: String,
        debtorId: String,
        itemId: String,
        serviceDate: String,
        qtyMilli: Long
    ) {
        val payloadJson = buildJsonObject {
            put("debtor_id", debtorId)
            put("item_id", itemId)
            put("service_date", serviceDate)
            put("qty_milli", qtyMilli)
        }.toString()
        enqueue(tenantId, SyncMutationEntity.TYPE_INTENT_UPSERT, payloadJson, serviceDate)
        homePlanDao.upsertIntents(listOf(IntentEntity(tenantId, debtorId, itemId, serviceDate, qtyMilli)))
    }

    suspend fun deleteIntentOptimistic(intent: IntentEntity) {
        homePlanDao.deleteIntent(intent.tenantId, intent.debtorId, intent.itemId, intent.serviceDate)
        val payloadJson = buildJsonObject {
            put("debtor_id", intent.debtorId)
            put("item_id", intent.itemId)
            put("service_date", intent.serviceDate)
        }.toString()
        enqueue(intent.tenantId, SyncMutationEntity.TYPE_INTENT_DELETE, payloadJson, intent.serviceDate)
    }

    /**
     * Records a cash payment optimistically (§14).
     */
    suspend fun recordCashPaymentOptimistic(
        tenantId: String,
        debtorId: String,
        amountPaise: Long,
        note: String? = null
    ): String {
        val clientUuid = UuidV7.newString()
        val now = System.currentTimeMillis()

        val optimisticPayment = PaymentEntity(
            id = clientUuid,
            tenantId = tenantId,
            debtorId = debtorId,
            amountPaise = amountPaise,
            status = PaymentEntity.STATUS_POSTED,
            method = PaymentEntity.METHOD_CASH,
            note = note,
            clientUuid = clientUuid,
            syncStatus = PaymentEntity.SYNC_STATUS_PENDING,
            postedAt = now,
            createdAt = now,
            updatedAt = now
        )
        paymentDao.upsert(optimisticPayment)

        val payload = buildJsonObject {
            put("debtor_id", debtorId)
            put("amount_paise", amountPaise)
            put("collected_at", formatIsoUtc(now))
            note?.let { put("note", it) }
        }
        val payloadJson = payload.toString()
        val payloadHash = HashUtils.sha256Hex(payloadJson)

        val mutation = SyncMutationEntity(
            clientUuid = clientUuid,
            tenantId = tenantId,
            mutationType = SyncMutationEntity.TYPE_PAYMENT_CASH,
            serviceDate = null,
            payloadJson = payloadJson,
            payloadHash = payloadHash,
            baseRowVersion = null,
            clientTs = now,
            status = SyncMutationEntity.STATUS_PENDING,
            createdAt = now,
            updatedAt = now
        )
        mutationDao.insert(mutation)

        return clientUuid
    }


    /**
     * Adds a customer on this phone now and on the server at the next sync.
     * The phone chooses the id, so entries recorded before that sync already point to the right customer.
     */
    suspend fun createDebtorOptimistic(
        tenantId: String,
        name: String,
        phone: String,
        address: String?,
        routeSeq: Int
    ): String {
        val id = UuidV7.newString()
        val now = System.currentTimeMillis()

        val payloadJson = buildJsonObject {
            put("name", name)
            put("phone", phone)
            put("route_seq", routeSeq)
            address?.let { put("address", it) }
        }.toString()
        mutationDao.insert(
            SyncMutationEntity(
                clientUuid = id,
                tenantId = tenantId,
                mutationType = SyncMutationEntity.TYPE_DEBTOR_CREATE,
                payloadJson = payloadJson,
                payloadHash = HashUtils.sha256Hex(payloadJson),
                clientTs = now,
                createdAt = now,
                updatedAt = now
            )
        )
        debtorDao.upsert(DebtorEntity(id = id, tenantId = tenantId, name = name, phone = phone, routeSeq = routeSeq))
        return id
    }

    /** Cancels a delivery on this phone now and on the server at the next sync, and puts the stock back. */
    suspend fun voidEntryOptimistic(tenantId: String, entry: LedgerEntryEntity) {
        restoreStock(tenantId, entry)
        ledgerEntryDao.voidEntry(tenantId, entry.id)
        // Before its first sync the entry's id is its client_uuid. The server accepts both.
        val payloadJson = buildJsonObject {
            put("debtor_id", entry.debtorId)
            put("entry_id", entry.id)
            put("service_date", entry.serviceDate)
        }.toString()
        enqueue(tenantId, SyncMutationEntity.TYPE_ENTRY_VOID, payloadJson, entry.serviceDate)
    }

    /** Removes a customer on this phone now and on the server at the next sync, online or not. */
    suspend fun deleteDebtorOptimistic(tenantId: String, debtorId: String) {
        ledgerEntryDao.getLiveByDebtor(tenantId, debtorId).forEach { restoreStock(tenantId, it) }
        removeDebtorLocally(tenantId, debtorId)
        mutationDao.deleteForDebtor(tenantId, debtorId)
        val payloadJson = buildJsonObject { put("debtor_id", debtorId) }.toString()
        enqueue(tenantId, SyncMutationEntity.TYPE_DEBTOR_DELETE, payloadJson)
    }

    /** Clears changes the server refused, once the vendor has seen them. */
    suspend fun dismissRefused(clientUuids: List<String>) {
        ledgerEntryDao.deleteRefused(clientUuids)
        paymentDao.deleteRefused(clientUuids)
        mutationDao.delete(clientUuids)
    }

    private suspend fun removeDebtorLocally(tenantId: String, debtorId: String) {
        ledgerEntryDao.voidAllForDebtor(tenantId, debtorId)
        paymentDao.deleteForDebtor(tenantId, debtorId)
        homePlanDao.deleteSkipsOf(tenantId, debtorId)
        homePlanDao.deleteIntentsOf(tenantId, debtorId)
        debtorDao.delete(tenantId, debtorId)
    }

    private suspend fun restoreStock(tenantId: String, entry: LedgerEntryEntity) {
        val item = itemDao.findById(tenantId, entry.itemId) ?: return
        val stock = item.stockQtyMilli ?: return
        itemDao.updateStock(tenantId, item.id, stock + entry.qtyMilli)
    }

    private suspend fun enqueue(tenantId: String, type: String, payloadJson: String, serviceDate: String? = null): String {
        val now = System.currentTimeMillis()
        val clientUuid = UuidV7.newString()
        mutationDao.insert(
            SyncMutationEntity(
                clientUuid = clientUuid,
                tenantId = tenantId,
                mutationType = type,
                serviceDate = serviceDate,
                payloadJson = payloadJson,
                payloadHash = HashUtils.sha256Hex(payloadJson),
                clientTs = now,
                createdAt = now,
                updatedAt = now
            )
        )
        return clientUuid
    }

    /**
     * Pushes pending mutations, new customers first. Entries and payments of a customer the server
     * has not accepted are held back: the server would refuse them for good.
     */
    suspend fun performPush(tenantId: String): Result<Int> {
        val (newDebtors, others) = mutationDao.getPendingMutations(tenantId)
            .partition { it.mutationType == SyncMutationEntity.TYPE_DEBTOR_CREATE }

        var pushed = 0
        for (batch in newDebtors.chunked(PUSH_BATCH)) {
            pushed += pushBatch(batch).getOrElse { return Result.failure(it) }
        }

        val unsaved = mutationDao.getUnsavedDebtorIds(tenantId).toSet()
        val ready = others.filter { debtorIdOf(it) !in unsaved }
        for (batch in ready.chunked(PUSH_BATCH)) {
            pushed += pushBatch(batch).getOrElse { return Result.failure(it) }
        }
        return Result.success(pushed)
    }

    /** Puts back what this phone already showed as done. */
    private suspend fun undoRefused(mutation: SyncMutationEntity, errorCode: String?, now: Long) {
        fun text(key: String) = payloadText(mutation, key).orEmpty()
        when (mutation.mutationType) {
            SyncMutationEntity.TYPE_ENTRY_VOID ->
                if (errorCode == "FORBIDDEN") ledgerEntryDao.undoVoid(text("entry_id"), now)
            SyncMutationEntity.TYPE_ENTRY_DISPUTE ->
                if (errorCode == "DISPUTE_WINDOW_EXPIRED") {
                    ledgerEntryDao.updateConfirmState(text("entry_id"), LedgerEntryEntity.STATE_LOCKED, now)
                }
            SyncMutationEntity.TYPE_SKIP_UPSERT -> homePlanDao.deleteSkip(mutation.clientUuid)
            SyncMutationEntity.TYPE_INTENT_UPSERT ->
                homePlanDao.deleteIntent(mutation.tenantId, text("debtor_id"), text("item_id"), text("service_date"))
        }
    }

    private fun debtorIdOf(mutation: SyncMutationEntity): String? = payloadText(mutation, "debtor_id")

    private fun payloadText(mutation: SyncMutationEntity, key: String): String? =
        Json.parseToJsonElement(mutation.payloadJson).jsonObject[key]?.jsonPrimitive?.contentOrNull

    private suspend fun pushBatch(pending: List<SyncMutationEntity>): Result<Int> {
        val now = System.currentTimeMillis()
        val clientUuids = pending.map { it.clientUuid }
        mutationDao.updateStatus(clientUuids, SyncMutationEntity.STATUS_SYNCING, now)

        return try {
            val dtos = pending.map {
                MutationDto(
                    client_uuid = it.clientUuid,
                    mutation_type = it.mutationType,
                    service_date = it.serviceDate,
                    payload = Json.parseToJsonElement(it.payloadJson)
                )
            }

            val response = syncApiService.push(PushRequest(mutations = dtos))
            if (!response.isSuccessful || response.body() == null) {
                mutationDao.updateStatus(clientUuids, SyncMutationEntity.STATUS_PENDING, now)
                return Result.failure(RuntimeException("Push HTTP ${response.code()}: ${response.message()}"))
            }

            val results = response.body()!!.results
            for (res in results) {
                when (res.result) {
                    "APPLIED", "DUPLICATE" -> {
                        mutationDao.markApplied(res.client_uuid, res.server_id, now)
                        if (res.server_id != null) {
                            if (res.confirm_state != null) {
                                ledgerEntryDao.updateConfirmState(res.server_id, res.confirm_state, now)
                            }
                            val existing = ledgerEntryDao.findByClientUuid(res.client_uuid)
                            val finalAmount = res.amount_paise ?: existing?.amountPaise ?: 0L
                            val finalRate = res.rate_paise ?: existing?.ratePaise ?: 0L
                            val finalVersion = res.new_row_version?.toLong() ?: existing?.rowVersion ?: 1L
                            ledgerEntryDao.updateSyncSuccess(
                                clientUuid = res.client_uuid,
                                serverId = res.server_id,
                                amountPaise = finalAmount,
                                ratePaise = finalRate,
                                newRowVersion = finalVersion,
                                updatedAt = now
                            )
                            paymentDao.updateSyncSuccess(res.client_uuid, res.server_id, now)
                        }
                    }
                    "CONFLICT" -> {
                        mutationDao.markConflict(
                            clientUuid = res.client_uuid,
                            errorCode = res.error_code,
                            errorMessage = res.message,
                            conflictRule = res.conflict_rule,
                            liveEntryId = null,
                            updatedAt = now
                        )
                        ledgerEntryDao.updateSyncConflict(res.client_uuid, now)
                    }
                    "REJECTED" -> {
                        mutationDao.markRejected(
                            clientUuid = res.client_uuid,
                            errorCode = res.error_code,
                            errorMessage = res.message,
                            updatedAt = now
                        )
                        ledgerEntryDao.updateSyncRejected(res.client_uuid, now)
                        paymentDao.updateSyncRejected(res.client_uuid, now)
                        pending.firstOrNull { it.clientUuid == res.client_uuid }?.let { undoRefused(it, res.error_code, now) }
                    }
                }
            }

            Result.success(pending.size)
        } catch (e: Exception) {
            mutationDao.updateStatus(clientUuids, SyncMutationEntity.STATUS_PENDING, now)
            Result.failure(e)
        }
    }

    /**
     * Pulls sync events since last sync_rev and applies them to local Room DB.
     */
    suspend fun performPull(tenantId: String): Result<Int> {
        val syncState = syncStateDao.getSyncState(tenantId)
        val sinceRev = syncState?.syncRev ?: 0L

        return try {
            val response = syncApiService.pull(sinceRev)
            if (!response.isSuccessful || response.body() == null) {
                return Result.failure(RuntimeException("Pull HTTP ${response.code()}: ${response.message()}"))
            }

            val body = response.body()!!
            val now = System.currentTimeMillis()

            for (event in body.events) {
                when (event.op) {
                    "UPSERT_ENTRY" -> {
                        val payloadObj = event.payload.jsonObject
                        val entryId = payloadObj["id"]?.jsonPrimitive?.content ?: event.row_pk ?: continue
                        val debtorId = payloadObj["debtor_id"]?.jsonPrimitive?.content ?: ""
                        val itemId = payloadObj["item_id"]?.jsonPrimitive?.content ?: ""
                        val serviceDate = payloadObj["service_date"]?.jsonPrimitive?.content ?: ""
                        val qtyMilli = payloadObj["qty_milli"]?.jsonPrimitive?.longOrNull ?: 0L
                        val ratePaise = payloadObj["rate_paise"]?.jsonPrimitive?.longOrNull ?: 0L
                        val amountPaise = payloadObj["amount_paise"]?.jsonPrimitive?.longOrNull ?: 0L
                        val confirmState = payloadObj["confirm_state"]?.jsonPrimitive?.content ?: LedgerEntryEntity.STATE_PENDING
                        val rowVersion = payloadObj["row_version"]?.jsonPrimitive?.longOrNull ?: 1L

                        val remoteEntry = LedgerEntryEntity(
                            id = entryId,
                            tenantId = tenantId,
                            debtorId = debtorId,
                            itemId = itemId,
                            serviceDate = serviceDate,
                            qtyMilli = qtyMilli,
                            ratePaise = ratePaise,
                            amountPaise = amountPaise,
                            confirmState = confirmState,
                            rowVersion = rowVersion,
                            syncStatus = LedgerEntryEntity.SYNC_STATUS_SYNCED,
                            isDirty = false,
                            createdAt = now,
                            updatedAt = now
                        )
                        ledgerEntryDao.upsert(remoteEntry)
                    }
                    "UPSERT_DEBTOR" -> {
                        val payloadObj = event.payload.jsonObject
                        val debtorId = payloadObj["id"]?.jsonPrimitive?.contentOrNull ?: event.row_pk ?: continue
                        val name = payloadObj["name"]?.jsonPrimitive?.contentOrNull ?: continue // deleted since
                        val known = debtorDao.findById(tenantId, debtorId)
                            ?: DebtorEntity(id = debtorId, tenantId = tenantId, name = name)
                        debtorDao.upsert(
                            known.copy(
                                name = name,
                                phone = payloadObj["phone"]?.jsonPrimitive?.contentOrNull ?: known.phone,
                                routeSeq = payloadObj["route_seq"]?.jsonPrimitive?.intOrNull ?: known.routeSeq
                            )
                        )
                    }
                    "DELETE_DEBTOR" -> {
                        val debtorId = event.row_pk ?: continue
                        removeDebtorLocally(tenantId, debtorId)
                    }
                    "VOID_ENTRY" -> {
                        val entryId = event.row_pk ?: continue
                        ledgerEntryDao.updateConfirmState(entryId, LedgerEntryEntity.STATE_VOIDED, now)
                    }
                    "SUPERSEDE_ENTRY" -> {
                        val entryId = event.row_pk ?: continue
                        ledgerEntryDao.supersede(entryId, now)
                    }
                    "CONFIRM_ENTRY" -> {
                        val entryId = event.row_pk ?: continue
                        ledgerEntryDao.updateConfirmState(entryId, LedgerEntryEntity.STATE_CONFIRMED, now)
                    }
                    "AUTO_CONFIRM_ENTRY" -> {
                        val entryId = event.row_pk ?: continue
                        ledgerEntryDao.updateConfirmState(entryId, LedgerEntryEntity.STATE_AUTO_CONFIRMED, now)
                    }
                    "DISPUTE_ENTRY" -> {
                        val entryId = event.row_pk ?: continue
                        ledgerEntryDao.updateConfirmState(entryId, LedgerEntryEntity.STATE_DISPUTED, now)
                    }
                    "LOCK_ENTRY" -> {
                        val entryId = event.row_pk ?: continue
                        ledgerEntryDao.updateConfirmState(entryId, LedgerEntryEntity.STATE_LOCKED, now)
                    }
                    "UPSERT_SKIP" -> {
                        val skip = json.decodeFromJsonElement<SkipSnapshotDto>(event.payload)
                        homePlanDao.upsertSkips(listOf(skip.toEntity(tenantId)))
                    }
                    "DELETE_SKIP" -> homePlanDao.deleteSkip(event.row_pk ?: continue)
                    "UPSERT_INTENT" -> {
                        val intent = json.decodeFromJsonElement<IntentSnapshotDto>(event.payload)
                        homePlanDao.upsertIntents(listOf(intent.toEntity(tenantId)))
                    }
                    "DELETE_INTENT" -> {
                        val intent = json.decodeFromJsonElement<IntentSnapshotDto>(event.payload)
                        homePlanDao.deleteIntent(tenantId, intent.debtor_id, intent.item_id, intent.service_date)
                    }
                    "UPSERT_ITEM" -> {
                        val item = json.decodeFromJsonElement<ItemSnapshotDto>(event.payload)
                        itemDao.upsert(item.toEntity(tenantId))
                    }
                    "PAYMENT_POSTED" -> {
                        val payloadObj = event.payload.jsonObject
                        val paymentId = payloadObj["id"]?.jsonPrimitive?.content ?: event.row_pk ?: continue
                        val debtorId = payloadObj["debtor_id"]?.jsonPrimitive?.content ?: ""
                        val amountPaise = payloadObj["amount_paise"]?.jsonPrimitive?.longOrNull ?: 0L
                        val status = payloadObj["status"]?.jsonPrimitive?.content ?: PaymentEntity.STATUS_POSTED
                        val method = payloadObj["method"]?.jsonPrimitive?.content ?: PaymentEntity.METHOD_CASH
                        val note = payloadObj["note"]?.jsonPrimitive?.contentOrNull
                        val clientUuid = payloadObj["client_uuid"]?.jsonPrimitive?.contentOrNull

                        val remotePayment = PaymentEntity(
                            id = paymentId,
                            tenantId = tenantId,
                            debtorId = debtorId,
                            amountPaise = amountPaise,
                            status = status,
                            method = method,
                            note = note,
                            clientUuid = clientUuid,
                            syncStatus = PaymentEntity.SYNC_STATUS_SYNCED,
                            postedAt = parseIsoUtc(payloadObj["posted_at"]?.jsonPrimitive?.contentOrNull) ?: now,
                            createdAt = now,
                            updatedAt = now
                        )
                        paymentDao.upsert(remotePayment)
                    }
                }
            }

            // Update sync revision
            val updatedRev = body.latest_rev
            if (syncState == null) {
                syncStateDao.upsert(
                    SyncStateEntity(
                        tenantId = tenantId,
                        syncRev = updatedRev,
                        lastPulledAt = now
                    )
                )
            } else {
                syncStateDao.updateRev(tenantId, updatedRev, now)
            }

            if (body.has_more) {
                performPull(tenantId).map { it + body.events.size }
            } else {
                Result.success(body.events.size)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Bootstraps local cache from GET /v1/sync/snapshot (62 days of entries + catalog + debtors).
     */
    suspend fun performSnapshot(tenantId: String): Result<Unit> {
        return try {
            val response = syncApiService.snapshot()
            if (!response.isSuccessful || response.body() == null) {
                return Result.failure(RuntimeException("Snapshot HTTP ${response.code()}: ${response.message()}"))
            }

            val snapshot = response.body()!!
            val now = System.currentTimeMillis()

            // 1. Items
            itemDao.upsertAll(snapshot.items.map { it.toEntity(tenantId) })

            // 2. Debtors. The server's balance covers everything ever billed and paid. The entries and
            // payments stored below are counted again from this phone, so only what came before them is kept here.
            val billedBelow = snapshot.entries
                .filter { it.confirm_state != LedgerEntryEntity.STATE_VOIDED && it.confirm_state != LedgerEntryEntity.STATE_SUPERSEDED }
                .groupBy { it.debtor_id }
                .mapValues { (_, entries) -> entries.sumOf { it.amount_paise } }
            val paidBelow = snapshot.payments
                .filter { it.status == PaymentEntity.STATUS_POSTED }
                .groupBy { it.debtor_id }
                .mapValues { (_, payments) -> payments.sumOf { it.amount_paise } }
            val debtorEntities = snapshot.debtors.map {
                DebtorEntity(
                    id = it.id,
                    tenantId = tenantId,
                    name = it.name,
                    phone = it.phone,
                    routeSeq = it.route_seq,
                    balancePaise = it.balance_paise - (billedBelow[it.id] ?: 0L) + (paidBelow[it.id] ?: 0L),
                    isActive = true
                )
            }
            debtorDao.upsertAll(debtorEntities)

            // 3. Entries
            val entryEntities = snapshot.entries.map {
                LedgerEntryEntity(
                    id = it.id,
                    tenantId = tenantId,
                    debtorId = it.debtor_id,
                    itemId = it.item_id,
                    serviceDate = it.service_date,
                    qtyMilli = it.qty_milli,
                    ratePaise = it.rate_paise,
                    amountPaise = it.amount_paise,
                    confirmState = it.confirm_state,
                    rowVersion = it.row_version.toLong(),
                    syncStatus = LedgerEntryEntity.SYNC_STATUS_SYNCED,
                    isDirty = false,
                    createdAt = now,
                    updatedAt = now
                )
            }
            ledgerEntryDao.upsertAll(entryEntities)

            // 4. Payments
            paymentDao.upsertAll(
                snapshot.payments.map {
                    PaymentEntity(
                        id = it.id,
                        tenantId = tenantId,
                        debtorId = it.debtor_id,
                        amountPaise = it.amount_paise,
                        status = it.status,
                        method = it.method,
                        note = it.note,
                        postedAt = parseIsoUtc(it.posted_at) ?: now,
                        createdAt = now,
                        updatedAt = now
                    )
                }
            )

            // 5. Holidays and orders
            homePlanDao.upsertSkips(snapshot.skips.map { it.toEntity(tenantId) })
            homePlanDao.upsertIntents(snapshot.intents.map { it.toEntity(tenantId) })

            // 6. Sync state
            syncStateDao.upsert(
                SyncStateEntity(
                    tenantId = tenantId,
                    syncRev = snapshot.sync_rev,
                    lastSnapshotAt = now,
                    lastPulledAt = now
                )
            )

            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Executes full sync cycle: snapshot if cold -> push -> pull.
     */
    suspend fun sync(tenantId: String): Result<Unit> {
        val state = syncStateDao.getSyncState(tenantId)
        if (state == null || state.syncRev == 0L) {
            val snapshotResult = performSnapshot(tenantId)
            if (snapshotResult.isFailure) return snapshotResult
        }

        val pushResult = performPush(tenantId)
        if (pushResult.isFailure) return Result.failure(pushResult.exceptionOrNull()!!)

        val pullResult = performPull(tenantId)
        if (pullResult.isFailure) return Result.failure(pullResult.exceptionOrNull()!!)

        return Result.success(Unit)
    }

    private fun ItemSnapshotDto.toEntity(tenantId: String) = ItemEntity(
        id = id,
        tenantId = tenantId,
        sku = sku,
        name = name,
        unitCode = unit_code,
        stepMilli = step_milli,
        defaultRatePaise = default_rate_paise,
        maxQtyMilli = max_qty_milli
    )

    private fun SkipSnapshotDto.toEntity(tenantId: String) = SkipEntity(id, tenantId, debtor_id, from_date, to_date)

    private fun IntentSnapshotDto.toEntity(tenantId: String) =
        IntentEntity(tenantId, debtor_id, item_id, service_date, qty_milli)

    /** Reads the seconds and earlier, which is all a payment's date needs. */
    private fun parseIsoUtc(iso: String?): Long? {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return iso?.let { runCatching { sdf.parse(it.take(19))?.time }.getOrNull() }
    }

    private fun formatIsoUtc(epochMilli: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return sdf.format(Date(epochMilli))
    }

    companion object {
        private const val PUSH_BATCH = 200
        private val UNANSWERED = setOf(LedgerEntryEntity.STATE_PENDING, "PENDING_CONFIRM")
        private val json = Json { ignoreUnknownKeys = true }

        @Volatile
        private var INSTANCE: SyncEngine? = null

        fun getInstance(context: Context): SyncEngine {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: run {
                    val appContext = context.applicationContext
                    val db = SaajhaKhataDatabase.getInstance(appContext)
                    val sm = SessionManager.getInstance(appContext)
                    val api = ApiClient.createSyncApiService(sm)
                    SyncEngine(db, api, sm).also { INSTANCE = it }
                }
            }
        }
    }
}
