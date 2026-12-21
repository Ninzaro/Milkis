package `in`.saajhakhata.app.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import `in`.saajhakhata.app.network.api.AuthApiService
import `in`.saajhakhata.app.network.model.CreateTenantRequest
import `in`.saajhakhata.app.network.model.FirebaseVerifyRequest
import `in`.saajhakhata.app.network.model.OtpStartRequest
import `in`.saajhakhata.app.network.model.OtpVerifyRequest
import `in`.saajhakhata.app.network.model.RoleClaimDto
import `in`.saajhakhata.app.network.model.TokenResponse
import `in`.saajhakhata.app.session.SessionData
import `in`.saajhakhata.app.session.SessionManager
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface AuthScreen {
    data object PhoneInput : AuthScreen
    data object OtpVerify : AuthScreen
}

data class AuthUiState(
    val currentScreen: AuthScreen = AuthScreen.PhoneInput,
    val phone: String = "",
    val otp: String = "",
    val selectedRole: String = "VENDOR", // "VENDOR" or "CUSTOMER"
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val retryAfterSeconds: Int = 0,
    val isOtpSent: Boolean = false,
    val isAuthenticated: Boolean = false
) {
    val e164Phone: String
        get() = "+91$phone"

    val isPhoneValid: Boolean
        get() = phone.length == 10 && phone.firstOrNull() in '6'..'9'

    val isOtpValid: Boolean
        get() = otp.length == 6 && otp.all { it.isDigit() }
}

