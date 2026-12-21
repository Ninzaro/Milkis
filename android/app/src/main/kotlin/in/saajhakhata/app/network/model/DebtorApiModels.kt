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

@Serializable
data class CreateDebtorRequest(
    val name: String,
    val phone: String,
    val route_seq: Int = 0,
    val address: String? = null,
    val notes: String? = null
)

@Serializable
data class DebtorResponse(
    val id: String,
    val tenant_id: String,
    val name: String,
    val route_seq: Int = 0,
    val phone: String? = null,
    val address: String? = null,
    val notes: String? = null
)
