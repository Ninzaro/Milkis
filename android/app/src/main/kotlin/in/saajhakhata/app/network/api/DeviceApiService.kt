package `in`.saajhakhata.app.network.api

import `in`.saajhakhata.app.network.model.RegisterFcmTokenRequest
import `in`.saajhakhata.app.network.model.RegisterFcmTokenResponse
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.POST
import retrofit2.http.Path

interface DeviceApiService {

    @POST("v1/devices/fcm-token")
    suspend fun registerFcmToken(
        @Body request: RegisterFcmTokenRequest
    ): Response<RegisterFcmTokenResponse>

    @DELETE("v1/devices/{deviceId}/fcm-token")
    suspend fun unregisterFcmToken(
        @Path("deviceId") deviceId: String
    ): Response<Unit>
}
