package `in`.saajhakhata.api.notify

import java.util.concurrent.CopyOnWriteArrayList

/** Keeps messages instead of sending them. */
class RecordingFcmClient : FcmClient {
    val sentMessages = CopyOnWriteArrayList<PushMessage>()

    override fun send(message: PushMessage): Boolean = sentMessages.add(message)

    fun clear() = sentMessages.clear()
}
