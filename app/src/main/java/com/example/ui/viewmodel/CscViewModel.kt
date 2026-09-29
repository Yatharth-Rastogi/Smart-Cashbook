package com.example.ui.viewmodel

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppDatabase
import com.example.data.models.CustomerSummary
import com.example.data.models.Expense
import com.example.data.models.ExpenseTemplate
import com.example.data.models.ServiceTemplate
import com.example.data.models.Transaction
import com.example.data.models.SubLedger
import com.example.data.repository.CscRepository
import com.example.data.repository.CloudSyncManager
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.Calendar

enum class DateFilterType {
    ALL, TODAY, YESTERDAY, THIS_WEEK, THIS_MONTH, THIS_YEAR, CUSTOM
}

class CscViewModel(application: Application) : AndroidViewModel(application) {

    private val repository: CscRepository
    private val cloudSyncManager = CloudSyncManager(application)
    private var isRestoringFromCloud = false

    val isLoggedIn: StateFlow<Boolean> = cloudSyncManager.isLoggedIn
    val currentUserEmail: StateFlow<String?> = cloudSyncManager.currentUserEmail
    val syncStatus: StateFlow<String> = cloudSyncManager.syncStatus
    val lastSyncTime: StateFlow<Long?> = cloudSyncManager.lastSyncTime

    init {
        val database = AppDatabase.getDatabase(application)
        repository = CscRepository(
            database.serviceTemplateDao(),
            database.transactionDao(),
            database.expenseDao(),
            database.expenseTemplateDao(),
            database.subLedgerDao()
        )
        
        viewModelScope.launch {
            repository.checkAndPrepopulateTemplates()
        }

        // Automatically pull cloud backup if the local database is empty and user is logged in
        viewModelScope.launch {
            cloudSyncManager.isLoggedIn.collect { loggedIn ->
                if (loggedIn) {
                    val count = repository.getTransactionCount()
                    if (count == 0) {
                        android.util.Log.d("CscViewModel", "Local database is empty. Checking cloud for backup...")
                        restoreFromCloud { success, message ->
                            android.util.Log.d("CscViewModel", "Auto-restore result: success=$success, message=$message")
                        }
                    }
                }
            }
        }
    }

    val templates: StateFlow<List<ServiceTemplate>> = repository.allTemplates
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val transactions: StateFlow<List<Transaction>> = repository.allTransactions
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val expenses: StateFlow<List<Expense>> = repository.allExpenses
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val subLedgers: StateFlow<List<SubLedger>> = repository.allSubLedgers
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val todayNetProfitFromTransactions: StateFlow<Double> = transactions.map { list ->
        val calendar = Calendar.getInstance()
        calendar.set(Calendar.HOUR_OF_DAY, 0)
        calendar.set(Calendar.MINUTE, 0)
        calendar.set(Calendar.SECOND, 0)
        calendar.set(Calendar.MILLISECOND, 0)
        val todayStart = calendar.timeInMillis
        val todayEnd = todayStart + 24 * 60 * 60 * 1000L - 1
        
        list.filter { it.date in todayStart..todayEnd }.sumOf { it.profit }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0.0)

