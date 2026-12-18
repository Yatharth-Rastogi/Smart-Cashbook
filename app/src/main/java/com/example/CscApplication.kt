package com.example

import android.app.Application
import com.example.utils.FirebaseInitHelper
import kotlin.concurrent.thread

class CscApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // Initialize Firebase cleanly on a background thread without blocking cold start
        thread(start = true, name = "FirebaseInitThread") {
            FirebaseInitHelper.ensureInitialized(this)
        }
    }
}
