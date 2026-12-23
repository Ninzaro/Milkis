package `in`.saajhakhata.api.notify

import `in`.saajhakhata.domain.id.UuidV7
import `in`.saajhakhata.persist.entity.DebtorEntity
import `in`.saajhakhata.persist.entity.MembershipEntity
import `in`.saajhakhata.persist.entity.UserDeviceTokenEntity
import `in`.saajhakhata.persist.repository.DebtorRepository
import `in`.saajhakhata.persist.repository.MembershipRepository
import `in`.saajhakhata.persist.repository.UserDeviceTokenRepository
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.time.Instant
import java.util.Optional
import java.util.UUID

class PushNotificationServiceTest {

    private val fcmClient = RecordingFcmClient()
    private val tokenRepository = mock(UserDeviceTokenRepository::class.java)
    private val membershipRepository = mock(MembershipRepository::class.java)
    private val debtorRepository = mock(DebtorRepository::class.java)

    private lateinit var service: PushNotificationService

    private val tenantId = UuidV7.newId()
    private val debtorId = UuidV7.newId()
    private val membershipId = UuidV7.newId()
    private val householdUserId = UuidV7.newId()
    private val ownerUserId = UuidV7.newId()

    @BeforeEach
    fun setUp() {
        fcmClient.clear()
        service = PushNotificationService(
            fcmClient = fcmClient,
            tokenRepository = tokenRepository,
            membershipRepository = membershipRepository,
            debtorRepository = debtorRepository
        )
    }

    @Test
    fun `sendPendingConfirmPrompt routes FCM when token exists and returns true`() {
        val debtor = DebtorEntity(
            id = debtorId,
            tenantId = tenantId,
            primaryMembershipId = membershipId,
            name = "Ramesh Household",
            routeSeq = 1,
            createdAt = Instant.now(),
            updatedAt = Instant.now()
        )
        val membership = MembershipEntity(
            id = membershipId,
            tenantId = tenantId,
            userId = householdUserId,
            phone = "+919876543210",
            role = "HOUSEHOLD",
            status = "ACTIVE",
            createdAt = Instant.now(),
            updatedAt = Instant.now()
        )
        val token = UserDeviceTokenEntity(
            id = UUID.randomUUID(),
            userId = householdUserId,
            deviceId = "device-hh",
            fcmToken = "hh-fcm-token",
            createdAt = Instant.now(),
            updatedAt = Instant.now()
        )

        `when`(debtorRepository.findByTenantIdAndId(tenantId, debtorId)).thenReturn(debtor)
        `when`(membershipRepository.findById(membershipId)).thenReturn(Optional.of(membership))
        `when`(tokenRepository.findAllByUserId(householdUserId)).thenReturn(listOf(token))

        val pushed = service.sendPendingConfirmPrompt(
            tenantId = tenantId,
            debtorId = debtorId,
            serviceDate = "2026-10-01",
            qtyFormatted = "1.5 L"
        )

        assertThat(pushed).isTrue()
        assertThat(fcmClient.sentMessages).hasSize(1)
        val msg = fcmClient.sentMessages[0]
        assertThat(msg.targetToken).isEqualTo("hh-fcm-token")
        assertThat(msg.data["type"]).isEqualTo("ACTUALS_PENDING_CONFIRM")
        assertThat(msg.body).contains("1.5 L")
    }

    @Test
    fun `sendPendingConfirmPrompt returns false when no token exists so WA fallback can trigger`() {
        val debtor = DebtorEntity(
            id = debtorId,
            tenantId = tenantId,
            primaryMembershipId = membershipId,
            name = "Ramesh Household",
            routeSeq = 1,
            createdAt = Instant.now(),
            updatedAt = Instant.now()
        )
        val membership = MembershipEntity(
            id = membershipId,
            tenantId = tenantId,
            userId = householdUserId,
            phone = "+919876543210",
            role = "HOUSEHOLD",
            status = "ACTIVE",
            createdAt = Instant.now(),
            updatedAt = Instant.now()
        )

        `when`(debtorRepository.findByTenantIdAndId(tenantId, debtorId)).thenReturn(debtor)
        `when`(membershipRepository.findById(membershipId)).thenReturn(Optional.of(membership))
        `when`(tokenRepository.findAllByUserId(householdUserId)).thenReturn(emptyList())

        val pushed = service.sendPendingConfirmPrompt(
            tenantId = tenantId,
            debtorId = debtorId,
            serviceDate = "2026-10-01",
            qtyFormatted = "1.5 L"
        )

        assertThat(pushed).isFalse()
        assertThat(fcmClient.sentMessages).isEmpty()
    }

