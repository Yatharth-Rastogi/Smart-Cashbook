package com.example.data.local

import androidx.room.*
import com.example.data.models.CustomerSummary
import com.example.data.models.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface TransactionDao {
    @Query("SELECT * FROM transactions ORDER BY date DESC")
    fun getAllTransactions(): Flow<List<Transaction>>

    @Query("SELECT * FROM transactions ORDER BY date DESC")
    suspend fun getAllTransactionsList(): List<Transaction>

    @Query("SELECT * FROM transactions WHERE id = :id")
    suspend fun getTransactionById(id: Int): Transaction?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTransaction(transaction: Transaction): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTransactions(transactions: List<Transaction>)

    @Update
    suspend fun updateTransaction(transaction: Transaction)

    @Delete
    suspend fun deleteTransaction(transaction: Transaction)

    // Query customers aggregated summary
    @Query("""
        SELECT 
            customerName AS name, 
            customerMobile AS mobile, 
            SUM(amountCharged) AS totalSpending, 
            SUM(profit) AS totalProfit, 
            MAX(date) AS lastVisitDate, 
            COUNT(*) AS transactionCount
        FROM transactions
        GROUP BY customerName, customerMobile
        ORDER BY lastVisitDate DESC
    """)
    fun getCustomerSummaries(): Flow<List<CustomerSummary>>

    // Query transactions for a specific customer
    @Query("SELECT * FROM transactions WHERE customerName = :name AND customerMobile = :mobile ORDER BY date DESC")
    fun getTransactionsForCustomer(name: String, mobile: String): Flow<List<Transaction>>

    // Reports and statistics queries
    @Query("SELECT * FROM transactions WHERE date >= :startDate AND date <= :endDate ORDER BY date DESC")
    fun getTransactionsInRange(startDate: Long, endDate: Long): Flow<List<Transaction>>

    @Query("SELECT * FROM transactions WHERE date >= :startDate AND date <= :endDate ORDER BY date DESC")
    suspend fun getTransactionsInRangeList(startDate: Long, endDate: Long): List<Transaction>

    @Query("SELECT COUNT(*) FROM transactions")
    suspend fun getCount(): Int

    @Query("DELETE FROM transactions")
    suspend fun deleteAllTransactions()
}
