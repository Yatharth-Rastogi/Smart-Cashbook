package com.example.ui.screens

import android.app.DatePickerDialog
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.models.Expense
import com.example.data.models.Transaction
import com.example.ui.viewmodel.CscViewModel
import com.example.ui.viewmodel.DateFilterType
import com.example.utils.CSVExporter
import com.example.utils.PdfExporter
import java.io.File
import java.text.SimpleDateFormat
import java.util.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType

@Composable
fun AnalyticsScreen(viewModel: CscViewModel) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val transactions by viewModel.transactions.collectAsState()
    val expenses by viewModel.expenses.collectAsState()

    // Independent date filter state for Analytics (persisted in ViewModel)
    val selectedFilter by viewModel.reportsSelectedFilter.collectAsState()
    val customStartDate by viewModel.reportsCustomStartDate.collectAsState()
    val customEndDate by viewModel.reportsCustomEndDate.collectAsState()

    // Date display formatting
    val sdfDisplay = remember { SimpleDateFormat("dd MMM yyyy", Locale.getDefault()) }
    val displayStart = customStartDate?.let { sdfDisplay.format(Date(it)) } ?: "Start Date"
    val displayEnd = customEndDate?.let { sdfDisplay.format(Date(it)) } ?: "End Date"

    // Filter transactions in memory
    val calendar = Calendar.getInstance()
    calendar.set(Calendar.HOUR_OF_DAY, 0)
    calendar.set(Calendar.MINUTE, 0)
    calendar.set(Calendar.SECOND, 0)
    calendar.set(Calendar.MILLISECOND, 0)
    val todayStart = calendar.timeInMillis
    val todayEnd = todayStart + 24 * 60 * 60 * 1000L - 1

    val filteredList = remember(transactions, selectedFilter, customStartDate, customEndDate) {
        transactions.filter { tx ->
            when (selectedFilter) {
                DateFilterType.TODAY -> tx.date in todayStart..todayEnd
                DateFilterType.YESTERDAY -> {
                    val yesterdayStart = todayStart - 24 * 60 * 60 * 1000L
                    val yesterdayEnd = todayStart - 1
                    tx.date in yesterdayStart..yesterdayEnd
                }
                DateFilterType.THIS_WEEK -> tx.date >= todayStart - 6 * 24 * 60 * 60 * 1000L
                DateFilterType.THIS_MONTH -> tx.date >= todayStart - 29 * 24 * 60 * 60 * 1000L
                DateFilterType.THIS_YEAR -> {
                    val cal = Calendar.getInstance()
                    cal.set(Calendar.DAY_OF_YEAR, 1)
                    cal.set(Calendar.HOUR_OF_DAY, 0)
                    cal.set(Calendar.MINUTE, 0)
                    cal.set(Calendar.SECOND, 0)
                    cal.set(Calendar.MILLISECOND, 0)
                    tx.date >= cal.timeInMillis
                }
                DateFilterType.CUSTOM -> {
                    val s = customStartDate ?: 0L
                    val e = if (customEndDate != null) customEndDate!! + 24 * 60 * 60 * 1000L - 1 else Long.MAX_VALUE
                    tx.date in s..e
                }
                else -> true
            }
        }.sortedByDescending { it.date }
    }

    val filteredExpenses = remember(expenses, selectedFilter, customStartDate, customEndDate) {
        expenses.filter { exp ->
            when (selectedFilter) {
                DateFilterType.TODAY -> exp.date in todayStart..todayEnd
                DateFilterType.YESTERDAY -> {
                    val yesterdayStart = todayStart - 24 * 60 * 60 * 1000L
                    val yesterdayEnd = todayStart - 1
                    exp.date in yesterdayStart..yesterdayEnd
                }
                DateFilterType.THIS_WEEK -> exp.date >= todayStart - 6 * 24 * 60 * 60 * 1000L
                DateFilterType.THIS_MONTH -> exp.date >= todayStart - 29 * 24 * 60 * 60 * 1000L
                DateFilterType.THIS_YEAR -> {
                    val cal = Calendar.getInstance()
                    cal.set(Calendar.DAY_OF_YEAR, 1)
                    cal.set(Calendar.HOUR_OF_DAY, 0)
                    cal.set(Calendar.MINUTE, 0)
                    cal.set(Calendar.SECOND, 0)
                    cal.set(Calendar.MILLISECOND, 0)
                    exp.date >= cal.timeInMillis
                }
                DateFilterType.CUSTOM -> {
                    val s = customStartDate ?: 0L
                    val e = if (customEndDate != null) customEndDate!! + 24 * 60 * 60 * 1000L - 1 else Long.MAX_VALUE
                    exp.date in s..e
                }
                else -> true
            }
        }.sortedByDescending { it.date }
    }

    // Calculations
    val turnoverBilling = filteredList.sumOf { it.amountCharged }
    val serviceCost = filteredList.sumOf { it.serviceCost }
    val netProfit = turnoverBilling - serviceCost
    val profitMargin = if (turnoverBilling > 0) (netProfit / turnoverBilling) * 100.0 else 0.0
    val avgTicketSize = if (filteredList.isNotEmpty()) turnoverBilling / filteredList.size else 0.0

    val cashAmount = filteredList.filter { it.paymentMode.equals("Cash", true) }.sumOf { it.amountCharged }
    val upiAmount = filteredList.filter { it.paymentMode.equals("Online", true) }.sumOf { it.amountCharged }
    val cashPct = if (turnoverBilling > 0) (cashAmount / turnoverBilling) * 100.0 else 0.0
    val upiPct = if (turnoverBilling > 0) (upiAmount / turnoverBilling) * 100.0 else 0.0

    val selectedTabIndex by viewModel.reportsSelectedTabIndex.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Modern responsive segmented tab selector for Analytics
        val isDark = MaterialTheme.colorScheme.background == Color(0xFF090D16)
        val activeBgColor = if (isDark) Color(0xFF1E293B) else Color.White
        val activeContentColor = if (isDark) Color(0xFF38BDF8) else Color(0xFF2563EB)
        val inactiveContentColor = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .height(IntrinsicSize.Min)
                .clip(RoundedCornerShape(14.dp))
                .background(
                    color = if (isDark) Color(0xFF0F1420) else Color(0xFFF1F5F9),
                    shape = RoundedCornerShape(14.dp)
                )
                .border(
                    width = 1.dp,
                    color = if (isDark) Color(0xFF1E283E) else Color(0xFFE2E8F0),
                    shape = RoundedCornerShape(14.dp)
                )
                .padding(4.dp)
        ) {
            val analyticsTabs = listOf(
                Pair("Cashbook", Icons.Default.ReceiptLong),
                Pair("Daily Entries", Icons.Default.AutoGraph)
            )
            analyticsTabs.forEachIndexed { index, (title, icon) ->
                val isSelected = selectedTabIndex == index
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .defaultMinSize(minHeight = 42.dp)
                        .shadow(
                            elevation = if (isSelected) 2.dp else 0.dp,
                            shape = RoundedCornerShape(10.dp),
                            clip = true
                        )
                        .background(if (isSelected) activeBgColor else Color.Transparent)
                        .clickable { viewModel.reportsSelectedTabIndex.value = index }
                        .padding(vertical = 8.dp, horizontal = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (isSelected) activeContentColor else inactiveContentColor,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = title,
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) activeContentColor else inactiveContentColor,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        if (selectedTabIndex == 0) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
        // 1. FINANCIAL STATEMENTS & ANALYTICS HEADER CARD
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Default.ReceiptLong,
                        contentDescription = null,
                        tint = Color(0xFF3B82F6), // Accent Blue
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Financial Statements & Analytics",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            color = MaterialTheme.colorScheme.onSurface // Premium Deep Slate
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }

                Text(
                    text = "Generate daily balance sheets, profit audits, and custom ledger PDFs.",
                    style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant) // Soft slate helper description with higher legibility
                )

                // Date Filter Tab Selectors (iOS Style Segment Control)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .background(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f), // More premium and translucent
                            shape = RoundedCornerShape(14.dp)
                        )
                        .border(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f),
                            shape = RoundedCornerShape(14.dp)
                        )
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val filters = listOf(
                        Triple("All", DateFilterType.ALL, null),
                        Triple("Today", DateFilterType.TODAY, null),
                        Triple("Yesterday", DateFilterType.YESTERDAY, null),
                        Triple("Weekly", DateFilterType.THIS_WEEK, null),
                        Triple("Monthly", DateFilterType.THIS_MONTH, null),
                        Triple("Yearly", DateFilterType.THIS_YEAR, null),
                        Triple("Custom", DateFilterType.CUSTOM, null)
                    )

                    filters.forEach { (label, type, _) ->
                        val isSelected = selectedFilter == type
                        val bg = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent
                        val tc = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant

                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(bg)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {
                                    viewModel.reportsSelectedFilter.value = type
                                }
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = tc
                            )
                        }
                    }
                }

                // If CUSTOM filter selected, show date pickers
                if (selectedFilter == DateFilterType.CUSTOM) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val cal = Calendar.getInstance()
                                DatePickerDialog(
                                    context,
                                    { _, y, m, d ->
                                        val selectedCal = Calendar.getInstance().apply { set(y, m, d, 0, 0, 0) }
                                        viewModel.reportsCustomStartDate.value = selectedCal.timeInMillis
                                    },
                                    cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)
                                ).show()
                            },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.DateRange, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(displayStart, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }

                        OutlinedButton(
                            onClick = {
                                val cal = Calendar.getInstance()
                                DatePickerDialog(
                                    context,
                                    { _, y, m, d ->
                                        val selectedCal = Calendar.getInstance().apply { set(y, m, d, 23, 59, 59) }
                                        viewModel.reportsCustomEndDate.value = selectedCal.timeInMillis
                                    },
                                    cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)
                                ).show()
                            },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.DateRange, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(displayEnd, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }

                // Export Buttons
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val stackExportButtons = maxWidth < 290.dp
                    val exportBtnPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)

                    val printPdfAction: () -> Unit = {
                        if (filteredList.isEmpty()) {
                            Toast.makeText(context, "No transactions to print", Toast.LENGTH_SHORT).show()
                        } else {
                            val label = selectedFilter.name
                            val file = PdfExporter.exportToPdf(context, filteredList, label)
                            if (file != null) {
                                shareFile(context, file, "application/pdf")
                            } else {
                                Toast.makeText(context, "Failed to generate PDF", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }

                    val exportCsvAction: () -> Unit = {
                        if (filteredList.isEmpty()) {
                            Toast.makeText(context, "No transactions to export", Toast.LENGTH_SHORT).show()
                        } else {
                            val label = selectedFilter.name
                            val file = CSVExporter.exportToCSV(context, filteredList, label)
                            if (file != null) {
                                shareFile(context, file, "text/csv")
                            } else {
                                Toast.makeText(context, "Failed to generate Excel file", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }

                    if (stackExportButtons) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = printPdfAction,
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2563EB)),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = exportBtnPadding,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("PRINT PDF", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(
                                onClick = exportCsvAction,
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = exportBtnPadding,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Default.TableChart, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Export Excel", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = printPdfAction,
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2563EB)),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = exportBtnPadding,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("PRINT PDF", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }

                            OutlinedButton(
                                onClick = exportCsvAction,
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = exportBtnPadding,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.TableChart, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Export Excel", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }

        // 2. METRICS ROW (SCROLLABLE OR GRID)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // TURNOVER BILLING
            MetricCard(
                title = "TURNOVER BILLING",
                value = if (turnoverBilling == 0.0) "₹0" else "₹${String.format(Locale.US, "%.0f", turnoverBilling)}",
                subtext = "Gross cash in-flow",
                color = Color(0xFF6366F1) // Vibrant Premium Indigo
            )

            // SERVICE COSTS
            MetricCard(
                title = "SERVICE COSTS",
                value = if (serviceCost == 0.0) "₹0" else "₹${String.format(Locale.US, "%.0f", serviceCost)}",
                subtext = "Direct service costs",
                color = Color(0xFFF59E0B) // Amber
            )

            // NET PROFIT
            MetricCard(
                title = "NET PROFIT",
                value = if (netProfit == 0.0) "₹0" else "₹${String.format(Locale.US, "%.0f", netProfit)}",
                subtext = "Profit margin: ${String.format(Locale.US, "%.0f", profitMargin)}%",
                color = Color(0xFF10B981) // Emerald green
            )

            // AVG TICKET SIZE
            MetricCard(
                title = "AVG TICKET SIZE",
                value = if (avgTicketSize == 0.0) "₹0" else "₹${String.format(Locale.US, "%.0f", avgTicketSize)}",
                subtext = "Per transaction average",
                color = Color(0xFF3B82F6) // Accent Blue
            )

            // PAYMENT SPLIT
            val cashAmountVal = filteredList.filter { it.paymentMode.equals("Cash", true) }.sumOf { it.amountCharged }
            val onlineAmountVal = turnoverBilling - cashAmountVal
            val cashPctVal = if (turnoverBilling > 0) (cashAmountVal / turnoverBilling) * 100.0 else 0.0
            val onlinePctVal = if (turnoverBilling > 0) (onlineAmountVal / turnoverBilling) * 100.0 else 0.0

            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .width(185.dp)
                    .defaultMinSize(minHeight = 115.dp)
                    .fillMaxHeight()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "PAYMENT SPLIT",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF475569),
                        letterSpacing = 0.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(Color(0xFFF97316)))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Cash", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text("${String.format(Locale.US, "%.0f", cashPctVal)}%", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                        
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(Color(0xFF3B82F6)))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Online/Net Banking", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text("${String.format(Locale.US, "%.0f", onlinePctVal)}%", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }

                    // Progress Track Bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(Color(0xFFE2E8F0))
                    ) {
                        if (turnoverBilling > 0) {
                            val cashWeight = (cashPctVal / 100f).toFloat().coerceIn(0f, 1f)
                            val onlineWeight = (onlinePctVal / 100f).toFloat().coerceIn(0f, 1f)
                            if (cashWeight > 0) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .weight(cashWeight)
                                        .background(Color(0xFFF97316))
                                )
                            }
                            if (onlineWeight > 0) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .weight(onlineWeight)
                                        .background(Color(0xFF3B82F6))
                                )
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color(0xFFE2E8F0))
                            )
                        }
                    }
                }
            }
        }

        // 3. CHARTS GRID (TREND + REVENUE DONUT)
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Trend Chart
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.TrendingUp,
                            contentDescription = null,
                            tint = Color(0xFF10B981), // Emerald
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "EARNINGS & COST MARGINS TREND",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Text(
                        text = "Chronological mapping of gross billing versus net profit",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    if (filteredList.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("No data to plot", color = Color(0xFF94A3B8), fontSize = 12.sp)
                        }
                    } else {
                        // Aggregate points
                        val groupedByDate = filteredList.groupBy {
                            val sdf = SimpleDateFormat("dd MMM", Locale.getDefault())
                            sdf.format(Date(it.date))
                        }.map { (label, txs) ->
                            val gross = txs.sumOf { it.amountCharged }
                            val profit = txs.sumOf { it.profit }
                            val timestamp = txs.maxOf { it.date }
                            Triple(label, gross, profit) to timestamp
                        }.sortedBy { it.second }.map { it.first }

                        // Draw Custom Canvas Chart
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp)
                                .padding(horizontal = 8.dp)
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val width = size.width
                                val height = size.height
                                val paddingLeft = 35f
                                val paddingRight = 10f
                                val paddingTop = 10f
                                val paddingBottom = 25f

                                val chartWidth = width - paddingLeft - paddingRight
                                val chartHeight = height - paddingTop - paddingBottom

                                // Draw baseline
                                drawLine(
                                    color = Color(0xFFE2E8F0),
                                    start = Offset(paddingLeft, height - paddingBottom),
                                    end = Offset(width - paddingRight, height - paddingBottom),
                                    strokeWidth = 1f
                                )

                                if (groupedByDate.isNotEmpty()) {
                                    val maxVal = maxOf(
                                        groupedByDate.maxOf { it.second }.toFloat(),
                                        100f
                                    ) * 1.15f // 15% padding at top

                                    val pointsCount = groupedByDate.size
                                    val stepX = if (pointsCount > 1) chartWidth / (pointsCount - 1) else chartWidth

                                    // Draw Gridlines and Y Labels
                                    val gridCount = 4
                                    for (i in 0..gridCount) {
                                        val yVal = (maxVal / gridCount) * i
                                        val yPos = height - paddingBottom - (yVal / maxVal) * chartHeight
                                        drawLine(
                                            color = Color(0xFFF1F5F9),
                                            start = Offset(paddingLeft, yPos),
                                            end = Offset(width - paddingRight, yPos),
                                            strokeWidth = 1f
                                        )
                                    }

                                    // Draw line paths
                                    var lastGrossOffset: Offset? = null
                                    var lastProfitOffset: Offset? = null

                                    groupedByDate.forEachIndexed { idx, item ->
                                        val x = paddingLeft + idx * stepX
                                        val yGross = height - paddingBottom - ((item.second.toFloat() / maxVal) * chartHeight)
                                        val yProfit = height - paddingBottom - ((item.third.toFloat() / maxVal) * chartHeight)

                                        val grossOffset = Offset(x, yGross)
                                        val profitOffset = Offset(x, yProfit)

                                        // Draw dots
                                        drawCircle(color = Color(0xFF4F46E5), radius = 5f, center = grossOffset)
                                        drawCircle(color = Color(0xFF10B981), radius = 5f, center = profitOffset)

                                        // Connect lines
                                        if (lastGrossOffset != null) {
                                            drawLine(
                                                color = Color(0xFF4F46E5),
                                                start = lastGrossOffset!!,
                                                end = grossOffset,
                                                strokeWidth = 3f
                                            )
                                        }
                                        if (lastProfitOffset != null) {
                                            drawLine(
                                                color = Color(0xFF10B981),
                                                start = lastProfitOffset!!,
                                                end = profitOffset,
                                                strokeWidth = 3f
                                            )
                                        }

                                        lastGrossOffset = grossOffset
                                        lastProfitOffset = profitOffset
                                    }
                                }
                             }
                         }

                        // Labels below chart
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            val groupedByDate = filteredList.groupBy {
                                val sdf = SimpleDateFormat("dd MMM", Locale.getDefault())
                                sdf.format(Date(it.date))
                            }.map { (label, txs) -> label to txs.maxOf { it.date } }.sortedBy { it.second }.map { it.first }

                            if (groupedByDate.isNotEmpty()) {
                                Text(groupedByDate.first(), fontSize = 9.sp, color = Color(0xFF475569))
                                if (groupedByDate.size > 2) {
                                    Text(groupedByDate[groupedByDate.size / 2], fontSize = 9.sp, color = Color(0xFF475569))
                                }
                                Text(groupedByDate.last(), fontSize = 9.sp, color = Color(0xFF475569))
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        // Legend indicators
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(Color(0xFF4F46E5)))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Gross Billing", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = Color(0xFF475569))
                            }
                            Spacer(modifier = Modifier.width(20.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(Color(0xFF10B981)))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Net Profit", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = Color(0xFF475569))
                            }
                        }
                    }
                }
            }

            // Donut Chart
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.PieChart,
                            contentDescription = null,
                            tint = Color(0xFF6366F1), // Indigo
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "SERVICE REVENUE VOLUME",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Text(
                        text = "Service share of overall business turnover",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    if (filteredList.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("No service volume data", color = Color(0xFF94A3B8), fontSize = 12.sp)
                        }
                    } else {
                        // Aggregate and find top services
                        val serviceTotals = filteredList.groupBy { it.serviceName }
                            .map { (name, txs) -> name to txs.sumOf { it.amountCharged } }
                            .sortedByDescending { it.second }

                        val topServices = serviceTotals.take(3)
                        val othersSum = serviceTotals.drop(3).sumOf { it.second }
                        val chartSlices = topServices.toMutableList()
                        if (othersSum > 0.0) {
                            chartSlices.add("Others" to othersSum)
                        }

                        val colors = listOf(
                            Color(0xFF6366F1), // Indigo
                            Color(0xFF10B981), // Emerald
                            Color(0xFF0EA5E9), // Sky Blue
                            Color(0xFFF59E0B), // Amber
                            Color(0xFF8B5CF6)  // Purple
                        )

                        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                            val stackDonutLayout = maxWidth < 330.dp

                            val donutBox: @Composable () -> Unit = {
                                Box(
                                    modifier = Modifier
                                        .size(if (stackDonutLayout) 124.dp else 120.dp)
                                        .padding(8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Canvas(modifier = Modifier.fillMaxSize()) {
                                        var startAngle = -90f
                                        val total = chartSlices.sumOf { it.second }.toFloat()

                                        chartSlices.forEachIndexed { index, (_, value) ->
                                            val sweep = (value.toFloat() / total) * 360f
                                            drawArc(
                                                color = colors[index % colors.size],
                                                startAngle = startAngle,
                                                sweepAngle = sweep,
                                                useCenter = false,
                                                style = Stroke(width = 28f, cap = StrokeCap.Butt)
                                            )
                                            startAngle += sweep
                                        }
                                    }

                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier.padding(horizontal = 18.dp)
                                    ) {
                                        Text(
                                            "INCOME",
                                            fontSize = 9.sp,
                                            maxLines = 1,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "₹${String.format(Locale.US, "%.0f", turnoverBilling)}",
                                            fontSize = 13.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }

                            val legendsColumn: @Composable (Modifier) -> Unit = { legModifier ->
                                Column(
                                    modifier = legModifier,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    chartSlices.forEachIndexed { index, (name, value) ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(
                                                modifier = Modifier.weight(1f),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(8.dp)
                                                        .clip(CircleShape)
                                                        .background(colors[index % colors.size])
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = name,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Text(
                                                text = "₹${String.format(Locale.US, "%.0f", value)}",
                                                fontSize = 11.sp,
                                                maxLines = 1,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }

                            if (stackDonutLayout) {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    donutBox()
                                    legendsColumn(Modifier.fillMaxWidth())
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                                ) {
                                    donutBox()
                                    legendsColumn(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }

        // 4. SERVICE PERFORMANCE AUDIT CARD
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Analytics,
                        contentDescription = null,
                        tint = Color(0xFFF59E0B), // Amber
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Service Performance Audit Card",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Text(
                    text = "Summary of transactions, revenues, and net profit organized by service type.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(16.dp))

                if (filteredList.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(120.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("No audit data available", color = Color(0xFF94A3B8), fontSize = 12.sp)
                    }
                } else {
                    val serviceAudits = filteredList.groupBy { it.serviceName }
                        .map { (name, txs) ->
                            val volume = txs.size
                            val gross = txs.sumOf { it.amountCharged }
                            val profit = txs.sumOf { it.profit }
                            val cost = txs.sumOf { it.serviceCost }
                            val contrib = if (netProfit > 0) (profit / netProfit) * 100.0 else 0.0
                            ServiceAuditRow(name, volume, gross, profit, cost, contrib)
                        }.sortedByDescending { it.profit }

                    // Horizontal scrolling container for complete wide table visibility on all devices
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        // Table Header
                        Row(
                            modifier = Modifier
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("SERVICE NAME", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(150.dp))
                            Text("VOLUME", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(70.dp), textAlign = TextAlign.Center)
                            Text("GROSS INCOME", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(110.dp), textAlign = TextAlign.End)
                            Text("NET PROFIT", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(110.dp), textAlign = TextAlign.End)
                            Text("EST. COST", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(100.dp), textAlign = TextAlign.End)
                            Text("PROFIT CONTRIB.", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(120.dp), textAlign = TextAlign.Center)
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        // Audit Rows
                        serviceAudits.forEachIndexed { index, audit ->
                            Row(
                                modifier = Modifier
                                    .padding(horizontal = 8.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(audit.name, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.width(150.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${audit.volume} times", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(70.dp), textAlign = TextAlign.Center)
                                Text("₹${String.format(Locale.US, "%.0f", audit.gross)}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.width(110.dp), textAlign = TextAlign.End)
                                Text("₹${String.format(Locale.US, "%.0f", audit.profit)}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF10B981), modifier = Modifier.width(110.dp), textAlign = TextAlign.End)
                                Text("₹${String.format(Locale.US, "%.0f", audit.cost)}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(100.dp), textAlign = TextAlign.End)
                                
                                // Sleek contribution progress bar + percent
                                Row(
                                    modifier = Modifier.width(120.dp).padding(horizontal = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    val progress = (audit.contribution / 100.0).toFloat().coerceIn(0f, 1f)
                                    LinearProgressIndicator(
                                        progress = progress,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(5.dp)
                                            .clip(RoundedCornerShape(3.dp)),
                                        color = Color(0xFF10B981),
                                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("${String.format(Locale.US, "%.0f", audit.contribution)}%", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
            }
        }
    }
} else {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            PremiumBudgetTrackerCard(viewModel)
            ExpenseAnalyticsTab(viewModel, filteredExpenses)
            DailyEntriesExportCard(viewModel)
        }
    }
}
}

@Composable
fun MetricCard(
    title: String,
    value: String,
    subtext: String,
    color: Color,
    action: (@Composable () -> Unit)? = null
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .width(165.dp)
            .defaultMinSize(minHeight = 115.dp)
            .fillMaxHeight()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    letterSpacing = 0.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (action != null) {
                    action()
                }
            }
            Column {
                Text(
                    text = value,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = color
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = subtext,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 12.sp
                )
            }
        }
    }
}

data class ServiceAuditRow(
    val name: String,
    val volume: Int,
    val gross: Double,
    val profit: Double,
    val cost: Double,
    val contribution: Double
)

@Composable
fun PremiumBudgetTrackerCard(viewModel: CscViewModel) {
    val monthlyBudget by viewModel.monthlyBudget.collectAsState()
    val expenses by viewModel.expenses.collectAsState()
    val totalSpent = expenses.filter { !it.isIncome }.sumOf { it.amount }
    val budgetSet = monthlyBudget > 0.0
    val remaining = if (budgetSet) monthlyBudget - totalSpent else 0.0
    val progress = if (budgetSet && monthlyBudget > 0.0) (totalSpent / monthlyBudget).toFloat().coerceIn(0f, 1f) else 0f

    var showBudgetDialog by remember { mutableStateOf(false) }
    var budgetInput by remember { mutableStateOf("") }

    if (showBudgetDialog) {
        val focusManager = LocalFocusManager.current
        val handleSaveBudget = {
            val amt = budgetInput.toDoubleOrNull() ?: 0.0
            viewModel.updateMonthlyBudget(amt)
            showBudgetDialog = false
        }

        AlertDialog(
            onDismissRequest = { showBudgetDialog = false },
            title = { 
                Text(
                    "Set Monthly Budget", 
                    fontWeight = FontWeight.Bold, 
                    fontSize = 18.sp, 
                    color = MaterialTheme.colorScheme.primary
                ) 
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Track your monthly expenses automatically.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedTextField(
                        value = budgetInput,
                        onValueChange = { budgetInput = it },
                        label = { Text("Budget Amount (₹)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = {
                            focusManager.clearFocus()
                            handleSaveBudget()
                        }),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 52.dp),
                        textStyle = LocalTextStyle.current.copy(lineHeight = 22.sp)
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = handleSaveBudget,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    Text("Save Budget", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { showBudgetDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
        ),
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.AccountBalanceWallet,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Monthly Budget Tracker",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Expense monitor",
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                IconButton(
                    onClick = {
                        budgetInput = if (monthlyBudget > 0) monthlyBudget.toInt().toString() else ""
                        showBudgetDialog = true
                    }
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = "Set Budget",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("SPENT", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant, letterSpacing = 1.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        "₹${String.format(Locale.getDefault(), "%.0f", totalSpent)}", 
                        fontWeight = FontWeight.Black, 
                        fontSize = 18.sp,
                        color = if (budgetSet && totalSpent > monthlyBudget) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1.2f)
                        .fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("BUDGET LIMIT", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant, letterSpacing = 1.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        if (budgetSet) "₹${String.format(Locale.getDefault(), "%.0f", monthlyBudget)}" else "Not Configured",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 15.sp,
                        color = if (budgetSet) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("REMAINING", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant, letterSpacing = 1.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        if (budgetSet) "₹${String.format(Locale.getDefault(), "%.0f", remaining)}" else "—",
                        fontWeight = FontWeight.Black,
                        fontSize = 18.sp,
                        color = if (remaining < 0) MaterialTheme.colorScheme.error else Color(0xFF10B981),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (budgetSet) {
                Spacer(modifier = Modifier.height(16.dp))

                val progressColor = if (progress >= 1f) {
                    MaterialTheme.colorScheme.error
                } else if (progress > 0.85f) {
                    Color(0xFFFBC02D)
                } else {
                    MaterialTheme.colorScheme.primary
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        LinearProgressIndicator(
                            progress = progress,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                                .clip(RoundedCornerShape(5.dp)),
                            color = progressColor,
                            trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${String.format(Locale.getDefault(), "%.0f", progress * 100)}% of limit consumed",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                            color = if (progress >= 1f) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (progress >= 1f) {
                            Text(
                                "Overbudget limit!",
                                fontSize = 10.sp,
                                maxLines = 1,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.error
                            )
                        } else {
                            Text(
                                "Within budget limits",
                                fontSize = 10.sp,
                                maxLines = 1,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF10B981)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ExpenseAnalyticsTab(viewModel: CscViewModel, filteredExpenses: List<Expense>) {
    val monthlyBudget by viewModel.monthlyBudget.collectAsState()
    var subTabSelection by remember { mutableStateOf(0) } // 0: Overview, 1: Expenses, 2: Income

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Analytics,
                    contentDescription = "Daily Entries Analytics",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Daily Entries Analytics",
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 15.sp
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Sub-tab selectors (Overview, Expenses, Income)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
                    .background(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(12.dp)
                    )
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                val subTabs = listOf(
                    Triple("Overview", 0, Icons.Default.PieChart),
                    Triple("Expenses", 1, Icons.Default.TrendingDown),
                    Triple("Income", 2, Icons.Default.TrendingUp)
                )
                subTabs.forEach { (title, idx, icon) ->
                    val isSel = subTabSelection == idx
                    val bg = if (isSel) MaterialTheme.colorScheme.primary else Color.Transparent
                    val tc = if (isSel) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                    
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .defaultMinSize(minHeight = 38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(bg)
                            .clickable { subTabSelection = idx }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = tc,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = title,
                                fontSize = 11.sp,
                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                color = tc
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            when (subTabSelection) {
                0 -> { // Overview Tab
                    val totalSpent = filteredExpenses.filter { !it.isIncome }.sumOf { it.amount }
                    val totalEarned = filteredExpenses.filter { it.isIncome }.sumOf { it.amount }
                    val netBalance = totalEarned - totalSpent
                    val expenseCount = filteredExpenses.filter { !it.isIncome }.size
                    val incomeCount = filteredExpenses.filter { it.isIncome }.size

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Earned Card
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .background(color = Color(0xFF10B981).copy(alpha = 0.08f), shape = RoundedCornerShape(12.dp))
                                .border(1.dp, Color(0xFF10B981).copy(alpha = 0.15f), shape = RoundedCornerShape(12.dp))
                                .padding(vertical = 12.dp, horizontal = 12.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.TrendingUp, contentDescription = null, tint = Color(0xFF10B981), modifier = Modifier.size(12.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Total Income", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF10B981), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text("₹${String.format(Locale.getDefault(), "%.0f", totalEarned)}", fontWeight = FontWeight.Black, fontSize = 18.sp, color = Color(0xFF10B981), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("$incomeCount items", fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        // Spent Card
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .background(color = MaterialTheme.colorScheme.error.copy(alpha = 0.08f), shape = RoundedCornerShape(12.dp))
                                .border(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.15f), shape = RoundedCornerShape(12.dp))
                                .padding(vertical = 12.dp, horizontal = 12.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.TrendingDown, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(12.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Total Expense", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text("₹${String.format(Locale.getDefault(), "%.0f", totalSpent)}", fontWeight = FontWeight.Black, fontSize = 18.sp, color = MaterialTheme.colorScheme.error, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("$expenseCount items", fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Net Balance Banner
                    val isProfit = netBalance >= 0
                    val balanceBgColor = if (isProfit) Color(0xFF10B981).copy(alpha = 0.05f) else MaterialTheme.colorScheme.error.copy(alpha = 0.05f)
                    val balanceBorderColor = if (isProfit) Color(0xFF10B981).copy(alpha = 0.12f) else MaterialTheme.colorScheme.error.copy(alpha = 0.12f)
                    val balanceTextColor = if (isProfit) Color(0xFF10B981) else MaterialTheme.colorScheme.error

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(color = balanceBgColor, shape = RoundedCornerShape(12.dp))
                            .border(1.dp, balanceBorderColor, shape = RoundedCornerShape(12.dp))
                            .padding(vertical = 12.dp, horizontal = 16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Net Balance",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = (if (isProfit) "+" else "") + "₹${String.format(Locale.getDefault(), "%.0f", netBalance)}",
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Black,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = balanceTextColor
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(balanceTextColor.copy(alpha = 0.12f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isProfit) Icons.Default.TrendingUp else Icons.Default.TrendingDown,
                                    contentDescription = null,
                                    tint = balanceTextColor,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    val totalCombined = totalEarned + totalSpent
                    val earnedRatio = if (totalCombined > 0) (totalEarned / totalCombined).toFloat() else 0f
                    val spentRatio = if (totalCombined > 0) (totalSpent / totalCombined).toFloat() else 0f

                    if (totalCombined > 0) {
                        Spacer(modifier = Modifier.height(16.dp))
                        Text("Income vs Expense Proportion", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(12.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            if (earnedRatio > 0f) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .weight(earnedRatio.coerceAtLeast(0.01f))
                                        .background(Color(0xFF10B981))
                                )
                            }
                            if (spentRatio > 0f) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .weight(spentRatio.coerceAtLeast(0.01f))
                                        .background(MaterialTheme.colorScheme.error)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Income: ${String.format(Locale.getDefault(), "%.0f", earnedRatio * 100)}%", fontSize = 9.sp, color = Color(0xFF10B981), fontWeight = FontWeight.Bold)
                            Text("Expense: ${String.format(Locale.getDefault(), "%.0f", spentRatio * 100)}%", fontSize = 9.sp, color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Spacer(modifier = Modifier.height(16.dp))
                        Box(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                            Text("No daily entries recorded for this filter.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }

                1 -> { // Expenses Tab
                    val totalSpent = filteredExpenses.filter { !it.isIncome }.sumOf { it.amount }
                    val expenseCount = filteredExpenses.filter { !it.isIncome }.size
                    val avg = if (expenseCount > 0) totalSpent / expenseCount else 0.0

                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        val isNarrow = maxWidth < 310.dp
                        val valueFont = if (isNarrow) 15.sp else 17.sp
                        val cardHorizPadding = if (isNarrow) 8.dp else 10.dp

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .background(color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.12f), shape = RoundedCornerShape(12.dp))
                                    .padding(vertical = 10.dp, horizontal = cardHorizPadding),
                                verticalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Total Spent", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                Spacer(modifier = Modifier.height(4.dp))
                                Text("₹${String.format(Locale.getDefault(), "%.0f", totalSpent)}", fontWeight = FontWeight.Black, fontSize = valueFont, color = MaterialTheme.colorScheme.error, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .background(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), shape = RoundedCornerShape(12.dp))
                                    .padding(vertical = 10.dp, horizontal = cardHorizPadding),
                                verticalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Avg / Item", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                Spacer(modifier = Modifier.height(4.dp))
                                Text("₹${String.format(Locale.getDefault(), "%.1f", avg)}", fontWeight = FontWeight.Bold, fontSize = valueFont, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                            Column(
                                modifier = Modifier
                                    .weight(0.85f)
                                    .fillMaxHeight()
                                    .background(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), shape = RoundedCornerShape(12.dp))
                                    .padding(vertical = 10.dp, horizontal = cardHorizPadding),
                                horizontalAlignment = Alignment.End,
                                verticalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Items", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                Spacer(modifier = Modifier.height(4.dp))
                                Text("${expenseCount}", fontWeight = FontWeight.Bold, fontSize = valueFont, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    Spacer(modifier = Modifier.height(14.dp))

                    Text("Category Wise Distribution", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                    Spacer(modifier = Modifier.height(10.dp))

                    if (expenseCount == 0) {
                        Box(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                            Text("No expenses recorded for this filter.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        }
                    } else {
                        val sortedCategories = filteredExpenses.filter { !it.isIncome }.groupBy { it.category.trim() }
                            .map { (category, list) ->
                                val amount = list.sumOf { it.amount }
                                val icon = list.firstOrNull()?.iconName ?: viewModel.getAutoIconForExpense(category)
                                category to (amount to icon)
                            }
                            .sortedByDescending { it.second.first }

                        val topCategories = if (sortedCategories.size <= 4) {
                            sortedCategories
                        } else {
                            val top3 = sortedCategories.take(3)
                            val remainingAmount = sortedCategories.drop(3).sumOf { it.second.first }
                            top3 + listOf("Others" to (remainingAmount to "Others"))
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            topCategories.forEach { (categoryName, details) ->
                                val amount = details.first
                                val iconName = details.second
                                val iconVector = getIconVectorForNameReports(iconName)
                                val categoryColor = getColorForIconNameReports(iconName)
                                val ratio = if (totalSpent > 0.0) (amount / totalSpent).toFloat() else 0f

                                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Box(modifier = Modifier.size(32.dp).clip(CircleShape).background(categoryColor.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
                                        Icon(imageVector = iconVector, contentDescription = null, tint = categoryColor, modifier = Modifier.size(16.dp))
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Text(categoryName, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text("₹${String.format(Locale.getDefault(), "%.0f", amount)}", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        Spacer(modifier = Modifier.height(4.dp))
                                        LinearProgressIndicator(progress = ratio, modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)), color = categoryColor, trackColor = categoryColor.copy(alpha = 0.1f))
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text("${String.format(Locale.getDefault(), "%.1f", ratio * 100)}% of total expenses", fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }

                    val budgetSet = monthlyBudget > 0.0
                    if (budgetSet) {
                        Spacer(modifier = Modifier.height(14.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        Spacer(modifier = Modifier.height(10.dp))
                        
                        val isOver = totalSpent > monthlyBudget
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Icon(imageVector = if (isOver) Icons.Default.Warning else Icons.Default.CheckCircle, contentDescription = null, tint = if (isOver) MaterialTheme.colorScheme.error else Color(0xFF10B981), modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isOver) "Over budget by ₹${String.format(Locale.getDefault(), "%.0f", totalSpent - monthlyBudget)}!" else "Expenses are within monthly limits.",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f),
                                color = if (isOver) MaterialTheme.colorScheme.error else Color(0xFF10B981)
                            )
                        }
                    }
                }

                2 -> { // Income Tab
                    val totalEarned = filteredExpenses.filter { it.isIncome }.sumOf { it.amount }
                    val incomeCount = filteredExpenses.filter { it.isIncome }.size
                    val avgIncome = if (incomeCount > 0) totalEarned / incomeCount else 0.0

                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        val isNarrow = maxWidth < 310.dp
                        val valueFont = if (isNarrow) 15.sp else 17.sp
                        val cardHorizPadding = if (isNarrow) 8.dp else 10.dp

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .background(color = Color(0xFF10B981).copy(alpha = 0.12f), shape = RoundedCornerShape(12.dp))
                                    .padding(vertical = 10.dp, horizontal = cardHorizPadding),
                                verticalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Total Income", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF10B981), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                Spacer(modifier = Modifier.height(4.dp))
                                Text("₹${String.format(Locale.getDefault(), "%.0f", totalEarned)}", fontWeight = FontWeight.Black, fontSize = valueFont, color = Color(0xFF10B981), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .background(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), shape = RoundedCornerShape(12.dp))
                                    .padding(vertical = 10.dp, horizontal = cardHorizPadding),
                                verticalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Avg / Item", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                Spacer(modifier = Modifier.height(4.dp))
                                Text("₹${String.format(Locale.getDefault(), "%.1f", avgIncome)}", fontWeight = FontWeight.Bold, fontSize = valueFont, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                            Column(
                                modifier = Modifier
                                    .weight(0.85f)
                                    .fillMaxHeight()
                                    .background(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), shape = RoundedCornerShape(12.dp))
                                    .padding(vertical = 10.dp, horizontal = cardHorizPadding),
                                horizontalAlignment = Alignment.End,
                                verticalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Items", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                Spacer(modifier = Modifier.height(4.dp))
                                Text("${incomeCount}", fontWeight = FontWeight.Bold, fontSize = valueFont, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    Spacer(modifier = Modifier.height(14.dp))

                    Text("Income Source Distribution", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                    Spacer(modifier = Modifier.height(10.dp))

                    if (incomeCount == 0) {
                        Box(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                            Text("No income records recorded for this filter.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        }
                    } else {
                        val sortedCategories = filteredExpenses.filter { it.isIncome }.groupBy { it.category.trim() }
                            .map { (category, list) ->
                                val amount = list.sumOf { it.amount }
                                val icon = list.firstOrNull()?.iconName ?: viewModel.getAutoIconForExpense(category)
                                category to (amount to icon)
                            }
                            .sortedByDescending { it.second.first }

                        val topCategories = if (sortedCategories.size <= 4) {
                            sortedCategories
                        } else {
                            val top3 = sortedCategories.take(3)
                            val remainingAmount = sortedCategories.drop(3).sumOf { it.second.first }
                            top3 + listOf("Others" to (remainingAmount to "Others"))
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            topCategories.forEach { (categoryName, details) ->
                                val amount = details.first
                                val iconName = details.second
                                val iconVector = getIconVectorForNameReports(iconName)
                                val categoryColor = Color(0xFF10B981) // Green for Income
                                val ratio = if (totalEarned > 0.0) (amount / totalEarned).toFloat() else 0f

                                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Box(modifier = Modifier.size(32.dp).clip(CircleShape).background(categoryColor.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
                                        Icon(imageVector = iconVector, contentDescription = null, tint = categoryColor, modifier = Modifier.size(16.dp))
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Text(categoryName, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text("₹${String.format(Locale.getDefault(), "%.0f", amount)}", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        Spacer(modifier = Modifier.height(4.dp))
                                        LinearProgressIndicator(progress = ratio, modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)), color = categoryColor, trackColor = categoryColor.copy(alpha = 0.1f))
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text("${String.format(Locale.getDefault(), "%.1f", ratio * 100)}% of total daily income", fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DailyEntriesExportCard(viewModel: CscViewModel) {
    val expenses by viewModel.expenses.collectAsState()
    val startDate by viewModel.dailyEntriesStartDate.collectAsState()
    val endDate by viewModel.dailyEntriesEndDate.collectAsState()
    val context = LocalContext.current

    val displayStart = startDate?.let { SimpleDateFormat("dd-MM-yyyy", Locale.getDefault()).format(Date(it)) } ?: "Select Start"
    val displayEnd = endDate?.let { SimpleDateFormat("dd-MM-yyyy", Locale.getDefault()).format(Date(it)) } ?: "Select End"

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Share, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Export Daily Entries Reports", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
            Text(
                "Generate and export comprehensive reports for income and expenses.",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            val compactBtnPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        val calendar = Calendar.getInstance()
                        DatePickerDialog(
                            context,
                            { _, year, month, dayOfMonth ->
                                val cal = Calendar.getInstance().apply {
                                    set(year, month, dayOfMonth, 0, 0, 0)
                                }
                                viewModel.dailyEntriesStartDate.value = cal.timeInMillis
                            },
                            calendar.get(Calendar.YEAR),
                            calendar.get(Calendar.MONTH),
                            calendar.get(Calendar.DAY_OF_MONTH)
                        ).show()
                    },
                    contentPadding = compactBtnPadding,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.DateRange, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(displayStart, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }

                OutlinedButton(
                    onClick = {
                        val calendar = Calendar.getInstance()
                        DatePickerDialog(
                            context,
                            { _, year, month, dayOfMonth ->
                                val cal = Calendar.getInstance().apply {
                                    set(year, month, dayOfMonth, 23, 59, 59)
                                }
                                viewModel.dailyEntriesEndDate.value = cal.timeInMillis
                            },
                            calendar.get(Calendar.YEAR),
                            calendar.get(Calendar.MONTH),
                            calendar.get(Calendar.DAY_OF_MONTH)
                        ).show()
                    },
                    contentPadding = compactBtnPadding,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.DateRange, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(displayEnd, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val stackActions = maxWidth < 290.dp

                val exportPdfAction: () -> Unit = {
                    val start = startDate ?: 0L
                    val end = endDate ?: Long.MAX_VALUE
                    val list = expenses.filter { it.date in start..end }
                    if (list.isEmpty()) {
                        Toast.makeText(context, "No entries to export for range.", Toast.LENGTH_SHORT).show()
                    } else {
                        val label = if (startDate != null && endDate != null) "CustomRange" else "AllTime"
                        val file = PdfExporter.exportExpensesToPdf(context, list, label)
                        if (file != null) {
                            shareFile(context, file, "application/pdf")
                        } else {
                            Toast.makeText(context, "Failed to generate PDF.", Toast.LENGTH_SHORT).show()
                        }
                    }
                }

                val exportCsvAction: () -> Unit = {
                    val start = startDate ?: 0L
                    val end = endDate ?: Long.MAX_VALUE
                    val list = expenses.filter { it.date in start..end }
                    if (list.isEmpty()) {
                        Toast.makeText(context, "No entries to export for range.", Toast.LENGTH_SHORT).show()
                    } else {
                        val label = if (startDate != null && endDate != null) "CustomRange" else "AllTime"
                        val file = CSVExporter.exportExpensesToCSV(context, list, label)
                        if (file != null) {
                            shareFile(context, file, "text/csv")
                        } else {
                            Toast.makeText(context, "Failed to generate CSV.", Toast.LENGTH_SHORT).show()
                        }
                    }
                }

                if (stackActions) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = exportPdfAction,
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            contentPadding = compactBtnPadding,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Export PDF", fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Button(
                            onClick = exportCsvAction,
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                            contentPadding = compactBtnPadding,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Export CSV Excel", fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                } else {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = exportPdfAction,
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            contentPadding = compactBtnPadding,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Export PDF", fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }

                        Button(
                            onClick = exportCsvAction,
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                            contentPadding = compactBtnPadding,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Export CSV Excel", fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

private fun getIconVectorForNameReports(iconName: String?): androidx.compose.ui.graphics.vector.ImageVector {
    return when (iconName) {
        "Medical" -> Icons.Default.MedicalServices
        "Groceries" -> Icons.Default.LocalGroceryStore
        "Shopping" -> Icons.Default.ShoppingCart
        "Food" -> Icons.Default.Fastfood
        "Entertainment" -> Icons.Default.SportsEsports
        "Sales" -> Icons.Default.Payments
        "Commission" -> Icons.Default.TrendingUp
        "Service Fee" -> Icons.Default.Build
        "Bonus" -> Icons.Default.Star
        "Paper" -> Icons.Default.Description
        "Ink" -> Icons.Default.Brush
        "Electricity" -> Icons.Default.FlashOn
        "Rent" -> Icons.Default.Home
        "Tea/Snacks" -> Icons.Default.LocalCafe
        "Maintenance" -> Icons.Default.Build
        "Internet" -> Icons.Default.Wifi
        "Courier" -> Icons.Default.LocalPostOffice
        "Salary" -> Icons.Default.People
        "Special" -> Icons.Default.Star
        "Fuel/Travel" -> Icons.Default.DirectionsCar
        "Marketing/Ads" -> Icons.Default.Share
        "Software/SaaS" -> Icons.Default.Computer
        "Tax/Govt Fees" -> Icons.Default.AccountBalance
        "Water/Utilities" -> Icons.Default.LocalDrink
        "Office Hardware" -> Icons.Default.Settings
        "Insurance" -> Icons.Default.Security
        "Education" -> Icons.Default.School
        "Investment" -> Icons.Default.TrendingUp
        "Loan/EMI" -> Icons.Default.CreditCard
        "Stationery" -> Icons.Default.Edit
        "Others" -> Icons.Default.Category
        else -> Icons.Default.Category
    }
}

private fun getColorForIconNameReports(iconName: String?): Color {
    return when (iconName) {
        "Medical" -> Color(0xFFEF4444)      // Vibrant Rose/Red
        "Groceries" -> Color(0xFF10B981)    // Emerald Green
        "Shopping" -> Color(0xFFEC4899)     // Hot Pink
        "Food" -> Color(0xFFF59E0B)         // Amber Orange
        "Entertainment" -> Color(0xFF8B5CF6) // Purple
        "Sales" -> Color(0xFF10B981)         // Green
        "Commission" -> Color(0xFF3B82F6)    // Blue
        "Service Fee" -> Color(0xFF3F51B5)    // Indigo
        "Bonus" -> Color(0xFFFFB300)         // Gold
        "Paper" -> Color(0xFF3F51B5)       // Indigo
        "Ink" -> Color(0xFFE91E63)         // Pink
        "Electricity" -> Color(0xFFFBC02D) // Yellow
        "Rent" -> Color(0xFF4CAF50)        // Green
        "Tea/Snacks" -> Color(0xFFFF9800)  // Orange
        "Maintenance" -> Color(0xFF795548) // Brown
        "Internet" -> Color(0xFF00BCD4)    // Cyan
        "Courier" -> Color(0xFF9C27B0)     // Purple
        "Salary" -> Color(0xFFB32624)      // Premium Red (Salary)
        "Special" -> Color(0xFFFFB300)     // Gold
        "Fuel/Travel" -> Color(0xFF0EA5E9)  // Sky Blue
        "Marketing/Ads" -> Color(0xFF8B5CF6) // Purple
        "Software/SaaS" -> Color(0xFF3F51B5)  // Indigo
        "Tax/Govt Fees" -> Color(0xFF708090)  // Slate
        "Water/Utilities" -> Color(0xFF00BCD4) // Cyan
        "Office Hardware" -> Color(0xFF607D8B) // Blue-Grey
        "Insurance" -> Color(0xFF06B6D4) // Cyan
        "Education" -> Color(0xFFD97706) // Amber
        "Investment" -> Color(0xFF6366F1) // Indigo
        "Loan/EMI" -> Color(0xFFF43F5E) // Rose Red
        "Stationery" -> Color(0xFFD97706) // Brownish Orange
        "Others" -> Color(0xFF757575)      // Grey
        else -> Color(0xFF757575)
    }
}
