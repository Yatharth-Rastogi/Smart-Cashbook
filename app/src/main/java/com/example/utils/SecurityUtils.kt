package com.example.utils

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec

object SecurityUtils {
    private const val TAG = "SecurityUtils"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "csc_master_aes_key_v1"
    private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_LENGTH_BITS = 128
    private const val GCM_IV_LENGTH_BYTES = 12
    private const val PBKDF2_ITERATIONS = 100_000
    private const val PBKDF2_KEY_LENGTH_BITS = 256
    private const val GLOBAL_PREFS = "csc_global_prefs"
    private const val LEGACY_PREFS = "csc_prefs"

    const val MAX_RECEIPT_BYTES = 5 * 1024 * 1024 // 5 MB
    const val MAX_CLOUD_BACKUP_BYTES = 900_000 // Safely below Firestore 1 MiB document cap
    const val MAX_LOCAL_BACKUP_BYTES = 10 * 1024 * 1024 // 10 MB
    private const val MAX_LOCKOUT_MS = 480_000L // Matches max progressive lockout (30s * 2^4)

    fun scopeIdForUser(uid: String?): String {
        val trimmed = uid?.trim().orEmpty()
        if (trimmed.isEmpty()) return "guest"
        return "user_" + sha256Hex(trimmed).take(24)
    }

    fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun sanitizeFileName(rawName: String): String {
        val cleaned = rawName.replace(Regex("[^A-Za-z0-9._-]"), "_")
            .trimStart('.')
            .take(100)
        return cleaned.ifBlank { "file_${System.currentTimeMillis()}" }
    }

    fun resolveSafeChildFile(parentDir: File, fileName: String): File? {
        return try {
            val safeName = sanitizeFileName(fileName)
            val parentCanonical = parentDir.canonicalPath
            val target = File(parentDir, safeName)
            val targetCanonical = target.canonicalPath
            if (targetCanonical.startsWith(parentCanonical + File.separator)) {
                target
            } else {
                null
            }
        } catch (e: Exception) {
            null
        }
    }

