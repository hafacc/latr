package cc.hafa.latr.notify

import android.annotation.SuppressLint
import cc.hafa.latr.LatrApplication
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.runBlocking

private const val SNOOZE_KIND = "snooze"

/**
 * Receives inbox's server pings: `{ kind: "snooze" }`, that a todo's snooze changed in a way that
 * moves this phone's alarm, runs a [SnoozeAlarm.check]. Every other push is ignored.
 */
// The lint predates FCM's register()/onRegistered, which replace the deprecated onNewToken.
@SuppressLint("MissingFirebaseInstanceTokenRefresh")
class PushService : FirebaseMessagingService() {
    override fun onRegistered(token: String) {
        (application as LatrApplication).tokenIssued(token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        if (message.data["kind"] == SNOOZE_KIND) runBlocking { SnoozeAlarm.check(this@PushService) }
    }
}
