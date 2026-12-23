package `in`.saajhakhata.api.device

import `in`.saajhakhata.domain.id.UuidV7
import `in`.saajhakhata.persist.entity.UserDeviceTokenEntity
import `in`.saajhakhata.persist.repository.UserDeviceTokenRepository
import `in`.saajhakhata.security.tenant.TenantContextHolder
import jakarta.validation.Valid
import org.springframework.http.ResponseEntity
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.time.Instant

@RestController
@RequestMapping("/v1/devices")
class DeviceController(
    private val tokenRepository: UserDeviceTokenRepository
) {

    @PostMapping("/fcm-token")
    @Transactional
    fun registerFcmToken(
        @Valid @RequestBody req: RegisterFcmTokenRequest
    ): ResponseEntity<RegisterFcmTokenResponse> {
        val ctx = TenantContextHolder.require()
        val userId = ctx.user.userId
        val now = Instant.now()

        // One phone belongs to whoever is logged in now, or the last user's notifications would keep arriving
        tokenRepository.deleteByFcmToken(req.fcm_token)

        val existing = tokenRepository.findByUserIdAndDeviceId(userId, req.device_id)
        if (existing != null) {
            tokenRepository.save(
                existing.copy(
                    fcmToken = req.fcm_token,
                    updatedAt = now
                )
            )
        } else {
            tokenRepository.save(
                UserDeviceTokenEntity(
                    id = UuidV7.newId(),
                    userId = userId,
                    deviceId = req.device_id,
                    fcmToken = req.fcm_token,
                    createdAt = now,
                    updatedAt = now
                )
            )
        }

        return ResponseEntity.ok(
            RegisterFcmTokenResponse(
                status = "REGISTERED",
                device_id = req.device_id
            )
        )
    }

    @DeleteMapping("/{deviceId}/fcm-token")
    @Transactional
    fun unregisterFcmToken(@PathVariable deviceId: String): ResponseEntity<Void> {
        val ctx = TenantContextHolder.require()
        tokenRepository.deleteByUserIdAndDeviceId(ctx.user.userId, deviceId)
        return ResponseEntity.noContent().build()
    }
}
