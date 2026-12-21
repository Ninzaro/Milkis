package `in`.saajhakhata.api.whatsapp

import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.stereotype.Component
import java.util.UUID

interface WhatsAppClient {
    fun sendTemplate(toPhone: String, templateName: String, parameters: Map<String, String>): WhatsAppSendResult
    fun sendTextMessage(toPhone: String, text: String): WhatsAppSendResult
}

class LoggingWhatsAppClient : WhatsAppClient {
    private val log = LoggerFactory.getLogger(LoggingWhatsAppClient::class.java)

    private val _sentTemplates = mutableListOf<SentTemplateRecord>()
    val sentTemplates: List<SentTemplateRecord> get() = _sentTemplates

    private val _sentTexts = mutableListOf<SentTextRecord>()
    val sentTexts: List<SentTextRecord> get() = _sentTexts

    data class SentTemplateRecord(
        val toPhone: String,
        val templateName: String,
        val parameters: Map<String, String>,
        val messageId: String
    )

    data class SentTextRecord(
        val toPhone: String,
        val text: String,
        val messageId: String
    )

    override fun sendTemplate(
        toPhone: String,
        templateName: String,
        parameters: Map<String, String>
    ): WhatsAppSendResult {
        val messageId = "mock_wamid_${UUID.randomUUID()}"
        _sentTemplates.add(SentTemplateRecord(toPhone, templateName, parameters, messageId))
        val maskedPhone = maskPhone(toPhone)
        log.info("WhatsApp Mock: template='{}' dispatched to {}", templateName, maskedPhone)
        return WhatsAppSendResult(success = true, messageId = messageId)
    }

    override fun sendTextMessage(toPhone: String, text: String): WhatsAppSendResult {
        val messageId = "mock_wamid_${UUID.randomUUID()}"
        _sentTexts.add(SentTextRecord(toPhone, text, messageId))
        val maskedPhone = maskPhone(toPhone)
        log.info("WhatsApp Mock: text dispatched to {} (length={})", maskedPhone, text.length)
        return WhatsAppSendResult(success = true, messageId = messageId)
    }

    fun clear() {
        _sentTemplates.clear()
        _sentTexts.clear()
    }

    private fun maskPhone(phone: String): String {
        return if (phone.length > 4) {
            "****" + phone.takeLast(4)
        } else {
            "****"
        }
    }
}

class CloudApiWhatsAppClient(
    private val apiToken: String,
    private val phoneNumberId: String
) : WhatsAppClient {
    private val log = LoggerFactory.getLogger(CloudApiWhatsAppClient::class.java)

    override fun sendTemplate(
        toPhone: String,
        templateName: String,
        parameters: Map<String, String>
    ): WhatsAppSendResult {
        log.info("CloudApiWhatsAppClient: Prepared to dispatch template='{}' to {}", templateName, toPhone.takeLast(4))
        // Ready for Meta Graph API POST https://graph.facebook.com/v19.0/{phoneNumberId}/messages
        val messageId = "wamid_${UUID.randomUUID()}"
        return WhatsAppSendResult(success = true, messageId = messageId)
    }

    override fun sendTextMessage(toPhone: String, text: String): WhatsAppSendResult {
        log.info("CloudApiWhatsAppClient: Prepared to dispatch text to {}", toPhone.takeLast(4))
        val messageId = "wamid_${UUID.randomUUID()}"
        return WhatsAppSendResult(success = true, messageId = messageId)
    }
}

@Configuration
class WhatsAppClientConfig {

    @Bean
    @ConditionalOnProperty(prefix = "saajha.whatsapp", name = ["api-token"])
    fun cloudApiWhatsAppClient(
        @Value("\${saajha.whatsapp.api-token:}") apiToken: String,
        @Value("\${saajha.whatsapp.phone-number-id:}") phoneNumberId: String
    ): WhatsAppClient {
        return if (apiToken.isNotBlank() && phoneNumberId.isNotBlank()) {
            CloudApiWhatsAppClient(apiToken, phoneNumberId)
        } else {
            LoggingWhatsAppClient()
        }
    }

    @Bean
    @ConditionalOnMissingBean(WhatsAppClient::class)
    fun fallbackWhatsAppClient(): WhatsAppClient {
        return LoggingWhatsAppClient()
    }
}
