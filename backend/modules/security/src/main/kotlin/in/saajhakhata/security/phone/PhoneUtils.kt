package `in`.saajhakhata.security.phone

/**
 * Standard Indian E.164 phone normalization.
 * References: docs/design.md (§12), security-review skill.
 *
 * Normalizes input phone numbers to E.164 format: +91[6-9]\d{9}.
 * Strips 'whatsapp:' prefix, spaces, dashes, parentheses, and leading plus.
 * Rejects landlines, 11-digit STD numbers, international numbers, and invalid prefixes.
 */
object PhoneUtils {

    @JvmStatic
    fun normalizeInE164(raw: String?): String? {
        if (raw.isNullOrBlank()) return null

        val s = raw.lowercase()
            .replace("whatsapp:", "")
            .replace(Regex("[\\s\\-()]"), "")
            .replaceFirst(Regex("^\\+"), "")

        val ten = when {
            s.matches(Regex("^[6-9]\\d{9}$")) -> s
            s.matches(Regex("^91[6-9]\\d{9}$")) -> s.drop(2)
            s.matches(Regex("^0[6-9]\\d{9}$")) -> s.drop(1)
            else -> return null
        }

        return "+91$ten"
    }

    @JvmStatic
    fun isValidE164(phone: String?): Boolean {
        return phone != null && phone.matches(Regex("^\\+91[6-9]\\d{9}$"))
    }
}
