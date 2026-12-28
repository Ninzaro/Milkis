package `in`.saajhakhata.app.sync

import `in`.saajhakhata.app.data.local.SaajhaKhataDatabase
import `in`.saajhakhata.app.data.local.dao.DebtorDao
import `in`.saajhakhata.app.data.local.dao.HomePlanDao
import `in`.saajhakhata.app.data.local.dao.ItemDao
import `in`.saajhakhata.app.data.local.dao.LedgerEntryDao
import `in`.saajhakhata.app.data.local.dao.PaymentDao
import `in`.saajhakhata.app.data.local.dao.SyncMutationDao
import `in`.saajhakhata.app.data.local.dao.SyncStateDao
import `in`.saajhakhata.app.data.local.entity.DebtorEntity
import `in`.saajhakhata.app.data.local.entity.IntentEntity
import `in`.saajhakhata.app.data.local.entity.ItemEntity
import `in`.saajhakhata.app.data.local.entity.LedgerEntryEntity
import `in`.saajhakhata.app.data.local.entity.PaymentEntity
import `in`.saajhakhata.app.data.local.entity.SkipEntity
import `in`.saajhakhata.app.data.local.entity.SyncMutationEntity
import `in`.saajhakhata.app.data.local.entity.SyncStateEntity
import `in`.saajhakhata.app.network.api.SyncApiService
import `in`.saajhakhata.app.network.model.DebtorSnapshotDto
import `in`.saajhakhata.app.network.model.EntrySnapshotDto
import `in`.saajhakhata.app.network.model.ItemSnapshotDto
import `in`.saajhakhata.app.network.model.MutationResultDto
import `in`.saajhakhata.app.network.model.PaymentSnapshotDto
import `in`.saajhakhata.app.network.model.PullResponse
import `in`.saajhakhata.app.network.model.PushRequest
import `in`.saajhakhata.app.network.model.PushResponse
import `in`.saajhakhata.app.network.model.SnapshotResponse
import `in`.saajhakhata.app.network.model.SyncEventDto
import `in`.saajhakhata.app.session.SessionManager
import `in`.saajhakhata.app.util.UuidV7
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Response
import java.util.UUID

class SyncEngineTest {

    private val database = mockk<SaajhaKhataDatabase>()
    private val mutationDao = mockk<SyncMutationDao>(relaxed = true)
    private val ledgerEntryDao = mockk<LedgerEntryDao>(relaxed = true)
    private val itemDao = mockk<ItemDao>(relaxed = true)
    private val debtorDao = mockk<DebtorDao>(relaxed = true)
    private val syncStateDao = mockk<SyncStateDao>(relaxed = true)
    private val paymentDao = mockk<PaymentDao>(relaxed = true)
    private val homePlanDao = mockk<HomePlanDao>(relaxed = true)
    private val syncApiService = mockk<SyncApiService>()
    private val sessionManager = mockk<SessionManager>(relaxed = true)

    private lateinit var syncEngine: SyncEngine

    private val tenantId = UUID.randomUUID().toString()
    private val debtorId = UUID.randomUUID().toString()
    private val itemId = UUID.randomUUID().toString()

    @Before
    fun setUp() {
        every { database.syncMutationDao() } returns mutationDao
        every { database.ledgerEntryDao() } returns ledgerEntryDao
        every { database.itemDao() } returns itemDao
        every { database.debtorDao() } returns debtorDao
        every { database.syncStateDao() } returns syncStateDao
        every { database.paymentDao() } returns paymentDao
        every { database.homePlanDao() } returns homePlanDao

        coEvery { mutationDao.getUnsavedDebtorIds(any()) } returns emptyList()

        syncEngine = SyncEngine(database, syncApiService, sessionManager)
    }

