package `in`.saajhakhata.api.notify

import com.google.firebase.messaging.AndroidConfig
import com.google.firebase.messaging.AndroidNotification
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingException
import com.google.firebase.messaging.Message
import com.google.firebase.messaging.MessagingErrorCode
import com.google.firebase.messaging.Notification
import `in`.saajhakhata.persist.entity.MembershipEntity
import `in`.saajhakhata.persist.entity.UserDeviceTokenEntity
import `in`.saajhakhata.persist.repository.DebtorRepository
import `in`.saajhakhata.persist.repository.MembershipRepository
import `in`.saajhakhata.persist.repository.UserDeviceTokenRepository
import `in`.saajhakhata.security.otp.FirebaseTokenVerifier
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import org.springframework.stereotype.Service
import java.util.UUID

data class PushMessage(
    val targetToken: String,
    val title: String,
    val body: String,
    val data: Map<String, String> = emptyMap()
)

interface FcmClient {
    /** False when the server has no Firebase key, so callers can skip the work. */
    val enabled: Boolean get() = true

    fun send(message: PushMessage): Boolean
}

@Component
class FirebaseFcmClient(
    private val firebase: FirebaseTokenVerifier,
    private val tokenRepository: UserDeviceTokenRepository
) : FcmClient {
    private val log = LoggerFactory.getLogger(FirebaseFcmClient::class.java)

    override val enabled: Boolean by lazy { firebase.isConfigured() }

    override fun send(message: PushMessage): Boolean {
        if (!enabled) return false
        val type = message.data["type"]
        // Same ids as the channels created by the Android app
        val channel = when (type) {
            "ACTUALS_PENDING_CONFIRM" -> "sk_confirmations"
            "PAYMENT_POSTED", "MONTHLY_STATEMENT" -> "sk_payments"
            else -> "sk_alerts"
        }
        return try {
            FirebaseMessaging.getInstance().send(
                Message.builder()
                    .setToken(message.targetToken)
                    .setNotification(Notification.builder().setTitle(message.title).setBody(message.body).build())
                    .putAllData(message.data)
                    .setAndroidConfig(
                        AndroidConfig.builder()
                            .setPriority(AndroidConfig.Priority.HIGH)
                            .setNotification(AndroidNotification.builder().setChannelId(channel).build())
                            .build()
                    )
                    .build()
            )
            true
        } catch (e: FirebaseMessagingException) {
            // The app was removed or its token replaced
            if (e.messagingErrorCode == MessagingErrorCode.UNREGISTERED) tokenRepository.deleteByFcmToken(message.targetToken)
            // Log the type only: never names, phone numbers or tokens (§17)
            log.warn("Push of type {} not sent: {}", type, e.messagingErrorCode)
            false
        }
    }
}

