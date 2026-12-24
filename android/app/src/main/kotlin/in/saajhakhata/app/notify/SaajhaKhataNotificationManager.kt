package `in`.saajhakhata.app.notify

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.google.firebase.messaging.FirebaseMessaging
import `in`.saajhakhata.app.MainActivity
import `in`.saajhakhata.app.R
import `in`.saajhakhata.app.network.ApiClient
import `in`.saajhakhata.app.network.model.RegisterFcmTokenRequest
import `in`.saajhakhata.app.session.SessionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

object SaajhaKhataNotificationManager {

    const val CHANNEL_CONFIRMATIONS = "sk_confirmations"
    const val CHANNEL_PAYMENTS = "sk_payments"
    const val CHANNEL_ALERTS = "sk_alerts"

    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            val confirmChannel = NotificationChannel(
                CHANNEL_CONFIRMATIONS,
                "Delivery Confirmations",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Notifications for morning round deliveries and confirmations"
            }

            val paymentsChannel = NotificationChannel(
                CHANNEL_PAYMENTS,
                "Payments & Receipts",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Payment receipts and dues updates"
            }

            val alertsChannel = NotificationChannel(
                CHANNEL_ALERTS,
                "Team & Conflict Alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Dispute, conflict and assistant activity alerts"
            }

            notificationManager.createNotificationChannels(
                listOf(confirmChannel, paymentsChannel, alertsChannel)
            )
        }
    }

    fun showNotification(
        context: Context,
        channelId: String,
        title: String,
        body: String,
        notificationId: Int = (System.currentTimeMillis() % 100000).toInt()
    ) {
        createChannels(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(
                if (channelId == CHANNEL_PAYMENTS) NotificationCompat.PRIORITY_DEFAULT
                else NotificationCompat.PRIORITY_HIGH
            )
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.notify(notificationId, builder.build())
    }

    /** Sends this phone's push address to the server. Called after login and on each start, as it can change. */
    fun registerDevice(context: Context) {
        val appContext = context.applicationContext
        createChannels(appContext)
        FirebaseMessaging.getInstance().token.addOnSuccessListener { token ->
            CoroutineScope(Dispatchers.IO).launch { syncTokenWithServer(appContext, token) }
        }
    }

    /** Stops notifications before logout. Gives up quickly, so logout also works offline. */
    suspend fun forgetDevice(context: Context) {
        val sessionManager = SessionManager.getInstance(context)
        withTimeoutOrNull(3_000) {
            runCatching {
                ApiClient.createDeviceApiService(sessionManager).unregisterFcmToken(sessionManager.getDeviceId())
            }
        }
    }

    suspend fun syncTokenWithServer(context: Context, fcmToken: String): Boolean = withContext(Dispatchers.IO) {
        val sessionManager = SessionManager.getInstance(context)
        val session = sessionManager.getSession()
        if (!session.isLoggedIn || session.deviceId.isBlank()) {
            return@withContext false
        }

        try {
            val deviceService = ApiClient.createDeviceApiService(sessionManager)
            val response = deviceService.registerFcmToken(
                RegisterFcmTokenRequest(
                    device_id = session.deviceId,
                    fcm_token = fcmToken
                )
            )
            response.isSuccessful
        } catch (_: Exception) {
            false
        }
    }
}
