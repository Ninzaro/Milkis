package `in`.saajhakhata.app.network.api

import `in`.saajhakhata.app.network.model.CreateItemRequest
import `in`.saajhakhata.app.network.model.ItemResponse
import `in`.saajhakhata.app.network.model.UpdateItemRequest
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path

interface ItemApiService {

    @GET("v1/items")
    suspend fun listItems(): Response<List<ItemResponse>>

    @POST("v1/items")
    suspend fun createItem(
        @Body request: CreateItemRequest
    ): Response<ItemResponse>

    @PUT("v1/items/{id}")
    suspend fun updateItem(
        @Path("id") id: String,
        @Body request: UpdateItemRequest
    ): Response<ItemResponse>
}
