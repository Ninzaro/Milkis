package `in`.saajhakhata.api.ledger

import com.fasterxml.jackson.databind.ObjectMapper
import `in`.saajhakhata.api.BaseApiTest
import `in`.saajhakhata.domain.id.UuidV7
import `in`.saajhakhata.persist.entity.DebtorEntity
import `in`.saajhakhata.persist.entity.ItemEntity
import `in`.saajhakhata.persist.entity.LedgerEntryEntity
import `in`.saajhakhata.persist.entity.TenantEntity
import `in`.saajhakhata.security.jwt.JwtService
import `in`.saajhakhata.security.jwt.RoleClaim
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.`when`
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Optional
import java.util.UUID

class LedgerStateMachineIntegrationTest : BaseApiTest() {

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
        `when`(debtorItemRepository.findByTenantIdAndDebtorIdAndItemId(tenantId, debtorId, itemId)).thenReturn(null)
    }

    private fun createLiveEntry(
        entryId: UUID = UuidV7.newId(),
        debtor: UUID = debtorId,
        confirmState: String = "PENDING_CONFIRM",
        disputeCount: Int = 0,
        disputeUntil: Instant = Instant.now().plus(Duration.ofDays(7)),
        qtyMilli: Long = 1500L,
        ratePaise: Long = 6000L,
        recorderUserId: UUID = helperUserId,
        recorderRole: String = "HELPER"
    ): LedgerEntryEntity {
        return LedgerEntryEntity(
            id = entryId,
            tenantId = tenantId,
            debtorId = debtor,
            itemId = itemId,
            serviceDate = todayIst,
            qtyMilli = qtyMilli,
            ratePaise = ratePaise,
            amountPaise = (qtyMilli * ratePaise + 500L) / 1000L,
            confirmState = confirmState,
            autoConfirmAt = Instant.now().plus(Duration.ofDays(1)),
            disputeUntil = disputeUntil,
            confirmedVia = null,
            disputeCount = disputeCount,
            supersedesId = null,
            recorderUserId = recorderUserId,
            recorderRole = recorderRole,
            clientUuid = UuidV7.newId(),
            rowVersion = 1,
            createdAt = Instant.now(),
            updatedAt = Instant.now()
        )
    }

    @Test
    fun `confirm bare confirm sets confirm_state CONFIRMED and confirmed_via TAP`() {
        val entry = createLiveEntry()
        `when`(ledgerEntryRepository.findByTenantIdAndId(tenantId, entry.id)).thenReturn(entry)
        `when`(ledgerEntryRepository.save(org.mockito.ArgumentMatchers.any(LedgerEntryEntity::class.java))).thenAnswer { it.getArgument(0) }

        mockMvc.perform(
            post("/v1/entries/${entry.id}/confirm")
                .header("Authorization", "Bearer $householdToken")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.entry_id").value(entry.id.toString()))
            .andExpect(jsonPath("$.confirm_state").value("CONFIRMED"))
            .andExpect(jsonPath("$.confirmed").value(true))
            .andExpect(jsonPath("$.intent_created").value(false))
    }

    @Test
    fun `confirm with delta le 1 milli confirms entry`() {
        val entry = createLiveEntry(qtyMilli = 1500L)
        `when`(ledgerEntryRepository.findByTenantIdAndId(tenantId, entry.id)).thenReturn(entry)
        `when`(ledgerEntryRepository.save(org.mockito.ArgumentMatchers.any(LedgerEntryEntity::class.java))).thenAnswer { it.getArgument(0) }

        val body = mapOf("qty_milli" to 1501L) // delta = 1 milli

        mockMvc.perform(
            post("/v1/entries/${entry.id}/confirm")
                .header("Authorization", "Bearer $householdToken")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body))
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.confirm_state").value("CONFIRMED"))
            .andExpect(jsonPath("$.confirmed").value(true))
    }

    @Test
    fun `confirm with delta gt 1 milli creates Intent and keeps state PENDING_CONFIRM`() {
        val entry = createLiveEntry(qtyMilli = 1500L)
        `when`(ledgerEntryRepository.findByTenantIdAndId(tenantId, entry.id)).thenReturn(entry)
        `when`(intentRepository.save(org.mockito.ArgumentMatchers.any())).thenAnswer { it.getArgument(0) }

        val body = mapOf("qty_milli" to 2000L) // delta = 500 milli (e.g. user says 2L instead of 1.5L)

        mockMvc.perform(
            post("/v1/entries/${entry.id}/confirm")
                .header("Authorization", "Bearer $householdToken")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body))
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.confirm_state").value("PENDING_CONFIRM"))
            .andExpect(jsonPath("$.confirmed").value(false))
            .andExpect(jsonPath("$.intent_created").value(true))
    }

    @Test
    fun `dispute in window sets DISPUTED and increments dispute_count`() {
        val entry = createLiveEntry(confirmState = "CONFIRMED", disputeCount = 0)
        `when`(ledgerEntryRepository.findByTenantIdAndId(tenantId, entry.id)).thenReturn(entry)
        `when`(ledgerEntryRepository.save(org.mockito.ArgumentMatchers.any(LedgerEntryEntity::class.java))).thenAnswer { it.getArgument(0) }

        mockMvc.perform(
            post("/v1/entries/${entry.id}/dispute")
                .header("Authorization", "Bearer $householdToken")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("reason" to "wrong_qty")))
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.entry_id").value(entry.id.toString()))
            .andExpect(jsonPath("$.confirm_state").value("DISPUTED"))
            .andExpect(jsonPath("$.dispute_count").value(1))
    }

    @Test
    fun `dispute second attempt is rejected with 400`() {
        // Entry already disputed once
        val entry = createLiveEntry(confirmState = "CONFIRMED", disputeCount = 1)
        `when`(ledgerEntryRepository.findByTenantIdAndId(tenantId, entry.id)).thenReturn(entry)

        mockMvc.perform(
            post("/v1/entries/${entry.id}/dispute")
                .header("Authorization", "Bearer $householdToken")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
        ).andExpect(status().isBadRequest)
    }

    @Test
    fun `dispute outside window is rejected with 400`() {
        // Window expired in the past
        val entry = createLiveEntry(
            confirmState = "CONFIRMED",
            disputeCount = 0,
            disputeUntil = Instant.now().minus(Duration.ofDays(1))
        )
        `when`(ledgerEntryRepository.findByTenantIdAndId(tenantId, entry.id)).thenReturn(entry)

        mockMvc.perform(
            post("/v1/entries/${entry.id}/dispute")
                .header("Authorization", "Bearer $householdToken")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
        ).andExpect(status().isBadRequest)
    }

    @Test
    fun `resolve dispute accept sets confirm_state VOIDED`() {
        val entry = createLiveEntry(confirmState = "DISPUTED", disputeCount = 1)
        `when`(ledgerEntryRepository.findByTenantIdAndId(tenantId, entry.id)).thenReturn(entry)
        `when`(ledgerEntryRepository.save(org.mockito.ArgumentMatchers.any(LedgerEntryEntity::class.java))).thenAnswer { it.getArgument(0) }

        mockMvc.perform(
            post("/v1/entries/${entry.id}/resolve")
                .header("Authorization", "Bearer $ownerToken")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("action" to "accept")))
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.confirm_state").value("VOIDED"))
    }

    @Test
    fun `resolve dispute reject sets confirm_state CONFIRMED and confirmed_via VENDOR_REJECT`() {
        val entry = createLiveEntry(confirmState = "DISPUTED", disputeCount = 1)
        `when`(ledgerEntryRepository.findByTenantIdAndId(tenantId, entry.id)).thenReturn(entry)
        `when`(ledgerEntryRepository.save(org.mockito.ArgumentMatchers.any(LedgerEntryEntity::class.java))).thenAnswer { it.getArgument(0) }

        mockMvc.perform(
            post("/v1/entries/${entry.id}/resolve")
                .header("Authorization", "Bearer $ownerToken")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("action" to "reject")))
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.confirm_state").value("CONFIRMED"))
            .andExpect(jsonPath("$.confirmed_via").value("VENDOR_REJECT"))
    }

    @Test
    fun `resolve dispute by helper is forbidden 403`() {
        val entry = createLiveEntry(confirmState = "DISPUTED", disputeCount = 1)
        `when`(ledgerEntryRepository.findByTenantIdAndId(tenantId, entry.id)).thenReturn(entry)

        mockMvc.perform(
            post("/v1/entries/${entry.id}/resolve")
                .header("Authorization", "Bearer $helperToken")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("action" to "accept")))
        ).andExpect(status().isForbidden)
    }

    @Test
    fun `correct entry by owner sets old row VOIDED and inserts new row in 1 TX`() {
        val entry = createLiveEntry(confirmState = "PENDING_CONFIRM", qtyMilli = 1500L)
        `when`(ledgerEntryRepository.findByTenantIdAndId(tenantId, entry.id)).thenReturn(entry)
        `when`(ledgerEntryRepository.save(org.mockito.ArgumentMatchers.any(LedgerEntryEntity::class.java))).thenAnswer { it.getArgument(0) }

        val body = mapOf("qty_milli" to 2000L)

        mockMvc.perform(
            post("/v1/entries/${entry.id}/correct")
                .header("Authorization", "Bearer $ownerToken")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body))
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.old_entry_id").value(entry.id.toString()))
            .andExpect(jsonPath("$.confirm_state").value("PENDING_CONFIRM"))
            .andExpect(jsonPath("$.qty_milli").value(2000))
            .andExpect(jsonPath("$.amount_paise").value(12000)) // 2.0L * 60.00 = 120.00
    }

    @Test
    fun `correct entry by helper is forbidden 403`() {
        val entry = createLiveEntry()
        `when`(ledgerEntryRepository.findByTenantIdAndId(tenantId, entry.id)).thenReturn(entry)

        mockMvc.perform(
            post("/v1/entries/${entry.id}/correct")
                .header("Authorization", "Bearer $helperToken")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("qty_milli" to 2000L)))
        ).andExpect(status().isForbidden)
    }

    @Test
    fun `takeover keep mine requires qty_milli 422 if missing, supersedes live row and inserts owner actual`() {
        val liveEntry = createLiveEntry(recorderUserId = helperUserId, recorderRole = "HELPER")
        `when`(ledgerEntryRepository.findByTenantIdAndId(tenantId, liveEntry.id)).thenReturn(liveEntry)
        `when`(ledgerEntryRepository.save(org.mockito.ArgumentMatchers.any(LedgerEntryEntity::class.java))).thenAnswer { it.getArgument(0) }

        // Missing qty_milli -> 422
        mockMvc.perform(
            post("/v1/entries/${liveEntry.id}/takeover")
                .header("Authorization", "Bearer $ownerToken")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("keep" to "mine")))
        ).andExpect(status().isUnprocessableEntity)

        // Provided qty_milli -> 200 OK
        mockMvc.perform(
            post("/v1/entries/${liveEntry.id}/takeover")
                .header("Authorization", "Bearer $ownerToken")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("keep" to "mine", "qty_milli" to 2000L)))
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.keep").value("mine"))
            .andExpect(jsonPath("$.confirm_state").value("PENDING_CONFIRM"))
            .andExpect(jsonPath("$.amount_paise").value(12000))
    }

    @Test
    fun `takeover keep theirs retains live row and ignores qty_milli`() {
        val liveEntry = createLiveEntry(recorderUserId = helperUserId, recorderRole = "HELPER")
        `when`(ledgerEntryRepository.findByTenantIdAndId(tenantId, liveEntry.id)).thenReturn(liveEntry)

        mockMvc.perform(
            post("/v1/entries/${liveEntry.id}/takeover")
                .header("Authorization", "Bearer $ownerToken")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("keep" to "theirs", "qty_milli" to 9999L)))
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.keep").value("theirs"))
            .andExpect(jsonPath("$.live_entry_id").value(liveEntry.id.toString()))
    }

    @Test
    fun `takeover by helper is forbidden 403`() {
        val liveEntry = createLiveEntry()
        `when`(ledgerEntryRepository.findByTenantIdAndId(tenantId, liveEntry.id)).thenReturn(liveEntry)

        mockMvc.perform(
            post("/v1/entries/${liveEntry.id}/takeover")
                .header("Authorization", "Bearer $helperToken")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(mapOf("keep" to "mine", "qty_milli" to 1500L)))
        ).andExpect(status().isForbidden)
    }

    @Test
    fun `create skip window span le 60 days succeeds and span gt 60 days is rejected 400`() {
        `when`(skipWindowRepository.save(org.mockito.ArgumentMatchers.any())).thenAnswer { it.getArgument(0) }

        // Valid 7-day skip
        val validBody = mapOf(
            "from_date" to todayIst.toString(),
            "to_date" to todayIst.plusDays(7).toString(),
            "note" to "Going out of station"
        )
        mockMvc.perform(
            post("/v1/debtors/$debtorId/skips")
                .header("Authorization", "Bearer $householdToken")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(validBody))
        ).andExpect(status().isCreated)
            .andExpect(jsonPath("$.debtor_id").value(debtorId.toString()))
            .andExpect(jsonPath("$.note").value("Going out of station"))

        // Invalid 65-day skip
        val excessiveBody = mapOf(
            "from_date" to todayIst.toString(),
            "to_date" to todayIst.plusDays(65).toString()
        )
        mockMvc.perform(
            post("/v1/debtors/$debtorId/skips")
                .header("Authorization", "Bearer $householdToken")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(excessiveBody))
        ).andExpect(status().isBadRequest)
    }

    @Test
    fun `create intent in allowed 14-day window succeeds and gt 14 days is rejected 400`() {
        `when`(intentRepository.findByTenantIdAndDebtorIdAndItemIdAndServiceDate(tenantId, debtorId, itemId, todayIst.plusDays(2)))
            .thenReturn(null)
        `when`(intentRepository.save(org.mockito.ArgumentMatchers.any())).thenAnswer { it.getArgument(0) }

        // Valid intent for today + 2
        val validBody = mapOf(
            "item_id" to itemId.toString(),
            "service_date" to todayIst.plusDays(2).toString(),
            "qty_milli" to 2000L
        )
        mockMvc.perform(
            post("/v1/debtors/$debtorId/intents")
                .header("Authorization", "Bearer $householdToken")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(validBody))
        ).andExpect(status().isCreated)
            .andExpect(jsonPath("$.qty_milli").value(2000))

        // Invalid intent for today + 20
        val invalidBody = mapOf(
            "item_id" to itemId.toString(),
            "service_date" to todayIst.plusDays(20).toString(),
            "qty_milli" to 2000L
        )
        mockMvc.perform(
            post("/v1/debtors/$debtorId/intents")
                .header("Authorization", "Bearer $householdToken")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(invalidBody))
        ).andExpect(status().isBadRequest)
    }

    @Test
    fun `cross-debtor IDOR protection rejects household confirming or disputing foreign debtor entry`() {
        val foreignEntry = createLiveEntry(debtor = foreignDebtorId)
        `when`(ledgerEntryRepository.findByTenantIdAndId(tenantId, foreignEntry.id)).thenReturn(foreignEntry)

        mockMvc.perform(
            post("/v1/entries/${foreignEntry.id}/confirm")
                .header("Authorization", "Bearer $householdToken")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
        ).andExpect(status().isForbidden)

        mockMvc.perform(
            post("/v1/entries/${foreignEntry.id}/dispute")
                .header("Authorization", "Bearer $householdToken")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
        ).andExpect(status().isForbidden)
    }
}
