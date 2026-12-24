package com.example.data.repository

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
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
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.atomic.AtomicLong

enum class FirestoreOpType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write")
}

/**
 * Snapshot of the signed-in cloud account and monotonic session epoch used to
 * prevent stale network callbacks or account-switch races from crossing scopes.
 */
data class AccountSession(
    val uid: String,
    val scopeKey: String,
    val epoch: Long
)

/**
 * Returned when a cloud sync operation is cancelled or discarded because the
 * active Firebase user changed before or during the operation.
 */
class StaleAccountSessionException(message: String) : IllegalStateException(message)

/**
 * Returned immediately when the device has no active internet connection,
 * preventing Firestore offline persistence writes from suspending indefinitely.
 */
class NoInternetException(message: String) : IOException(message)

/**
 * Returned when a cloud sync call exceeds its timeout on a slow, captive-portal,
 * or unreachable network.
 */
class CloudBackupTimeoutException(message: String) : IOException(message)

internal sealed class CloudDownloadOutcome {
    data class Success(val json: String) : CloudDownloadOutcome()
    data object DocumentMissing : CloudDownloadOutcome()
    data object EmptyBackup : CloudDownloadOutcome()
}

internal interface CloudSyncGateway {
    val isConfigured: Boolean
    fun unavailableMessage(): String
    fun hasInternetConnection(): Boolean
    fun currentUid(): String?
    fun currentEmail(): String?
    fun startAuthListener(
        onAuthChanged: (uid: String?, email: String?) -> Unit,
        onConfigError: (String) -> Unit
    )
    fun fetchLastUpdated(
        uid: String,
        onSuccess: (Long?) -> Unit,
        onFailure: (Throwable) -> Unit
    )
    suspend fun signInWithGoogle(idToken: String): Pair<String?, String?>
    suspend fun signOut()
    suspend fun uploadBackup(
        uid: String,
        email: String,
        jsonContent: String,
        timestampMillis: Long
    )
    suspend fun downloadBackup(uid: String): CloudDownloadOutcome
    fun logFirestoreError(exception: Throwable, operationType: FirestoreOpType, path: String?)
}

