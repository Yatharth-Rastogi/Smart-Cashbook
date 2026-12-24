package com.example.data.local

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.data.models.Expense
import com.example.data.models.ExpenseTemplate
import com.example.data.models.ServiceTemplate
import com.example.data.models.SubLedger
import com.example.data.models.Transaction
import com.example.utils.SecurityUtils
import java.io.File

enum class LegacyMigrationOutcome {
    ALREADY_MIGRATED,
    NO_LEGACY_DB,
    TARGET_EXISTS_PRESERVED,
    MIGRATED,
    FAILED
}

data class LegacyDbConflictInfo(
    val hasConflict: Boolean,
    val legacyDbName: String = "csc_manager_database",
    val targetDbName: String? = null,
    val detectedAtMillis: Long? = null
)

@Database(
    entities = [ServiceTemplate::class, Transaction::class, Expense::class, ExpenseTemplate::class, SubLedger::class],
    version = 6,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun serviceTemplateDao(): ServiceTemplateDao
    abstract fun transactionDao(): TransactionDao
    abstract fun expenseDao(): ExpenseDao
    abstract fun expenseTemplateDao(): ExpenseTemplateDao
    abstract fun subLedgerDao(): SubLedgerDao

    companion object {
        private const val TAG = "AppDatabase"
        private const val LEGACY_DB_NAME = "csc_manager_database"
        internal const val KEY_LEGACY_DB_MIGRATED = "legacy_db_migrated"
        internal const val KEY_LEGACY_DB_CONFLICT = "legacy_db_migration_conflict"
        internal const val KEY_LEGACY_DB_CONFLICT_TARGET = "legacy_db_migration_conflict_target"
        internal const val KEY_LEGACY_DB_CONFLICT_TIMESTAMP = "legacy_db_migration_conflict_timestamp"
        private val SQLITE_SIDECAR_SUFFIXES = listOf("-wal", "-shm", "-journal")
        private val instances = mutableMapOf<String, AppDatabase>()

        fun getLegacyMigrationConflict(context: Context): LegacyDbConflictInfo =
            getLegacyMigrationConflict(SecurityUtils.getGlobalPrefs(context.applicationContext))

        internal fun getLegacyMigrationConflict(prefs: SharedPreferences): LegacyDbConflictInfo {
            val hasConflict = prefs.getBoolean(KEY_LEGACY_DB_CONFLICT, false)
            if (!hasConflict) {
                return LegacyDbConflictInfo(hasConflict = false, legacyDbName = LEGACY_DB_NAME)
            }
            val detected = prefs.getLong(KEY_LEGACY_DB_CONFLICT_TIMESTAMP, 0L).takeIf { it > 0L }
            return LegacyDbConflictInfo(
                hasConflict = true,
                legacyDbName = LEGACY_DB_NAME,
                targetDbName = prefs.getString(KEY_LEGACY_DB_CONFLICT_TARGET, null),
                detectedAtMillis = detected
            )
        }

        fun getDatabase(context: Context, scopeKey: String = "guest"): AppDatabase {
            val safeScope = SecurityUtils.sanitizeFileName(scopeKey)
            return instances[safeScope] ?: synchronized(this) {
                instances[safeScope] ?: buildScopedDatabase(context.applicationContext, safeScope).also {
                    instances[safeScope] = it
                }
            }
        }

        private fun buildScopedDatabase(appContext: Context, safeScope: String): AppDatabase {
            val scopedDbName = "csc_manager_db_$safeScope"
            migrateLegacyDbIfFirstScope(appContext, scopedDbName)
            return Room.databaseBuilder(
                appContext,
                AppDatabase::class.java,
                scopedDbName
            ).build()
        }

        /**
         * Safely preserves pre-existing local data for the very first user profile after app upgrade,
         * then seals legacy storage so subsequent accounts always start with a strictly isolated DB.
         */
        private fun migrateLegacyDbIfFirstScope(appContext: Context, targetDbName: String) {
            val globalPrefs = SecurityUtils.getGlobalPrefs(appContext)
            val legacyDbFile = appContext.getDatabasePath(LEGACY_DB_NAME)
            val targetDbFile = appContext.getDatabasePath(targetDbName)
            val outcome = migrateLegacyDatabaseFiles(legacyDbFile, targetDbFile, globalPrefs)
            if (outcome == LegacyMigrationOutcome.FAILED) {
                Log.e(TAG, "Legacy database migration failed; original database preserved for safe retry")
            } else if (outcome == LegacyMigrationOutcome.TARGET_EXISTS_PRESERVED) {
                Log.w(TAG, "Target database already exists; legacy database preserved without overwriting")
            }
        }

        internal fun migrateLegacyDatabaseFiles(
            legacyDbFile: File,
            targetDbFile: File,
            prefs: SharedPreferences
        ): LegacyMigrationOutcome {
            if (prefs.getBoolean(KEY_LEGACY_DB_MIGRATED, false)) {
                return LegacyMigrationOutcome.ALREADY_MIGRATED
            }

            val existingLegacySidecars = SQLITE_SIDECAR_SUFFIXES
                .map { suffix -> suffix to File(legacyDbFile.path + suffix) }
                .filter { (_, file) -> file.exists() }

            // No legacy main DB present
            if (!legacyDbFile.exists()) {
                if (existingLegacySidecars.isEmpty()) {
                    prefs.edit().putBoolean(KEY_LEGACY_DB_MIGRATED, true).commit()
                    return LegacyMigrationOutcome.NO_LEGACY_DB
                }
                // Handle interrupted migration where main DB was moved earlier, leaving sidecars behind
                if (targetDbFile.exists()) {
                    var allSidecarsMoved = true
                    existingLegacySidecars.forEach { (suffix, sidecar) ->
                        val targetSidecar = File(targetDbFile.path + suffix)
                        if (!targetSidecar.exists()) {
                            if (!moveFileSafely(sidecar, targetSidecar)) {
                                allSidecarsMoved = false
                            }
                        }
                    }
                    if (!allSidecarsMoved) {
                        return LegacyMigrationOutcome.FAILED
                    }
                    prefs.edit().putBoolean(KEY_LEGACY_DB_MIGRATED, true).commit()
                    return LegacyMigrationOutcome.MIGRATED
                }
                // Orphaned sidecars with neither main legacy nor target DB — preserve and retry later
                Log.w(TAG, "Found orphaned legacy SQLite sidecar files without main database; preserving them")
                return LegacyMigrationOutcome.FAILED
            }

            // Never overwrite an existing target database; keep both legacy DB and sidecars intact,
            // record conflict metadata for recovery, and seal migration so future accounts never inherit it.
            if (targetDbFile.exists()) {
                prefs.edit()
                    .putBoolean(KEY_LEGACY_DB_CONFLICT, true)
                    .putString(KEY_LEGACY_DB_CONFLICT_TARGET, targetDbFile.name)
                    .putLong(KEY_LEGACY_DB_CONFLICT_TIMESTAMP, System.currentTimeMillis())
                    .putBoolean(KEY_LEGACY_DB_MIGRATED, true)
                    .commit()
                return LegacyMigrationOutcome.TARGET_EXISTS_PRESERVED
            }

            // Move main DB and all existing SQLite sidecars atomically with rollback on failure
            val parent = targetDbFile.parentFile
            if (parent != null && !parent.exists() && !parent.mkdirs()) {
                Log.e(TAG, "Failed to create target database directory")
                return LegacyMigrationOutcome.FAILED
            }

            val movedPairs = mutableListOf<Pair<File, File>>()
            if (!moveFileSafely(legacyDbFile, targetDbFile)) {
                return LegacyMigrationOutcome.FAILED
            }
            movedPairs.add(legacyDbFile to targetDbFile)

            for ((suffix, legacySidecar) in existingLegacySidecars) {
                val targetSidecar = File(targetDbFile.path + suffix)
                if (targetSidecar.exists()) {
                    rollbackMovedFiles(movedPairs)
                    return LegacyMigrationOutcome.FAILED
                }
                if (!moveFileSafely(legacySidecar, targetSidecar)) {
                    rollbackMovedFiles(movedPairs)
                    return LegacyMigrationOutcome.FAILED
                }
                movedPairs.add(legacySidecar to targetSidecar)
            }

            // Verify final state before durably marking migration complete
            val verified = targetDbFile.exists() &&
                !legacyDbFile.exists() &&
                existingLegacySidecars.all { (suffix, legacySidecar) ->
                    !legacySidecar.exists() && File(targetDbFile.path + suffix).exists()
                }
            if (!verified) {
                rollbackMovedFiles(movedPairs)
                return LegacyMigrationOutcome.FAILED
            }

            prefs.edit().putBoolean(KEY_LEGACY_DB_MIGRATED, true).commit()
            return LegacyMigrationOutcome.MIGRATED
        }

        private fun moveFileSafely(source: File, target: File): Boolean {
            if (!source.exists() || target.exists()) return false
            if (source.renameTo(target)) {
                return target.exists() && !source.exists()
            }
            // Fallback for rare filesystem rename failures: copy -> verify byte length -> delete source
            return try {
                val expectedBytes = source.length()
                source.inputStream().use { input ->
                    target.outputStream().use { output ->
                        input.copyTo(output)
                        output.fd.sync()
                    }
                }
                if (target.exists() && target.length() == expectedBytes) {
                    if (source.delete()) {
                        true
                    } else {
                        // Do not keep a duplicate target if original cannot be removed cleanly
                        target.delete()
                        false
                    }
                } else {
                    target.delete()
                    false
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to copy legacy file during migration", e)
                runCatching { target.delete() }
                false
            }
        }

        private fun rollbackMovedFiles(movedPairs: List<Pair<File, File>>) {
            movedPairs.asReversed().forEach { (original, moved) ->
                if (moved.exists() && !original.exists()) {
                    if (!moveFileSafely(moved, original)) {
                        Log.e(TAG, "Rollback failed while restoring ${original.name}")
                    }
                }
            }
        }
    }
}
