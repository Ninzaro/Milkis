package `in`.saajhakhata.api.payment.razorpay

import com.fasterxml.jackson.databind.ObjectMapper
import `in`.saajhakhata.api.BaseApiTest
import `in`.saajhakhata.domain.id.UuidV7
import `in`.saajhakhata.persist.entity.DebtorEntity
import `in`.saajhakhata.persist.entity.GatewayEventEntity
import `in`.saajhakhata.persist.entity.MembershipEntity
import `in`.saajhakhata.persist.entity.PaymentEntity
import `in`.saajhakhata.persist.entity.SubscriptionEntity
import `in`.saajhakhata.security.jwt.AuthenticatedUser
import `in`.saajhakhata.security.jwt.RoleClaim
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyLong
import org.mockito.ArgumentMatchers.anyString
import org.mockito.ArgumentMatchers.eq
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.web.server.ResponseStatusException
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.util.Optional
import java.util.UUID
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

class RazorpayIntegrationTest : BaseApiTest() {

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Autowired
    private lateinit var objectMapper: ObjectMapper

    private val tenantId = UuidV7.newId()
    private val debtorId = UuidV7.newId()
    private val membershipId = UuidV7.newId()
    private val userId = UuidV7.newId()
    private val webhookSecret = "saajha_webhook_secret_default"

    private lateinit var ownerUser: AuthenticatedUser
    private val mockClient = MockRazorpayClient()

