package `in`.saajhakhata.app.sync

import android.content.Context
import `in`.saajhakhata.app.data.local.SaajhaKhataDatabase
import `in`.saajhakhata.app.data.local.entity.DebtorEntity
import `in`.saajhakhata.app.data.local.entity.ItemEntity
import `in`.saajhakhata.app.data.local.entity.LedgerEntryEntity
import `in`.saajhakhata.app.data.local.entity.SyncMutationEntity
import `in`.saajhakhata.app.data.local.entity.SyncStateEntity
import `in`.saajhakhata.app.network.ApiClient
import `in`.saajhakhata.app.network.api.SyncApiService
import `in`.saajhakhata.app.network.model.MutationDto
import `in`.saajhakhata.app.network.model.PushRequest
import `in`.saajhakhata.app.session.SessionManager
import `in`.saajhakhata.app.util.HashUtils
import `in`.saajhakhata.app.util.MoneyMath
import `in`.saajhakhata.app.util.UuidV7
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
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
    private val syncStateDao = database.syncStateDao()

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

        // Read rate from cached catalog item
        val item = itemDao.findById(tenantId, itemId)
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
     * Pushes pending mutations to POST /v1/sync/push and reconciles results.
     */
    suspend fun performPush(tenantId: String): Result<Int> {
        val pending = mutationDao.getPendingMutations(tenantId)
        if (pending.isEmpty()) return Result.success(0)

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
                    "SUPERSEDE_ENTRY" -> {
                        val entryId = event.row_pk ?: continue
                        ledgerEntryDao.supersede(entryId, now)
                    }
                    "CONFIRM_ENTRY" -> {
                        val entryId = event.row_pk ?: continue
                        ledgerEntryDao.updateConfirmState(entryId, LedgerEntryEntity.STATE_CONFIRMED, now)
                    }
                    "DISPUTE_ENTRY" -> {
                        val entryId = event.row_pk ?: continue
                        ledgerEntryDao.updateConfirmState(entryId, LedgerEntryEntity.STATE_DISPUTED, now)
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

            Result.success(body.events.size)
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
            val itemEntities = snapshot.items.map {
                ItemEntity(
                    id = it.id,
                    tenantId = tenantId,
                    sku = it.sku,
                    name = it.name,
                    unitCode = it.unit_code,
                    stepMilli = it.step_milli,
                    defaultRatePaise = it.default_rate_paise,
                    maxQtyMilli = it.max_qty_milli,
                    isActive = true
                )
            }
            itemDao.upsertAll(itemEntities)

            // 2. Debtors
            val debtorEntities = snapshot.debtors.map {
                DebtorEntity(
                    id = it.id,
                    tenantId = tenantId,
                    name = it.name,
                    phone = it.phone,
                    routeSeq = it.route_seq,
                    balancePaise = it.balance_paise,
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

            // 4. Sync state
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

    private fun formatIsoUtc(epochMilli: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return sdf.format(Date(epochMilli))
    }

    companion object {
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