    @Test
    fun `recordActualOptimistic inserts dirty ledger entry and pending mutation with UUIDv7`() = runTest {
        val milkItem = ItemEntity(
            id = itemId,
            tenantId = tenantId,
            sku = "MILK_FC",
            name = "Full Cream Milk",
            unitCode = "L",
            stepMilli = 500L,
            defaultRatePaise = 6000L,
            isActive = true
        )
        coEvery { itemDao.findById(tenantId, itemId) } returns milkItem

        val entrySlot = slot<LedgerEntryEntity>()
        coEvery { ledgerEntryDao.upsert(capture(entrySlot)) } returns Unit

        val mutationSlot = slot<SyncMutationEntity>()
        coEvery { mutationDao.insert(capture(mutationSlot)) } returns Unit

        val clientUuid = syncEngine.recordActualOptimistic(
            tenantId = tenantId,
            debtorId = debtorId,
            itemId = itemId,
            serviceDate = "2026-10-03",
            qtyMilli = 1500L
        )

        assertNotNull(clientUuid)
        assertTrue(UuidV7.isVersion7(UUID.fromString(clientUuid)))

        // Verify ledger entry
        val capturedEntry = entrySlot.captured
        assertEquals(clientUuid, capturedEntry.clientUuid)
        assertEquals(9000L, capturedEntry.amountPaise) // 1.5 L * 60.00 = 90.00
        assertEquals(6000L, capturedEntry.ratePaise)
        assertEquals(LedgerEntryEntity.SYNC_STATUS_PENDING_SYNC, capturedEntry.syncStatus)
        assertTrue(capturedEntry.isDirty)

        // Verify mutation
        val capturedMutation = mutationSlot.captured
        assertEquals(clientUuid, capturedMutation.clientUuid)
        assertEquals(SyncMutationEntity.TYPE_ENTRY_ACTUAL, capturedMutation.mutationType)
        assertEquals(SyncMutationEntity.STATUS_PENDING, capturedMutation.status)
    }

    @Test
    fun `performPush reconciles APPLIED result with server_id and SYNCED state`() = runTest {
        val clientUuid = UUID.randomUUID().toString()
        val serverId = UUID.randomUUID().toString()

        val pendingMutation = SyncMutationEntity(
            clientUuid = clientUuid,
            tenantId = tenantId,
            mutationType = "ENTRY_ACTUAL",
            serviceDate = "2026-10-03",
            payloadJson = "{\"debtor_id\":\"$debtorId\",\"item_id\":\"$itemId\",\"service_date\":\"2026-10-03\",\"qty_milli\":1500}",
            payloadHash = "hash123",
            clientTs = System.currentTimeMillis(),
            status = SyncMutationEntity.STATUS_PENDING
        )
        coEvery { mutationDao.getPendingMutations(tenantId) } returns listOf(pendingMutation)
        coEvery { ledgerEntryDao.findByClientUuid(clientUuid) } returns null

        val pushResponse = PushResponse(
            results = listOf(
                MutationResultDto(
                    client_uuid = clientUuid,
                    result = "APPLIED",
                    server_id = serverId,
                    amount_paise = 9000L,
                    rate_paise = 6000L,
                    new_row_version = 1
                )
            ),
            server_time = "2026-10-03T00:00:00Z",
            ist_today = "2026-10-03",
            tenant_rev = 11L
        )
        coEvery { syncApiService.push(any()) } returns Response.success(pushResponse)

        val pushResult = syncEngine.performPush(tenantId)
        assertTrue(pushResult.isSuccess)
        assertEquals(1, pushResult.getOrNull())

        coVerify { mutationDao.markApplied(clientUuid, serverId, any()) }
        coVerify { ledgerEntryDao.updateSyncSuccess(clientUuid, serverId, 9000L, 6000L, 1L, any()) }
    }

    @Test
    fun `performPush reconciles CONFLICT result and marks entry as CONFLICT without local billing`() = runTest {
        val clientUuid = UUID.randomUUID().toString()

        val pendingMutation = SyncMutationEntity(
            clientUuid = clientUuid,
            tenantId = tenantId,
            mutationType = "ENTRY_ACTUAL",
            serviceDate = "2026-10-03",
            payloadJson = "{\"debtor_id\":\"$debtorId\",\"item_id\":\"$itemId\",\"service_date\":\"2026-10-03\",\"qty_milli\":1500}",
            payloadHash = "hash123",
            clientTs = System.currentTimeMillis(),
            status = SyncMutationEntity.STATUS_PENDING
        )
        coEvery { mutationDao.getPendingMutations(tenantId) } returns listOf(pendingMutation)

        val pushResponse = PushResponse(
            results = listOf(
                MutationResultDto(
                    client_uuid = clientUuid,
                    result = "CONFLICT",
                    conflict_rule = "OTHER_RECORDER_LIVE",
                    error_code = "OTHER_RECORDER_LIVE",
                    message = "Collision with another live entry"
                )
            ),
            server_time = "2026-10-03T00:00:00Z",
            ist_today = "2026-10-03",
            tenant_rev = 11L
        )
        coEvery { syncApiService.push(any()) } returns Response.success(pushResponse)

        val pushResult = syncEngine.performPush(tenantId)
        assertTrue(pushResult.isSuccess)

        coVerify {
            mutationDao.markConflict(
                clientUuid = clientUuid,
                errorCode = "OTHER_RECORDER_LIVE",
                errorMessage = any(),
                conflictRule = "OTHER_RECORDER_LIVE",
                liveEntryId = null,
                updatedAt = any()
            )
        }
        coVerify { ledgerEntryDao.updateSyncConflict(clientUuid, any()) }
    }

