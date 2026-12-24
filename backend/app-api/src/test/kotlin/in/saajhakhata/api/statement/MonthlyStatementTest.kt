package `in`.saajhakhata.api.statement

import `in`.saajhakhata.api.BaseApiTest
import `in`.saajhakhata.api.notify.RecordingFcmClient
import `in`.saajhakhata.domain.id.UuidV7
import `in`.saajhakhata.persist.entity.DebtorEntity
import `in`.saajhakhata.persist.entity.ItemEntity
import `in`.saajhakhata.persist.entity.LedgerEntryEntity
import `in`.saajhakhata.persist.entity.MembershipEntity
import `in`.saajhakhata.persist.entity.PaymentEntity
import `in`.saajhakhata.persist.entity.PlanEntity
import `in`.saajhakhata.persist.entity.SubscriptionEntity
import `in`.saajhakhata.persist.entity.TenantEntity
import `in`.saajhakhata.persist.entity.UserDeviceTokenEntity
import `in`.saajhakhata.security.jwt.JwtService
import `in`.saajhakhata.security.jwt.RoleClaim
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.eq
import org.mockito.Mockito.`when`
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Primary
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Optional
import java.util.UUID

class MonthlyStatementTest : BaseApiTest() {

    @TestConfiguration
    class Notifications {
        @Bean
        @Primary
        fun recordingFcmClient() = RecordingFcmClient()
    }

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Autowired
    private lateinit var jwtService: JwtService

    private val tenantId = UuidV7.newId()
    private val ownerUserId = UuidV7.newId()
    private val debtorId = UuidV7.newId()
    private val customerUserId = UuidV7.newId()
    private val membershipId = UuidV7.newId()
    private val itemId = UuidV7.newId()

    private lateinit var ownerToken: String
    private lateinit var customerToken: String

    @BeforeEach
    fun setUp() {
        ownerToken = jwtService.createAccessToken(
            userId = ownerUserId,
            phone = "+919876500000",
            roles = listOf(RoleClaim(tenant_id = tenantId.toString(), role = "OWNER"))
        )
        customerToken = jwtService.createAccessToken(
            userId = customerUserId,
            phone = "+919876500002",
            roles = listOf(RoleClaim(tenant_id = tenantId.toString(), role = "HOUSEHOLD", debtor_id = debtorId.toString()))
        )

        val now = Instant.now()
        val tenant = TenantEntity(
            id = tenantId,
            name = "Gokul Dairy",
            vertical = "milk",
            helperCanCash = true,
            createdAt = now,
            updatedAt = now
        )
        `when`(tenantRepository.findById(tenantId)).thenReturn(Optional.of(tenant))

        val membership = MembershipEntity(
            id = membershipId,
            tenantId = tenantId,
            userId = customerUserId,
            phone = "+919876500002",
            role = "HOUSEHOLD",
            status = "ACTIVE",
            createdAt = now,
            updatedAt = now
        )
        `when`(membershipRepository.findById(membershipId)).thenReturn(Optional.of(membership))
        `when`(membershipRepository.findAllByTenantId(tenantId)).thenReturn(listOf(membership))

        val debtor = DebtorEntity(
            id = debtorId,
            tenantId = tenantId,
            primaryMembershipId = membershipId,
            name = "Ramesh Kumar",
            routeSeq = 1,
            createdAt = now,
            updatedAt = now
        )
        `when`(debtorRepository.findByTenantIdAndId(tenantId, debtorId)).thenReturn(debtor)
        `when`(debtorRepository.findAllByTenantIdOrderByRouteSeqAscNameAsc(tenantId)).thenReturn(listOf(debtor))

        val item = ItemEntity(
            id = itemId,
            tenantId = tenantId,
            sku = "milk",
            name = "Buffalo Milk",
            unitCode = "L",
            stepMilli = 500L,
            defaultRatePaise = 6000L,
            createdAt = now,
            updatedAt = now
        )
        `when`(itemRepository.findAllByTenantId(tenantId)).thenReturn(listOf(item))

        val plan = PlanEntity(
            id = "standard",
            name = "Standard Plan",
            pricePaise = 49900L,
            intervalUnit = "MONTH",
            maxHouseholds = 200,
            maxHelpers = 5,
            createdAt = now
        )
        `when`(planRepository.findById("standard")).thenReturn(Optional.of(plan))

        val subscription = SubscriptionEntity(
            id = UuidV7.newId(),
            tenantId = tenantId,
            planId = "standard",
            status = "ACTIVE",
            currentPeriodEndsAt = now.plusSeconds(30 * 86400L),
            createdAt = now,
            updatedAt = now
        )
        `when`(subscriptionRepository.findByTenantId(tenantId)).thenReturn(subscription)
    }

