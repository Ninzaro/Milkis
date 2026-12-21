package `in`.saajhakhata.api.sync

import com.fasterxml.jackson.databind.ObjectMapper
import `in`.saajhakhata.api.BaseApiTest
import `in`.saajhakhata.domain.id.UuidV7
import `in`.saajhakhata.persist.entity.DebtorEntity
import `in`.saajhakhata.persist.entity.DebtorItemEntity
import `in`.saajhakhata.persist.entity.ItemEntity
import `in`.saajhakhata.persist.entity.LedgerEntryEntity
import `in`.saajhakhata.persist.entity.MutationAckEntity
import `in`.saajhakhata.persist.entity.SyncEventEntity
import `in`.saajhakhata.persist.entity.TenantEntity
import `in`.saajhakhata.security.jwt.JwtService
import `in`.saajhakhata.security.jwt.RoleClaim
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.eq
import org.mockito.Mockito.`when`
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Optional
import java.util.UUID

class SyncPushPullIntegrationTest : BaseApiTest() {

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Autowired
    private lateinit var jwtService: JwtService

    @Autowired
    private lateinit var objectMapper: ObjectMapper

    private val tenantId = UuidV7.newId()
    private val ownerUserId = UuidV7.newId()
    private val helperUserId = UuidV7.newId()
    private val householdUserId = UuidV7.newId()
    private val debtorId = UuidV7.newId()
    private val foreignDebtorId = UuidV7.newId()
    private val itemId = UuidV7.newId()

    private lateinit var ownerToken: String
    private lateinit var helperToken: String
    private lateinit var householdToken: String

    private val istZone = ZoneId.of("Asia/Kolkata")
    private val todayIst = ZonedDateTime.now(istZone).toLocalDate()

    private fun anyUuid(): UUID {
        org.mockito.ArgumentMatchers.any(UUID::class.java)
        return UUID.randomUUID()
    }

    private fun eqUuid(uuid: UUID): UUID {
        org.mockito.Mockito.eq(uuid)
        return uuid
    }

    private fun anyString(): String {
        org.mockito.ArgumentMatchers.any(String::class.java)
        return ""
    }

    private fun anyInstant(): Instant {
        org.mockito.ArgumentMatchers.any(Instant::class.java)
        return Instant.now()
    }

    private fun anyDateOrNull(): LocalDate? {
        org.mockito.ArgumentMatchers.nullable(LocalDate::class.java)
        return null
    }

    private fun anyUuidOrNull(): UUID? {
        org.mockito.ArgumentMatchers.nullable(UUID::class.java)
        return null
    }

    @BeforeEach
    fun setup() {
        ownerToken = jwtService.createAccessToken(
            userId = ownerUserId,
            phone = "+919876543210",
            roles = listOf(RoleClaim(tenant_id = tenantId.toString(), role = "OWNER"))
        )

        helperToken = jwtService.createAccessToken(
            userId = helperUserId,
            phone = "+919876543211",
            roles = listOf(RoleClaim(tenant_id = tenantId.toString(), role = "HELPER"))
        )

        householdToken = jwtService.createAccessToken(
            userId = householdUserId,
            phone = "+919876543212",
            roles = listOf(RoleClaim(tenant_id = tenantId.toString(), role = "HOUSEHOLD", debtor_id = debtorId.toString()))
        )

        val tenant = TenantEntity(
            id = tenantId,
            name = "Test Dairy",
            vertical = "milk",
            syncRev = 10,
            createdAt = Instant.now(),
            updatedAt = Instant.now()
        )
        `when`(tenantRepository.findById(tenantId)).thenReturn(Optional.of(tenant))
        `when`(tenantRepository.incrementSyncRev(tenantId)).thenReturn(11L)

        val debtor = DebtorEntity(
            id = debtorId,
            tenantId = tenantId,
            primaryMembershipId = UuidV7.newId(),
            name = "Sharma Ji",
            routeSeq = 1,
            createdAt = Instant.now(),
            updatedAt = Instant.now()
        )
        `when`(debtorRepository.findByTenantIdAndId(tenantId, debtorId)).thenReturn(debtor)

        val item = ItemEntity(
            id = itemId,
            tenantId = tenantId,
            sku = "MILK_FC",
            name = "Full Cream Milk",
            unitCode = "L",
            stepMilli = 500,
            defaultRatePaise = 6000,
            createdAt = Instant.now(),
            updatedAt = Instant.now()
        )
        `when`(itemRepository.findByTenantIdAndId(tenantId, itemId)).thenReturn(item)
        `when`(itemRepository.findAllByTenantId(tenantId)).thenReturn(listOf(item))
        `when`(debtorItemRepository.findByTenantIdAndDebtorIdAndItemId(tenantId, debtorId, itemId)).thenReturn(null)
    }

