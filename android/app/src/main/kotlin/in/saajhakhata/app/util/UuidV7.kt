package `in`.saajhakhata.app.util

import java.security.SecureRandom
import java.util.UUID

/**
 * RFC 9562 UUIDv7 Generator.
 *
 * Provides time-sortable, 128-bit identifiers native to PostgreSQL UUID and Room SQLite.
 *
 * Structure:
 * - 48 bits: Unix timestamp in milliseconds
 * - 4 bits: Version (0b0111 = 7)
 * - 12 bits: Monotonic counter / sequence
 * - 2 bits: Variant (0b10)
 * - 62 bits: Cryptographically secure random data
 */
object UuidV7 {

    private val random = SecureRandom()
    private var lastTimestamp = -1L
    private var sequence = 0L

    /**
     * Generates a new time-ordered UUIDv7.
     */
    @Synchronized
    fun newId(timestampMillis: Long = System.currentTimeMillis()): UUID {
        var ts = timestampMillis
        if (ts <= lastTimestamp) {
            sequence++
            if (sequence > 0x0FFFL) {
                // Overflow within the same millisecond -> advance timestamp by 1 ms
                ts = lastTimestamp + 1
                sequence = 0
            } else {
                ts = lastTimestamp
            }
        } else {
            lastTimestamp = ts
            sequence = (random.nextInt(0x400)).toLong() // seed with random offset within 12-bit space
        }

        val msb = (ts shl 16) or (0x7000L) or (sequence and 0x0FFFL)
        val randB = random.nextLong()
        // Variant: top two bits must be 10 (0x8000_0000_0000_0000L .. 0xBFFF_FFFF_FFFF_FFFFL)
        val lsb = (randB and 0x3FFFFFFFFFFFFFFFL) or Long.MIN_VALUE

        return UUID(msb, lsb)
    }

    /**
     * Returns a string representation of a new UUIDv7.
     */
    fun newString(): String = newId().toString()

    /**
     * Extracts the millisecond timestamp from a UUIDv7.
     */
    fun extractTimestamp(uuid: UUID): Long {
        return uuid.mostSignificantBits ushr 16
    }

    /**
     * Returns true if the given UUID is a valid version 7 UUID.
     */
    fun isVersion7(uuid: UUID): Boolean {
        return uuid.version() == 7 && uuid.variant() == 2
    }
}
