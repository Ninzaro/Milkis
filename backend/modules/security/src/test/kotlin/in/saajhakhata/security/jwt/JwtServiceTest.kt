package `in`.saajhakhata.security.jwt

import `in`.saajhakhata.domain.id.UuidV7
import java.util.UUID
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class JwtServiceTest {

    private val jwtSecret = "this-is-a-very-long-secret-key-that-is-at-least-256-bits-long-for-jwt-signing"
    private val jwtService = JwtService(jwtSecret, null)
    private val refreshTokenService = RefreshTokenService()

    @Test
    fun `refuses to start with a missing or short secret`() {
        assertThatThrownBy { JwtService("", null) }.isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy { JwtService("too-short", null) }.isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test
    fun `mints and verifies access token with claims`() {
        val userId = UuidV7.newId()
        val tenantId = UuidV7.newId()
        val roles = listOf(
            RoleClaim(tenant_id = tenantId.toString(), role = "OWNER"),
            RoleClaim(tenant_id = UuidV7.newId().toString(), role = "HOUSEHOLD", debtor_id = UuidV7.newId().toString())
        )

        val token = jwtService.createAccessToken(userId, "+919876543210", roles)
        assertThat(token).isNotBlank()

        val parsed = jwtService.parseAccessToken(token)
        assertThat(parsed).isNotNull
        assertThat(parsed!!.userId).isEqualTo(userId)
        assertThat(parsed.phone).isEqualTo("+919876543210")
        assertThat(parsed.roles).hasSize(2)
        assertThat(parsed.roles[0].role).isEqualTo("OWNER")
        assertThat(parsed.roles[1].debtor_id).isNotNull()
    }

    @Test
    fun `denylisting jti rejects subsequent token validation`() {
        val userId = UuidV7.newId()
        val token = jwtService.createAccessToken(userId, "+919876543210", emptyList())
        val parsed = jwtService.parseAccessToken(token)
        assertThat(parsed).isNotNull

        // Denylist token
        jwtService.denylistJti(parsed!!.jti)

        val rejected = jwtService.parseAccessToken(token)
        assertThat(rejected).isNull()
    }

    @Test
    fun `rotates refresh token and detects reuse`() {
        val userId = UuidV7.newId()
        val deviceId = "device-123"

        // 1. Initial issue
        val initialToken = refreshTokenService.createRefreshToken(userId, deviceId)
        assertThat(initialToken).isNotBlank()

        // 2. Normal rotation
        val rotationResult = refreshTokenService.rotateRefreshToken(initialToken, deviceId)
        assertThat(rotationResult).isInstanceOf(RefreshResult.Success::class.java)
        val rotatedToken = (rotationResult as RefreshResult.Success).newRefreshToken
        assertThat(rotatedToken).isNotEqualTo(initialToken)

        // 3. REUSE: Attempt to use the already-rotated initialToken again
        val reuseResult = refreshTokenService.rotateRefreshToken(initialToken, deviceId)
        assertThat(reuseResult).isInstanceOf(RefreshResult.ReuseDetected::class.java)

        // 4. Verification that family is revoked: even the rotatedToken is now revoked
        val subsequentAttempt = refreshTokenService.rotateRefreshToken(rotatedToken, deviceId)
        assertThat(subsequentAttempt).isInstanceOf(RefreshResult.InvalidOrExpired::class.java)
    }

    @Test
    fun `hasDeviceSession tracks active sessions and revokes them`() {
        val userId = UuidV7.newId()
        val deviceId = "device-tracking-test"

        assertThat(refreshTokenService.hasDeviceSession(deviceId)).isFalse()

        val token = refreshTokenService.createRefreshToken(userId, deviceId)
        assertThat(refreshTokenService.hasDeviceSession(deviceId)).isTrue()

        // Trigger reuse to revoke family
        refreshTokenService.rotateRefreshToken(token, deviceId)
        refreshTokenService.rotateRefreshToken(token, deviceId) // reuse

        // Device session should now be revoked
        assertThat(refreshTokenService.hasDeviceSession(deviceId)).isFalse()
    }
}
