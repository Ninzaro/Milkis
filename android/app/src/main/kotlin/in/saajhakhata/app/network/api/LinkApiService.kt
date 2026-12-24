package `in`.saajhakhata.app.network.api

import `in`.saajhakhata.app.network.model.LinkResponse
import `in`.saajhakhata.app.network.model.LinkTargetRequest
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST

/** Login links that an owner gives to a home or a helper. */
interface LinkApiService {

    @POST("v1/links")
    suspend fun createLink(@Body target: LinkTargetRequest): Response<LinkResponse>

    @POST("v1/links/cancel")
    suspend fun cancelLinks(@Body target: LinkTargetRequest): Response<Unit>
}
