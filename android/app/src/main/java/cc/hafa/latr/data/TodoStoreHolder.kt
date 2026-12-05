package cc.hafa.latr.data

import android.util.Log
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import cc.hafa.latr.ui.auth.AuthManager
import cc.hafa.latr.util.SnoozeStatsSnapshot
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

enum class SignOutResult { DONE, PENDING }

/** Owns the live [TodoStore]; swaps it at the auth boundary. Room holds todos only while signed out: [signIn] moves them into the account, and [signOut]/[deleteAccount] clear Firestore's on-device cache. */
class TodoStoreHolder(
    private val dao: TodoDao,
    private val userPreferences: UserPreferences,
    private val authManager: AuthManager?,
    private val scope: CoroutineScope,
    // Runs before signing out of account [uid], while its rules still allow writes.
    private val beforeSignOut: suspend (uid: String) -> Unit = {},
    // Puts back what [beforeSignOut] undid, when unsent writes then hold the sign-out back.
    private val onSignOutHeld: (uid: String) -> Unit = {},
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
    @Volatile
    private var accountCopy: AccountCopy? = null

    init {
        if (!userPreferences.localTodosMoved) {
            val signedIn = authManager?.currentUser?.value != null
            scope.launch {
                // Builds before sign-in moved todos left a stale copy in Room.
                if (signedIn) dao.deleteAll()
                userPreferences.localTodosMoved = true
            }
        }
        if (authManager != null && firestore != null) {
            scope.launch {
                authManager.currentUser.collect { user ->
                    val newUid = user?.uid
                    if (accountCopy?.uid != newUid) accountCopy = null
                    if (newUid != attachedUid) {
                        if (newUid != null) swapToFirestore(newUid)
                        else swapToRoom()
                    }
                }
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
    }

    /** Sign in via Google, then move this device's todos into the account. A failed move leaves them in Room for the next sign-in. */
    suspend fun signIn(): Result<Unit> {
        val am = authManager ?: return Result.success(Unit)
        val user = am.signInWithGoogle().getOrElse { cause ->
            // A dismissed prompt is a no-op success; any real failure surfaces.
            return if (cause is GetCredentialCancellationException) Result.success(Unit)
            else Result.failure(cause)
        }
        return runCatching { mergeRoomIntoFirestore(user.uid) }
            .onFailure { Log.e(TAG, "sign-in merge failed", it) }
            .map { }
    }

    /** [SignOutResult.PENDING] means still signed in: some writes haven't reached the account, and [force] wasn't set. [beforeTerminate] detaches other Firestore listeners. */
    suspend fun signOut(force: Boolean = false, beforeTerminate: suspend () -> Unit = {}): SignOutResult {
        val am = authManager ?: return SignOutResult.DONE
        return if (!force && !pendingWritesSent()) {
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
                    accountCopy = null
                    am.signOut()
                    leaveFirestore(beforeTerminate)
                    afterLeaving(false)
                    SignOutResult.DONE
                }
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
     * account (inbox's mail data too) and sign out. [keepCounts] saves the counts here once the account
     * is left. [beforeTerminate] as in [signOut].
     */
    suspend fun deleteAccount(
        keep: Boolean,
        counts: SnoozeStatsSnapshot,
        keepCounts: suspend (SnoozeStatsSnapshot) -> Unit,
        beforeTerminate: suspend () -> Unit = {},
    ): Result<Unit> {
        val am = authManager ?: return Result.success(Unit)
        // Read before the delete but written only after it, so a failed delete leaves nothing of the account on the device.
        val kept = if (keep) readAccount(am.uid, counts).getOrElse { return Result.failure(it) } else null
        accountCopy = kept
        val deleted = am.deleteAccount()
        if (deleted.isSuccess) {
            withContext(NonCancellable) {
                accountCopy = null
                if (kept != null) dao.replaceAll(kept.todos) else dao.deleteAll()
                leaveFirestore(beforeTerminate)
                if (kept != null) keepCounts(kept.counts)
                afterLeaving(true)
            }
        }
        return deleted
    }

    /** Copy account [uid]'s todos and [counts]; must run while still signed in. When they can't be read, a failed delete's copy stands. */
    private suspend fun readAccount(uid: String?, counts: SnoozeStatsSnapshot): Result<AccountCopy> {
        val leaving = currentFirestoreStore
        if (uid == null || leaving == null) return Result.failure(IllegalStateException("no account todos to keep"))
        val earlier = accountCopy
        return try {
            Result.success(accountCopy(earlier, uid, leaving.snapshotWithTombstones(), counts))
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            Log.e(TAG, "reading the account's todos failed", e)
            if (earlier?.uid == uid) Result.success(earlier) else Result.failure(e)
        }
    }

    /** Publish local edits and pending deletes (see [planMerge]), then empty Room. */
    private suspend fun mergeRoomIntoFirestore(uid: String) {
        val fs = firestore ?: return
        val collection = fs.collection("users").document(uid).collection("todos")
        val local = dao.getAllSnapshot()
        // Unfiltered, unlike the live listener: the plan needs to see the tombstones.
        val remoteSnap = collection.get().await()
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
            batch.commit().await()
        }
        dao.deleteAll()
        Log.d(TAG, "Sign-in merge: pushed=${toPush.size} dropped=${toDropLocalIds.size}")
    }

    companion object {
        private const val TAG = "TodoStoreHolder"
        private val PENDING_WRITES_TIMEOUT = 3.seconds
    }
}