    @Test
    fun `performPull applies remote events and increments sync_rev`() = runTest {
        coEvery { syncStateDao.getSyncState(tenantId) } returns SyncStateEntity(tenantId = tenantId, syncRev = 10L)

        val entryId = UUID.randomUUID().toString()
        val payloadJson = buildJsonObject {
            put("id", entryId)
            put("debtor_id", debtorId)
            put("item_id", itemId)
            put("service_date", "2026-10-03")
            put("qty_milli", 2000L)
            put("rate_paise", 6000L)
            put("amount_paise", 12000L)
            put("confirm_state", "PENDING")
            put("row_version", 1L)
        }

        val pullResponse = PullResponse(
            events = listOf(
                SyncEventDto(
                    rev = 11L,
                    visibility = "TENANT",
                    op = "UPSERT_ENTRY",
                    payload = payloadJson,
                    row_pk = entryId
                )
            ),
            latest_rev = 11L,
            has_more = false
        )
        coEvery { syncApiService.pull(10L) } returns Response.success(pullResponse)

        val pullResult = syncEngine.performPull(tenantId)
        assertTrue(pullResult.isSuccess)
        assertEquals(1, pullResult.getOrNull())

        coVerify { ledgerEntryDao.upsert(match { it.id == entryId && it.qtyMilli == 2000L }) }
        coVerify { syncStateDao.updateRev(tenantId, 11L, any()) }
    }

    @Test
    fun `performSnapshot populates items, debtors, entries, and initial sync_rev`() = runTest {
        val entryId = UUID.randomUUID().toString()
        val snapshotResponse = SnapshotResponse(
            tenant_id = tenantId,
            sync_rev = 42L,
            server_time = "2026-10-03T00:00:00Z",
            ist_today = "2026-10-03",
            items = listOf(
                ItemSnapshotDto(
                    id = itemId,
                    sku = "MILK_FC",
                    name = "Full Cream Milk",
                    unit_code = "L",
                    step_milli = 500L,
                    default_rate_paise = 6000L
                )
            ),
            debtors = listOf(
                DebtorSnapshotDto(
                    id = debtorId,
                    name = "Sharma Ji",
                    route_seq = 1,
                    balance_paise = 5000L
                )
            ),
            entries = listOf(
                EntrySnapshotDto(
                    id = entryId,
                    debtor_id = debtorId,
                    item_id = itemId,
                    service_date = "2026-10-03",
                    qty_milli = 1000L,
                    rate_paise = 6000L,
                    amount_paise = 6000L,
                    confirm_state = "CONFIRMED",
                    recorder_user_id = UUID.randomUUID().toString(),
                    recorder_role = "OWNER",
                    row_version = 1
                )
            )
        )
        coEvery { syncApiService.snapshot() } returns Response.success(snapshotResponse)

        val snapshotResult = syncEngine.performSnapshot(tenantId)
        assertTrue(snapshotResult.isSuccess)

        coVerify { itemDao.upsertAll(match { it.size == 1 && it[0].sku == "MILK_FC" }) }
        // Owes 50.00 in all, of which this phone counts the 60.00 entry itself, so 10.00 was paid before
        coVerify { debtorDao.upsertAll(match { it.size == 1 && it[0].name == "Sharma Ji" && it[0].balancePaise == -1000L }) }
        coVerify { ledgerEntryDao.upsertAll(match { it.size == 1 && it[0].id == entryId }) }
        coVerify { syncStateDao.upsert(match { it.syncRev == 42L }) }
    }

