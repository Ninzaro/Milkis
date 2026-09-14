package `in`.saajhakhata.app.network

import `in`.saajhakhata.app.network.api.AuthApiService
import `in`.saajhakhata.app.session.SessionManager
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit

object ApiClient {

    private const val DEFAULT_BASE_URL = "http://10.0.2.2:8080/"

    val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    private val contentType = "application/json".toMediaType()

    fun createUnauthenticatedClient(): OkHttpClient {
        return OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .addInterceptor(
                HttpLoggingInterceptor().apply {
                    level = HttpLoggingInterceptor.Level.BODY
                }
            )
            .build()
    }

    fun createAuthenticatedClient(sessionManager: SessionManager): OkHttpClient {
        val unauthClient = createUnauthenticatedClient()
        val unauthRetrofit = Retrofit.Builder()
            .baseUrl(DEFAULT_BASE_URL)
            .client(unauthClient)
            .addConverterFactory(json.asConverterFactory(contentType))
            .build()

        val authServiceForRefresh = unauthRetrofit.create(AuthApiService::class.java)

        val authenticator = TokenAuthenticator(
            sessionManager = sessionManager,
            authApiServiceProvider = { authServiceForRefresh }
        )

        val authInterceptor = AuthInterceptor(sessionManager)

        return OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .addInterceptor(authInterceptor)
            .authenticator(authenticator)
            .addInterceptor(
                HttpLoggingInterceptor().apply {
                    level = HttpLoggingInterceptor.Level.BODY
                }
            )
            .build()
    }

    fun createAuthApiService(
        sessionManager: SessionManager,
        baseUrl: String = DEFAULT_BASE_URL
    ): AuthApiService {
        val client = createAuthenticatedClient(sessionManager)
        val retrofit = Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(client)
            .addConverterFactory(json.asConverterFactory(contentType))
            .build()

        return retrofit.create(AuthApiService::class.java)
    }

    fun createSyncApiService(
        sessionManager: SessionManager,
        baseUrl: String = DEFAULT_BASE_URL
    ): `in`.saajhakhata.app.network.api.SyncApiService {
        val client = createAuthenticatedClient(sessionManager)
        val retrofit = Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(client)
            .addConverterFactory(json.asConverterFactory(contentType))
            .build()

        return retrofit.create(`in`.saajhakhata.app.network.api.SyncApiService::class.java)
    }
}
