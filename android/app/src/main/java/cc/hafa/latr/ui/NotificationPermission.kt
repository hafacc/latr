package cc.hafa.latr.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.content.edit

private const val PREFS = "notifications"
private const val ASKED_KEY = "asked"

/**
 * Remember a call that asks once per install for permission to post notifications, so snooze
 * reminders can show; it does nothing once granted or asked. Call it when the user first snoozes.
 */
@Composable
fun rememberNotificationAsk(): () -> Unit {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    return remember(context, prefs, ask) {
        {
            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
            if (!granted && !prefs.getBoolean(ASKED_KEY, false)) {
                prefs.edit { putBoolean(ASKED_KEY, true) }
                ask.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}
