package com.example.utils

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.util.Log
import com.example.data.models.Expense
import com.example.data.models.Transaction
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object PdfExporter {
    fun exportExpensesToPdf(context: Context, expenses: List<Expense>, label: String): File? {
        val pdfDocument = PdfDocument()
        val fileDateFormat = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault())
        val displayDateFormat = SimpleDateFormat("dd-MM-yyyy HH:mm", Locale.getDefault())
        val safeLabel = SecurityUtils.sanitizeFileName(label.replace(" ", "_"))
        val fileName = "Cashbook_Entries_${safeLabel}_${fileDateFormat.format(Date())}.pdf"
        val file = SecurityUtils.resolveSafeChildFile(context.cacheDir, fileName) ?: return null

        try {
            val pageWidth = 595
            val pageHeight = 842
            val margin = 36f

            val totalSpent = expenses.filter { !it.isIncome }.sumOf { it.amount }
            val totalIncome = expenses.filter { it.isIncome }.sumOf { it.amount }
            val expCount = expenses.size

            val itemsPerPage = 18
            val totalPages = maxOf(1, (expenses.size + itemsPerPage - 1) / itemsPerPage)

            val paint = Paint()
            
            for (pageNumber in 0 until totalPages) {
                val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber + 1).create()
                val page = pdfDocument.startPage(pageInfo)
                val canvas = page.canvas

                canvas.drawColor(Color.WHITE)

                var y = margin + 20f

                if (pageNumber == 0) {
                    paint.color = Color.parseColor("#1A237E")
                    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    paint.textSize = 20f
                    canvas.drawText("SMART CASHBOOK", margin, y, paint)

                    paint.textSize = 10f
                    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                    paint.color = Color.GRAY
                    canvas.drawText("Daily Entries Report", margin, y + 14f, paint)

                    val rightAlignX = pageWidth - margin
                    paint.color = Color.DKGRAY
                    paint.textAlign = Paint.Align.RIGHT
                    canvas.drawText("Generated: ${displayDateFormat.format(Date())}", rightAlignX, y, paint)
                    canvas.drawText("Report Type: $label", rightAlignX, y + 14f, paint)
                    paint.textAlign = Paint.Align.LEFT

                    y += 35f

                    paint.color = Color.parseColor("#E0E0E0")
                    paint.strokeWidth = 1.5f
                    canvas.drawLine(margin, y, rightAlignX, y, paint)

                    y += 20f

                    val cardWidth = (pageWidth - 2 * margin - 24f) / 3f
                    val cardHeight = 45f

                    val metrics = listOf(
                        Triple("Total Entries", "$expCount", Color.DKGRAY),
                        Triple("Total Income", "₹${String.format(Locale.getDefault(), "%.1f", totalIncome)}", Color.parseColor("#10B981")),
                        Triple("Total Spent", "₹${String.format(Locale.getDefault(), "%.1f", totalSpent)}", Color.parseColor("#C62828"))
                    )

                    metrics.forEachIndexed { idx, metric ->
                        val cardX = margin + idx * (cardWidth + 12f)
                        
                        paint.style = Paint.Style.FILL
                        paint.color = Color.parseColor("#F5F5F5")
                        canvas.drawRoundRect(cardX, y, cardX + cardWidth, y + cardHeight, 6f, 6f, paint)

                        paint.style = Paint.Style.STROKE
                        paint.strokeWidth = 1f
                        paint.color = Color.parseColor("#E0E0E0")
                        canvas.drawRoundRect(cardX, y, cardX + cardWidth, y + cardHeight, 6f, 6f, paint)

                        paint.style = Paint.Style.FILL
                        paint.color = Color.GRAY
                        paint.textSize = 8f
                        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                        canvas.drawText(metric.first, cardX + 12f, y + 18f, paint)

                        paint.color = metric.third
                        paint.textSize = 12f
                        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                        canvas.drawText(metric.second, cardX + 12f, y + 34f, paint)
                    }

                    y += cardHeight + 25f
                } else {
                    paint.color = Color.parseColor("#1A237E")
                    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    paint.textSize = 12f
                    canvas.drawText("SMART CASHBOOK - Entries (Cont.)", margin, y, paint)

                    paint.color = Color.GRAY
                    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                    paint.textSize = 8f
                    val rightAlignX = pageWidth - margin
                    paint.textAlign = Paint.Align.RIGHT
                    canvas.drawText("Page ${pageNumber + 1} of $totalPages", rightAlignX, y, paint)
                    paint.textAlign = Paint.Align.LEFT

                    y += 10f
                    paint.color = Color.parseColor("#E0E0E0")
                    paint.strokeWidth = 1f
                    canvas.drawLine(margin, y, rightAlignX, y, paint)
                    
                    y += 15f
                }

                paint.color = Color.DKGRAY
                paint.style = Paint.Style.FILL
                canvas.drawRect(margin, y, pageWidth - margin, y + 20f, paint)

                paint.color = Color.WHITE
                paint.textSize = 8f
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)

                val colDate = margin + 4f
                val colCategory = margin + 110f
                val colMode = margin + 250f
                val colNotes = margin + 320f
                val colAmount = margin + 470f

                canvas.drawText("DATE & TIME", colDate, y + 13f, paint)
                canvas.drawText("ENTRY NAME / CATEGORY", colCategory, y + 13f, paint)
                canvas.drawText("MODE", colMode, y + 13f, paint)
                canvas.drawText("NOTES / DESCRIPTION", colNotes, y + 13f, paint)
                canvas.drawText("AMOUNT", colAmount, y + 13f, paint)

                y += 20f

                val startIndex = pageNumber * itemsPerPage
                val endIndex = minOf(expenses.size, startIndex + itemsPerPage)
                val rowHeight = 22f

                val rowDateFormat = SimpleDateFormat("dd-MM-yy HH:mm", Locale.getDefault())

                for (idx in startIndex until endIndex) {
                    val exp = expenses[idx]

                    if (idx % 2 == 1) {
                        paint.color = Color.parseColor("#F5F5F5") 
                        paint.style = Paint.Style.FILL
                        canvas.drawRect(margin, y, pageWidth - margin, y + rowHeight, paint)
                    }

                    paint.color = Color.parseColor("#E0E0E0")
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = 0.5f
                    canvas.drawLine(margin, y + rowHeight, pageWidth - margin, y + rowHeight, paint)

                    paint.style = Paint.Style.FILL
                    paint.color = Color.DKGRAY
                    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                    paint.textSize = 8f

                    val dateText = rowDateFormat.format(Date(exp.date))
                    canvas.drawText(dateText, colDate, y + 14f, paint)
                    
                    val catText = if (exp.category.length > 26) exp.category.take(24) + ".." else exp.category
                    canvas.drawText(catText, colCategory, y + 14f, paint)
                    
                    canvas.drawText(exp.paymentMode, colMode, y + 14f, paint)
                    
                    val notesText = if (exp.notes.isBlank()) "-" else if (exp.notes.length > 30) exp.notes.take(28) + ".." else exp.notes
                    canvas.drawText(notesText, colNotes, y + 14f, paint)

                    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    if (exp.isIncome) {
                        paint.color = Color.parseColor("#10B981")
                        canvas.drawText("+₹${String.format(Locale.getDefault(), "%.0f", exp.amount)}", colAmount, y + 14f, paint)
                    } else {
                        paint.color = Color.parseColor("#C62828")
                        canvas.drawText("-₹${String.format(Locale.getDefault(), "%.0f", exp.amount)}", colAmount, y + 14f, paint)
                    }

                    y += rowHeight
                }

                paint.color = Color.GRAY
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.ITALIC)
                paint.textSize = 7f
                canvas.drawText("Smart Cashbook Ledger system. Total records: ${expenses.size}", margin, pageHeight - 20f, paint)
                
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                paint.textAlign = Paint.Align.RIGHT
                canvas.drawText("Page ${pageNumber + 1} of $totalPages", pageWidth - margin, pageHeight - 20f, paint)
                paint.textAlign = Paint.Align.LEFT

                pdfDocument.finishPage(page)
            }

            FileOutputStream(file).use { out ->
                pdfDocument.writeTo(out)
            }
            return file
        } catch (e: Exception) {
            Log.e("PdfExporter", "Failed to generate expenses PDF", e)
            return null
        } finally {
            pdfDocument.close()
        }
    }

    fun exportToPdf(context: Context, transactions: List<Transaction>, label: String): File? {
        val pdfDocument = PdfDocument()
        val fileDateFormat = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault())
        val displayDateFormat = SimpleDateFormat("dd-MM-yyyy HH:mm", Locale.getDefault())
        val safeLabel = SecurityUtils.sanitizeFileName(label.replace(" ", "_"))
        val fileName = "Cashbook_Report_${safeLabel}_${fileDateFormat.format(Date())}.pdf"
        val file = SecurityUtils.resolveSafeChildFile(context.cacheDir, fileName) ?: return null

        try {
            val pageWidth = 595
            val pageHeight = 842
            val margin = 36f

            val totalCharged = transactions.sumOf { it.amountCharged }
            val totalCost = transactions.sumOf { it.serviceCost }
            val totalProfit = transactions.sumOf { it.profit }
            val txCount = transactions.size

            val itemsPerPage = 16
            val totalPages = maxOf(1, (transactions.size + itemsPerPage - 1) / itemsPerPage)

            val paint = Paint()
            
            for (pageNumber in 0 until totalPages) {
                val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber + 1).create()
                val page = pdfDocument.startPage(pageInfo)
                val canvas = page.canvas

                canvas.drawColor(Color.WHITE)

                var y = margin + 20f

                if (pageNumber == 0) {
                    paint.color = Color.parseColor("#1A237E")
                    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    paint.textSize = 20f
                    canvas.drawText("SMART CASHBOOK", margin, y, paint)

                    paint.textSize = 10f
                    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                    paint.color = Color.GRAY
                    canvas.drawText("Daily Cash Book & Service Income Report", margin, y + 14f, paint)

                    val rightAlignX = pageWidth - margin
                    paint.color = Color.DKGRAY
                    paint.textAlign = Paint.Align.RIGHT
                    canvas.drawText("Generated: ${displayDateFormat.format(Date())}", rightAlignX, y, paint)
                    canvas.drawText("Report Type: $label", rightAlignX, y + 14f, paint)
                    paint.textAlign = Paint.Align.LEFT

                    y += 35f

                    paint.color = Color.parseColor("#E0E0E0")
                    paint.strokeWidth = 1.5f
                    canvas.drawLine(margin, y, rightAlignX, y, paint)

                    y += 20f

                    val cardWidth = (pageWidth - 2 * margin - 18f) / 4f
                    val cardHeight = 45f

                    val metrics = listOf(
                        Pair("Transactions", "$txCount"),
                        Pair("Total Charge", "₹${String.format(Locale.getDefault(), "%.1f", totalCharged)}"),
                        Pair("Total Cost", "₹${String.format(Locale.getDefault(), "%.1f", totalCost)}"),
                        Pair("Total Profit", "₹${String.format(Locale.getDefault(), "%.1f", totalProfit)}")
                    )

                    metrics.forEachIndexed { idx, metric ->
                        val cardX = margin + idx * (cardWidth + 6f)
                        
                        paint.style = Paint.Style.FILL
                        paint.color = when (idx) {
                            3 -> Color.parseColor("#E8F5E9")
                            else -> Color.parseColor("#F5F5F5")
                        }
                        canvas.drawRoundRect(cardX, y, cardX + cardWidth, y + cardHeight, 6f, 6f, paint)

                        paint.style = Paint.Style.STROKE
                        paint.strokeWidth = 1f
                        paint.color = when (idx) {
                            3 -> Color.parseColor("#81C784")
                            else -> Color.parseColor("#E0E0E0")
                        }
                        canvas.drawRoundRect(cardX, y, cardX + cardWidth, y + cardHeight, 6f, 6f, paint)

                        paint.style = Paint.Style.FILL
                        paint.color = Color.GRAY
                        paint.textSize = 8f
                        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                        canvas.drawText(metric.first, cardX + 6f, y + 16f, paint)

                        paint.color = when (idx) {
                            3 -> Color.parseColor("#2E7D32")
                            else -> Color.parseColor("#1A237E")
                        }
                        paint.textSize = 10f
                        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                        canvas.drawText(metric.second, cardX + 6f, y + 34f, paint)
                    }

                    y += cardHeight + 25f
                } else {
                    paint.color = Color.parseColor("#1A237E")
                    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    paint.textSize = 12f
                    canvas.drawText("SMART CASHBOOK - $label (Cont.)", margin, y, paint)

                    paint.color = Color.GRAY
                    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                    paint.textSize = 8f
                    val rightAlignX = pageWidth - margin
                    paint.textAlign = Paint.Align.RIGHT
                    canvas.drawText("Page ${pageNumber + 1} of $totalPages", rightAlignX, y, paint)
                    paint.textAlign = Paint.Align.LEFT

                    y += 10f
                    paint.color = Color.parseColor("#E0E0E0")
                    paint.strokeWidth = 1f
                    canvas.drawLine(margin, y, rightAlignX, y, paint)
                    
                    y += 15f
                }

                paint.color = Color.parseColor("#3F51B5")
                paint.style = Paint.Style.FILL
                canvas.drawRect(margin, y, pageWidth - margin, y + 20f, paint)

                paint.color = Color.WHITE
                paint.textSize = 8f
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)

                val colDate = margin + 2f
                val colService = margin + 80f
                val colCustomer = margin + 175f
                val colMode = margin + 285f
                val colCost = margin + 335f
                val colCharge = margin + 385f
                val colProfit = margin + 440f

                canvas.drawText("DATE & TIME", colDate, y + 13f, paint)
                canvas.drawText("SERVICE", colService, y + 13f, paint)
                canvas.drawText("CUSTOMER", colCustomer, y + 13f, paint)
                canvas.drawText("MODE", colMode, y + 13f, paint)
                canvas.drawText("COST", colCost, y + 13f, paint)
                canvas.drawText("CHARGE", colCharge, y + 13f, paint)
                canvas.drawText("PROFIT", colProfit, y + 13f, paint)

                y += 20f

                val startIndex = pageNumber * itemsPerPage
                val endIndex = minOf(transactions.size, startIndex + itemsPerPage)
                val rowHeight = 22f

                val rowDateFormat = SimpleDateFormat("dd-MM-yy HH:mm", Locale.getDefault())

                for (idx in startIndex until endIndex) {
                    val tx = transactions[idx]

                    if (idx % 2 == 1) {
                        paint.color = Color.parseColor("#F5F6FC")
                        paint.style = Paint.Style.FILL
                        canvas.drawRect(margin, y, pageWidth - margin, y + rowHeight, paint)
                    }

                    paint.color = Color.parseColor("#E0E0E0")
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = 0.5f
                    canvas.drawLine(margin, y + rowHeight, pageWidth - margin, y + rowHeight, paint)

                    paint.style = Paint.Style.FILL
                    paint.color = Color.DKGRAY
                    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                    paint.textSize = 8f

                    val dateText = rowDateFormat.format(Date(tx.date))
                    canvas.drawText(dateText, colDate, y + 14f, paint)
                    
                    val svcText = if (tx.serviceName.length > 24) tx.serviceName.take(22) + ".." else tx.serviceName
                    canvas.drawText(svcText, colService, y + 14f, paint)
                    
                    val custDetails = when {
                        tx.customerName.isNotEmpty() && tx.customerMobile.isNotEmpty() -> "${tx.customerName} (${tx.customerMobile})"
                        tx.customerName.isNotEmpty() -> tx.customerName
                        tx.customerMobile.isNotEmpty() -> tx.customerMobile
                        else -> "-"
                    }
                    val custText = if (custDetails.length > 24) custDetails.take(22) + ".." else custDetails
                    canvas.drawText(custText, colCustomer, y + 14f, paint)
                    
                    canvas.drawText(tx.paymentMode, colMode, y + 14f, paint)
                    canvas.drawText("₹${String.format(Locale.getDefault(), "%.0f", tx.serviceCost)}", colCost, y + 14f, paint)
                    canvas.drawText("₹${String.format(Locale.getDefault(), "%.0f", tx.amountCharged)}", colCharge, y + 14f, paint)

                    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    paint.color = Color.parseColor("#2E7D32")
                    canvas.drawText("₹${String.format(Locale.getDefault(), "%.0f", tx.profit)}", colProfit, y + 14f, paint)

                    y += rowHeight
                }

                paint.color = Color.GRAY
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.ITALIC)
                paint.textSize = 7f
                canvas.drawText("Smart Cashbook system. Total records: ${transactions.size}", margin, pageHeight - 20f, paint)
                
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                paint.textAlign = Paint.Align.RIGHT
                canvas.drawText("Page ${pageNumber + 1} of $totalPages", pageWidth - margin, pageHeight - 20f, paint)
                paint.textAlign = Paint.Align.LEFT

                pdfDocument.finishPage(page)
            }

            FileOutputStream(file).use { out ->
                pdfDocument.writeTo(out)
            }
            return file
        } catch (e: Exception) {
            Log.e("PdfExporter", "Failed to generate transactions PDF", e)
            return null
        } finally {
            pdfDocument.close()
        }
    }
}
