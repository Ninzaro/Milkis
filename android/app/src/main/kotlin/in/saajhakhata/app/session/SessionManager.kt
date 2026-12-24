package `in`.saajhakhata.app.session

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import `in`.saajhakhata.app.network.model.RoleClaimDto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

val Context.sessionDataStore: DataStore<Preferences> by preferencesDataStore(name = "saajhakhata_session")

data class SessionData(
    val deviceId: String,
    val accessToken: String? = null,
    val refreshToken: String? = null,
    val userId: String? = null,
    val phone: String? = null,
    val roles: List<RoleClaimDto> = emptyList(),
    val activeTenantId: String? = null,
    val activeRole: String? = null,
    val activeDebtorId: String? = null,
    val fingerprintLock: Boolean = true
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
    private val json: Json = Json { ignoreUnknownKeys = true }
) {
    companion object {
        val KEY_DEVICE_ID = stringPreferencesKey("device_id")
        val KEY_ACCESS_TOKEN = stringPreferencesKey("access_token")
        val KEY_REFRESH_TOKEN = stringPreferencesKey("refresh_token")
        val KEY_USER_ID = stringPreferencesKey("user_id")
        val KEY_PHONE = stringPreferencesKey("phone")
        val KEY_ROLES_JSON = stringPreferencesKey("roles_json")
        val KEY_ACTIVE_TENANT_ID = stringPreferencesKey("active_tenant_id")
        val KEY_ACTIVE_ROLE = stringPreferencesKey("active_role")
        val KEY_ACTIVE_DEBTOR_ID = stringPreferencesKey("active_debtor_id")
        val KEY_FINGERPRINT_LOCK = booleanPreferencesKey("fingerprint_lock")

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

    val sessionFlow: Flow<SessionData> = dataStore.data.map { prefs ->
        val existingDeviceId = prefs[KEY_DEVICE_ID] ?: run {
            // If device id is absent, generate and persist synchronously or on next edit
            UUID.randomUUID().toString()
        }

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
            accessToken = prefs[KEY_ACCESS_TOKEN],
            refreshToken = prefs[KEY_REFRESH_TOKEN],
            userId = prefs[KEY_USER_ID],
            phone = prefs[KEY_PHONE],
            roles = roles,
            activeTenantId = prefs[KEY_ACTIVE_TENANT_ID],
            activeRole = prefs[KEY_ACTIVE_ROLE],
            activeDebtorId = prefs[KEY_ACTIVE_DEBTOR_ID],
            fingerprintLock = prefs[KEY_FINGERPRINT_LOCK] ?: true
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
            val devId = initialPrefs?.get(KEY_DEVICE_ID) ?: UUID.randomUUID().toString()
            val roles = initialPrefs?.get(KEY_ROLES_JSON)?.let {
                try { json.decodeFromString<List<RoleClaimDto>>(it) } catch (e: Exception) { emptyList() }
            } ?: emptyList()

            SessionData(
                deviceId = devId,
                accessToken = initialPrefs?.get(KEY_ACCESS_TOKEN),
                refreshToken = initialPrefs?.get(KEY_REFRESH_TOKEN),
                userId = initialPrefs?.get(KEY_USER_ID),
                phone = initialPrefs?.get(KEY_PHONE),
                roles = roles,
                activeTenantId = initialPrefs?.get(KEY_ACTIVE_TENANT_ID),
                activeRole = initialPrefs?.get(KEY_ACTIVE_ROLE),
                activeDebtorId = initialPrefs?.get(KEY_ACTIVE_DEBTOR_ID),
                fingerprintLock = initialPrefs?.get(KEY_FINGERPRINT_LOCK) ?: true
            )
        }
    )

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
            prefs[KEY_ACCESS_TOKEN] = accessToken
            prefs[KEY_REFRESH_TOKEN] = refreshToken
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

    suspend fun saveUserProfile(
        userId: String,
        phone: String,
        roles: List<RoleClaimDto>
    ) {
        dataStore.edit { prefs ->
            prefs[KEY_USER_ID] = userId
            prefs[KEY_PHONE] = phone
            prefs[KEY_ROLES_JSON] = json.encodeToString(roles)

            // Auto-select role/tenant if not set or if current selection is invalid
            val currentTenant = prefs[KEY_ACTIVE_TENANT_ID]
            val hasCurrent = roles.any { it.tenant_id == currentTenant }
            if (currentTenant == null || !hasCurrent) {
                if (roles.isNotEmpty()) {
                    // Prefer vendor role (OWNER/HELPER) if present, else first role
                    val preferred = roles.firstOrNull { it.role == "OWNER" || it.role == "HELPER" }
                        ?: roles.first()
                    prefs[KEY_ACTIVE_TENANT_ID] = preferred.tenant_id
                    prefs[KEY_ACTIVE_ROLE] = preferred.role
                    if (preferred.debtor_id != null) {
                        prefs[KEY_ACTIVE_DEBTOR_ID] = preferred.debtor_id
                    } else {
                        prefs.remove(KEY_ACTIVE_DEBTOR_ID)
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

    suspend fun clearSession() {
        dataStore.edit { prefs ->
            val devId = prefs[KEY_DEVICE_ID] ?: sessionState.value.deviceId
            prefs.clear()
            // Retain device_id across logouts
            prefs[KEY_DEVICE_ID] = devId
        }
    }
}