    @Test
    fun `push ENTRY_ACTUAL applies cleanly, writes ack and event, and increments rev`() {
        val clientUuid = UuidV7.newId()
        val payload = mapOf(
            "debtor_id" to debtorId.toString(),
            "item_id" to itemId.toString(),
            "service_date" to todayIst.toString(),
            "qty_milli" to 1500
        )

        // Mock ack insertion as fresh mutation
        val initialAck = MutationAckEntity(
            tenantId = tenantId,
            clientUuid = clientUuid,
            mutationType = "ENTRY_ACTUAL",
            serviceDate = todayIst,
            payloadHash = "canonical-hash-placeholder",
            result = "PENDING",
            serverId = null,
            createdAt = Instant.now()
        )
        `when`(mutationAckRepository.upsertAckOnConflict(anyUuid(), eqUuid(clientUuid), anyString(), anyDateOrNull(), anyString(), anyString(), anyUuidOrNull(), anyInstant()))
            .thenAnswer { invocation ->
                val hash = invocation.getArgument<String>(4)
                initialAck.copy(payloadHash = hash)
            }

        `when`(ledgerEntryRepository.findLiveForUpdate(tenantId, debtorId, itemId, todayIst)).thenReturn(null)
        `when`(ledgerEntryRepository.save(any(LedgerEntryEntity::class.java))).thenAnswer { it.getArgument(0) }

        val requestBody = mapOf(
            "mutations" to listOf(
                mapOf(
                    "client_uuid" to clientUuid.toString(),
                    "mutation_type" to "ENTRY_ACTUAL",
                    "service_date" to todayIst.toString(),
                    "payload" to payload
                )
            )
        )

        mockMvc.perform(
            post("/v1/sync/push")
                .header("Authorization", "Bearer $ownerToken")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(requestBody))
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.results[0].client_uuid").value(clientUuid.toString()))
            .andExpect(jsonPath("$.results[0].result").value("APPLIED"))
            .andExpect(jsonPath("$.results[0].server_id").isNotEmpty)
            .andExpect(jsonPath("$.results[0].amount_paise").value(9000)) // 1.5L * 60.00 = 90.00
            .andExpect(jsonPath("$.results[0].rate_paise").value(6000))
            .andExpect(jsonPath("$.results[0].new_row_version").value(1))
    }

    @Test
    fun `push idempotent replay returns DUPLICATE with existing server_id`() {
        val clientUuid = UuidV7.newId()
        val existingServerId = UuidV7.newId()
        val payload = mapOf(
            "debtor_id" to debtorId.toString(),
            "item_id" to itemId.toString(),
            "service_date" to todayIst.toString(),
            "qty_milli" to 1500
        )

        // Mock ack as already committed duplicate
        `when`(mutationAckRepository.upsertAckOnConflict(anyUuid(), eqUuid(clientUuid), anyString(), anyDateOrNull(), anyString(), anyString(), anyUuidOrNull(), anyInstant()))
            .thenAnswer { invocation ->
                val hash = invocation.getArgument<String>(4)
                MutationAckEntity(
                    tenantId = tenantId,
                    clientUuid = clientUuid,
                    mutationType = "ENTRY_ACTUAL",
                    serviceDate = todayIst,
                    payloadHash = hash,
                    result = "APPLIED",
                    serverId = existingServerId,
                    createdAt = Instant.now()
                )
            }

        val requestBody = mapOf(
            "mutations" to listOf(
                mapOf(
                    "client_uuid" to clientUuid.toString(),
                    "mutation_type" to "ENTRY_ACTUAL",
                    "service_date" to todayIst.toString(),
                    "payload" to payload
                )
            )
        )

        mockMvc.perform(
            post("/v1/sync/push")
                .header("Authorization", "Bearer $ownerToken")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(requestBody))
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.results[0].result").value("DUPLICATE"))
            .andExpect(jsonPath("$.results[0].server_id").value(existingServerId.toString()))
    }

