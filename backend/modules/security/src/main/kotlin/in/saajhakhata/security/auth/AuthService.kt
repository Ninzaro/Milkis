package `in`.saajhakhata.security.auth

import `in`.saajhakhata.domain.id.UuidV7
import `in`.saajhakhata.persist.entity.AppUserEntity
import `in`.saajhakhata.persist.repository.AppUserRepository
import `in`.saajhakhata.persist.repository.DebtorRepository
import `in`.saajhakhata.persist.repository.MembershipRepository
import `in`.saajhakhata.security.jwt.AuthTokens
import `in`.saajhakhata.security.jwt.JwtService
import `in`.saajhakhata.security.jwt.RefreshTokenService
import `in`.saajhakhata.security.jwt.RefreshResult
import `in`.saajhakhata.security.jwt.RoleClaim
import `in`.saajhakhata.security.otp.OtpService
import `in`.saajhakhata.security.otp.OtpStartResult
import `in`.saajhakhata.security.otp.OtpVerifyResult
import `in`.saajhakhata.security.phone.PhoneUtils
import java.time.Instant
import java.util.UUID
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

sealed class VerifyAuthResult {
    data class Success(val tokens: AuthTokens) : VerifyAuthResult()
    object InvalidOtp : VerifyAuthResult()
    object ExpiredOrNotFound : VerifyAuthResult()
    object InvalidPhone : VerifyAuthResult()
}

sealed class RefreshAuthResult {
    data class Success(val tokens: AuthTokens) : RefreshAuthResult()
    object InvalidOrExpired : RefreshAuthResult()
    object ReuseDetected : RefreshAuthResult()
}

@Service
class AuthService(
    private val otpService: OtpService,
    private val jwtService: JwtService,
    private val refreshTokenService: RefreshTokenService,
    private val appUserRepository: AppUserRepository,
    private val membershipRepository: MembershipRepository,
    private val debtorRepository: DebtorRepository,
    private val firebaseTokenVerifier: `in`.saajhakhata.security.otp.FirebaseTokenVerifier
) {

    fun startOtp(
        phone: String,
        deviceId: String,
        clientIp: String,
        playIntegrityToken: String? = null
    ): OtpStartResult {
        val isKnownDevice = refreshTokenService.hasDeviceSession(deviceId)
        return otpService.startOtp(
            rawPhone = phone,
            deviceId = deviceId,
            clientIp = clientIp,
            playIntegrityToken = playIntegrityToken,
            isKnownDevice = isKnownDevice
        )
    }

    @Transactional
    fun verifyOtp(
        rawPhone: String,
        otpCode: String,
        deviceId: String
    ): VerifyAuthResult {
        val phone = PhoneUtils.normalizeInE164(rawPhone) ?: return VerifyAuthResult.InvalidPhone

        val verifyResult = otpService.verifyOtp(phone, otpCode, deviceId)
        if (verifyResult !is OtpVerifyResult.Success) {
            return when (verifyResult) {
                is OtpVerifyResult.InvalidOtp -> VerifyAuthResult.InvalidOtp
                is OtpVerifyResult.ExpiredOrNotFound -> VerifyAuthResult.ExpiredOrNotFound
                else -> VerifyAuthResult.InvalidOtp
            }
        }

        return completeLogin(phone, deviceId)
    }

    @Transactional
    fun verifyFirebaseToken(
        idToken: String,
        deviceId: String
    ): VerifyAuthResult {
        val identity = firebaseTokenVerifier.verifyToken(idToken)
            ?: return VerifyAuthResult.InvalidOtp

        if (identity.phone != null) return completeLogin(identity.phone, deviceId)

        // A Google account. It is known by its own id and never matched to a phone number.
        val now = Instant.now()
        val user = appUserRepository.findByFirebaseUid(identity.uid)
            ?: appUserRepository.save(
                AppUserEntity(id = UuidV7.newId(), phone = null, createdAt = now, updatedAt = now, firebaseUid = identity.uid)
            )
        return VerifyAuthResult.Success(issueTokens(user, deviceId))
    }

    private fun completeLogin(phone: String, deviceId: String): VerifyAuthResult.Success {
        // 1. Find or create AppUser
        val user = findOrCreateUser(phone)

        // 2. Household first install (§12): match membership.phone, attach user_id
        membershipRepository.attachUserIdToPhoneMemberships(user.id, phone, Instant.now())

        return VerifyAuthResult.Success(issueTokens(user, deviceId))
    }

    /** Access token (15 min) and refresh token (30 days, hashed in device_session) with the user's current roles. */
    fun issueTokens(user: AppUserEntity, deviceId: String): AuthTokens {
        val roles = resolveUserRoles(user.id, user.phone)
        return AuthTokens(
            accessToken = jwtService.createAccessToken(user.id, user.phone, roles),
            refreshToken = refreshTokenService.createRefreshToken(user.id, deviceId),
            roles = roles
        )
    }

    @Transactional
    fun refreshToken(rawRefreshToken: String, deviceId: String): RefreshAuthResult {
        val refreshResult = refreshTokenService.rotateRefreshToken(rawRefreshToken, deviceId)
        if (refreshResult !is RefreshResult.Success) {
            return when (refreshResult) {
                is RefreshResult.ReuseDetected -> RefreshAuthResult.ReuseDetected
                else -> RefreshAuthResult.InvalidOrExpired
            }
        }

        val user = appUserRepository.findById(refreshResult.userId).orElse(null)
            ?: return RefreshAuthResult.InvalidOrExpired

        val roles = resolveUserRoles(user.id, user.phone)
        val newAccessToken = jwtService.createAccessToken(user.id, user.phone, roles)

        return RefreshAuthResult.Success(
            AuthTokens(
                accessToken = newAccessToken,
                refreshToken = refreshResult.newRefreshToken,
                roles = roles
            )
        )
    }

    private fun findOrCreateUser(phone: String): AppUserEntity {
        val existing = appUserRepository.findByPhone(phone)
        if (existing != null) return existing

        val now = Instant.now()
        val id = UuidV7.newId()
        appUserRepository.insertOrUpdate(id, phone, now, now)
        return appUserRepository.findByPhone(phone) ?: AppUserEntity(
            id = id,
            phone = phone,
            createdAt = now,
            updatedAt = now
        )
    }

    fun resolveUserRoles(userId: UUID, phone: String?): List<RoleClaim> {
        val byPhone = phone?.let { membershipRepository.findAllByPhone(it) }.orEmpty()
        val memberships = (byPhone + membershipRepository.findAllForUser(userId))
            .distinctBy { it.id }
            .filter { it.status == "ACTIVE" }
        return memberships.map { m ->
            val debtorId = if (m.role == "HOUSEHOLD") {
                debtorRepository.findByPrimaryMembershipId(m.id)?.id?.toString()
            } else null

            RoleClaim(
                tenant_id = m.tenantId.toString(),
                role = m.role,
                debtor_id = debtorId
            )
        }
    }
}
