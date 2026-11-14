package cc.hafa.latr

import android.app.Application
import android.util.Log
import cc.hafa.latr.data.SnoozeStatsStore
import cc.hafa.latr.data.TodoDatabase
import cc.hafa.latr.data.TodoStoreHolder
import cc.hafa.latr.data.UserPreferences
import cc.hafa.latr.ui.auth.AuthManager
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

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

    val storeHolder: TodoStoreHolder by lazy {
        TodoStoreHolder(todoDao, userPreferences, authManager, applicationScope)
    }

    val snoozeStatsStore: SnoozeStatsStore by lazy {
        SnoozeStatsStore(snoozeStatsDao, userPreferences, authManager, applicationScope)
    }

    override fun onCreate() {
        super.onCreate()
        // Subscribe to auth changes from launch, not only once the UI first reads these.
        storeHolder
        snoozeStatsStore
        applicationScope.launch(Dispatchers.IO) { deleteOldProjectCache() }
    }

    /** Deletes the Firestore cache builds on latr's old Firebase project left, so nothing of that project stays on the phone. */
    private fun deleteOldProjectCache() {
        if (getDatabasePath(OLD_PROJECT_CACHE).exists()) deleteDatabase(OLD_PROJECT_CACHE)
    }

    companion object {
        private const val TAG = "LatrApplication"
        private const val OLD_PROJECT_CACHE = "firestore.%5BDEFAULT%5D.hafaio-latr.%28default%29"
    }
}