    @Test
    fun `sendHelperCashAlert sends immediate FCM to owner devices`() {
        val ownerMembership = MembershipEntity(
            id = UUID.randomUUID(),
            tenantId = tenantId,
            userId = ownerUserId,
            phone = "+919876500000",
            role = "OWNER",
            status = "ACTIVE",
            createdAt = Instant.now(),
            updatedAt = Instant.now()
        )
        val ownerToken = UserDeviceTokenEntity(
            id = UUID.randomUUID(),
            userId = ownerUserId,
            deviceId = "owner-phone",
            fcmToken = "owner-fcm-token",
            createdAt = Instant.now(),
            updatedAt = Instant.now()
        )

        `when`(membershipRepository.findAllByTenantIdAndRole(tenantId, "OWNER")).thenReturn(listOf(ownerMembership))
        `when`(tokenRepository.findAllByUserIdIn(listOf(ownerUserId))).thenReturn(listOf(ownerToken))

        service.sendHelperCashAlert(
            tenantId = tenantId,
            helperName = "Suresh (Helper)",
            debtorName = "Gupta Ji",
            amountFormatted = "₹500.00"
        )

        assertThat(fcmClient.sentMessages).hasSize(1)
        val msg = fcmClient.sentMessages[0]
        assertThat(msg.targetToken).isEqualTo("owner-fcm-token")
        assertThat(msg.data["type"]).isEqualTo("HELPER_CASH_POSTED")
        assertThat(msg.body).contains("₹500.00")
    }

    @Test
    fun `sendDisputeAlert sends FCM to owner`() {
        val ownerMembership = MembershipEntity(
            id = UUID.randomUUID(),
            tenantId = tenantId,
            userId = ownerUserId,
            phone = "+919876500000",
            role = "OWNER",
            status = "ACTIVE",
            createdAt = Instant.now(),
            updatedAt = Instant.now()
        )
        val ownerToken = UserDeviceTokenEntity(
            id = UUID.randomUUID(),
            userId = ownerUserId,
            deviceId = "owner-phone",
            fcmToken = "owner-fcm-token",
            createdAt = Instant.now(),
            updatedAt = Instant.now()
        )

        `when`(membershipRepository.findAllByTenantIdAndRole(tenantId, "OWNER")).thenReturn(listOf(ownerMembership))
        `when`(tokenRepository.findAllByUserIdIn(listOf(ownerUserId))).thenReturn(listOf(ownerToken))

        service.sendDisputeAlert(
            tenantId = tenantId,
            debtorName = "Verma Family",
            serviceDate = "2026-10-01",
            reason = "Wrong Quantity"
        )

        assertThat(fcmClient.sentMessages).hasSize(1)
        val msg = fcmClient.sentMessages[0]
        assertThat(msg.targetToken).isEqualTo("owner-fcm-token")
        assertThat(msg.data["type"]).isEqualTo("DISPUTE_RAISED")
    }

    @Test
    fun `sendConflictAlert sends FCM to both device user IDs`() {
        val user1 = UuidV7.newId()
        val user2 = UuidV7.newId()
        val token1 = UserDeviceTokenEntity(UUID.randomUUID(), user1, "dev-1", "tok-1", Instant.now(), Instant.now())
        val token2 = UserDeviceTokenEntity(UUID.randomUUID(), user2, "dev-2", "tok-2", Instant.now(), Instant.now())

        `when`(tokenRepository.findAllByUserIdIn(listOf(user1, user2))).thenReturn(listOf(token1, token2))

        val entryId = UuidV7.newId()
        service.sendConflictAlert(user1, user2, tenantId, entryId)

        assertThat(fcmClient.sentMessages).hasSize(2)
        val tokensNotified = fcmClient.sentMessages.map { it.targetToken }
        assertThat(tokensNotified).containsExactlyInAnyOrder("tok-1", "tok-2")
    }
}
