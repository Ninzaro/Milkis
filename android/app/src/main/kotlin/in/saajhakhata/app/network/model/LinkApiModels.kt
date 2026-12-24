package `in`.saajhakhata.app.network.model

import kotlinx.serialization.Serializable

/** Exactly one of the two. */
@Serializable
data class LinkTargetRequest(
    val debtor_id: String? = null,
    val helper_id: String? = null
)

@Serializable
data class LinkResponse(
    val url: String,
    val expires_at: String,
    val dairy_name: String,
    val phones_connected: Int
)
