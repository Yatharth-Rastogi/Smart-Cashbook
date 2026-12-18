package com.example.utils

import android.content.Context
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions

object FirebaseInitHelper {
    private const val TAG = "FirebaseInitHelper"

    private val placeholderValues = setOf(
        "",
        "your_firebase_api_key_here",
        "your_firebase_app_id_here",
        "your_firebase_project_id_here",
        "replace-with-your-api-key",
        "cscmanager-dummy-project",
        "1:123456789012:android:abcdef1234567890",
        "AIzaSyDummyKeyForGracefulStartup12345"
    )

    @Synchronized
    fun ensureInitialized(context: Context): Boolean {
        val appContext = context.applicationContext
        if (FirebaseApp.getApps(appContext).isNotEmpty()) {
            return true
        }

        return try {
            val envApiKey = runCatching { BuildConfig.FIREBASE_API_KEY.trim() }.getOrDefault("")
            val envAppId = runCatching { BuildConfig.FIREBASE_APPLICATION_ID.trim() }.getOrDefault("")
            val envProjectId = runCatching { BuildConfig.FIREBASE_PROJECT_ID.trim() }.getOrDefault("")

            val hasValidEnvOverride = isValidConfigValue(envApiKey) &&
                isValidConfigValue(envAppId) &&
                isValidConfigValue(envProjectId)

            if (hasValidEnvOverride) {
                val options = FirebaseOptions.Builder()
                    .setApiKey(envApiKey)
                    .setApplicationId(envAppId)
                    .setProjectId(envProjectId)
                    .build()
                FirebaseApp.initializeApp(appContext, options)
                Log.d(TAG, "Firebase initialized via BuildConfig environment configuration")
                true
            } else {
                val defaultOptions = runCatching { FirebaseOptions.fromResource(appContext) }.getOrNull()
                if (defaultOptions != null && isValidConfigValue(defaultOptions.apiKey)) {
                    FirebaseApp.initializeApp(appContext, defaultOptions)
                    Log.d(TAG, "Firebase initialized from google-services configuration")
                    true
                } else {
                    Log.w(TAG, "Firebase configuration missing or placeholder; cloud sync remains disabled")
                    false
                }
            }
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to initialize Firebase", e)
            false
        }
    }

    private fun isValidConfigValue(value: String?): Boolean {
        if (value.isNullOrBlank()) return false
        return value.trim() !in placeholderValues
    }
}
