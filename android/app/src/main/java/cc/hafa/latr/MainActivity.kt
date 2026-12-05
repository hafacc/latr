package cc.hafa.latr

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import cc.hafa.latr.notify.Notifier
import cc.hafa.latr.ui.TodoScreen
import cc.hafa.latr.ui.TodoViewModel
import cc.hafa.latr.ui.TodoViewModelFactory
import cc.hafa.latr.ui.theme.LatrTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // A recreated activity, or a task reopened from Recents, gets its old intent back, already handled.
        val launchedFromHistory = (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0
        if (savedInstanceState == null && !launchedFromHistory) openFromReminder(intent)
        setContent {
            LatrTheme {
                val app = application as LatrApplication
                val viewModel: TodoViewModel = viewModel(
                    factory = TodoViewModelFactory(app.storeHolder, app.snoozeStatsStore)
                )
                val openTodoId by app.openTodoRequest.collectAsState()
                TodoScreen(
                    viewModel = viewModel,
                    authManager = app.authManager,
                    openTodoId = openTodoId,
                    onTodoOpened = app::todoOpened,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openFromReminder(intent)
    }

    private fun openFromReminder(intent: Intent) {
        val todoId = intent.getStringExtra(Notifier.EXTRA_TODO_ID)
        if (intent.action == Notifier.ACTION_OPEN_TODO && todoId != null) {
            (application as LatrApplication).openTodo(todoId)
        }
    }
}