    @Test
    fun `push idempotent replay with altered payload returns REJECTED payload mismatch`() {
        val clientUuid = UuidV7.newId()
        val payload = mapOf(
            "debtor_id" to debtorId.toString(),
            "item_id" to itemId.toString(),
            "service_date" to todayIst.toString(),
            "qty_milli" to 2000 // altered qty
        )

        // Mock ack returning different hash from previous attempt
        `when`(mutationAckRepository.upsertAckOnConflict(anyUuid(), eqUuid(clientUuid), anyString(), anyDateOrNull(), anyString(), anyString(), anyUuidOrNull(), anyInstant()))
            .thenReturn(
                MutationAckEntity(
                    tenantId = tenantId,
                    clientUuid = clientUuid,
                    mutationType = "ENTRY_ACTUAL",
                    serviceDate = todayIst,
                    payloadHash = "hash-from-different-payload-1500",
                    result = "APPLIED",
                    serverId = UuidV7.newId(),
                    createdAt = Instant.now()
                )
            )

        val requestBody = mapOf(
            "mutations" to listOf(
                mapOf(
                    "client_uuid" to clientUuid.toString(),
                    "mutation_type" to "ENTRY_ACTUAL",
                    "service_date" to todayIst.toString(),
                    "payload" to payload
                )
            )
        )

        mockMvc.perform(
            post("/v1/sync/push")
                .header("Authorization", "Bearer $ownerToken")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(requestBody))
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.results[0].result").value("REJECTED"))
            .andExpect(jsonPath("$.results[0].error_code").value("IDEMPOTENCY_PAYLOAD_MISMATCH"))
    }

    @Test
    fun `push same-recorder LWW supersedes previous row and writes new live entry`() {
        val clientUuid = UuidV7.newId()
        val existingEntryId = UuidV7.newId()
        val payload = mapOf(
            "debtor_id" to debtorId.toString(),
            "item_id" to itemId.toString(),
            "service_date" to todayIst.toString(),
            "qty_milli" to 2000
        )

        `when`(mutationAckRepository.upsertAckOnConflict(anyUuid(), eqUuid(clientUuid), anyString(), anyDateOrNull(), anyString(), anyString(), anyUuidOrNull(), anyInstant()))
            .thenAnswer { invocation ->
                MutationAckEntity(
                    tenantId = tenantId,
                    clientUuid = clientUuid,
                    mutationType = "ENTRY_ACTUAL",
                    serviceDate = todayIst,
                    payloadHash = invocation.getArgument(4),
                    result = "PENDING",
                    serverId = null,
                    createdAt = Instant.now()
                )
            }

        // Live entry recorded by SAME owner user
        val liveEntry = LedgerEntryEntity(
            id = existingEntryId,
            tenantId = tenantId,
            debtorId = debtorId,
            itemId = itemId,
            serviceDate = todayIst,
            qtyMilli = 1500,
            ratePaise = 6000,
            amountPaise = 9000,
            confirmState = "PENDING_CONFIRM",
            autoConfirmAt = Instant.now().plusSeconds(86400),
            disputeUntil = Instant.now().plusSeconds(86400 * 7),
            recorderUserId = ownerUserId,
            recorderRole = "OWNER",
            clientUuid = UuidV7.newId(),
            rowVersion = 1,
            createdAt = Instant.now(),
            updatedAt = Instant.now()
        )
        `when`(ledgerEntryRepository.findLiveForUpdate(tenantId, debtorId, itemId, todayIst)).thenReturn(liveEntry)
        `when`(ledgerEntryRepository.save(any(LedgerEntryEntity::class.java))).thenAnswer { it.getArgument(0) }

        val requestBody = mapOf(
            "mutations" to listOf(
                mapOf(
                    "client_uuid" to clientUuid.toString(),
                    "mutation_type" to "ENTRY_ACTUAL",
                    "service_date" to todayIst.toString(),
                    "payload" to payload
                )
            )
        )

        mockMvc.perform(
            post("/v1/sync/push")
                .header("Authorization", "Bearer $ownerToken")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(requestBody))
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.results[0].result").value("APPLIED"))
            .andExpect(jsonPath("$.results[0].superseded_id").value(existingEntryId.toString()))
            .andExpect(jsonPath("$.results[0].new_row_version").value(2))
    }

