package `in`.saajhakhata.app.network.api

import `in`.saajhakhata.app.network.model.DebtorMonthlyStatementDto
import `in`.saajhakhata.app.network.model.DispatchStatementResponseDto
import `in`.saajhakhata.app.network.model.TenantMonthlyReportDto
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

interface StatementApiService {

    @GET("v1/debtors/{id}/statement")
    suspend fun getDebtorStatement(
        @Path("id") debtorId: String,
        @Query("ym") ym: String
    ): Response<DebtorMonthlyStatementDto>

    @POST("v1/debtors/{id}/statement/dispatch")
    suspend fun dispatchStatement(
        @Path("id") debtorId: String,
        @Query("ym") ym: String
    ): Response<DispatchStatementResponseDto>

    @GET("v1/reports/month")
    suspend fun getMonthlyReport(
        @Query("ym") ym: String
    ): Response<TenantMonthlyReportDto>
}
