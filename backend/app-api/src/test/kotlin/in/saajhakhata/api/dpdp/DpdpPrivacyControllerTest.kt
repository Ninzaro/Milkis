package `in`.saajhakhata.api.dpdp

import `in`.saajhakhata.api.BaseApiTest
import `in`.saajhakhata.domain.id.UuidV7
import `in`.saajhakhata.persist.entity.DebtorEntity
import `in`.saajhakhata.persist.entity.ItemEntity
import `in`.saajhakhata.persist.entity.LedgerEntryEntity
import `in`.saajhakhata.persist.entity.TenantEntity
import `in`.saajhakhata.security.jwt.JwtService
import `in`.saajhakhata.security.jwt.RoleClaim
import java.time.Instant
import java.time.LocalDate
import java.util.Optional
import java.util.UUID
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.`when`
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.header
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status

class DpdpPrivacyControllerTest : BaseApiTest() {

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Autowired
    private lateinit var jwtService: JwtService

    private val tenantId = UuidV7.newId()
    private val ownerUserId = UuidV7.newId()
    private val helperUserId = UuidV7.newId()
    private val householdUserId = UuidV7.newId()

    private val ownDebtorId = UuidV7.newId()
    private val foreignDebtorId = UuidV7.newId()
    private val itemId = UuidV7.newId()

    private lateinit var ownerToken: String
    private lateinit var helperToken: String
    private lateinit var householdToken: String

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
            roles = listOf(RoleClaim(tenant_id = tenantId.toString(), role = "HOUSEHOLD", debtor_id = ownDebtorId.toString()))
        )

        `when`(tenantRepository.save(org.mockito.ArgumentMatchers.any(TenantEntity::class.java)))
            .thenAnswer { it.arguments[0] as TenantEntity }
    }

    @Test
    fun `owner can initiate tenant deletion entering 30-day tombstone`() {
        val now = Instant.now()
        val tenant = TenantEntity(
            id = tenantId,
            name = "Verma Dairy",
            vertical = "milk",
            status = "ACTIVE",
            createdAt = now,
            updatedAt = now
        )
        `when`(tenantRepository.findById(tenantId)).thenReturn(Optional.of(tenant))

        mockMvc.perform(
            post("/v1/tenants/delete")
                .header("Authorization", "Bearer $ownerToken")
                .header("X-Tenant-Id", tenantId.toString())
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.status").value("TOMBSTONE"))
            .andExpect(jsonPath("$.tenant_id").value(tenantId.toString()))
            .andExpect(jsonPath("$.tombstone_until").isNotEmpty)
    }

    @Test
    fun `helper and household cannot initiate tenant deletion`() {
        mockMvc.perform(
            post("/v1/tenants/delete")
                .header("Authorization", "Bearer $helperToken")
                .header("X-Tenant-Id", tenantId.toString())
        ).andExpect(status().isForbidden)

        mockMvc.perform(
            post("/v1/tenants/delete")
                .header("Authorization", "Bearer $householdToken")
                .header("X-Tenant-Id", tenantId.toString())
        ).andExpect(status().isForbidden)
    }

    @Test
    fun `owner can cancel active tombstone deletion`() {
        val now = Instant.now()
        val tombstoneTenant = TenantEntity(
            id = tenantId,
            name = "Verma Dairy",
            vertical = "milk",
            status = "TOMBSTONE",
            tombstoneUntil = now.plusSeconds(86400 * 25),
            createdAt = now,
            updatedAt = now
        )
        `when`(tenantRepository.findById(tenantId)).thenReturn(Optional.of(tombstoneTenant))

        mockMvc.perform(
            post("/v1/tenants/cancel-delete")
                .header("Authorization", "Bearer $ownerToken")
                .header("X-Tenant-Id", tenantId.toString())
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.status").value("ACTIVE"))
            .andExpect(jsonPath("$.tenant_id").value(tenantId.toString()))
    }

    @Test
    fun `household can export own ledger history to CSV`() {
        val now = Instant.now()
        val debtor = DebtorEntity(
            id = ownDebtorId,
            tenantId = tenantId,
            primaryMembershipId = UuidV7.newId(),
            name = "Gupta Family",
            createdAt = now,
            updatedAt = now
        )
        `when`(debtorRepository.findByTenantIdAndId(tenantId, ownDebtorId)).thenReturn(debtor)

        val item = ItemEntity(
            id = itemId,
            tenantId = tenantId,
            sku = "COW_MILK_1L",
            name = "Cow Milk (Pure)",
            unitCode = "L",
            stepMilli = 500L,
            defaultRatePaise = 6000L,
            createdAt = now,
            updatedAt = now
        )
        `when`(itemRepository.findAllByTenantId(tenantId)).thenReturn(listOf(item))

        val entry = LedgerEntryEntity(
            id = UuidV7.newId(),
            tenantId = tenantId,
            debtorId = ownDebtorId,
            itemId = itemId,
            serviceDate = LocalDate.parse("2026-09-01"),
            qtyMilli = 1500L, // 1.5 L
            ratePaise = 6000L, // Rs 60.00
            amountPaise = 9000L, // Rs 90.00
            confirmState = "CONFIRMED",
            autoConfirmAt = now,
            disputeUntil = now,
            recorderUserId = ownerUserId,
            recorderRole = "OWNER",
            clientUuid = UuidV7.newId(),
            createdAt = now,
            updatedAt = now
        )
        `when`(ledgerEntryRepository.findAllByTenantIdAndDebtorIdOrderByServiceDateAsc(tenantId, ownDebtorId))
            .thenReturn(listOf(entry))

        mockMvc.perform(
            get("/v1/debtors/$ownDebtorId/export-csv")
                .header("Authorization", "Bearer $householdToken")
                .header("X-Tenant-Id", tenantId.toString())
        ).andExpect(status().isOk)
            .andExpect(header().string("Content-Disposition", "attachment; filename=\"debtor_${ownDebtorId}_ledger.csv\""))
            .andExpect(content().contentType("text/csv;charset=UTF-8"))
            .andExpect(content().string(
                org.hamcrest.Matchers.containsString("Date,Item,Quantity,Rate (Rs),Amount (Rs),Status\n2026-09-01,Cow Milk (Pure),1.5,60.00,90.00,CONFIRMED\n")
            ))
    }

    @Test
    fun `household cannot export another debtor ledger history to CSV`() {
        mockMvc.perform(
            get("/v1/debtors/$foreignDebtorId/export-csv")
                .header("Authorization", "Bearer $householdToken")
                .header("X-Tenant-Id", tenantId.toString())
        ).andExpect(status().isForbidden)
            .andExpect(jsonPath("$.error").value("FOREIGN_DEBTOR_ACCESS"))
    }
}