    fun getUserReceiptDir(context: Context, scopeKey: String): File {
        val safeScope = sanitizeFileName(scopeKey)
        val dir = File(context.filesDir, "receipts_$safeScope")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun isValidImageBytes(bytes: ByteArray): Boolean {
        if (bytes.isEmpty() || bytes.size > MAX_RECEIPT_BYTES) return false
        // JPEG: FF D8 FF
        if (bytes.size >= 3 &&
            bytes[0] == 0xFF.toByte() &&
            bytes[1] == 0xD8.toByte() &&
            bytes[2] == 0xFF.toByte()
        ) return true
        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if (bytes.size >= 8 &&
            bytes[0] == 0x89.toByte() &&
            bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() &&
            bytes[3] == 0x47.toByte()
        ) return true
        // WEBP: RIFF....WEBP
        if (bytes.size >= 12 &&
            bytes[0] == 'R'.code.toByte() &&
            bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() &&
            bytes[3] == 'F'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() &&
            bytes[9] == 'E'.code.toByte() &&
            bytes[10] == 'B'.code.toByte() &&
            bytes[11] == 'P'.code.toByte()
        ) return true
        return false
    }

    fun sanitizeCsvCell(value: String): String {
        val trimmedStart = value.trimStart()
        val needsNeutralizing = trimmedStart.startsWith("=") ||
            trimmedStart.startsWith("+") ||
            trimmedStart.startsWith("-") ||
            trimmedStart.startsWith("@") ||
            value.startsWith("\t") ||
            value.startsWith("\r")
        val safeValue = if (needsNeutralizing) "'$value" else value
        return if (
            safeValue.contains(",") ||
            safeValue.contains("\"") ||
            safeValue.contains("\n") ||
            safeValue.contains("\r")
        ) {
            "\"" + safeValue.replace("\"", "\"\"") + "\""
        } else {
            safeValue
        }
    }

    // --- PIN Hashing (PBKDF2WithHmacSHA256 + Random Salt + Constant-Time Verify) ---

    fun generateSaltBase64(): String {
        val salt = ByteArray(16)
        SecureRandom().nextBytes(salt)
        return Base64.encodeToString(salt, Base64.NO_WRAP)
    }

    fun hashPin(pin: String, saltBase64: String): String {
        val salt = Base64.decode(saltBase64, Base64.NO_WRAP)
        val spec = PBEKeySpec(pin.toCharArray(), salt, PBKDF2_ITERATIONS, PBKDF2_KEY_LENGTH_BITS)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val hash = factory.generateSecret(spec).encoded
        spec.clearPassword()
        return Base64.encodeToString(hash, Base64.NO_WRAP)
    }

    fun verifyPinHash(enteredPin: String, expectedHashBase64: String, saltBase64: String): Boolean {
        if (enteredPin.length != 4 || !enteredPin.all { it.isDigit() }) return false
        if (expectedHashBase64.isBlank() || saltBase64.isBlank()) return false
        return try {
            val computed = Base64.decode(hashPin(enteredPin, saltBase64), Base64.NO_WRAP)
            val expected = Base64.decode(expectedHashBase64, Base64.NO_WRAP)
            MessageDigest.isEqual(computed, expected)
        } catch (e: Exception) {
            false
        }
    }

    // --- Android Keystore AES-256-GCM Encrypted Preferences ---

    private fun getOrCreateKeystoreKey(): SecretKey? {
        return try {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
            if (existing != null) return existing

            val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            val spec = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build()
            keyGenerator.init(spec)
            keyGenerator.generateKey()
        } catch (e: Throwable) {
            Log.w(TAG, "AndroidKeyStore unavailable in current runtime")
            null
        }
    }

    private fun encryptValue(plaintext: String): String? {
        val key = getOrCreateKeystoreKey() ?: return null
        return try {
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
            val iv = cipher.iv
            val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
            val ctB64 = Base64.encodeToString(ciphertext, Base64.NO_WRAP)
            "v1:$ivB64:$ctB64"
        } catch (e: Exception) {
            Log.e(TAG, "Encryption failed", e)
            null
        }
    }

    private fun decryptValue(encoded: String): String? {
        if (!encoded.startsWith("v1:")) return null
        val parts = encoded.split(":")
        if (parts.size != 3) return null
        val key = getOrCreateKeystoreKey() ?: return null
        return try {
            val iv = Base64.decode(parts[1], Base64.NO_WRAP)
            if (iv.size != GCM_IV_LENGTH_BYTES) return null
            val ciphertext = Base64.decode(parts[2], Base64.NO_WRAP)
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        } catch (e: Exception) {
            Log.w(TAG, "Decryption failed for stored entry")
            null
        }
    }

    fun getGlobalPrefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(GLOBAL_PREFS, Context.MODE_PRIVATE)

    fun getScopedPrefs(context: Context, scopeKey: String): SharedPreferences =
        context.applicationContext.getSharedPreferences("csc_prefs_${sanitizeFileName(scopeKey)}", Context.MODE_PRIVATE)

    fun putEncryptedString(prefs: SharedPreferences, key: String, value: String) {
        val encrypted = encryptValue(value)
        if (encrypted != null) {
            prefs.edit().putString(key, encrypted).apply()
        } else {
            // Only reached in non-AndroidKeyStore JVM test environments
            prefs.edit().putString(key, value).apply()
        }
    }

    fun getEncryptedString(prefs: SharedPreferences, key: String): String? {
        val stored = prefs.getString(key, null) ?: return null
        return if (stored.startsWith("v1:")) {
            decryptValue(stored)
        } else {
            stored
        }
    }

    // --- PIN Management API ---

    private fun pinPrefs(context: Context): SharedPreferences = getGlobalPrefs(context)

    fun migrateLegacySecurityPrefsIfNeeded(context: Context) {
        val legacy = context.applicationContext.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE)
        val global = getGlobalPrefs(context)
        if (global.getBoolean("legacy_pin_migrated", false)) return

        val wasPinEnabled = legacy.getBoolean("pin_enabled", false)
        val legacyPlainPin = legacy.getString("app_pin", null)
        val legacyLimit = legacy.getInt("pin_attempt_limit", 5)

        if (wasPinEnabled && !legacyPlainPin.isNullOrBlank() && legacyPlainPin.length == 4 && legacyPlainPin.all { it.isDigit() }) {
            setPin(context, legacyPlainPin)
        }
        global.edit()
            .putInt("pin_attempt_limit", legacyLimit)
            .putBoolean("legacy_pin_migrated", true)
            .apply()

        // Immediately wipe any plaintext PIN from legacy preferences
        legacy.edit().remove("app_pin").remove("pin_enabled").apply()
    }

