package `in`.saajhakhata.api.whatsapp

import `in`.saajhakhata.api.BaseApiTest
import java.nio.charset.StandardCharsets
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import org.junit.jupiter.api.Test
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoInteractions
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status

class WhatsAppWebhookSecurityTest : BaseApiTest() {

    @Autowired
    private lateinit var mockMvc: MockMvc

    // Hindi text on purpose: the signature must hold for non-ASCII bodies
    private val body = """{"entry":[{"changes":[{"value":{"messages":[{"from":"919876543210","text":{"body":"हाँ"}}]}}]}]}"""

    private fun sign(payload: String, secret: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret.toByteArray(StandardCharsets.UTF_8), "HmacSHA256"))
        return "sha256=" + mac.doFinal(payload.toByteArray(StandardCharsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }

    @Test
    fun `message without a signature is rejected and not processed`() {
        mockMvc.perform(post("/hooks/whatsapp").contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isUnauthorized)
        verifyNoInteractions(membershipRepository)
    }

    @Test
    fun `message signed with the wrong secret is rejected and not processed`() {
        mockMvc.perform(
            post("/hooks/whatsapp").contentType(MediaType.APPLICATION_JSON).content(body)
                .header("X-Hub-Signature-256", sign(body, "saajha_verify_token_default"))
        ).andExpect(status().isUnauthorized)
        verifyNoInteractions(membershipRepository)
    }

    @Test
    fun `message signed by Meta is processed`() {
        mockMvc.perform(
            post("/hooks/whatsapp").contentType(MediaType.APPLICATION_JSON).content(body)
                .header("X-Hub-Signature-256", sign(body, "test_whatsapp_app_secret"))
        ).andExpect(status().isOk)
        verify(membershipRepository).findAllByPhone("+919876543210")
    }

    @Test
    fun `verification challenge needs the configured token`() {
        mockMvc.perform(get("/hooks/whatsapp?hub.mode=subscribe&hub.challenge=42&hub.verify_token=test_whatsapp_verify_token"))
            .andExpect(status().isOk)
            .andExpect(content().string("42"))
        mockMvc.perform(get("/hooks/whatsapp?hub.mode=subscribe&hub.challenge=42&hub.verify_token=saajha_verify_token_default"))
            .andExpect(status().isForbidden)
    }
}