class AuthViewModel(
    private val authApiService: AuthApiService,
    private val sessionManager: SessionManager
) : ViewModel() {

    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    private var countdownJob: Job? = null

    fun onPhoneChanged(newPhone: String) {
        val sanitized = newPhone.filter { it.isDigit() }.take(10)
        _uiState.update { it.copy(phone = sanitized, errorMessage = null) }
    }

    fun onOtpChanged(newOtp: String) {
        val sanitized = newOtp.filter { it.isDigit() }.take(6)
        _uiState.update { it.copy(otp = sanitized, errorMessage = null) }
    }

    fun sendOtp(onSuccess: () -> Unit = {}) {
        val state = _uiState.value
        if (!state.isPhoneValid) {
            _uiState.update { it.copy(errorMessage = "Please enter a valid 10-digit mobile number") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                val response = authApiService.startOtp(
                    OtpStartRequest(
                        phone = state.e164Phone,
                        device_id = sessionManager.getDeviceId()
                    )
                )

                if (response.isSuccessful && response.body() != null) {
                    val body = response.body()!!
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isOtpSent = true,
                            currentScreen = AuthScreen.OtpVerify,
                            retryAfterSeconds = body.retry_after_seconds,
                            errorMessage = null
                        )
                    }
                    startCountdown(body.retry_after_seconds)
                    onSuccess()
                } else {
                    val code = response.code()
                    val errorMsg = if (code == 429) {
                        "Too many OTP requests. Please wait."
                    } else {
                        "Failed to send OTP (${response.code()})"
                    }
                    _uiState.update { it.copy(isLoading = false, errorMessage = errorMsg) }
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = e.localizedMessage ?: "Network error. Please try again."
                    )
                }
            }
        }
    }

    fun onRoleSelected(role: String) {
        _uiState.update { it.copy(selectedRole = role) }
    }

    fun verifyOtp(onSuccess: (SessionData) -> Unit = {}) {
        val state = _uiState.value
        if (!state.isOtpValid) {
            _uiState.update { it.copy(errorMessage = "Please enter the 6-digit OTP") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                val response = authApiService.verifyOtp(
                    OtpVerifyRequest(
                        phone = state.e164Phone,
                        otp = state.otp,
                        device_id = sessionManager.getDeviceId()
                    )
                )

                if (response.isSuccessful && response.body() != null) {
                    val tokenResponse = response.body()!!
                    processSuccessfulLogin(tokenResponse)

                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isAuthenticated = true,
                            errorMessage = null
                        )
                    }
                    onSuccess(sessionManager.getSession())
                } else {
                    val msg = if (response.code() == 401) {
                        "Invalid OTP. Please check and re-enter."
                    } else {
                        "Verification failed (${response.code()})"
                    }
                    _uiState.update { it.copy(isLoading = false, errorMessage = msg) }
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = e.localizedMessage ?: "Network error during verification"
                    )
                }
            }
        }
    }

    fun verifyFirebaseToken(idToken: String, onSuccess: (SessionData) -> Unit = {}) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            try {
                val response = authApiService.verifyFirebaseToken(
                    FirebaseVerifyRequest(
                        id_token = idToken,
                        device_id = sessionManager.getDeviceId()
                    )
                )

                if (response.isSuccessful && response.body() != null) {
                    val tokenResponse = response.body()!!
                    processSuccessfulLogin(tokenResponse)

                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isAuthenticated = true,
                            errorMessage = null
                        )
                    }
                    onSuccess(sessionManager.getSession())
                } else {
                    val msg = if (response.code() == 401) {
                        "Invalid verification code. Please check and re-enter."
                    } else {
                        "Verification failed (${response.code()})"
                    }
                    _uiState.update { it.copy(isLoading = false, errorMessage = msg) }
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = e.localizedMessage ?: "Network error during verification"
                    )
                }
            }
        }
    }

    private suspend fun processSuccessfulLogin(tokenResponse: TokenResponse) {
        val selectedRole = _uiState.value.selectedRole
        sessionManager.saveTokens(
            accessToken = tokenResponse.access_token,
            refreshToken = tokenResponse.refresh_token,
            roles = tokenResponse.roles
        )

        var finalRoles = tokenResponse.roles
        try {
            val meResponse = authApiService.getMe()
            if (meResponse.isSuccessful && meResponse.body() != null) {
                val me = meResponse.body()!!
                finalRoles = me.roles
                sessionManager.saveUserProfile(
                    userId = me.user_id,
                    phone = me.phone,
                    roles = me.roles
                )
            }
        } catch (ignored: Exception) {
        }

        if (selectedRole == "VENDOR") {
            val existingVendor = finalRoles.firstOrNull { it.role == "OWNER" || it.role == "HELPER" }
            if (existingVendor != null) {
                sessionManager.setActiveRoleAndTenant(
                    role = existingVendor.role,
                    tenantId = existingVendor.tenant_id,
                    debtorId = existingVendor.debtor_id
                )
            } else {
                try {
                    val createTenantRes = authApiService.createTenant(
                        CreateTenantRequest(name = "मेरी डेयरी (My Dairy)", vertical = "milk")
                    )
                    if (createTenantRes.isSuccessful && createTenantRes.body() != null) {
                        val tenant = createTenantRes.body()!!
                        val newAccessToken = tenant.access_token
                        val ownerRole = RoleClaimDto(tenant_id = tenant.id, role = "OWNER")
                        val updatedRoles = finalRoles + ownerRole
                        sessionManager.saveTokens(
                            accessToken = newAccessToken,
                            refreshToken = tokenResponse.refresh_token,
                            roles = updatedRoles
                        )
                        sessionManager.setActiveRoleAndTenant(
                            role = "OWNER",
                            tenantId = tenant.id
                        )
                    } else {
                        sessionManager.setActiveRoleAndTenant("OWNER", "new-vendor")
                    }
                } catch (e: Exception) {
                    sessionManager.setActiveRoleAndTenant("OWNER", "new-vendor")
                }
            }
        } else {
            val existingHousehold = finalRoles.firstOrNull { it.role == "HOUSEHOLD" }
            if (existingHousehold != null) {
                sessionManager.setActiveRoleAndTenant(
                    role = "HOUSEHOLD",
                    tenantId = existingHousehold.tenant_id,
                    debtorId = existingHousehold.debtor_id
                )
            } else {
                sessionManager.setActiveRoleAndTenant("HOUSEHOLD", "household-default")
            }
        }
    }

    fun onFirebaseCodeSent(retrySeconds: Int = 60) {
        _uiState.update {
            it.copy(
                isLoading = false,
                isOtpSent = true,
                currentScreen = AuthScreen.OtpVerify,
                retryAfterSeconds = retrySeconds,
                errorMessage = null
            )
        }
        startCountdown(retrySeconds)
    }

    fun onAuthError(error: String) {
        _uiState.update { it.copy(isLoading = false, errorMessage = error) }
    }

    fun resendOtp() {
        if (_uiState.value.retryAfterSeconds <= 0) {
            sendOtp()
        }
    }

    fun backToPhoneInput() {
        countdownJob?.cancel()
        _uiState.update { it.copy(currentScreen = AuthScreen.PhoneInput, errorMessage = null) }
    }

    private fun startCountdown(seconds: Int) {
        countdownJob?.cancel()
        countdownJob = viewModelScope.launch {
            var current = seconds
            while (current > 0) {
                delay(1000)
                current--
                _uiState.update { it.copy(retryAfterSeconds = current) }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        countdownJob?.cancel()
    }
}
