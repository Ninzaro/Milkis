package `in`.saajhakhata.security.jwt

import `in`.saajhakhata.domain.id.UuidV7
import io.jsonwebtoken.Claims
import io.jsonwebtoken.Jwts
import io.jsonwebtoken.security.Keys
import java.nio.charset.StandardCharsets
import java.time.Duration
import java.time.Instant
import java.util.Date
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.SecretKey
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.stereotype.Service

data class RoleClaim(
    val tenant_id: String,
    val role: String,
    val debtor_id: String? = null
)

data class AuthTokens(
    val accessToken: String,
    val refreshToken: String,
    val tokenType: String = "Bearer",
    val expiresInSeconds: Long = 900, // 15 minutes
    val roles: List<RoleClaim>
)

data class AuthenticatedUser(
    val userId: UUID,
    val phone: String?,
    val roles: List<RoleClaim>,
    val jti: String
)

@Service
class JwtService(
    @Value("\${saajhakhata.jwt.secret}")
    private val jwtSecretString: String,
    @Autowired(required = false) private val redisTemplate: StringRedisTemplate?
) {
    private val logger = LoggerFactory.getLogger(JwtService::class.java)

    init {
        // Fail at startup, not at the first login
        require(jwtSecretString.toByteArray(StandardCharsets.UTF_8).size >= 32) {
            "saajhakhata.jwt.secret (SAAJHAKHATA_JWT_SECRET) must be at least 32 bytes"
        }
    }

    private val secretKey: SecretKey by lazy {
        Keys.hmacShaKeyFor(jwtSecretString.toByteArray(StandardCharsets.UTF_8))
    }

    // In-memory denylist for tests or when Redis is absent
    private val localDenylist = ConcurrentHashMap<String, Long>()

    companion object {
        const val ACCESS_TOKEN_TTL_SECONDS = 900L // 15 minutes
        const val REFRESH_TOKEN_TTL_SECONDS = 30L * 86400L // 30 days
    }

    /**
     * Mints an access token for an authenticated user with their associated roles.
     * Invariant (§12): No selected `tid` in the token.
     */
    fun createAccessToken(userId: UUID, phone: String?, roles: List<RoleClaim>): String {
        val now = Instant.now()
        val exp = now.plusSeconds(ACCESS_TOKEN_TTL_SECONDS)
        val jti = UuidV7.newId().toString()

        val rolesPayload = roles.map {
            val map = mutableMapOf<String, Any>(
                "tenant_id" to it.tenant_id,
                "role" to it.role
            )
            it.debtor_id?.let { debtorId -> map["debtor_id"] = debtorId }
            map
        }

        return Jwts.builder()
            .subject(userId.toString())
            .apply { phone?.let { claim("phone", it) } }
            .claim("roles", rolesPayload)
            .claim("ver", 1)
            .id(jti)
            .issuedAt(Date.from(now))
            .expiration(Date.from(exp))
            .signWith(secretKey)
            .compact()
    }

    /**
     * Parses and validates an access token. Returns AuthenticatedUser or null if invalid/expired/denylisted.
     */
    fun parseAccessToken(token: String): AuthenticatedUser? {
        return try {
            val claims: Claims = Jwts.parser()
                .verifyWith(secretKey)
                .build()
                .parseSignedClaims(token)
                .payload

            val jti = claims.id ?: return null
            if (isJtiDenylisted(jti)) {
                logger.warn("Rejected access token with denylisted jti: {}", jti)
                return null
            }

            val userId = UUID.fromString(claims.subject)
            val phone = claims.get("phone", String::class.java)

            @Suppress("UNCHECKED_CAST")
            val rawRoles = claims.get("roles", List::class.java) as? List<Map<String, Any>> ?: emptyList()
            val roles = rawRoles.map {
                RoleClaim(
                    tenant_id = it["tenant_id"].toString(),
                    role = it["role"].toString(),
                    debtor_id = it["debtor_id"]?.toString()
                )
            }

            AuthenticatedUser(userId, phone, roles, jti)
        } catch (e: Exception) {
            logger.debug("Failed to parse or validate access token: {}", e.message)
            null
        }
    }

    /**
     * Denylists a token's jti in Redis until its expiration time (§7, §12).
     */
    fun denylistJti(jti: String, remainingTtlSeconds: Long = ACCESS_TOKEN_TTL_SECONDS) {
        if (redisTemplate != null) {
            try {
                redisTemplate.opsForValue().set("sess:deny:$jti", "1", Duration.ofSeconds(remainingTtlSeconds))
                return
            } catch (e: Exception) {
                logger.warn("Failed to write to Redis denylist: {}", e.message)
            }
        }
        val expiresAt = System.currentTimeMillis() + (remainingTtlSeconds * 1000L)
        localDenylist[jti] = expiresAt
    }

    fun isJtiDenylisted(jti: String): Boolean {
        if (redisTemplate != null) {
            try {
                val exists = redisTemplate.hasKey("sess:deny:$jti")
                if (exists == true) return true
            } catch (e: Exception) {
                logger.warn("Failed to check Redis denylist: {}", e.message)
            }
        }
        val expiresAt = localDenylist[jti] ?: return false
        return if (System.currentTimeMillis() <= expiresAt) {
            true
        } else {
            localDenylist.remove(jti)
            false
        }
    }
}
