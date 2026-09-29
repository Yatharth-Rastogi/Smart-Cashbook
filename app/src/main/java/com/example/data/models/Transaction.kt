package com.example.data.models

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Entity(tableName = "transactions")
data class Transaction(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val date: Long, // timestamp
    val customerName: String,
    val customerMobile: String,
    val serviceName: String,
    val amountCharged: Double,
    val serviceCost: Double,
    val profit: Double,
    val paymentMode: String, // e.g. "Cash", "Online", "AEPS"
    val notes: String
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
