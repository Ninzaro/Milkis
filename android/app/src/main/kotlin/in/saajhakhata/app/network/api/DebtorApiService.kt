package `in`.saajhakhata.app.network.api

import `in`.saajhakhata.app.network.model.ImportContactsRequest
import `in`.saajhakhata.app.network.model.ImportContactsResponse
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST

interface DebtorApiService {

    @POST("v1/debtors/import-contacts")
    suspend fun importContacts(
        @Body request: ImportContactsRequest
    ): Response<ImportContactsResponse>
}
