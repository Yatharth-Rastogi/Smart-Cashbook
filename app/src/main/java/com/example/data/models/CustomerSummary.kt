package com.example.data.models

data class CustomerSummary(
    val name: String,
    val mobile: String,
    val totalSpending: Double,
    val totalProfit: Double,
    val lastVisitDate: Long,
    val transactionCount: Int
)
