package `in`.saajhakhata.app.auth

import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.auth.api.signin.GoogleSignInStatusCodes
import com.google.android.gms.common.api.ApiException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider

/** One tap on the Google account already on the phone. Firebase turns it into a token for our server. */
object GoogleLogin {
    private const val TAG = "GoogleLogin"
    private const val WEB_CLIENT_ID = "734444852604-76nukhrtt3ts6qnc0pc142ok13o37786.apps.googleusercontent.com"

    fun client(context: Context): GoogleSignInClient {
        // The google-services plugin generates this from google-services.json when it has a web client
        val resId = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
        val webClientId = if (resId != 0) context.getString(resId) else WEB_CLIENT_ID
        return GoogleSignIn.getClient(
            context,
            GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                .requestIdToken(webClientId)
                .requestEmail()
                .build()
        )
    }

    fun handleResult(
        data: Intent?,
        onSuccess: (idToken: String, name: String?) -> Unit,
        onCancelled: () -> Unit,
        onError: () -> Unit
    ) {
        val googleToken = try {
            GoogleSignIn.getSignedInAccountFromIntent(data).getResult(ApiException::class.java).idToken
        } catch (e: ApiException) {
            if (e.statusCode == GoogleSignInStatusCodes.SIGN_IN_CANCELLED) return onCancelled()
            // 10 means the app's SHA-1 is missing in the Firebase console, 12500 that Google sign-in is off there
            Log.e(TAG, "Google sign-in failed with code ${e.statusCode}")
            null
        }
        if (googleToken == null) return onError()

        val auth = FirebaseAuth.getInstance()
        auth.signInWithCredential(GoogleAuthProvider.getCredential(googleToken, null))
            .onSuccessTask { result -> result.user!!.getIdToken(false) }
            .addOnSuccessListener { result ->
                val token = result.token
                if (token != null) onSuccess(token, auth.currentUser?.displayName) else onError()
            }
            .addOnFailureListener { e ->
                Log.e(TAG, "Firebase refused the Google account: ${e.javaClass.simpleName}")
                onError()
            }
    }
}
