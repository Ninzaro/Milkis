package `in`.saajhakhata.app.session

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import `in`.saajhakhata.app.network.model.RoleClaimDto
import `in`.saajhakhata.app.security.KeystoreTokenCipher
import `in`.saajhakhata.app.security.Pin
import `in`.saajhakhata.app.security.PinCheck
import `in`.saajhakhata.app.security.TokenCipher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

val Context.sessionDataStore: DataStore<Preferences> by preferencesDataStore(name = "saajhakhata_session")

data class SessionData(
    val deviceId: String,
    val accessToken: String? = null,
    val refreshToken: String? = null,
    val roles: List<RoleClaimDto> = emptyList(),
    val activeTenantId: String? = null,
    val activeRole: String? = null,
    val activeDebtorId: String? = null,
    val fingerprintLock: Boolean = true,
    val hasPin: Boolean = false
) {
    val isLoggedIn: Boolean
        get() = !accessToken.isNullOrBlank() && !refreshToken.isNullOrBlank()

    val isDualRole: Boolean
        get() {
            val hasVendor = roles.any { it.role == "OWNER" || it.role == "HELPER" }
            val hasHousehold = roles.any { it.role == "HOUSEHOLD" }
            return hasVendor && hasHousehold
        }
}

class SessionManager(
    private val dataStore: DataStore<Preferences>,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
    private val json: Json = Json { ignoreUnknownKeys = true },
    private val cipher: TokenCipher = KeystoreTokenCipher()
) {
    companion object {
        val KEY_DEVICE_ID = stringPreferencesKey("device_id")
        val KEY_ACCESS_TOKEN = stringPreferencesKey("access_token")
        val KEY_REFRESH_TOKEN = stringPreferencesKey("refresh_token")
        val KEY_ROLES_JSON = stringPreferencesKey("roles_json")
        val KEY_ACTIVE_TENANT_ID = stringPreferencesKey("active_tenant_id")
        val KEY_ACTIVE_ROLE = stringPreferencesKey("active_role")
        val KEY_ACTIVE_DEBTOR_ID = stringPreferencesKey("active_debtor_id")
        val KEY_FINGERPRINT_LOCK = booleanPreferencesKey("fingerprint_lock")
        val KEY_PIN_HASH = stringPreferencesKey("pin_hash")
        val KEY_PIN_WRONG_TRIES = intPreferencesKey("pin_wrong_tries")
        val KEY_PIN_WAIT_UNTIL = longPreferencesKey("pin_wait_until")

        @Volatile
        private var INSTANCE: SessionManager? = null

        fun getInstance(context: Context): SessionManager {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: SessionManager(context.applicationContext.sessionDataStore).also {
                    INSTANCE = it
                }
            }
        }
    }

    /** Saved at the first start. The server ties a login to it, so it must stay the same. */
    private val newDeviceId = UUID.randomUUID().toString()

    val sessionFlow: Flow<SessionData> = dataStore.data.map { prefs ->
        val existingDeviceId = prefs[KEY_DEVICE_ID] ?: newDeviceId

        val rolesJson = prefs[KEY_ROLES_JSON]
        val roles = if (!rolesJson.isNullOrBlank()) {
            try {
                json.decodeFromString<List<RoleClaimDto>>(rolesJson)
            } catch (e: Exception) {
                emptyList()
            }
        } else {
            emptyList()
        }

        SessionData(
            deviceId = existingDeviceId,
            accessToken = prefs[KEY_ACCESS_TOKEN]?.let(cipher::decrypt),
            refreshToken = prefs[KEY_REFRESH_TOKEN]?.let(cipher::decrypt),
            roles = roles,
            activeTenantId = prefs[KEY_ACTIVE_TENANT_ID],
            activeRole = prefs[KEY_ACTIVE_ROLE],
            activeDebtorId = prefs[KEY_ACTIVE_DEBTOR_ID],
            fingerprintLock = prefs[KEY_FINGERPRINT_LOCK] ?: true,
            hasPin = prefs[KEY_PIN_HASH] != null
        )
    }

    val sessionState: StateFlow<SessionData> = sessionFlow.stateIn(
        scope = scope,
        started = SharingStarted.Eagerly,
        initialValue = runBlocking {
            val initialPrefs = try {
                dataStore.data.first()
            } catch (e: Exception) {
                null
            }
            val devId = initialPrefs?.get(KEY_DEVICE_ID) ?: newDeviceId
            val roles = initialPrefs?.get(KEY_ROLES_JSON)?.let {
                try { json.decodeFromString<List<RoleClaimDto>>(it) } catch (e: Exception) { emptyList() }
            } ?: emptyList()

            SessionData(
                deviceId = devId,
                accessToken = initialPrefs?.get(KEY_ACCESS_TOKEN)?.let(cipher::decrypt),
                refreshToken = initialPrefs?.get(KEY_REFRESH_TOKEN)?.let(cipher::decrypt),
                roles = roles,
                activeTenantId = initialPrefs?.get(KEY_ACTIVE_TENANT_ID),
                activeRole = initialPrefs?.get(KEY_ACTIVE_ROLE),
                activeDebtorId = initialPrefs?.get(KEY_ACTIVE_DEBTOR_ID),
                fingerprintLock = initialPrefs?.get(KEY_FINGERPRINT_LOCK) ?: true,
                hasPin = initialPrefs?.get(KEY_PIN_HASH) != null
            )
        }
    )

    init {
        scope.launch {
            dataStore.edit { prefs -> if (prefs[KEY_DEVICE_ID] == null) prefs[KEY_DEVICE_ID] = newDeviceId }
        }
    }

    fun getSession(): SessionData = sessionState.value

    fun getAccessToken(): String? = sessionState.value.accessToken

    fun getRefreshToken(): String? = sessionState.value.refreshToken

    fun getDeviceId(): String = sessionState.value.deviceId

    fun getActiveTenantId(): String? = sessionState.value.activeTenantId

    fun getActiveRole(): String? = sessionState.value.activeRole

    fun getActiveDebtorId(): String? = sessionState.value.activeDebtorId

    suspend fun saveTokens(
        accessToken: String,
        refreshToken: String,
        roles: List<RoleClaimDto>? = null
    ) {
        dataStore.edit { prefs ->
            // Ensure device id is saved
            if (prefs[KEY_DEVICE_ID] == null) {
                prefs[KEY_DEVICE_ID] = sessionState.value.deviceId
            }
            prefs[KEY_ACCESS_TOKEN] = cipher.encrypt(accessToken)
            prefs[KEY_REFRESH_TOKEN] = cipher.encrypt(refreshToken)
            if (roles != null) {
                prefs[KEY_ROLES_JSON] = json.encodeToString(roles)
                // If active role/tenant not set yet, pick first role
                if (prefs[KEY_ACTIVE_TENANT_ID] == null && roles.isNotEmpty()) {
                    val primary = roles.first()
                    prefs[KEY_ACTIVE_TENANT_ID] = primary.tenant_id
                    prefs[KEY_ACTIVE_ROLE] = primary.role
                    if (primary.debtor_id != null) {
                        prefs[KEY_ACTIVE_DEBTOR_ID] = primary.debtor_id
                    }
                }
            }
        }
    }

    suspend fun setActiveRoleAndTenant(
        role: String,
        tenantId: String,
        debtorId: String? = null
    ) {
        dataStore.edit { prefs ->
            prefs[KEY_ACTIVE_ROLE] = role
            prefs[KEY_ACTIVE_TENANT_ID] = tenantId
            if (debtorId != null) {
                prefs[KEY_ACTIVE_DEBTOR_ID] = debtorId
            } else {
                prefs.remove(KEY_ACTIVE_DEBTOR_ID)
            }
        }
    }

    suspend fun setFingerprintLock(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[KEY_FINGERPRINT_LOCK] = enabled }
    }

    suspend fun setPin(pin: String) {
        val hash = withContext(Dispatchers.Default) { Pin.hash(pin) }
        dataStore.edit { prefs ->
            prefs[KEY_PIN_HASH] = hash
            prefs.remove(KEY_PIN_WRONG_TRIES)
            prefs.remove(KEY_PIN_WAIT_UNTIL)
        }
    }

    /** Every fifth wrong try means a wait, longer each time, so 10,000 PINs cannot be tried by hand. */
    suspend fun checkPin(pin: String, now: Long = System.currentTimeMillis()): PinCheck {
        val saved = dataStore.data.first()
        val hash = saved[KEY_PIN_HASH] ?: return PinCheck.Wrong
        val waitMs = (saved[KEY_PIN_WAIT_UNTIL] ?: 0L) - now
        if (waitMs > 0) return PinCheck.Wait(((waitMs + 999) / 1000).toInt())

        if (withContext(Dispatchers.Default) { Pin.matches(pin, hash) }) {
            dataStore.edit { prefs ->
                prefs.remove(KEY_PIN_WRONG_TRIES)
                prefs.remove(KEY_PIN_WAIT_UNTIL)
            }
            return PinCheck.Ok
        }

        val tries = (saved[KEY_PIN_WRONG_TRIES] ?: 0) + 1
        val nextWaitMs = if (tries % Pin.TRIES_BEFORE_WAIT == 0) Pin.WAIT_MS * (tries / Pin.TRIES_BEFORE_WAIT) else 0L
        dataStore.edit { prefs ->
            prefs[KEY_PIN_WRONG_TRIES] = tries
            if (nextWaitMs > 0) prefs[KEY_PIN_WAIT_UNTIL] = now + nextWaitMs
        }
        return if (nextWaitMs > 0) PinCheck.Wait((nextWaitMs / 1000).toInt()) else PinCheck.Wrong
    }

    suspend fun clearSession() {
        dataStore.edit { prefs ->
            val devId = prefs[KEY_DEVICE_ID] ?: sessionState.value.deviceId
            prefs.clear()
            // Retain device_id across logouts
            prefs[KEY_DEVICE_ID] = devId
        }
    }
}
