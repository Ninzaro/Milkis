package `in`.saajhakhata.api.whatsapp

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.annotation.JsonProperty
import java.util.UUID

data class WhatsAppSendResult(
    val success: Boolean,
    val messageId: String? = null,
    val errorMessage: String? = null
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class WhatsAppWebhookPayload(
    @JsonProperty("object") val obj: String? = null,
    val entry: List<WhatsAppWebhookEntry> = emptyList()
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class WhatsAppWebhookEntry(
    val id: String? = null,
    val changes: List<WhatsAppWebhookChange> = emptyList()
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class WhatsAppWebhookChange(
    val field: String? = null,
    val value: WhatsAppWebhookValue? = null
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class WhatsAppWebhookValue(
    @JsonProperty("messaging_product") val messagingProduct: String? = null,
    val metadata: WhatsAppMetadata? = null,
    val contacts: List<WhatsAppContact> = emptyList(),
    val messages: List<WhatsAppIncomingMessage> = emptyList()
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class WhatsAppMetadata(
    @JsonProperty("display_phone_number") val displayPhoneNumber: String? = null,
    @JsonProperty("phone_number_id") val phoneNumberId: String? = null
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class WhatsAppContact(
    val profile: WhatsAppProfile? = null,
    @JsonProperty("wa_id") val waId: String? = null
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class WhatsAppProfile(
    val name: String? = null
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class WhatsAppIncomingMessage(
    val id: String? = null,
    val from: String,
    val timestamp: String? = null,
    val type: String = "text",
    val text: WhatsAppTextBody? = null,
    val button: WhatsAppButtonBody? = null,
    val interactive: WhatsAppInteractiveBody? = null
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class WhatsAppTextBody(
    val body: String
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class WhatsAppButtonBody(
    val payload: String? = null,
    val text: String? = null
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class WhatsAppInteractiveBody(
    val type: String? = null,
    @JsonProperty("button_reply") val buttonReply: WhatsAppButtonReply? = null
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class WhatsAppButtonReply(
    val id: String? = null,
    val title: String? = null
)