private class DefaultFirebaseCloudSyncGateway(
    private val context: Context
) : CloudSyncGateway {

    private val initScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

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
                // Target the Firebase project's Standard (default) Firestore database
                FirebaseFirestore.getInstance()
            } else {
                null
            }
        } catch (e: Throwable) {
            Log.e(TAG, "FirebaseFirestore initialization failed", e)
            null
        }
    }

    override val isConfigured: Boolean
        get() = auth != null && firestore != null

    override fun unavailableMessage(): String =
        if (auth == null) "Firebase Auth not initialized" else "Firestore not initialized"

    override fun hasInternetConnection(): Boolean {
        return try {
            val connectivityManager = context.getSystemService(ConnectivityManager::class.java)
                ?: return true
            val network = connectivityManager.activeNetwork ?: return false
            val capabilities = connectivityManager.getNetworkCapabilities(network) ?: return false
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (e: Exception) {
            Log.w(TAG, "Unable to query connectivity; relying on sync timeout", e)
            true
        }
    }

    override fun currentUid(): String? = runCatching { auth?.currentUser?.uid }.getOrNull()

    override fun currentEmail(): String? = runCatching { auth?.currentUser?.email }.getOrNull()

    override fun startAuthListener(
        onAuthChanged: (uid: String?, email: String?) -> Unit,
        onConfigError: (String) -> Unit
    ) {
        initScope.launch {
            try {
                val localAuth = auth
                if (localAuth != null) {
                    localAuth.addAuthStateListener { firebaseAuth ->
                        val user = firebaseAuth.currentUser
                        onAuthChanged(user?.uid, user?.email)
                    }
                } else {
                    onConfigError("Cloud backup disabled (Firebase not configured)")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error setting up AuthStateListener", e)
                onConfigError("Cloud backup disabled (Firebase config error)")
            }
        }
    }

    override fun fetchLastUpdated(
        uid: String,
        onSuccess: (Long?) -> Unit,
        onFailure: (Throwable) -> Unit
    ) {
        val localFirestore = firestore ?: return
        localFirestore.collection(USERS_COLLECTION).document(uid).get()
            .addOnSuccessListener { document ->
                if (document != null && document.exists()) {
                    onSuccess(document.getLong("lastUpdated"))
                } else {
                    onSuccess(null)
                }
            }
            .addOnFailureListener { error ->
                onFailure(error)
            }
    }

    override suspend fun signInWithGoogle(idToken: String): Pair<String?, String?> {
        val localAuth = auth ?: throw IllegalStateException("Firebase Auth not initialized")
        AuthHelper.signInFirebaseWithGoogleToken(localAuth, idToken)
        val user = localAuth.currentUser
        return user?.uid to user?.email
    }

    override suspend fun signOut() {
        AuthHelper.clearCredentialsAndSignOut(context, auth)
    }

    override suspend fun uploadBackup(
        uid: String,
        email: String,
        jsonContent: String,
        timestampMillis: Long
    ) {
        val localFirestore = firestore ?: throw IllegalStateException("Firestore not initialized")
        val data = hashMapOf<String, Any>(
            "email" to email.take(254),
            "backupJson" to jsonContent,
            "lastUpdated" to timestampMillis,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        localFirestore.collection(USERS_COLLECTION).document(uid).set(data).await()
    }

    override suspend fun downloadBackup(uid: String): CloudDownloadOutcome {
        val localFirestore = firestore ?: throw IllegalStateException("Firestore not initialized")
        val doc = localFirestore.collection(USERS_COLLECTION).document(uid).get().await()
        return if (doc != null && doc.exists()) {
            val json = doc.getString("backupJson")
            if (!json.isNullOrBlank()) {
                CloudDownloadOutcome.Success(json)
            } else {
                CloudDownloadOutcome.EmptyBackup
            }
        } else {
            CloudDownloadOutcome.DocumentMissing
        }
    }

    override fun logFirestoreError(
        exception: Throwable,
        operationType: FirestoreOpType,
        path: String?
    ) {
        val causes = generateSequence(exception) { it.cause }
        val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
            ?: causes.firstOrNull { it !is CancellationException }
            ?: exception

        val currentUser = runCatching { auth?.currentUser }.getOrNull()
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

        Log.e("FirestoreError", "Firestore Error: $errorInfoJson")
    }

    companion object {
        private const val TAG = "CloudSyncGateway"
        private const val USERS_COLLECTION = "csc_users"
    }
}

class CloudSyncManager internal constructor(
    private val gateway: CloudSyncGateway
) {
    constructor(context: Context) : this(DefaultFirebaseCloudSyncGateway(context.applicationContext))

    private val sessionLock = Any()
    private val sessionEpoch = AtomicLong(0L)
    private var isSigningOut = false
    private var lastMetadataEpoch: Long = -1L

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

    val currentSessionEpoch: Long
        get() = sessionEpoch.get()

    init {
        gateway.startAuthListener(
            onAuthChanged = { uid, email ->
                applyAuthState(uid = uid, email = email, forceMetadataRefresh = false)
            },
            onConfigError = { message ->
                _syncStatus.value = message
            }
        )
    }

    private fun applyAuthState(
        uid: String?,
        email: String?,
        forceMetadataRefresh: Boolean
    ): AccountSession? {
        val metadataTarget: Pair<String, Long>?
        val session: AccountSession?
        synchronized(sessionLock) {
            val previousUid = _currentUserUid.value
            val normalizedUid = uid?.takeIf { it.isNotBlank() }
            val uidChanged = normalizedUid != previousUid
            if (uidChanged) {
                sessionEpoch.incrementAndGet()
            }
            val currentEpoch = sessionEpoch.get()
            _currentUserUid.value = normalizedUid
            _currentUserEmail.value = if (normalizedUid != null) email else null
            _isLoggedIn.value = normalizedUid != null

            if (normalizedUid != null) {
                if (uidChanged || forceMetadataRefresh) {
                    _lastSyncTime.value = null
                    _syncStatus.value = "Ready to Sync"
                    lastMetadataEpoch = currentEpoch
                    metadataTarget = normalizedUid to currentEpoch
                } else {
                    if (lastMetadataEpoch != currentEpoch) {
                        lastMetadataEpoch = currentEpoch
                        metadataTarget = normalizedUid to currentEpoch
                    } else {
                        metadataTarget = null
                    }
                }
                if (_currentUserEmail.value.isNullOrBlank() && !email.isNullOrBlank()) {
                    _currentUserEmail.value = email
                }
                session = AccountSession(
                    uid = normalizedUid,
                    scopeKey = SecurityUtils.scopeIdForUser(normalizedUid),
                    epoch = currentEpoch
                )
            } else {
                _syncStatus.value = "Not logged in"
                _lastSyncTime.value = null
                lastMetadataEpoch = -1L
                metadataTarget = null
                session = null
            }
        }

        if (metadataTarget != null) {
            loadLastSyncMetadata(metadataTarget.first, metadataTarget.second)
        }
        return session
    }

    private fun isEpochAndUidCurrent(expectedUid: String, expectedEpoch: Long): Boolean {
        synchronized(sessionLock) {
            if (expectedUid.isBlank()) return false
            if (sessionEpoch.get() != expectedEpoch) return false
            val liveUid = currentAuthenticatedUid()
            return liveUid == expectedUid
        }
    }

    fun currentAuthenticatedUid(): String? =
        if (gateway.isConfigured) gateway.currentUid() else _currentUserUid.value

    fun captureActiveSession(): AccountSession? {
        val metadataTarget: Pair<String, Long>?
        val session: AccountSession?
        synchronized(sessionLock) {
            if (isSigningOut) return null
            val uid = currentAuthenticatedUid()?.takeIf { it.isNotBlank() } ?: return null
            if (gateway.isConfigured && _currentUserUid.value == null) {
                // Hydrate live authenticated UID so a delayed initial auth-state callback
                // for the same account does not bump sessionEpoch during an in-flight sync.
                _currentUserUid.value = uid
                _currentUserEmail.value = gateway.currentEmail()
                _isLoggedIn.value = true
                _syncStatus.value = "Ready to Sync"
            }
            val currentEpoch = sessionEpoch.get()
            metadataTarget = if (gateway.isConfigured && lastMetadataEpoch != currentEpoch) {
                lastMetadataEpoch = currentEpoch
                uid to currentEpoch
            } else {
                null
            }
            session = AccountSession(
                uid = uid,
                scopeKey = SecurityUtils.scopeIdForUser(uid),
                epoch = currentEpoch
            )
        }
        if (metadataTarget != null) {
            loadLastSyncMetadata(metadataTarget.first, metadataTarget.second)
        }
        return session
    }

    fun isSessionActive(session: AccountSession): Boolean =
        isEpochAndUidCurrent(session.uid, session.epoch)

    private fun loadLastSyncMetadata(uid: String, requestEpoch: Long) {
        if (!isEpochAndUidCurrent(uid, requestEpoch)) return
        try {
            val path = "csc_users/$uid"
            gateway.fetchLastUpdated(
                uid = uid,
                onSuccess = { lastUpdated ->
                    synchronized(sessionLock) {
                        if (!isEpochAndUidCurrent(uid, requestEpoch)) return@synchronized
                        if (lastUpdated != null) {
                            _lastSyncTime.value = lastUpdated
                            _syncStatus.value = "Cloud backup found"
                        }
                    }
                },
                onFailure = { error ->
                    if (!isEpochAndUidCurrent(uid, requestEpoch)) return@fetchLastUpdated
                    gateway.logFirestoreError(error, FirestoreOpType.GET, path)
                }
            )
        } catch (e: Exception) {
            Log.e(TAG, "Error loading metadata", e)
        }
    }

    suspend fun signInWithGoogle(idToken: String): Result<Unit> {
        if (!gateway.isConfigured) {
            return Result.failure(IllegalStateException(gateway.unavailableMessage()))
        }
        return try {
            val (uid, email) = gateway.signInWithGoogle(idToken)
            applyAuthState(uid = uid, email = email, forceMetadataRefresh = true)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun signOut() {
        // Bump epoch before clearing credentials so any in-flight sync work stops immediately.
        synchronized(sessionLock) {
            isSigningOut = true
            sessionEpoch.incrementAndGet()
            lastMetadataEpoch = -1L
            _currentUserUid.value = null
            _currentUserEmail.value = null
            _isLoggedIn.value = false
            _lastSyncTime.value = null
            _syncStatus.value = "Not logged in"
        }
        try {
            gateway.signOut()
        } finally {
            synchronized(sessionLock) {
                isSigningOut = false
                sessionEpoch.incrementAndGet()
                lastMetadataEpoch = -1L
                _currentUserUid.value = null
                _currentUserEmail.value = null
                _isLoggedIn.value = false
                _lastSyncTime.value = null
                _syncStatus.value = "Not logged in"
            }
        }
    }

    suspend fun backupToCloud(
        jsonContent: String,
        expectedUid: String,
        expectedEpoch: Long? = null
    ): Result<Unit> {
        if (!gateway.isConfigured) {
            return Result.failure(IllegalStateException(gateway.unavailableMessage()))
        }
        if (expectedUid.isBlank()) {
            return Result.failure(IllegalStateException("User must be signed in before backing up."))
        }

        val effectiveEpoch = synchronized(sessionLock) {
            val currentEpoch = sessionEpoch.get()
            if (expectedEpoch != null && expectedEpoch != currentEpoch) {
                return Result.failure(
                    StaleAccountSessionException("Active account changed before cloud backup started.")
                )
            }
            if (currentAuthenticatedUid() != expectedUid) {
                return Result.failure(
                    StaleAccountSessionException("Signed-in account does not match the backup account.")
                )
            }
            currentEpoch
        }

        val payloadBytes = jsonContent.toByteArray(Charsets.UTF_8).size
        if (payloadBytes > SecurityUtils.MAX_CLOUD_BACKUP_BYTES) {
            val msg = "Backup exceeds 900 KB limit for cloud storage"
            synchronized(sessionLock) {
                if (isEpochAndUidCurrent(expectedUid, effectiveEpoch)) {
                    _syncStatus.value = msg
                }
            }
            return Result.failure(IllegalArgumentException(msg))
        }

        val docPath = "csc_users/$expectedUid"
        if (!gateway.hasInternetConnection()) {
            val msg = "No internet connection. Your data is safely saved on this device, but cloud backup could not be completed."
            synchronized(sessionLock) {
                if (isEpochAndUidCurrent(expectedUid, effectiveEpoch)) {
                    _syncStatus.value = "Offline — saved locally"
                }
            }
            return Result.failure(NoInternetException(msg))
        }

        synchronized(sessionLock) {
            if (!isEpochAndUidCurrent(expectedUid, effectiveEpoch)) {
                return Result.failure(
                    StaleAccountSessionException("Active account changed before cloud backup started.")
                )
            }
            _syncStatus.value = "Backing up to remote cloud..."
        }

        return try {
            val now = System.currentTimeMillis()
            val email = gateway.currentEmail().orEmpty().take(254)
            if (!isEpochAndUidCurrent(expectedUid, effectiveEpoch)) {
                return Result.failure(
                    StaleAccountSessionException("Active account changed before cloud upload.")
                )
            }
            withTimeout(backupTimeoutMillis) {
                gateway.uploadBackup(
                    uid = expectedUid,
                    email = email,
                    jsonContent = jsonContent,
                    timestampMillis = now
                )
            }
            synchronized(sessionLock) {
                if (!isEpochAndUidCurrent(expectedUid, effectiveEpoch)) {
                    return Result.failure(
                        StaleAccountSessionException("Active account changed during cloud backup.")
                    )
                }
                _lastSyncTime.value = now
                _syncStatus.value = "Backup successful!"
            }
            Result.success(Unit)
        } catch (e: TimeoutCancellationException) {
            val msg = "Cloud backup timed out (slow or unavailable internet). Your data is safely saved on this device."
            if (isEpochAndUidCurrent(expectedUid, effectiveEpoch)) {
                _syncStatus.value = "Backup timed out — saved locally"
            }
            Result.failure(CloudBackupTimeoutException(msg))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (isEpochAndUidCurrent(expectedUid, effectiveEpoch)) {
                gateway.logFirestoreError(e, FirestoreOpType.WRITE, docPath)
                _syncStatus.value = "Backup failed: ${e.localizedMessage ?: "Permission or network error"}"
            }
            Result.failure(e)
        }
    }

    suspend fun restoreFromCloud(
        expectedUid: String,
        expectedEpoch: Long? = null
    ): Result<String> {
        if (!gateway.isConfigured) {
            return Result.failure(IllegalStateException(gateway.unavailableMessage()))
        }
        if (expectedUid.isBlank()) {
            return Result.failure(IllegalStateException("User must be signed in before restoring."))
        }

        val effectiveEpoch = synchronized(sessionLock) {
            val currentEpoch = sessionEpoch.get()
            if (expectedEpoch != null && expectedEpoch != currentEpoch) {
                return Result.failure(
                    StaleAccountSessionException("Active account changed before cloud restore started.")
                )
            }
            if (currentAuthenticatedUid() != expectedUid) {
                return Result.failure(
                    StaleAccountSessionException("Signed-in account does not match the restore account.")
                )
            }
            currentEpoch
        }

        if (!gateway.hasInternetConnection()) {
            val msg = "No internet connection. Connect to Wi-Fi or mobile data to restore from cloud."
            synchronized(sessionLock) {
                if (isEpochAndUidCurrent(expectedUid, effectiveEpoch)) {
                    _syncStatus.value = "Offline — saved locally"
                }
            }
            return Result.failure(NoInternetException(msg))
        }

        synchronized(sessionLock) {
            if (!isEpochAndUidCurrent(expectedUid, effectiveEpoch)) {
                return Result.failure(
                    StaleAccountSessionException("Active account changed before cloud restore started.")
                )
            }
            _syncStatus.value = "Restoring from cloud..."
        }

        val docPath = "csc_users/$expectedUid"
        return try {
            val outcome = withTimeout(restoreTimeoutMillis) {
                gateway.downloadBackup(expectedUid)
            }
            synchronized(sessionLock) {
                if (!isEpochAndUidCurrent(expectedUid, effectiveEpoch)) {
                    return Result.failure(
                        StaleAccountSessionException("Active account changed during cloud restore. Discarded stale response.")
                    )
                }
                when (outcome) {
                    is CloudDownloadOutcome.Success -> {
                        _syncStatus.value = "Restore successful!"
                        Result.success(outcome.json)
                    }
                    CloudDownloadOutcome.EmptyBackup -> {
                        _syncStatus.value = "No backup found in cloud!"
                        Result.failure(IllegalStateException("Cloud backup is empty"))
                    }
                    CloudDownloadOutcome.DocumentMissing -> {
                        _syncStatus.value = "No cloud backup found"
                        Result.failure(IllegalStateException("No backup exists for this account"))
                    }
                }
            }
        } catch (e: TimeoutCancellationException) {
            val msg = "Cloud restore timed out (slow or unavailable internet). Please try again when connected."
            if (isEpochAndUidCurrent(expectedUid, effectiveEpoch)) {
                _syncStatus.value = "Restore timed out — offline"
            }
            Result.failure(CloudBackupTimeoutException(msg))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (isEpochAndUidCurrent(expectedUid, effectiveEpoch)) {
                gateway.logFirestoreError(e, FirestoreOpType.GET, docPath)
                _syncStatus.value = "Restore failed: ${e.localizedMessage ?: "Permission or network error"}"
            }
            Result.failure(e)
        }
    }

    internal var backupTimeoutMillis: Long = DEFAULT_BACKUP_TIMEOUT_MS
    internal var restoreTimeoutMillis: Long = DEFAULT_RESTORE_TIMEOUT_MS

    companion object {
        private const val TAG = "CloudSyncManager"
        internal const val DEFAULT_BACKUP_TIMEOUT_MS = 10_000L
        internal const val DEFAULT_RESTORE_TIMEOUT_MS = 12_000L
    }
}
