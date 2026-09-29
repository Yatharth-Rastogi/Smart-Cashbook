package com.example.data.models

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Entity(tableName = "expenses")
data class Expense(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val date: Long, // timestamp
    val category: String, // e.g. "Paper", "Ink", "Electricity", "Rent", "Others"
    val amount: Double,
    val paymentMode: String, // e.g. "Cash", "Online"
    val notes: String,
    val receiptPath: String? = null,
    val iconName: String? = null,
    val receiptBase64: String? = null,
    val isIncome: Boolean = false,
    val subLedgerId: Int? = null
) {
    val isoTimestamp: String
        get() = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.getDefault())
            .format(Date(if (date > 0L) date else System.currentTimeMillis()))

    val formattedDate: String
        get() = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
            .format(Date(if (date > 0L) date else System.currentTimeMillis()))

    val formattedTime: String
        get() = SimpleDateFormat("HH:mm", Locale.getDefault())
            .format(Date(if (date > 0L) date else System.currentTimeMillis()))
}