    @Test
    fun `sync triggers snapshot on cold sync and then pushes and pulls`() = runTest {
        // Cold sync (rev = 0)
        coEvery { syncStateDao.getSyncState(tenantId) } returns null

        val snapshotResponse = SnapshotResponse(
            tenant_id = tenantId,
            sync_rev = 1L,
            server_time = "2026-10-03T00:00:00Z",
            ist_today = "2026-10-03",
            items = emptyList(),
            debtors = emptyList(),
            entries = emptyList()
        )
        coEvery { syncApiService.snapshot() } returns Response.success(snapshotResponse)
        coEvery { mutationDao.getPendingMutations(tenantId) } returns emptyList()
        coEvery { syncApiService.pull(any()) } returns Response.success(
            PullResponse(events = emptyList(), latest_rev = 1L, has_more = false)
        )

        val result = syncEngine.sync(tenantId)
        assertTrue(result.isSuccess)

        coVerify { syncApiService.snapshot() }
        coVerify { syncApiService.pull(any()) }
    }

    @Test
    fun `confirmEntriesOptimistic marks entries confirmed in Room and enqueues ENTRY_CONFIRM mutation`() = runTest {
        val entryIds = listOf(UUID.randomUUID().toString(), UUID.randomUUID().toString())
        val mutationSlot = slot<SyncMutationEntity>()
        coEvery { ledgerEntryDao.markConfirmed(entryIds, any()) } returns Unit
        coEvery { mutationDao.insert(capture(mutationSlot)) } returns Unit

        val clientUuids = syncEngine.confirmEntriesOptimistic(tenantId, debtorId, entryIds)
        assertEquals(2, clientUuids.size)

        coVerify { ledgerEntryDao.markConfirmed(entryIds, any()) }
        coVerify(exactly = 2) { mutationDao.insert(any()) }
        assertEquals(SyncMutationEntity.TYPE_ENTRY_CONFIRM, mutationSlot.captured.mutationType)
        assertEquals(SyncMutationEntity.STATUS_PENDING, mutationSlot.captured.status)
    }

    @Test
    fun `disputeEntryOptimistic marks entry disputed in Room and enqueues ENTRY_DISPUTE mutation`() = runTest {
        val entryId = UUID.randomUUID().toString()
        val mutationSlot = slot<SyncMutationEntity>()
        coEvery { ledgerEntryDao.markDisputed(entryId, any()) } returns Unit
        coEvery { mutationDao.insert(capture(mutationSlot)) } returns Unit

        val clientUuid = syncEngine.disputeEntryOptimistic(tenantId, debtorId, entryId, "Quantity incorrect")
        assertNotNull(clientUuid)

        coVerify { ledgerEntryDao.markDisputed(entryId, any()) }
        coVerify(exactly = 1) { mutationDao.insert(any()) }
        assertEquals(SyncMutationEntity.TYPE_ENTRY_DISPUTE, mutationSlot.captured.mutationType)
        assertEquals(SyncMutationEntity.STATUS_PENDING, mutationSlot.captured.status)
    }

    @Test
    fun `recordCashPaymentOptimistic inserts posted payment and enqueues PAYMENT_CASH mutation`() = runTest {
        val paymentSlot = slot<PaymentEntity>()
        val mutationSlot = slot<SyncMutationEntity>()
        coEvery { paymentDao.upsert(capture(paymentSlot)) } returns Unit
        coEvery { mutationDao.insert(capture(mutationSlot)) } returns Unit

        val clientUuid = syncEngine.recordCashPaymentOptimistic(
            tenantId = tenantId,
            debtorId = debtorId,
            amountPaise = 25000L,
            note = "Collected at doorstep"
        )

        assertNotNull(clientUuid)
        coVerify(exactly = 1) { paymentDao.upsert(any()) }
        coVerify(exactly = 1) { mutationDao.insert(any()) }

        assertEquals(25000L, paymentSlot.captured.amountPaise)
        assertEquals("POSTED", paymentSlot.captured.status)
        assertEquals("CASH", paymentSlot.captured.method)
        assertEquals("Collected at doorstep", paymentSlot.captured.note)

        assertEquals(SyncMutationEntity.TYPE_PAYMENT_CASH, mutationSlot.captured.mutationType)
        assertEquals(SyncMutationEntity.STATUS_PENDING, mutationSlot.captured.status)
    }

    private fun mutation(type: String, payload: String, id: String = UUID.randomUUID().toString()) = SyncMutationEntity(
        clientUuid = id, tenantId = tenantId, mutationType = type, payloadJson = payload, payloadHash = "hash", clientTs = 1L
    )