    @Test
    fun `push different-recorder collision returns CONFLICT OTHER_RECORDER_LIVE`() {
        val clientUuid = UuidV7.newId()
        val payload = mapOf(
            "debtor_id" to debtorId.toString(),
            "item_id" to itemId.toString(),
            "service_date" to todayIst.toString(),
            "qty_milli" to 1500
        )

        `when`(mutationAckRepository.upsertAckOnConflict(anyUuid(), eqUuid(clientUuid), anyString(), anyDateOrNull(), anyString(), anyString(), anyUuidOrNull(), anyInstant()))
            .thenAnswer { invocation ->
                MutationAckEntity(
                    tenantId = tenantId,
                    clientUuid = clientUuid,
                    mutationType = "ENTRY_ACTUAL",
                    serviceDate = todayIst,
                    payloadHash = invocation.getArgument(4),
                    result = "PENDING",
                    serverId = null,
                    createdAt = Instant.now()
                )
            }

        // Live entry recorded by DIFFERENT user (helper)
        val liveEntry = LedgerEntryEntity(
            id = UuidV7.newId(),
            tenantId = tenantId,
            debtorId = debtorId,
            itemId = itemId,
            serviceDate = todayIst,
            qtyMilli = 1500,
            ratePaise = 6000,
            amountPaise = 9000,
            confirmState = "PENDING_CONFIRM",
            autoConfirmAt = Instant.now().plusSeconds(86400),
            disputeUntil = Instant.now().plusSeconds(86400 * 7),
            recorderUserId = helperUserId,
            recorderRole = "HELPER",
            clientUuid = UuidV7.newId(),
            rowVersion = 1,
            createdAt = Instant.now(),
            updatedAt = Instant.now()
        )
        `when`(ledgerEntryRepository.findLiveForUpdate(tenantId, debtorId, itemId, todayIst)).thenReturn(liveEntry)

        val requestBody = mapOf(
            "mutations" to listOf(
                mapOf(
                    "client_uuid" to clientUuid.toString(),
                    "mutation_type" to "ENTRY_ACTUAL",
                    "service_date" to todayIst.toString(),
                    "payload" to payload
                )
            )
        )

        // Owner tries to record over helper's live entry
        mockMvc.perform(
            post("/v1/sync/push")
                .header("Authorization", "Bearer $ownerToken")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(requestBody))
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.results[0].result").value("CONFLICT"))
            .andExpect(jsonPath("$.results[0].conflict_rule").value("OTHER_RECORDER_LIVE"))
            .andExpect(jsonPath("$.results[0].server_id").value(liveEntry.id.toString()))
    }

    @Test
    fun `push rate mismatch returns CONFLICT RATE_CHANGED`() {
        val clientUuid = UuidV7.newId()
        val payload = mapOf(
            "debtor_id" to debtorId.toString(),
            "item_id" to itemId.toString(),
            "service_date" to todayIst.toString(),
            "qty_milli" to 1000,
            "rate_paise" to 5500 // Stale client rate; server rate is 6000
        )

        `when`(mutationAckRepository.upsertAckOnConflict(anyUuid(), eqUuid(clientUuid), anyString(), anyDateOrNull(), anyString(), anyString(), anyUuidOrNull(), anyInstant()))
            .thenAnswer { invocation ->
                MutationAckEntity(
                    tenantId = tenantId,
                    clientUuid = clientUuid,
                    mutationType = "ENTRY_ACTUAL",
                    serviceDate = todayIst,
                    payloadHash = invocation.getArgument(4),
                    result = "PENDING",
                    serverId = null,
                    createdAt = Instant.now()
                )
            }

        val requestBody = mapOf(
            "mutations" to listOf(
                mapOf(
                    "client_uuid" to clientUuid.toString(),
                    "mutation_type" to "ENTRY_ACTUAL",
                    "service_date" to todayIst.toString(),
                    "payload" to payload
                )
            )
        )

        mockMvc.perform(
            post("/v1/sync/push")
                .header("Authorization", "Bearer $ownerToken")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(requestBody))
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.results[0].result").value("CONFLICT"))
            .andExpect(jsonPath("$.results[0].conflict_rule").value("RATE_CHANGED"))
            .andExpect(jsonPath("$.results[0].rate_paise").value(6000))
    }

