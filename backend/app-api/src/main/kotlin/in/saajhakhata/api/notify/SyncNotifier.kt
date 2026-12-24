package `in`.saajhakhata.api.notify

import `in`.saajhakhata.api.sync.MutationDto
import `in`.saajhakhata.api.sync.MutationResult
import `in`.saajhakhata.persist.repository.DebtorRepository
import `in`.saajhakhata.persist.repository.ItemRepository
import `in`.saajhakhata.persist.repository.LedgerEntryRepository
import `in`.saajhakhata.security.jwt.AuthenticatedUser
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

/**
 * Tells the other side about changes that arrived through sync (§16).
 * Runs after the changes are saved and in the background, so a slow or failed push never delays a sync.
 */
@Component
class SyncNotifier(
    private val push: PushNotificationService,
    private val fcmClient: FcmClient,
    private val ledgerEntryRepository: LedgerEntryRepository,
    private val debtorRepository: DebtorRepository,
    private val itemRepository: ItemRepository
) {
    private val log = LoggerFactory.getLogger(SyncNotifier::class.java)
    private val istZone = ZoneId.of("Asia/Kolkata")

    private companion object {
        val DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM")
    }

    fun afterPush(
        tenantId: UUID,
        user: AuthenticatedUser,
        userRole: String,
        mutations: List<MutationDto>,
        results: List<MutationResult>
    ) {
        if (!fcmClient.enabled) return
        Thread.startVirtualThread {
            mutations.zip(results).forEach { (mutation, result) ->
                try {
                    notify(tenantId, user, userRole, mutation, result)
                } catch (e: Exception) {
                    log.warn("Notification for {} failed: {}", mutation.mutation_type, e.javaClass.simpleName)
                }
            }
        }
    }

    private fun notify(
        tenantId: UUID,
        user: AuthenticatedUser,
        userRole: String,
        mutation: MutationDto,
        result: MutationResult
    ) {
        val rowId = result.server_id ?: return
        if (result.result == "CONFLICT" && result.conflict_rule == "OTHER_RECORDER_LIVE") {
            val live = ledgerEntryRepository.findByTenantIdAndId(tenantId, rowId) ?: return
            push.sendConflictAlert(user.userId, live.recorderUserId, tenantId, live.id)
        }
        if (result.result != "APPLIED") return

        when (mutation.mutation_type) {
            "ENTRY_ACTUAL" -> {
                val entry = ledgerEntryRepository.findByTenantIdAndId(tenantId, rowId) ?: return
                // The message says "today", so entries added late for an earlier day stay silent
                val isToday = entry.serviceDate == LocalDate.now(istZone)
                if (isToday && entry.qtyMilli > 0 && entry.confirmState == "PENDING_CONFIRM") {
                    push.sendPendingConfirmPrompt(
                        tenantId, entry.debtorId, entry.serviceDate.toString(), quantity(tenantId, entry.itemId, entry.qtyMilli)
                    )
                }
            }
            "ENTRY_DISPUTE" -> {
                val entry = ledgerEntryRepository.findByTenantIdAndId(tenantId, rowId) ?: return
                val debtor = debtorRepository.findByTenantIdAndId(tenantId, entry.debtorId) ?: return
                val reason = mutation.payload["reason"]?.asText().orEmpty().ifBlank { "-" }
                push.sendDisputeAlert(tenantId, debtor.name, entry.serviceDate.toString(), reason)
            }
            "ENTRY_VOID" -> if (userRole == "HELPER") {
                val entry = ledgerEntryRepository.findByTenantIdAndId(tenantId, rowId) ?: return
                val debtor = debtorRepository.findByTenantIdAndId(tenantId, entry.debtorId) ?: return
                push.sendHelperVoidAlert(
                    tenantId, debtor.name, quantity(tenantId, entry.itemId, entry.qtyMilli), entry.serviceDate.toString()
                )
            }
            "SKIP_UPSERT", "INTENT_UPSERT" -> if (userRole == "HOUSEHOLD") {
                val debtorId = UUID.fromString(mutation.payload["debtor_id"].asText())
                val debtor = debtorRepository.findByTenantIdAndId(tenantId, debtorId) ?: return
                fun date(key: String) = LocalDate.parse(mutation.payload[key].asText()).format(DAY)
                val text = if (mutation.mutation_type == "SKIP_UPSERT") {
                    "छुट्टी: ${date("from_date")} से ${date("to_date")}"
                } else {
                    val itemId = UUID.fromString(mutation.payload["item_id"].asText())
                    "${date("service_date")}: ${quantity(tenantId, itemId, mutation.payload["qty_milli"].asLong())}"
                }
                push.sendHomePlanAlert(tenantId, debtor.name, text)
            }
            "PAYMENT_CASH" -> {
                val debtorId = UUID.fromString(mutation.payload["debtor_id"].asText())
                val debtor = debtorRepository.findByTenantIdAndId(tenantId, debtorId) ?: return
                val amount = String.format(Locale.US, "₹%.2f", (result.amount_paise ?: return) / 100.0)
                if (userRole == "HELPER") push.sendHelperCashAlert(tenantId, "Helper", debtor.name, amount)
                push.sendPaymentReceipt(tenantId, debtorId, amount)
            }
        }
    }

    private fun quantity(tenantId: UUID, itemId: UUID, qtyMilli: Long): String {
        val qty = BigDecimal.valueOf(qtyMilli, 3).stripTrailingZeros().toPlainString()
        val item = itemRepository.findByTenantIdAndId(tenantId, itemId) ?: return qty
        return "$qty ${item.unitCode} ${item.name}"
    }
}
