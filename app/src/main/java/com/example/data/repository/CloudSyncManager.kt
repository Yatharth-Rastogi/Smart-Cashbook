package com.example.data.repository

import android.content.Context
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

class CloudSyncManager(private val context: Context) {

    private fun ensureFirebaseInitialized() {
        try {
            FirebaseApp.getInstance()
        } catch (e: Throwable) {
            Log.w("CloudSyncManager", "FirebaseApp not initialized, performing on-demand initialization")
            
            val envApiKey = try { BuildConfig.FIREBASE_API_KEY } catch (ex: Throwable) { null }
            val envAppId = try { BuildConfig.FIREBASE_APPLICATION_ID } catch (ex: Throwable) { null }
            val envProjectId = try { BuildConfig.FIREBASE_PROJECT_ID } catch (ex: Throwable) { null }

            val isEnvValid = !envApiKey.isNullOrBlank() && 
                             envApiKey != "AIzaSyDummyKeyForGracefulStartup12345" &&
                             !envAppId.isNullOrBlank() && 
                             envAppId != "1:123456789012:android:abcdef1234567890" &&
                             !envProjectId.isNullOrBlank() && 
                             envProjectId != "cscmanager-dummy-project"

            if (isEnvValid && envApiKey != null && envAppId != null && envProjectId != null) {
                val options = FirebaseOptions.Builder()
                    .setApiKey(envApiKey)
                    .setApplicationId(envAppId)
                    .setProjectId(envProjectId)
                    .build()
                FirebaseApp.initializeApp(context.applicationContext, options)
            } else {
                val fallbackOptions = FirebaseOptions.Builder()
                    .setApiKey("AIzaSyDummyKeyForGracefulStartup12345")
                    .setApplicationId("1:123456789012:android:abcdef1234567890")
                    .setProjectId("cscmanager-dummy-project")
                    .build()
                FirebaseApp.initializeApp(context.applicationContext, fallbackOptions)
            }
        }
    }

    private val auth: FirebaseAuth? by lazy {
        try {
            ensureFirebaseInitialized()
            FirebaseAuth.getInstance()
        } catch (e: Throwable) {
            Log.e("CloudSyncManager", "FirebaseAuth initialization failed", e)
            null
        }
    }

    private val firestore: FirebaseFirestore? by lazy {
        try {
            ensureFirebaseInitialized()
            FirebaseFirestore.getInstance()
        } catch (e: Throwable) {
            Log.e("CloudSyncManager", "FirebaseFirestore initialization failed", e)
            null
        }
    }

    private val _currentUserEmail = MutableStateFlow<String?>(null)
    val currentUserEmail: StateFlow<String?> = _currentUserEmail

    private val _isLoggedIn = MutableStateFlow(false)
    val isLoggedIn: StateFlow<Boolean> = _isLoggedIn

    private val _syncStatus = MutableStateFlow("Not logged in")
    val syncStatus: StateFlow<String> = _syncStatus

    private val _lastSyncTime = MutableStateFlow<Long?>(null)
    val lastSyncTime: StateFlow<Long?> = _lastSyncTime

    init {
        // Track the auth state asynchronously in the background to avoid blocking the Main thread during app startup.
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val localAuth = auth
                if (localAuth != null) {
                    localAuth.addAuthStateListener { firebaseAuth ->
                        val user = firebaseAuth.currentUser
                        _isLoggedIn.value = user != null
                        _currentUserEmail.value = user?.email
                        if (user != null) {
                            _syncStatus.value = "Ready to Sync"
                            // Load last sync metadata if available
                            loadLastSyncMetadata(user.uid)
                        } else {
                            _syncStatus.value = "Not logged in"
                            _lastSyncTime.value = null
                        }
                    }
                } else {
                    _syncStatus.value = "Cloud backup disabled (Firebase not initialized)"
                }
            } catch (e: Exception) {
                Log.e("CloudSyncManager", "Error setting up AuthStateListener", e)
                _syncStatus.value = "Cloud backup disabled (Firebase config error)"
            }
        }
    }

    private fun loadLastSyncMetadata(uid: String) {
        try {
            val localFirestore = firestore
            if (localFirestore != null) {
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
                        Log.e("CloudSyncManager", "Error loading metadata", e)
                    }
            }
        } catch (e: Exception) {
            Log.e("CloudSyncManager", "Error loading metadata dynamically", e)
        }
    }

    suspend fun signInWithGoogle(idToken: String): Result<Unit> {
        val localAuth = auth ?: return Result.failure(Exception("Firebase Auth not initialized"))
        return try {
            val credential = com.google.firebase.auth.GoogleAuthProvider.getCredential(idToken, null)
            localAuth.signInWithCredential(credential).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun signUpWithGmail(email: String, password: String): Result<Unit> {
        val localAuth = auth ?: return Result.failure(Exception("Firebase Auth not initialized"))
        return try {
            localAuth.createUserWithEmailAndPassword(email, password).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun signInWithGmail(email: String, password: String): Result<Unit> {
        val localAuth = auth ?: return Result.failure(Exception("Firebase Auth not initialized"))
        return try {
            localAuth.signInWithEmailAndPassword(email, password).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun signOut() {
        try {
            auth?.signOut()
        } catch (e: Exception) {
            Log.e("CloudSyncManager", "Error signing out", e)
        }
    }

    suspend fun backupToCloud(jsonContent: String): Result<Unit> {
        val localAuth = auth ?: return Result.failure(Exception("Firebase Auth not initialized"))
        val localFirestore = firestore ?: return Result.failure(Exception("Firestore not initialized"))
        
        val uid = localAuth.currentUser?.uid ?: return Result.failure(Exception("User not logged in"))
        _syncStatus.value = "Backing up to remote cloud..."
        return try {
            val data = hashMapOf(
                "email" to (localAuth.currentUser?.email ?: ""),
                "backupJson" to jsonContent,
                "lastUpdated" to System.currentTimeMillis()
            )
            localFirestore.collection("csc_users").document(uid).set(data).await()
            val now = System.currentTimeMillis()
            _lastSyncTime.value = now
            _syncStatus.value = "Backup successful!"
            Result.success(Unit)
        } catch (e: Exception) {
            _syncStatus.value = "Backup failed: ${e.localizedMessage}"
            Result.failure(e)
        }
    }

    suspend fun restoreFromCloud(): Result<String> {
        val localAuth = auth ?: return Result.failure(Exception("Firebase Auth not initialized"))
        val localFirestore = firestore ?: return Result.failure(Exception("Firestore not initialized"))
        
        val uid = localAuth.currentUser?.uid ?: return Result.failure(Exception("User not logged in"))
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
                    Result.failure(Exception("Cloud backup is empty"))
                }
            } else {
                _syncStatus.value = "No cloud backup found"
                Result.failure(Exception("No backup file exists for this user ID"))
            }
        } catch (e: Exception) {
            _syncStatus.value = "Restore failed: ${e.localizedMessage}"
            Result.failure(e)
        }
    }
}
