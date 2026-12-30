package app.ottostore

import android.util.Log
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * Instant notices. Each app's release workflow sends a data message to the "updates" topic
 * after it publishes, and Ottostore checks right away instead of waiting for the 12-hour check.
 *
 * Push needs Google Play services. Phones without them (or in places where Google is blocked)
 * never get these messages and simply rely on the 12-hour check, which keeps working everywhere.
 */
class PushService : FirebaseMessagingService() {

    override fun onMessageReceived(message: RemoteMessage) {
        Log.i(TAG, "New version pushed: ${message.data}")
        Store.init(applicationContext)
        if (Store.foreground) Store.refreshInBackground() else UpdateWorker.checkNow(applicationContext)
    }

    override fun onNewToken(token: String) {
        // Topic messages don't need the token; re-subscribing covers a reset token.
        subscribe()
    }

    companion object {
        private const val TAG = "OttostorePush"
        const val TOPIC = "updates"

        /** Safe to call on every start: without Firebase set up or Google Play services it does nothing. */
        fun subscribe() {
            try {
                FirebaseMessaging.getInstance().subscribeToTopic(TOPIC)
                    .addOnCompleteListener { Log.i(TAG, "Subscribed to $TOPIC: ${it.isSuccessful}") }
            } catch (e: Exception) {
                Log.i(TAG, "Push not available: ${e.message}")
            }
        }
    }
}
