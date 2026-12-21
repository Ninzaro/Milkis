package `in`.saajhakhata.api.payment

import com.fasterxml.jackson.databind.ObjectMapper
import `in`.saajhakhata.api.BaseApiTest
import `in`.saajhakhata.domain.id.UuidV7
import `in`.saajhakhata.persist.entity.DebtorEntity
import `in`.saajhakhata.persist.entity.LedgerEntryEntity
import `in`.saajhakhata.persist.entity.PaymentEntity
import `in`.saajhakhata.persist.entity.TenantEntity
import `in`.saajhakhata.security.jwt.JwtService
import `in`.saajhakhata.security.jwt.RoleClaim
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyLong
import org.mockito.ArgumentMatchers.eq
import org.mockito.Mockito.verify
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
import java.util.Optional
import java.util.UUID

class PaymentIntegrationTest : BaseApiTest() {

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

    private lateinit var ownerToken: String
    private lateinit var helperToken: String
    private lateinit var householdToken: String

    private fun eqUuid(uuid: UUID): UUID {
        org.mockito.Mockito.eq(uuid)
        return uuid
    }

    private fun anyUuid(): UUID {
        org.mockito.ArgumentMatchers.any(UUID::class.java)
        return UUID.randomUUID()
    }

    private fun eqString(str: String): String {
        org.mockito.Mockito.eq(str)
        return str
    }

    private fun anyString(): String {
        org.mockito.ArgumentMatchers.any(String::class.java)
        return ""
    }

    private fun anyLong(): Long {
        org.mockito.ArgumentMatchers.anyLong()
        return 0L
    }

    private fun anyInstant(): Instant {
        org.mockito.ArgumentMatchers.any(Instant::class.java)
        return Instant.now()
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
            name = "Krishna Dairy",
            vertical = "milk",
            syncRev = 10,
            helperCanCash = true,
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
    }

    @Test
    fun `recordCashPayment owner success`() {
        val clientUuid = UuidV7.newId()
        val request = CashPaymentRequest(
            debtor_id = debtorId,
            amount_paise = 50000L,
            note = "गेट पर नकद",
            client_uuid = clientUuid
        )

        `when`(paymentRepository.findByTenantIdAndClientUuid(tenantId, clientUuid)).thenReturn(null)
        `when`(paymentRepository.sumPostedByDebtor(tenantId, debtorId)).thenReturn(50000L)
        `when`(ledgerEntryRepository.findAllByTenantIdAndDebtorIdOrderByServiceDateDesc(tenantId, debtorId)).thenReturn(emptyList())

        mockMvc.perform(
            post("/v1/payments/cash")
                .header("Authorization", "Bearer $ownerToken")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request))
        )
            .andExpect(status().isCreated)
            .andExpect(jsonPath("$.status").value("POSTED"))
            .andExpect(jsonPath("$.method").value("CASH"))
            .andExpect(jsonPath("$.amount_paise").value(50000))
            .andExpect(jsonPath("$.note").value("गेट पर नकद"))

        verify(paymentRepository).save(any(PaymentEntity::class.java))
        verify(syncEventRepository).insertSyncEvent(
            eqUuid(tenantId),
            anyLong(),
            eqUuid(debtorId),
            eqString("DEBTOR"),
            eqString("PAYMENT_POSTED"),
            anyUuid(),
            anyString(),
            anyInstant()
        )
    }

    @Test
    fun `recordCashPayment helper allowed when helper_can_cash is true`() {
        val request = CashPaymentRequest(
            debtor_id = debtorId,
            amount_paise = 30000L
        )

        `when`(paymentRepository.sumPostedByDebtor(tenantId, debtorId)).thenReturn(30000L)
        `when`(ledgerEntryRepository.findAllByTenantIdAndDebtorIdOrderByServiceDateDesc(tenantId, debtorId)).thenReturn(emptyList())

        mockMvc.perform(
            post("/v1/payments/cash")
                .header("Authorization", "Bearer $helperToken")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request))
        )
            .andExpect(status().isCreated)
            .andExpect(jsonPath("$.amount_paise").value(30000))
    }

    @Test
    fun `recordCashPayment helper rejected when helper_can_cash is false`() {
        val disabledTenant = TenantEntity(
            id = tenantId,
            name = "Krishna Dairy",
            vertical = "milk",
            syncRev = 10,
            helperCanCash = false,
            createdAt = Instant.now(),
            updatedAt = Instant.now()
        )
        `when`(tenantRepository.findById(tenantId)).thenReturn(Optional.of(disabledTenant))

        val request = CashPaymentRequest(
            debtor_id = debtorId,
            amount_paise = 30000L
        )

        mockMvc.perform(
            post("/v1/payments/cash")
                .header("Authorization", "Bearer $helperToken")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request))
        )
            .andExpect(status().isForbidden)
    }

    @Test
    fun `recordCashPayment household role forbidden`() {
        val request = CashPaymentRequest(
            debtor_id = debtorId,
            amount_paise = 50000L
        )

        mockMvc.perform(
            post("/v1/payments/cash")
                .header("Authorization", "Bearer $householdToken")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request))
        )
            .andExpect(status().isForbidden)
    }

    @Test
    fun `recordCashPayment non-positive amount rejected`() {
        val request = CashPaymentRequest(
            debtor_id = debtorId,
            amount_paise = 0L
        )

        mockMvc.perform(
            post("/v1/payments/cash")
                .header("Authorization", "Bearer $ownerToken")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request))
        )
            .andExpect(status().isBadRequest)
    }

    @Test
    fun `debtor balance computation billed minus posted`() {
        val now = Instant.now()
        val entry1 = LedgerEntryEntity(
            id = UuidV7.newId(),
            tenantId = tenantId,
            debtorId = debtorId,
            itemId = UuidV7.newId(),
            serviceDate = LocalDate.now(),
            qtyMilli = 1000L,
            ratePaise = 6000L,
            amountPaise = 6000L,
            confirmState = "CONFIRMED",
            autoConfirmAt = now,
            disputeUntil = now,
            recorderUserId = ownerUserId,
            recorderRole = "OWNER",
            clientUuid = UuidV7.newId(),
            createdAt = now,
            updatedAt = now
        )
        val entry2 = LedgerEntryEntity(
            id = UuidV7.newId(),
            tenantId = tenantId,
            debtorId = debtorId,
            itemId = UuidV7.newId(),
            serviceDate = LocalDate.now().minusDays(1),
            qtyMilli = 2000L,
            ratePaise = 6000L,
            amountPaise = 12000L,
            confirmState = "PENDING_CONFIRM",
            autoConfirmAt = now,
            disputeUntil = now,
            recorderUserId = ownerUserId,
            recorderRole = "OWNER",
            clientUuid = UuidV7.newId(),
            createdAt = now,
            updatedAt = now
        )

        `when`(ledgerEntryRepository.findAllByTenantIdAndDebtorIdOrderByServiceDateDesc(tenantId, debtorId))
            .thenReturn(listOf(entry1, entry2))
        `when`(paymentRepository.sumPostedByDebtor(tenantId, debtorId)).thenReturn(5000L)

        mockMvc.perform(
            get("/v1/debtors/$debtorId/balance")
                .header("Authorization", "Bearer $ownerToken")
                .header("X-Tenant-Id", tenantId.toString())
        )
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.debtor_id").value(debtorId.toString()))
            .andExpect(jsonPath("$.billed_paise").value(18000))
            .andExpect(jsonPath("$.paid_paise").value(5000))
            .andExpect(jsonPath("$.balance_paise").value(13000))
    }
}
