package cc.hafa.latr.data

import android.util.Log
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.google.android.gms.tasks.Task
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import cc.hafa.latr.ui.auth.AuthManager
import cc.hafa.latr.util.SnoozeStatsSnapshot
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** How a sign-out ended: [REFUSED] when the account was already being left. */
enum class SignOutResult { DONE, PENDING, REFUSED }

/** What is taking the device out of the account now. */
enum class LeavingStep { SIGNING_OUT, DELETING }

/** Owns the live [TodoStore]; swaps it at the auth boundary. Room holds todos only while signed out: [signIn] moves them into the account, and [signOut]/[deleteAccount] clear Firestore's on-device cache. */
class TodoStoreHolder(
    private val dao: TodoDao,
    private val userPreferences: UserPreferences,
    private val authManager: AuthManager?,
    private val scope: CoroutineScope,
    // Emits when the phone gets a network, to finish a move into the account that was cut short.
    networkGained: Flow<Unit> = emptyFlow(),
    // Runs before signing out of account [uid], while its rules still allow writes.
    private val beforeSignOut: suspend (uid: String) -> Unit = {},
    // Puts back what [beforeSignOut] undid, when unsent writes then hold the sign-out back.
    private val onSignOutHeld: (uid: String) -> Unit = {},
    // Makes the snooze counts of a deleted account this device's own.
    private val keepCounts: suspend (SnoozeStatsSnapshot) -> Unit = {},
    // Runs once the account has been left, by sign-out or by deleting it.
    private val afterLeaving: suspend (accountDeleted: Boolean) -> Unit = {},
) {
    private val roomStore = RoomTodoStore(dao)
    private val firestore: FirebaseFirestore?
        get() = firestoreOrNull()

    private val _store = MutableStateFlow<TodoStore>(roomStore)
    val store: StateFlow<TodoStore> = _store

    private var currentFirestoreStore: FirestoreTodoStore? = null

    // Which user's store is live; [leaveFirestore] swaps ahead of the auth flow, which then sees no change.
    @Volatile
    private var attachedUid: String? = null

    // A failed delete's copy of the account, for its retry; never shown or written to an account.
    private val heldCopy = MutableStateFlow<AccountCopy?>(null)

    // Moves of Room's todos into the account run one at a time, and not while leaving it.
    private val moveLock = Mutex()

    @Volatile
    private var moving: Job? = null

    // The rows a move wrote to the account, to leave Room once [commit] is known to have arrived.
    private class Pushed(val rows: List<Todo>, val commit: Task<Void>)

    @Volatile
    private var pushed: Pushed? = null

    private val _leaving = MutableStateFlow<LeavingStep?>(null)

    /** The sign-out or account deletion running now; only one runs at a time. */
    val leaving: StateFlow<LeavingStep?> = _leaving

    private var oldCopyDropped: Job? = null

    init {
        if (!userPreferences.localTodosMoved) {
            val signedIn = authManager?.currentUser?.value != null
            oldCopyDropped = scope.launch {
                // Builds before sign-in moved todos left a stale copy in Room.
                if (signedIn) dao.deleteAll()
                userPreferences.localTodosMoved = true
            }
        }
        if (authManager != null && firestore != null) {
            scope.launch {
                authManager.currentUser.collect { user ->
                    val newUid = user?.uid
                    if (newUid != null) heldCopy.update { copy -> copy?.takeIf { it.uid == newUid } }
                    if (newUid != attachedUid) {
                        if (newUid != null) {
                            swapToFirestore(newUid)
                            scope.launch { finishMove(newUid) }
                        } else {
                            swapToRoom()
                        }
                    }
                }
            }
            scope.launch {
                combine(authManager.currentUser, _leaving) { user, step -> user == null && step == null }
                    .collect { goneOnItsOwn -> if (goneOnItsOwn) keepHeldCopy(authManager) }
            }
            scope.launch {
                networkGained.collect { attachedUid?.let { finishMove(it) } }
            }
        }
    }

    private fun swapToFirestore(uid: String) {
        val fs = firestore ?: return
        val store = FirestoreTodoStore(fs, uid)
        currentFirestoreStore = store
        _store.value = store
        attachedUid = uid
    }

    private fun swapToRoom() {
        currentFirestoreStore = null
        _store.value = roomStore
        attachedUid = null
        pushed = null
    }

    /** Sign in via Google, then move this device's todos into the account. A failed move leaves them in Room, and [finishMove] tries again. */
    suspend fun signIn(): Result<Unit> {
        val am = authManager ?: return Result.success(Unit)
        val user = am.signInWithGoogle().getOrElse { cause ->
            // A dismissed prompt is a no-op success; any real failure surfaces.
            return if (cause is GetCredentialCancellationException) Result.success(Unit)
            else Result.failure(cause)
        }
        return runCatching { moveLocalTodos(user.uid) }
            .onFailure { Log.e(TAG, "sign-in merge failed", it) }
            .map { }
    }

    private suspend fun moveLocalTodos(uid: String) {
        oldCopyDropped?.join()
        moveLock.withLock {
            coroutineScope {
                moving = coroutineContext.job
                if (_leaving.value == null && authManager?.uid == uid) mergeRoomIntoFirestore(uid)
            }
        }
    }

    /** Move what a sign-in cut short left in Room, where nothing shows it while signed in; tried at each start and reconnect. */
    private suspend fun finishMove(uid: String) {
        try {
            moveLocalTodos(uid)
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "moving this device's todos into the account failed", e)
        }
    }

    // Runs [leave] with no move into the account under way (one running gets [moveWait] to finish), to
    // its end even when the screen asking for it is gone; null, running nothing, while the account is
    // already being left.
    private suspend fun <Outcome : Any> leaveOnce(step: LeavingStep, moveWait: Duration, leave: suspend () -> Outcome): Outcome? {
        if (!_leaving.compareAndSet(null, step)) return null
        return scope.async {
            try {
                withTimeoutOrNull(moveWait) { moving?.join() }
                moving?.cancelAndJoin()
                leave()
            } finally {
                _leaving.value = null
            }
        }.await()
    }

    /** [SignOutResult.PENDING] means still signed in: some writes haven't reached the account, and [force] wasn't set. [beforeTerminate] detaches other Firestore listeners. */
    suspend fun signOut(force: Boolean = false, beforeTerminate: suspend () -> Unit = {}): SignOutResult {
        val am = authManager ?: return SignOutResult.DONE
        val moveWait = if (force) Duration.ZERO else PENDING_WRITES_TIMEOUT
        val result = leaveOnce(LeavingStep.SIGNING_OUT, moveWait) { leaveAccount(am, force, beforeTerminate) } ?: SignOutResult.REFUSED
        if (result == SignOutResult.PENDING) attachedUid?.let { uid -> scope.launch { finishMove(uid) } }
        return result
    }

    private suspend fun leaveAccount(am: AuthManager, force: Boolean, beforeTerminate: suspend () -> Unit): SignOutResult =
        if (!force && !pendingWritesSent()) {
            SignOutResult.PENDING
        } else {
            withContext(NonCancellable) {
                val uid = am.uid
                uid?.let { beforeSignOut(it) }
                // That can take seconds, in which more can be written.
                if (!force && uid != null && !pendingWritesSent()) {
                    onSignOutHeld(uid)
                    SignOutResult.PENDING
                } else {
                    // A move cancelled while its write was on the way may have arrived after all.
                    removePushed()
                    heldCopy.value = null
                    am.signOut()
                    leaveFirestore(beforeTerminate)
                    afterLeaving(false)
                    SignOutResult.DONE
                }
            }
        }

    private suspend fun pendingWritesSent(): Boolean {
        val fs = firestore ?: return true
        return try {
            withTimeoutOrNull(PENDING_WRITES_TIMEOUT) {
                fs.waitForPendingWrites().await()
                true
            } ?: false
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "waiting for pending writes failed", e)
            // The wait also fails when the user changes, and then there is nothing left to wait for.
            authManager?.uid == null
        }
    }

    /** Swaps to Room, then ends the Firestore instance and clears its on-device cache. Call once signed out. */
    private suspend fun leaveFirestore(beforeTerminate: suspend () -> Unit) {
        // Before terminate: a write or listen on a terminated instance throws. Removing a listener afterwards is a no-op.
        swapToRoom()
        try {
            beforeTerminate()
            val fs = firestore ?: return
            fs.terminate().await()
            fs.clearPersistence().await()
        } catch (e: Exception) {
            Log.e(TAG, "clearing the Firestore cache failed", e)
        }
    }

    /**
     * Keep or drop the account's todos and snooze [counts] on this device, then delete the whole shared
     * account (inbox's mail data too) and sign out. [beforeTerminate] as in [signOut]. Null, doing nothing, while the account is already being left.
     */
    suspend fun deleteAccount(
        keep: Boolean,
        counts: SnoozeStatsSnapshot,
        beforeTerminate: suspend () -> Unit = {},
    ): Result<Unit>? {
        val am = authManager ?: return Result.success(Unit)
        return leaveOnce(LeavingStep.DELETING, Duration.ZERO) { deleteAndLeave(am, keep, counts, beforeTerminate) }
    }

    private suspend fun deleteAndLeave(
        am: AuthManager,
        keep: Boolean,
        counts: SnoozeStatsSnapshot,
        beforeTerminate: suspend () -> Unit,
    ): Result<Unit> {
        // Read before the delete but written only after it, so a failed delete leaves nothing of the account on the device.
        val kept = if (keep) readAccount(am.uid, counts).getOrElse { return Result.failure(it) } else null
        // Only a retry reads this again; this try goes by [kept], whatever clears the held copy meanwhile.
        heldCopy.value = kept
        val deleted = am.deleteAccount()
        if (deleted.isSuccess) {
            withContext(NonCancellable) {
                if (kept != null) keepTodos(kept.todos) else dao.deleteAll()
                heldCopy.value = null
                leaveFirestore(beforeTerminate)
                if (kept != null) keepCounts(kept.counts)
                afterLeaving(true)
            }
        }
        return deleted
    }

    // Firebase ended the sign-in by itself while a failed "keep" delete's copy was held: the account
    // is most likely gone, so the copy moves to the phone.
    private suspend fun keepHeldCopy(am: AuthManager) {
        if (heldCopy.value == null || am.uid != null) return
        // Its write can no longer be answered, so waiting for it would never end.
        moving?.cancelAndJoin()
        val held = heldCopy.getAndUpdate { null } ?: return
        withContext(NonCancellable) {
            keepTodos(held.todos)
            keepCounts(held.counts)
        }
    }

    // Todos still in Room never reached the account, so they stay beside [kept].
    private suspend fun keepTodos(kept: List<Todo>) {
        val keptIds = kept.map { it.id }.toSet()
        val unmoved = dao.getAllSnapshot().filter { !it.deleted && it.id !in keptIds }
        dao.replaceAll(kept + unmoved)
    }

    /** Copy account [uid]'s todos and [counts]; must run while still signed in. When they can't be read, a failed delete's copy stands. */
    private suspend fun readAccount(uid: String?, counts: SnoozeStatsSnapshot): Result<AccountCopy> {
        val leaving = currentFirestoreStore
        if (uid == null || leaving == null) return Result.failure(IllegalStateException("no account todos to keep"))
        val earlier = heldCopy.value
        return try {
            Result.success(accountCopy(earlier, uid, leaving.snapshotWithTombstones(), counts))
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            Log.e(TAG, "reading the account's todos failed", e)
            if (earlier?.uid == uid) Result.success(earlier) else Result.failure(e)
        }
    }

    /** Publish local edits and pending deletes, emptying Room; goes round again for rows added or changed meanwhile. */
    private suspend fun mergeRoomIntoFirestore(uid: String) {
        val fs = firestore ?: return
        val collection = fs.collection("users").document(uid).collection("todos")
        var local = dao.getAllSnapshot()
        while (local.isNotEmpty()) {
            pushRows(fs, collection, local)
            local = dao.getAllSnapshot()
        }
    }

    // One round of the move: write what [planMerge] says of [local], then take those rows out of Room.
    private suspend fun pushRows(fs: FirebaseFirestore, collection: CollectionReference, local: List<Todo>) {
        // Unfiltered, unlike the live listener: the plan needs to see the tombstones. From the server,
        // since a cached copy could miss newer edits.
        val remoteSnap = collection.get(Source.SERVER).await()
        val remoteById = HashMap<String, Todo>(remoteSnap.size())
        for (doc in remoteSnap.documents) {
            Todo.fromStored(doc.id, doc.data ?: emptyMap())?.let { remoteById[doc.id] = it }
        }
        val (toPush, toDropLocalIds) = planMerge(local, remoteById)
        if (toPush.isNotEmpty()) {
            val batch = fs.batch()
            for (t in toPush) {
                batch.set(collection.document(t.id), t.toMap(), SetOptions.merge())
            }
            val commit = batch.commit()
            pushed = Pushed(local, commit)
            commit.await()
            removePushed()
        } else {
            dao.deleteUnchanged(local)
        }
        Log.d(TAG, "Sign-in merge: pushed=${toPush.size} dropped=${toDropLocalIds.size}")
    }

    // Not cancellable: rows left behind would be both in the account and on the phone.
    private suspend fun removePushed() = withContext(NonCancellable) {
        val arrived = pushed?.takeIf { it.commit.isSuccessful }
        if (arrived != null) {
            dao.deleteUnchanged(arrived.rows)
            pushed = null
        }
    }

    companion object {
        private const val TAG = "TodoStoreHolder"
        private val PENDING_WRITES_TIMEOUT = 3.seconds
    }
}
