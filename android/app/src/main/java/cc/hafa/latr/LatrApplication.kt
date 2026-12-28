package cc.hafa.latr

import android.app.Application
import android.util.Log
import cc.hafa.latr.data.SnoozeStatsStore
import cc.hafa.latr.data.TodoDatabase
import cc.hafa.latr.data.TodoStoreHolder
import cc.hafa.latr.data.UserPreferences
import cc.hafa.latr.notify.Devices
import cc.hafa.latr.notify.Notifier
import cc.hafa.latr.notify.SnoozeAlarm
import cc.hafa.latr.ui.auth.AuthManager
import cc.hafa.latr.util.networkGained
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class LatrApplication : Application() {
    private val applicationScope = CoroutineScope(SupervisorJob())

    val database: TodoDatabase by lazy { TodoDatabase.getDatabase(this) }
    val todoDao by lazy { database.todoDao() }
    val snoozeStatsDao by lazy { database.snoozeStatsDao() }
    val userPreferences by lazy { UserPreferences(this) }

    val authManager: AuthManager? by lazy {
        // Firebase starts itself only when the build had a google-services.json.
        if (FirebaseApp.getApps(this).isEmpty()) {
            Log.w(TAG, "Firebase not configured; auth disabled")
            return@lazy null
        }
        AuthManager(this, applicationScope)
    }

    /** This phone's push token in the account, for snooze reminders; null without Firebase. */
    val devices: Devices? by lazy { authManager?.let { Devices(this) } }

    val storeHolder: TodoStoreHolder by lazy {
        TodoStoreHolder(
            todoDao,
            userPreferences,
            authManager,
            applicationScope,
            networkGained = networkGained(this),
            beforeSignOut = ::forgetDevice,
            onSignOutHeld = ::registerDevice,
            keepCounts = { snoozeStatsStore.keepCounts(it) },
            afterLeaving = ::resetReminders,
        )
    }

    private val pendingOpen = MutableStateFlow<String?>(null)

    /** The todo a tapped reminder asks to show, until the list has shown it. */
    val openTodoRequest: StateFlow<String?> = pendingOpen

    val snoozeStatsStore: SnoozeStatsStore by lazy {
        SnoozeStatsStore(snoozeStatsDao, userPreferences, authManager, applicationScope)
    }

    override fun onCreate() {
        super.onCreate()
        // Subscribe to auth changes from launch, not only once the UI first reads these.
        storeHolder
        snoozeStatsStore
        applicationScope.launch(Dispatchers.IO) { deleteOldProjectCache() }
        watchSignIn()
    }

    // Each account signed in to (at launch too) gets this phone's push token; a sign-out cut short is finished first.
    private fun watchSignIn() {
        val auth = authManager ?: return
        applicationScope.launch {
            auth.currentUser.map { it?.uid }.distinctUntilChanged().collect { uid ->
                if (uid != null) registerDevice(uid) else finishForgetting()
            }
        }
    }

    private fun registerDevice(uid: String) {
        val phone = devices ?: return
        applicationScope.launch {
            try {
                phone.register(uid)
                // The phone's snooze wait is kept under its token, known only now.
                SnoozeAlarm.check(this@LatrApplication)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.w(TAG, "device registration failed", error)
            }
        }
    }

    private fun finishForgetting() {
        val phone = devices ?: return
        applicationScope.launch {
            try {
                phone.finishForget(null)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.w(TAG, "giving up the push token failed", error)
            }
        }
    }

    /** Save a token FCM just issued for this phone. */
    fun tokenIssued(token: String) {
        val phone = devices ?: return
        applicationScope.launch {
            try {
                val uid = authManager?.uid
                phone.tokenIssued(uid, token)
                if (uid != null) SnoozeAlarm.check(this@LatrApplication)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.w(TAG, "device registration failed", error)
            }
        }
    }

    // Before a sign-out, while the rules still allow it: take this phone out of the account.
    private suspend fun forgetDevice(uid: String) {
        val phone = devices ?: return
        try {
            withTimeoutOrNull(FORGET_WAIT_MS) { phone.forget(uid) }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.w(TAG, "removing this phone from the account failed", error)
        }
    }

    // Once signed out: the account's reminders go, and the phone's own todos get theirs.
    private suspend fun resetReminders(accountDeleted: Boolean) {
        if (accountDeleted) devices?.release()
        SnoozeAlarm.clear(this)
        Notifier.cancelAll(this)
        SnoozeAlarm.checkSoon(this)
    }

    /** Show todo [todoId] once the list is ready, as a tapped reminder asks. */
    fun openTodo(todoId: String) {
        pendingOpen.value = todoId
    }

    /** Mark the open request for [todoId] as handled. */
    fun todoOpened(todoId: String) {
        pendingOpen.compareAndSet(todoId, null)
    }

    /** Deletes the Firestore cache builds on latr's old Firebase project left, so nothing of that project stays on the phone. */
    private fun deleteOldProjectCache() {
        if (getDatabasePath(OLD_PROJECT_CACHE).exists()) deleteDatabase(OLD_PROJECT_CACHE)
    }

    companion object {
        private const val TAG = "LatrApplication"
        private const val FORGET_WAIT_MS = 10_000L
        private const val OLD_PROJECT_CACHE = "firestore.%5BDEFAULT%5D.hafaio-latr.%28default%29"
    }
}
