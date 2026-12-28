package cc.hafa.latr.ui

import android.widget.Toast
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import cc.hafa.latr.LatrApplication
import cc.hafa.latr.data.Todo
import cc.hafa.latr.notify.Notifier
import cc.hafa.latr.notify.SnoozeAlarm
import cc.hafa.latr.notify.staleReminders
import cc.hafa.latr.notify.todoSnoozeEnd
import cc.hafa.latr.ui.auth.AuthManager
import cc.hafa.latr.ui.auth.AuthState
import cc.hafa.latr.ui.auth.rememberAuthState
import cc.hafa.latr.util.CornerSide
import java.time.ZoneId

/** The todos the snooze sheet is open for, and what its header shows. */
private data class SnoozeTarget(val todos: List<Todo>, val text: String)

/**
 * The app's one screen: [TodoScreenContent] wired to [viewModel], with the snooze sheet, the More
 * sheet and the sign-out dialog. [openTodoId] is a todo a tapped reminder asks to show, and
 * [onTodoOpened] marks it shown.
 */
@Composable
fun TodoScreen(
    viewModel: TodoViewModel,
    modifier: Modifier = Modifier,
    authManager: AuthManager? = null,
    openTodoId: String? = null,
    onTodoOpened: (String) -> Unit = {},
) {
    val todos by viewModel.todos.collectAsState()
    val focusId by viewModel.focusId.collectAsState()
    val composingId by viewModel.composingId.collectAsState()
    val snoozePartitions by viewModel.snoozePartitions.collectAsState()
    val snoozePickLog by viewModel.snoozePickLog.collectAsState()
    val undoVisible by viewModel.undoVisible.collectAsState()
    val undoLabel by viewModel.undoLabel.collectAsState()
    val leaving by viewModel.leaving.collectAsState()
    val signOutPending by viewModel.signOutPending.collectAsState()

    var snoozeTarget by remember { mutableStateOf<SnoozeTarget?>(null) }
    var moreOpen by remember { mutableStateOf(false) }
    val authState = rememberAuthState(authManager)
    val context = LocalContext.current
    val preferences = remember(context) { (context.applicationContext as? LatrApplication)?.userPreferences }
    var cornerSide by remember { mutableStateOf(preferences?.cornerSide ?: CornerSide.RIGHT) }
    val askNotifications = rememberNotificationAsk()

    // The alarm follows the snoozes as this phone sees them change; reminders for todos done or
    // snoozed again since go.
    val snoozeEnds = remember(todos) { todos?.mapNotNull(::todoSnoozeEnd)?.toSet() }
    LaunchedEffect(snoozeEnds) {
        if (snoozeEnds != null) SnoozeAlarm.checkSoon(context)
    }
    LaunchedEffect(todos) {
        val live = todos ?: return@LaunchedEffect
        val shown = Notifier.shownTags(context)
        if (shown.isNotEmpty()) {
            Notifier.cancelTags(context, staleReminders(shown, live, System.currentTimeMillis(), ZoneId.systemDefault()))
        }
    }

    TodoScreenContent(
        todos = todos,
        focusId = focusId,
        composingId = composingId,
        onCreateTodo = { viewModel.createTodo() },
        onCreateTodoAbove = { viewModel.createTodoAbove() },
        onRestoreTodo = { viewModel.restoreTodo(it) },
        onTogglePin = { viewModel.togglePin(it) },
        onEditText = { id, text -> viewModel.editText(id, text) },
        onDeleteTodo = { viewModel.deleteTodoUndoable(it) },
        onCompleteTodos = { viewModel.completeAllUndoable(it) },
        onPinTodos = { viewModel.pinAllUndoable(it) },
        onTodoFocused = { todoId -> viewModel.setFocusId(todoId) },
        onTodoBlurred = { todoId -> viewModel.clearFocusId(todoId) },
        onClearFocus = { viewModel.clearFocus() },
        onRequestSnooze = { list, text ->
            val live = list.filterNot { viewModel.wasErased(it.id) }
            if (live.isNotEmpty()) snoozeTarget = SnoozeTarget(live, text)
        },
        onClearAllDone = { viewModel.clearAllDone() },
        onUndo = { viewModel.undoLastAction() },
        undoVisible = undoVisible,
        undoLabel = undoLabel,
        onFilterChangeStarted = { viewModel.filterChangeStarted() },
        onFilterChanged = { viewModel.filterChanged() },
        onMore = { moreOpen = true },
        cornerSide = cornerSide,
        onCornerSide = { side ->
            cornerSide = side
            preferences?.cornerSide = side
        },
        openTodoId = openTodoId,
        onTodoOpened = onTodoOpened,
        modifier = modifier,
    )

    snoozeTarget?.let { target ->
        val single = target.todos.singleOrNull()
        SnoozeBottomSheet(
            onDismiss = { snoozeTarget = null },
            onSnoozeSelected = { isoDateTime, source, pickedKey, pickLogKey ->
                val snoozed = viewModel.snoozeAllUndoable(target.todos, isoDateTime, source, pickedKey, pickLogKey)
                if (snoozed) askNotifications()
                snoozed
            },
            onRepeatSaved = single?.let { todo -> { repeat -> viewModel.setRepeat(todo, repeat) } },
            partitions = snoozePartitions,
            todoText = target.text,
            repeat = single?.repeat,
        )
    }

    if (moreOpen) {
        val signedIn = authState as? AuthState.SignedIn
        val isAdmin by produceState(false, signedIn) { value = signedIn != null && authManager?.isAdmin() == true }
        MoreSheet(
            authState = authState,
            leaving = leaving,
            pickLogEnabled = snoozePickLog == true,
            onPickLogChange = { viewModel.setSnoozePickLog(it) },
            isAdmin = isAdmin,
            loadPickCounts = { viewModel.loadGlobalPicks() },
            onSignIn = {
                viewModel.signIn { result ->
                    if (result.isFailure) {
                        Toast.makeText(
                            context,
                            "Sign-in didn't complete, or syncing this device's edits " +
                                "failed — nothing was lost, but edits and deletes made " +
                                "while signed out may not have synced yet. latr tries " +
                                "again when it reconnects or next starts.",
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                }
            },
            onSignOut = { viewModel.signOut() },
            onDeleteAccount = { keep ->
                viewModel.deleteAccount(keep) { result ->
                    if (result.isFailure) {
                        Toast.makeText(
                            context.applicationContext,
                            "Account deletion didn't finish — some remote data " +
                                "may already be gone. Please try again.",
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                }
            },
            onDismiss = { moreOpen = false },
        )
    }

    if (signOutPending) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissSignOutPending() },
            title = { Text("Changes haven't synced") },
            text = {
                Text(
                    "Some changes on this device haven't reached your account yet. " +
                        "Signing out now drops them.",
                )
            },
            confirmButton = {
                TextButton(onClick = { viewModel.signOut(force = true) }) { Text("Sign out now") }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissSignOutPending() }) { Text("Wait") }
            },
        )
    }
}
