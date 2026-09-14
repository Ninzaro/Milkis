package `in`.saajhakhata.api.debtor

import `in`.saajhakhata.api.BaseApiTest
import `in`.saajhakhata.domain.id.UuidV7
import `in`.saajhakhata.persist.entity.AuditEventEntity
import `in`.saajhakhata.persist.entity.DebtorEntity
import `in`.saajhakhata.persist.entity.DebtorItemEntity
import `in`.saajhakhata.persist.entity.ItemEntity
import `in`.saajhakhata.persist.entity.MembershipEntity
import `in`.saajhakhata.persist.entity.PlanEntity
import `in`.saajhakhata.persist.entity.SubscriptionEntity
import `in`.saajhakhata.security.jwt.JwtService
import `in`.saajhakhata.security.jwt.RoleClaim
import java.time.Instant
import java.util.Optional
import java.util.UUID
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentCaptor
import org.mockito.Mockito.`when`
import org.mockito.Mockito.verify
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status

class DebtorContactsTest : BaseApiTest() {

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Autowired
    private lateinit var jwtService: JwtService

    private val tenantId = UuidV7.newId()
    private val ownerUserId = UuidV7.newId()
    private val householdUserId = UuidV7.newId()
    private val debtorId = UuidV7.newId()
    private val membershipId = UuidV7.newId()

    private lateinit var ownerToken: String
    private lateinit var householdToken: String

    private fun eqUuid(uuid: UUID): UUID {
        org.mockito.Mockito.eq(uuid)
        return uuid
    }

    private fun anyPhones(): Collection<String> {
        org.mockito.ArgumentMatchers.any<Collection<String>>()
        return emptyList()
    }

    @BeforeEach
    fun setup() {
        ownerToken = jwtService.createAccessToken(
            userId = ownerUserId,
            phone = "+919876543210",
            roles = listOf(RoleClaim(tenant_id = tenantId.toString(), role = "OWNER"))
        )

        householdToken = jwtService.createAccessToken(
            userId = householdUserId,
            phone = "+919876543212",
            roles = listOf(RoleClaim(tenant_id = tenantId.toString(), role = "HOUSEHOLD", debtor_id = debtorId.toString()))
        )

        val activeSub = SubscriptionEntity(
            id = UuidV7.newId(),
            tenantId = tenantId,
            planId = "trial",
            status = "TRIAL",
            currentPeriodEndsAt = Instant.now().plusSeconds(86400 * 14),
            createdAt = Instant.now(),
            updatedAt = Instant.now()
        )
        `when`(subscriptionRepository.findByTenantId(tenantId)).thenReturn(activeSub)

        val trialPlan = PlanEntity(
            id = "trial",
            name = "Trial",
            pricePaise = 0,
            intervalUnit = "month",
            maxHouseholds = 40,
            maxHelpers = 1,
            createdAt = Instant.now()
        )
        `when`(planRepository.findById("trial")).thenReturn(Optional.of(trialPlan))

        `when`(debtorRepository.save(org.mockito.ArgumentMatchers.any(DebtorEntity::class.java)))
            .thenAnswer { it.arguments[0] as DebtorEntity }
        `when`(membershipRepository.save(org.mockito.ArgumentMatchers.any(MembershipEntity::class.java)))
            .thenAnswer { it.arguments[0] as MembershipEntity }
        `when`(debtorItemRepository.save(org.mockito.ArgumentMatchers.any(DebtorItemEntity::class.java)))
            .thenAnswer { it.arguments[0] as DebtorItemEntity }
    }

