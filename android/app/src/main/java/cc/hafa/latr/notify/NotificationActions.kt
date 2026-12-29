package cc.hafa.latr.notify

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import cc.hafa.latr.LatrApplication
import cc.hafa.latr.data.FirestoreTodoStore
import cc.hafa.latr.data.RoomTodoStore
import cc.hafa.latr.data.Todo
import cc.hafa.latr.data.TodoState
import cc.hafa.latr.data.completed
import cc.hafa.latr.data.write
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

private const val TAG = "NotificationActions"
private const val ACTION_DONE = "cc.hafa.latr.REMINDER_DONE"
// How long Done waits to read the todo and for the server to take the write; an unsent write stays queued.
private const val READ_WAIT_MS = 8_000L
private const val SEND_WAIT_MS = 8_000L

/**
 * Runs a reminder's Done without opening the app: marks the todo done straight in the account's
 * Firestore (or on the phone, signed out), making a repeating todo's next copy as the app does.
 * When the todo can't be read, a notification says so.
 */
class NotificationActions : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val todoId = intent.getStringExtra(Notifier.EXTRA_TODO_ID)
        if (intent.action != ACTION_DONE || todoId == null) return
        Notifier.cancel(context, todoId)
        val app = context.applicationContext as LatrApplication
        val pending = goAsync()
        scope.launch {
            try {
                if (markDone(app, todoId)) {
                    // A repeating todo's next copy needs its alarm.
                    SnoozeAlarm.check(app)
                } else {
                    Notifier.showDoneFailed(app, todoId)
                }
            } finally {
                pending.finish()
            }
        }
    }

    // False when the todo can't be read; true once it is done, or was already done or gone.
    private suspend fun markDone(app: LatrApplication, todoId: String): Boolean {
        val uid = app.authManager?.uid
        return if (uid == null) {
            val todo = app.todoDao.getById(todoId)
            if (todo != null && !todo.deleted && todo.state != TodoState.DONE) {
                RoomTodoStore(app.todoDao).write(todo.completed(System.currentTimeMillis()))
            }
            true
        } else {
            try {
                val firestore = FirebaseFirestore.getInstance()
                val stored = withTimeoutOrNull(READ_WAIT_MS) {
                    firestore.collection("users").document(uid).collection("todos").document(todoId).get().await()
                } ?: return false
                val todo = stored.data?.let { Todo.fromStored(todoId, it) }
                if (todo != null && !todo.deleted && todo.state != TodoState.DONE) {
                    FirestoreTodoStore(firestore, uid).write(todo.completed(System.currentTimeMillis()))
                    withTimeoutOrNull(SEND_WAIT_MS) { firestore.waitForPendingWrites().await() }
                }
                true
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.w(TAG, "done from a reminder failed", error)
                false
            }
        }
    }

    companion object {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        /** The intent a reminder's Done button sends. */
        fun donePendingIntent(context: Context, todoId: String): PendingIntent {
            val intent = Intent(context, NotificationActions::class.java)
                .setAction(ACTION_DONE)
                .setData(Uri.fromParts("latr", todoId, null))
                .putExtra(Notifier.EXTRA_TODO_ID, todoId)
            return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
    }
}
