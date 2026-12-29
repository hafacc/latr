package cc.hafa.latr.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import cc.hafa.latr.data.SignOutResult
import cc.hafa.latr.data.SnoozeStatsStore
import cc.hafa.latr.data.SnoozeUndo
import cc.hafa.latr.data.Todo
import cc.hafa.latr.data.TodoState
import cc.hafa.latr.data.TodoStore
import cc.hafa.latr.data.TodoStoreHolder
import cc.hafa.latr.data.beforeErased
import cc.hafa.latr.data.completed
import cc.hafa.latr.data.editEnded
import cc.hafa.latr.data.undoCompletion
import cc.hafa.latr.data.undone
import cc.hafa.latr.data.withText
import cc.hafa.latr.data.write
import cc.hafa.latr.util.Repeat
import cc.hafa.latr.util.LocalDateTimeUtil
import cc.hafa.latr.util.Position
import cc.hafa.latr.util.SnoozeStatsSnapshot
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

@OptIn(ExperimentalCoroutinesApi::class)
class TodoViewModel(
    private val storeHolder: TodoStoreHolder,
    private val snoozeStatsStore: SnoozeStatsStore,
) : ViewModel() {
    val snoozePartitions: StateFlow<List<SnoozeStatsSnapshot>> = snoozeStatsStore.partitions
    val snoozePickLog: StateFlow<Boolean?> = snoozeStatsStore.pickLog
    // A new todo being written: shown, but saved only once it has text.
    private val _fresh = MutableStateFlow<Todo?>(null)
    private var freshSaved = false

    // null until the first snapshot; lets the UI show a spinner, not a false empty state.
    val todos: StateFlow<List<Todo>?> = combine(storeHolder.store.flatMapLatest { it.observeAll() }, _fresh) { stored, fresh ->
        if (fresh == null || stored.any { it.id == fresh.id }) stored else listOf(fresh) + stored
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds), null)

    private val _focusId = MutableStateFlow<String?>(null)
    val focusId: StateFlow<String?> = _focusId

    // The todo being edited and its text as editing began, null for one new in this edit.
    private var editStart: Pair<String, String?>? = null

    // Text typed into the todo being edited, laid over its stored copy until the edit ends.
    private val typed = mutableMapOf<String, String>()

    // Todos deleted because their edit ended blank; an action on a row's older copy must not bring one back.
    private val erasedIds = mutableSetOf<String>()

    // Writes run one at a time in the order asked, so a later one never lands first.
    private val writeLock = Mutex()

    // Most-recent-wins undo: Delete restores via re-insert, Snooze/Complete via update.
    private sealed interface UndoableAction {
        data class Delete(val todos: List<Todo>) : UndoableAction
        data class Snooze(val previous: Todo, val statsUndo: SnoozeUndo) : UndoableAction
        /** [spawned] is the next copy a repeating todo made; undo deletes it. */
        data class Complete(val previous: Todo, val spawned: Todo?) : UndoableAction
    }

    private var _lastAction: UndoableAction? = null

    // VM owns the undo buffer + its 5s lifetime; the UI just renders undoVisible.
    private val _undoVisible = MutableStateFlow(false)
    val undoVisible: StateFlow<Boolean> = _undoVisible

    private val _undoLabel = MutableStateFlow("")
    val undoLabel: StateFlow<String> = _undoLabel

    private var undoExpiryJob: Job? = null

    // Undos armed so far, and how many when the latest filter change began.
    private var undoCount = 0
    private var undoCountAtFilterChange = 0

    private fun armUndo() {
        undoCount++
        _undoLabel.value = when (val action = _lastAction) {
            is UndoableAction.Delete -> if (action.todos.size == 1) "Deleted" else "Deleted ${action.todos.size} todos"
            is UndoableAction.Snooze -> "Snoozed"
            is UndoableAction.Complete -> "Completed"
            null -> ""
        }
        _undoVisible.value = true
        undoExpiryJob?.cancel()
        undoExpiryJob = viewModelScope.launch {
            delay(UNDO_TIMEOUT)
            _undoVisible.value = false
            _lastAction = null
        }
    }

    /** Note that a filter change has begun, for [filterChanged]. */
    fun filterChangeStarted() {
        undoCountAtFilterChange = undoCount
    }

    /** Drops an undo armed before the filter change began; one armed by an edit the change ended stays. */
    fun filterChanged() {
        if (undoCount <= undoCountAtFilterChange) dismissUndo()
    }

    /** Drops the undo buffer and hides the chip (new todo). */
    fun dismissUndo() {
        undoExpiryJob?.cancel()
        undoExpiryJob = null
        _undoVisible.value = false
        _lastAction = null
    }

    private fun currentStore() = storeHolder.store.value

    private fun writeStore(block: suspend TodoStore.() -> Unit) {
        viewModelScope.launch { writeLock.withLock { currentStore().block() } }
    }

    // The todo with this id as shown, text typed into it laid over.
    private fun live(id: String, now: Long): Todo? {
        val stored = todos.value?.firstOrNull { it.id == id } ?: return null
        return typed[id]?.let { stored.withText(it, now) } ?: stored
    }

    /**
     * Focus [next] (or nothing). Every way of leaving a todo's text comes here, so its edit ends
     * here: changed text stamps its time once ([editEnded]), and the row moves only now.
     */
    private fun moveFocus(next: String?, startText: String? = next?.let { id -> todos.value?.firstOrNull { it.id == id }?.text }) {
        val previous = _focusId.value
        if (previous == next) return
        val start = editStart
        editStart = next?.let { it to startText }
        _focusId.value = next
        if (previous != null) endEdit(previous, start?.takeIf { it.first == previous }?.second)
    }

    // End the edit open now, as [moveFocus] does; the todo as it now stands, null when it is gone.
    private fun stopEditing(): Todo? {
        val id = _focusId.value ?: return null
        val start = editStart
        editStart = null
        _focusId.value = null
        return endEdit(id, start?.takeIf { it.first == id }?.second)
    }

    /**
     * End the edit of todo [id]: a new todo left blank goes, unsaved; a saved one left blank is
     * deleted, with undo unless its saved text is blank too; changed text stamps its time. Returns
     * the todo as it now stands, or null when it is gone.
     */
    private fun endEdit(id: String, startText: String?): Todo? {
        val now = System.currentTimeMillis()
        val current = live(id, now)
        typed.remove(id)
        val fresh = _fresh.value?.takeIf { it.id == id }
        if (fresh != null && !freshSaved) {
            _fresh.value = null
            return null
        }
        if (current == null) {
            if (fresh != null) dropFreshOnceStored(id)
            return null
        } else if (current.text.isBlank()) {
            val saved = todos.value?.firstOrNull { it.id == id } ?: return null
            erasedIds.add(id)
            if (fresh != null) dropFresh()
            if (saved.text.isBlank()) deleteTodo(saved) else deleteTodoUndoable(saved.beforeErased(startText))
            return null
        } else {
            if (fresh != null) dropFreshOnceStored(id)
            val ended = current.editEnded(startText, now)
            if (ended != current) writeStore { update(ended) }
            return ended
        }
    }

    // The saved new todo stands in for itself until the store lists it.
    private fun dropFreshOnceStored(id: String) {
        val store = currentStore()
        viewModelScope.launch {
            withTimeoutOrNull(FRESH_WAIT) { store.observeAll().first { stored -> stored.any { it.id == id } } }
            if (_fresh.value?.id == id) dropFresh()
        }
    }

    private fun dropFresh() {
        _fresh.value = null
        freshSaved = false
    }

    /** Save [text] typed into todo [id], unless it is blank; the row keeps its place until the edit ends. */
    fun editText(id: String, text: String) {
        val now = System.currentTimeMillis()
        val current = live(id, now) ?: return
        if (current.text == text) return
        typed[id] = text
        if (text.isBlank()) return
        val edited = current.withText(text, now)
        if (_fresh.value?.id == id) {
            _fresh.value = edited
            if (!freshSaved) {
                freshSaved = true
                writeStore { insert(edited) }
                return
            }
        }
        writeStore { update(edited) }
    }

    /** Open a new, empty todo to edit; it is saved once it has text, and gone if left empty. */
    fun createTodo() {
        dismissUndo()
        moveFocus(null)
        start(Todo())
    }

    /**
     * Enter in a todo with text: its edit ends, and a new todo opens just above where it lands
     * (pinned with it), as [createTodo] does.
     */
    fun createTodoAbove() {
        dismissUndo()
        val landed = stopEditing()
        val todo = Todo()
        val position = landed?.let { Position.positionAbove(it.activeKey(), todo.id) }
        start(todo.copy(position = position, pinned = landed?.pinned ?: false))
    }

    private fun start(todo: Todo) {
        _fresh.value = todo
        freshSaved = false
        moveFocus(todo.id, startText = null)
    }

    /** Whether todo [id] was deleted because its edit ended blank. */
    fun wasErased(id: String): Boolean = id in erasedIds

    fun updateTodo(todo: Todo, touchModifiedAt: Boolean = true) {
        if (todo.text.isBlank() || wasErased(todo.id)) return
        viewModelScope.launch {
            // A change that sends the row to the top also drops where a move (made on web) had put it.
            val updated = if (touchModifiedAt) {
                todo.copy(modifiedAt = System.currentTimeMillis(), position = null)
            } else {
                todo
            }
            writeLock.withLock { currentStore().update(updated) }
        }
    }

    fun deleteTodo(todo: Todo) {
        writeStore { delete(todo) }
    }

    fun deleteTodoUndoable(todo: Todo) {
        _lastAction = UndoableAction.Delete(listOf(todo))
        armUndo()
        writeStore { delete(todo) }
    }

    fun completeUndoable(todo: Todo) {
        if (todo.text.isBlank() || wasErased(todo.id)) return
        val completion = todo.completed(System.currentTimeMillis())
        _lastAction = UndoableAction.Complete(todo, completion.spawned)
        armUndo()
        writeStore { write(completion) }
    }

    /** Save [repeat] on [todo]; like a text edit, it leaves the row where it is. */
    fun setRepeat(todo: Todo, repeat: Repeat) {
        updateTodo(todo.copy(repeat = repeat), touchModifiedAt = false)
    }

    /** [source] is "suggestion", "last", or "custom"; [pickedKey] is the suggestion row's key. False if [snoozeUntil] has passed. */
    fun snoozeUndoable(todo: Todo, snoozeUntil: String, source: String, pickedKey: String?, pickLogKey: String?): Boolean {
        val target = LocalDateTimeUtil.toEpochMillis(snoozeUntil)
        if (target <= System.currentTimeMillis() || todo.text.isBlank() || wasErased(todo.id)) return false
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val statsUndo = snoozeStatsStore.commit(now, target, source, pickedKey, pickLogKey)
            // Buffer the pre-snooze snapshot so undo restores its prior sort position.
            _lastAction = UndoableAction.Snooze(todo, statsUndo)
            armUndo()
            updateTodo(todo.copy(snoozeUntil = snoozeUntil), touchModifiedAt = true)
        }
        return true
    }

    fun setFocusId(todoId: String) {
        moveFocus(todoId)
    }

    fun clearFocusId(expectedId: String) {
        if (_focusId.value == expectedId) {
            moveFocus(null)
        }
    }

    fun clearFocus() {
        moveFocus(null)
    }

    fun clearAllDone() {
        val doneTodos = todos.value?.filter { it.state == TodoState.DONE }.orEmpty()
        if (doneTodos.isEmpty()) return
        viewModelScope.launch {
            // Enqueue the delete before arming undo so an early Undo lands after it.
            writeLock.withLock { currentStore().clearAllDone(doneTodos) }
            _lastAction = UndoableAction.Delete(doneTodos)
            armUndo()
        }
    }

    fun signIn(onResult: (Result<Unit>) -> Unit = {}) {
        viewModelScope.launch {
            val result = storeHolder.signIn()
            // Even if the todo merge failed: the counts learned while signed out still join the account's.
            if (snoozeStatsStore.currentUidOrNull() != null) snoozeStatsStore.pushLocalPartition()
            onResult(result)
        }
    }

    fun setSnoozePickLog(enabled: Boolean) {
        viewModelScope.launch { snoozeStatsStore.setPickLog(enabled) }
    }

    suspend fun loadGlobalPicks(): List<Long>? = snoozeStatsStore.fetchGlobalPicks()

    // True while a sign-out is held back by changes that haven't reached the account.
    private val _signOutPending = MutableStateFlow(false)
    val signOutPending: StateFlow<Boolean> = _signOutPending

    fun dismissSignOutPending() {
        _signOutPending.value = false
    }

    fun signOut(force: Boolean = false) {
        _signOutPending.value = false
        viewModelScope.launch {
            val result = storeHolder.signOut(force, beforeTerminate = { snoozeStatsStore.detach() })
            _signOutPending.value = result == SignOutResult.PENDING
        }
    }

    /** [keep] leaves the account's todos and learned snooze counts on this device. */
    fun deleteAccount(keep: Boolean, onResult: (Result<Unit>) -> Unit = {}) {
        viewModelScope.launch {
            // Counts add up, so they are only kept once the account is gone; a failed delete must not leave a second copy.
            val result = storeHolder.deleteAccount(
                keep = keep,
                counts = snoozeStatsStore.sharedCounts(),
                keepCounts = { snoozeStatsStore.keepCounts(it) },
                beforeTerminate = { snoozeStatsStore.detach() },
            )
            onResult(result)
        }
    }

    fun undoLastAction() {
        val now = System.currentTimeMillis()
        when (val action = _lastAction) {
            is UndoableAction.Delete -> {
                erasedIds.removeAll(action.todos.map { it.id }.toSet())
                if (action.todos.isNotEmpty()) writeStore { restoreMany(action.todos) }
            }
            is UndoableAction.Snooze -> {
                // The snapshot as it was (no modifiedAt touch) keeps its sort position, with text typed since; also un-teach the stats store.
                val previous = action.previous.undone(live(action.previous.id, now), now)
                writeStore { update(previous) }
                viewModelScope.launch { snoozeStatsStore.undo(action.statsUndo) }
            }
            is UndoableAction.Complete -> {
                val previous = action.previous.undone(live(action.previous.id, now), now)
                writeStore { undoCompletion(previous, action.spawned) }
            }
            null -> {}
        }
        dismissUndo()
    }

    companion object {
        private val UNDO_TIMEOUT = 5.seconds
        private val FRESH_WAIT = 5.seconds
    }
}

class TodoViewModelFactory(
    private val storeHolder: TodoStoreHolder,
    private val snoozeStatsStore: SnoozeStatsStore,
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(TodoViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return TodoViewModel(storeHolder, snoozeStatsStore) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
