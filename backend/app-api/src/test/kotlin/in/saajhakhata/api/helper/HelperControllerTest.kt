package `in`.saajhakhata.api.helper

import `in`.saajhakhata.api.BaseApiTest
import `in`.saajhakhata.domain.id.UuidV7
import `in`.saajhakhata.persist.entity.MembershipEntity
import `in`.saajhakhata.persist.entity.PlanEntity
import `in`.saajhakhata.persist.entity.SubscriptionEntity
import `in`.saajhakhata.persist.entity.TenantEntity
import `in`.saajhakhata.security.jwt.JwtService
import `in`.saajhakhata.security.jwt.RoleClaim
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.Instant
import java.util.Optional
import java.util.UUID

class HelperControllerTest : BaseApiTest() {

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Autowired
    private lateinit var jwtService: JwtService

    private val tenantId = UuidV7.newId()
    private val ownerUserId = UuidV7.newId()
    private val helperUserId = UuidV7.newId()
    private lateinit var ownerToken: String
    private lateinit var helperToken: String

    @BeforeEach
    fun setUp() {
        ownerToken = jwtService.createAccessToken(
            userId = ownerUserId,
            phone = "+919876500000",
            roles = listOf(RoleClaim(tenant_id = tenantId.toString(), role = "OWNER"))
        )
        helperToken = jwtService.createAccessToken(
            userId = helperUserId,
            phone = "+919876500001",
            roles = listOf(RoleClaim(tenant_id = tenantId.toString(), role = "HELPER"))
        )

        // Mock active tenant
        val now = Instant.now()
        val tenant = TenantEntity(
            id = tenantId,
            name = "Test Dairy",
            vertical = "milk",
            helperCanCash = true,
            createdAt = now,
            updatedAt = now
        )
        `when`(tenantRepository.findById(tenantId)).thenReturn(Optional.of(tenant))

        // Mock subscription & plan with maxHelpers = 2
        val plan = PlanEntity(
            id = "starter",
            name = "Starter",
            pricePaise = 29900,
            intervalUnit = "month",
            maxHouseholds = 40,
            maxHelpers = 2,
            createdAt = now
        )
        val subscription = SubscriptionEntity(
            id = UUID.randomUUID(),
            tenantId = tenantId,
            planId = "starter",
            status = "ACTIVE",
            currentPeriodEndsAt = now.plusSeconds(86400 * 30),
            createdAt = now,
            updatedAt = now
        )
        `when`(subscriptionRepository.findByTenantId(tenantId)).thenReturn(subscription)
        `when`(planRepository.findById("starter")).thenReturn(Optional.of(plan))
        `when`(membershipRepository.save(org.mockito.ArgumentMatchers.any())).thenAnswer { it.arguments[0] }
    }

    @Test
    fun `owner can list helpers`() {
        val now = Instant.now()
        val helper = MembershipEntity(
            id = UUID.randomUUID(),
            tenantId = tenantId,
            userId = helperUserId,
            phone = "+919876500001",
            role = "HELPER",
            status = "ACTIVE",
            createdAt = now,
            updatedAt = now
        )
        `when`(membershipRepository.findAllByTenantIdAndRole(tenantId, "HELPER")).thenReturn(listOf(helper))

        mockMvc.perform(
            get("/v1/helpers")
                .header("Authorization", "Bearer $ownerToken")
                .header("X-Tenant-Id", tenantId.toString())
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].phone").value("+919876500001"))
            .andExpect(jsonPath("$[0].role").value("HELPER"))
            .andExpect(jsonPath("$[0].status").value("ACTIVE"))
    }

    @Test
    fun `owner can invite helper successfully`() {
        `when`(membershipRepository.countByTenantIdAndRoleAndStatus(tenantId, "HELPER", "ACTIVE")).thenReturn(0L)
        `when`(membershipRepository.findByTenantIdAndPhoneAndRole(tenantId, "+919876512345", "HELPER")).thenReturn(null)
        `when`(appUserRepository.findByPhone("+919876512345")).thenReturn(null)

        val body = """
            {
                "phone": "9876512345",
                "name": "Ramesh Staff"
            }
        """.trimIndent()

        mockMvc.perform(
            post("/v1/helpers")
                .header("Authorization", "Bearer $ownerToken")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
        ).andExpect(status().isCreated)
            .andExpect(jsonPath("$.phone").value("+919876512345"))
            .andExpect(jsonPath("$.role").value("HELPER"))
            .andExpect(jsonPath("$.status").value("ACTIVE"))
            .andExpect(jsonPath("$.name").value("Ramesh Staff"))
    }

    @Test
    fun `inviting helper when plan cap is reached returns 403 PLAN_LIMIT`() {
        // Plan maxHelpers is 2, current is 2
        `when`(membershipRepository.countByTenantIdAndRoleAndStatus(tenantId, "HELPER", "ACTIVE")).thenReturn(2L)
        `when`(membershipRepository.findByTenantIdAndPhoneAndRole(tenantId, "+919876512345", "HELPER")).thenReturn(null)

        val body = """{ "phone": "9876512345" }"""

        mockMvc.perform(
            post("/v1/helpers")
                .header("Authorization", "Bearer $ownerToken")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
        ).andExpect(status().isForbidden)
            .andExpect(jsonPath("$.error").value("PLAN_LIMIT"))
    }

    @Test
    fun `inviting already active helper returns 409 Conflict`() {
        val existing = MembershipEntity(
            id = UUID.randomUUID(),
            tenantId = tenantId,
            userId = null,
            phone = "+919876512345",
            role = "HELPER",
            status = "ACTIVE",
            createdAt = Instant.now(),
            updatedAt = Instant.now()
        )
        `when`(membershipRepository.findByTenantIdAndPhoneAndRole(tenantId, "+919876512345", "HELPER")).thenReturn(existing)

        val body = """{ "phone": "9876512345" }"""

        mockMvc.perform(
            post("/v1/helpers")
                .header("Authorization", "Bearer $ownerToken")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
        ).andExpect(status().isConflict)
    }

    @Test
    fun `owner can revoke helper access`() {
        val helperId = UUID.randomUUID()
        val helper = MembershipEntity(
            id = helperId,
            tenantId = tenantId,
            userId = helperUserId,
            phone = "+919876500001",
            role = "HELPER",
            status = "ACTIVE",
            createdAt = Instant.now(),
            updatedAt = Instant.now()
        )
        `when`(membershipRepository.findById(helperId)).thenReturn(Optional.of(helper))
        `when`(membershipRepository.save(org.mockito.ArgumentMatchers.any(MembershipEntity::class.java))).thenAnswer { it.arguments[0] }

        mockMvc.perform(
            post("/v1/helpers/$helperId/revoke")
                .header("Authorization", "Bearer $ownerToken")
                .header("X-Tenant-Id", tenantId.toString())
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.status").value("REVOKED"))
    }

    @Test
    fun `helper cannot invite another helper`() {
        val body = """{ "phone": "9876599999" }"""
        mockMvc.perform(
            post("/v1/helpers")
                .header("Authorization", "Bearer $helperToken")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
        ).andExpect(status().isForbidden)
    }

    @Test
    fun `owner can toggle helper_can_cash via PATCH tenants settings`() {
        val body = """{ "helper_can_cash": false }"""

        mockMvc.perform(
            patch("/v1/tenants/settings")
                .header("Authorization", "Bearer $ownerToken")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.helper_can_cash").value(false))
    }
}
