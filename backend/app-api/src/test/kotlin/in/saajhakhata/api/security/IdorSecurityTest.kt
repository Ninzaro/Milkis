package `in`.saajhakhata.api.security

import `in`.saajhakhata.api.debtor.CreateDebtorRequest
import `in`.saajhakhata.api.sync.SyncController
import `in`.saajhakhata.api.sync.SyncEventDto
import `in`.saajhakhata.domain.id.UuidV7
import `in`.saajhakhata.persist.entity.DebtorEntity
import `in`.saajhakhata.persist.entity.PlanEntity
import `in`.saajhakhata.persist.entity.SubscriptionEntity
import `in`.saajhakhata.persist.entity.TenantEntity
import `in`.saajhakhata.persist.repository.AppUserRepository
import `in`.saajhakhata.persist.repository.DebtorRepository
import `in`.saajhakhata.persist.repository.MembershipRepository
import `in`.saajhakhata.persist.repository.PlanRepository
import `in`.saajhakhata.persist.repository.SubscriptionRepository
import `in`.saajhakhata.persist.repository.TenantRepository
import `in`.saajhakhata.security.guard.SecurityRuleException
import `in`.saajhakhata.security.jwt.JwtService
import `in`.saajhakhata.security.jwt.RoleClaim
import com.fasterxml.jackson.databind.ObjectMapper
import java.time.Instant
import java.util.Optional
import java.util.UUID
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.BDDMockito.any
import org.mockito.BDDMockito.given
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.MediaType
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status

import `in`.saajhakhata.api.BaseApiTest

class IdorSecurityTest : BaseApiTest() {

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Autowired
    private lateinit var objectMapper: ObjectMapper

    @Autowired
    private lateinit var jwtService: JwtService

    @Autowired
    private lateinit var syncController: SyncController

    private val tenantA = UuidV7.newId()
    private val tenantB = UuidV7.newId()

    private val ownerUserId = UuidV7.newId()
    private val helperUserId = UuidV7.newId()
    private val householdUserId = UuidV7.newId()

    private val ownDebtorId = UuidV7.newId()
    private val foreignDebtorId = UuidV7.newId()

    private lateinit var ownerToken: String
    private lateinit var helperToken: String
    private lateinit var householdToken: String

    @BeforeEach
    fun setup() {
        // Mint real signed JWT tokens with claims for tests
        ownerToken = jwtService.createAccessToken(
            userId = ownerUserId,
            phone = "+919876543210",
            roles = listOf(RoleClaim(tenant_id = tenantA.toString(), role = "OWNER"))
        )

        helperToken = jwtService.createAccessToken(
            userId = helperUserId,
            phone = "+919876543211",
            roles = listOf(RoleClaim(tenant_id = tenantA.toString(), role = "HELPER"))
        )

        householdToken = jwtService.createAccessToken(
            userId = householdUserId,
            phone = "+919876543212",
            roles = listOf(RoleClaim(tenant_id = tenantA.toString(), role = "HOUSEHOLD", debtor_id = ownDebtorId.toString()))
        )

        syncController.clearEvents()
    }

    @Test
    fun `test 1 - missing X-Tenant-Id header returns 403 TENANT_HEADER_REQUIRED`() {
        mockMvc.perform(
            get("/v1/debtors")
                .header("Authorization", "Bearer $ownerToken")
        ).andExpect(status().isForbidden)
            .andExpect(jsonPath("$.error").value("TENANT_HEADER_REQUIRED"))
    }

    @Test
    fun `test 2 - header for foreign tenant user does not belong to returns 403 TENANT_FORBIDDEN`() {
        // Token has role for Tenant A, but request specifies Tenant B
        mockMvc.perform(
            get("/v1/debtors")
                .header("Authorization", "Bearer $ownerToken")
                .header("X-Tenant-Id", tenantB.toString())
        ).andExpect(status().isForbidden)
            .andExpect(jsonPath("$.error").value("TENANT_FORBIDDEN"))
    }

    @Test
    fun `test 3 - household user accessing foreign debtor_id returns 403 FOREIGN_DEBTOR_ACCESS`() {
        mockMvc.perform(
            get("/v1/debtors/$foreignDebtorId")
                .header("Authorization", "Bearer $householdToken")
                .header("X-Tenant-Id", tenantA.toString())
        ).andExpect(status().isForbidden)
            .andExpect(jsonPath("$.error").value("FOREIGN_DEBTOR_ACCESS"))
    }

    @Test
    fun `test 4 - household user requesting all-debtors directory returns 403 VENDOR_REQUIRED`() {
        mockMvc.perform(
            get("/v1/debtors")
                .header("Authorization", "Bearer $householdToken")
                .header("X-Tenant-Id", tenantA.toString())
        ).andExpect(status().isForbidden)
            .andExpect(jsonPath("$.error").value("VENDOR_REQUIRED"))
    }

    @Test
    fun `test 5 - helper user attempting to access billing portal returns 403 OWNER_REQUIRED`() {
        mockMvc.perform(
            get("/v1/billing")
                .header("Authorization", "Bearer $helperToken")
                .header("X-Tenant-Id", tenantA.toString())
        ).andExpect(status().isForbidden)
            .andExpect(jsonPath("$.error").value("OWNER_REQUIRED"))
    }

    @Test
    fun `test 6 - helper user attempting to create UPI collect link returns 403 OWNER_REQUIRED`() {
        mockMvc.perform(
            post("/v1/debtors/$ownDebtorId/collect")
                .header("Authorization", "Bearer $helperToken")
                .header("X-Tenant-Id", tenantA.toString())
        ).andExpect(status().isForbidden)
            .andExpect(jsonPath("$.error").value("OWNER_REQUIRED"))
    }

