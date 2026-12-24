package `in`.saajhakhata.security.otp

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test

class OtpServiceTest {

    private val mockOtpSender = MockOtpSender()
    private val otpService = OtpService(mockOtpSender, null)

    @Test
    fun `starts and verifies OTP successfully`() {
        val phone = "+919876543210"
        val deviceId = "device-test"
        val ip = "127.0.0.1"

        val startResult = otpService.startOtp(phone, deviceId, ip)
        assertThat(startResult).isInstanceOf(OtpStartResult.Success::class.java)

        val sentOtp = mockOtpSender.lastSentOtps[phone]
        assertThat(sentOtp).isNotNull()
        assertThat(sentOtp).hasSize(6)

        // 1. Verify with wrong OTP -> InvalidOtp
        val wrongVerify = otpService.verifyOtp(phone, "000000")
        assertThat(wrongVerify).isEqualTo(OtpVerifyResult.InvalidOtp)

        // 2. Verify with correct OTP -> Success
        val correctVerify = otpService.verifyOtp(phone, sentOtp!!)
        assertThat(correctVerify).isEqualTo(OtpVerifyResult.Success)

        // 3. Single-use: Subsequent verification of same OTP -> ExpiredOrNotFound
        val reusedVerify = otpService.verifyOtp(phone, sentOtp)
        assertThat(reusedVerify).isEqualTo(OtpVerifyResult.ExpiredOrNotFound)
    }

    @Test
    fun `no master code - 123456 is rejected without a matching OTP`() {
        val phone = "+919876500001"
        assertThat(otpService.verifyOtp(phone, "123456")).isEqualTo(OtpVerifyResult.ExpiredOrNotFound)

        otpService.startOtp(phone, "device-master", "127.0.0.1")
        // 123456 can be the real code once in 900,000 runs
        assumeTrue(mockOtpSender.lastSentOtps[phone] != "123456")
        assertThat(otpService.verifyOtp(phone, "123456")).isEqualTo(OtpVerifyResult.InvalidOtp)
    }

    @Test
    fun `OTP is burned after too many wrong guesses even from different devices`() {
        val phone = "+919876500002"
        otpService.startOtp(phone, "device-real", "127.0.0.1")
        val sentOtp = mockOtpSender.lastSentOtps[phone]!!

        repeat(OtpService.MAX_VERIFY_ATTEMPTS) { i ->
            assertThat(otpService.verifyOtp(phone, "000000", "attacker-$i")).isEqualTo(OtpVerifyResult.InvalidOtp)
        }
        assertThat(otpService.verifyOtp(phone, sentOtp, "device-real")).isEqualTo(OtpVerifyResult.ExpiredOrNotFound)

        // A newly requested code works again
        otpService.startOtp(phone, "device-real", "127.0.0.1")
        assertThat(otpService.verifyOtp(phone, mockOtpSender.lastSentOtps[phone]!!, "device-real"))
            .isEqualTo(OtpVerifyResult.Success)
    }

    @Test
    fun `rejects invalid phone format`() {
        val result = otpService.startOtp("0112345678", "device-test", "127.0.0.1")
        assertThat(result).isEqualTo(OtpStartResult.InvalidPhone)
    }

    @Test
    fun `enforces rate limits per phone`() {
        val phone = "+919888877777"
        val deviceId = "device-rate"
        val ip = "10.0.0.1"

        repeat(OtpService.MAX_PHONE_PER_HOUR) {
            val res = otpService.startOtp(phone, deviceId, ip)
            assertThat(res).isInstanceOf(OtpStartResult.Success::class.java)
        }

        // 6th attempt within the hour should be rate limited
        val rateLimited = otpService.startOtp(phone, deviceId, ip)
        assertThat(rateLimited).isInstanceOf(OtpStartResult.RateLimited::class.java)
    }

    @Test
    fun `enforces play integrity on unknown device when configured`() {
        val enforcedService = OtpService(mockOtpSender, null, playIntegrityEnforced = true)
        val phone = "+919999988888"
        val deviceId = "unknown-device-1"

        // Unknown device without integrity token -> IntegrityRequired
        val blocked = enforcedService.startOtp(phone, deviceId, "127.0.0.1", playIntegrityToken = null, isKnownDevice = false)
        assertThat(blocked).isInstanceOf(OtpStartResult.IntegrityRequired::class.java)

        // With integrity token -> Success
        val allowed = enforcedService.startOtp(phone, deviceId, "127.0.0.1", playIntegrityToken = "valid-integrity-token", isKnownDevice = false)
        assertThat(allowed).isInstanceOf(OtpStartResult.Success::class.java)
    }

    @Test
    fun `enforces play integrity on known device after 2 verification failures`() {
        val phone = "+919111122222"
        val deviceId = "known-device-fail"

        // 1. Initial start on known device succeeds without integrity token
        val res1 = otpService.startOtp(phone, deviceId, "127.0.0.1", isKnownDevice = true)
        assertThat(res1).isInstanceOf(OtpStartResult.Success::class.java)

        // 2. Fail verification twice
        otpService.verifyOtp(phone, "000000", deviceId)
        otpService.verifyOtp(phone, "000001", deviceId)

        // 3. Now starting OTP on this device requires Play Integrity token
        val blocked = otpService.startOtp(phone, deviceId, "127.0.0.1", playIntegrityToken = null, isKnownDevice = true)
        assertThat(blocked).isInstanceOf(OtpStartResult.IntegrityRequired::class.java)

        // 4. Supplying integrity token passes
        val allowed = otpService.startOtp(phone, deviceId, "127.0.0.1", playIntegrityToken = "token", isKnownDevice = true)
        assertThat(allowed).isInstanceOf(OtpStartResult.Success::class.java)

        // 5. Successful verification clears failure count
        val sentOtp = mockOtpSender.lastSentOtps[phone]!!
        val verifyOk = otpService.verifyOtp(phone, sentOtp, deviceId)
        assertThat(verifyOk).isEqualTo(OtpVerifyResult.Success)

        // 6. Next start no longer requires integrity token
        val afterClear = otpService.startOtp(phone, deviceId, "127.0.0.1", playIntegrityToken = null, isKnownDevice = true)
        assertThat(afterClear).isInstanceOf(OtpStartResult.Success::class.java)
    }

    @Test
    fun `startOtp does not claim success when no code went out`() {
        val failing = object : OtpSender {
            override fun sendOtp(phone: String, otp: String) = false
        }
        val result = OtpService(failing, null).startOtp("+919876512399", "device-x", "10.0.0.9")
        assertThat(result).isEqualTo(OtpStartResult.NotSent)
    }
}
