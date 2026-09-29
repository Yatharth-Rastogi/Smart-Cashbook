package com.example

import android.app.Application
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import kotlin.concurrent.thread

class CscApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // Initialize Firebase cleanly in a background thread to keep app startup instant
        thread(start = true, name = "FirebaseInitThread") {
            try {
                // Try to load default options from resources (google-services.json)
                val defaultOptions = try {
                    FirebaseOptions.fromResource(this)
                } catch (t: Throwable) {
                    null
                }

                val isValidDefault = defaultOptions != null && 
                                     !defaultOptions.apiKey.isNullOrBlank() && 
                                     defaultOptions.apiKey != "replace-with-your-api-key"

                if (isValidDefault && defaultOptions != null) {
                    Log.d("CscApplication", "Initializing Firebase with default resource options")
                    FirebaseApp.initializeApp(this, defaultOptions)
                } else {
                    // Try to initialize using values from BuildConfig (Secrets panel)
                    val envApiKey = try { BuildConfig.FIREBASE_API_KEY } catch (e: Throwable) { null }
                    val envAppId = try { BuildConfig.FIREBASE_APPLICATION_ID } catch (e: Throwable) { null }
                    val envProjectId = try { BuildConfig.FIREBASE_PROJECT_ID } catch (e: Throwable) { null }

                    val isEnvValid = !envApiKey.isNullOrBlank() && 
                                     envApiKey != "AIzaSyDummyKeyForGracefulStartup12345" &&
                                     !envAppId.isNullOrBlank() && 
                                     envAppId != "1:123456789012:android:abcdef1234567890" &&
                                     !envProjectId.isNullOrBlank() && 
                                     envProjectId != "cscmanager-dummy-project"

                    if (isEnvValid && envApiKey != null && envAppId != null && envProjectId != null) {
                        Log.d("CscApplication", "Initializing Firebase with credentials from BuildConfig (Secrets panel)")
                        val options = FirebaseOptions.Builder()
                            .setApiKey(envApiKey)
                            .setApplicationId(envAppId)
                            .setProjectId(envProjectId)
                            .build()
                        FirebaseApp.initializeApp(this, options)
                        Log.d("CscApplication", "Firebase successfully initialized with options from BuildConfig.")
                    } else {
                        Log.w("CscApplication", "No valid Firebase configurations found. Initializing with fallback dummy options.")
                        val fallbackOptions = FirebaseOptions.Builder()
                            .setApiKey("AIzaSyDummyKeyForGracefulStartup12345")
                            .setApplicationId("1:123456789012:android:abcdef1234567890")
                            .setProjectId("cscmanager-dummy-project")
                            .build()
                        FirebaseApp.initializeApp(this, fallbackOptions)
                        Log.d("CscApplication", "Firebase successfully initialized with fallback options.")
                    }
                }
            } catch (e: Throwable) {
                Log.e("CscApplication", "Fatal error during Firebase App initialization", e)
            }
        }
    }
}
