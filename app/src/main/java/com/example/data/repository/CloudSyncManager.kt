package com.example.data.repository

import android.content.Context
import android.util.Log
import com.example.utils.AuthHelper
import com.example.utils.FirebaseInitHelper
import com.example.utils.SecurityUtils
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject

enum class FirestoreOpType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write")
}

class CloudSyncManager(private val context: Context) {

    private val auth: FirebaseAuth? by lazy {
        try {
            if (FirebaseInitHelper.ensureInitialized(context)) {
                FirebaseAuth.getInstance()
            } else {
                null
            }
        } catch (e: Throwable) {
            Log.e(TAG, "FirebaseAuth initialization failed", e)
            null
        }
    }

    private val firestore: FirebaseFirestore? by lazy {
        try {
            if (FirebaseInitHelper.ensureInitialized(context)) {
                val dbIdRes = context.resources.getIdentifier(
                    "firestore_database_id",
                    "string",
                    context.packageName
                )
                if (dbIdRes != 0) {
                    val customDbId = context.getString(dbIdRes).trim()
                    if (customDbId.isNotEmpty()) {
                        FirebaseFirestore.getInstance(customDbId)
                    } else {
                        FirebaseFirestore.getInstance()
                    }
                } else {
                    // Connects to the user's existing (default) Firestore database in expense-tracker-mobile-a-2e34e
                    FirebaseFirestore.getInstance()
                }
            } else {
                null
            }
        } catch (e: Throwable) {
            Log.e(TAG, "FirebaseFirestore initialization failed", e)
            null
        }
    }

    private val _currentUserUid = MutableStateFlow<String?>(null)
    val currentUserUid: StateFlow<String?> = _currentUserUid

    private val _currentUserEmail = MutableStateFlow<String?>(null)
    val currentUserEmail: StateFlow<String?> = _currentUserEmail

    private val _isLoggedIn = MutableStateFlow(false)
    val isLoggedIn: StateFlow<Boolean> = _isLoggedIn

    private val _syncStatus = MutableStateFlow("Not logged in")
    val syncStatus: StateFlow<String> = _syncStatus

    private val _lastSyncTime = MutableStateFlow<Long?>(null)
    val lastSyncTime: StateFlow<Long?> = _lastSyncTime

