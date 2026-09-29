package com.example.data.local

import androidx.room.*
import com.example.data.models.ServiceTemplate
import kotlinx.coroutines.flow.Flow

@Dao
interface ServiceTemplateDao {
    @Query("SELECT * FROM service_templates ORDER BY name ASC")
    fun getAllTemplates(): Flow<List<ServiceTemplate>>

    @Query("SELECT * FROM service_templates ORDER BY name ASC")
    suspend fun getAllTemplatesList(): List<ServiceTemplate>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTemplate(template: ServiceTemplate): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTemplates(templates: List<ServiceTemplate>)

    @Update
    suspend fun updateTemplate(template: ServiceTemplate)

    @Delete
    suspend fun deleteTemplate(template: ServiceTemplate)

    @Query("DELETE FROM service_templates")
    suspend fun deleteAllTemplates()

    @Query("SELECT COUNT(*) FROM service_templates")
    suspend fun getCount(): Int
}