    @Test
    fun `listDebtors populates phone sourced from primary_membership_id without debtor phone column`() {
        val now = Instant.now()
        val debtor = DebtorEntity(
            id = debtorId,
            tenantId = tenantId,
            primaryMembershipId = membershipId,
            name = "Aakash Verma",
            routeSeq = 1,
            address = "Flat 101, Galaxy Apts",
            notes = "Ring bell twice",
            createdAt = now,
            updatedAt = now
        )
        val membership = MembershipEntity(
            id = membershipId,
            tenantId = tenantId,
            userId = null,
            phone = "+919876500001",
            role = "HOUSEHOLD",
            status = "ACTIVE",
            createdAt = now,
            updatedAt = now
        )

        `when`(debtorRepository.findAllByTenantIdOrderByRouteSeqAscNameAsc(tenantId)).thenReturn(listOf(debtor))
        `when`(membershipRepository.findAllByTenantId(tenantId)).thenReturn(listOf(membership))

        mockMvc.perform(
            get("/v1/debtors")
                .header("Authorization", "Bearer $ownerToken")
                .header("X-Tenant-Id", tenantId.toString())
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$[0].name").value("Aakash Verma"))
            .andExpect(jsonPath("$[0].phone").value("+919876500001"))
            .andExpect(jsonPath("$[0].route_seq").value(1))
            .andExpect(jsonPath("$[0].address").value("Flat 101, Galaxy Apts"))
            .andExpect(jsonPath("$[0].notes").value("Ring bell twice"))
    }

    @Test
    fun `importContacts normalizes E164, dedupes, enforces plan limit, and audits with count only`() {
        val now = Instant.now()
        `when`(debtorRepository.countByTenantId(tenantId)).thenReturn(5L)
        `when`(debtorRepository.findMaxRouteSeqByTenantId(tenantId)).thenReturn(5)

        // Existing membership in tenant for phone "+919876500001"
        val existingMembership = MembershipEntity(
            id = UuidV7.newId(),
            tenantId = tenantId,
            userId = null,
            phone = "+919876500001",
            role = "HOUSEHOLD",
            status = "ACTIVE",
            createdAt = now,
            updatedAt = now
        )
        val existingDebtor = DebtorEntity(
            id = UuidV7.newId(),
            tenantId = tenantId,
            primaryMembershipId = existingMembership.id,
            name = "Existing Household",
            routeSeq = 1,
            createdAt = now,
            updatedAt = now
        )

        `when`(membershipRepository.findAllByTenantIdAndPhoneIn(eqUuid(tenantId), anyPhones()))
            .thenReturn(listOf(existingMembership))
        `when`(debtorRepository.findByTenantIdAndPrimaryMembershipId(tenantId, existingMembership.id))
            .thenReturn(existingDebtor)

        // Request with:
        // 1. Valid new contact: "Ramesh" with "09876500002" -> "+919876500002"
        // 2. Duplicate contact: "Suresh" with "+91 98765 00001" -> "+919876500001" (already exists)
        // 3. Invalid contact: "Invalid" with "12345" -> discarded
        val requestBody = """
            {
                "contacts": [
                    { "name": "Ramesh Patel", "phones": ["09876500002"] },
                    { "name": "Suresh Kumar", "phones": ["+91 98765 00001"] },
                    { "name": "Invalid Person", "phones": ["12345", "landline-011223344"] }
                ]
            }
        """.trimIndent()

        mockMvc.perform(
            post("/v1/debtors/import-contacts")
                .header("Authorization", "Bearer $ownerToken")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(requestBody)
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.imported_count").value(1))
            .andExpect(jsonPath("$.skipped_count").value(2))

        // Verify audit event only logged counts, never phone numbers!
        val auditCaptor = ArgumentCaptor.forClass(AuditEventEntity::class.java)
        verify(auditEventRepository).save(auditCaptor.capture())
        val audit = auditCaptor.value
        assertThat(audit.action).isEqualTo("CONTACTS_IMPORT")
        assertThat(audit.details).contains("\"imported_count\":1")
        assertThat(audit.details).contains("\"skipped_count\":2")
        assertThat(audit.details).doesNotContain("9876500002")
        assertThat(audit.details).doesNotContain("9876500001")
    }

    @Test
    fun `importContacts rejects with 403 PLAN_LIMIT when import exceeds plan cap`() {
        // Plan max is 40, current is 39, trying to import 2 new contacts
        `when`(debtorRepository.countByTenantId(tenantId)).thenReturn(39L)
        `when`(debtorRepository.findMaxRouteSeqByTenantId(tenantId)).thenReturn(39)
        `when`(membershipRepository.findAllByTenantIdAndPhoneIn(eqUuid(tenantId), anyPhones()))
            .thenReturn(emptyList())

        val requestBody = """
            {
                "contacts": [
                    { "name": "Contact One", "phones": ["9876500011"] },
                    { "name": "Contact Two", "phones": ["9876500012"] }
                ]
            }
        """.trimIndent()

        mockMvc.perform(
            post("/v1/debtors/import-contacts")
                .header("Authorization", "Bearer $ownerToken")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(requestBody)
        ).andExpect(status().isForbidden)
            .andExpect(jsonPath("$.error").value("PLAN_LIMIT"))
    }

    @Test
    fun `owner can update route sequence via PATCH`() {
        val now = Instant.now()
        val debtor = DebtorEntity(
            id = debtorId,
            tenantId = tenantId,
            primaryMembershipId = membershipId,
            name = "Test Household",
            routeSeq = 3,
            createdAt = now,
            updatedAt = now
        )
        `when`(debtorRepository.findByTenantIdAndId(tenantId, debtorId)).thenReturn(debtor)
        val membership = MembershipEntity(
            id = membershipId,
            tenantId = tenantId,
            userId = null,
            phone = "+919876543212",
            role = "HOUSEHOLD",
            status = "ACTIVE",
            createdAt = now,
            updatedAt = now
        )
        `when`(membershipRepository.findById(membershipId)).thenReturn(Optional.of(membership))

        mockMvc.perform(
            patch("/v1/debtors/$debtorId/route-seq")
                .header("Authorization", "Bearer $ownerToken")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{ "route_seq": 10 }""")
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.route_seq").value(10))
    }

    @Test
    fun `owner can set custom debtor rate and default qty via PUT`() {
        val itemId = UuidV7.newId()
        val now = Instant.now()
        val debtor = DebtorEntity(
            id = debtorId,
            tenantId = tenantId,
            primaryMembershipId = membershipId,
            name = "Test Household",
            routeSeq = 1,
            createdAt = now,
            updatedAt = now
        )
        val item = ItemEntity(
            id = itemId,
            tenantId = tenantId,
            sku = "milk",
            name = "Milk",
            unitCode = "L",
            stepMilli = 500L,
            defaultRatePaise = 6000L,
            createdAt = now,
            updatedAt = now
        )
        `when`(debtorRepository.findByTenantIdAndId(tenantId, debtorId)).thenReturn(debtor)
        `when`(itemRepository.findByTenantIdAndId(tenantId, itemId)).thenReturn(item)
        `when`(debtorItemRepository.findByTenantIdAndDebtorIdAndItemId(tenantId, debtorId, itemId)).thenReturn(null)

        mockMvc.perform(
            put("/v1/debtors/$debtorId/items/$itemId")
                .header("Authorization", "Bearer $ownerToken")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""{ "rate_paise": 6500, "default_qty_milli": 1500 }""")
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.debtor_id").value(debtorId.toString()))
            .andExpect(jsonPath("$.item_id").value(itemId.toString()))
            .andExpect(jsonPath("$.rate_paise").value(6500))
            .andExpect(jsonPath("$.default_qty_milli").value(1500))
    }

    @Test
    fun `listDebtorItems returns custom rates for debtor`() {
        val itemId = UuidV7.newId()
        val now = Instant.now()
        val debtor = DebtorEntity(
            id = debtorId,
            tenantId = tenantId,
            primaryMembershipId = membershipId,
            name = "Test Household",
            routeSeq = 1,
            createdAt = now,
            updatedAt = now
        )
        val debtorItem = DebtorItemEntity(
            id = UuidV7.newId(),
            tenantId = tenantId,
            debtorId = debtorId,
            itemId = itemId,
            defaultQtyMilli = 2000L,
            ratePaise = 6200L,
            createdAt = now,
            updatedAt = now
        )
        `when`(debtorRepository.findByTenantIdAndId(tenantId, debtorId)).thenReturn(debtor)
        `when`(debtorItemRepository.findAllByTenantIdAndDebtorId(tenantId, debtorId)).thenReturn(listOf(debtorItem))

        mockMvc.perform(
            get("/v1/debtors/$debtorId/items")
                .header("Authorization", "Bearer $householdToken")
                .header("X-Tenant-Id", tenantId.toString())
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$[0].debtor_id").value(debtorId.toString()))
            .andExpect(jsonPath("$[0].rate_paise").value(6200))
            .andExpect(jsonPath("$[0].default_qty_milli").value(2000))
    }
}
