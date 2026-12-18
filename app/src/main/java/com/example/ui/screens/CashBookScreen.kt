package com.example.ui.screens

import android.app.DatePickerDialog
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import com.example.utils.SecurityUtils
import java.io.ByteArrayOutputStream
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import coil.compose.AsyncImage
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import android.os.Environment
import android.content.ContentValues
import android.provider.MediaStore
import android.os.Build
import android.widget.Toast
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import com.example.ui.components.SearchHeader
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.SearchHeader
import com.example.data.models.Expense
import com.example.data.models.ServiceTemplate
import com.example.data.models.SubLedger
import com.example.data.models.Transaction
import com.example.ui.viewmodel.CscViewModel
import com.example.ui.viewmodel.DateFilterType
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import com.example.data.models.ExpenseTemplate
import com.example.ui.components.TransactionDateTimePicker
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CashBookScreen(
    viewModel: CscViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val transactions by viewModel.filteredTransactions.collectAsState()
    val stats by viewModel.filteredStats.collectAsState()
    val templates by viewModel.templates.collectAsState()
    val expenses by viewModel.filteredExpenses.collectAsState()
    val monthlyBudget by viewModel.monthlyBudget.collectAsState()
    val expenseTemplates by viewModel.expenseTemplates.collectAsState()

    val subLedgers by viewModel.subLedgers.collectAsState()
    val allRawExpenses by viewModel.expenses.collectAsState()
    var activeDetailSubLedger by remember { mutableStateOf<SubLedger?>(null) }
    var showCreateSubLedgerFromFAB by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current

    var selectedSubTab by remember { mutableStateOf(0) } // 0: Sales, 1: Expenses, 2: Sub-Ledgers
    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf(DateFilterType.ALL) }
    var isDateMenuExpanded by remember { mutableStateOf(false) }
    var showAddDialog by remember { mutableStateOf(false) }
    var showAddExpenseDialog by remember { mutableStateOf(false) }
    var showCashCounterDialogStandalone by remember { mutableStateOf(false) }
    var showDeleteConfirmDialog by remember { mutableStateOf<Transaction?>(null) }
    var showEditDialog by remember { mutableStateOf<Transaction?>(null) }
    var showEditExpenseDialog by remember { mutableStateOf<Expense?>(null) }
    var showDeleteExpenseConfirmDialog by remember { mutableStateOf<Expense?>(null) }
    var showAddTemplateDialog by remember { mutableStateOf(false) }
    var showDeleteTemplateConfirmDialog by remember { mutableStateOf<ExpenseTemplate?>(null) }
    var showPrepopulatedExpenseDialog by remember { mutableStateOf<Expense?>(null) }

    // Synchronize local search text with viewModel
    LaunchedEffect(searchQuery) {
        viewModel.txSearchQuery.value = searchQuery
    }

    LaunchedEffect(selectedFilter) {
        viewModel.txDateFilter.value = selectedFilter
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        floatingActionButton = {
            FloatingActionButton(
                onClick = { 
                    if (selectedSubTab == 0) {
                        showAddDialog = true 
                    } else if (selectedSubTab == 1) {
                        showAddExpenseDialog = true
                    } else if (selectedSubTab == 2) {
                        if (activeDetailSubLedger != null) {
                            showAddExpenseDialog = true
                        } else {
                            showCreateSubLedgerFromFAB = true
                        }
                    }
                },
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.testTag("add_transaction_fab")
            ) {
                Icon(Icons.Default.Add, contentDescription = "Add Entry")
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
        modifier = modifier.fillMaxSize()
    ) { paddingValues ->
        val isDark = MaterialTheme.colorScheme.background == Color(0xFF090D16)
        val showSubLedgerDetails = (selectedSubTab == 2 && activeDetailSubLedger != null)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(16.dp)
        ) {
            if (!showSubLedgerDetails) {
                // Header Search Bar Row with sleek animated single-line SearchHeader
                SearchHeader(
                    searchQuery = searchQuery,
                    onSearchQueryChange = { searchQuery = it },
                    placeholderText = "Search customer or service...",
                    testTag = "tx_search_input",
                    onSearch = { focusManager.clearFocus() },
                    trailingAction = {
                        IconButton(
                            onClick = { showCashCounterDialogStandalone = true },
                            modifier = Modifier
                                .size(48.dp)
                                .background(
                                    color = if (isDark) Color(0xFF0F1420) else Color(0xFFF1F5F9),
                                    shape = CircleShape
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (isDark) Color(0xFF1E283E) else Color(0xFFE2E8F0),
                                    shape = CircleShape
                                )
                        ) {
                            Icon(
                                imageVector = Icons.Default.Calculate,
                                contentDescription = "Cash Counter",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Sales vs Daily Expenses vs Sub-Ledgers Tab Selection (Responsive Material 3 design)
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val isNarrowTabs = maxWidth < 340.dp
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .height(IntrinsicSize.Min)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                color = if (isDark) Color(0xFF0F1420) else Color(0xFFF1F5F9),
                                shape = RoundedCornerShape(12.dp)
                            )
                            .border(
                                width = 1.dp,
                                color = if (isDark) Color(0xFF1E283E) else Color(0xFFE2E8F0),
                                shape = RoundedCornerShape(12.dp)
                            )
                            .padding(4.dp)
                    ) {
                        val activeBgColor = if (isDark) Color(0xFF1E293B) else Color.White
                        val activeContentColor = if (isDark) Color.White else Color(0xFF0F172A)
                        val inactiveContentColor = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B)

                        val tabItems = listOf(
                            Triple(0, "Sales", Icons.Default.AddCircle),
                            Triple(1, "Daily Entries", Icons.Default.ShoppingCart),
                            Triple(2, "Sub-Ledgers", Icons.Default.Folder)
                        )

                        tabItems.forEach { (tabIdx, title, icon) ->
                            val isSelected = selectedSubTab == tabIdx
                            val tabWeight = if (tabIdx == 0) 0.95f else 1.15f
                            Box(
                                modifier = Modifier
                                    .weight(tabWeight)
                                    .fillMaxHeight()
                                    .defaultMinSize(minHeight = 42.dp)
                                    .shadow(
                                        elevation = if (isSelected) 2.dp else 0.dp,
                                        shape = RoundedCornerShape(8.dp),
                                        clip = true
                                    )
                                    .background(if (isSelected) activeBgColor else Color.Transparent)
                                    .clickable {
                                        selectedSubTab = tabIdx
                                        if (tabIdx == 2) activeDetailSubLedger = null
                                    }
                                    .padding(vertical = 8.dp, horizontal = 3.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isNarrowTabs) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center
                                    ) {
                                        Icon(
                                            icon,
                                            contentDescription = null,
                                            tint = if (isSelected) activeContentColor else inactiveContentColor,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = title,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 10.sp,
                                            color = if (isSelected) activeContentColor else inactiveContentColor,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                } else {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        Icon(
                                            icon,
                                            contentDescription = null,
                                            tint = if (isSelected) activeContentColor else inactiveContentColor,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(modifier = Modifier.width(3.dp))
                                        Text(
                                            text = title,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 11.sp,
                                            color = if (isSelected) activeContentColor else inactiveContentColor,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
            }

            if (selectedSubTab == 2 && activeDetailSubLedger != null) {
                val currentLedger = activeDetailSubLedger
                if (currentLedger != null) {
                    SubLedgerDetailView(
                        subLedger = currentLedger,
                        allExpenses = allRawExpenses,
                        onBack = { activeDetailSubLedger = null },
                        onAddEntry = { showAddExpenseDialog = true },
                        onEditExpense = { showEditExpenseDialog = it },
                        onDeleteExpense = { showDeleteExpenseConfirmDialog = it },
                        isDark = isDark,
                        modifier = Modifier.weight(1f)
                    )
                }
            } else {
                // Scrollable Container for Stats Dashboard and Recent Cash Book Entries
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 80.dp) // Avoid overlap with FAB
                ) {
                    if (selectedSubTab == 0) {
                    // Item 1: Stats Dashboard Card (Premium redesigned Cash Flow panel)
                    item {
                        val isDark = MaterialTheme.colorScheme.background == Color(0xFF090D16)
                        val cardBgBrush = if (isDark) {
                            androidx.compose.ui.graphics.Brush.linearGradient(
                                colors = listOf(Color(0xFF1A2234), Color(0xFF0F1420))
                            )
                        } else {
                            androidx.compose.ui.graphics.Brush.linearGradient(
                                colors = listOf(Color(0xFFF1F5F9), Color(0xFFE2E8F0))
                            )
                        }
                        
                        Card(
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 12.dp)
                                .border(
                                    border = BorderStroke(
                                        1.dp,
                                        if (isDark) Color(0xFF26334D) else Color(0xFFE2E8F0)
                                    ),
                                    shape = RoundedCornerShape(24.dp)
                                ),
                            colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                        ) {
                            Box(modifier = Modifier.background(cardBgBrush)) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    // Header and dynamic filter type text
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "CASH BOOK DASHBOARD",
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 1.1.sp,
                                            color = if (isDark) Color(0xFF9CA3AF) else Color(0xFF4B5563),
                                            fontSize = 11.sp,
                                            modifier = Modifier.weight(1f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        
                                        Spacer(modifier = Modifier.width(8.dp))
                                        
                                        // Mini period indicator chip (clickable beautiful dropdown button)
                                        Box {
                                            Row(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(16.dp))
                                                    .background(if (isDark) Color(0xFF1E293B) else Color(0xFFF1F5F9))
                                                    .clickable { isDateMenuExpanded = true }
                                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = when (selectedFilter) {
                                                        DateFilterType.ALL -> "All Time"
                                                        DateFilterType.TODAY -> "Today"
                                                        DateFilterType.YESTERDAY -> "Yesterday"
                                                        DateFilterType.THIS_WEEK -> "This Week"
                                                        DateFilterType.THIS_MONTH -> "This Month"
                                                        DateFilterType.THIS_YEAR -> "This Year"
                                                        DateFilterType.CUSTOM -> {
                                                            val start = viewModel.customStartDate.value
                                                            val end = viewModel.customEndDate.value
                                                            if (start != null && end != null) {
                                                                val sdf = java.text.SimpleDateFormat("MMM dd", java.util.Locale.getDefault())
                                                                "${sdf.format(java.util.Date(start))} - ${sdf.format(java.util.Date(end))}"
                                                            } else {
                                                                "Custom Range"
                                                            }
                                                        }
                                                    },
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.widthIn(max = 140.dp),
                                                    color = if (isDark) Color(0xFF38BDF8) else Color(0xFF2563EB)
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Icon(
                                                    imageVector = Icons.Default.KeyboardArrowDown,
                                                    contentDescription = "Select Timeframe",
                                                    tint = if (isDark) Color(0xFF38BDF8) else Color(0xFF2563EB),
                                                    modifier = Modifier.size(14.dp)
                                                )
                                            }

                                            DropdownMenu(
                                                expanded = isDateMenuExpanded,
                                                onDismissRequest = { isDateMenuExpanded = false },
                                                modifier = Modifier
                                                    .width(180.dp)
                                                    .background(if (isDark) Color(0xFF0F1420) else Color.White)
                                                    .border(
                                                        width = 1.dp,
                                                        color = if (isDark) Color(0xFF1E283E) else Color(0xFFE2E8F0),
                                                        shape = RoundedCornerShape(12.dp)
                                                    ),
                                                shape = RoundedCornerShape(12.dp)
                                            ) {
                                                val options = listOf(
                                                    DateFilterType.ALL to "All Time",
                                                    DateFilterType.TODAY to "Today",
                                                    DateFilterType.YESTERDAY to "Yesterday",
                                                    DateFilterType.THIS_WEEK to "This Week",
                                                    DateFilterType.THIS_MONTH to "This Month",
                                                    DateFilterType.THIS_YEAR to "This Year",
                                                    DateFilterType.CUSTOM to "Custom Range..."
                                                )

                                                options.forEach { (type, label) ->
                                                    val isSelected = selectedFilter == type
                                                    DropdownMenuItem(
                                                        text = {
                                                            Text(
                                                                text = label,
                                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                                                color = if (isSelected) {
                                                                    if (isDark) Color.White else Color(0xFF0F172A)
                                                                } else {
                                                                    if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B)
                                                                },
                                                                fontSize = 13.sp
                                                            )
                                                        },
                                                        onClick = {
                                                            isDateMenuExpanded = false
                                                            if (type == DateFilterType.CUSTOM) {
                                                                val calendar = Calendar.getInstance()
                                                                DatePickerDialog(
                                                                    context,
                                                                    { _, year, month, dayOfMonth ->
                                                                        val startCal = Calendar.getInstance().apply {
                                                                            set(year, month, dayOfMonth, 0, 0, 0)
                                                                        }
                                                                        viewModel.customStartDate.value = startCal.timeInMillis
                                                                        
                                                                        DatePickerDialog(
                                                                            context,
                                                                            { _, endYear, endMonth, endDayOfMonth ->
                                                                                val endCal = Calendar.getInstance().apply {
                                                                                    set(endYear, endMonth, endDayOfMonth, 23, 59, 59)
                                                                                }
                                                                                viewModel.customEndDate.value = endCal.timeInMillis
                                                                                selectedFilter = DateFilterType.CUSTOM
                                                                            },
                                                                            year, month, dayOfMonth
                                                                        ).show()
                                                                    },
                                                                    calendar.get(Calendar.YEAR),
                                                                    calendar.get(Calendar.MONTH),
                                                                    calendar.get(Calendar.DAY_OF_MONTH)
                                                                ).show()
                                                            } else {
                                                                selectedFilter = type
                                                            }
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(18.dp))

                                    // Three stats columns side-by-side matching original cash book layout
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(IntrinsicSize.Min),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxHeight(),
                                            verticalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = "Total Charge",
                                                fontSize = 10.sp,
                                                color = if (isDark) Color(0xFF9CA3AF) else Color(0xFF4B5563),
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(
                                                text = "₹${String.format(Locale.getDefault(), "%.0f", stats.revenue)}",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 15.sp,
                                                color = if (isDark) Color.White else Color(0xFF111827),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }

                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxHeight(),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = "Total Cost",
                                                fontSize = 10.sp,
                                                color = if (isDark) Color(0xFF9CA3AF) else Color(0xFF4B5563),
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(
                                                text = "₹${String.format(Locale.getDefault(), "%.0f", stats.cost)}",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 15.sp,
                                                color = MaterialTheme.colorScheme.error,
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
                                            Text(
                                                text = "Net Profit",
                                                fontSize = 10.sp,
                                                color = if (isDark) Color(0xFF9CA3AF) else Color(0xFF4B5563),
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(
                                                text = "₹${String.format(Locale.getDefault(), "%.0f", stats.profit)}",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 15.sp,
                                                color = Color(0xFF10B981),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(20.dp))

                                    // Inflow Allocation Label
                                    Text(
                                        text = "Inflow Allocation (Revenue vs Profit)",
                                        fontSize = 11.sp,
                                        color = if (isDark) Color(0xFF9CA3AF) else Color(0xFF4B5563)
                                    )

                                    Spacer(modifier = Modifier.height(8.dp))

                                    // Allocation progress visual bar
                                    val profitRatio = if (stats.revenue > 0) (stats.profit / stats.revenue).toFloat() else 0f
                                    val costRatio = if (stats.revenue > 0) (stats.cost / stats.revenue).toFloat() else 0f

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(8.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                    ) {
                                        if (stats.revenue > 0) {
                                            if (costRatio > 0f) {
                                                Box(
                                                    modifier = Modifier
                                                        .weight(maxOf(0.01f, costRatio))
                                                        .fillMaxHeight()
                                                        .background(MaterialTheme.colorScheme.error)
                                                )
                                            }
                                            if (profitRatio > 0f) {
                                                Box(
                                                    modifier = Modifier
                                                        .weight(maxOf(0.01f, profitRatio))
                                                        .fillMaxHeight()
                                                        .background(Color(0xFF10B981))
                                                )
                                            }
                                        } else {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .background(if (isDark) Color(0xFF1E283E) else Color(0xFFE2E8F0))
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(12.dp))

                                    // Payment Breakdown Methods Indicators
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.weight(1f, fill = false),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(Color(0xFFFBBF24)))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "Cash: ₹${stats.cash.toInt()}",
                                                fontSize = 11.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                color = if (isDark) Color(0xFF9CA3AF) else Color(0xFF6B7280)
                                            )
                                        }
                                        Row(
                                            modifier = Modifier.weight(1f, fill = false),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(Color(0xFF3B82F6)))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "Online: ₹${stats.online.toInt()}",
                                                fontSize = 11.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                color = if (isDark) Color(0xFF9CA3AF) else Color(0xFF6B7280)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Item 2: Section Header
                    item {
                        Text(
                            text = "Recent Cash Book Entries (${transactions.size})",
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                        )
                    }

                    // Item 3: Transactions List or Empty State
                    if (transactions.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(200.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        Icons.Default.Info,
                                        contentDescription = "No Entries",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(48.dp)
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        "No transactions found for selected range.",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 14.sp
                                    )
                                }
                            }
                        }
                    } else {
                        items(transactions, key = { it.id }) { tx ->
                            TransactionItemCard(
                                transaction = tx,
                                onEdit = { showEditDialog = tx },
                                onDelete = { showDeleteConfirmDialog = tx }
                            )
                        }
                    }
                } else if (selectedSubTab == 1) {
                    // Item 1.1: Monthly Budget Card
                    item {
                        var showBudgetDialog by remember { mutableStateOf(false) }
                        var budgetInput by remember { mutableStateOf("") }

                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
                            ),
                            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 6.dp)
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            Icons.Default.AccountBalanceWallet,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "Monthly Budget Tracker",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }

                                    IconButton(
                                        onClick = {
                                            budgetInput = if (monthlyBudget > 0) monthlyBudget.toInt().toString() else ""
                                            showBudgetDialog = true
                                        }
                                    ) {
                                        Icon(
                                            Icons.Default.Edit,
                                            contentDescription = "Set Budget",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(10.dp))

                                val totalSpent = expenses.filter { !it.isIncome }.sumOf { it.amount }
                                val budgetSet = monthlyBudget > 0.0

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(IntrinsicSize.Min),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight(),
                                        verticalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("Spent", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("₹${String.format(Locale.getDefault(), "%.0f", totalSpent)}", fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Column(
                                        modifier = Modifier
                                            .weight(1.2f)
                                            .fillMaxHeight(),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("Monthly Budget", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            if (budgetSet) "₹${String.format(Locale.getDefault(), "%.0f", monthlyBudget)}" else "Not Set",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp,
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
                                        Text("Remaining", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        val remaining = if (budgetSet) monthlyBudget - totalSpent else 0.0
                                        Text(
                                            if (budgetSet) "₹${String.format(Locale.getDefault(), "%.0f", remaining)}" else "—",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp,
                                            color = if (remaining < 0) MaterialTheme.colorScheme.error else Color(0xFF10B981),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                if (budgetSet) {
                                    Spacer(modifier = Modifier.height(12.dp))
                                    val progress = (totalSpent / monthlyBudget).toFloat().coerceIn(0f, 1f)
                                    val progressColor = if (progress >= 1f) {
                                        MaterialTheme.colorScheme.error
                                    } else if (progress > 0.85f) {
                                        Color(0xFFFBC02D) // yellow/orange warning
                                    } else {
                                        MaterialTheme.colorScheme.primary
                                    }

                                    LinearProgressIndicator(
                                        progress = progress,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(8.dp)
                                            .clip(RoundedCornerShape(4.dp)),
                                        color = progressColor,
                                        trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
                                    )

                                    Spacer(modifier = Modifier.height(4.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End
                                    ) {
                                        Text(
                                            text = "${(progress * 100).toInt()}% Used",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = progressColor
                                        )
                                    }
                                } else {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = "Set a monthly budget to keep track of expenses and visual indicators.",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        style = androidx.compose.ui.text.TextStyle(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)
                                    )
                                }
                            }
                        }

                        if (showBudgetDialog) {
                            val handleSaveBudget = {
                                val amt = budgetInput.toDoubleOrNull() ?: 0.0
                                viewModel.updateMonthlyBudget(amt)
                                showBudgetDialog = false
                            }

                            AlertDialog(
                                onDismissRequest = { showBudgetDialog = false },
                                title = { Text("Set Monthly Budget") },
                                text = {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text("Enter your target budget for this month. We will help track your daily expenses.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        OutlinedTextField(
                                            value = budgetInput,
                                            onValueChange = { budgetInput = it },
                                            label = { Text("Budget Amount (₹)") },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .defaultMinSize(minHeight = 52.dp),
                                            textStyle = LocalTextStyle.current.copy(lineHeight = 22.sp),
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                                            keyboardActions = KeyboardActions(onDone = {
                                                focusManager.clearFocus()
                                                handleSaveBudget()
                                            }),
                                            singleLine = true,
                                            shape = RoundedCornerShape(8.dp)
                                        )
                                    }
                                },
                                confirmButton = {
                                    Button(onClick = handleSaveBudget) {
                                        Text("Save")
                                    }
                                },
                                dismissButton = {
                                    TextButton(onClick = { showBudgetDialog = false }) {
                                        Text("Cancel")
                                    }
                                }
                            )
                        }
                    }
                    
                    // Section Header
                    item {
                        Text(
                            text = "Daily Entries (${expenses.size})",
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                        )
                    }

                    // Expenses List or Empty State
                    if (expenses.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(200.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        Icons.Default.Info,
                                        contentDescription = "No Entries",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(48.dp)
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        "No daily entries recorded for selected range.",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 14.sp
                                    )
                                }
                            }
                        }
                    } else {
                        items(expenses, key = { it.id }) { exp ->
                            ExpenseItemCard(
                                expense = exp,
                                onEdit = { showEditExpenseDialog = exp },
                                onDelete = { showDeleteExpenseConfirmDialog = exp }
                            )
                        }
                    }
                } else if (selectedSubTab == 2) {
                    // Header Card
                    item {
                        val totalLedgers = subLedgers.size
                        val netBalance = subLedgers.sumOf { subLedger ->
                            val assoc = allRawExpenses.filter { it.subLedgerId == subLedger.id }
                            assoc.sumOf { if (it.isIncome) it.amount else -it.amount }
                        }
                        
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isDark) Color(0xFF1E293B).copy(alpha = 0.4f) else Color(0xFFEFF6FF)
                            ),
                            border = BorderStroke(1.dp, if (isDark) Color(0xFF334155) else Color(0xFFBFDBFE)),
                            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        "SUB-LEDGERS OVERVIEW",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 1.1.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        "Active Ledgers: $totalLedgers",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text("Cumulative Balance", fontSize = 10.sp, maxLines = 1, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        "₹${String.format(Locale.getDefault(), "%,.0f", netBalance)}",
                                        fontWeight = FontWeight.Black,
                                        fontSize = 18.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        color = if (netBalance >= 0) Color(0xFF10B981) else Color(0xFFEF4444)
                                    )
                                }
                            }
                        }
                    }

                    if (subLedgers.isEmpty()) {
                        item {
                            Box(
                                modifier = Modifier.fillMaxWidth().height(250.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Text("No Custom Sub-Ledgers yet", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text("Tap the + button to create a dedicated ledger", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    } else {
                        items(subLedgers, key = { it.id }) { subLedger ->
                            val assoc = allRawExpenses.filter { it.subLedgerId == subLedger.id }
                            val closingBalance = assoc.sumOf { if (it.isIncome) it.amount else -it.amount }
                            
                            Card(
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isDark) Color(0xFF0F1420) else Color.White
                                ),
                                border = BorderStroke(1.dp, if (isDark) Color(0xFF1E283E) else Color(0xFFE2E8F0)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { activeDetailSubLedger = subLedger }
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    val subLedgerIcon = getIconForSubLedger(subLedger.name)
                                    val subLedgerColor = getColorForSubLedger(subLedger.name)
                                    val isDefaultFolder = subLedgerIcon == Icons.Default.Folder

                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .background(
                                                if (isDefaultFolder) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.2f)
                                                else subLedgerColor.copy(alpha = 0.15f), 
                                                shape = RoundedCornerShape(10.dp)
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = subLedgerIcon, 
                                            contentDescription = null, 
                                            tint = if (isDefaultFolder) MaterialTheme.colorScheme.primary else subLedgerColor, 
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            subLedger.name,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 15.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (subLedger.description.isNotEmpty()) {
                                            Text(subLedger.description, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        } else {
                                            Text("No description", fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f), style = androidx.compose.ui.text.TextStyle(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic))
                                        }
                                    }
                                    
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text("Balance", fontSize = 10.sp, maxLines = 1, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            "₹${String.format(Locale.getDefault(), "%,.0f", closingBalance)}",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 15.sp,
                                            maxLines = 1,
                                            color = if (closingBalance >= 0) Color(0xFF10B981) else Color(0xFFEF4444)
                                        )
                                    }
                                    
                                    var showSubLedgerActionMenu by remember { mutableStateOf(false) }
                                    Box {
                                        IconButton(onClick = { showSubLedgerActionMenu = true }) {
                                            Icon(Icons.Default.MoreVert, contentDescription = "More")
                                        }
                                        DropdownMenu(
                                            expanded = showSubLedgerActionMenu,
                                            onDismissRequest = { showSubLedgerActionMenu = false }
                                        ) {
                                            DropdownMenuItem(
                                                text = { Text("Delete Sub-Ledger") },
                                                onClick = {
                                                    viewModel.deleteSubLedger(subLedger)
                                                    showSubLedgerActionMenu = false
                                                }
                                            )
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

    // Modal Sheet or Dialog for Adding Transaction
    if (showAddDialog) {
        TransactionEntryDialog(
            templates = templates,
            onDismiss = { showAddDialog = false },
            onSave = { name, mobile, service, amount, cost, mode, notes, date ->
                viewModel.addTransaction(name, mobile, service, amount, cost, mode, notes, date)
                showAddDialog = false
            }
        )
    }

    // Modal Sheet or Dialog for Adding Expense
    if (showAddExpenseDialog) {
        ExpenseEntryDialog(
            viewModel = viewModel,
            preSelectedSubLedgerId = activeDetailSubLedger?.id,
            onDismiss = { showAddExpenseDialog = false },
            onSave = { category, amount, mode, notes, receiptPath, iconName, isIncome, subLedgerId, date ->
                viewModel.addExpense(category, amount, mode, notes, receiptPath, iconName, date, isIncome, subLedgerId)
                showAddExpenseDialog = false
            }
        )
    }

    // Modal Sheet or Dialog for Editing Expense
    if (showEditExpenseDialog != null) {
        val exp = showEditExpenseDialog!!
        ExpenseEntryDialog(
            viewModel = viewModel,
            editingExpense = exp,
            onDismiss = { showEditExpenseDialog = null },
            onSave = { category, amount, mode, notes, receiptPath, iconName, isIncome, subLedgerId, date ->
                viewModel.updateExpense(
                    exp.copy(
                        date = date,
                        category = category,
                        amount = amount,
                        paymentMode = mode,
                        notes = notes,
                        receiptPath = receiptPath,
                        iconName = iconName,
                        isIncome = isIncome,
                        subLedgerId = subLedgerId
                    )
                )
                showEditExpenseDialog = null
            }
        )
    }

    // Delete Expense Confirmation Dialog
    if (showDeleteExpenseConfirmDialog != null) {
        val exp = showDeleteExpenseConfirmDialog!!
        AlertDialog(
            onDismissRequest = { showDeleteExpenseConfirmDialog = null },
            title = { Text("Delete Entry?") },
            text = { Text("Are you sure you want to permanently delete this entry of ₹${exp.amount} for ${exp.category}?") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteExpense(exp)
                        showDeleteExpenseConfirmDialog = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteExpenseConfirmDialog = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Prepopulated Expense Entry Dialog
    if (showPrepopulatedExpenseDialog != null) {
        val exp = showPrepopulatedExpenseDialog!!
        ExpenseEntryDialog(
            viewModel = viewModel,
            editingExpense = exp,
            onDismiss = { showPrepopulatedExpenseDialog = null },
            onSave = { category, amount, mode, notes, receiptPath, iconName, isIncome, subLedgerId, date ->
                viewModel.addExpense(category, amount, mode, notes, receiptPath, iconName, date, isIncome, subLedgerId)
                showPrepopulatedExpenseDialog = null
            }
        )
    }

    // Moved Expense Template creation and deletion to Templates screen

    // Edit Transaction Dialog
    if (showEditDialog != null) {
        val tx = showEditDialog!!
        TransactionEntryDialog(
            templates = templates,
            editingTransaction = tx,
            onDismiss = { showEditDialog = null },
            onSave = { name, mobile, service, amount, cost, mode, notes, date ->
                viewModel.updateTransaction(
                    tx.copy(
                        date = date,
                        customerName = name,
                        customerMobile = mobile,
                        serviceName = service,
                        amountCharged = amount,
                        serviceCost = cost,
                        profit = amount - cost,
                        paymentMode = mode,
                        notes = notes
                    )
                )
                showEditDialog = null
            }
        )
    }

    // Delete Confirmation Dialog
    if (showDeleteConfirmDialog != null) {
        val tx = showDeleteConfirmDialog!!
        AlertDialog(
            onDismissRequest = { showDeleteConfirmDialog = null },
            title = { Text("Delete Entry") },
            text = { Text("Are you sure you want to permanently delete this cash book entry for '${tx.serviceName}'?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteTransaction(tx)
                        showDeleteConfirmDialog = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirmDialog = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Custom FAB Sub-Ledger Creation Dialog
    var newSubLedgerNameFromFAB by remember { mutableStateOf("") }
    var newSubLedgerDescFromFAB by remember { mutableStateOf("") }
    var subLedgerFABNameError by remember { mutableStateOf(false) }
    if (showCreateSubLedgerFromFAB) {
        val fabSubLedgerDescFocusRequester = remember { FocusRequester() }
        val handleCreateSubLedgerFAB = {
            if (newSubLedgerNameFromFAB.isNotBlank()) {
                viewModel.addSubLedger(newSubLedgerNameFromFAB.trim(), newSubLedgerDescFromFAB.trim())
                showCreateSubLedgerFromFAB = false
                newSubLedgerNameFromFAB = ""
                newSubLedgerDescFromFAB = ""
                subLedgerFABNameError = false
            } else {
                subLedgerFABNameError = true
            }
        }

        AlertDialog(
            onDismissRequest = { showCreateSubLedgerFromFAB = false },
            title = { Text("Create New Sub-Ledger") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Group expenses/income together over a long period (e.g. \"Goa Trip\", \"Office Renovation\") and track a dedicated closing balance.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedTextField(
                        value = newSubLedgerNameFromFAB,
                        onValueChange = {
                            newSubLedgerNameFromFAB = it
                            if (it.isNotBlank()) subLedgerFABNameError = false
                        },
                        label = { Text("Sub-Ledger Name *") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 52.dp),
                        textStyle = LocalTextStyle.current.copy(lineHeight = 22.sp),
                        singleLine = true,
                        shape = RoundedCornerShape(8.dp),
                        isError = subLedgerFABNameError && newSubLedgerNameFromFAB.isBlank(),
                        supportingText = if (subLedgerFABNameError && newSubLedgerNameFromFAB.isBlank()) {
                            { Text("Name is required", color = MaterialTheme.colorScheme.error) }
                        } else null,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        keyboardActions = KeyboardActions(onNext = { fabSubLedgerDescFocusRequester.requestFocus() })
                    )
                    OutlinedTextField(
                        value = newSubLedgerDescFromFAB,
                        onValueChange = { newSubLedgerDescFromFAB = it },
                        label = { Text("Description (Optional)") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 52.dp)
                            .focusRequester(fabSubLedgerDescFocusRequester),
                        textStyle = LocalTextStyle.current.copy(lineHeight = 22.sp),
                        singleLine = true,
                        shape = RoundedCornerShape(8.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = {
                            focusManager.clearFocus()
                            handleCreateSubLedgerFAB()
                        })
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = handleCreateSubLedgerFAB,
                    enabled = newSubLedgerNameFromFAB.isNotBlank()
                ) {
                    Text("Create")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateSubLedgerFromFAB = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showCashCounterDialogStandalone) {
        CashCounterDialog(
            onDismiss = { showCashCounterDialogStandalone = false }
        )
    }
}
}

@Composable
fun SubLedgerDetailView(
    subLedger: SubLedger,
    allExpenses: List<Expense>,
    onBack: () -> Unit,
    onAddEntry: () -> Unit,
    onEditExpense: (Expense) -> Unit,
    onDeleteExpense: (Expense) -> Unit,
    isDark: Boolean,
    modifier: Modifier = Modifier
) {
    val assocExpenses = allExpenses.filter { it.subLedgerId == subLedger.id }.sortedByDescending { if (it.date > 0L) it.date else 0L }
    val netBalance = assocExpenses.sumOf { if (it.isIncome) it.amount else -it.amount }
    
    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Top Back Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Back", modifier = Modifier.size(20.dp))
            }
            Text("Sub-Ledger Details", fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        
        // Ledger Header Card
        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(
                containerColor = if (isDark) Color(0xFF151D2A) else Color(0xFFF8FAFC)
            ),
            border = BorderStroke(1.dp, if (isDark) Color(0xFF243247) else Color(0xFFE2E8F0)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                val subLedgerIcon = getIconForSubLedger(subLedger.name)
                val subLedgerColor = getColorForSubLedger(subLedger.name)
                val isDefaultFolder = subLedgerIcon == Icons.Default.Folder

                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val stackBalance = maxWidth < 300.dp

                    val folderHeader: @Composable (Modifier) -> Unit = { mod ->
                        Row(
                            modifier = mod,
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .background(
                                        if (isDefaultFolder) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.2f)
                                        else subLedgerColor.copy(alpha = 0.15f),
                                        shape = RoundedCornerShape(8.dp)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = subLedgerIcon,
                                    contentDescription = null,
                                    tint = if (isDefaultFolder) MaterialTheme.colorScheme.primary else subLedgerColor,
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = subLedger.name,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 17.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                if (subLedger.description.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        subLedger.description,
                                        fontSize = 12.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Created on: ${java.text.SimpleDateFormat("MMM dd, yyyy", java.util.Locale.getDefault()).format(java.util.Date(subLedger.createdDate))}",
                                    fontSize = 10.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                )
                            }
                        }
                    }

                    val balanceBlock: @Composable (Alignment.Horizontal) -> Unit = { align ->
                        Column(horizontalAlignment = align) {
                            Text("Closing Balance", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                "₹${String.format(Locale.getDefault(), "%,.0f", netBalance)}",
                                fontWeight = FontWeight.Black,
                                fontSize = 19.sp,
                                maxLines = 1,
                                color = if (netBalance >= 0) Color(0xFF10B981) else Color(0xFFEF4444)
                            )
                            Text(
                                text = if (netBalance >= 0) "Surplus Inflow" else "Deficit Outflow",
                                fontSize = 10.sp,
                                maxLines = 1,
                                fontWeight = FontWeight.Bold,
                                color = if (netBalance >= 0) Color(0xFF10B981) else Color(0xFFEF4444)
                            )
                        }
                    }

                    if (stackBalance) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            folderHeader(Modifier.fillMaxWidth())
                            balanceBlock(Alignment.Start)
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            folderHeader(Modifier.weight(1f))
                            balanceBlock(Alignment.End)
                        }
                    }
                }
                
                Spacer(modifier = Modifier.height(10.dp))
                
                // Add Entry directly inside ledger
                Button(
                    onClick = onAddEntry,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 44.dp),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add Entry to this Ledger", fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        
        // Ledger Entries List Section
        Text(
            text = "Ledger Daily Entries (${assocExpenses.size})",
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
        )
        
        if (assocExpenses.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(vertical = 24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.Info, contentDescription = null, modifier = Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("No transactions associated with this ledger yet.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(bottom = 80.dp)
            ) {
                items(assocExpenses, key = { it.id }) { exp ->
                    ExpenseItemCard(
                        expense = exp,
                        onEdit = { onEditExpense(exp) },
                        onDelete = { onDeleteExpense(exp) }
                    )
                }
            }
        }
    }
}

@Composable
fun TransactionItemCard(
    transaction: Transaction,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val isDark = MaterialTheme.colorScheme.background == Color(0xFF090D16)
    val dateFormat = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()) }

    val modeColor = when (transaction.paymentMode.lowercase()) {
        "cash" -> Color(0xFFFF9800)
        "online" -> Color(0xFF2196F3)
        "aeps" -> Color(0xFF9C27B0)
        else -> Color.Gray
    }

    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onEdit() }
    ) {
        Row(
            modifier = Modifier
                .padding(12.dp)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Icon Badge or initials based on Payment Mode
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(modeColor.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = when (transaction.paymentMode.lowercase()) {
                        "cash" -> Icons.Default.Payments
                        "online" -> Icons.Default.CreditCard
                        "aeps" -> Icons.Default.Fingerprint
                        else -> Icons.Default.Info
                    },
                    contentDescription = null,
                    tint = modeColor,
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            // Transaction Info
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = transaction.serviceName,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    
                    // Net Profit tag
                    Text(
                        text = "₹${transaction.profit.toInt()}",
                        color = Color(0xFF10B981),
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        maxLines = 1
                    )
                }

                Spacer(modifier = Modifier.height(2.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val customerStr = when {
                        transaction.customerName.isNotEmpty() && transaction.customerMobile.isNotEmpty() -> 
                            "${transaction.customerName} (${transaction.customerMobile})"
                        transaction.customerName.isNotEmpty() -> transaction.customerName
                        transaction.customerMobile.isNotEmpty() -> transaction.customerMobile
                        else -> "Anonymous"
                    }
                    Text(
                        text = customerStr,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    Text(
                        text = "Charge: ₹${transaction.amountCharged.toInt()}",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                // Date and Sub-Badge
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = dateFormat.format(Date(transaction.date)),
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )

                    // Payment Badge Row
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = modeColor.copy(alpha = 0.12f)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center, 
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = transaction.paymentMode,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    color = modeColor
                                )
                            }
                        }

                        IconButton(onClick = onDelete) {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = "Delete",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionEntryDialog(
    templates: List<ServiceTemplate>,
    editingTransaction: Transaction? = null,
    onDismiss: () -> Unit,
    onSave: (name: String, mobile: String, service: String, amount: Double, cost: Double, mode: String, notes: String, date: Long) -> Unit
) {
    val focusManager = LocalFocusManager.current
    var showValidationErrors by remember { mutableStateOf(false) }

    val serviceNameFocusRequester = remember { FocusRequester() }
    val chargeFocusRequester = remember { FocusRequester() }
    val costFocusRequester = remember { FocusRequester() }
    val customerNameFocusRequester = remember { FocusRequester() }
    val customerMobileFocusRequester = remember { FocusRequester() }
    val notesFocusRequester = remember { FocusRequester() }

    var customerName by remember { mutableStateOf(editingTransaction?.customerName ?: "") }
    var customerMobile by remember { mutableStateOf(editingTransaction?.customerMobile ?: "") }
    var serviceName by remember { mutableStateOf(editingTransaction?.serviceName ?: "") }
    var amountCharged by remember { mutableStateOf(editingTransaction?.amountCharged?.toString() ?: "") }
    var serviceCost by remember { mutableStateOf(editingTransaction?.serviceCost?.toString() ?: "") }
    var paymentMode by remember { mutableStateOf(editingTransaction?.paymentMode ?: "Cash") }
    var notes by remember { mutableStateOf(editingTransaction?.notes ?: "") }
    var selectedDateMillis by remember {
        mutableStateOf(
            if (editingTransaction != null && editingTransaction.date > 0L) {
                editingTransaction.date
            } else {
                System.currentTimeMillis()
            }
        )
    }

    var selectedTemplate by remember { mutableStateOf<ServiceTemplate?>(null) }
    var isTemplateMenuExpanded by remember { mutableStateOf(false) }

    val computedProfit: Double = remember(amountCharged, serviceCost) {
        val charge = amountCharged.toDoubleOrNull() ?: 0.0
        val cost = serviceCost.toDoubleOrNull() ?: 0.0
        charge - cost
    }

    val handleSave = {
        if (serviceName.isNotBlank() && amountCharged.isNotBlank()) {
            val charge = amountCharged.toDoubleOrNull() ?: 0.0
            val cost = serviceCost.toDoubleOrNull() ?: 0.0
            onSave(customerName.trim(), customerMobile.trim(), serviceName.trim(), charge, cost, paymentMode, notes.trim(), selectedDateMillis)
        } else {
            showValidationErrors = true
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (editingTransaction == null) "Quick Service Entry" else "Edit Transaction") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(androidx.compose.foundation.rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Template Selector Dropdown
                if (editingTransaction == null) {
                    val context = LocalContext.current
                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                if (templates.isNotEmpty()) {
                                    isTemplateMenuExpanded = true
                                } else {
                                    Toast.makeText(
                                        context,
                                        "No saved templates available. Create one in the Templates tab!",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = selectedTemplate?.name ?: "Tap to Quick Fill Template",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                        }
                        if (templates.isNotEmpty()) {
                            DropdownMenu(
                                expanded = isTemplateMenuExpanded,
                                onDismissRequest = { isTemplateMenuExpanded = false },
                                modifier = Modifier.widthIn(min = 200.dp, max = 300.dp)
                            ) {
                                templates.forEach { template ->
                                    DropdownMenuItem(
                                        text = { Text("${template.name} (₹${template.defaultCharge.toInt()})") },
                                        onClick = {
                                            selectedTemplate = template
                                            serviceName = template.name
                                            amountCharged = template.defaultCharge.toInt().toString()
                                            serviceCost = template.defaultCost.toInt().toString()
                                            isTemplateMenuExpanded = false
                                            showValidationErrors = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // Transaction Date & Time Selector
                TransactionDateTimePicker(
                    selectedTimestamp = selectedDateMillis,
                    onDateTimeSelected = { selectedDateMillis = it },
                    label = "Service Date & Time *"
                )

                // Service Name Input
                OutlinedTextField(
                    value = serviceName,
                    onValueChange = {
                        serviceName = it
                        if (it.isNotBlank()) showValidationErrors = false
                    },
                    label = { Text("Service Name *") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 52.dp)
                        .focusRequester(serviceNameFocusRequester),
                    textStyle = LocalTextStyle.current.copy(lineHeight = 22.sp),
                    singleLine = true,
                    isError = showValidationErrors && serviceName.isBlank(),
                    supportingText = if (showValidationErrors && serviceName.isBlank()) {
                        { Text("Service name is required", color = MaterialTheme.colorScheme.error) }
                    } else null,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(onNext = { chargeFocusRequester.requestFocus() })
                )

                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    if (maxWidth < 360.dp) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = amountCharged,
                                onValueChange = {
                                    amountCharged = it
                                    if (it.isNotBlank()) showValidationErrors = false
                                },
                                label = { Text("Charge (₹) *") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                                keyboardActions = KeyboardActions(onNext = { costFocusRequester.requestFocus() }),
                                isError = showValidationErrors && amountCharged.isBlank(),
                                supportingText = if (showValidationErrors && amountCharged.isBlank()) {
                                    { Text("Charge amount is required", color = MaterialTheme.colorScheme.error) }
                                } else null,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 52.dp)
                                    .focusRequester(chargeFocusRequester),
                                textStyle = LocalTextStyle.current.copy(lineHeight = 22.sp),
                                singleLine = true
                            )
                            OutlinedTextField(
                                value = serviceCost,
                                onValueChange = { serviceCost = it },
                                label = { Text("Cost (₹)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                                keyboardActions = KeyboardActions(onNext = { customerNameFocusRequester.requestFocus() }),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 52.dp)
                                    .focusRequester(costFocusRequester),
                                textStyle = LocalTextStyle.current.copy(lineHeight = 22.sp),
                                singleLine = true
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = amountCharged,
                                onValueChange = {
                                    amountCharged = it
                                    if (it.isNotBlank()) showValidationErrors = false
                                },
                                label = { Text("Charge (₹) *") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                                keyboardActions = KeyboardActions(onNext = { costFocusRequester.requestFocus() }),
                                isError = showValidationErrors && amountCharged.isBlank(),
                                supportingText = if (showValidationErrors && amountCharged.isBlank()) {
                                    { Text("Charge amount is required", color = MaterialTheme.colorScheme.error) }
                                } else null,
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 52.dp)
                                    .focusRequester(chargeFocusRequester),
                                textStyle = LocalTextStyle.current.copy(lineHeight = 22.sp),
                                singleLine = true
                            )
                            OutlinedTextField(
                                value = serviceCost,
                                onValueChange = { serviceCost = it },
                                label = { Text("Cost (₹)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                                keyboardActions = KeyboardActions(onNext = { customerNameFocusRequester.requestFocus() }),
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 52.dp)
                                    .focusRequester(costFocusRequester),
                                textStyle = LocalTextStyle.current.copy(lineHeight = 22.sp),
                                singleLine = true
                            )
                        }
                    }
                }

                // Dynamic Profit Indicator
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(modifier = Modifier.padding(10.dp).fillMaxWidth()) {
                        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text("Auto Profit Calculation:", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            Text("₹${computedProfit.toInt()}", fontWeight = FontWeight.Bold, color = Color(0xFF10B981))
                        }
                    }
                }

                // Customer Name
                OutlinedTextField(
                    value = customerName,
                    onValueChange = { customerName = it },
                    label = { Text("Customer Name (Optional)") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(onNext = { customerMobileFocusRequester.requestFocus() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 52.dp)
                        .focusRequester(customerNameFocusRequester),
                    textStyle = LocalTextStyle.current.copy(lineHeight = 22.sp),
                    singleLine = true
                )

                // Customer Mobile
                OutlinedTextField(
                    value = customerMobile,
                    onValueChange = { customerMobile = it },
                    label = { Text("Mobile Number (Optional)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(onNext = { notesFocusRequester.requestFocus() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 52.dp)
                        .focusRequester(customerMobileFocusRequester),
                    textStyle = LocalTextStyle.current.copy(lineHeight = 22.sp),
                    singleLine = true
                )

                // Payment Mode Selector Row
                Text("Payment Mode", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("Cash", "Online").forEach { mode ->
                        val isSelected = paymentMode == mode
                        OutlinedButton(
                            onClick = { paymentMode = mode },
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(mode, fontSize = 12.sp)
                        }
                    }
                }

                // Notes
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes / Remarks") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        focusManager.clearFocus()
                        handleSave()
                    }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 52.dp)
                        .focusRequester(notesFocusRequester),
                    textStyle = LocalTextStyle.current.copy(lineHeight = 22.sp),
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(
                onClick = handleSave,
                enabled = serviceName.isNotBlank() && amountCharged.isNotBlank()
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpenseEntryDialog(
    viewModel: CscViewModel,
    editingExpense: Expense? = null,
    preSelectedSubLedgerId: Int? = null,
    onDismiss: () -> Unit,
    onSave: (category: String, amount: Double, mode: String, notes: String, receiptPath: String?, iconName: String?, isIncome: Boolean, subLedgerId: Int?, date: Long) -> Unit
) {
    val focusManager = LocalFocusManager.current
    var showValidationErrors by remember { mutableStateOf(false) }

    val categoryFocusRequester = remember { FocusRequester() }
    val amountFocusRequester = remember { FocusRequester() }
    val notesFocusRequester = remember { FocusRequester() }

    val isDark = MaterialTheme.colorScheme.background == Color(0xFF090D16)
    var isIncome by remember { mutableStateOf(editingExpense?.isIncome ?: false) }
    var category by remember { mutableStateOf(editingExpense?.category ?: "") }
    var amount by remember { mutableStateOf(editingExpense?.amount?.toString() ?: "") }
    var paymentMode by remember { mutableStateOf(editingExpense?.paymentMode ?: "Cash") }
    var notes by remember { mutableStateOf(editingExpense?.notes ?: "") }
    var receiptPath by remember { mutableStateOf<String?>(editingExpense?.receiptPath) }
    var iconName by remember { mutableStateOf(editingExpense?.iconName) }
    var showCashCounter by remember { mutableStateOf(false) }
    var selectedDateMillis by remember {
        mutableStateOf(
            if (editingExpense != null && editingExpense.date > 0L) {
                editingExpense.date
            } else {
                System.currentTimeMillis()
            }
        )
    }

    val expenseTemplates by viewModel.expenseTemplates.collectAsState()
    var selectedTemplate by remember { mutableStateOf<ExpenseTemplate?>(null) }
    var isTemplateMenuExpanded by remember { mutableStateOf(false) }

    val subLedgers by viewModel.subLedgers.collectAsState()
    var selectedSubLedgerId by remember { mutableStateOf<Int?>(editingExpense?.subLedgerId ?: preSelectedSubLedgerId) }
    var isSubLedgerDropdownExpanded by remember { mutableStateOf(false) }
    var showCreateSubLedgerDialog by remember { mutableStateOf(false) }
    var newSubLedgerName by remember { mutableStateOf("") }
    var newSubLedgerDesc by remember { mutableStateOf("") }

    val handleSave = {
        val amt = amount.toDoubleOrNull() ?: 0.0
        if (category.isNotBlank() && amt > 0) {
            onSave(category.trim(), amt, paymentMode, notes.trim(), receiptPath, iconName, isIncome, selectedSubLedgerId, selectedDateMillis)
        } else {
            showValidationErrors = true
        }
    }

    LaunchedEffect(category) {
        if (editingExpense == null || editingExpense.notes == "Logged via template") {
            iconName = viewModel.getAutoIconForExpense(category)
        }
    }

    val context = LocalContext.current

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            val localPath = saveImageToInternalStorage(context, uri, viewModel.getActiveReceiptDir())
            if (localPath != null) {
                receiptPath = localPath
            } else {
                Toast.makeText(context, "Invalid image or exceeds 5 MB limit.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (editingExpense == null) "New Entry" else "Edit Entry") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Premium Segmented Tab Selector for Expense vs Income
                Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Entry Type *", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val isDark = MaterialTheme.colorScheme.background == Color(0xFF090D16)
                    val activeExpenseBg = if (isDark) Color(0xFF3F0A0A) else Color(0xFFFCE8E6)
                    val activeExpenseContent = if (isDark) Color(0xFFEE0E0B) else Color(0xFFB32624)
                    val activeIncomeBg = if (isDark) Color(0xFF064E3B) else Color(0xFFD1FAE5)
                    val activeIncomeContent = if (isDark) Color(0xFF34D399) else Color(0xFF047857)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min)
                            .background(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                shape = RoundedCornerShape(12.dp)
                            )
                            .border(
                                width = 1.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f),
                                shape = RoundedCornerShape(12.dp)
                            )
                            .padding(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (!isIncome) activeExpenseBg else Color.Transparent)
                                .then(
                                    if (!isIncome) {
                                        Modifier.border(
                                            width = 1.dp,
                                            color = activeExpenseContent.copy(alpha = 0.35f),
                                            shape = RoundedCornerShape(10.dp)
                                        )
                                    } else {
                                        Modifier
                                    }
                                )
                                .clickable { 
                                    isIncome = false 
                                    selectedTemplate = null
                                }
                                .padding(vertical = 10.dp, horizontal = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                                Icon(
                                    imageVector = Icons.Default.TrendingDown,
                                    contentDescription = null,
                                    tint = if (!isIncome) activeExpenseContent else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    "Expense",
                                    fontWeight = FontWeight.Bold,
                                    color = if (!isIncome) activeExpenseContent else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isIncome) activeIncomeBg else Color.Transparent)
                                .then(
                                    if (isIncome) {
                                        Modifier.border(
                                            width = 1.dp,
                                            color = activeIncomeContent.copy(alpha = 0.35f),
                                            shape = RoundedCornerShape(10.dp)
                                        )
                                    } else {
                                        Modifier
                                    }
                                )
                                .clickable { 
                                    isIncome = true 
                                    selectedTemplate = null
                                }
                                .padding(vertical = 10.dp, horizontal = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                                Icon(
                                    imageVector = Icons.Default.TrendingUp,
                                    contentDescription = null,
                                    tint = if (isIncome) activeIncomeContent else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    "Income",
                                    fontWeight = FontWeight.Bold,
                                    color = if (isIncome) activeIncomeContent else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // Expense / Income Template Selector Dropdown
                val availableExpenseTemplates = expenseTemplates.filter { it.isIncome == isIncome }
                if (editingExpense == null) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                if (availableExpenseTemplates.isNotEmpty()) {
                                    isTemplateMenuExpanded = true
                                } else {
                                    Toast.makeText(
                                        context,
                                        "No saved templates available. Create one in the Templates tab!",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = selectedTemplate?.name ?: "Tap to Quick Fill Template",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                        }
                        if (availableExpenseTemplates.isNotEmpty()) {
                            DropdownMenu(
                                expanded = isTemplateMenuExpanded,
                                onDismissRequest = { isTemplateMenuExpanded = false },
                                modifier = Modifier.widthIn(min = 200.dp, max = 300.dp)
                            ) {
                                availableExpenseTemplates.forEach { template ->
                                    DropdownMenuItem(
                                        text = { Text("${template.name}${if (template.defaultAmount != null) " (₹${template.defaultAmount.toInt()})" else ""}") },
                                        onClick = {
                                            selectedTemplate = template
                                            category = template.name
                                            amount = template.defaultAmount?.toInt()?.toString() ?: ""
                                            paymentMode = template.defaultPaymentMode
                                            iconName = template.iconName
                                            isTemplateMenuExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // Transaction Date & Time Selector
                TransactionDateTimePicker(
                    selectedTimestamp = selectedDateMillis,
                    onDateTimeSelected = { selectedDateMillis = it },
                    label = if (isIncome) "Income Date & Time *" else "Expense Date & Time *"
                )

                // Quick Select Category Section
                val presetCategories = if (isIncome) {
                    listOf(
                        "Sales" to "Sales",
                        "Commission" to "Commission",
                        "Service Fee" to "Service Fee",
                        "Bonus" to "Bonus",
                        "Interest" to "Bonus",
                        "Refund" to "Sales",
                        "Rental Income" to "Rent",
                        "Investment Return" to "Commission",
                        "Other Income" to "Others"
                    )
                } else {
                    listOf(
                        "Medical" to "Medical",
                        "Groceries" to "Groceries",
                        "Shopping" to "Shopping",
                        "Food" to "Food",
                        "Entertainment" to "Entertainment",
                        "Travel" to "Fuel/Travel",
                        "Electricity" to "Electricity",
                        "Rent" to "Rent",
                        "Internet" to "Internet",
                        "Salary" to "Salary",
                        "Tea/Snacks" to "Tea/Snacks",
                        "Maintenance" to "Maintenance",
                        "Insurance" to "Insurance",
                        "Education" to "Education",
                        "Investment" to "Investment",
                        "Loan/EMI" to "Loan/EMI",
                        "Stationery" to "Stationery",
                        "Other Expense" to "Others"
                    )
                }

                Text(
                    text = "Quick Select Category",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    presetCategories.forEach { (catLabel, catIcon) ->
                        val isSelected = category.trim().lowercase() == catLabel.lowercase()
                        val chipBg = if (isSelected) {
                            getColorForIconName(catIcon).copy(alpha = 0.18f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                        }
                        val chipBorder = if (isSelected) {
                            BorderStroke(1.5.dp, getColorForIconName(catIcon))
                        } else {
                            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        }
                        val contentColor = if (isSelected) {
                            getColorForIconName(catIcon)
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }

                        Surface(
                            onClick = {
                                category = catLabel
                                iconName = catIcon
                            },
                            shape = RoundedCornerShape(20.dp),
                            color = chipBg,
                            border = chipBorder
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = getIconVectorForName(catIcon),
                                    contentDescription = catLabel,
                                    tint = contentColor,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = catLabel,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    color = contentColor
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                // Category Input Text Field
                Text(if (isIncome) "Income Source / Category *" else "Expense Name / Category *", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                OutlinedTextField(
                    value = category,
                    onValueChange = {
                        category = it
                        if (it.isNotBlank()) showValidationErrors = false
                    },
                    placeholder = { Text(if (isIncome) "e.g. Sales, Net Profit, Bonus" else "e.g. Courier, Electricity, Paper") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 52.dp)
                        .focusRequester(categoryFocusRequester),
                    textStyle = LocalTextStyle.current.copy(lineHeight = 22.sp),
                    singleLine = true,
                    shape = RoundedCornerShape(8.dp),
                    isError = showValidationErrors && category.isBlank(),
                    supportingText = if (showValidationErrors && category.isBlank()) {
                        { Text(if (isIncome) "Income source is required" else "Category name is required", color = MaterialTheme.colorScheme.error) }
                    } else null,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(onNext = { amountFocusRequester.requestFocus() })
                )

                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = amount,
                    onValueChange = {
                        amount = it
                        if ((it.toDoubleOrNull() ?: 0.0) > 0) showValidationErrors = false
                    },
                    label = { Text(if (isIncome) "Amount Received (₹) *" else "Amount Spent (₹) *") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(onNext = { notesFocusRequester.requestFocus() }),
                    isError = showValidationErrors && ((amount.toDoubleOrNull() ?: 0.0) <= 0.0),
                    supportingText = if (showValidationErrors && ((amount.toDoubleOrNull() ?: 0.0) <= 0.0)) {
                        { Text("Valid amount greater than 0 is required", color = MaterialTheme.colorScheme.error) }
                    } else null,
                    trailingIcon = {
                        IconButton(onClick = { showCashCounter = true }) {
                            Icon(
                                imageVector = Icons.Default.Calculate,
                                contentDescription = "Cash Counter",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 52.dp)
                        .focusRequester(amountFocusRequester),
                    textStyle = LocalTextStyle.current.copy(lineHeight = 22.sp),
                    singleLine = true,
                    shape = RoundedCornerShape(8.dp)
                )

                // Payment Mode Selection Card
                Text("Payment Mode", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("Cash", "Online").forEach { mode ->
                        val isSelected = paymentMode == mode
                        OutlinedButton(
                            onClick = { paymentMode = mode },
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
                            ),
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(mode, fontSize = 12.sp)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Sub-Ledger / Folder (Optional)
                Text("Sub-Ledger / Project Folder (Optional)", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        val currentSubLedgerName = subLedgers.find { it.id == selectedSubLedgerId }?.name ?: "None / General"
                        OutlinedButton(
                            onClick = { isSubLedgerDropdownExpanded = true },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Folder,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                currentSubLedgerName,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                        }
                        DropdownMenu(
                            expanded = isSubLedgerDropdownExpanded,
                            onDismissRequest = { isSubLedgerDropdownExpanded = false },
                            modifier = Modifier.widthIn(min = 200.dp, max = 300.dp)
                        ) {
                            DropdownMenuItem(
                                text = { Text("None / General") },
                                onClick = {
                                    selectedSubLedgerId = null
                                    isSubLedgerDropdownExpanded = false
                                }
                            )
                            subLedgers.forEach { subLedger ->
                                DropdownMenuItem(
                                    text = { Text(subLedger.name) },
                                    onClick = {
                                        selectedSubLedgerId = subLedger.id
                                        isSubLedgerDropdownExpanded = false
                                    }
                                )
                            }
                        }
                    }
                    IconButton(
                        onClick = { showCreateSubLedgerDialog = true },
                        modifier = Modifier
                            .size(48.dp)
                            .background(MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(8.dp))
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Create Sub-Ledger",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                // Sub-ledger creation dialog auto-selection support
                var newlyCreatedSubLedgerName by remember { mutableStateOf<String?>(null) }
                LaunchedEffect(subLedgers) {
                    newlyCreatedSubLedgerName?.let { name ->
                        val match = subLedgers.find { it.name.equals(name, ignoreCase = true) }
                        if (match != null) {
                            selectedSubLedgerId = match.id
                            newlyCreatedSubLedgerName = null
                        }
                    }
                }

                if (showCreateSubLedgerDialog) {
                    val subLedgerFocusManager = LocalFocusManager.current
                    val subLedgerDescFocusRequester = remember { FocusRequester() }
                    var subLedgerNameError by remember { mutableStateOf(false) }

                    val handleCreateSubLedger = {
                        if (newSubLedgerName.isNotBlank()) {
                            newlyCreatedSubLedgerName = newSubLedgerName.trim()
                            viewModel.addSubLedger(newSubLedgerName.trim(), newSubLedgerDesc.trim())
                            showCreateSubLedgerDialog = false
                            newSubLedgerName = ""
                            newSubLedgerDesc = ""
                            subLedgerNameError = false
                        } else {
                            subLedgerNameError = true
                        }
                    }

                    AlertDialog(
                        onDismissRequest = { showCreateSubLedgerDialog = false },
                        title = { Text("Create New Sub-Ledger") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("Group expenses/income together over a long period (e.g. \"Goa Trip\", \"Office Renovation\", \"John Ledger\") and track a dedicated closing balance.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                OutlinedTextField(
                                    value = newSubLedgerName,
                                    onValueChange = {
                                        newSubLedgerName = it
                                        if (it.isNotBlank()) subLedgerNameError = false
                                    },
                                    label = { Text("Sub-Ledger Name *") },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 52.dp),
                                    textStyle = LocalTextStyle.current.copy(lineHeight = 22.sp),
                                    singleLine = true,
                                    shape = RoundedCornerShape(8.dp),
                                    isError = subLedgerNameError && newSubLedgerName.isBlank(),
                                    supportingText = if (subLedgerNameError && newSubLedgerName.isBlank()) {
                                        { Text("Name is required", color = MaterialTheme.colorScheme.error) }
                                    } else null,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                    keyboardActions = KeyboardActions(onNext = { subLedgerDescFocusRequester.requestFocus() })
                                )
                                OutlinedTextField(
                                    value = newSubLedgerDesc,
                                    onValueChange = { newSubLedgerDesc = it },
                                    label = { Text("Description (Optional)") },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 52.dp)
                                        .focusRequester(subLedgerDescFocusRequester),
                                    textStyle = LocalTextStyle.current.copy(lineHeight = 22.sp),
                                    singleLine = true,
                                    shape = RoundedCornerShape(8.dp),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                    keyboardActions = KeyboardActions(onDone = {
                                        subLedgerFocusManager.clearFocus()
                                        handleCreateSubLedger()
                                    })
                                )
                            }
                        },
                        confirmButton = {
                            Button(
                                onClick = handleCreateSubLedger,
                                enabled = newSubLedgerName.isNotBlank()
                            ) {
                                Text("Create")
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { showCreateSubLedgerDialog = false }) {
                                Text("Cancel")
                            }
                        }
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Notes
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Description / Notes") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 52.dp)
                        .focusRequester(notesFocusRequester),
                    textStyle = LocalTextStyle.current.copy(lineHeight = 22.sp),
                    singleLine = true,
                    shape = RoundedCornerShape(8.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        focusManager.clearFocus()
                        handleSave()
                    })
                )

                Spacer(modifier = Modifier.height(4.dp))

                // Receipt / Bill Attachment
                Text("Receipt / Bill Attachment", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                if (receiptPath != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        AsyncImage(
                            model = File(receiptPath!!),
                            contentDescription = "Attached Receipt",
                            modifier = Modifier
                                .size(60.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop
                        )
                        
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Receipt Attached", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Text("Saved locally in app", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        
                        IconButton(
                            onClick = { receiptPath = null }
                        ) {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = "Remove receipt",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                } else {
                    OutlinedButton(
                        onClick = {
                            imagePickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(Icons.Default.AddAPhoto, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Attach Receipt / Bill Photo", fontSize = 12.sp)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = handleSave,
                enabled = category.isNotBlank() && (amount.toDoubleOrNull() ?: 0.0) > 0.0
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )

    if (showCashCounter) {
        CashCounterDialog(
            onDismiss = { showCashCounter = false },
            onApply = { calculatedSum ->
                amount = calculatedSum.toInt().toString()
                showCashCounter = false
            }
        )
    }
}

// Utility function to copy gallery image securely to user-scoped internal directory with magic-byte & size validation
fun saveImageToInternalStorage(context: Context, uri: Uri, targetDir: File = context.filesDir): String? {
    return try {
        val resolver = context.contentResolver
        val declaredSize = runCatching {
            resolver.openAssetFileDescriptor(uri, "r")?.use { it.length }
        }.getOrNull() ?: -1L
        if (declaredSize > SecurityUtils.MAX_RECEIPT_BYTES) return null

        val bytes = resolver.openInputStream(uri)?.use { input ->
            val buffer = ByteArray(8192)
            val out = ByteArrayOutputStream()
            var total = 0
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                total += read
                if (total > SecurityUtils.MAX_RECEIPT_BYTES) return null
                out.write(buffer, 0, read)
            }
            out.toByteArray()
        } ?: return null

        if (!SecurityUtils.isValidImageBytes(bytes)) return null
        if (!targetDir.exists()) targetDir.mkdirs()

        val ext = when {
            bytes.size >= 4 && bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() -> "png"
            bytes.size >= 4 && bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() -> "webp"
            else -> "jpg"
        }
        val fileName = SecurityUtils.sanitizeFileName("receipt_${System.currentTimeMillis()}.$ext")
        val file = SecurityUtils.resolveSafeChildFile(targetDir, fileName) ?: return null
        file.writeBytes(bytes)
        file.absolutePath
    } catch (e: Exception) {
        Log.e("CashBookScreen", "Failed to save receipt image", e)
        null
    }
}

fun downloadReceiptToPublicFolder(context: Context, filePath: String): Boolean {
    return try {
        val filesCanonical = context.filesDir.canonicalPath
        val srcFile = File(filePath)
        if (!srcFile.canonicalPath.startsWith(filesCanonical + File.separator) || !srcFile.exists()) {
            return false
        }

        val fileName = SecurityUtils.sanitizeFileName("Receipt_${System.currentTimeMillis()}.jpg")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val contentValues = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, contentValues)
            if (uri != null) {
                resolver.openOutputStream(uri)?.use { outputStream ->
                    FileInputStream(srcFile).use { inputStream ->
                        inputStream.copyTo(outputStream)
                    }
                    true
                } ?: false
            } else {
                false
            }
        } else {
            val targetDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (!targetDir.exists()) {
                targetDir.mkdirs()
            }
            val targetFile = SecurityUtils.resolveSafeChildFile(targetDir, fileName) ?: return false
            FileInputStream(srcFile).use { inputStream ->
                FileOutputStream(targetFile).use { outputStream ->
                    inputStream.copyTo(outputStream)
                }
            }
            true
        }
    } catch (e: Exception) {
        Log.e("CashBookScreen", "Failed to export receipt image", e)
        false
    }
}

private fun getIconVectorForName(iconName: String?): ImageVector {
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
        "Electricity" -> Icons.Default.Bolt
        "Rent" -> Icons.Default.Home
        "Tea/Snacks" -> Icons.Default.LocalCafe
        "Internet" -> Icons.Default.Wifi
        "Maintenance" -> Icons.Default.Build
        "Courier" -> Icons.Default.LocalPostOffice
        "Salary" -> Icons.Default.People
        "Special" -> Icons.Default.Star
        "Fuel/Travel" -> Icons.Default.DirectionsCar
        "Marketing/Ads" -> Icons.Default.Share
        "Software/SaaS" -> Icons.Default.Computer
        "Tax/Govt Fees" -> Icons.Default.AccountBalance
        "Water/Utilities" -> Icons.Default.LocalDrink
        "Office Hardware" -> Icons.Default.Settings
        "Others" -> Icons.Default.Category
        else -> Icons.Default.Category
    }
}

private fun getIconForSubLedger(name: String): ImageVector {
    val lower = name.lowercase(java.util.Locale.getDefault())
    return when {
        lower.contains("medical") || lower.contains("medicine") || lower.contains("doctor") || lower.contains("clinic") || lower.contains("health") || lower.contains("hospital") || lower.contains("pharmacy") -> Icons.Default.MedicalServices
        lower.contains("grocery") || lower.contains("groceries") || lower.contains("supermarket") -> Icons.Default.LocalGroceryStore
        lower.contains("shopping") || lower.contains("purchase") || lower.contains("mall") || lower.contains("store") || lower.contains("shop") -> Icons.Default.ShoppingCart
        lower.contains("food") || lower.contains("restaurant") || lower.contains("hotel") || lower.contains("dinner") || lower.contains("lunch") || lower.contains("breakfast") || lower.contains("cafe") -> Icons.Default.Fastfood
        lower.contains("entertainment") || lower.contains("game") || lower.contains("sports") || lower.contains("movie") || lower.contains("play") -> Icons.Default.SportsEsports
        lower.contains("salary") || lower.contains("employee") || lower.contains("wage") || lower.contains("staff") || lower.contains("labor") || lower.contains("helper") -> Icons.Default.People
        lower.contains("travel") || lower.contains("fuel") || lower.contains("petrol") || lower.contains("diesel") || lower.contains("car") || lower.contains("bike") || lower.contains("cab") || lower.contains("taxi") || lower.contains("bus") -> Icons.Default.DirectionsCar
        lower.contains("rent") || lower.contains("room") || lower.contains("office") || lower.contains("home") || lower.contains("flat") || lower.contains("building") -> Icons.Default.Home
        lower.contains("internet") || lower.contains("wifi") || lower.contains("broadband") || lower.contains("data") || lower.contains("net") -> Icons.Default.Wifi
        lower.contains("electricity") || lower.contains("power") || lower.contains("bolt") || lower.contains("bill") -> Icons.Default.Bolt
        lower.contains("tea") || lower.contains("snack") || lower.contains("coffee") || lower.contains("beverage") -> Icons.Default.LocalCafe
        lower.contains("courier") || lower.contains("post") || lower.contains("mail") || lower.contains("delivery") -> Icons.Default.LocalPostOffice
        lower.contains("maintenance") || lower.contains("repair") || lower.contains("service") || lower.contains("build") || lower.contains("fix") -> Icons.Default.Build
        lower.contains("paper") || lower.contains("book") || lower.contains("stationary") || lower.contains("xerox") || lower.contains("print") || lower.contains("copy") -> Icons.Default.Description
        lower.contains("commission") || lower.contains("bonus") || lower.contains("earning") || lower.contains("incentive") -> Icons.Default.TrendingUp
        else -> Icons.Default.Folder
    }
}

private fun getColorForSubLedger(name: String): Color {
    val lower = name.lowercase(java.util.Locale.getDefault())
    return when {
        lower.contains("medical") || lower.contains("medicine") || lower.contains("doctor") || lower.contains("clinic") || lower.contains("health") || lower.contains("hospital") || lower.contains("pharmacy") -> Color(0xFFEF4444) // Vibrant Red
        lower.contains("grocery") || lower.contains("groceries") || lower.contains("supermarket") -> Color(0xFF10B981) // Emerald Green
        lower.contains("shopping") || lower.contains("purchase") || lower.contains("mall") || lower.contains("store") || lower.contains("shop") -> Color(0xFFEC4899) // Pink
        lower.contains("food") || lower.contains("restaurant") || lower.contains("hotel") || lower.contains("dinner") || lower.contains("lunch") || lower.contains("breakfast") || lower.contains("cafe") -> Color(0xFFF59E0B) // Amber Orange
        lower.contains("entertainment") || lower.contains("game") || lower.contains("sports") || lower.contains("movie") || lower.contains("play") -> Color(0xFF8B5CF6) // Purple
        lower.contains("salary") || lower.contains("employee") || lower.contains("wage") || lower.contains("staff") || lower.contains("labor") || lower.contains("helper") -> Color(0xFFB32624) // Premium Red
        lower.contains("travel") || lower.contains("fuel") || lower.contains("petrol") || lower.contains("diesel") || lower.contains("car") || lower.contains("bike") || lower.contains("cab") || lower.contains("taxi") || lower.contains("bus") -> Color(0xFF8BC34A) // Light Green
        lower.contains("rent") || lower.contains("room") || lower.contains("office") || lower.contains("home") || lower.contains("flat") || lower.contains("building") -> Color(0xFF4CAF50) // Green
        lower.contains("internet") || lower.contains("wifi") || lower.contains("broadband") || lower.contains("data") || lower.contains("net") -> Color(0xFF00BCD4) // Cyan
        lower.contains("electricity") || lower.contains("power") || lower.contains("bolt") || lower.contains("bill") -> Color(0xFFFF9800) // Orange
        lower.contains("tea") || lower.contains("snack") || lower.contains("coffee") || lower.contains("beverage") -> Color(0xFF8D6E63) // Brown
        lower.contains("courier") || lower.contains("post") || lower.contains("mail") || lower.contains("delivery") -> Color(0xFF9C27B0) // Magenta Purple
        lower.contains("maintenance") || lower.contains("repair") || lower.contains("service") || lower.contains("build") || lower.contains("fix") -> Color(0xFF607D8B) // Blue-Grey
        lower.contains("paper") || lower.contains("book") || lower.contains("stationary") || lower.contains("xerox") || lower.contains("print") || lower.contains("copy") -> Color(0xFF3F51B5) // Indigo
        lower.contains("commission") || lower.contains("bonus") || lower.contains("earning") || lower.contains("incentive") -> Color(0xFF3B82F6) // Bright Blue
        else -> Color(0xFF3B82F6) // Default folder color (blue) or primary color
    }
}

private fun getColorForIconName(iconName: String?): Color {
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
        "Paper" -> Color(0xFF3F51B5)      // Indigo
        "Ink" -> Color(0xFFE91E63)        // Pink
        "Electricity" -> Color(0xFFFF9800) // Orange / Amber
        "Rent" -> Color(0xFF4CAF50)        // Green
        "Tea/Snacks" -> Color(0xFF8D6E63)  // Brown
        "Internet" -> Color(0xFF00BCD4)   // Cyan
        "Maintenance" -> Color(0xFF607D8B) // Blue-Grey
        "Courier" -> Color(0xFF9C27B0)     // Purple
        "Salary" -> Color(0xFFB32624)      // Premium Red (Salary)
        "Special" -> Color(0xFFFFB300)     // Gold
        "Fuel/Travel" -> Color(0xFF8BC34A)  // Light Green
        "Marketing/Ads" -> Color(0xFFB32624) // Premium Red (Marketing/Ads)
        "Software/SaaS" -> Color(0xFF00BCD4)  // Cyan
        "Tax/Govt Fees" -> Color(0xFF795548)  // Brown
        "Water/Utilities" -> Color(0xFF2196F3) // Blue
        "Office Hardware" -> Color(0xFF9E9E9E) // Grey
        "Others" -> Color(0xFF757575)      // Grey
        else -> Color(0xFF757575)
    }
}



@Composable
fun ExpenseItemCard(
    expense: Expense,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val isDark = MaterialTheme.colorScheme.background == Color(0xFF090D16)
    val dateFormat = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()) }
    val context = LocalContext.current

    val categoryColor = if (!expense.iconName.isNullOrBlank()) {
        getColorForIconName(expense.iconName)
    } else {
        when (expense.category.lowercase()) {
            "paper" -> Color(0xFF3F51B5)
            "ink" -> Color(0xFFE91E63)
            "electricity" -> Color(0xFFFBC02D)
            "rent" -> Color(0xFF4CAF50)
            "tea/snacks" -> Color(0xFF8D6E63)
            "internet" -> Color(0xFF00BCD4)
            "maintenance" -> Color(0xFF607D8B)
            else -> Color.Gray
        }
    }

    val categoryIcon = if (!expense.iconName.isNullOrBlank()) {
        getIconVectorForName(expense.iconName)
    } else {
        when (expense.category.lowercase()) {
            "paper" -> Icons.Default.Menu
            "ink" -> Icons.Default.Create
            "electricity" -> Icons.Default.Warning
            "rent" -> Icons.Default.Home
            "tea/snacks" -> Icons.Default.Face
            "internet" -> Icons.Default.Share
            "maintenance" -> Icons.Default.Settings
            else -> Icons.Default.Info
        }
    }

    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onEdit() }
    ) {
        Row(
            modifier = Modifier
                .padding(12.dp)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(categoryColor.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = categoryIcon,
                    contentDescription = expense.category,
                    tint = categoryColor,
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = expense.category,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    
                    Text(
                        text = (if (expense.isIncome) "+" else "-") + "₹${expense.amount.toInt()}",
                        color = if (expense.isIncome) Color(0xFF10B981) else MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        maxLines = 1
                    )
                }

                Spacer(modifier = Modifier.height(2.dp))

                Text(
                    text = if (expense.notes.isBlank()) "No description" else expense.notes,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = dateFormat.format(Date(expense.date)),
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        if (!expense.receiptPath.isNullOrBlank()) {
                            var showReceiptPreview by remember { mutableStateOf(false) }

                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(28.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(MaterialTheme.colorScheme.outlineVariant)
                                    .clickable { showReceiptPreview = true }
                            ) {
                                AsyncImage(
                                    model = File(expense.receiptPath),
                                    contentDescription = "Receipt Thumbnail",
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = androidx.compose.ui.layout.ContentScale.Crop
                                )
                            }

                            if (showReceiptPreview) {
                                AlertDialog(
                                    onDismissRequest = { showReceiptPreview = false },
                                    title = { Text("Receipt Document") },
                                    text = {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(300.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            AsyncImage(
                                                model = File(expense.receiptPath),
                                                contentDescription = "Receipt Full View",
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .clip(RoundedCornerShape(8.dp)),
                                                contentScale = androidx.compose.ui.layout.ContentScale.Fit
                                            )
                                        }
                                    },
                                    confirmButton = {
                                        TextButton(onClick = { showReceiptPreview = false }) {
                                            Text("Close")
                                        }
                                    },
                                    dismissButton = {
                                        TextButton(
                                            onClick = {
                                                val success = downloadReceiptToPublicFolder(context, expense.receiptPath)
                                                if (success) {
                                                    Toast.makeText(context, "Receipt saved to Downloads folder!", Toast.LENGTH_LONG).show()
                                                } else {
                                                    Toast.makeText(context, "Failed to save receipt.", Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Download,
                                                contentDescription = "Download Receipt",
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Download")
                                        }
                                    }
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = categoryColor.copy(alpha = 0.12f)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center, 
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = expense.paymentMode,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = categoryColor
                                )
                            }
                        }

                        IconButton(
                            onClick = onDelete
                        ) {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = "Delete",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
