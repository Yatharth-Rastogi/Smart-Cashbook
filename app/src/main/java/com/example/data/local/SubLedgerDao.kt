package com.example.data.local

import androidx.room.*
import com.example.data.models.SubLedger
import kotlinx.coroutines.flow.Flow

@Dao
interface SubLedgerDao {
    @Query("SELECT * FROM sub_ledgers ORDER BY name ASC")
    fun getAllSubLedgers(): Flow<List<SubLedger>>

    @Query("SELECT * FROM sub_ledgers ORDER BY name ASC")
    suspend fun getAllSubLedgersList(): List<SubLedger>

    @Query("SELECT * FROM sub_ledgers WHERE id = :id")
    suspend fun getSubLedgerById(id: Int): SubLedger?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSubLedger(subLedger: SubLedger): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSubLedgers(subLedgers: List<SubLedger>)

    @Update
    suspend fun updateSubLedger(subLedger: SubLedger)

    @Delete
    suspend fun deleteSubLedger(subLedger: SubLedger)

    @Query("DELETE FROM sub_ledgers")
    suspend fun deleteAllSubLedgers()
}
