package `in`.saajhakhata.api.link

import `in`.saajhakhata.domain.id.UuidV7
import `in`.saajhakhata.persist.entity.AppUserEntity
import `in`.saajhakhata.persist.entity.AuditEventEntity
import `in`.saajhakhata.persist.entity.LoginLinkEntity
import `in`.saajhakhata.persist.entity.MembershipEntity
import `in`.saajhakhata.persist.repository.AppUserRepository
import `in`.saajhakhata.persist.repository.AuditEventRepository
import `in`.saajhakhata.persist.repository.LoginLinkRepository
import `in`.saajhakhata.persist.repository.MembershipRepository
import `in`.saajhakhata.security.auth.AuthService
import `in`.saajhakhata.security.jwt.AuthTokens
import `in`.saajhakhata.security.jwt.AuthenticatedUser
import `in`.saajhakhata.security.jwt.JwtService
import `in`.saajhakhata.security.jwt.RoleClaim
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Duration
import java.time.Instant
import java.util.Base64
import java.util.UUID
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

class LinkRefusedException(val status: HttpStatus, val errorCode: String, message: String) : RuntimeException(message)

data class NewLink(val url: String, val expiresAt: Instant, val phonesConnected: Int)

/**
 * Login for people who should not have to type a number or a code. The owner sends a link; opening it
 * connects that phone to one home or one helper. It works once and can be cancelled before or after use.
 * Owners never get a link: a forwarded one would open the whole dairy.
 */
@Service
class LoginLinkService(
    private val loginLinkRepository: LoginLinkRepository,
    private val membershipRepository: MembershipRepository,
    private val appUserRepository: AppUserRepository,
    private val auditEventRepository: AuditEventRepository,
    private val authService: AuthService,
    private val jwtService: JwtService,
    @Value("\${saajhakhata.public-url}") private val publicUrl: String
) {
    private val random = SecureRandom()

    @Transactional
    fun create(membership: MembershipEntity, ownerUserId: UUID): NewLink {
        val now = Instant.now()
        val code = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also(random::nextBytes))
        // Only the newest link works, so an old one lying in a chat cannot be used
        loginLinkRepository.revokeUnused(membership.id, now)
        val link = LoginLinkEntity(
            id = UuidV7.newId(),
            tenantId = membership.tenantId,
            membershipId = membership.id,
            tokenHash = hash(code),
            expiresAt = now.plus(VALID_FOR),
            createdAt = now
        )
        loginLinkRepository.save(link)
        audit(membership, ownerUserId, "LOGIN_LINK_CREATED", now)
        // After #, so the code never reaches a server log or WhatsApp's link preview
        return NewLink(
            url = "${publicUrl.trimEnd('/')}/j#$code",
            expiresAt = link.expiresAt,
            phonesConnected = membershipRepository.findLinkedUserIds(membership.id).size
        )
    }

    /** Stops unused links and logs out the phones that used one, at the latest when their 15-minute token ends. */
    @Transactional
    fun cancel(membership: MembershipEntity, ownerUserId: UUID) {
        val now = Instant.now()
        loginLinkRepository.revokeAll(membership.id, now)
        audit(membership, ownerUserId, "LOGIN_LINK_CANCELLED", now)
    }

    /** Opens the link on a phone where nobody is logged in. */
    @Transactional
    fun redeem(code: String, deviceId: String): Pair<AuthTokens, RoleClaim> {
        val now = Instant.now()
        val link = loginLinkRepository.findByTokenHash(hash(code)) ?: throw notValid()

        val user = if (link.usedBy == null) {
            appUserRepository.save(AppUserEntity(id = UuidV7.newId(), phone = null, createdAt = now, updatedAt = now))
                .also { claim(link, it.id, deviceId, now) }
        } else {
            // The same phone again: its first answer was lost on the way
            val retry = link.revokedAt == null && link.usedDeviceId == deviceId &&
                link.usedAt?.isAfter(now.minus(RETRY_WITHIN)) == true
            if (!retry) throw notValid()
            appUserRepository.findById(link.usedBy!!).orElseThrow { notValid() }
        }
        val tokens = authService.issueTokens(user, deviceId)
        return tokens to joined(tokens.roles, link)
    }

    /** Opens the link on a phone that is already logged in, for example a home with two vendors. */
    @Transactional
    fun accept(code: String, user: AuthenticatedUser): Triple<String, List<RoleClaim>, RoleClaim> {
        val link = loginLinkRepository.findByTokenHash(hash(code)) ?: throw notValid()
        if (link.usedBy != user.userId) {
            // Access rules allow one role per dairy, and an owner would lose his own by opening a customer's link
            if (authService.resolveUserRoles(user.userId, user.phone).any { it.tenant_id == link.tenantId.toString() }) {
                throw LinkRefusedException(HttpStatus.CONFLICT, "ALREADY_MEMBER", "This phone is already connected to the dairy")
            }
            claim(link, user.userId, null, Instant.now())
        }
        val roles = authService.resolveUserRoles(user.userId, user.phone)
        return Triple(jwtService.createAccessToken(user.userId, user.phone, roles), roles, joined(roles, link))
    }

    private fun claim(link: LoginLinkEntity, userId: UUID, deviceId: String?, now: Instant) {
        if (loginLinkRepository.claim(link.tokenHash, userId, deviceId, now) != 1) throw notValid()
    }

    private fun joined(roles: List<RoleClaim>, link: LoginLinkEntity): RoleClaim =
        roles.firstOrNull { it.tenant_id == link.tenantId.toString() } ?: throw notValid()

    // One answer for unknown, used, cancelled and expired links
    private fun notValid() = LinkRefusedException(HttpStatus.GONE, "LINK_NOT_VALID", "This link no longer works")

    private fun audit(membership: MembershipEntity, ownerUserId: UUID, action: String, now: Instant) {
        auditEventRepository.save(
            AuditEventEntity(
                id = UuidV7.newId(),
                tenantId = membership.tenantId,
                actorUserId = ownerUserId,
                actorRole = "OWNER",
                action = action,
                entityType = "MEMBERSHIP",
                entityId = membership.id,
                details = """{"role":"${membership.role}"}""",
                createdAt = now
            )
        )
    }

    private fun hash(code: String): String =
        MessageDigest.getInstance("SHA-256").digest(code.toByteArray()).joinToString("") { "%02x".format(it) }

    private companion object {
        val VALID_FOR: Duration = Duration.ofDays(7)
        val RETRY_WITHIN: Duration = Duration.ofMinutes(10)
    }
}
