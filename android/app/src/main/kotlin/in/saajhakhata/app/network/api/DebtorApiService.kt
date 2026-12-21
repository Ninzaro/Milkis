package `in`.saajhakhata.app.network.api

import `in`.saajhakhata.app.network.model.CreateDebtorRequest
import `in`.saajhakhata.app.network.model.DebtorResponse
import `in`.saajhakhata.app.network.model.ImportContactsRequest
import `in`.saajhakhata.app.network.model.ImportContactsResponse
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.POST
import retrofit2.http.Path

interface DebtorApiService {

    @POST("v1/debtors/import-contacts")
    suspend fun importContacts(
        @Body request: ImportContactsRequest
    ): Response<ImportContactsResponse>

    @POST("v1/debtors")
    suspend fun createDebtor(
        @Body request: CreateDebtorRequest
    ): Response<DebtorResponse>

    @DELETE("v1/debtors/{id}")
    suspend fun deleteDebtor(
        @Path("id") id: String
    ): Response<Unit>
}