    private fun answerPush(result: (String) -> MutationResultDto): MutableList<List<String>> {
        val sent = mutableListOf<List<String>>()
        coEvery { syncApiService.push(any()) } answers {
            val ids = firstArg<PushRequest>().mutations.map { it.client_uuid }
            sent.add(ids)
            Response.success(PushResponse(ids.map(result), "2026-10-03T00:00:00Z", "2026-10-03", 1L))
        }
        return sent
    }

    @Test
    fun `a customer added offline is queued under the id used on this phone`() = runTest {
        val debtorSlot = slot<DebtorEntity>()
        val mutationSlot = slot<SyncMutationEntity>()
        coEvery { debtorDao.upsert(capture(debtorSlot)) } returns Unit
        coEvery { mutationDao.insert(capture(mutationSlot)) } returns Unit

        val id = syncEngine.createDebtorOptimistic(tenantId, "Meena", "+919876500001", null, 7)

        assertEquals(id, debtorSlot.captured.id)
        assertEquals(id, mutationSlot.captured.clientUuid)
        assertEquals("DEBTOR_CREATE", mutationSlot.captured.mutationType)
        assertEquals(SyncMutationEntity.STATUS_PENDING, mutationSlot.captured.status)
        assertEquals(
            Json.parseToJsonElement("""{"name":"Meena","phone":"+919876500001","route_seq":7}"""),
            Json.parseToJsonElement(mutationSlot.captured.payloadJson)
        )
    }

    @Test
    fun `new customers are pushed first and entries of a refused customer wait`() = runTest {
        val refusedId = UUID.randomUUID().toString()
        val waiting = mutation("ENTRY_ACTUAL", """{"debtor_id":"$refusedId"}""")
        val other = mutation("ENTRY_ACTUAL", """{"debtor_id":"$debtorId"}""")
        coEvery { mutationDao.getPendingMutations(tenantId) } returns
            listOf(waiting, other, mutation("DEBTOR_CREATE", "{}", refusedId))
        coEvery { mutationDao.getUnsavedDebtorIds(tenantId) } returns listOf(refusedId)
        val sent = answerPush { MutationResultDto(client_uuid = it, result = "REJECTED", error_code = "PLAN_LIMIT") }

        assertEquals(2, syncEngine.performPush(tenantId).getOrThrow())

        assertEquals(listOf(listOf(refusedId), listOf(other.clientUuid)), sent)
        coVerify { mutationDao.markRejected(refusedId, "PLAN_LIMIT", any(), any()) }
    }

    @Test
    fun `pull stores customers, removes voided entries and reads every page`() = runTest {
        val voidedId = UUID.randomUUID().toString()
        var rev = 10L
        coEvery { syncStateDao.getSyncState(tenantId) } answers { SyncStateEntity(tenantId = tenantId, syncRev = rev) }
        coEvery { syncStateDao.updateRev(tenantId, any(), any()) } answers { rev = secondArg() }
        coEvery { debtorDao.findById(tenantId, debtorId) } returns
            DebtorEntity(id = debtorId, tenantId = tenantId, name = "Old name", routeSeq = 3, balancePaise = 700L)
        val customer = buildJsonObject {
            put("id", debtorId)
            put("name", "New name")
            put("phone", "+919876500001")
            put("route_seq", 4)
            put("balance_paise", 99900L)
        }
        coEvery { syncApiService.pull(10L) } returns Response.success(
            PullResponse(
                listOf(SyncEventDto(rev = 11L, visibility = "DEBTOR", op = "UPSERT_DEBTOR", payload = customer, row_pk = debtorId)),
                latest_rev = 11L, has_more = true
            )
        )
        coEvery { syncApiService.pull(11L) } returns Response.success(
            PullResponse(
                listOf(SyncEventDto(rev = 12L, visibility = "DEBTOR", op = "VOID_ENTRY", payload = buildJsonObject {}, row_pk = voidedId)),
                latest_rev = 12L, has_more = false
            )
        )

        assertEquals(2, syncEngine.performPull(tenantId).getOrThrow())

        // The balance from before this phone's records must not change, or entries would be counted twice
        coVerify {
            debtorDao.upsert(match { it.name == "New name" && it.routeSeq == 4 && it.phone == "+919876500001" && it.balancePaise == 700L })
        }
        coVerify { ledgerEntryDao.updateConfirmState(voidedId, "VOIDED", any()) }
        assertEquals(12L, rev)
    }

