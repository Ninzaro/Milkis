package `in`.saajhakhata.security.otp

import com.google.auth.oauth2.GoogleCredentials
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import `in`.saajhakhata.security.phone.PhoneUtils
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import java.io.File
import java.io.FileInputStream
import java.util.concurrent.atomic.AtomicBoolean

data class FirebaseIdentity(
    val uid: String,
    val phone: String?,
    val email: String?,
    val name: String?
)

@Component
class FirebaseTokenVerifier(
    @Value("\${saajhakhata.firebase.credentials-path:firebase-service-account.json}")
    private val credentialsPath: String
) {
    private val logger = LoggerFactory.getLogger(FirebaseTokenVerifier::class.java)
    private val initialized = AtomicBoolean(false)

    fun isConfigured(): Boolean = ensureInitialized()

    private fun ensureInitialized(): Boolean {
        if (initialized.get()) return true
        synchronized(this) {
            if (initialized.get()) return true
            if (FirebaseApp.getApps().isNotEmpty()) {
                initialized.set(true)
                return true
            }

            val candidates = listOf(
                File(credentialsPath),
                File("backend/$credentialsPath"),
                File("../$credentialsPath")
            )
            val credFile = candidates.firstOrNull { it.exists() && it.isFile }

            if (credFile == null) {
                val envCreds = System.getenv("GOOGLE_APPLICATION_CREDENTIALS")
                if (envCreds != null && File(envCreds).exists()) {
                    try {
                        FileInputStream(envCreds).use { stream ->
                            val options = FirebaseOptions.builder()
                                .setCredentials(GoogleCredentials.fromStream(stream))
                                .build()
                            FirebaseApp.initializeApp(options)
                            initialized.set(true)
                            logger.info("FirebaseApp initialized from GOOGLE_APPLICATION_CREDENTIALS")
                            return true
                        }
                    } catch (e: Exception) {
                        logger.error("Failed to initialize FirebaseApp from GOOGLE_APPLICATION_CREDENTIALS: {}", e.message)
                        return false
                    }
                }

                logger.info("Firebase service account credentials not found. Firebase ID token verification will remain uninitialized.")
                return false
            }

            return try {
                FileInputStream(credFile).use { stream ->
                    val options = FirebaseOptions.builder()
                        .setCredentials(GoogleCredentials.fromStream(stream))
                        .build()
                    FirebaseApp.initializeApp(options)
                    initialized.set(true)
                    logger.info("FirebaseApp initialized from credentials file [{}]", credFile.name)
                    true
                }
            } catch (e: Exception) {
                logger.error("Failed to initialize FirebaseApp from credentials file: {}", e.message)
                false
            }
        }
    }

    fun verifyToken(idToken: String): FirebaseIdentity? {
        if (!ensureInitialized()) {
            logger.warn("Firebase ID token verification failed: FirebaseApp is not configured with credentials")
            return null
        }

        return try {
            val decodedToken = FirebaseAuth.getInstance().verifyIdToken(idToken)
            val rawPhone = (decodedToken.claims["phone_number"] as? String)
                ?: (decodedToken.claims["phone"] as? String)
            val phone = rawPhone?.let { PhoneUtils.normalizeInE164(it) }

            FirebaseIdentity(
                uid = decodedToken.uid,
                phone = phone,
                email = decodedToken.email?.takeIf { decodedToken.isEmailVerified },
                name = decodedToken.name
            )
        } catch (e: Exception) {
            logger.warn("Failed to verify Firebase ID token: {}", e.message)
            null
        }
    }

    fun verifyTokenAndGetPhone(idToken: String): String? = verifyToken(idToken)?.phone
}

