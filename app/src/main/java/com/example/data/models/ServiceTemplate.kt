package com.example.data.models

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "service_templates")
data class ServiceTemplate(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val name: String,
    val defaultCharge: Double,
    val defaultCost: Double,
    val isCustom: Boolean = true
)
