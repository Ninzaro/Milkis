package `in`.saajhakhata.app.auth

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import `in`.saajhakhata.app.R
import `in`.saajhakhata.app.network.api.AuthApiService
import `in`.saajhakhata.app.network.model.AcceptLinkRequest
import `in`.saajhakhata.app.network.model.CreateTenantRequest
import `in`.saajhakhata.app.network.model.FirebaseVerifyRequest
import `in`.saajhakhata.app.network.model.RedeemLinkRequest
import `in`.saajhakhata.app.network.model.RefreshRequest
import `in`.saajhakhata.app.network.model.RoleClaimDto
import `in`.saajhakhata.app.session.SessionManager
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AuthUiState(
    val isLoading: Boolean = false,
    @StringRes val error: Int? = null,
    /** The name on the Google account, offered as the dairy's name so nothing has to be typed. */
    val ownerName: String = "",
    /** A link opened while someone is logged in. It is used only after a yes. */
    val linkToConfirm: String? = null
)

/**
 * Two ways in, neither with a number or a code: owners tap their Google account,
 * homes and helpers open a link or QR from the owner.
 */
class AuthViewModel(
    private val authApiService: AuthApiService,
    private val sessionManager: SessionManager
) : ViewModel() {

    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    private var dairyMayExist = false

    fun onGoogleSignIn(idToken: String, name: String?) = attempt {
        val response = authApiService.verifyFirebaseToken(
            FirebaseVerifyRequest(id_token = idToken, device_id = sessionManager.getDeviceId())
        )
        val tokens = response.body()
        if (!response.isSuccessful || tokens == null) return@attempt R.string.error_google_login

        _uiState.update { it.copy(ownerName = name.orEmpty()) }
        sessionManager.saveTokens(tokens.access_token, tokens.refresh_token, tokens.roles)
        // With no role yet, the app asks for the dairy's name next
        tokens.roles.sortedBy { it.role == "HOUSEHOLD" }.firstOrNull()?.let { activate(it) }
        null
    }

    fun onGoogleFailed() = showError(R.string.error_google_login)

    fun createDairy(name: String) = attempt {
        if (dairyMayExist) {
            // The last answer may have been lost after the dairy was made. Look before making a second one.
            val refreshed = authApiService.refresh(
                RefreshRequest(sessionManager.getRefreshToken().orEmpty(), sessionManager.getDeviceId())
            ).body() ?: return@attempt R.string.error_try_again
            sessionManager.saveTokens(refreshed.access_token, refreshed.refresh_token, refreshed.roles)
            refreshed.roles.firstOrNull { it.role == "OWNER" }?.let {
                activate(it)
                return@attempt null
            }
        }

        dairyMayExist = true
        val dairy = authApiService.createTenant(CreateTenantRequest(name = name.trim())).body()
            ?: return@attempt R.string.error_try_again
        val owner = RoleClaimDto(tenant_id = dairy.id, role = "OWNER")
        sessionManager.saveTokens(dairy.access_token, sessionManager.getRefreshToken().orEmpty(), listOf(owner))
        activate(owner)
        null
    }

    fun onLinkOpened(code: String) {
        if (sessionManager.getSession().isLoggedIn) {
            _uiState.update { it.copy(linkToConfirm = code) }
        } else {
            attempt {
                val response = authApiService.redeemLink(RedeemLinkRequest(code, sessionManager.getDeviceId()))
                val joined = response.body() ?: return@attempt linkError(response.code())
                sessionManager.saveTokens(joined.access_token, joined.refresh_token.orEmpty(), joined.roles)
                activate(joined.joined)
                null
            }
        }
    }

    fun confirmLink() {
        val code = _uiState.value.linkToConfirm ?: return
        dismissLink()
        attempt {
            val response = authApiService.acceptLink(AcceptLinkRequest(code))
            val joined = response.body() ?: return@attempt linkError(response.code())
            sessionManager.saveTokens(joined.access_token, sessionManager.getRefreshToken().orEmpty(), joined.roles)
            activate(joined.joined)
            null
        }
    }

    fun dismissLink() = _uiState.update { it.copy(linkToConfirm = null) }

    fun showError(@StringRes error: Int) = _uiState.update { it.copy(isLoading = false, error = error) }

    fun dismissError() = _uiState.update { it.copy(error = null) }

    /** After logout, so the next person starts clean. */
    fun reset() {
        dairyMayExist = false
        _uiState.value = AuthUiState()
    }

    private suspend fun activate(role: RoleClaimDto) =
        sessionManager.setActiveRoleAndTenant(role = role.role, tenantId = role.tenant_id, debtorId = role.debtor_id)

    @StringRes
    private fun linkError(status: Int): Int = when (status) {
        410 -> R.string.error_link_not_valid
        409 -> R.string.error_already_member
        else -> R.string.error_try_again
    }

    /** Runs one request at a time. [action] returns the message to show, or null when it worked. */
    private fun attempt(action: suspend () -> Int?) {
        if (_uiState.value.isLoading) return
        _uiState.update { it.copy(isLoading = true, error = null) }
        viewModelScope.launch {
            val error = try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                R.string.error_no_internet
            } catch (e: Exception) {
                R.string.error_try_again
            }
            _uiState.update { it.copy(isLoading = false, error = error) }
        }
    }
}
