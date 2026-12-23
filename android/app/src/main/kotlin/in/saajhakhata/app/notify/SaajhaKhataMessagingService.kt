package `in`.saajhakhata.app.notify

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import `in`.saajhakhata.app.sync.SyncWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Receives push messages while the app is open. When it is closed, Android shows them by itself
 * in the channel the server names.
 */
class SaajhaKhataMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        CoroutineScope(Dispatchers.IO).launch {
            SaajhaKhataNotificationManager.syncTokenWithServer(applicationContext, token)
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        message.notification?.let {
            SaajhaKhataNotificationManager.showNotification(
                context = applicationContext,
                channelId = it.channelId ?: SaajhaKhataNotificationManager.CHANNEL_ALERTS,
                title = it.title.orEmpty(),
                body = it.body.orEmpty()
            )
        }
        // Something changed on the server, so fetch it
        SyncWorker.enqueueExpedited(applicationContext)
    }
}