    init {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val localAuth = auth
                if (localAuth != null) {
                    localAuth.addAuthStateListener { firebaseAuth ->
                        val user = firebaseAuth.currentUser
                        _currentUserUid.value = user?.uid
                        _isLoggedIn.value = user != null
                        _currentUserEmail.value = user?.email
                        if (user != null) {
                            _syncStatus.value = "Ready to Sync"
                            loadLastSyncMetadata(user.uid)
                        } else {
                            _syncStatus.value = "Not logged in"
                            _lastSyncTime.value = null
                        }
                    }
                } else {
                    _syncStatus.value = "Cloud backup disabled (Firebase not configured)"
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error setting up AuthStateListener", e)
                _syncStatus.value = "Cloud backup disabled (Firebase config error)"
            }
        }
    }

    fun currentAuthenticatedUid(): String? =
        _currentUserUid.value ?: runCatching { auth?.currentUser?.uid }.getOrNull()

    private fun requireUserId(localAuth: FirebaseAuth): String {
        val uid = localAuth.currentUser?.uid
        require(!uid.isNullOrBlank()) { "User must be signed in before accessing cloud data." }
        return uid
    }

    private fun loadLastSyncMetadata(uid: String) {
        if (uid.isBlank()) return
        try {
            val localFirestore = firestore ?: return
            val path = "csc_users/$uid"
            localFirestore.collection("csc_users").document(uid).get()
                .addOnSuccessListener { document ->
                    if (document != null && document.exists()) {
                        val lastUpdated = document.getLong("lastUpdated")
                        _lastSyncTime.value = lastUpdated
                        if (lastUpdated != null) {
                            _syncStatus.value = "Cloud backup found"
                        }
                    }
                }
                .addOnFailureListener { e ->
                    handleFirestoreError(e, FirestoreOpType.GET, path)
                }
        } catch (e: Exception) {
            Log.e(TAG, "Error loading metadata", e)
        }
    }

    suspend fun signInWithGoogle(idToken: String): Result<Unit> {
        val localAuth = auth ?: return Result.failure(IllegalStateException("Firebase Auth not initialized"))
        return try {
            AuthHelper.signInFirebaseWithGoogleToken(localAuth, idToken)
            val user = localAuth.currentUser
            _currentUserUid.value = user?.uid
            _currentUserEmail.value = user?.email
            _isLoggedIn.value = user != null
            if (user != null) {
                _syncStatus.value = "Ready to Sync"
                loadLastSyncMetadata(user.uid)
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun signOut() {
        AuthHelper.clearCredentialsAndSignOut(context, auth)
        _currentUserUid.value = null
        _currentUserEmail.value = null
        _isLoggedIn.value = false
        _lastSyncTime.value = null
        _syncStatus.value = "Not logged in"
    }

    suspend fun backupToCloud(jsonContent: String): Result<Unit> {
        val localAuth = auth ?: return Result.failure(IllegalStateException("Firebase Auth not initialized"))
        val localFirestore = firestore ?: return Result.failure(IllegalStateException("Firestore not initialized"))

        val uid = try {
            requireUserId(localAuth)
        } catch (e: Exception) {
            return Result.failure(e)
        }

        val payloadBytes = jsonContent.toByteArray(Charsets.UTF_8).size
        if (payloadBytes > SecurityUtils.MAX_CLOUD_BACKUP_BYTES) {
            val msg = "Backup exceeds 900 KB limit for cloud storage"
            _syncStatus.value = msg
            return Result.failure(IllegalArgumentException(msg))
        }

        val docPath = "csc_users/$uid"
        _syncStatus.value = "Backing up to remote cloud..."
        return try {
            val now = System.currentTimeMillis()
            val email = localAuth.currentUser?.email.orEmpty().take(254)
            val data = hashMapOf<String, Any>(
                "email" to email,
                "backupJson" to jsonContent,
                "lastUpdated" to now,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            localFirestore.collection("csc_users").document(uid).set(data).await()
            _lastSyncTime.value = now
            _syncStatus.value = "Backup successful!"
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, FirestoreOpType.WRITE, docPath)
            _syncStatus.value = "Backup failed: ${e.localizedMessage ?: "Permission or network error"}"
            Result.failure(e)
        }
    }

    suspend fun restoreFromCloud(): Result<String> {
        val localAuth = auth ?: return Result.failure(IllegalStateException("Firebase Auth not initialized"))
        val localFirestore = firestore ?: return Result.failure(IllegalStateException("Firestore not initialized"))

        val uid = try {
            requireUserId(localAuth)
        } catch (e: Exception) {
            return Result.failure(e)
        }

        val docPath = "csc_users/$uid"
        _syncStatus.value = "Restoring from cloud..."
        return try {
            val doc = localFirestore.collection("csc_users").document(uid).get().await()
            if (doc != null && doc.exists()) {
                val json = doc.getString("backupJson")
                if (!json.isNullOrBlank()) {
                    _syncStatus.value = "Restore successful!"
                    Result.success(json)
                } else {
                    _syncStatus.value = "No backup found in cloud!"
                    Result.failure(IllegalStateException("Cloud backup is empty"))
                }
            } else {
                _syncStatus.value = "No cloud backup found"
                Result.failure(IllegalStateException("No backup exists for this account"))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, FirestoreOpType.GET, docPath)
            _syncStatus.value = "Restore failed: ${e.localizedMessage ?: "Permission or network error"}"
            Result.failure(e)
        }
    }

    private fun handleFirestoreError(
        exception: Throwable,
        operationType: FirestoreOpType,
        path: String?
    ): String {
        val causes = generateSequence(exception) { it.cause }
        val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
            ?: causes.firstOrNull { it !is CancellationException }
            ?: exception

        val currentUser = auth?.currentUser
        val providerInfoList = currentUser?.providerData?.map { provider ->
            JSONObject().apply {
                put("providerId", provider.providerId)
            }
        } ?: emptyList()

        val authInfoJson = JSONObject().apply {
            put("userId", currentUser?.uid)
            put("emailVerified", currentUser?.isEmailVerified)
            put("providerInfo", JSONArray(providerInfoList))
        }

        val errorInfoJson = JSONObject().apply {
            put("error", rootError.message ?: rootError.toString())
            put("operationType", operationType.value)
            put("path", path)
            put("authInfo", authInfoJson)
        }

        val jsonString = errorInfoJson.toString()
        Log.e("FirestoreError", "Firestore Error: $jsonString")
        return jsonString
    }

    companion object {
        private const val TAG = "CloudSyncManager"
    }
}
