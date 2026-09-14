package `in`.saajhakhata.security.jwt

import `in`.saajhakhata.domain.id.UuidV7
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Duration
import java.time.Instant
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import `in`.saajhakhata.persist.entity.DeviceSessionEntity
import `in`.saajhakhata.persist.repository.DeviceSessionRepository
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

sealed class RefreshResult {
    data class Success(val newRefreshToken: String, val userId: UUID, val deviceId: String) : RefreshResult()
    object InvalidOrExpired : RefreshResult()
    object ReuseDetected : RefreshResult()
}

data class TokenFamilyRecord(
    val familyId: UUID,
    val userId: UUID,
    val deviceId: String,
    var status: TokenStatus,
    val expiresAt: Instant
)

enum class TokenStatus {
    ACTIVE,
    USED,
    REVOKED
}

@Service
class RefreshTokenService(
    @Autowired(required = false) private val deviceSessionRepository: DeviceSessionRepository? = null
) {
    private val logger = LoggerFactory.getLogger(RefreshTokenService::class.java)
    private val random = SecureRandom()

    // In-memory fallback when repository is not configured (e.g. lightweight unit tests)
    private val tokenStore = ConcurrentHashMap<String, TokenFamilyRecord>()
    private val familyTokens = ConcurrentHashMap<UUID, MutableSet<String>>()

    companion object {
        const val REFRESH_TOKEN_TTL_DAYS = 30L
    }

    /**
     * Checks if a device has an active or valid session history (§12).
     */
    fun hasDeviceSession(deviceId: String): Boolean {
        return if (deviceSessionRepository != null) {
            deviceSessionRepository.existsByDeviceIdAndStatusNot(deviceId, "REVOKED")
        } else {
            tokenStore.values.any { it.deviceId == deviceId && it.status != TokenStatus.REVOKED }
        }
    }

    /**
     * Issues a new initial refresh token and starts a new token family.
     */
    @Transactional
    fun createRefreshToken(userId: UUID, deviceId: String): String {
        val familyId = UuidV7.newId()
        val rawToken = generateRandomToken()
        val hash = hashToken(rawToken)

        val now = Instant.now()
        val expiresAt = now.plus(Duration.ofDays(REFRESH_TOKEN_TTL_DAYS))

        if (deviceSessionRepository != null) {
            val entity = DeviceSessionEntity(
                id = UuidV7.newId(),
                userId = userId,
                deviceId = deviceId,
                familyId = familyId,
                refreshTokenHash = hash,
                status = "ACTIVE",
                expiresAt = expiresAt,
                createdAt = now,
                updatedAt = now
            )
            deviceSessionRepository.save(entity)
        } else {
            val record = TokenFamilyRecord(
                familyId = familyId,
                userId = userId,
                deviceId = deviceId,
                status = TokenStatus.ACTIVE,
                expiresAt = expiresAt
            )
            tokenStore[hash] = record
            familyTokens.computeIfAbsent(familyId) { ConcurrentHashMap.newKeySet() }.add(hash)
        }

        return rawToken
    }

    /**
     * Rotates a refresh token.
     * Enforces single-use rotation and family revocation on reuse (§12).
     */
    @Transactional
    fun rotateRefreshToken(rawToken: String, deviceId: String): RefreshResult {
        val hash = hashToken(rawToken)

        if (deviceSessionRepository != null) {
            val entity = deviceSessionRepository.findByRefreshTokenHash(hash)
                ?: return RefreshResult.InvalidOrExpired

            if (Instant.now().isAfter(entity.expiresAt)) {
                return RefreshResult.InvalidOrExpired
            }

            if (entity.status == "USED" || entity.status == "REVOKED") {
                logger.warn("Refresh token reuse detected for family {}! Revoking family.", entity.familyId)
                revokeFamily(entity.familyId)
                return RefreshResult.ReuseDetected
            }

            // Mark current token as USED
            val now = Instant.now()
            deviceSessionRepository.save(entity.copy(status = "USED", updatedAt = now))

            // Issue new rotated token in the same family
            val newRawToken = generateRandomToken()
            val newHash = hashToken(newRawToken)
            val newExpiresAt = now.plus(Duration.ofDays(REFRESH_TOKEN_TTL_DAYS))

            val newEntity = DeviceSessionEntity(
                id = UuidV7.newId(),
                userId = entity.userId,
                deviceId = deviceId,
                familyId = entity.familyId,
                refreshTokenHash = newHash,
                status = "ACTIVE",
                expiresAt = newExpiresAt,
                createdAt = now,
                updatedAt = now
            )
            deviceSessionRepository.save(newEntity)

            return RefreshResult.Success(newRawToken, entity.userId, deviceId)
        } else {
            val record = tokenStore[hash] ?: return RefreshResult.InvalidOrExpired

            // Expiry check
            if (Instant.now().isAfter(record.expiresAt)) {
                tokenStore.remove(hash)
                return RefreshResult.InvalidOrExpired
            }

            // Reuse detection (§12): If an already-used or revoked token is presented, revoke the entire family!
            if (record.status == TokenStatus.USED || record.status == TokenStatus.REVOKED) {
                logger.warn("Refresh token reuse detected for family {}! Revoking family.", record.familyId)
                revokeFamily(record.familyId)
                return RefreshResult.ReuseDetected
            }

            // Mark current token as USED
            record.status = TokenStatus.USED

            // Issue new rotated token in the same family
            val newRawToken = generateRandomToken()
            val newHash = hashToken(newRawToken)

            val newRecord = TokenFamilyRecord(
                familyId = record.familyId,
                userId = record.userId,
                deviceId = deviceId,
                status = TokenStatus.ACTIVE,
                expiresAt = Instant.now().plus(Duration.ofDays(REFRESH_TOKEN_TTL_DAYS))
            )

            tokenStore[newHash] = newRecord
            familyTokens[record.familyId]?.add(newHash)

            return RefreshResult.Success(newRawToken, record.userId, deviceId)
        }
    }

    /**
     * Revokes all tokens belonging to a given family.
     */
    @Transactional
    fun revokeFamily(familyId: UUID) {
        if (deviceSessionRepository != null) {
            deviceSessionRepository.revokeFamily(familyId, Instant.now())
        } else {
            val hashes = familyTokens.remove(familyId) ?: return
            for (hash in hashes) {
                tokenStore[hash]?.status = TokenStatus.REVOKED
                tokenStore.remove(hash)
            }
        }
    }

    private fun generateRandomToken(): String {
        val bytes = ByteArray(32)
        random.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    private fun hashToken(token: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val hashBytes = digest.digest(token.toByteArray(StandardCharsets.UTF_8))
        return hashBytes.joinToString("") { "%02x".format(it) }
    }
}
