package `in`.saajhakhata.app.network.model

import kotlinx.serialization.Serializable

@Serializable
data class ContactInputDto(
    val name: String,
    val phones: List<String> = emptyList()
)

@Serializable
data class ImportContactsRequest(
    val contacts: List<ContactInputDto> = emptyList()
)

@Serializable
data class ImportContactsResponse(
    val imported_count: Int,
    val skipped_count: Int
)
