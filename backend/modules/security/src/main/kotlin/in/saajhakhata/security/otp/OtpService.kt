package `in`.saajhakhata.security.otp

import `in`.saajhakhata.security.phone.PhoneUtils
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.stereotype.Service

sealed class OtpStartResult {
    data class Success(val retryAfterSeconds: Int = 60) : OtpStartResult()
    data class RateLimited(val reason: String, val retryAfterSeconds: Int) : OtpStartResult()
    object InvalidPhone : OtpStartResult()
    data class IntegrityRequired(val message: String) : OtpStartResult()
    object NotSent : OtpStartResult()
}

sealed class OtpVerifyResult {
    object Success : OtpVerifyResult()
    object InvalidOtp : OtpVerifyResult()
    object ExpiredOrNotFound : OtpVerifyResult()
}

@Service
class OtpService(
    private val otpSender: OtpSender,
    @Autowired(required = false) private val redisTemplate: StringRedisTemplate?,
    @Value("\${saajhakhata.security.play-integrity-enforced:false}")
    private val playIntegrityEnforced: Boolean = false
) {
    private val logger = LoggerFactory.getLogger(OtpService::class.java)
    private val secureRandom = SecureRandom()

    // In-memory fallbacks when Redis is absent (e.g. lightweight unit tests)
    private val localRateLimit = ConcurrentHashMap<String, MutableList<Long>>()
    private val localOtpStore = ConcurrentHashMap<String, StoredOtp>()
    private val localFailureCounts = ConcurrentHashMap<String, Int>()
    private val localVerifyAttempts = ConcurrentHashMap<String, Int>()

    data class StoredOtp(val hash: String, val expiresAtMillis: Long)

    companion object {
        const val MAX_PHONE_PER_HOUR = 5
        const val MAX_DEVICE_PER_HOUR = 10
        const val MAX_IP_PER_HOUR = 30
        const val OTP_TTL_SECONDS = 600L // 10 minutes
        const val MAX_VERIFY_ATTEMPTS = 5 // per issued OTP, so a 6-digit code cannot be guessed
    }

    /**
     * Starts the OTP flow for a given phone and device.
     */
    fun startOtp(
        rawPhone: String,
        deviceId: String,
        clientIp: String,
        playIntegrityToken: String? = null,
        isKnownDevice: Boolean = false
    ): OtpStartResult {
        val phone = PhoneUtils.normalizeInE164(rawPhone) ?: return OtpStartResult.InvalidPhone

        // Play Integrity check (§12):
        // 1. Unknown device (no device_session): Play Integrity required on start (0 failures)
        // 2. Known device: Play Integrity required after 2 failures
        val failures = getFailureCount(deviceId)
        val integrityRequired = (!isKnownDevice && playIntegrityEnforced) || (isKnownDevice && failures >= 2)
        if (integrityRequired && playIntegrityToken.isNullOrBlank()) {
            return OtpStartResult.IntegrityRequired(
                if (!isKnownDevice) "Play Integrity token required for unknown device"
                else "Play Integrity token required after multiple verification failures"
            )
        }

        // 1. Rate Limit Checks
        if (!checkRateLimit("ratelimit:otp:phone:$phone", MAX_PHONE_PER_HOUR)) {
            return OtpStartResult.RateLimited("Phone rate limit exceeded (max 5/hour)", 3600)
        }
        if (!checkRateLimit("ratelimit:otp:device:$deviceId", MAX_DEVICE_PER_HOUR)) {
            return OtpStartResult.RateLimited("Device rate limit exceeded (max 10/hour)", 3600)
        }
        if (!checkRateLimit("ratelimit:otp:ip:$clientIp", MAX_IP_PER_HOUR)) {
            return OtpStartResult.RateLimited("IP rate limit exceeded (max 30/hour)", 3600)
        }

        // 2. Generate 6-digit cryptographically secure OTP
        val otpNum = secureRandom.nextInt(900_000) + 100_000
        val otpString = otpNum.toString()
        val otpHash = hashOtp(phone, otpString)

        // 3. Store OTP Hash with 10-min TTL (Never log OTP)
        storeOtpHash(phone, otpHash, OTP_TTL_SECONDS)

        // 4. Dispatch via OtpSender
        if (!otpSender.sendOtp(phone, otpString)) {
            removeOtp(phone)
            return OtpStartResult.NotSent
        }

        return OtpStartResult.Success(retryAfterSeconds = 60)
    }

    /**
     * Verifies the OTP code for a normalized phone number.
     */
    fun verifyOtp(rawPhone: String, otpCode: String, deviceId: String? = null): OtpVerifyResult {
        val phone = PhoneUtils.normalizeInE164(rawPhone) ?: return OtpVerifyResult.InvalidOtp
        val trimmedOtp = otpCode.trim()
        val submittedHash = hashOtp(phone, trimmedOtp)

        val storedHash = getStoredOtpHash(phone) ?: return OtpVerifyResult.ExpiredOrNotFound

        // Count before comparing, so parallel guesses cannot slip past the limit.
        // Keyed by phone because the caller chooses the device id.
        if (incrementVerifyAttempts(phone) > MAX_VERIFY_ATTEMPTS) {
            removeOtp(phone)
            return OtpVerifyResult.ExpiredOrNotFound
        }

        val isMatch = MessageDigest.isEqual(
            submittedHash.toByteArray(StandardCharsets.UTF_8),
            storedHash.toByteArray(StandardCharsets.UTF_8)
        )

        return if (isMatch) {
            // Delete OTP immediately upon successful verification (single-use)
            removeOtp(phone)
            if (deviceId != null) {
                clearFailure(deviceId)
            }
            OtpVerifyResult.Success
        } else {
            if (deviceId != null) {
                recordFailure(deviceId)
            }
            OtpVerifyResult.InvalidOtp
        }
    }

    fun getFailureCount(deviceId: String): Int {
        if (redisTemplate != null) {
            try {
                val countStr = redisTemplate.opsForValue().get("otp:fail:device:$deviceId")
                return countStr?.toIntOrNull() ?: 0
            } catch (e: Exception) {
                logger.warn("Redis getFailureCount failed, falling back to in-memory: {}", e.message)
            }
        }
        return localFailureCounts[deviceId] ?: 0
    }

    fun recordFailure(deviceId: String) {
        if (redisTemplate != null) {
            try {
                val key = "otp:fail:device:$deviceId"
                val count = redisTemplate.opsForValue().increment(key) ?: 1L
                if (count == 1L) {
                    redisTemplate.expire(key, Duration.ofHours(1))
                }
                return
            } catch (e: Exception) {
                logger.warn("Redis recordFailure failed, falling back to in-memory: {}", e.message)
            }
        }
        localFailureCounts.merge(deviceId, 1) { old, one -> old + one }
    }

    fun clearFailure(deviceId: String) {
        if (redisTemplate != null) {
            try {
                redisTemplate.delete("otp:fail:device:$deviceId")
            } catch (e: Exception) {
                logger.warn("Redis clearFailure failed: {}", e.message)
            }
        }
        localFailureCounts.remove(deviceId)
    }

    private fun checkRateLimit(key: String, maxPerHour: Int): Boolean {
        if (redisTemplate != null) {
            try {
                val current = redisTemplate.opsForValue().increment(key) ?: 1L
                if (current == 1L) {
                    redisTemplate.expire(key, Duration.ofHours(1))
                }
                return current <= maxPerHour
            } catch (e: Exception) {
                logger.warn("Redis rate limit check failed, falling back to in-memory: {}", e.message)
            }
        }

        // In-memory fallback
        val now = System.currentTimeMillis()
        val oneHourAgo = now - 3600_000L
        val timestamps = localRateLimit.computeIfAbsent(key) { mutableListOf() }
        synchronized(timestamps) {
            timestamps.removeIf { it < oneHourAgo }
            return if (timestamps.size < maxPerHour) {
                timestamps.add(now)
                true
            } else {
                false
            }
        }
    }

    private fun incrementVerifyAttempts(phone: String): Int {
        if (redisTemplate != null) {
            try {
                val key = "otp:attempts:$phone"
                val count = redisTemplate.opsForValue().increment(key) ?: 1L
                if (count == 1L) {
                    redisTemplate.expire(key, Duration.ofSeconds(OTP_TTL_SECONDS))
                }
                return count.toInt()
            } catch (e: Exception) {
                logger.warn("Redis OTP attempt count failed, falling back to in-memory: {}", e.message)
            }
        }
        return localVerifyAttempts.merge(phone, 1) { old, one -> old + one } ?: 1
    }

    private fun storeOtpHash(phone: String, hash: String, ttlSeconds: Long) {
        // A new code gets a fresh set of attempts
        localVerifyAttempts.remove(phone)
        if (redisTemplate != null) {
            try {
                redisTemplate.delete("otp:attempts:$phone")
                redisTemplate.opsForValue().set("otp:$phone", hash, Duration.ofSeconds(ttlSeconds))
                return
            } catch (e: Exception) {
                logger.warn("Redis OTP store failed, falling back to in-memory: {}", e.message)
            }
        }
        val expiresAt = System.currentTimeMillis() + (ttlSeconds * 1000L)
        localOtpStore[phone] = StoredOtp(hash, expiresAt)
    }

    private fun getStoredOtpHash(phone: String): String? {
        if (redisTemplate != null) {
            try {
                return redisTemplate.opsForValue().get("otp:$phone")
            } catch (e: Exception) {
                logger.warn("Redis OTP lookup failed, falling back to in-memory: {}", e.message)
            }
        }
        val stored = localOtpStore[phone] ?: return null
        return if (System.currentTimeMillis() <= stored.expiresAtMillis) {
            stored.hash
        } else {
            localOtpStore.remove(phone)
            null
        }
    }

    private fun removeOtp(phone: String) {
        if (redisTemplate != null) {
            try {
                redisTemplate.delete("otp:$phone")
            } catch (e: Exception) {
                logger.warn("Redis OTP deletion failed: {}", e.message)
            }
        }
        localOtpStore.remove(phone)
    }

    private fun hashOtp(phone: String, otp: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val input = "$phone:$otp".toByteArray(StandardCharsets.UTF_8)
        return digest.digest(input).joinToString("") { "%02x".format(it) }
    }
}
