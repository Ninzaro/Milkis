package `in`.saajhakhata.app.network

import android.os.Build
import `in`.saajhakhata.app.BuildConfig
import `in`.saajhakhata.app.network.api.AuthApiService
import `in`.saajhakhata.app.session.SessionManager
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit

object ApiClient {

    private val isEmulator: Boolean
        get() = Build.FINGERPRINT.startsWith("generic")
                || Build.FINGERPRINT.startsWith("unknown")
                || Build.MODEL.contains("google_sdk")
                || Build.MODEL.contains("Emulator")
                || Build.MODEL.contains("Android SDK built for x86")
                || Build.MANUFACTURER.contains("Genymotion")
                || (Build.BRAND.startsWith("generic") && Build.DEVICE.startsWith("generic"))
                || "google_sdk" == Build.PRODUCT

    /**
     * The address given to the build, or else the server on this computer: 10.0.2.2 from the emulator,
     * and localhost with `adb reverse tcp:8080 tcp:8080` from a phone on a cable.
     */
    val DEFAULT_BASE_URL: String
        get() = when {
            BuildConfig.SERVER_URL.isNotEmpty() -> BuildConfig.SERVER_URL.trimEnd('/') + "/"
            isEmulator -> "http://10.0.2.2:8080/"
            else -> "http://localhost:8080/"
        }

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

    fun createLinkApiService(
        sessionManager: SessionManager,
        baseUrl: String = DEFAULT_BASE_URL
    ): `in`.saajhakhata.app.network.api.LinkApiService {
        val client = createAuthenticatedClient(sessionManager)
        val retrofit = Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(client)
            .addConverterFactory(json.asConverterFactory(contentType))
            .build()

        return retrofit.create(`in`.saajhakhata.app.network.api.LinkApiService::class.java)
    }

    fun createDebtorApiService(
        sessionManager: SessionManager,
        baseUrl: String = DEFAULT_BASE_URL
    ): `in`.saajhakhata.app.network.api.DebtorApiService {
        val client = createAuthenticatedClient(sessionManager)
        val retrofit = Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(client)
            .addConverterFactory(json.asConverterFactory(contentType))
            .build()

        return retrofit.create(`in`.saajhakhata.app.network.api.DebtorApiService::class.java)
    }

    fun createItemApiService(
        sessionManager: SessionManager,
        baseUrl: String = DEFAULT_BASE_URL
    ): `in`.saajhakhata.app.network.api.ItemApiService {
        val client = createAuthenticatedClient(sessionManager)
        val retrofit = Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(client)
            .addConverterFactory(json.asConverterFactory(contentType))
            .build()

        return retrofit.create(`in`.saajhakhata.app.network.api.ItemApiService::class.java)
    }

    fun createDeviceApiService(
        sessionManager: SessionManager,
        baseUrl: String = DEFAULT_BASE_URL
    ): `in`.saajhakhata.app.network.api.DeviceApiService {
        val client = createAuthenticatedClient(sessionManager)
        val retrofit = Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(client)
            .addConverterFactory(json.asConverterFactory(contentType))
            .build()

        return retrofit.create(`in`.saajhakhata.app.network.api.DeviceApiService::class.java)
    }

    fun createHelperApiService(
        sessionManager: SessionManager,
        baseUrl: String = DEFAULT_BASE_URL
    ): `in`.saajhakhata.app.network.api.HelperApiService {
        val client = createAuthenticatedClient(sessionManager)
        val retrofit = Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(client)
            .addConverterFactory(json.asConverterFactory(contentType))
            .build()

        return retrofit.create(`in`.saajhakhata.app.network.api.HelperApiService::class.java)
    }

    fun createStatementApiService(
        sessionManager: SessionManager,
        baseUrl: String = DEFAULT_BASE_URL
    ): `in`.saajhakhata.app.network.api.StatementApiService {
        val client = createAuthenticatedClient(sessionManager)
        val retrofit = Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(client)
            .addConverterFactory(json.asConverterFactory(contentType))
            .build()

        return retrofit.create(`in`.saajhakhata.app.network.api.StatementApiService::class.java)
    }
}
