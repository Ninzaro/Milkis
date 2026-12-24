package `in`.saajhakhata.app.security

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

sealed interface PinCheck {
    data object Ok : PinCheck
    data object Wrong : PinCheck
    data class Wait(val seconds: Int) : PinCheck
}

/** Four digits guard the screen, for phones without a lock of their own. Stored salted and hashed, never as typed. */
object Pin {
    const val LENGTH = 4
    const val TRIES_BEFORE_WAIT = 5
    const val WAIT_MS = 30_000L

    // SHA1 variant: the only PBKDF2 that Android 7 has
    private const val ALGORITHM = "PBKDF2WithHmacSHA1"
    private const val ROUNDS = 50_000

    fun hash(pin: String): String {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        return "${salt.toHex()}:${derive(pin, salt).toHex()}"
    }

    fun matches(pin: String, stored: String): Boolean {
        val (salt, expected) = stored.split(":")
        val actual = derive(pin, salt.chunked(2).map { it.toInt(16).toByte() }.toByteArray())
        return MessageDigest.isEqual(actual.toHex().toByteArray(), expected.toByteArray())
    }

    private fun derive(pin: String, salt: ByteArray): ByteArray =
        SecretKeyFactory.getInstance(ALGORITHM).generateSecret(PBEKeySpec(pin.toCharArray(), salt, ROUNDS, 160)).encoded

    private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }
}
