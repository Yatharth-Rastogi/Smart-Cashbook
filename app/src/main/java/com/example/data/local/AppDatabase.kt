package com.example.data.local

import android.content.Context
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
        private const val LEGACY_DB_NAME = "csc_manager_database"
        private val instances = mutableMapOf<String, AppDatabase>()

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
            if (globalPrefs.getBoolean("legacy_db_migrated", false)) return

            val legacyDbFile = appContext.getDatabasePath(LEGACY_DB_NAME)
            val targetDbFile = appContext.getDatabasePath(targetDbName)
            if (legacyDbFile.exists() && !targetDbFile.exists()) {
                legacyDbFile.parentFile?.mkdirs()
                legacyDbFile.renameTo(targetDbFile)
                listOf("-wal", "-shm", "-journal").forEach { suffix ->
                    val sidecar = File(legacyDbFile.path + suffix)
                    if (sidecar.exists()) {
                        sidecar.renameTo(File(targetDbFile.path + suffix))
                    }
                }
            }
            globalPrefs.edit().putBoolean("legacy_db_migrated", true).apply()
        }
    }
}
