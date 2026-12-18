package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.models.ServiceTemplate
import com.example.data.models.ExpenseTemplate
import com.example.ui.viewmodel.CscViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TemplatesScreen(
    viewModel: CscViewModel,
    modifier: Modifier = Modifier
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    
    // Service templates state
    val serviceTemplates by viewModel.templates.collectAsState()
    var showAddServiceDialog by remember { mutableStateOf(false) }
    var editingServiceTemplate by remember { mutableStateOf<ServiceTemplate?>(null) }
    var deletingServiceTemplate by remember { mutableStateOf<ServiceTemplate?>(null) }

    // Expense templates state
    val expenseTemplates by viewModel.expenseTemplates.collectAsState()
    var showAddExpenseDialog by remember { mutableStateOf(false) }
    var editingExpenseTemplate by remember { mutableStateOf<ExpenseTemplate?>(null) }
    var deletingExpenseTemplate by remember { mutableStateOf<ExpenseTemplate?>(null) }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    if (selectedTab == 0) {
                        showAddServiceDialog = true
                    } else {
                        showAddExpenseDialog = true
                    }
                },
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.testTag("add_template_fab")
            ) {
                Icon(Icons.Default.Add, contentDescription = "Add Template")
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
        modifier = modifier.fillMaxSize()
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            // Header Title
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Templates Management",
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Manage standard charges and recurring entry templates in one place.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Modern responsive segmented tab selector
            val isDark = MaterialTheme.colorScheme.background == Color(0xFF090D16)
            val activeBgColor = if (isDark) Color(0xFF1E293B) else Color.White
            val activeContentColor = if (isDark) Color(0xFF38BDF8) else Color(0xFF2563EB)
            val inactiveContentColor = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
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
                val templateTabs = listOf(
                    Pair("Service Templates", Icons.Default.Category),
                    Pair("Daily Templates", Icons.Default.Receipt)
                )
                templateTabs.forEachIndexed { index, (title, icon) ->
                    val isSelected = selectedTab == index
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
                            .clickable { selectedTab = index }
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
                                tint = if (isSelected) activeContentColor else inactiveContentColor,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = title,
                                fontSize = 11.sp,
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

            // List Display
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            ) {
                if (selectedTab == 0) {
                    // Service Templates Tab
                    if (serviceTemplates.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "No service templates created.\nTap '+' to set up quick-log templates for services.",
                                textAlign = TextAlign.Center,
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 240.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 80.dp)
                        ) {
                            items(serviceTemplates, key = { it.id }) { template ->
                                ServiceTemplateItem(
                                    template = template,
                                    onEdit = { editingServiceTemplate = template },
                                    onDelete = { deletingServiceTemplate = template }
                                )
                            }
                        }
                    }
                } else {
                    // Expense Templates Tab
                    if (expenseTemplates.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "No templates created.\nTap '+' to set up quick-log templates for daily expenses or income.",
                                textAlign = TextAlign.Center,
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 240.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 80.dp)
                        ) {
                            items(expenseTemplates, key = { it.id ?: 0 }) { template ->
                                ExpenseTemplateItem(
                                    template = template,
                                    onEdit = { editingExpenseTemplate = template },
                                    onDelete = { deletingExpenseTemplate = template }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // --- Service Template Dialogs ---
    if (showAddServiceDialog) {
        ServiceTemplateEntryDialog(
            onDismiss = { showAddServiceDialog = false },
            onSave = { name, charge, cost ->
                viewModel.addServiceTemplate(name, charge, cost)
                showAddServiceDialog = false
            }
        )
    }

    if (editingServiceTemplate != null) {
        val t = editingServiceTemplate!!
        ServiceTemplateEntryDialog(
            template = t,
            onDismiss = { editingServiceTemplate = null },
            onSave = { name, charge, cost ->
                viewModel.updateServiceTemplate(t.copy(name = name, defaultCharge = charge, defaultCost = cost, isCustom = true))
                editingServiceTemplate = null
            }
        )
    }

    if (deletingServiceTemplate != null) {
        val t = deletingServiceTemplate!!
        AlertDialog(
            onDismissRequest = { deletingServiceTemplate = null },
            title = { Text("Delete Service Template") },
            text = { Text("Are you sure you want to delete the template for '${t.name}'?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteServiceTemplate(t)
                        deletingServiceTemplate = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingServiceTemplate = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    // --- Expense/Income Template Dialogs ---
    if (showAddExpenseDialog) {
        ExpenseTemplateEntryDialog(
            viewModel = viewModel,
            onDismiss = { showAddExpenseDialog = false },
            onSave = { name, amount, icon, mode, isIncome ->
                viewModel.addExpenseTemplate(name, amount, icon, mode, isIncome)
                showAddExpenseDialog = false
            }
        )
    }

    if (editingExpenseTemplate != null) {
        val t = editingExpenseTemplate!!
        ExpenseTemplateEntryDialog(
            viewModel = viewModel,
            template = t,
            onDismiss = { editingExpenseTemplate = null },
            onSave = { name, amount, icon, mode, isIncome ->
                viewModel.updateExpenseTemplate(t.copy(name = name, defaultAmount = amount, iconName = icon, defaultPaymentMode = mode, isIncome = isIncome))
                editingExpenseTemplate = null
            }
        )
    }

    if (deletingExpenseTemplate != null) {
        val t = deletingExpenseTemplate!!
        AlertDialog(
            onDismissRequest = { deletingExpenseTemplate = null },
            title = { Text("Delete Expense Template") },
            text = { Text("Are you sure you want to delete the template for '${t.name}'?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteExpenseTemplate(t)
                        deletingExpenseTemplate = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingExpenseTemplate = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
fun ServiceTemplateItem(
    template: ServiceTemplate,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val profit = template.defaultCharge - template.defaultCost
    val isDark = MaterialTheme.colorScheme.background == Color(0xFF090D16)

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isDark) Color(0xFF0F1420) else Color.White
        ),
        border = BorderStroke(
            width = 1.dp,
            color = if (isDark) Color(0xFF1E283E) else Color(0xFFE2E8F0)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onEdit() }
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = template.name,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Column(modifier = Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
                    Text("Charge", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    Text("₹${template.defaultCharge.toInt()}", fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Column(modifier = Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
                    Text("Cost", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    Text("₹${template.defaultCost.toInt()}", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = MaterialTheme.colorScheme.error.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Column(modifier = Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.SpaceBetween) {
                    Text("Profit", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    Text("₹${profit.toInt()}", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color(0xFF10B981), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onEdit) {
                    Icon(Icons.Default.Edit, contentDescription = "Edit Template", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = "Delete Template",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun ExpenseTemplateItem(
    template: ExpenseTemplate,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val iconVector = getIconVectorForName(template.iconName)
    val iconColor = getColorForIconName(template.iconName)
    val isDark = MaterialTheme.colorScheme.background == Color(0xFF090D16)

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isDark) Color(0xFF0F1420) else Color.White
        ),
        border = BorderStroke(
            width = 1.dp,
            color = if (isDark) Color(0xFF1E283E) else Color(0xFFE2E8F0)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (template.id != -999) {
                    Modifier.clickable { onEdit() }
                } else {
                    Modifier
                }
            )
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(iconColor.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = iconVector,
                        contentDescription = null,
                        tint = iconColor,
                        modifier = Modifier.size(16.dp)
                    )
                }

                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val badgeColor = if (template.isIncome) Color(0xFF10B981) else MaterialTheme.colorScheme.error
                    val badgeBg = badgeColor.copy(alpha = 0.12f)
                    val badgeText = if (template.isIncome) "Income" else "Expense"
                    
                    Text(
                        text = badgeText,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = badgeColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .background(badgeBg, RoundedCornerShape(4.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )

                    Text(
                        text = template.defaultPaymentMode,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = template.name,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(4.dp))

            val displayAmount = if (template.defaultAmount != null) {
                "${if (template.isIncome) "+" else "-"} ₹${template.defaultAmount.toInt()}"
            } else {
                "No Default Amount"
            }
            Text(
                text = displayAmount,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (template.isIncome && template.defaultAmount != null) Color(0xFF10B981) else if (template.defaultAmount != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (template.id != -999) {
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Default.Edit, contentDescription = "Edit Template", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onDelete) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = "Delete Template",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                } else {
                    Text(
                        text = "System Default",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFFFB300),
                        maxLines = 1,
                        modifier = Modifier
                            .background(Color(0xFFFFB300).copy(alpha = 0.12f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun ServiceTemplateEntryDialog(
    template: ServiceTemplate? = null,
    onDismiss: () -> Unit,
    onSave: (name: String, charge: Double, cost: Double) -> Unit
) {
    val focusManager = LocalFocusManager.current
    var showValidationErrors by remember { mutableStateOf(false) }

    val serviceNameFocusRequester = remember { FocusRequester() }
    val chargeFocusRequester = remember { FocusRequester() }
    val costFocusRequester = remember { FocusRequester() }

    var name by remember { mutableStateOf(template?.name ?: "") }
    var charge by remember { mutableStateOf(template?.defaultCharge?.toInt()?.toString() ?: "") }
    var cost by remember { mutableStateOf(template?.defaultCost?.toInt()?.toString() ?: "") }

    val handleSave = {
        if (name.isNotBlank() && charge.isNotBlank()) {
            val cCharge = charge.toDoubleOrNull() ?: 0.0
            val cCost = cost.toDoubleOrNull() ?: 0.0
            onSave(name.trim(), cCharge, cCost)
        } else {
            showValidationErrors = true
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (template == null) "Create Custom Service" else "Edit Template") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        if (it.isNotBlank()) showValidationErrors = false
                    },
                    label = { Text("Service Template Name *") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 52.dp)
                        .focusRequester(serviceNameFocusRequester),
                    textStyle = LocalTextStyle.current.copy(lineHeight = 22.sp),
                    singleLine = true,
                    isError = showValidationErrors && name.isBlank(),
                    supportingText = if (showValidationErrors && name.isBlank()) {
                        { Text("Template name is required", color = MaterialTheme.colorScheme.error) }
                    } else null,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(onNext = { chargeFocusRequester.requestFocus() })
                )

                OutlinedTextField(
                    value = charge,
                    onValueChange = {
                        charge = it
                        if (it.isNotBlank()) showValidationErrors = false
                    },
                    label = { Text("Default Charge (₹) *") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(onNext = { costFocusRequester.requestFocus() }),
                    isError = showValidationErrors && charge.isBlank(),
                    supportingText = if (showValidationErrors && charge.isBlank()) {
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
                    value = cost,
                    onValueChange = { cost = it },
                    label = { Text("Default Cost (₹)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        focusManager.clearFocus()
                        handleSave()
                    }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 52.dp)
                        .focusRequester(costFocusRequester),
                    textStyle = LocalTextStyle.current.copy(lineHeight = 22.sp),
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(
                onClick = handleSave,
                enabled = name.isNotBlank() && charge.isNotBlank()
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

@Composable
fun ExpenseTemplateEntryDialog(
    viewModel: CscViewModel,
    template: ExpenseTemplate? = null,
    onDismiss: () -> Unit,
    onSave: (name: String, amount: Double?, iconName: String?, paymentMode: String, isIncome: Boolean) -> Unit
) {
    val focusManager = LocalFocusManager.current
    var showValidationErrors by remember { mutableStateOf(false) }

    val nameFocusRequester = remember { FocusRequester() }
    val amountFocusRequester = remember { FocusRequester() }

    var name by remember { mutableStateOf(template?.name ?: "") }
    var amount by remember { mutableStateOf(template?.defaultAmount?.toInt()?.toString() ?: "") }
    var paymentMode by remember { mutableStateOf(template?.defaultPaymentMode ?: "Cash") }
    var iconName by remember { mutableStateOf(template?.iconName ?: "Others") }
    var isIncome by remember { mutableStateOf(template?.isIncome ?: false) }

    val handleSave = {
        if (name.isNotBlank()) {
            val amt = amount.toDoubleOrNull()
            onSave(name.trim(), amt, iconName, paymentMode, isIncome)
        } else {
            showValidationErrors = true
        }
    }
    
    val iconOptions = listOf(
        "Paper" to Icons.Default.Description,
        "Ink" to Icons.Default.Brush,
        "Electricity" to Icons.Default.Bolt,
        "Rent" to Icons.Default.Home,
        "Tea/Snacks" to Icons.Default.LocalCafe,
        "Internet" to Icons.Default.Wifi,
        "Maintenance" to Icons.Default.Build,
        "Courier" to Icons.Default.LocalPostOffice,
        "Salary" to Icons.Default.People,
        "Special" to Icons.Default.Star,
        "Fuel/Travel" to Icons.Default.DirectionsCar,
        "Marketing/Ads" to Icons.Default.Share,
        "Software/SaaS" to Icons.Default.Computer,
        "Tax/Govt Fees" to Icons.Default.AccountBalance,
        "Water/Utilities" to Icons.Default.LocalDrink,
        "Office Hardware" to Icons.Default.Settings,
        "Others" to Icons.Default.Category
    )

    LaunchedEffect(name) {
        if (name.isNotBlank() && template == null) {
            iconName = viewModel.getAutoIconForExpense(name)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (template == null) {
                    if (isIncome) "Create Income Template" else "Create Expense Template"
                } else {
                    if (isIncome) "Edit Income Template" else "Edit Expense Template"
                }
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Template Type", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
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
                            .clickable { isIncome = false }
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
                            .clickable { isIncome = true }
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

                Spacer(modifier = Modifier.height(4.dp))

                Text("Template Name / Category *", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        if (it.isNotBlank()) showValidationErrors = false
                    },
                    placeholder = { Text(if (isIncome) "e.g. Sales, Net Profit, Bonus" else "e.g. Monthly Broadband, Paper Box") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 52.dp)
                        .focusRequester(nameFocusRequester),
                    textStyle = LocalTextStyle.current.copy(lineHeight = 22.sp),
                    singleLine = true,
                    shape = RoundedCornerShape(8.dp),
                    isError = showValidationErrors && name.isBlank(),
                    supportingText = if (showValidationErrors && name.isBlank()) {
                        { Text("Template name is required", color = MaterialTheme.colorScheme.error) }
                    } else null,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(onNext = { amountFocusRequester.requestFocus() })
                )

                OutlinedTextField(
                    value = amount,
                    onValueChange = { amount = it },
                    label = { Text("Default Amount (₹) - Optional") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        focusManager.clearFocus()
                        handleSave()
                    }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 52.dp)
                        .focusRequester(amountFocusRequester),
                    textStyle = LocalTextStyle.current.copy(lineHeight = 22.sp),
                    singleLine = true,
                    shape = RoundedCornerShape(8.dp)
                )

                Text("Default Payment Mode", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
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

                Text("Select Default Icon", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    iconOptions.forEach { (iName, vector) ->
                        val isSelected = iconName == iName
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .clickable { iconName = iName }
                                .padding(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isSelected) MaterialTheme.colorScheme.primaryContainer 
                                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                    )
                                    .border(
                                        width = if (isSelected) 2.dp else 1.dp,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                        shape = CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = vector,
                                    contentDescription = iName,
                                    tint = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(iName, fontSize = 10.sp, color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = handleSave,
                enabled = name.isNotBlank()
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

// Icon helper functions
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
        "Insurance" -> Icons.Default.Security
        "Education" -> Icons.Default.School
        "Investment" -> Icons.Default.TrendingUp
        "Loan/EMI" -> Icons.Default.CreditCard
        "Stationery" -> Icons.Default.Edit
        "Others" -> Icons.Default.Category
        else -> Icons.Default.Category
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
        "Fuel/Travel" -> Color(0xFF0EA5E9) // Sky Blue
        "Marketing/Ads" -> Color(0xFF8B5CF6) // Purple
        "Software/SaaS" -> Color(0xFF3F51B5) // Indigo
        "Tax/Govt Fees" -> Color(0xFF708090) // Slate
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
