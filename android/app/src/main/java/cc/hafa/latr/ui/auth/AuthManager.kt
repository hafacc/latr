package cc.hafa.latr.ui.auth

import android.content.Context
import android.util.Log
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.functions.FirebaseFunctions
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.tasks.await

/** Signs in to the account latr shares with inbox (project `hafa-inbox`) with Firebase's Google provider, using an id token for latr's own OAuth client, so Google's screen names latr. */
class AuthManager(
    private val context: Context,
    scope: CoroutineScope,
) {
    private val auth = FirebaseAuth.getInstance()
    private val functions = FirebaseFunctions.getInstance()
    private val credentialManager = CredentialManager.create(context)

    val currentUser: StateFlow<FirebaseUser?> = callbackFlow {
        val listener = FirebaseAuth.AuthStateListener { trySend(it.currentUser) }
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }.stateIn(scope, SharingStarted.Eagerly, auth.currentUser)

    // Straight from auth: [currentUser] lags a sign-out.
    val uid: String?
        get() = auth.currentUser?.uid

    private suspend fun getGoogleIdToken(): String {
        val googleIdOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(false)
            .setServerClientId(LATR_WEB_CLIENT_ID)
            .build()

        val request = GetCredentialRequest.Builder()
            .addCredentialOption(googleIdOption)
            .build()

        val result = try {
            credentialManager.getCredential(context, request)
        } catch (e: NoCredentialException) {
            Log.w(TAG, "no Google account available to sign in with", e)
            throw e
        }
        return GoogleIdTokenCredential.createFrom(result.credential.data).idToken
    }

    suspend fun signInWithGoogle(): Result<FirebaseUser> = runCatching {
        val idToken = getGoogleIdToken()
        auth.signInWithCredential(GoogleAuthProvider.getCredential(idToken, null)).await().user!!
    }.onFailure { Log.e(TAG, "Google sign-in failed", it) }

    suspend fun isAdmin(): Boolean = runCatching {
        auth.currentUser?.getIdToken(false)?.await()?.claims?.get("admin") == true
    }.onFailure { Log.w(TAG, "ID token read failed", it) }.getOrDefault(false)

    fun signOut() {
        auth.signOut()
    }

    /** Delete the whole shared account, inbox's mail data included, through inbox's `deleteAccount`, then sign out. */
    suspend fun deleteAccount(): Result<Unit> = runCatching {
        functions.getHttpsCallable("deleteAccount").withTimeout(DELETE_TIMEOUT_S, TimeUnit.SECONDS).call().await()
        auth.signOut()
    }.onFailure { Log.e(TAG, "Delete account failed", it) }

    companion object {
        private const val TAG = "AuthManager"

        // Longer than the 300 s the server gives itself, so its answer is always heard.
        private const val DELETE_TIMEOUT_S = 330L

        // latr's own OAuth web client (project `hafaio-latr`): the audience of the id token, safelisted in `hafa-inbox`'s Google provider.
        private const val LATR_WEB_CLIENT_ID =
            "598050986641-d588ge18d7un30o2713e0npv6gkgskn1.apps.googleusercontent.com"
    }
}