@Service
class PushNotificationService(
    private val fcmClient: FcmClient,
    private val tokenRepository: UserDeviceTokenRepository,
    private val membershipRepository: MembershipRepository,
    private val debtorRepository: DebtorRepository
) {

    /**
     * Actuals pending confirm (§16):
     * If household has FCM token: FCM only ("आज X L दूध दर्ज हुआ. हाँ / गलत").
     * Returns true if pushed via FCM (meaning WA confirm_request should be skipped per K16).
     */
    fun sendPendingConfirmPrompt(
        tenantId: UUID,
        debtorId: UUID,
        serviceDate: String,
        qtyFormatted: String
    ): Boolean {
        val debtor = debtorRepository.findByTenantIdAndId(tenantId, debtorId) ?: return false
        val membership = membershipRepository.findById(debtor.primaryMembershipId).orElse(null) ?: return false
        val tokens = householdTokens(membership)
        if (tokens.isEmpty()) return false

        // False when nothing went out, so the caller can use WhatsApp instead
        val sent = tokens.count { t ->
            fcmClient.send(
                PushMessage(
                    targetToken = t.fcmToken,
                    title = "डिलीवरी दर्ज हुई",
                    body = "आज $qtyFormatted दर्ज हुआ। कृपया पुष्टि करें।",
                    data = mapOf(
                        "type" to "ACTUALS_PENDING_CONFIRM",
                        "tenant_id" to tenantId.toString(),
                        "debtor_id" to debtorId.toString(),
                        "service_date" to serviceDate
                    )
                )
            )
        }
        return sent > 0
    }

    /**
     * Dispute alert (§16):
     * Vendor receives FCM + in-app alert when household disputes a line.
     */
    fun sendDisputeAlert(
        tenantId: UUID,
        debtorName: String,
        serviceDate: String,
        reason: String
    ) {
        val ownerMemberships = membershipRepository.findAllByTenantIdAndRole(tenantId, "OWNER")
        val ownerUserIds = ownerMemberships.mapNotNull { it.userId }
        if (ownerUserIds.isEmpty()) return

        val tokens = tokenRepository.findAllByUserIdIn(ownerUserIds)
        for (t in tokens) {
            fcmClient.send(
                PushMessage(
                    targetToken = t.fcmToken,
                    title = "आपत्ति दर्ज (Dispute)",
                    body = "$debtorName ने $serviceDate की डिलीवरी पर आपत्ति दर्ज की: $reason",
                    data = mapOf(
                        "type" to "DISPUTE_RAISED",
                        "tenant_id" to tenantId.toString(),
                        "service_date" to serviceDate
                    )
                )
            )
        }
    }

    /**
     * Helper cash collection (§16):
     * Vendor owner receives immediate high-priority FCM whenever helper collects cash:
     * "सहायक ने ₹500 नकद दर्ज"
     */
    fun sendHelperCashAlert(
        tenantId: UUID,
        helperName: String,
        debtorName: String,
        amountFormatted: String
    ) {
        val ownerMemberships = membershipRepository.findAllByTenantIdAndRole(tenantId, "OWNER")
        val ownerUserIds = ownerMemberships.mapNotNull { it.userId }
        if (ownerUserIds.isEmpty()) return

        val tokens = tokenRepository.findAllByUserIdIn(ownerUserIds)
        for (t in tokens) {
            fcmClient.send(
                PushMessage(
                    targetToken = t.fcmToken,
                    title = "सहायक द्वारा नकद प्राप्त",
                    body = "$helperName ने $debtorName से $amountFormatted नकद दर्ज किया।",
                    data = mapOf(
                        "type" to "HELPER_CASH_POSTED",
                        "tenant_id" to tenantId.toString()
                    )
                )
            )
        }
    }

    /** Every phone of the home: the one that logged in with its number and those that opened a login link. */
    private fun householdTokens(membership: MembershipEntity): List<UserDeviceTokenEntity> =
        (listOfNotNull(membership.userId) + membershipRepository.findLinkedUserIds(membership.id))
            .distinct()
            .flatMap { tokenRepository.findAllByUserId(it) }

    /**
     * Helper cancels a delivery (§16): the owner is always told.
     */
    fun sendHelperVoidAlert(tenantId: UUID, debtorName: String, qtyFormatted: String, serviceDate: String) {
        val ownerUserIds = membershipRepository.findAllByTenantIdAndRole(tenantId, "OWNER").mapNotNull { it.userId }
        if (ownerUserIds.isEmpty()) return

        for (t in tokenRepository.findAllByUserIdIn(ownerUserIds)) {
            fcmClient.send(
                PushMessage(
                    targetToken = t.fcmToken,
                    title = "सहायक ने डिलीवरी रद्द की",
                    body = "$debtorName की $serviceDate की डिलीवरी ($qtyFormatted) रद्द की गई।",
                    data = mapOf(
                        "type" to "HELPER_ENTRY_VOIDED",
                        "tenant_id" to tenantId.toString(),
                        "service_date" to serviceDate
                    )
                )
            )
        }
    }

    /** A home takes a holiday or asks for a different quantity: the owner is told, to buy the right amount of milk. */
    fun sendHomePlanAlert(tenantId: UUID, debtorName: String, text: String) {
        val ownerUserIds = membershipRepository.findAllByTenantIdAndRole(tenantId, "OWNER").mapNotNull { it.userId }
        if (ownerUserIds.isEmpty()) return

        for (t in tokenRepository.findAllByUserIdIn(ownerUserIds)) {
            fcmClient.send(
                PushMessage(
                    targetToken = t.fcmToken,
                    title = debtorName,
                    body = text,
                    data = mapOf("type" to "HOME_PLAN", "tenant_id" to tenantId.toString())
                )
            )
        }
    }

    /**
     * Payment POSTED receipt (§16):
     * Household receives FCM receipt (or WA if no token).
     */
    fun sendPaymentReceipt(
        tenantId: UUID,
        debtorId: UUID,
        amountFormatted: String
    ): Boolean {
        val debtor = debtorRepository.findByTenantIdAndId(tenantId, debtorId) ?: return false
        val membership = membershipRepository.findById(debtor.primaryMembershipId).orElse(null) ?: return false
        val tokens = householdTokens(membership)
        if (tokens.isEmpty()) return false

        // False when nothing went out, so the caller can use WhatsApp instead
        val sent = tokens.count { t ->
            fcmClient.send(
                PushMessage(
                    targetToken = t.fcmToken,
                    title = "भुगतान प्राप्त हुआ",
                    body = "$amountFormatted जमा हुआ। आपका खाता अपडेट हो गया है।",
                    data = mapOf(
                        "type" to "PAYMENT_POSTED",
                        "tenant_id" to tenantId.toString(),
                        "debtor_id" to debtorId.toString()
                    )
                )
            )
        }
        return sent > 0
    }

    /**
     * Conflict alert (§16):
     * FCM sent to both devices immediately when different recorders touch same live key.
     */
    fun sendConflictAlert(
        deviceOneUserId: UUID,
        deviceTwoUserId: UUID,
        tenantId: UUID,
        entryId: UUID
    ) {
        val tokens = tokenRepository.findAllByUserIdIn(listOf(deviceOneUserId, deviceTwoUserId))
        for (t in tokens) {
            fcmClient.send(
                PushMessage(
                    targetToken = t.fcmToken,
                    title = "डेटा टकराव (Conflict)",
                    body = "एक ही ग्राहक के लिए दो अलग रिकॉर्ड दर्ज हुए हैं। कृपया ऐप में समाधान करें।",
                    data = mapOf(
                        "type" to "CONFLICT_ALERT",
                        "tenant_id" to tenantId.toString(),
                        "entry_id" to entryId.toString()
                    )
                )
            )
        }
    }

    /**
     * Monthly statement notification dispatch (§16).
     */
    fun sendMonthlyStatementPrompt(
        tenantId: UUID,
        debtorId: UUID,
        monthName: String,
        closingPaise: Long
    ): Boolean {
        val debtor = debtorRepository.findByTenantIdAndId(tenantId, debtorId) ?: return false
        val membership = membershipRepository.findById(debtor.primaryMembershipId).orElse(null) ?: return false
        val tokens = householdTokens(membership)
        if (tokens.isEmpty()) return false

        val rupees = closingPaise / 100.0
        val amountStr = String.format(java.util.Locale.US, "₹%,.2f", rupees)
        var anySuccess = false
        for (token in tokens) {
            val msg = PushMessage(
                targetToken = token.fcmToken,
                title = "मासिक विवरण ($monthName)",
                body = "आपका कुल बकाया: $amountStr। विवरण देखने के लिए टैप करें।",
                data = mapOf(
                    "type" to "MONTHLY_STATEMENT",
                    "tenant_id" to tenantId.toString(),
                    "debtor_id" to debtorId.toString(),
                    "amount_paise" to closingPaise.toString()
                )
            )
            if (fcmClient.send(msg)) {
                anySuccess = true
            }
        }
        return anySuccess
    }
}
