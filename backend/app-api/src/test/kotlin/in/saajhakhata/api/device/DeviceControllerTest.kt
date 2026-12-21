package `in`.saajhakhata.api.device

import `in`.saajhakhata.api.BaseApiTest
import `in`.saajhakhata.domain.id.UuidV7
import `in`.saajhakhata.persist.entity.UserDeviceTokenEntity
import `in`.saajhakhata.security.jwt.JwtService
import `in`.saajhakhata.security.jwt.RoleClaim
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentCaptor
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.Instant
import java.util.UUID

class DeviceControllerTest : BaseApiTest() {

    @Autowired
    private lateinit var mockMvc: MockMvc

    @Autowired
    private lateinit var jwtService: JwtService

    private val tenantId = UuidV7.newId()
    private val userId = UuidV7.newId()
    private lateinit var token: String

    @BeforeEach
    fun setUp() {
        token = jwtService.createAccessToken(
            userId = userId,
            phone = "+919876543210",
            roles = listOf(RoleClaim(tenant_id = tenantId.toString(), role = "OWNER"))
        )
    }

    @Test
    fun `registerFcmToken saves new token successfully`() {
        `when`(userDeviceTokenRepository.findByUserIdAndDeviceId(userId, "device-1")).thenReturn(null)

        val body = """
            {
                "device_id": "device-1",
                "fcm_token": "fcm-token-xyz-123"
            }
        """.trimIndent()

        mockMvc.perform(
            post("/v1/devices/fcm-token")
                .header("Authorization", "Bearer $token")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.status").value("REGISTERED"))
            .andExpect(jsonPath("$.device_id").value("device-1"))

        val captor = ArgumentCaptor.forClass(UserDeviceTokenEntity::class.java)
        verify(userDeviceTokenRepository).save(captor.capture())
        val saved = captor.value
        assertThat(saved.userId).isEqualTo(userId)
        assertThat(saved.deviceId).isEqualTo("device-1")
        assertThat(saved.fcmToken).isEqualTo("fcm-token-xyz-123")
    }

    @Test
    fun `registerFcmToken updates existing device token`() {
        val now = Instant.now()
        val existing = UserDeviceTokenEntity(
            id = UUID.randomUUID(),
            userId = userId,
            deviceId = "device-1",
            fcmToken = "old-token",
            createdAt = now,
            updatedAt = now
        )
        `when`(userDeviceTokenRepository.findByUserIdAndDeviceId(userId, "device-1")).thenReturn(existing)

        val body = """
            {
                "device_id": "device-1",
                "fcm_token": "new-refreshed-token"
            }
        """.trimIndent()

        mockMvc.perform(
            post("/v1/devices/fcm-token")
                .header("Authorization", "Bearer $token")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
        ).andExpect(status().isOk)
            .andExpect(jsonPath("$.status").value("REGISTERED"))

        val captor = ArgumentCaptor.forClass(UserDeviceTokenEntity::class.java)
        verify(userDeviceTokenRepository).save(captor.capture())
        val updated = captor.value
        assertThat(updated.fcmToken).isEqualTo("new-refreshed-token")
    }

    @Test
    fun `registerFcmToken rejects blank values with 400`() {
        val body = """
            {
                "device_id": "",
                "fcm_token": ""
            }
        """.trimIndent()

        mockMvc.perform(
            post("/v1/devices/fcm-token")
                .header("Authorization", "Bearer $token")
                .header("X-Tenant-Id", tenantId.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
        ).andExpect(status().isBadRequest)
    }

    @Test
    fun `unregisterFcmToken deletes user device token`() {
        mockMvc.perform(
            delete("/v1/devices/device-1/fcm-token")
                .header("Authorization", "Bearer $token")
                .header("X-Tenant-Id", tenantId.toString())
        ).andExpect(status().isNoContent)

        verify(userDeviceTokenRepository).deleteByUserIdAndDeviceId(userId, "device-1")
    }
}
