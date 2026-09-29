package com.example.utils

import android.content.Context
import com.example.data.models.Expense
import com.example.data.models.Transaction
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object CSVExporter {
    fun exportExpensesToCSV(context: Context, expenses: List<Expense>, label: String): File? {
        return try {
            val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
            val fileDateFormat = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault())
            val fileName = "Cashbook_Entries_${label.replace(" ", "_")}_${fileDateFormat.format(Date())}.csv"
            
            val file = File(context.cacheDir, fileName)
            file.bufferedWriter().use { writer ->
                writer.write("Date,Entry Type,Category / Name,Amount,Payment Mode,Description / Notes\n")
                
                expenses.forEach { exp ->
                    val dateStr = dateFormat.format(Date(exp.date))
                    val type = if (exp.isIncome) "Income" else "Expense"
                    val category = escapeCsv(exp.category)
                    val amountStr = exp.amount.toString()
                    val payMode = escapeCsv(exp.paymentMode)
                    val notes = escapeCsv(exp.notes)
                    
                    writer.write("$dateStr,$type,$category,$amountStr,$payMode,$notes\n")
                }

                // Append Summary Section
                val totalSpent = expenses.filter { !it.isIncome }.sumOf { it.amount }
                val totalIncome = expenses.filter { it.isIncome }.sumOf { it.amount }

                val formatValue = { v: Double ->
                    if (v % 1.0 == 0.0) v.toInt().toString() else String.format(Locale.US, "%.2f", v)
                }

                writer.write("\n")
                writer.write("--- REPORT SUMMARY ---\n")
                writer.write("Total Entries,${expenses.size}\n")
                writer.write("Total Income Amount,${formatValue(totalIncome)}\n")
                writer.write("Total Expense Amount,${formatValue(totalSpent)}\n")
            }
            file
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    fun exportToCSV(context: Context, transactions: List<Transaction>, label: String): File? {
        return try {
            val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
            val fileDateFormat = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault())
            val fileName = "Cashbook_Report_${label.replace(" ", "_")}_${fileDateFormat.format(Date())}.csv"
            
            val file = File(context.cacheDir, fileName)
            file.bufferedWriter().use { writer ->
                writer.write("Date,Customer Name,Mobile,Service Name,Amount Charged,Service Cost,Profit,Payment Mode,Notes\n")
                
                transactions.forEach { tx ->
                    val dateStr = dateFormat.format(Date(tx.date))
                    val custName = escapeCsv(tx.customerName)
                    val custMobile = escapeCsv(tx.customerMobile)
                    val svcName = escapeCsv(tx.serviceName)
                    val amountStr = tx.amountCharged.toString()
                    val costStr = tx.serviceCost.toString()
                    val profitStr = tx.profit.toString()
                    val payMode = escapeCsv(tx.paymentMode)
                    val notes = escapeCsv(tx.notes)
                    
                    writer.write("$dateStr,$custName,$custMobile,$svcName,$amountStr,$costStr,$profitStr,$payMode,$notes\n")
                }

                // Append Summary Section
                val totalIncome = transactions.sumOf { it.amountCharged }
                val totalCost = transactions.sumOf { it.serviceCost }
                val totalProfit = transactions.sumOf { it.profit }

                val formatValue = { v: Double ->
                    if (v % 1.0 == 0.0) v.toInt().toString() else String.format(Locale.US, "%.2f", v)
                }

                writer.write("\n")
                writer.write("--- REPORT SUMMARY ---\n")
                writer.write("Total Transactions,${transactions.size}\n")
                writer.write("Total Gross Billing,${formatValue(totalIncome)}\n")
                writer.write("Total Operating Cost,${formatValue(totalCost)}\n")
                writer.write("Total Net Profit,${formatValue(totalProfit)}\n")
            }
            file
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    private fun escapeCsv(value: String): String {
        if (value.contains(",") || value.contains("\"") || value.contains("\n") || value.contains("\r")) {
            return "\"" + value.replace("\"", "\"\"") + "\""
        }
        return value
    }
}
