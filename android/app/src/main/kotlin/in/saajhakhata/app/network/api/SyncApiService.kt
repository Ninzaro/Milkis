package `in`.saajhakhata.app.network.api

import `in`.saajhakhata.app.network.model.PullResponse
import `in`.saajhakhata.app.network.model.PushRequest
import `in`.saajhakhata.app.network.model.PushResponse
import `in`.saajhakhata.app.network.model.RouteResponseDto
import `in`.saajhakhata.app.network.model.SnapshotResponse
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Path
import retrofit2.http.POST
import retrofit2.http.Query

interface SyncApiService {

    @POST("v1/sync/push")
    suspend fun push(
        @Body request: PushRequest
    ): Response<PushResponse>

    @GET("v1/sync/pull")
    suspend fun pull(
        @Query("since_rev") sinceRev: Long
    ): Response<PullResponse>

    @GET("v1/sync/snapshot")
    suspend fun snapshot(): Response<SnapshotResponse>

    @GET("v1/route/{service_date}")
    suspend fun getRoute(
        @Path("service_date") serviceDate: String,
        @Header("If-None-Match") ifNoneMatch: String? = null
    ): Response<RouteResponseDto>
}
