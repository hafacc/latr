package cc.hafa.latr.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import cc.hafa.latr.data.LeavingStep
import cc.hafa.latr.data.SignOutResult
import cc.hafa.latr.data.SnoozeStatsStore
import cc.hafa.latr.data.SnoozeUndo
import cc.hafa.latr.data.Todo
import cc.hafa.latr.data.TodoState
import cc.hafa.latr.data.TodoStore
import cc.hafa.latr.data.TodoStoreHolder
import cc.hafa.latr.data.UnlistedWrites
import cc.hafa.latr.data.asNow
import cc.hafa.latr.data.beforeErased
import cc.hafa.latr.data.completed
import cc.hafa.latr.data.editEnded
import cc.hafa.latr.data.restored
import cc.hafa.latr.data.undoCompletion
import cc.hafa.latr.data.undone
import cc.hafa.latr.data.withText
import cc.hafa.latr.util.Repeat
import cc.hafa.latr.util.LocalDateTimeUtil
import cc.hafa.latr.util.Position
import cc.hafa.latr.util.SnoozeStatsSnapshot
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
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

    // Writes made here that [todos] doesn't show yet.
    private val unlisted = UnlistedWrites(LISTED_WAIT.inWholeMilliseconds)

    // Read off the main thread, with the slow part of listing them done ahead.
    private val storedTodos: Flow<List<Todo>> = storeHolder.store
        .flatMapLatest { it.observeAll() }
        .onEach { prepareLists(it) }
        .flowOn(Dispatchers.Default)
        .conflate()

    // null until the first snapshot; lets the UI show a spinner, not a false empty state.
    val todos: StateFlow<List<Todo>?> = combine(storedTodos, _fresh) { stored, fresh ->
        if (fresh == null || stored.any { it.id == fresh.id }) stored else listOf(fresh) + stored
    }.onEach { unlisted.listed(it, System.currentTimeMillis()) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5.seconds), null)

    private val _focusId = MutableStateFlow<String?>(null)
    val focusId: StateFlow<String?> = _focusId

    private val _composingId = MutableStateFlow<String?>(null)

    /** The todo being edited when New todo or Next started it, while it is still that edit: only its Enter starts another. */
    val composingId: StateFlow<String?> = _composingId

    // The todo being edited and its text as editing began, null for one new in this edit.
    private var editStart: Pair<String, String?>? = null

    // Text typed into the todo being edited, laid over its stored copy until the edit ends.
    private val typed = mutableMapOf<String, String>()

    // Todos deleted, or never saved, because their edit ended blank; an action on a row's older copy must not bring one back.
    private val erasedIds = mutableSetOf<String>()

    // Writes run one at a time in the order asked, so a later one never lands first.
    private val writeLock = Mutex()

    // Most-recent-wins undo: Delete restores via re-insert, the others via update; each covers every todo it acted on.
    private sealed interface UndoableAction {
        data class Delete(val todos: List<Todo>) : UndoableAction
        data class Snooze(val previous: List<Todo>, val statsUndo: SnoozeUndo) : UndoableAction
        /** [spawned] are the next copies repeating todos made; undo deletes them. */
        data class Complete(val previous: List<Todo>, val spawned: List<Todo>) : UndoableAction
        data class Pin(val previous: List<Todo>) : UndoableAction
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
            is UndoableAction.Delete -> undoText("Deleted", action.todos.size)
            is UndoableAction.Snooze -> undoText("Snoozed", action.previous.size)
            is UndoableAction.Complete -> undoText("Completed", action.previous.size)
            is UndoableAction.Pin -> undoText("Pinned", action.previous.size)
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

    private fun save(todo: Todo) {
        unlisted.wrote(listOf(todo), System.currentTimeMillis())
        writeStore { update(todo) }
    }

    private fun saveAll(todos: List<Todo>) {
        val single = todos.singleOrNull()
        if (single != null) {
            save(single)
        } else {
            unlisted.wrote(todos, System.currentTimeMillis())
            writeStore { writeAll(todos) }
        }
    }

    private fun writeStore(block: suspend TodoStore.() -> Unit) {
        viewModelScope.launch { writeLock.withLock { currentStore().block() } }
    }

    // The todo with this id as last written, text typed into it laid over; null once it is gone.
    private fun live(id: String, now: Long): Todo? = todos.value?.firstOrNull { it.id == id }?.let { latest(it, now) }

    private fun latest(listed: Todo, now: Long): Todo {
        val written = unlisted.latest(listed, now)
        return typed[listed.id]?.let { written.withText(it, now) } ?: written
    }

    // Ends any edit, then finds [shown] as they are now: the rows or the snooze sheet may hold older
    // copies. Ones gone or erased since are left out, and, unless [withBlank], ones older builds saved blank.
    private fun settled(shown: List<Todo>, withBlank: Boolean = false): List<Todo> {
        moveFocus(null)
        val now = System.currentTimeMillis()
        val listed = todos.value.orEmpty().associateBy { it.id }
        return shown.asNow(withBlank) { id -> listed[id]?.takeIf { !wasErased(id) }?.let { latest(it, now) } }
    }

    /**
     * Focus [next] (or nothing). Every way of leaving a todo's text comes here, so its edit ends
     * here: changed text stamps its time once ([editEnded]), and the row moves only now.
     */
    private fun moveFocus(next: String?, startText: String? = next?.let { live(it, System.currentTimeMillis())?.text }) {
        val previous = _focusId.value
        if (previous == next) return
        val start = editStart
        editStart = next?.let { it to startText }
        if (_composingId.value != next) _composingId.value = null
        _focusId.value = next
        if (previous != null) endEdit(previous, start?.takeIf { it.first == previous }?.second)
    }

    // End the edit open now, as [moveFocus] does; the todo as it now stands, null when it is gone.
    private fun stopEditing(): Todo? {
        val id = _focusId.value ?: return null
        val start = editStart
        editStart = null
        _composingId.value = null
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
        val wasTyped = typed.remove(id) != null
        val fresh = _fresh.value?.takeIf { it.id == id }
        if (fresh != null && !freshSaved) {
            _fresh.value = null
            erasedIds.add(id)
            return null
        }
        if (current == null) {
            if (fresh != null) dropFreshOnceStored(id)
            return null
        } else if (current.text.isBlank()) {
            val saved = todos.value?.firstOrNull { it.id == id } ?: return null
            erasedIds.add(id)
            if (fresh != null) dropFresh()
            if (saved.text.isBlank()) writeStore { delete(saved) } else deleteWithUndo(saved.beforeErased(startText))
            return null
        } else {
            if (fresh != null) dropFreshOnceStored(id)
            val ended = current.editEnded(startText, now)
            if (ended != current) {
                save(ended)
            } else if (wasTyped) {
                unlisted.wrote(listOf(ended), now)
            }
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
        _composingId.value = todo.id
        moveFocus(todo.id, startText = null)
    }

    /** Whether todo [id] was deleted because its edit ended blank. */
    fun wasErased(id: String): Boolean = id in erasedIds

    // Save a change that sends the row to the top, dropping where a move (made on web) had put it.
    private fun saveOnTop(todo: Todo) {
        save(todo.copy(modifiedAt = System.currentTimeMillis(), position = null))
    }

    /** Make done or snoozed [todo] active. */
    fun restoreTodo(todo: Todo) {
        val current = settled(listOf(todo)).singleOrNull() ?: return
        saveOnTop(current.restored(current.isSnoozed(System.currentTimeMillis())))
    }

    /** Pin [todo], or unpin it when it shows pinned; an active one also drops its was-snoozed mark. */
    fun togglePin(todo: Todo) {
        val current = settled(listOf(todo)).singleOrNull() ?: return
        val snoozeUntil = if (current.isSnoozed(System.currentTimeMillis())) current.snoozeUntil else null
        saveOnTop(current.copy(pinned = !todo.pinned, snoozeUntil = snoozeUntil))
    }

    /** Delete [todo], with undo. */
    fun deleteTodoUndoable(todo: Todo) {
        settled(listOf(todo), withBlank = true).forEach(::deleteWithUndo)
    }

    private fun deleteWithUndo(todo: Todo) {
        _lastAction = UndoableAction.Delete(listOf(todo))
        armUndo()
        writeStore { delete(todo) }
    }

    /** Mark every one of [todos] not done yet done, in one write, with one undo (a bundle's or a heading's Done all). */
    fun completeAllUndoable(todos: List<Todo>) {
        val acted = settled(todos).filter { it.state != TodoState.DONE }
        if (acted.isEmpty()) return
        val now = System.currentTimeMillis()
        val completions = acted.map { it.completed(now) }
        _lastAction = UndoableAction.Complete(acted, completions.mapNotNull { it.spawned })
        armUndo()
        saveAll(completions.flatMap { listOfNotNull(it.done, it.spawned) })
    }

    /** Pin every one of [todos] not pinned yet, with one undo (a bundle's Pin all); an active one also drops its was-snoozed mark. */
    fun pinAllUndoable(todos: List<Todo>) {
        val acted = settled(todos).filter { !it.pinned }
        if (acted.isEmpty()) return
        val now = System.currentTimeMillis()
        _lastAction = UndoableAction.Pin(acted)
        armUndo()
        val changed = acted.map { todo ->
            val snoozeUntil = if (todo.isSnoozed(now)) todo.snoozeUntil else null
            todo.copy(pinned = true, snoozeUntil = snoozeUntil, modifiedAt = now, position = null)
        }
        saveAll(changed)
    }

    /** Save [repeat] on [todo]; like a text edit, it leaves the row where it is. */
    fun setRepeat(todo: Todo, repeat: Repeat) {
        settled(listOf(todo)).forEach { save(it.copy(repeat = repeat)) }
    }

    /**
     * Snooze every one of [todos] to [snoozeUntil] (a bundle's Snooze all), as one pick the
     * suggestions learn from, with one undo; false if that time has passed or none can be snoozed.
     * [source] is "suggestion", "last", or "custom"; [pickedKey] is the suggestion row's key.
     */
    fun snoozeAllUndoable(todos: List<Todo>, snoozeUntil: String, source: String, pickedKey: String?, pickLogKey: String?): Boolean {
        val target = LocalDateTimeUtil.toEpochMillis(snoozeUntil)
        val acted = settled(todos)
        if (target <= System.currentTimeMillis() || acted.isEmpty()) return false
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val statsUndo = snoozeStatsStore.commit(now, target, source, pickedKey, pickLogKey)
            // Buffer the pre-snooze snapshots so undo restores their prior sort positions.
            _lastAction = UndoableAction.Snooze(acted, statsUndo)
            armUndo()
            val snoozed = acted.map { it.copy(snoozeUntil = snoozeUntil, modifiedAt = now, position = null) }
            saveAll(snoozed)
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
        val doneTodos = settled(todos.value.orEmpty(), withBlank = true).filter { it.state == TodoState.DONE }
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

    /** The sign-out or account deletion running now; it goes on when this screen closes. */
    val leaving: StateFlow<LeavingStep?> = storeHolder.leaving

    // True while a sign-out is held back by changes that haven't reached the account.
    private val _signOutPending = MutableStateFlow(false)
    val signOutPending: StateFlow<Boolean> = _signOutPending

    fun dismissSignOutPending() {
        _signOutPending.value = false
    }

    fun signOut(force: Boolean = false) {
        _signOutPending.value = false
        dismissUndo()
        viewModelScope.launch {
            val result = storeHolder.signOut(force, beforeTerminate = ::accountLeft)
            _signOutPending.value = result == SignOutResult.PENDING
        }
    }

    // The account's store is no longer live: an undo armed while leaving would write its todos to this device.
    private suspend fun accountLeft() = withContext(Dispatchers.Main.immediate) {
        dismissUndo()
        snoozeStatsStore.detach()
    }

    /** [keep] leaves the account's todos and learned snooze counts on this device. [onResult] isn't called when the account is already being left. */
    fun deleteAccount(keep: Boolean, onResult: (Result<Unit>) -> Unit = {}) {
        dismissUndo()
        viewModelScope.launch {
            // Counts add up, so they are only kept once the account is gone; a failed delete must not leave a second copy.
            val result = storeHolder.deleteAccount(
                keep = keep,
                counts = snoozeStatsStore.sharedCounts(),
                beforeTerminate = ::accountLeft,
            )
            if (result != null) onResult(result)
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
                // The snapshots as they were (no modifiedAt touch) keep their sort positions, with text typed since; also un-teach the stats store.
                saveAll(restoredFrom(action.previous, now))
                viewModelScope.launch { snoozeStatsStore.undo(action.statsUndo) }
            }
            is UndoableAction.Complete -> {
                val previous = restoredFrom(action.previous, now)
                val single = previous.singleOrNull()
                if (single != null && action.previous.size == 1) {
                    unlisted.wrote(previous, now)
                    writeStore { undoCompletion(single, action.spawned.singleOrNull()) }
                } else {
                    saveAll(previous)
                    writeStore { action.spawned.forEach { delete(it) } }
                }
            }
            is UndoableAction.Pin -> saveAll(restoredFrom(action.previous, now))
            null -> {}
        }
        dismissUndo()
    }

    // Each todo still there as it was before the action, with text typed into it since.
    private fun restoredFrom(previous: List<Todo>, now: Long): List<Todo> {
        val listed = todos.value.orEmpty().associateBy { it.id }
        return previous.undone(now) { id -> listed[id]?.let { latest(it, now) } }
    }

    // The undo bar's label for an action on [count] todos: "Completed", or "Completed 3 todos".
    private fun undoText(verb: String, count: Int): String = if (count == 1) verb else "$verb $count todos"

    companion object {
        private val UNDO_TIMEOUT = 5.seconds
        private val FRESH_WAIT = 5.seconds
        private val LISTED_WAIT = 5.seconds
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