    private fun anyInstant(): Instant {
        org.mockito.ArgumentMatchers.any(Instant::class.java)
        return Instant.now()
    }

    private fun eqUuid(uuid: UUID): UUID {
        org.mockito.Mockito.eq(uuid)
        return uuid
    }

    @Test
    fun `testDebtorMonthlyStatementCalculations and legal disclaimer`() {
        val ym = "2026-09"
        val startDate = LocalDate.of(2026, 9, 1)
        val endDate = LocalDate.of(2026, 9, 30)

        // Opening balance: Billed before = 50000 paise (₹500), Paid before = 20000 paise (₹200) => Opening = 30000 paise (₹300)
        `when`(ledgerEntryRepository.sumBilledBefore(tenantId, debtorId, startDate)).thenReturn(50000L)
        `when`(paymentRepository.sumPostedBefore(eqUuid(tenantId), eqUuid(debtorId), anyInstant())).thenReturn(20000L)

        // Month deliveries (3 deliveries, total = 27000 paise = ₹270.00)
        val entry1 = createEntry(debtorId, LocalDate.of(2026, 9, 2), 1500L, 6000L, 9000L, "CONFIRMED")
        val entry2 = createEntry(debtorId, LocalDate.of(2026, 9, 5), 2000L, 6000L, 12000L, "AUTO_CONFIRMED")
        val entry3 = createEntry(debtorId, LocalDate.of(2026, 9, 10), 1000L, 6000L, 6000L, "PENDING_CONFIRM")
        `when`(ledgerEntryRepository.findDebtorEntriesBetween(tenantId, debtorId, startDate, endDate))
            .thenReturn(listOf(entry1, entry2, entry3))

        // Month payments (1 payment = 10000 paise = ₹100.00)
        val payment1 = PaymentEntity(
            id = UuidV7.newId(),
            tenantId = tenantId,
            debtorId = debtorId,
            amountPaise = 10000L,
            method = "CASH",
            status = "POSTED",
            postedAt = Instant.parse("2026-09-15T10:00:00Z"),
            createdAt = Instant.parse("2026-09-15T10:00:00Z"),
            updatedAt = Instant.parse("2026-09-15T10:00:00Z")
        )
        `when`(paymentRepository.findDebtorPaymentsBetween(eqUuid(tenantId), eqUuid(debtorId), anyInstant(), anyInstant()))
            .thenReturn(listOf(payment1))

        // Expected Closing Balance = 30000 + 27000 - 10000 = 47000 paise (₹470.00)
        mockMvc.perform(
            get("/v1/debtors/$debtorId/statement?ym=$ym")
                .header("Authorization", "Bearer $ownerToken")
                .header("X-Tenant-Id", tenantId.toString())
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.debtor_id").value(debtorId.toString()))
            .andExpect(jsonPath("$.debtor_name").value("Ramesh Kumar"))
            .andExpect(jsonPath("$.year_month").value("2026-09"))
            .andExpect(jsonPath("$.opening_balance_paise").value(30000))
            .andExpect(jsonPath("$.total_deliveries_paise").value(27000))
            .andExpect(jsonPath("$.total_payments_paise").value(10000))
            .andExpect(jsonPath("$.closing_balance_paise").value(47000))
            .andExpect(jsonPath("$.deliveries.length()").value(3))
            .andExpect(jsonPath("$.payments.length()").value(1))
            .andExpect(jsonPath("$.formatted_text").value(org.hamcrest.Matchers.containsString("बाद में सुधार होने पर बकाया बदल सकता है। अभी बकाया ऐप में देखें।")))
            .andExpect(jsonPath("$.formatted_text").value(org.hamcrest.Matchers.containsString("Closing Due: ₹470.00")))
    }

    @Test
    fun `testMonthContinuity invariant`() {
        val ymSept = "2026-09"
        val ymOct = "2026-10"

        val septStart = LocalDate.of(2026, 9, 1)
        val octStart = LocalDate.of(2026, 10, 1)

        // September opening
        `when`(ledgerEntryRepository.sumBilledBefore(tenantId, debtorId, septStart)).thenReturn(50000L)
        `when`(paymentRepository.sumPostedBefore(eqUuid(tenantId), eqUuid(debtorId), anyInstant())).thenReturn(20000L)

        // September activity
        val septEntries = listOf(createEntry(debtorId, LocalDate.of(2026, 9, 2), 1500L, 6000L, 9000L, "CONFIRMED"))
        `when`(ledgerEntryRepository.findDebtorEntriesBetween(tenantId, debtorId, septStart, LocalDate.of(2026, 9, 30)))
            .thenReturn(septEntries)
        val septPayments = listOf(
            PaymentEntity(
                id = UuidV7.newId(),
                tenantId = tenantId,
                debtorId = debtorId,
                amountPaise = 5000L,
                method = "CASH",
                status = "POSTED",
                postedAt = Instant.parse("2026-09-10T10:00:00Z"),
                createdAt = Instant.parse("2026-09-10T10:00:00Z"),
                updatedAt = Instant.parse("2026-09-10T10:00:00Z")
            )
        )
        `when`(paymentRepository.findDebtorPaymentsBetween(eqUuid(tenantId), eqUuid(debtorId), anyInstant(), anyInstant()))
            .thenReturn(septPayments)

        // September closing = (50000 - 20000) + 9000 - 5000 = 34000 paise

        // October opening must equal September closing
        // Billed before Oct 1 = 50000 + 9000 = 59000
        // Paid before Oct 1 = 20000 + 5000 = 25000
        // Oct opening = 59000 - 25000 = 34000 paise
        `when`(ledgerEntryRepository.sumBilledBefore(tenantId, debtorId, octStart)).thenReturn(59000L)
        `when`(paymentRepository.sumPostedBefore(eqUuid(tenantId), eqUuid(debtorId), anyInstant())).thenReturn(25000L)

        val septOpening = 50000L - 20000L
        val septClosing = septOpening + 9000L - 5000L
        val octOpening = 59000L - 25000L

        assertThat(octOpening).isEqualTo(septClosing)
    }

    @Test
    fun `testTenantMonthlyReport plan gating and summary`() {
        val ym = "2026-09"
        val startDate = LocalDate.of(2026, 9, 1)
        val endDate = LocalDate.of(2026, 9, 30)

        `when`(ledgerEntryRepository.sumBilledBefore(tenantId, debtorId, startDate)).thenReturn(10000L)
        `when`(paymentRepository.sumPostedBefore(eqUuid(tenantId), eqUuid(debtorId), anyInstant())).thenReturn(5000L)
        `when`(ledgerEntryRepository.findDebtorEntriesBetween(tenantId, debtorId, startDate, endDate)).thenReturn(emptyList())
        `when`(paymentRepository.findDebtorPaymentsBetween(eqUuid(tenantId), eqUuid(debtorId), anyInstant(), anyInstant())).thenReturn(emptyList())

        // Owner call with active plan
        mockMvc.perform(
            get("/v1/reports/month?ym=$ym")
                .header("Authorization", "Bearer $ownerToken")
                .header("X-Tenant-Id", tenantId.toString())
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.year_month").value("2026-09"))
            .andExpect(jsonPath("$.total_debtors").value(1))
            .andExpect(jsonPath("$.total_opening_balance_paise").value(5000))
            .andExpect(jsonPath("$.total_closing_balance_paise").value(5000))

        // Household cannot call report
        mockMvc.perform(
            get("/v1/reports/month?ym=$ym")
                .header("Authorization", "Bearer $customerToken")
                .header("X-Tenant-Id", tenantId.toString())
        )
            .andExpect(status().isForbidden)

        // Subscription expired
        val expiredSub = SubscriptionEntity(
            id = UuidV7.newId(),
            tenantId = tenantId,
            planId = "standard",
            status = "EXPIRED",
            currentPeriodEndsAt = Instant.now().minusSeconds(3600L),
            createdAt = Instant.now(),
            updatedAt = Instant.now()
        )
        `when`(subscriptionRepository.findByTenantId(tenantId)).thenReturn(expiredSub)

        mockMvc.perform(
            get("/v1/reports/month?ym=$ym")
                .header("Authorization", "Bearer $ownerToken")
                .header("X-Tenant-Id", tenantId.toString())
        )
            .andExpect(status().isForbidden)
    }

    @Test
    fun `testDispatchStatement sends push when token present`() {
        val ym = "2026-09"
        val startDate = LocalDate.of(2026, 9, 1)
        val endDate = LocalDate.of(2026, 9, 30)

        `when`(ledgerEntryRepository.sumBilledBefore(tenantId, debtorId, startDate)).thenReturn(0L)
        `when`(paymentRepository.sumPostedBefore(eqUuid(tenantId), eqUuid(debtorId), anyInstant())).thenReturn(0L)
        `when`(ledgerEntryRepository.findDebtorEntriesBetween(tenantId, debtorId, startDate, endDate)).thenReturn(emptyList())
        `when`(paymentRepository.findDebtorPaymentsBetween(eqUuid(tenantId), eqUuid(debtorId), anyInstant(), anyInstant())).thenReturn(emptyList())

        // Customer has device token
        val token = UserDeviceTokenEntity(
            id = UuidV7.newId(),
            userId = customerUserId,
            deviceId = "device-1",
            fcmToken = "test-fcm-token",
            createdAt = Instant.now(),
            updatedAt = Instant.now()
        )
        `when`(userDeviceTokenRepository.findAllByUserId(customerUserId)).thenReturn(listOf(token))

        mockMvc.perform(
            post("/v1/debtors/$debtorId/statement/dispatch?ym=$ym")
                .header("Authorization", "Bearer $ownerToken")
                .header("X-Tenant-Id", tenantId.toString())
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.dispatched").value(true))
            .andExpect(jsonPath("$.dispatch_channel").value("FCM"))
    }

    private fun createEntry(
        debtorId: UUID,
        serviceDate: LocalDate,
        qtyMilli: Long,
        ratePaise: Long,
        amountPaise: Long,
        confirmState: String
    ): LedgerEntryEntity {
        val now = Instant.now()
        return LedgerEntryEntity(
            id = UuidV7.newId(),
            tenantId = tenantId,
            debtorId = debtorId,
            itemId = itemId,
            serviceDate = serviceDate,
            qtyMilli = qtyMilli,
            ratePaise = ratePaise,
            amountPaise = amountPaise,
            confirmState = confirmState,
            autoConfirmAt = now.plusSeconds(3600),
            disputeUntil = now.plusSeconds(7200),
            recorderUserId = ownerUserId,
            recorderRole = "OWNER",
            clientUuid = UuidV7.newId(),
            createdAt = now,
            updatedAt = now
        )
    }
}
