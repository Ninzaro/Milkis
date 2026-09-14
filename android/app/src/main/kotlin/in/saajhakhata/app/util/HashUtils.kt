package `in`.saajhakhata.app.util

import java.security.MessageDigest

object HashUtils {

    /**
     * Computes SHA-256 hex string of a UTF-8 string.
     */
    fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