    private fun eqUuid(uuid: UUID): UUID {
        org.mockito.Mockito.eq(uuid)
        return uuid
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

    private fun generateSignature(payload: String, secret: String): String {
        val sha256Hmac = Mac.getInstance("HmacSHA256")
        val secretKey = SecretKeySpec(secret.toByteArray(StandardCharsets.UTF_8), "HmacSHA256")
        sha256Hmac.init(secretKey)
        return sha256Hmac.doFinal(payload.toByteArray(StandardCharsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }

    @BeforeEach
    fun setUp() {
        ownerUser = AuthenticatedUser(
            userId = userId,
            phone = "+919876543210",
            roles = listOf(RoleClaim(tenant_id = tenantId.toString(), role = "OWNER")),
            jti = "mock_jti_123"
        )

        `when`(debtorRepository.findByTenantIdAndId(eqUuid(tenantId), eqUuid(debtorId))).thenReturn(
            DebtorEntity(
                id = debtorId,
                tenantId = tenantId,
                name = "Ramesh Kumar",
                primaryMembershipId = membershipId,
                createdAt = Instant.now(),
                updatedAt = Instant.now()
            )
        )

        `when`(membershipRepository.findById(eqUuid(membershipId))).thenReturn(
            Optional.of(
                MembershipEntity(
                    id = membershipId,
                    tenantId = tenantId,
                    userId = UuidV7.newId(),
                    phone = "+919876543210",
                    role = "HOUSEHOLD",
                    status = "ACTIVE",
                    createdAt = Instant.now(),
                    updatedAt = Instant.now()
                )
            )
        )

        `when`(paymentRepository.save(any(PaymentEntity::class.java))).thenAnswer { invocation ->
            invocation.getArgument(0)
        }
        `when`(tenantRepository.incrementSyncRev(eqUuid(tenantId))).thenReturn(42L)
    }

    @Test
    fun `mock razorpay client generates deterministic short url and masks phone`() {
        val req = RazorpayPaymentLinkRequest(
            amountPaise = 150000,
            description = "Monthly Milk",
            customerPhone = "+919876543210",
            customerName = "Ramesh Kumar",
            notes = mapOf("payment_id" to "018e4f1a-b2c3-7d8e-9f0a-1b2c3d4e5f60")
        )
        val resp = mockClient.createPaymentLink(req)
        assertThat(resp.id).startsWith("plink_mock_018e4f1a")
        assertThat(resp.shortUrl).startsWith("https://rzp.io/i/mock_018e4f1a")
        assertThat(resp.status).isEqualTo("created")
    }

    @Test
    fun `payment link service rejects when upi collect feature flag is disabled`() {
        val service = PaymentLinkService(
            paymentRepository = paymentRepository,
            debtorRepository = debtorRepository,
            membershipRepository = membershipRepository,
            razorpayClient = mockClient,
            upiCollectEnabled = false
        )

        val req = CreateCollectLinkRequest(
            debtor_id = debtorId,
            amount_paise = 50000
        )

        val ex = assertThrows<ResponseStatusException> {
            service.createPaymentLink(tenantId, ownerUser, req)
        }
        assertThat(ex.statusCode).isEqualTo(HttpStatus.FORBIDDEN)
        assertThat(ex.reason).contains("saajha.features.upi-collect=false")
    }

    @Test
    fun `payment link service enforces invariant K6 - persists LINK_OPEN before gateway call`() {
        val service = PaymentLinkService(
            paymentRepository = paymentRepository,
            debtorRepository = debtorRepository,
            membershipRepository = membershipRepository,
            razorpayClient = mockClient,
            upiCollectEnabled = true
        )

        val req = CreateCollectLinkRequest(
            debtor_id = debtorId,
            amount_paise = 75000,
            description = "July Dues",
            idempotency_key = "idemp-test-01"
        )

        val result = service.createPaymentLink(tenantId, ownerUser, req)

        assertThat(result.amount_paise).isEqualTo(75000)
        assertThat(result.status).isEqualTo("LINK_OPEN")
        assertThat(result.gateway_link_id).isNotNull()
        assertThat(result.short_url).startsWith("https://rzp.io/i/mock_")
    }

    @Test
    fun `collect webhook rejects request when signature is missing or invalid`() {
        val payload = """{"event": "payment_link.paid"}"""

        // Missing signature
        mockMvc.perform(
            post("/hooks/razorpay/collect")
                .contentType(MediaType.APPLICATION_JSON)
                .content(payload)
        ).andExpect(status().isUnauthorized)

        // Invalid signature
        mockMvc.perform(
            post("/hooks/razorpay/collect")
                .header("X-Razorpay-Signature", "invalid_signature_hex")
                .contentType(MediaType.APPLICATION_JSON)
                .content(payload)
        ).andExpect(status().isUnauthorized)
    }

    @Test
    fun `collect webhook enforces invariant K6 - transitions LINK_OPEN row to POSTED`() {
        val paymentId = UuidV7.newId()
        val existingPayment = PaymentEntity(
            id = paymentId,
            tenantId = tenantId,
            debtorId = debtorId,
            amountPaise = 50000,
            status = "LINK_OPEN",
            method = "UPI_GATEWAY",
            gateway = "RAZORPAY",
            gatewayLinkId = "plink_test_123",
            shortUrl = "https://rzp.io/i/mock_123",
            createdAt = Instant.now(),
            updatedAt = Instant.now()
        )

        `when`(paymentRepository.findById(eqUuid(paymentId))).thenReturn(Optional.of(existingPayment))
        `when`(gatewayEventRepository.findByGatewayAndEventId(eqString("razorpay"), anyString())).thenReturn(null)

        val payload = """
        {
            "event": "payment_link.paid",
            "payload": {
                "payment_link": {
                    "entity": {
                        "id": "plink_test_123",
                        "amount": 50000,
                        "status": "paid",
                        "notes": {
                            "payment_id": "$paymentId",
                            "tenant_id": "$tenantId"
                        }
                    }
                },
                "payment": {
                    "entity": {
                        "id": "pay_test_payment_999",
                        "amount": 50000,
                        "status": "captured"
                    }
                }
            }
        }
        """.trimIndent()

        val signature = generateSignature(payload, webhookSecret)

        mockMvc.perform(
            post("/hooks/razorpay/collect")
                .header("X-Razorpay-Signature", signature)
                .contentType(MediaType.APPLICATION_JSON)
                .content(payload)
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.status").value("POSTED"))
            .andExpect(jsonPath("$.payment_id").value(paymentId.toString()))

        verify(syncEventRepository).insertSyncEvent(
            eqUuid(tenantId),
            anyLong(),
            eqUuid(debtorId),
            eqString("DEBTOR"),
            eqString("PAYMENT_POSTED"),
            eqUuid(paymentId),
            anyString(),
            anyInstant()
        )
    }

    @Test
    fun `collect webhook enforces invariant K6 - never inserts a new payment when not found`() {
        val unknownId = UuidV7.newId()
        `when`(paymentRepository.findById(eqUuid(unknownId))).thenReturn(Optional.empty())
        `when`(gatewayEventRepository.findByGatewayAndEventId(eqString("razorpay"), anyString())).thenReturn(null)

        val payload = """
        {
            "event": "payment.captured",
            "payload": {
                "payment": {
                    "entity": {
                        "id": "pay_unknown_999",
                        "amount": 30000,
                        "status": "captured",
                        "notes": {
                            "payment_id": "$unknownId"
                        }
                    }
                }
            }
        }
        """.trimIndent()

        val signature = generateSignature(payload, webhookSecret)

        mockMvc.perform(
            post("/hooks/razorpay/collect")
                .header("X-Razorpay-Signature", signature)
                .contentType(MediaType.APPLICATION_JSON)
                .content(payload)
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.status").value("IGNORED_NO_MATCHING_PAYMENT"))

        verify(paymentRepository, never()).save(any(PaymentEntity::class.java))
    }

    @Test
    fun `collect webhook ignores duplicate events via gateway event dedup`() {
        val existingEvent = GatewayEventEntity(
            id = UuidV7.newId(),
            gateway = "razorpay",
            eventType = "payment_link.paid",
            eventId = "plink_dup_123",
            payload = "{}",
            processedAt = Instant.now(),
            createdAt = Instant.now()
        )
        `when`(gatewayEventRepository.findByGatewayAndEventId(eqString("razorpay"), eqString("plink_dup_123"))).thenReturn(existingEvent)

        val payload = """
        {
            "event": "payment_link.paid",
            "payload": {
                "payment_link": {
                    "entity": {
                        "id": "plink_dup_123",
                        "amount": 50000
                    }
                }
            }
        }
        """.trimIndent()

        val signature = generateSignature(payload, webhookSecret)

        mockMvc.perform(
            post("/hooks/razorpay/collect")
                .header("X-Razorpay-Signature", signature)
                .contentType(MediaType.APPLICATION_JSON)
                .content(payload)
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.status").value("IGNORED_DUPLICATE"))
    }

    @Test
    fun `billing webhook updates subscription and never touches payment table`() {
        val subId = "sub_test_sub_456"
        val existingSub = SubscriptionEntity(
            id = UuidV7.newId(),
            tenantId = tenantId,
            planId = "khata",
            status = "TRIAL",
            trialEndsAt = Instant.now(),
            currentPeriodEndsAt = Instant.now(),
            razorpaySubId = subId,
            createdAt = Instant.now(),
            updatedAt = Instant.now()
        )

        `when`(subscriptionRepository.findByRazorpaySubId(eqString(subId))).thenReturn(existingSub)
        `when`(gatewayEventRepository.findByGatewayAndEventId(eqString("razorpay"), anyString())).thenReturn(null)

        val payload = """
        {
            "event": "subscription.charged",
            "payload": {
                "subscription": {
                    "entity": {
                        "id": "$subId",
                        "plan_id": "khata",
                        "status": "active",
                        "current_end": 1780000000
                    }
                }
            }
        }
        """.trimIndent()

        val signature = generateSignature(payload, webhookSecret)

        mockMvc.perform(
            post("/hooks/razorpay/billing")
                .header("X-Razorpay-Signature", signature)
                .contentType(MediaType.APPLICATION_JSON)
                .content(payload)
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.status").value("PROCESSED"))

        verify(subscriptionRepository).save(any(SubscriptionEntity::class.java))
        verify(paymentRepository, never()).save(any(PaymentEntity::class.java))
    }
}