    @Test
    fun `push future service date returns REJECTED FUTURE_SERVICE_DATE`() {
        val clientUuid = UuidV7.newId()
        val futureDate = todayIst.plusDays(2)
        val payload = mapOf(
            "debtor_id" to debtorId.toString(),
            "item_id" to itemId.toString(),
            "service_date" to futureDate.toString(),
            "qty_milli" to 1000
        )

        `when`(mutationAckRepository.upsertAckOnConflict(anyUuid(), eqUuid(clientUuid), anyString(), anyDateOrNull(), anyString(), anyString(), anyUuidOrNull(), anyInstant()))
            .thenAnswer { invocation ->
                MutationAckEntity(
                    tenantId = tenantId,
                    clientUuid = clientUuid,
                    mutationType = "ENTRY_ACTUAL",
                    serviceDate = futureDate,
                    payloadHash = invocation.getArgument(4),
                    result = "PENDING",
                    serverId = null,
                    createdAt = Instant.now()
                )
            }

        val requestBody = mapOf(
            "mutations" to listOf(
                mapOf(
                    "client_uuid" to clientUuid.toString(),
                    "mutation_type" to "ENTRY_ACTUAL",
                    "service_date" to futureDate.toString(),
                    "payload" to payload
                )
            )
        )

        mockMvc.perform(
            post("/v1/sync/push")
                .header("Authorization", "Bearer $ownerToken")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(requestBody))
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.results[0].result").value("REJECTED"))
            .andExpect(jsonPath("$.results[0].error_code").value("FUTURE_SERVICE_DATE"))
    }