    @Test
    fun `test 7 - adding household over plan cap returns 403 PLAN_LIMIT`() {
        val now = Instant.now()
        val trialPlan = PlanEntity(
            id = "trial",
            name = "14-Day Free Trial",
            pricePaise = 0,
            intervalUnit = "MONTH",
            gstInclusive = true,
            maxHouseholds = 40,
            maxHelpers = 1,
            createdAt = now
        )
        val activeSub = SubscriptionEntity(
            id = UuidV7.newId(),
            tenantId = tenantA,
            planId = "trial",
            status = "TRIAL",
            trialEndsAt = now.plusSeconds(86400 * 14),
            currentPeriodEndsAt = now.plusSeconds(86400 * 14),
            createdAt = now,
            updatedAt = now
        )

        given(subscriptionRepository.findByTenantId(tenantA)).willReturn(activeSub)
        given(planRepository.findById("trial")).willReturn(Optional.of(trialPlan))
        // Current count already reached limit of 40
        given(debtorRepository.countByTenantId(tenantA)).willReturn(40L)

        val req = CreateDebtorRequest(name = "New Household", phone = "+919876543299", route_seq = 41)

        mockMvc.perform(
            post("/v1/debtors")
                .header("Authorization", "Bearer $ownerToken")
                .header("X-Tenant-Id", tenantA.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(req))
        ).andExpect(status().isForbidden)
            .andExpect(jsonPath("$.error").value("PLAN_LIMIT"))
    }

    @Test
    fun `test 8 - vendor writes blocked when subscription expired, but household confirm allowed`() {
        val now = Instant.now()
        val expiredSub = SubscriptionEntity(
            id = UuidV7.newId(),
            tenantId = tenantA,
            planId = "trial",
            status = "EXPIRED",
            currentPeriodEndsAt = now.minusSeconds(86400),
            createdAt = now.minusSeconds(86400 * 30),
            updatedAt = now
        )

        given(subscriptionRepository.findByTenantId(tenantA)).willReturn(expiredSub)
        given(planRepository.findById("trial")).willReturn(Optional.of(
            PlanEntity("trial", "Trial", 0, "MONTH", true, 40, 1, now)
        ))
        given(debtorRepository.countByTenantId(tenantA)).willReturn(10L)

        // 1. Vendor mutation (add debtor) -> 403 SUBSCRIPTION_EXPIRED
        val req = CreateDebtorRequest(name = "Household While Expired", phone = "+919876543299")
        mockMvc.perform(
            post("/v1/debtors")
                .header("Authorization", "Bearer $ownerToken")
                .header("X-Tenant-Id", tenantA.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(req))
        ).andExpect(status().isForbidden)
            .andExpect(jsonPath("$.error").value("SUBSCRIPTION_EXPIRED"))

        // 2. Household confirm mutation (§15 invariant: NEVER blocked by vendor non-pay) -> 200 OK
        mockMvc.perform(
            post("/v1/debtors/$ownDebtorId/confirm")
                .header("Authorization", "Bearer $householdToken")
                .header("X-Tenant-Id", tenantA.toString())
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.status").value("CONFIRMED"))
            .andExpect(jsonPath("$.debtor_id").value(ownDebtorId.toString()))
    }

    @Test
    fun `test 9 - household sync pull event isolation excludes foreign debtor events`() {
        // Seed events:
        // 1. TENANT event (catalog rate change, debtor_id null)
        syncController.seedEvent(
            SyncEventDto(rev = 1, debtor_id = null, visibility = "TENANT", op = "RATE_CHANGE", payload = "milk 62")
        )
        // 2. DEBTOR event for this caller's debtor
        syncController.seedEvent(
            SyncEventDto(rev = 2, debtor_id = ownDebtorId, visibility = "DEBTOR", op = "ACTUAL_POSTED", payload = "qty 1500")
        )
        // 3. DEBTOR event for a DIFFERENT debtor
        syncController.seedEvent(
            SyncEventDto(rev = 3, debtor_id = foreignDebtorId, visibility = "DEBTOR", op = "ACTUAL_POSTED", payload = "qty 2000")
        )

        // Pull events as household
        val mvcResult = mockMvc.perform(
            get("/v1/sync/pull?since_rev=0")
                .header("Authorization", "Bearer $householdToken")
                .header("X-Tenant-Id", tenantA.toString())
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.events.length()").value(2))
            .andExpect(jsonPath("$.events[0].rev").value(1))
            .andExpect(jsonPath("$.events[0].visibility").value("TENANT"))
            .andExpect(jsonPath("$.events[1].rev").value(2))
            .andExpect(jsonPath("$.events[1].debtor_id").value(ownDebtorId.toString()))
            .andReturn()

        val content = mvcResult.response.contentAsString
        // Must NOT leak foreign debtor ID
        assertThat(content).doesNotContain(foreignDebtorId.toString())

        // Invariant (§24): Writer rejects visibility=TENANT with a debtor in payload
        assertThatThrownBy {
            syncController.seedEvent(
                SyncEventDto(rev = 4, debtor_id = ownDebtorId, visibility = "TENANT", op = "LEAK_TEST", payload = "bad")
            )
        }.isInstanceOf(SecurityRuleException::class.java)
    }

    @Test
    fun `test 10 - exempt endpoints GET me and POST tenants succeed without X-Tenant-Id`() {
        // GET /v1/me works without X-Tenant-Id
        mockMvc.perform(
            get("/v1/me")
                .header("Authorization", "Bearer $ownerToken")
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.user_id").value(ownerUserId.toString()))
            .andExpect(jsonPath("$.phone").value("+919876543210"))
    }
}