    @Test
    fun `cancelling a delivery queues it for the server and puts the stock back`() = runTest {
        val entry = LedgerEntryEntity(
            id = "entry-1", tenantId = tenantId, debtorId = debtorId, itemId = itemId, serviceDate = "2026-10-03",
            qtyMilli = 1500L, ratePaise = 6000L, amountPaise = 9000L, createdAt = 1L, updatedAt = 1L
        )
        coEvery { itemDao.findById(tenantId, itemId) } returns ItemEntity(
            id = itemId, tenantId = tenantId, sku = "milk", name = "Milk", unitCode = "L", stepMilli = 500L,
            defaultRatePaise = 6000L, stockQtyMilli = 1000L
        )
        val queued = slot<SyncMutationEntity>()
        coEvery { mutationDao.insert(capture(queued)) } returns Unit

        syncEngine.voidEntryOptimistic(tenantId, entry)

        coVerify { ledgerEntryDao.voidEntry(tenantId, "entry-1", any()) }
        coVerify { itemDao.updateStock(tenantId, itemId, 2500L) }
        assertEquals("ENTRY_VOID", queued.captured.mutationType)
        assertEquals("2026-10-03", queued.captured.serviceDate)
        assertEquals(
            Json.parseToJsonElement("""{"debtor_id":"$debtorId","entry_id":"entry-1","service_date":"2026-10-03"}"""),
            Json.parseToJsonElement(queued.captured.payloadJson)
        )
    }

    @Test
    fun `a cancellation the server does not allow is undone`() = runTest {
        val cancel = mutation("ENTRY_VOID", """{"debtor_id":"$debtorId","entry_id":"entry-1"}""")
        coEvery { mutationDao.getPendingMutations(tenantId) } returns listOf(cancel)
        answerPush { MutationResultDto(client_uuid = it, result = "REJECTED", error_code = "FORBIDDEN") }

        syncEngine.performPush(tenantId).getOrThrow()

        coVerify { ledgerEntryDao.undoVoid("entry-1", any()) }
    }

    @Test
    fun `deleting a customer drops their queued changes, then queues the delete`() = runTest {
        val queued = slot<SyncMutationEntity>()
        coEvery { mutationDao.insert(capture(queued)) } returns Unit

        syncEngine.deleteDebtorOptimistic(tenantId, debtorId)

        coVerifyOrder {
            mutationDao.deleteForDebtor(tenantId, debtorId)
            mutationDao.insert(any())
        }
        coVerify { debtorDao.delete(tenantId, debtorId) }
        assertEquals("DEBTOR_DELETE", queued.captured.mutationType)
    }

    @Test
    fun `past payments come back with their dates and are counted once`() = runTest {
        coEvery { syncApiService.snapshot() } returns Response.success(
            SnapshotResponse(
                tenant_id = tenantId, sync_rev = 1L, server_time = "2026-10-03T00:00:00Z", ist_today = "2026-10-03",
                items = emptyList(),
                debtors = listOf(DebtorSnapshotDto(id = debtorId, name = "Sharma Ji", route_seq = 1, balance_paise = 3000L)),
                entries = emptyList(),
                payments = listOf(
                    PaymentSnapshotDto(
                        id = "p1", debtor_id = debtorId, amount_paise = 5000L, status = "POSTED", method = "CASH",
                        posted_at = "1970-01-02T00:00:00.123456Z"
                    )
                )
            )
        )

        syncEngine.performSnapshot(tenantId).getOrThrow()

        // Owes 30.00 after paying 50.00, so 80.00 before that payment
        coVerify { debtorDao.upsertAll(match { it.single().balancePaise == 8000L }) }
        coVerify { paymentDao.upsertAll(match { it.single().postedAt == 86_400_000L && it.single().amountPaise == 5000L }) }
    }

    @Test
    fun `writing a delivery again replaces the first one, also in the stock`() = runTest {
        val milk = ItemEntity(itemId, tenantId, "milk", "Milk", "L", 500, 6000, stockQtyMilli = 10_000)
        val first = LedgerEntryEntity(
            id = "first", tenantId = tenantId, debtorId = debtorId, itemId = itemId, serviceDate = "2026-12-28",
            qtyMilli = 1000, ratePaise = 6000, amountPaise = 6000, clientUuid = "first"
        )
        coEvery { ledgerEntryDao.findLiveByDebtorItemAndDate(tenantId, debtorId, itemId, "2026-12-28") } returns first
        coEvery { itemDao.findById(tenantId, itemId) } returnsMany listOf(milk, milk.copy(stockQtyMilli = 11_000))

        syncEngine.recordActualOptimistic(tenantId, debtorId, itemId, "2026-12-28", 1500)

        coVerify { ledgerEntryDao.supersede("first", any()) }
        coVerify { itemDao.updateStock(tenantId, itemId, 11_000) }
        coVerify { itemDao.updateStock(tenantId, itemId, 9_500) }
    }

