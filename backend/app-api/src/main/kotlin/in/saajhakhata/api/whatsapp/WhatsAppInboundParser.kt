package `in`.saajhakhata.api.whatsapp

import org.springframework.stereotype.Component
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

sealed class ParsedInboundIntent {
    data class Confirm(val raw: String, val entryId: UUID? = null) : ParsedInboundIntent()
    data class Dispute(val raw: String, val entryId: UUID? = null, val reason: String? = null) : ParsedInboundIntent()
    data class Skip(val raw: String, val fromDate: LocalDate, val toDate: LocalDate, val note: String? = null) : ParsedInboundIntent()
    data class Intent(val raw: String, val qtyMilli: Long, val serviceDate: LocalDate, val note: String? = null) : ParsedInboundIntent()
    data class Unparsed(val raw: String) : ParsedInboundIntent()
}

@Component
class WhatsAppInboundParser {

    private val zoneId = ZoneId.of("Asia/Kolkata")

    // Confirmation patterns (Hindi and English)
    private val confirmRegex = Regex(
        "^\\s*(haan|ha|yes|y|ok|okay|confirm|confirmed|हाँ|हां|सत्यापित|ठीक है|सही है|हा)\\s*$",
        RegexOption.IGNORE_CASE
    )

    // Dispute patterns
    private val disputeRegex = Regex(
        "^\\s*(galat|no|n|wrong|dispute|not delivered|कम मिला|गलत|नहीं|गलत है|दूध नहीं मिला)\\s*$",
        RegexOption.IGNORE_CASE
    )

    // Skip patterns
    private val skipKeywordRegex = Regex(
        "(skip|chutti|छुट्टी|कल मत आना|बंद|mat aana|holiday|pause)",
        RegexOption.IGNORE_CASE
    )

    // Quantity patterns
    private val numericQtyRegex = Regex(
        "(\\d+(?:\\.\\d+)?)\\s*(l|litre|liter|ltr|लीटर|ml|milli|मिलीलीटर)?",
        RegexOption.IGNORE_CASE
    )

    fun parse(text: String?, buttonPayload: String?): ParsedInboundIntent {
        val today = LocalDate.now(zoneId)
        val tomorrow = today.plusDays(1)

        // 1. Check button / interactive payloads first
        if (!buttonPayload.isNullOrBlank()) {
            val payload = buttonPayload.trim()
            if (payload.equals("CONFIRM_ALL", ignoreCase = true) || payload.startsWith("CONFIRM_")) {
                val entryId = payload.substringAfter("CONFIRM_").takeIf { it != "ALL" }?.let { parseUuidOrNull(it) }
                return ParsedInboundIntent.Confirm(raw = payload, entryId = entryId)
            }
            if (payload.startsWith("DISPUTE_")) {
                val entryId = payload.substringAfter("DISPUTE_").let { parseUuidOrNull(it) }
                return ParsedInboundIntent.Dispute(raw = payload, entryId = entryId)
            }
        }

        if (text.isNullOrBlank()) {
            return ParsedInboundIntent.Unparsed(raw = "")
        }

        val trimmed = text.trim()

        // 2. Direct Confirmation
        if (confirmRegex.matches(trimmed)) {
            return ParsedInboundIntent.Confirm(raw = trimmed)
        }

        // 3. Direct Dispute
        if (disputeRegex.matches(trimmed)) {
            return ParsedInboundIntent.Dispute(raw = trimmed, reason = trimmed)
        }

        // 4. Skip / Holiday
        if (skipKeywordRegex.containsMatchIn(trimmed)) {
            return ParsedInboundIntent.Skip(
                raw = trimmed,
                fromDate = tomorrow,
                toDate = tomorrow,
                note = trimmed
            )
        }

        // 5. Special Hindi fractional quantities
        val hindiFractionQty = parseHindiFractionQuantity(trimmed)
        if (hindiFractionQty != null) {
            val targetDate = if (trimmed.contains("aaj", ignoreCase = true) || trimmed.contains("आज")) today else tomorrow
            return ParsedInboundIntent.Intent(
                raw = trimmed,
                qtyMilli = hindiFractionQty,
                serviceDate = targetDate,
                note = trimmed
            )
        }

        // 6. Explicit numeric quantity (e.g. "2L", "1.5 litre", "500ml")
        val qtyMatch = numericQtyRegex.find(trimmed)
        if (qtyMatch != null) {
            val numberStr = qtyMatch.groupValues[1]
            val unitStr = qtyMatch.groupValues[2].lowercase()
            val number = numberStr.toDoubleOrNull()
            if (number != null && number > 0.0) {
                val milli = if (unitStr == "ml" || unitStr == "milli" || unitStr == "मिलीलीटर") {
                    number.toLong()
                } else {
                    // Default to liters
                    (number * 1000.0).toLong()
                }
                val targetDate = if (trimmed.contains("aaj", ignoreCase = true) || trimmed.contains("आज")) today else tomorrow
                return ParsedInboundIntent.Intent(
                    raw = trimmed,
                    qtyMilli = milli,
                    serviceDate = targetDate,
                    note = trimmed
                )
            }
        }

        return ParsedInboundIntent.Unparsed(raw = trimmed)
    }

    private fun parseHindiFractionQuantity(text: String): Long? {
        val lower = text.lowercase()
        return when {
            lower.contains("आधा लीटर") || lower.contains("adha litre") || lower.contains("aadha liter") -> 500L
            lower.contains("डेढ़ लीटर") || lower.contains("dedh litre") || lower.contains("dhed litre") -> 1500L
            lower.contains("सवा लीटर") || lower.contains("sawa litre") -> 1250L
            lower.contains("ढाई लीटर") || lower.contains("dhai litre") -> 2500L
            lower.contains("पौने दो लीटर") || lower.contains("paune do litre") -> 1750L
            else -> null
        }
    }

    private fun parseUuidOrNull(str: String): UUID? {
        return try {
            UUID.fromString(str)
        } catch (e: Exception) {
            null
        }
    }
}
