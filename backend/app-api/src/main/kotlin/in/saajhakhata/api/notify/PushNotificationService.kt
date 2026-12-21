package `in`.saajhakhata.api.notify

import `in`.saajhakhata.persist.repository.DebtorRepository
import `in`.saajhakhata.persist.repository.MembershipRepository
import `in`.saajhakhata.persist.repository.UserDeviceTokenRepository
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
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
    fun send(message: PushMessage): Boolean
}

@Component
class LoggingFcmClient : FcmClient {
    private val log = LoggerFactory.getLogger(LoggingFcmClient::class.java)
    private val _sentMessages = mutableListOf<PushMessage>()
    val sentMessages: List<PushMessage> get() = _sentMessages

    override fun send(message: PushMessage): Boolean {
        _sentMessages.add(message)
        // Log info with title and type without logging phone numbers or private tokens (§17)
        log.info("FCM push dispatched: title='{}', type='{}'", message.title, message.data["type"])
        return true
    }

    fun clear() {
        _sentMessages.clear()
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
        val userId = membership.userId ?: return false

        val tokens = tokenRepository.findAllByUserId(userId)
        if (tokens.isEmpty()) return false

        for (t in tokens) {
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
        return true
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
        val userId = membership.userId ?: return false

        val tokens = tokenRepository.findAllByUserId(userId)
        if (tokens.isEmpty()) return false

        for (t in tokens) {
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
        return true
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
        val userId = membership.userId ?: return false
        val tokens = tokenRepository.findAllByUserId(userId)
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
