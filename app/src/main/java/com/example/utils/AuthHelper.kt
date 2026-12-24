package com.example.utils

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Base64
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.example.BuildConfig
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.security.SecureRandom

object AuthHelper {
    private const val TAG = "AuthHelper"

    private val placeholderClientIds = setOf(
        "",
        "your_web_client_id_here"
    )

    tailrec fun Context?.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }

    fun resolveWebClientId(context: Context): String {
        val buildConfigKey = runCatching { BuildConfig.GOOGLE_WEB_CLIENT_ID.trim() }.getOrDefault("")
        if (buildConfigKey !in placeholderClientIds) {
            return buildConfigKey
        }
        val resId = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
        if (resId != 0) {
            val resKey = context.getString(resId).trim()
            if (resKey.isNotEmpty()) {
                return resKey
            }
        }
        return ""
    }

    private fun generateSecureNonce(): String {
        val bytes = ByteArray(32)
        SecureRandom().nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.NO_WRAP or Base64.URL_SAFE or Base64.NO_PADDING)
    }

    fun signInWithGoogle(
        context: Context,
        scope: CoroutineScope,
        onSignInWithToken: (idToken: String, displayName: String, email: String?) -> Unit,
        onCancelled: () -> Unit,
        onError: (String) -> Unit
    ) {
        val activity = context.findActivity() ?: run {
            onError("Unable to start Google Sign-In without an active screen context.")
            return
        }
        val webClientId = resolveWebClientId(context)
        if (webClientId.isEmpty()) {
            onError("UNCONFIGURED")
            return
        }

        val credentialManager = CredentialManager.create(context)
        val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = webClientId)
            .setNonce(generateSecureNonce())
            .build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(signInOption)
            .build()

        scope.launch {
            try {
                val result = credentialManager.getCredential(activity, request)
                val credential = result.credential
                if (credential is CustomCredential &&
                    credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
                ) {
                    val googleCred = GoogleIdTokenCredential.createFrom(credential.data)
                    val idToken = googleCred.idToken
                    if (idToken.isBlank()) {
                        onError("Google Sign-In returned an empty token.")
                    } else {
                        val safeName = (googleCred.displayName ?: "Google User").trim().take(30)
                        onSignInWithToken(idToken, safeName, googleCred.id)
                    }
                } else {
                    onError("Unexpected credential type received.")
                }
            } catch (e: GetCredentialCancellationException) {
                Log.w(TAG, "Google Sign-In cancelled or dismissed: ${e.message}")
                onCancelled()
            } catch (e: NoCredentialException) {
                Log.w(TAG, "No Google credentials found on device: ${e.message}")
                onError("No Google account found on this device. Please add a Google account in device settings.")
            } catch (e: GoogleIdTokenParsingException) {
                Log.e(TAG, "Invalid Google ID token response", e)
                onError("Invalid Google ID token response.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Google Sign-In failed", e)
                onError(e.localizedMessage ?: "Google Sign-In failed.")
            }
        }
    }

    fun attemptSilentAutoSignIn(
        context: Context,
        scope: CoroutineScope,
        onSignInWithToken: (idToken: String, displayName: String, email: String?) -> Unit,
        onUnavailable: () -> Unit
    ) {
        val activity = context.findActivity() ?: run {
            onUnavailable()
            return
        }
        val webClientId = resolveWebClientId(context)
        if (webClientId.isEmpty()) {
            onUnavailable()
            return
        }

        val credentialManager = CredentialManager.create(context)
        val googleIdOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(true)
            .setServerClientId(webClientId)
            .setAutoSelectEnabled(true)
            .setNonce(generateSecureNonce())
            .build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(googleIdOption)
            .build()

        scope.launch {
            try {
                val result = credentialManager.getCredential(activity, request)
                val credential = result.credential
                if (credential is CustomCredential &&
                    credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
                ) {
                    val googleCred = GoogleIdTokenCredential.createFrom(credential.data)
                    val idToken = googleCred.idToken
                    if (idToken.isNotBlank()) {
                        val safeName = (googleCred.displayName ?: "Google User").trim().take(30)
                        onSignInWithToken(idToken, safeName, googleCred.id)
                    } else {
                        onUnavailable()
                    }
                } else {
                    onUnavailable()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                onUnavailable()
            }
        }
    }

    suspend fun clearCredentialsAndSignOut(context: Context, auth: FirebaseAuth?) {
        withContext(NonCancellable) {
            try {
                kotlinx.coroutines.withTimeoutOrNull(3_000L) {
                    CredentialManager.create(context.applicationContext)
                        .clearCredentialState(ClearCredentialStateRequest())
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to clear credential state: ${e.message}")
            } finally {
                runCatching { auth?.signOut() }
            }
        }
    }

    suspend fun signInFirebaseWithGoogleToken(auth: FirebaseAuth, idToken: String) {
        val credential = GoogleAuthProvider.getCredential(idToken, null)
        auth.signInWithCredential(credential).await()
    }
}
