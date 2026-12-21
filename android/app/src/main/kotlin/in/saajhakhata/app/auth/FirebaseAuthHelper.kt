package `in`.saajhakhata.app.auth

import android.app.Activity
import com.google.firebase.FirebaseException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthOptions
import com.google.firebase.auth.PhoneAuthProvider
import java.util.concurrent.TimeUnit

object FirebaseAuthHelper {

    private var storedVerificationId: String? = null
    private var resendToken: PhoneAuthProvider.ForceResendingToken? = null

    fun sendVerificationCode(
        activity: Activity,
        e164Phone: String,
        onCodeSent: (verificationId: String) -> Unit,
        onVerificationCompleted: (idToken: String) -> Unit,
        onVerificationFailed: (error: String) -> Unit
    ) {
        val auth = FirebaseAuth.getInstance()

        val callbacks = object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
            override fun onVerificationCompleted(credential: PhoneAuthCredential) {
                signInWithCredential(auth, credential, onVerificationCompleted, onVerificationFailed)
            }

            override fun onVerificationFailed(e: FirebaseException) {
                onVerificationFailed(e.localizedMessage ?: "Phone verification failed")
            }

            override fun onCodeSent(
                verificationId: String,
                token: PhoneAuthProvider.ForceResendingToken
            ) {
                storedVerificationId = verificationId
                resendToken = token
                onCodeSent(verificationId)
            }
        }

        val optionsBuilder = PhoneAuthOptions.newBuilder(auth)
            .setPhoneNumber(e164Phone)
            .setTimeout(60L, TimeUnit.SECONDS)
            .setActivity(activity)
            .setCallbacks(callbacks)

        resendToken?.let { optionsBuilder.setForceResendingToken(it) }

        PhoneAuthProvider.verifyPhoneNumber(optionsBuilder.build())
    }

    fun verifyCode(
        code: String,
        onSuccess: (idToken: String) -> Unit,
        onError: (error: String) -> Unit
    ) {
        val verificationId = storedVerificationId
        if (verificationId == null) {
            onError("Verification ID missing. Please request a new OTP.")
            return
        }

        val credential = PhoneAuthProvider.getCredential(verificationId, code)
        val auth = FirebaseAuth.getInstance()
        signInWithCredential(auth, credential, onSuccess, onError)
    }

    private fun signInWithCredential(
        auth: FirebaseAuth,
        credential: PhoneAuthCredential,
        onSuccess: (idToken: String) -> Unit,
        onError: (error: String) -> Unit
    ) {
        auth.signInWithCredential(credential)
            .addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    val user = auth.currentUser
                    if (user != null) {
                        user.getIdToken(false)
                            .addOnSuccessListener { tokenResult ->
                                val token = tokenResult.token
                                if (token != null) {
                                    onSuccess(token)
                                } else {
                                    onError("Failed to retrieve Firebase ID token")
                                }
                            }
                            .addOnFailureListener { e ->
                                onError(e.localizedMessage ?: "Failed to get ID token")
                            }
                    } else {
                        onError("User authentication failed")
                    }
                } else {
                    onError(task.exception?.localizedMessage ?: "Invalid verification code")
                }
            }
    }

    fun getGoogleSignInClient(activity: Activity): com.google.android.gms.auth.api.signin.GoogleSignInClient {
        val webClientId = try {
            val resId = activity.resources.getIdentifier("default_web_client_id", "string", activity.packageName)
            if (resId != 0) activity.getString(resId) else "734444852604-76nukhrtt3ts6qnc0pc142ok13o37786.apps.googleusercontent.com"
        } catch (e: Exception) {
            "734444852604-76nukhrtt3ts6qnc0pc142ok13o37786.apps.googleusercontent.com"
        }

        val gso = com.google.android.gms.auth.api.signin.GoogleSignInOptions.Builder(
            com.google.android.gms.auth.api.signin.GoogleSignInOptions.DEFAULT_SIGN_IN
        )
            .requestIdToken(webClientId)
            .requestEmail()
            .build()

        return com.google.android.gms.auth.api.signin.GoogleSignIn.getClient(activity, gso)
    }

    fun handleGoogleSignInResult(
        data: android.content.Intent?,
        onSuccess: (idToken: String, user: com.google.firebase.auth.FirebaseUser) -> Unit,
        onError: (error: String) -> Unit
    ) {
        if (data == null) {
            onError("Sign in cancelled")
            return
        }

        try {
            val task = com.google.android.gms.auth.api.signin.GoogleSignIn.getSignedInAccountFromIntent(data)
            val account = task.getResult(com.google.android.gms.common.api.ApiException::class.java)
            val googleIdToken = account?.idToken
            if (googleIdToken == null) {
                onError("Failed to obtain Google authentication token")
                return
            }

            val credential = com.google.firebase.auth.GoogleAuthProvider.getCredential(googleIdToken, null)
            val auth = com.google.firebase.auth.FirebaseAuth.getInstance()
            auth.signInWithCredential(credential)
                .addOnCompleteListener { authTask ->
                    if (authTask.isSuccessful) {
                        val user = auth.currentUser
                        if (user != null) {
                            user.getIdToken(false)
                                .addOnSuccessListener { tokenResult ->
                                    val token = tokenResult.token
                                    if (token != null) {
                                        onSuccess(token, user)
                                    } else {
                                        onError("Failed to retrieve Firebase ID token")
                                    }
                                }
                                .addOnFailureListener { e ->
                                    onError(e.localizedMessage ?: "Failed to get ID token")
                                }
                        } else {
                            onError("User authentication failed")
                        }
                    } else {
                        onError(authTask.exception?.localizedMessage ?: "Google authentication failed")
                    }
                }
        } catch (e: com.google.android.gms.common.api.ApiException) {
            android.util.Log.e("FirebaseAuthHelper", "Google Sign-In ApiException: statusCode=${e.statusCode}", e)
            val friendlyMsg = when (e.statusCode) {
                10 -> "Google Sign-In Error (DEVELOPER_ERROR 10): SHA-1 fingerprint is not registered in Firebase Console (milkis-fceb8) for package in.saajhakhata.app."
                12500 -> "Google Sign-In Error (12500): Configuration error. Ensure Google provider is enabled in Firebase Console."
                12501 -> "Google sign-in was cancelled"
                12502 -> "Google sign-in already in progress"
                7 -> "Google sign-in network error. Please check your internet connection."
                else -> "Google sign-in failed (Code ${e.statusCode}): ${e.localizedMessage ?: e.message}"
            }
            onError(friendlyMsg)
        } catch (e: Exception) {
            android.util.Log.e("FirebaseAuthHelper", "Google Sign-In failed", e)
            onError(e.localizedMessage ?: "Google sign-in failed")
        }
    }
}