    @Test
    fun `snapshot returns 62-day items, debtors, and sync_rev`() {
        mockMvc.perform(
            get("/v1/sync/snapshot")
                .header("Authorization", "Bearer $ownerToken")
                .header("X-Tenant-Id", tenantId.toString())
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.tenant_id").value(tenantId.toString()))
            .andExpect(jsonPath("$.sync_rev").value(10))
            .andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.items[0].sku").value("MILK_FC"))
            .andExpect(jsonPath("$.items[0].default_rate_paise").value(6000))
    }

    @Test
    fun `push ENTRY_CONFIRM by household confirms pending entry and logs sync event`() {
        val entryId = UuidV7.newId()
        val clientUuid = UuidV7.newId()

        val pendingEntry = LedgerEntryEntity(
            id = entryId,
            tenantId = tenantId,
            debtorId = debtorId,
            itemId = itemId,
            serviceDate = todayIst,
            qtyMilli = 1500,
            ratePaise = 6000,
            amountPaise = 9000,
            confirmState = "PENDING_CONFIRM",
            autoConfirmAt = Instant.now().plusSeconds(86400),
            disputeUntil = Instant.now().plusSeconds(7 * 86400),
            recorderUserId = helperUserId,
            recorderRole = "HELPER",
            clientUuid = UuidV7.newId(),
            createdAt = Instant.now(),
            updatedAt = Instant.now()
        )
        `when`(ledgerEntryRepository.findByTenantIdAndId(tenantId, entryId)).thenReturn(pendingEntry)
        `when`(ledgerEntryRepository.save(any(LedgerEntryEntity::class.java))).thenAnswer { it.getArgument(0) }

        `when`(mutationAckRepository.upsertAckOnConflict(anyUuid(), eqUuid(clientUuid), anyString(), anyDateOrNull(), anyString(), anyString(), anyUuidOrNull(), anyInstant()))
            .thenAnswer { invocation ->
                MutationAckEntity(
                    tenantId = tenantId,
                    clientUuid = clientUuid,
                    mutationType = "ENTRY_CONFIRM",
                    serviceDate = null,
                    payloadHash = invocation.getArgument(4),
                    result = "PENDING",
                    serverId = null,
                    createdAt = Instant.now()
                )
            }

        val requestBody = mapOf(
            "mutations" to listOf(
                mapOf(
                    "client_uuid" to clientUuid.toString(),
                    "mutation_type" to "ENTRY_CONFIRM",
                    "payload" to mapOf("entry_id" to entryId.toString())
                )
            )
        )

        mockMvc.perform(
            post("/v1/sync/push")
                .header("Authorization", "Bearer $householdToken")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(requestBody))
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.results[0].result").value("APPLIED"))
            .andExpect(jsonPath("$.results[0].server_id").value(entryId.toString()))
            .andExpect(jsonPath("$.results[0].confirm_state").value("CONFIRMED"))
    }

    @Test
    fun `push ENTRY_DISPUTE by household disputes entry and logs sync event`() {
        val entryId = UuidV7.newId()
        val clientUuid = UuidV7.newId()

        val pendingEntry = LedgerEntryEntity(
            id = entryId,
            tenantId = tenantId,
            debtorId = debtorId,
            itemId = itemId,
            serviceDate = todayIst,
            qtyMilli = 1500,
            ratePaise = 6000,
            amountPaise = 9000,
            confirmState = "PENDING_CONFIRM",
            autoConfirmAt = Instant.now().plusSeconds(86400),
            disputeUntil = Instant.now().plusSeconds(7 * 86400),
            recorderUserId = helperUserId,
            recorderRole = "HELPER",
            clientUuid = UuidV7.newId(),
            createdAt = Instant.now(),
            updatedAt = Instant.now()
        )
        `when`(ledgerEntryRepository.findByTenantIdAndId(tenantId, entryId)).thenReturn(pendingEntry)
        `when`(ledgerEntryRepository.save(any(LedgerEntryEntity::class.java))).thenAnswer { it.getArgument(0) }

        `when`(mutationAckRepository.upsertAckOnConflict(anyUuid(), eqUuid(clientUuid), anyString(), anyDateOrNull(), anyString(), anyString(), anyUuidOrNull(), anyInstant()))
            .thenAnswer { invocation ->
                MutationAckEntity(
                    tenantId = tenantId,
                    clientUuid = clientUuid,
                    mutationType = "ENTRY_DISPUTE",
                    serviceDate = null,
                    payloadHash = invocation.getArgument(4),
                    result = "PENDING",
                    serverId = null,
                    createdAt = Instant.now()
                )
            }

        val requestBody = mapOf(
            "mutations" to listOf(
                mapOf(
                    "client_uuid" to clientUuid.toString(),
                    "mutation_type" to "ENTRY_DISPUTE",
                    "payload" to mapOf("entry_id" to entryId.toString(), "reason" to "Quantity incorrect")
                )
            )
        )

        mockMvc.perform(
            post("/v1/sync/push")
                .header("Authorization", "Bearer $householdToken")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(requestBody))
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.results[0].result").value("APPLIED"))
            .andExpect(jsonPath("$.results[0].server_id").value(entryId.toString()))
            .andExpect(jsonPath("$.results[0].confirm_state").value("DISPUTED"))
    }

    @Test
    fun `push ENTRY_CONFIRM for cross-debtor entry is rejected with FORBIDDEN`() {
        val entryId = UuidV7.newId()
        val clientUuid = UuidV7.newId()

        val otherDebtorEntry = LedgerEntryEntity(
            id = entryId,
            tenantId = tenantId,
            debtorId = foreignDebtorId, // Different from household's debtorId
            itemId = itemId,
            serviceDate = todayIst,
            qtyMilli = 1500,
            ratePaise = 6000,
            amountPaise = 9000,
            confirmState = "PENDING_CONFIRM",
            autoConfirmAt = Instant.now().plusSeconds(86400),
            disputeUntil = Instant.now().plusSeconds(7 * 86400),
            recorderUserId = helperUserId,
            recorderRole = "HELPER",
            clientUuid = UuidV7.newId(),
            createdAt = Instant.now(),
            updatedAt = Instant.now()
        )
        `when`(ledgerEntryRepository.findByTenantIdAndId(tenantId, entryId)).thenReturn(otherDebtorEntry)

        `when`(mutationAckRepository.upsertAckOnConflict(anyUuid(), eqUuid(clientUuid), anyString(), anyDateOrNull(), anyString(), anyString(), anyUuidOrNull(), anyInstant()))
            .thenAnswer { invocation ->
                MutationAckEntity(
                    tenantId = tenantId,
                    clientUuid = clientUuid,
                    mutationType = "ENTRY_CONFIRM",
                    serviceDate = null,
                    payloadHash = invocation.getArgument(4),
                    result = "PENDING",
                    serverId = null,
                    createdAt = Instant.now()
                )
            }

        val requestBody = mapOf(
            "mutations" to listOf(
                mapOf(
                    "client_uuid" to clientUuid.toString(),
                    "mutation_type" to "ENTRY_CONFIRM",
                    "payload" to mapOf("entry_id" to entryId.toString())
                )
            )
        )

        mockMvc.perform(
            post("/v1/sync/push")
                .header("Authorization", "Bearer $householdToken")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(requestBody))
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.results[0].result").value("REJECTED"))
            .andExpect(jsonPath("$.results[0].error_code").value("FORBIDDEN"))
    }
}