    val expenseTemplates: StateFlow<List<ExpenseTemplate>> = combine(
        repository.allExpenseTemplates,
        todayNetProfitFromTransactions
    ) { dbTemplates, dynamicProfit ->
        val list = mutableListOf<ExpenseTemplate>()
        list.add(
            ExpenseTemplate(
                id = -999,
                name = "Today's Net Profit",
                defaultAmount = dynamicProfit,
                iconName = "Special",
                defaultPaymentMode = "Cash",
                isIncome = true
            )
        )
        list.addAll(dbTemplates.filter { it.name != "Today's Net Profit" })
        list
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val rawCustomerSummaries: StateFlow<List<CustomerSummary>> = repository.customerSummaries
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val sharedPrefs = application.getSharedPreferences("csc_prefs", Context.MODE_PRIVATE)
    private val _monthlyBudget = MutableStateFlow(sharedPrefs.getFloat("monthly_budget", 0f).toDouble())
    val monthlyBudget: StateFlow<Double> = _monthlyBudget.asStateFlow()

    fun updateMonthlyBudget(budget: Double) {
        sharedPrefs.edit().putFloat("monthly_budget", budget.toFloat()).apply()
        _monthlyBudget.value = budget
    }

    private val _appTheme = MutableStateFlow(sharedPrefs.getString("app_theme", "device") ?: "device")
    val appTheme: StateFlow<String> = _appTheme.asStateFlow()

    fun updateAppTheme(theme: String) {
        sharedPrefs.edit().putString("app_theme", theme).apply()
        _appTheme.value = theme
    }

    private val _authChoice = MutableStateFlow(sharedPrefs.getString("auth_choice", "none") ?: "none")
    val authChoice: StateFlow<String> = _authChoice.asStateFlow()

    fun setAuthChoice(choice: String) {
        sharedPrefs.edit().putString("auth_choice", choice).apply()
        _authChoice.value = choice
    }

    private val _userDisplayName = MutableStateFlow(
        (sharedPrefs.getString("user_name", "Admin") ?: "Admin").take(30)
    )
    val userDisplayName: StateFlow<String> = _userDisplayName.asStateFlow()

    fun setDisplayName(name: String) {
        val sanitized = name.trim().take(30).ifEmpty { "Admin" }
        sharedPrefs.edit().putString("user_name", sanitized).apply()
        _userDisplayName.value = sanitized
    }

    fun hasLoggedInWithGoogleBefore(email: String?): Boolean {
        if (email.isNullOrBlank()) return false
        return sharedPrefs.getBoolean("has_logged_in_google_${email.trim().lowercase()}", false)
    }

    fun setLoggedInWithGoogleBefore(email: String?, value: Boolean) {
        if (email.isNullOrBlank()) return
        sharedPrefs.edit().putBoolean("has_logged_in_google_${email.trim().lowercase()}", value).apply()
    }

    val txSearchQuery = MutableStateFlow("")
    val txDateFilter = MutableStateFlow(DateFilterType.ALL)
    val customStartDate = MutableStateFlow<Long?>(null)
    val customEndDate = MutableStateFlow<Long?>(null)

    // Persist reports/analytics screen filter state across screens
    val reportsSelectedFilter = MutableStateFlow(DateFilterType.THIS_MONTH)
    val reportsCustomStartDate = MutableStateFlow<Long?>(null)
    val reportsCustomEndDate = MutableStateFlow<Long?>(null)
    val reportsSelectedTabIndex = MutableStateFlow(0)
    val dailyEntriesStartDate = MutableStateFlow<Long?>(null)
    val dailyEntriesEndDate = MutableStateFlow<Long?>(null)

    val filteredTransactions: StateFlow<List<Transaction>> = combine(
        transactions,
        txSearchQuery,
        txDateFilter,
        customStartDate,
        customEndDate
    ) { txList, query, filter, start, end ->
        var result = txList

        if (query.isNotEmpty()) {
            result = result.filter {
                it.serviceName.contains(query, ignoreCase = true) ||
                it.customerName.contains(query, ignoreCase = true) ||
                it.customerMobile.contains(query, ignoreCase = true) ||
                it.notes.contains(query, ignoreCase = true)
            }
        }

        if (filter != DateFilterType.ALL) {
            val calendar = Calendar.getInstance()
            calendar.set(Calendar.HOUR_OF_DAY, 0)
            calendar.set(Calendar.MINUTE, 0)
            calendar.set(Calendar.SECOND, 0)
            calendar.set(Calendar.MILLISECOND, 0)
            val todayStart = calendar.timeInMillis
            val todayEnd = todayStart + 24 * 60 * 60 * 1000L - 1

            result = when (filter) {
                DateFilterType.TODAY -> {
                    result.filter { it.date in todayStart..todayEnd }
                }
                DateFilterType.YESTERDAY -> {
                    val yesterdayStart = todayStart - 24 * 60 * 60 * 1000L
                    val yesterdayEnd = todayStart - 1
                    result.filter { it.date in yesterdayStart..yesterdayEnd }
                }
                DateFilterType.THIS_WEEK -> {
                    val weekStart = todayStart - 6 * 24 * 60 * 60 * 1000L
                    result.filter { it.date >= weekStart }
                }
                DateFilterType.THIS_MONTH -> {
                    val monthStart = todayStart - 29 * 24 * 60 * 60 * 1000L
                    result.filter { it.date >= monthStart }
                }
                DateFilterType.THIS_YEAR -> {
                    calendar.set(Calendar.DAY_OF_YEAR, 1)
                    val yearStart = calendar.timeInMillis
                    result.filter { it.date >= yearStart }
                }
                DateFilterType.CUSTOM -> {
                    val s = start ?: 0L
                    val e = if (end != null) end + 24 * 60 * 60 * 1000L - 1 else Long.MAX_VALUE
                    result.filter { it.date in s..e }
                }
                else -> result
            }
        }
        result.sortedByDescending { if (it.date > 0L) it.date else 0L }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val filteredExpenses: StateFlow<List<Expense>> = combine(
        expenses,
        txSearchQuery,
        txDateFilter,
        customStartDate,
        customEndDate
    ) { expList, query, filter, start, end ->
        var result = expList

        if (query.isNotEmpty()) {
            result = result.filter {
                it.category.contains(query, ignoreCase = true) ||
                it.notes.contains(query, ignoreCase = true)
            }
        }

        if (filter != DateFilterType.ALL) {
            val calendar = Calendar.getInstance()
            calendar.set(Calendar.HOUR_OF_DAY, 0)
            calendar.set(Calendar.MINUTE, 0)
            calendar.set(Calendar.SECOND, 0)
            calendar.set(Calendar.MILLISECOND, 0)
            val todayStart = calendar.timeInMillis
            val todayEnd = todayStart + 24 * 60 * 60 * 1000L - 1

            result = when (filter) {
                DateFilterType.TODAY -> {
                    result.filter { it.date in todayStart..todayEnd }
                }
                DateFilterType.YESTERDAY -> {
                    val yesterdayStart = todayStart - 24 * 60 * 60 * 1000L
                    val yesterdayEnd = todayStart - 1
                    result.filter { it.date in yesterdayStart..yesterdayEnd }
                }
                DateFilterType.THIS_WEEK -> {
                    val weekStart = todayStart - 6 * 24 * 60 * 60 * 1000L
                    result.filter { it.date >= weekStart }
                }
                DateFilterType.THIS_MONTH -> {
                    val monthStart = todayStart - 29 * 24 * 60 * 60 * 1000L
                    result.filter { it.date >= monthStart }
                }
                DateFilterType.THIS_YEAR -> {
                    calendar.set(Calendar.DAY_OF_YEAR, 1)
                    val yearStart = calendar.timeInMillis
                    result.filter { it.date >= yearStart }
                }
                DateFilterType.CUSTOM -> {
                    val s = start ?: 0L
                    val e = if (end != null) end + 24 * 60 * 60 * 1000L - 1 else Long.MAX_VALUE
                    result.filter { it.date in s..e }
                }
                else -> result
            }
        }
        result.sortedByDescending { if (it.date > 0L) it.date else 0L }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val filteredStats = filteredTransactions.map { list ->
        val totalRevenue = list.sumOf { it.amountCharged }
        val totalCost = list.sumOf { it.serviceCost }
        val totalProfit = list.sumOf { it.profit }
        val cashRevenue = list.filter { it.paymentMode.equals("Cash", true) }.sumOf { it.amountCharged }
        val onlineRevenue = list.filter { it.paymentMode.equals("Online", true) }.sumOf { it.amountCharged }
        val aepsRevenue = list.filter { it.paymentMode.equals("AEPS", true) }.sumOf { it.amountCharged }
        
        FilteredStats(
            count = list.size,
            revenue = totalRevenue,
            cost = totalCost,
            profit = totalProfit,
            cash = cashRevenue,
            online = onlineRevenue,
            aeps = aepsRevenue
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), FilteredStats())

    val customerSearchQuery = MutableStateFlow("")
    val filteredCustomerSummaries: StateFlow<List<CustomerSummary>> = combine(
        rawCustomerSummaries,
        customerSearchQuery
    ) { summaries, query ->
        if (query.isEmpty()) {
            summaries
        } else {
            summaries.filter {
                it.name.contains(query, ignoreCase = true) ||
                it.mobile.contains(query, ignoreCase = true)
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private fun triggerAutomaticCloudBackup() {
        viewModelScope.launch {
            try {
                if (cloudSyncManager.isLoggedIn.value) {
                    val json = repository.exportBackupJson()
                    cloudSyncManager.backupToCloud(json)
                }
            } catch (e: Exception) {
                android.util.Log.e("CscViewModel", "Automatic backup to cloud failed", e)
            }
        }
    }

    fun addTransaction(
        customerName: String,
        customerMobile: String,
        serviceName: String,
        amountCharged: Double,
        serviceCost: Double,
        paymentMode: String,
        notes: String,
        date: Long = System.currentTimeMillis()
    ) {
        viewModelScope.launch {
            val cost = serviceCost
            val profit = amountCharged - cost
            val finalPaymentMode = if (paymentMode.isBlank()) "Cash" else paymentMode
            
            repository.insertTransaction(
                Transaction(
                    date = date,
                    customerName = customerName.trim(),
                    customerMobile = customerMobile.trim(),
                    serviceName = serviceName.trim(),
                    amountCharged = amountCharged,
                    serviceCost = cost,
                    profit = profit,
                    paymentMode = finalPaymentMode.trim(),
                    notes = notes.trim()
                )
            )
            triggerAutomaticCloudBackup()
        }
    }

    fun updateTransaction(transaction: Transaction) {
        viewModelScope.launch {
            repository.updateTransaction(transaction)
            triggerAutomaticCloudBackup()
        }
    }

    fun deleteTransaction(transaction: Transaction) {
        viewModelScope.launch {
            repository.deleteTransaction(transaction)
            triggerAutomaticCloudBackup()
        }
    }

    fun addExpense(
        category: String,
        amount: Double,
        paymentMode: String,
        notes: String,
        receiptPath: String? = null,
        iconName: String? = null,
        date: Long = System.currentTimeMillis(),
        isIncome: Boolean = false,
        subLedgerId: Int? = null
    ) {
        viewModelScope.launch {
            val receiptBase64 = receiptPath?.let { fileToBase64(it) }
            repository.insertExpense(
                Expense(
                    date = date,
                    category = category.trim(),
                    amount = amount,
                    paymentMode = paymentMode.trim(),
                    notes = notes.trim(),
                    receiptPath = receiptPath,
                    iconName = iconName ?: getAutoIconForExpense(category),
                    receiptBase64 = receiptBase64,
                    isIncome = isIncome,
                    subLedgerId = subLedgerId
                )
            )
            triggerAutomaticCloudBackup()
        }
    }

    fun addSubLedger(name: String, description: String = "") {
        viewModelScope.launch {
            repository.insertSubLedger(SubLedger(name = name.trim(), description = description.trim()))
            triggerAutomaticCloudBackup()
        }
    }

    fun updateSubLedger(subLedger: SubLedger) {
        viewModelScope.launch {
            repository.updateSubLedger(subLedger)
            triggerAutomaticCloudBackup()
        }
    }

    fun deleteSubLedger(subLedger: SubLedger) {
        viewModelScope.launch {
            repository.deleteSubLedger(subLedger)
            triggerAutomaticCloudBackup()
        }
    }

    fun updateExpense(expense: Expense) {
        viewModelScope.launch {
            val updatedExpense = if (expense.receiptPath != null && expense.receiptBase64 == null) {
                expense.copy(receiptBase64 = fileToBase64(expense.receiptPath))
            } else if (expense.receiptPath == null) {
                expense.copy(receiptBase64 = null)
            } else {
                expense
            }
            repository.updateExpense(updatedExpense)
            triggerAutomaticCloudBackup()
        }
    }

    private fun fileToBase64(filePath: String): String? {
        return try {
            val file = java.io.File(filePath)
            if (file.exists()) {
                val bytes = file.readBytes()
                android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
            } else {
                null
            }
        } catch (e: Exception) {
            android.util.Log.e("CscViewModel", "Failed to convert file to base64", e)
            null
        }
    }

    fun getAutoIconForExpense(name: String): String {
        val lower = name.lowercase()
        return when {
            lower.contains("medical") || lower.contains("doctor") || lower.contains("medicine") || lower.contains("health") || lower.contains("hospital") || lower.contains("pharma") || lower.contains("clinic") || lower.contains("pill") -> "Medical"
            lower.contains("groceries") || lower.contains("grocery") || lower.contains("ration") || lower.contains("vegetable") || lower.contains("milk") || lower.contains("supermarket") || lower.contains("mart") -> "Groceries"
            lower.contains("shopping") || lower.contains("shoping") || lower.contains("clothes") || lower.contains("shoe") || lower.contains("dress") || lower.contains("mall") || lower.contains("purchase") -> "Shopping"
            lower.contains("food") || lower.contains("dining") || lower.contains("restaurant") || lower.contains("hotel") || lower.contains("swiggy") || lower.contains("zomato") || lower.contains("eat") || lower.contains("dinner") || lower.contains("meal") -> "Food"
            lower.contains("entertainment") || lower.contains("movie") || lower.contains("netflix") || lower.contains("game") || lower.contains("esport") || lower.contains("theatre") || lower.contains("show") || lower.contains("cinema") || lower.contains("fun") -> "Entertainment"
            lower.contains("sales") || lower.contains("sale") || lower.contains("billing") || lower.contains("sold") -> "Sales"
            lower.contains("commission") || lower.contains("broker") || lower.contains("incentive") -> "Commission"
            lower.contains("service fee") || lower.contains("fee") || lower.contains("charge") || lower.contains("consulting") -> "Service Fee"
            lower.contains("bonus") || lower.contains("gift") || lower.contains("reward") -> "Bonus"
            lower.contains("paper") || lower.contains("print") || lower.contains("xerox") || lower.contains("photocopy") || lower.contains("sheet") -> "Paper"
            lower.contains("ink") || lower.contains("cartridge") || lower.contains("toner") || lower.contains("color") -> "Ink"
            lower.contains("electricity") || lower.contains("power") || lower.contains("electric") || lower.contains("bill") && lower.contains("elect") || lower.contains("light") -> "Electricity"
            lower.contains("rent") || lower.contains("room") || lower.contains("shop") -> "Rent"
            lower.contains("tea") || lower.contains("snack") || lower.contains("coffee") || lower.contains("biscuit") || lower.contains("samosa") -> "Tea/Snacks"
            lower.contains("internet") || lower.contains("wifi") || lower.contains("broadband") || lower.contains("fiber") || lower.contains("recharge") -> "Internet"
            lower.contains("maintenance") || lower.contains("repair") || lower.contains("clean") || lower.contains("servicing") || lower.contains("tool") -> "Maintenance"
            lower.contains("courier") || lower.contains("post") || lower.contains("speed post") || lower.contains("parcel") || lower.contains("delivery") -> "Courier"
            lower.contains("salary") || lower.contains("staff") || lower.contains("wage") || lower.contains("helper") || lower.contains("employee") -> "Salary"
            lower.contains("insurance") || lower.contains("policy") || lower.contains("premium") || lower.contains("lic") -> "Insurance"
            lower.contains("education") || lower.contains("school") || lower.contains("college") || lower.contains("tuition") || lower.contains("course") || lower.contains("exam") || lower.contains("fees") || lower.contains("admission") -> "Education"
            lower.contains("investment") || lower.contains("mutual fund") || lower.contains("sip") || lower.contains("stock") || lower.contains("share") || lower.contains("gold") || lower.contains("saving") || lower.contains("fd") -> "Investment"
            lower.contains("loan") || lower.contains("emi") || lower.contains("interest") || lower.contains("bank emi") || lower.contains("debt") -> "Loan/EMI"
            lower.contains("stationery") || lower.contains("pen") || lower.contains("pencil") || lower.contains("stapler") || lower.contains("file") || lower.contains("diary") || lower.contains("notebook") || lower.contains("book") -> "Stationery"
            lower.contains("special") || lower.contains("important") -> "Special"
            lower.contains("fuel") || lower.contains("diesel") || lower.contains("petrol") || lower.contains("gas") || lower.contains("travel") || lower.contains("cab") || lower.contains("taxi") || lower.contains("fare") || lower.contains("auto") || lower.contains("vehicle") || lower.contains("car") || lower.contains("bike") || lower.contains("transport") -> "Fuel/Travel"
            lower.contains("ads") || lower.contains("advertise") || lower.contains("marketing") || lower.contains("promotion") || lower.contains("poster") || lower.contains("banner") || lower.contains("card") || lower.contains("visit") -> "Marketing/Ads"
            lower.contains("software") || lower.contains("saas") || lower.contains("subscription") || lower.contains("app") || lower.contains("license") || lower.contains("window") || lower.contains("antivirus") || lower.contains("hosting") || lower.contains("domain") -> "Software/SaaS"
            lower.contains("tax") || lower.contains("gst") || lower.contains("govt") || lower.contains("licence") || lower.contains("compliance") || lower.contains("fine") || lower.contains("challan") -> "Tax/Govt Fees"
            lower.contains("water") || lower.contains("utility") || lower.contains("garbage") || lower.contains("sewer") -> "Water/Utilities"
            lower.contains("hardware") || lower.contains("desktop") || lower.contains("computer") || lower.contains("keyboard") || lower.contains("mouse") || lower.contains("printer") || lower.contains("router") || lower.contains("monitor") || lower.contains("cable") || lower.contains("accessory") || lower.contains("device") -> "Office Hardware"
            else -> "Others"
        }
    }

    // Expense Template Operations
    fun addExpenseTemplate(name: String, amount: Double?, iconName: String?, paymentMode: String = "Cash", isIncome: Boolean = false) {
        viewModelScope.launch {
            repository.insertExpenseTemplate(
                ExpenseTemplate(
                    name = name,
                    defaultAmount = amount,
                    iconName = iconName ?: getAutoIconForExpense(name),
                    defaultPaymentMode = paymentMode,
                    isIncome = isIncome
                )
            )
            triggerAutomaticCloudBackup()
        }
    }

    fun updateExpenseTemplate(template: ExpenseTemplate) {
        viewModelScope.launch {
            repository.updateExpenseTemplate(template)
            triggerAutomaticCloudBackup()
        }
    }

    fun deleteExpenseTemplate(template: ExpenseTemplate) {
        viewModelScope.launch {
            repository.deleteExpenseTemplate(template)
            triggerAutomaticCloudBackup()
        }
    }


    fun deleteExpense(expense: Expense) {
        viewModelScope.launch {
            repository.deleteExpense(expense)
            triggerAutomaticCloudBackup()
        }
    }
    
    fun clearAllData() {
        viewModelScope.launch {
            repository.clearAllTransactions()
            repository.clearAllExpenses()
            repository.clearAllSubLedgers()
            repository.clearAllServiceTemplates()
            repository.clearAllExpenseTemplates()
            updateMonthlyBudget(0.0) // clear the budget
            triggerAutomaticCloudBackup()
        }
    }

    fun addServiceTemplate(name: String, defaultCharge: Double, defaultCost: Double) {
        viewModelScope.launch {
            repository.insertTemplate(
                ServiceTemplate(
                    name = name.trim(),
                    defaultCharge = defaultCharge,
                    defaultCost = defaultCost,
                    isCustom = true
                )
            )
            triggerAutomaticCloudBackup()
        }
    }

    fun updateServiceTemplate(template: ServiceTemplate) {
        viewModelScope.launch {
            repository.updateTemplate(template)
            triggerAutomaticCloudBackup()
        }
    }

    fun deleteServiceTemplate(template: ServiceTemplate) {
        viewModelScope.launch {
            repository.deleteTemplate(template)
            triggerAutomaticCloudBackup()
        }
    }

    suspend fun getBackupJson(): String = repository.exportBackupJson()
    suspend fun restoreBackup(jsonString: String): Boolean {
        val success = repository.restoreBackupJson(jsonString, getApplication())
        if (success) {
            triggerAutomaticCloudBackup()
        }
        return success
    }

    fun signInWithGoogle(idToken: String, onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            val result = cloudSyncManager.signInWithGoogle(idToken)
            if (result.isSuccess) {
                onResult(true, "Signed in successfully with Google!")
            } else {
                onResult(false, result.exceptionOrNull()?.localizedMessage ?: "Google Sign-In failed")
            }
        }
    }

    fun signUpWithGmail(email: String, password: String, onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            val result = cloudSyncManager.signUpWithGmail(email, password)
            if (result.isSuccess) {
                onResult(true, "Account registered successfully!")
            } else {
                onResult(false, result.exceptionOrNull()?.localizedMessage ?: "Registration failed")
            }
        }
    }

    fun signInWithGmail(email: String, password: String, onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            val result = cloudSyncManager.signInWithGmail(email, password)
            if (result.isSuccess) {
                onResult(true, "Welcome back!")
            } else {
                onResult(false, result.exceptionOrNull()?.localizedMessage ?: "Sign in failed")
            }
        }
    }

    fun signOutFromCloud() {
        cloudSyncManager.signOut()
        sharedPrefs.edit().remove("auth_choice").remove("user_name").apply()
        _authChoice.value = "none"
        _userDisplayName.value = "Admin"
    }

    fun backupToCloud(onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            try {
                val json = repository.exportBackupJson()
                val result = cloudSyncManager.backupToCloud(json)
                if (result.isSuccess) {
                    onResult(true, "Data successfully backed up to remote cloud!")
                } else {
                    onResult(false, result.exceptionOrNull()?.localizedMessage ?: "Backup failed")
                }
            } catch (e: Exception) {
                onResult(false, e.localizedMessage ?: "Failed to generate backup JSON")
            }
        }
    }

    fun restoreFromCloud(onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            if (isRestoringFromCloud) {
                onResult(false, "Restore already in progress")
                return@launch
            }
            isRestoringFromCloud = true
            try {
                val result = cloudSyncManager.restoreFromCloud()
                if (result.isSuccess) {
                    val json = result.getOrThrow()
                    val restoreSuccess = repository.restoreBackupJson(json, getApplication())
                    if (restoreSuccess) {
                        onResult(true, "Data successfully restored from cloud!")
                    } else {
                        onResult(false, "Invalid backup data retrieved from cloud")
                    }
                } else {
                    onResult(false, result.exceptionOrNull()?.localizedMessage ?: "Restore failed")
                }
            } catch (e: Exception) {
                onResult(false, e.localizedMessage ?: "An error occurred during restore")
            } finally {
                isRestoringFromCloud = false
            }
        }
    }
}

data class FilteredStats(
    val count: Int = 0,
    val revenue: Double = 0.0,
    val cost: Double = 0.0,
    val profit: Double = 0.0,
    val cash: Double = 0.0,
    val online: Double = 0.0,
    val aeps: Double = 0.0
)
