package cc.hafa.latr.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import cc.hafa.latr.MainActivity
import cc.hafa.latr.R

private const val CHANNEL_ID = "reminders"
// Every reminder uses this id; its tag (the todo's item id) tells them apart.
private const val NOTIFICATION_ID = 1

/** Posts and removes the reminders for todos whose snooze ended. */
object Notifier {
    /** Intent extra naming the todo a reminder opens. */
    const val EXTRA_TODO_ID = "todoId"

    /** Intent action of a reminder's tap, which opens the app at its todo. */
    const val ACTION_OPEN_TODO = "cc.hafa.latr.OPEN_TODO"

    /** Whether the user lets the app post notifications. */
    fun allowed(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED &&
            NotificationManagerCompat.from(context).areNotificationsEnabled()

    private fun ensureChannel(context: Context) {
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Snooze reminders", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "When a snoozed todo comes back"
            },
        )
    }

    private fun openIntent(context: Context, todoId: String): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .setAction(ACTION_OPEN_TODO)
            .setData(Uri.fromParts("latr", todoId, null))
            .putExtra(EXTRA_TODO_ID, todoId)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun builder(context: Context, title: String, body: String, todoId: String) =
        NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openIntent(context, todoId))

    /** Post the reminder for a todo whose snooze ended, with Done; a tap opens the app at the todo. */
    fun showReminder(context: Context, content: ReminderContent) {
        val todoId = todoIdOf(content.tag) ?: return
        if (!allowed(context)) return
        ensureChannel(context)
        val reminder = builder(context, content.title, content.body, todoId)
            .setStyle(NotificationCompat.BigTextStyle().bigText(content.title))
            .setWhen(content.at)
            .setShowWhen(true)
            .addAction(0, "Done", NotificationActions.donePendingIntent(context, todoId))
        post(context, content.tag, reminder)
    }

    /** Replace a todo's reminder with one saying Done didn't go through; tapping it opens the todo. */
    fun showDoneFailed(context: Context, todoId: String) {
        if (!allowed(context)) return
        ensureChannel(context)
        post(context, todoItemId(todoId), builder(context, "Couldn't mark as done", "Tap to open the todo.", todoId).setSilent(true))
    }

    private fun post(context: Context, tag: String, builder: NotificationCompat.Builder) {
        try {
            NotificationManagerCompat.from(context).notify(tag, NOTIFICATION_ID, builder.build())
        } catch (_: SecurityException) {
            // Permission was withdrawn between the check and the post.
        }
    }

    /** Remove a todo's reminder. */
    fun cancel(context: Context, todoId: String) {
        NotificationManagerCompat.from(context).cancel(todoItemId(todoId), NOTIFICATION_ID)
    }

    /** The tags of the reminders showing now. */
    fun shownTags(context: Context): List<String> =
        context.getSystemService(NotificationManager::class.java).activeNotifications
            .filter { it.id == NOTIFICATION_ID }
            .mapNotNull { it.tag }

    /** Remove the reminders with these tags. */
    fun cancelTags(context: Context, tags: Collection<String>) {
        val manager = NotificationManagerCompat.from(context)
        for (tag in tags) manager.cancel(tag, NOTIFICATION_ID)
    }

    /** Remove every reminder, as on sign-out. */
    fun cancelAll(context: Context) {
        NotificationManagerCompat.from(context).cancelAll()
    }
}