    fun isPinEnabled(context: Context): Boolean {
        migrateLegacySecurityPrefsIfNeeded(context)
        val prefs = pinPrefs(context)
        val enabled = prefs.getBoolean("pin_enabled", false)
        if (!enabled) return false
        val hasHash = !getEncryptedString(prefs, "pin_hash").isNullOrBlank() &&
            !getEncryptedString(prefs, "pin_salt").isNullOrBlank()
        if (!hasHash) {
            // Never fall back to hardcoded "0000"
            prefs.edit().putBoolean("pin_enabled", false).apply()
            return false
        }
        return true
    }

    fun setPin(context: Context, pin: String) {
        require(pin.length == 4 && pin.all { it.isDigit() }) { "PIN must be 4 digits" }
        val prefs = pinPrefs(context)
        val salt = generateSaltBase64()
        val hash = hashPin(pin, salt)
        putEncryptedString(prefs, "pin_salt", salt)
        putEncryptedString(prefs, "pin_hash", hash)
        prefs.edit()
            .putBoolean("pin_enabled", true)
            .putInt("pin_failed_attempts", 0)
            .putLong("pin_lockout_until_wall", 0L)
            .putLong("pin_lockout_until_elapsed", 0L)
            .putInt("pin_lockout_strikes", 0)
            .apply()
    }

    fun disablePin(context: Context) {
        val prefs = pinPrefs(context)
        prefs.edit()
            .putBoolean("pin_enabled", false)
            .remove("pin_hash")
            .remove("pin_salt")
            .putInt("pin_failed_attempts", 0)
            .putLong("pin_lockout_until_wall", 0L)
            .putLong("pin_lockout_until_elapsed", 0L)
            .putInt("pin_lockout_strikes", 0)
            .apply()
    }

    fun verifyAppPin(context: Context, enteredPin: String): Boolean {
        val prefs = pinPrefs(context)
        val hash = getEncryptedString(prefs, "pin_hash") ?: return false
        val salt = getEncryptedString(prefs, "pin_salt") ?: return false
        return verifyPinHash(enteredPin, hash, salt)
    }

    fun getPinAttemptLimit(context: Context): Int {
        migrateLegacySecurityPrefsIfNeeded(context)
        return pinPrefs(context).getInt("pin_attempt_limit", 5)
    }

    fun setPinAttemptLimit(context: Context, limit: Int) {
        pinPrefs(context).edit().putInt("pin_attempt_limit", limit).apply()
    }

    fun getFailedPinAttempts(context: Context): Int =
        pinPrefs(context).getInt("pin_failed_attempts", 0)

    fun getLockoutRemainingSeconds(context: Context): Long {
        val prefs = pinPrefs(context)
        val wallUntil = prefs.getLong("pin_lockout_until_wall", 0L)
        val elapsedUntil = prefs.getLong("pin_lockout_until_elapsed", 0L)
        val wallNow = System.currentTimeMillis()
        val elapsedNow = SystemClock.elapsedRealtime()

        val wallRemainingMs = (wallUntil - wallNow).coerceAtLeast(0L)
        val elapsedRemainingMs = if (elapsedUntil > 0L) (elapsedUntil - elapsedNow).coerceAtLeast(0L) else 0L
        val maxRemainingMs = maxOf(wallRemainingMs, elapsedRemainingMs).coerceAtMost(MAX_LOCKOUT_MS)
        return if (maxRemainingMs > 0L) (maxRemainingMs / 1000L) + 1L else 0L
    }

    fun resetPinFailures(context: Context) {
        pinPrefs(context).edit()
            .putInt("pin_failed_attempts", 0)
            .putLong("pin_lockout_until_wall", 0L)
            .putLong("pin_lockout_until_elapsed", 0L)
            .putInt("pin_lockout_strikes", 0)
            .apply()
    }

    fun recordPinFailure(context: Context): Long {
        val prefs = pinPrefs(context)
        val limit = getPinAttemptLimit(context)
        val newFailed = prefs.getInt("pin_failed_attempts", 0) + 1
        val editor = prefs.edit().putInt("pin_failed_attempts", newFailed)

        if (limit > 0 && newFailed >= limit) {
            val strikes = (prefs.getInt("pin_lockout_strikes", 0) + 1).coerceAtMost(5)
            // Progressive lockout: 30s, 60s, 120s, 240s, 480s
            val durationMs = 30_000L * (1L shl (strikes - 1))
            editor
                .putInt("pin_lockout_strikes", strikes)
                .putLong("pin_lockout_until_wall", System.currentTimeMillis() + durationMs)
                .putLong("pin_lockout_until_elapsed", SystemClock.elapsedRealtime() + durationMs)
                .apply()
            return durationMs / 1000L
        } else {
            editor.apply()
            return 0L
        }
    }
}
