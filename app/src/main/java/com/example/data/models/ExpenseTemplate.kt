package com.example.data.models

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "expense_templates")
data class ExpenseTemplate(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val name: String,
    val defaultAmount: Double? = null,
    val iconName: String? = null,
    val defaultPaymentMode: String = "Cash",
    val isIncome: Boolean = false
)
