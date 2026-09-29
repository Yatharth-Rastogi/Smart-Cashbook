package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.data.models.Expense
import com.example.data.models.ExpenseTemplate
import com.example.data.models.ServiceTemplate
import com.example.data.models.Transaction
import com.example.data.models.SubLedger

@Database(entities = [ServiceTemplate::class, Transaction::class, Expense::class, ExpenseTemplate::class, SubLedger::class], version = 6, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun serviceTemplateDao(): ServiceTemplateDao
    abstract fun transactionDao(): TransactionDao
    abstract fun expenseDao(): ExpenseDao
    abstract fun expenseTemplateDao(): ExpenseTemplateDao
    abstract fun subLedgerDao(): SubLedgerDao


    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "csc_manager_database"
                )
                .fallbackToDestructiveMigration()
                .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
