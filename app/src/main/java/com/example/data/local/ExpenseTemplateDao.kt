package com.example.data.local

import androidx.room.*
import com.example.data.models.ExpenseTemplate
import kotlinx.coroutines.flow.Flow

@Dao
interface ExpenseTemplateDao {
    @Query("SELECT * FROM expense_templates ORDER BY id ASC")
    fun getAllExpenseTemplates(): Flow<List<ExpenseTemplate>>

    @Query("SELECT * FROM expense_templates ORDER BY id ASC")
    suspend fun getAllExpenseTemplatesList(): List<ExpenseTemplate>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExpenseTemplate(template: ExpenseTemplate): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExpenseTemplates(templates: List<ExpenseTemplate>)

    @Update
    suspend fun updateExpenseTemplate(template: ExpenseTemplate)

    @Delete
    suspend fun deleteExpenseTemplate(template: ExpenseTemplate)

    @Query("DELETE FROM expense_templates")
    suspend fun deleteAllExpenseTemplates()
}