    @Test
    fun `a delivery the home has answered is not replaced on the phone`() = runTest {
        coEvery { ledgerEntryDao.findLiveByDebtorItemAndDate(any(), any(), any(), any()) } returns LedgerEntryEntity(
            id = "first", tenantId = tenantId, debtorId = debtorId, itemId = itemId, serviceDate = "2026-12-28",
            qtyMilli = 1000, ratePaise = 6000, amountPaise = 6000, clientUuid = "first",
            confirmState = LedgerEntryEntity.STATE_CONFIRMED
        )
        coEvery { itemDao.findById(tenantId, itemId) } returns null
        syncEngine.recordActualOptimistic(tenantId, debtorId, itemId, "2026-12-28", 1500)
        coVerify(exactly = 0) { ledgerEntryDao.supersede(any(), any()) }
    }

    private fun event(op: String, rowPk: String, payload: String) =
        SyncEventDto(rev = 8, visibility = "DEBTOR", op = op, row_pk = rowPk, payload = Json.parseToJsonElement(payload))

    @Test
    fun `holidays, orders and new prices from the server are stored`() = runTest {
        coEvery { syncStateDao.getSyncState(tenantId) } returns SyncStateEntity(tenantId = tenantId, syncRev = 7)
        // As the server writes them, with fields this phone does not use
        val skip = """{"id":"s1","tenant_id":"t","debtor_id":"$debtorId","from_date":"2026-12-25","to_date":"2026-12-28","note":null,"created_by":"u"}"""
        val order = """{"id":"i1","debtor_id":"$debtorId","item_id":"$itemId","service_date":"2026-12-25","qty_milli":2500,"source":"WHATSAPP"}"""
        val item = """{"id":"$itemId","sku":"milk","name":"Milk","unit_code":"L","step_milli":500,"max_qty_milli":1000000000,"default_rate_paise":6600}"""
        coEvery { syncApiService.pull(7) } returns Response.success(
            PullResponse(
                events = listOf(
                    event("UPSERT_SKIP", "s1", skip), event("UPSERT_INTENT", "i1", order), event("UPSERT_ITEM", itemId, item),
                    event("DELETE_SKIP", "s0", """{"id":"s0"}"""), event("DELETE_INTENT", "i1", order)
                ),
                latest_rev = 8, has_more = false
            )
        )

        assertTrue(syncEngine.performPull(tenantId).isSuccess)

        coVerify { homePlanDao.upsertSkips(listOf(SkipEntity("s1", tenantId, debtorId, "2026-12-25", "2026-12-28"))) }
        coVerify { homePlanDao.upsertIntents(listOf(IntentEntity(tenantId, debtorId, itemId, "2026-12-25", 2500))) }
        coVerify { itemDao.upsert(match { it.defaultRatePaise == 6600L && it.stepMilli == 500L }) }
        coVerify { homePlanDao.deleteSkip("s0") }
        coVerify { homePlanDao.deleteIntent(tenantId, debtorId, itemId, "2026-12-25") }
    }

    @Test
    fun `a holiday shows at once under the id the server will use, and goes away if refused`() = runTest {
        val queued = slot<SyncMutationEntity>()
        coEvery { mutationDao.insert(capture(queued)) } returns Unit
        syncEngine.recordSkipOptimistic(tenantId, debtorId, "2026-12-25", "2026-12-28")

        val id = queued.captured.clientUuid
        coVerify { homePlanDao.upsertSkips(listOf(SkipEntity(id, tenantId, debtorId, "2026-12-25", "2026-12-28"))) }

        coEvery { mutationDao.getPendingMutations(tenantId) } returns listOf(queued.captured)
        coEvery { syncApiService.push(any()) } returns Response.success(
            PushResponse(listOf(MutationResultDto(id, "REJECTED", error_code = "INVALID_DATA")), "", "", 1)
        )
        syncEngine.performPush(tenantId)
        coVerify { homePlanDao.deleteSkip(id) }
    }
}
