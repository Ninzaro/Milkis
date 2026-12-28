package `in`.saajhakhata.app.sync.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import `in`.saajhakhata.app.R
import `in`.saajhakhata.app.data.local.entity.ItemEntity
import `in`.saajhakhata.app.data.local.entity.SyncMutationEntity
import `in`.saajhakhata.app.util.IstDate
import `in`.saajhakhata.app.util.formatMoney
import `in`.saajhakhata.app.util.formatQuantity
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Changes the server refused, each with the reason. New customers can be sent again; the rest are made again. */
@Composable
fun RefusedChangesCard(
    refused: List<SyncMutationEntity>,
    names: Map<String, String>,
    items: List<ItemEntity>,
    onRetryCustomers: () -> Unit,
    onDismiss: (clientUuids: List<String>) -> Unit
) {
    val (customers, changes) = refused.partition { it.mutationType == SyncMutationEntity.TYPE_DEBTOR_CREATE }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.refused_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            (customers + changes).take(MAX_REFUSED_SHOWN).forEach { mutation ->
                Text(
                    text = "${describeChange(mutation, names, items)}: ${stringResource(refusalReason(mutation))}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            if (refused.size > MAX_REFUSED_SHOWN) {
                Text(
                    text = stringResource(R.string.refused_more, refused.size - MAX_REFUSED_SHOWN),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            if (changes.any { it.mutationType in setOf(SyncMutationEntity.TYPE_ENTRY_ACTUAL, SyncMutationEntity.TYPE_PAYMENT_CASH) }) {
                Text(
                    text = stringResource(R.string.refused_not_counted),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
            Row {
                if (customers.isNotEmpty()) {
                    TextButton(onClick = onRetryCustomers) {
                        Text(stringResource(R.string.btn_try_again))
                    }
                }
                if (changes.isNotEmpty()) {
                    // Only the ones on screen, so none disappears unseen
                    val shown = (customers + changes).take(MAX_REFUSED_SHOWN).filter { it in changes }
                    TextButton(
                        enabled = shown.isNotEmpty(),
                        onClick = { onDismiss(shown.map { it.clientUuid }) }
                    ) {
                        Text(stringResource(R.string.btn_remove_from_list))
                    }
                }
            }
        }
    }
}

private const val MAX_REFUSED_SHOWN = 5

/** For example "Meena Verma, 2026-12-24, 1.5 L Milk". */
@Composable
private fun describeChange(mutation: SyncMutationEntity, names: Map<String, String>, items: List<ItemEntity>): String {
    val payload = Json.parseToJsonElement(mutation.payloadJson).jsonObject
    fun text(key: String) = payload[key]?.jsonPrimitive?.contentOrNull
    val kind = when (mutation.mutationType) {
        SyncMutationEntity.TYPE_ENTRY_CONFIRM -> stringResource(R.string.btn_confirm_giant)
        SyncMutationEntity.TYPE_ENTRY_DISPUTE -> stringResource(R.string.btn_dispute)
        SyncMutationEntity.TYPE_SKIP_UPSERT, SyncMutationEntity.TYPE_SKIP_DELETE -> stringResource(R.string.plan_holiday)
        SyncMutationEntity.TYPE_INTENT_UPSERT, SyncMutationEntity.TYPE_INTENT_DELETE -> stringResource(R.string.intent_dialog_title)
        else -> null
    }
    val item = items.firstOrNull { it.id == text("item_id") }
    val quantity = text("qty_milli")?.toLongOrNull()?.let { "${formatQuantity(it, item?.unitCode.orEmpty())} ${item?.label().orEmpty()}" }
    val amount = text("amount_paise")?.toLongOrNull()?.let { formatMoney(it) }
    val day = mutation.serviceDate?.let { IstDate.display(it) }
    return listOf(names[text("debtor_id") ?: mutation.clientUuid], kind, day, quantity, amount)
        .mapNotNull { it?.trim()?.ifBlank { null } }
        .joinToString(", ")
}

private fun refusalReason(mutation: SyncMutationEntity): Int = when (mutation.conflictRule ?: mutation.errorCode) {
    "PLAN_LIMIT" -> R.string.refused_plan_limit
    "PHONE_EXISTS" -> R.string.refused_phone_exists
    "INVALID_PHONE" -> R.string.refused_invalid_phone
    "SUBSCRIPTION_EXPIRED", "NO_SUBSCRIPTION" -> R.string.refused_subscription
    "FORBIDDEN" -> R.string.refused_not_owner
    "HELPER_CASH_DISABLED" -> R.string.refused_helper_cash
    "OTHER_RECORDER_LIVE" -> R.string.refused_other_recorder
    "NEEDS_CORRECTION" -> R.string.refused_needs_correction
    "RATE_CHANGED" -> R.string.refused_rate_changed
    "SERVICE_DATE_OUTSIDE_WINDOW" -> R.string.refused_old_date
    "DEBTOR_NOT_FOUND" -> R.string.refused_customer_missing
    "DISPUTE_WINDOW_EXPIRED" -> R.string.refused_dispute_late
    "ALREADY_DISPUTED" -> R.string.refused_already_disputed
    "INVALID_STATE" -> R.string.refused_changed_since
    else -> R.string.refused_other
}
