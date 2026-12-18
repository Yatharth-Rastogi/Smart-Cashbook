package com.example.ui.viewmodel

import android.app.Application
import android.content.Context
import android.util.Base64
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppDatabase
import com.example.data.models.CustomerSummary
import com.example.data.models.Expense
import com.example.data.models.ExpenseTemplate
import com.example.data.models.ServiceTemplate
import com.example.data.models.SubLedger
import com.example.data.models.Transaction
import com.example.data.repository.CloudSyncManager
import com.example.data.repository.CscRepository
import com.example.data.repository.RestoreResult
import com.example.utils.SecurityUtils
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.Calendar

enum class DateFilterType {
    ALL, TODAY, YESTERDAY, THIS_WEEK, THIS_MONTH, THIS_YEAR, CUSTOM
}

@OptIn(ExperimentalCoroutinesApi::class)
class CscViewModel(application: Application) : AndroidViewModel(application) {

    private val cloudSyncManager = CloudSyncManager(application)
    private val cloudBackupMutex = Mutex()
    private val cloudRestoreMutex = Mutex()
    private val globalPrefs = SecurityUtils.getGlobalPrefs(application)
    private val legacyPrefs = application.getSharedPreferences("csc_prefs", Context.MODE_PRIVATE)

    val isLoggedIn: StateFlow<Boolean> = cloudSyncManager.isLoggedIn
    val currentUserUid: StateFlow<String?> = cloudSyncManager.currentUserUid
    val currentUserEmail: StateFlow<String?> = cloudSyncManager.currentUserEmail
    val syncStatus: StateFlow<String> = cloudSyncManager.syncStatus
    val lastSyncTime: StateFlow<Long?> = cloudSyncManager.lastSyncTime

    private val _authChoice = MutableStateFlow(loadInitialAuthChoice())
    val authChoice: StateFlow<String> = _authChoice.asStateFlow()

    private fun computeScopeKey(choice: String, uid: String?): String =
        if (choice == "google" && !uid.isNullOrBlank()) {
            SecurityUtils.scopeIdForUser(uid)
        } else {
            "guest"
        }

    val activeScopeKey: StateFlow<String> = combine(
        _authChoice,
        cloudSyncManager.currentUserUid
    ) { choice, uid ->
        computeScopeKey(choice, uid)
    }.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        computeScopeKey(_authChoice.value, cloudSyncManager.currentAuthenticatedUid())
    )

    private val repositoryFlow: StateFlow<CscRepository> = activeScopeKey
        .map { scopeKey -> createRepositoryForScope(scopeKey) }
        .stateIn(
            viewModelScope,
            SharingStarted.Eagerly,
            createRepositoryForScope(activeScopeKey.value)
        )

    private fun createRepositoryForScope(scopeKey: String): CscRepository {
        val db = AppDatabase.getDatabase(getApplication(), scopeKey)
        return CscRepository(
            db.serviceTemplateDao(),
            db.transactionDao(),
            db.expenseDao(),
            db.expenseTemplateDao(),
            db.subLedgerDao(),
            scopeKey = scopeKey
        )
    }

    fun currentScopeKey(): String =
        computeScopeKey(_authChoice.value, cloudSyncManager.currentAuthenticatedUid())

    private fun currentRepository(): CscRepository = createRepositoryForScope(currentScopeKey())

    private fun scopedPrefs() = SecurityUtils.getScopedPrefs(getApplication(), currentScopeKey())

    private val _isPinEnabled = MutableStateFlow(SecurityUtils.isPinEnabled(application))
    val isPinEnabled: StateFlow<Boolean> = _isPinEnabled.asStateFlow()

    fun refreshPinEnabledState() {
        _isPinEnabled.value = SecurityUtils.isPinEnabled(getApplication())
    }

    private val _monthlyBudget = MutableStateFlow(0.0)
    val monthlyBudget: StateFlow<Double> = _monthlyBudget.asStateFlow()

    private val _appTheme = MutableStateFlow(loadInitialTheme())
    val appTheme: StateFlow<String> = _appTheme.asStateFlow()

    private val _userDisplayName = MutableStateFlow("Admin")
    val userDisplayName: StateFlow<String> = _userDisplayName.asStateFlow()

    val txSearchQuery = MutableStateFlow("")
    val txDateFilter = MutableStateFlow(DateFilterType.ALL)
    val customStartDate = MutableStateFlow<Long?>(null)
    val customEndDate = MutableStateFlow<Long?>(null)

    val reportsSelectedFilter = MutableStateFlow(DateFilterType.THIS_MONTH)
    val reportsCustomStartDate = MutableStateFlow<Long?>(null)
    val reportsCustomEndDate = MutableStateFlow<Long?>(null)
    val reportsSelectedTabIndex = MutableStateFlow(0)
    val dailyEntriesStartDate = MutableStateFlow<Long?>(null)
    val dailyEntriesEndDate = MutableStateFlow<Long?>(null)

    val customerSearchQuery = MutableStateFlow("")

    init {
        SecurityUtils.migrateLegacySecurityPrefsIfNeeded(application)
        loadScopedPreferences(activeScopeKey.value)

        // Reload scoped user preferences whenever the active user profile changes
        viewModelScope.launch {
            activeScopeKey.drop(1).collect { scope ->
                loadScopedPreferences(scope)
                txSearchQuery.value = ""
                customerSearchQuery.value = ""
            }
        }

        // Automatically pull cloud backup if the authenticated user's local database is empty
        viewModelScope.launch {
            combine(cloudSyncManager.isLoggedIn, activeScopeKey) { loggedIn, scope ->
                loggedIn to scope
            }.collect { (loggedIn, scope) ->
                if (loggedIn && scope != "guest") {
                    val repo = createRepositoryForScope(scope)
                    if (repo.isDatabaseEmpty()) {
                        Log.d(TAG, "Local scoped database is empty. Checking cloud for backup...")
                        val (success, _) = restoreFromCloudForScopeInternal(scope, onlyIfEmpty = true)
                        Log.d(TAG, "Auto-restore completed: success=$success")
                    }
                }
            }
        }
    }

    private fun loadInitialAuthChoice(): String {
        val migrated = globalPrefs.getString("auth_choice", null)
        if (!migrated.isNullOrBlank()) return migrated
        val legacy = legacyPrefs.getString("auth_choice", "none") ?: "none"
        if (legacy != "none") {
            globalPrefs.edit().putString("auth_choice", legacy).apply()
        }
        return legacy
    }

    private fun loadInitialTheme(): String {
        val current = globalPrefs.getString("app_theme", null)
        if (!current.isNullOrBlank()) return current
        val legacy = legacyPrefs.getString("app_theme", "device") ?: "device"
        globalPrefs.edit().putString("app_theme", legacy).apply()
        return legacy
    }

    private fun loadScopedPreferences(scopeKey: String) {
        val prefs = SecurityUtils.getScopedPrefs(getApplication(), scopeKey)
        val hasBudget = prefs.contains("monthly_budget")
        if (!hasBudget && !globalPrefs.getBoolean("legacy_budget_migrated", false)) {
            val legacyBudget = legacyPrefs.getFloat("monthly_budget", 0f)
            if (legacyBudget > 0f) {
                prefs.edit().putFloat("monthly_budget", legacyBudget).apply()
            }
            globalPrefs.edit().putBoolean("legacy_budget_migrated", true).apply()
        }
        _monthlyBudget.value = prefs.getFloat("monthly_budget", 0f).toDouble()

        val encryptedName = SecurityUtils.getEncryptedString(prefs, "user_name")
        val resolvedName = if (!encryptedName.isNullOrBlank()) {
            encryptedName.take(30)
        } else if (!globalPrefs.getBoolean("legacy_name_migrated", false)) {
            val legacyName = (legacyPrefs.getString("user_name", "Admin") ?: "Admin").take(30)
            SecurityUtils.putEncryptedString(prefs, "user_name", legacyName)
            globalPrefs.edit().putBoolean("legacy_name_migrated", true).apply()
            legacyName
        } else {
            "Admin"
        }
        _userDisplayName.value = resolvedName
    }

    val templates: StateFlow<List<ServiceTemplate>> = repositoryFlow
        .flatMapLatest { it.allTemplates }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val transactions: StateFlow<List<Transaction>> = repositoryFlow
        .flatMapLatest { it.allTransactions }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val expenses: StateFlow<List<Expense>> = repositoryFlow
        .flatMapLatest { it.allExpenses }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val subLedgers: StateFlow<List<SubLedger>> = repositoryFlow
        .flatMapLatest { it.allSubLedgers }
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
        repositoryFlow.flatMapLatest { it.allExpenseTemplates },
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

    val rawCustomerSummaries: StateFlow<List<CustomerSummary>> = repositoryFlow
        .flatMapLatest { it.customerSummaries }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun updateMonthlyBudget(budget: Double) {
        val safeBudget = if (budget.isFinite() && budget >= 0.0) budget else 0.0
        val scope = currentScopeKey()
        SecurityUtils.getScopedPrefs(getApplication(), scope).edit()
            .putFloat("monthly_budget", safeBudget.toFloat())
            .apply()
        _monthlyBudget.value = safeBudget
        triggerAutomaticCloudBackup()
    }

    fun updateAppTheme(theme: String) {
        val allowed = if (theme in setOf("light", "dark", "device")) theme else "device"
        globalPrefs.edit().putString("app_theme", allowed).apply()
        _appTheme.value = allowed
    }

    fun setAuthChoice(choice: String) {
        val allowed = if (choice in setOf("none", "google", "guest")) choice else "none"
        globalPrefs.edit().putString("auth_choice", allowed).apply()
        _authChoice.value = allowed
    }

    fun setDisplayName(name: String) {
        val sanitized = name.trim().take(30).ifEmpty { "Admin" }
        val scope = currentScopeKey()
        SecurityUtils.putEncryptedString(
            SecurityUtils.getScopedPrefs(getApplication(), scope),
            "user_name",
            sanitized
        )
        _userDisplayName.value = sanitized
        if (scope != "guest") {
            triggerAutomaticCloudBackup()
        }
    }

    fun hasLoggedInWithGoogleBefore(email: String?): Boolean {
        if (email.isNullOrBlank()) return false
        val key = "seen_user_${SecurityUtils.sha256Hex(email.trim().lowercase()).take(16)}"
        return globalPrefs.getBoolean(key, false)
    }

    fun setLoggedInWithGoogleBefore(email: String?, value: Boolean) {
        if (email.isNullOrBlank()) return
        val key = "seen_user_${SecurityUtils.sha256Hex(email.trim().lowercase()).take(16)}"
        globalPrefs.edit().putBoolean(key, value).apply()
    }

    fun getActiveReceiptDir(): File =
        SecurityUtils.getUserReceiptDir(getApplication(), activeScopeKey.value)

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
                DateFilterType.TODAY -> result.filter { it.date in todayStart..todayEnd }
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
                DateFilterType.TODAY -> result.filter { it.date in todayStart..todayEnd }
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

    private suspend fun performCloudBackupInternal(scopeKey: String = currentScopeKey()): Result<Unit> {
        return cloudBackupMutex.withLock {
            if (!cloudSyncManager.isLoggedIn.value || _authChoice.value != "google" || scopeKey == "guest") {
                return@withLock Result.failure(IllegalStateException("Not signed in with Google"))
            }
            val repo = createRepositoryForScope(scopeKey)
            val prefs = SecurityUtils.getScopedPrefs(getApplication(), scopeKey)
            val budget = prefs.getFloat("monthly_budget", _monthlyBudget.value.toFloat()).toDouble()
            val displayName = SecurityUtils.getEncryptedString(prefs, "user_name") ?: _userDisplayName.value
            var json = repo.exportBackupJson(
                includeReceiptBase64 = true,
                monthlyBudget = budget,
                displayName = displayName
            )
            if (json.toByteArray(Charsets.UTF_8).size > SecurityUtils.MAX_CLOUD_BACKUP_BYTES) {
                json = repo.exportBackupJson(
                    includeReceiptBase64 = false,
                    monthlyBudget = budget,
                    displayName = displayName
                )
            }
            cloudSyncManager.backupToCloud(json)
        }
    }

    private fun triggerAutomaticCloudBackup() {
        viewModelScope.launch {
            try {
                if (cloudSyncManager.isLoggedIn.value && _authChoice.value == "google") {
                    performCloudBackupInternal()
                }
            } catch (e: Exception) {
                Log.e(TAG, "Automatic backup to cloud failed", e)
            }
        }
    }

    private fun sanitizeMoney(value: Double): Double =
        if (value.isFinite() && value >= 0.0) value else 0.0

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
            val safeCharged = sanitizeMoney(amountCharged)
            val safeCost = sanitizeMoney(serviceCost)
            val profit = safeCharged - safeCost
            val finalPaymentMode = paymentMode.trim().take(40).ifBlank { "Cash" }

            currentRepository().insertTransaction(
                Transaction(
                    date = date,
                    customerName = customerName.trim().take(120),
                    customerMobile = customerMobile.trim().take(30),
                    serviceName = serviceName.trim().take(120),
                    amountCharged = safeCharged,
                    serviceCost = safeCost,
                    profit = profit,
                    paymentMode = finalPaymentMode,
                    notes = notes.trim().take(500)
                )
            )
            triggerAutomaticCloudBackup()
        }
    }

    fun updateTransaction(transaction: Transaction) {
        viewModelScope.launch {
            val safeCharged = sanitizeMoney(transaction.amountCharged)
            val safeCost = sanitizeMoney(transaction.serviceCost)
            currentRepository().updateTransaction(
                transaction.copy(
                    customerName = transaction.customerName.trim().take(120),
                    customerMobile = transaction.customerMobile.trim().take(30),
                    serviceName = transaction.serviceName.trim().take(120),
                    amountCharged = safeCharged,
                    serviceCost = safeCost,
                    profit = safeCharged - safeCost,
                    paymentMode = transaction.paymentMode.trim().take(40).ifBlank { "Cash" },
                    notes = transaction.notes.trim().take(500)
                )
            )
            triggerAutomaticCloudBackup()
        }
    }

    fun deleteTransaction(transaction: Transaction) {
        viewModelScope.launch {
            currentRepository().deleteTransaction(transaction)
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
            val safePath = sanitizeReceiptPath(receiptPath)
            val receiptBase64 = safePath?.let { fileToBase64(it) }
            currentRepository().insertExpense(
                Expense(
                    date = date,
                    category = category.trim().take(120),
                    amount = sanitizeMoney(amount),
                    paymentMode = paymentMode.trim().take(40).ifBlank { "Cash" },
                    notes = notes.trim().take(500),
                    receiptPath = safePath,
                    iconName = (iconName ?: getAutoIconForExpense(category)).take(60),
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
            currentRepository().insertSubLedger(
                SubLedger(
                    name = name.trim().take(120),
                    description = description.trim().take(300)
                )
            )
            triggerAutomaticCloudBackup()
        }
    }

    fun updateSubLedger(subLedger: SubLedger) {
        viewModelScope.launch {
            currentRepository().updateSubLedger(
                subLedger.copy(
                    name = subLedger.name.trim().take(120),
                    description = subLedger.description.trim().take(300)
                )
            )
            triggerAutomaticCloudBackup()
        }
    }

    fun deleteSubLedger(subLedger: SubLedger) {
        viewModelScope.launch {
            currentRepository().deleteSubLedger(subLedger)
            triggerAutomaticCloudBackup()
        }
    }

    fun updateExpense(expense: Expense) {
        viewModelScope.launch {
            val safePath = sanitizeReceiptPath(expense.receiptPath)
            val updatedExpense = if (safePath != null && expense.receiptBase64 == null) {
                expense.copy(receiptPath = safePath, receiptBase64 = fileToBase64(safePath))
            } else if (safePath == null) {
                expense.copy(receiptPath = null, receiptBase64 = null)
            } else {
                expense.copy(receiptPath = safePath)
            }
            currentRepository().updateExpense(
                updatedExpense.copy(
                    category = updatedExpense.category.trim().take(120),
                    amount = sanitizeMoney(updatedExpense.amount),
                    paymentMode = updatedExpense.paymentMode.trim().take(40).ifBlank { "Cash" },
                    notes = updatedExpense.notes.trim().take(500)
                )
            )
            triggerAutomaticCloudBackup()
        }
    }

    private fun sanitizeReceiptPath(filePath: String?): String? {
        if (filePath.isNullOrBlank()) return null
        return try {
            val appFilesCanonical = getApplication<Application>().filesDir.canonicalPath
            val target = File(filePath)
            if (target.canonicalPath.startsWith(appFilesCanonical + File.separator) && target.exists()) {
                target.absolutePath
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun fileToBase64(filePath: String): String? {
        return try {
            val appFilesCanonical = getApplication<Application>().filesDir.canonicalPath
            val file = File(filePath)
            if (!file.canonicalPath.startsWith(appFilesCanonical + File.separator)) return null
            if (file.exists() && file.length() in 1L..SecurityUtils.MAX_RECEIPT_BYTES.toLong()) {
                val bytes = file.readBytes()
                if (!SecurityUtils.isValidImageBytes(bytes)) return null
                Base64.encodeToString(bytes, Base64.NO_WRAP)
            } else {
                null
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to encode receipt file", e)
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

    fun addExpenseTemplate(name: String, amount: Double?, iconName: String?, paymentMode: String = "Cash", isIncome: Boolean = false) {
        viewModelScope.launch {
            currentRepository().insertExpenseTemplate(
                ExpenseTemplate(
                    name = name.trim().take(120),
                    defaultAmount = amount?.let { sanitizeMoney(it) },
                    iconName = (iconName ?: getAutoIconForExpense(name)).take(60),
                    defaultPaymentMode = paymentMode.trim().take(40).ifBlank { "Cash" },
                    isIncome = isIncome
                )
            )
            triggerAutomaticCloudBackup()
        }
    }

    fun updateExpenseTemplate(template: ExpenseTemplate) {
        viewModelScope.launch {
            currentRepository().updateExpenseTemplate(
                template.copy(
                    name = template.name.trim().take(120),
                    defaultAmount = template.defaultAmount?.let { sanitizeMoney(it) },
                    defaultPaymentMode = template.defaultPaymentMode.trim().take(40).ifBlank { "Cash" }
                )
            )
            triggerAutomaticCloudBackup()
        }
    }

    fun deleteExpenseTemplate(template: ExpenseTemplate) {
        viewModelScope.launch {
            currentRepository().deleteExpenseTemplate(template)
            triggerAutomaticCloudBackup()
        }
    }

    fun deleteExpense(expense: Expense) {
        viewModelScope.launch {
            currentRepository().deleteExpense(expense)
            triggerAutomaticCloudBackup()
        }
    }

    fun clearAllData() {
        viewModelScope.launch {
            val scope = currentScopeKey()
            val repo = createRepositoryForScope(scope)
            repo.clearAllTransactions()
            repo.clearAllExpenses()
            repo.clearAllSubLedgers()
            repo.clearAllServiceTemplates()
            repo.clearAllExpenseTemplates()
            SecurityUtils.getScopedPrefs(getApplication(), scope).edit()
                .putFloat("monthly_budget", 0f)
                .apply()
            _monthlyBudget.value = 0.0
            triggerAutomaticCloudBackup()
        }
    }

    fun addServiceTemplate(name: String, defaultCharge: Double, defaultCost: Double) {
        viewModelScope.launch {
            currentRepository().insertTemplate(
                ServiceTemplate(
                    name = name.trim().take(120),
                    defaultCharge = sanitizeMoney(defaultCharge),
                    defaultCost = sanitizeMoney(defaultCost),
                    isCustom = true
                )
            )
            triggerAutomaticCloudBackup()
        }
    }

    fun updateServiceTemplate(template: ServiceTemplate) {
        viewModelScope.launch {
            currentRepository().updateTemplate(
                template.copy(
                    name = template.name.trim().take(120),
                    defaultCharge = sanitizeMoney(template.defaultCharge),
                    defaultCost = sanitizeMoney(template.defaultCost)
                )
            )
            triggerAutomaticCloudBackup()
        }
    }

    fun deleteServiceTemplate(template: ServiceTemplate) {
        viewModelScope.launch {
            currentRepository().deleteTemplate(template)
            triggerAutomaticCloudBackup()
        }
    }

    suspend fun getBackupJson(): String {
        val scope = currentScopeKey()
        val prefs = SecurityUtils.getScopedPrefs(getApplication(), scope)
        val budget = prefs.getFloat("monthly_budget", _monthlyBudget.value.toFloat()).toDouble()
        val displayName = SecurityUtils.getEncryptedString(prefs, "user_name") ?: _userDisplayName.value
        return createRepositoryForScope(scope).exportBackupJson(
            includeReceiptBase64 = true,
            monthlyBudget = budget,
            displayName = displayName
        )
    }

    suspend fun restoreBackup(jsonString: String): Boolean {
        val scope = currentScopeKey()
        val result = createRepositoryForScope(scope).restoreBackupWithDetails(jsonString, getApplication())
        if (result.success) {
            applyRestoredDetails(scope, result)
            triggerAutomaticCloudBackup()
        }
        return result.success
    }

    private fun applyRestoredDetails(scopeKey: String, result: RestoreResult) {
        val prefs = SecurityUtils.getScopedPrefs(getApplication(), scopeKey)
        result.monthlyBudget?.let { restoredBudget ->
            val safeBudget = if (restoredBudget.isFinite() && restoredBudget >= 0.0) restoredBudget else 0.0
            prefs.edit().putFloat("monthly_budget", safeBudget.toFloat()).apply()
            if (scopeKey == currentScopeKey()) {
                _monthlyBudget.value = safeBudget
            }
        }
        val restoredName = result.displayName
        if (!restoredName.isNullOrBlank()) {
            val existingName = SecurityUtils.getEncryptedString(prefs, "user_name")
            if (existingName.isNullOrBlank() || existingName.equals("Admin", ignoreCase = true)) {
                SecurityUtils.putEncryptedString(prefs, "user_name", restoredName)
                if (scopeKey == currentScopeKey()) {
                    _userDisplayName.value = restoredName
                }
            }
        }
    }

    private suspend fun restoreFromCloudForScopeInternal(
        targetScope: String,
        onlyIfEmpty: Boolean = false
    ): Pair<Boolean, String> = cloudRestoreMutex.withLock {
        if (targetScope == "guest") {
            return@withLock false to "Sign in with Google to restore cloud data"
        }
        val repo = createRepositoryForScope(targetScope)
        if (onlyIfEmpty && !repo.isDatabaseEmpty()) {
            return@withLock true to "Local data already present"
        }
        val result = cloudSyncManager.restoreFromCloud()
        if (result.isSuccess) {
            val json = result.getOrThrow()
            val restoreResult = repo.restoreBackupWithDetails(json, getApplication())
            if (restoreResult.success) {
                applyRestoredDetails(targetScope, restoreResult)
                true to "Data successfully restored from cloud!"
            } else {
                false to "Invalid backup data retrieved from cloud"
            }
        } else {
            false to (result.exceptionOrNull()?.localizedMessage ?: "Restore failed")
        }
    }

    fun completeGoogleSignIn(
        idToken: String,
        displayName: String,
        userEmail: String?,
        onResult: (success: Boolean, message: String, isReturningUser: Boolean, restoreMessage: String?) -> Unit
    ) {
        viewModelScope.launch {
            val signInResult = cloudSyncManager.signInWithGoogle(idToken)
            if (signInResult.isFailure) {
                onResult(
                    false,
                    signInResult.exceptionOrNull()?.localizedMessage ?: "Google Sign-In failed",
                    false,
                    null
                )
                return@launch
            }

            val uid = cloudSyncManager.currentAuthenticatedUid()
            val targetScope = SecurityUtils.scopeIdForUser(uid)
            val seenBefore = hasLoggedInWithGoogleBefore(userEmail)
            setLoggedInWithGoogleBefore(userEmail, true)

            val sanitizedName = displayName.trim().take(30).ifEmpty { "Admin" }
            val userPrefs = SecurityUtils.getScopedPrefs(getApplication(), targetScope)
            val existingUserName = SecurityUtils.getEncryptedString(userPrefs, "user_name")
            if (existingUserName.isNullOrBlank() || existingUserName.equals("Admin", ignoreCase = true)) {
                SecurityUtils.putEncryptedString(userPrefs, "user_name", sanitizedName)
            }

            globalPrefs.edit().putString("auth_choice", "google").apply()
            _authChoice.value = "google"
            loadScopedPreferences(targetScope)

            val (restoreOk, restoreMsg) = restoreFromCloudForScopeInternal(targetScope, onlyIfEmpty = false)
            val isReturningUser = seenBefore || restoreOk
            onResult(true, "Signed in successfully with Google!", isReturningUser, restoreMsg)
        }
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

    fun signOutFromCloud() {
        viewModelScope.launch {
            try {
                if (cloudSyncManager.isLoggedIn.value && _authChoice.value == "google") {
                    performCloudBackupInternal()
                }
            } catch (e: Exception) {
                Log.e(TAG, "Final cloud backup before sign-out failed", e)
            } finally {
                cloudSyncManager.signOut()
                globalPrefs.edit().putString("auth_choice", "none").apply()
                _authChoice.value = "none"
                _userDisplayName.value = "Admin"
                _monthlyBudget.value = 0.0
                txSearchQuery.value = ""
                customerSearchQuery.value = ""
            }
        }
    }

    fun backupToCloud(onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            try {
                val result = performCloudBackupInternal()
                if (result.isSuccess) {
                    onResult(true, "Data successfully backed up to remote cloud!")
                } else {
                    onResult(false, result.exceptionOrNull()?.localizedMessage ?: "Backup failed")
                }
            } catch (e: Exception) {
                onResult(false, e.localizedMessage ?: "Failed to generate backup")
            }
        }
    }

    fun restoreFromCloud(onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            try {
                val scope = currentScopeKey()
                val (success, msg) = restoreFromCloudForScopeInternal(scope, onlyIfEmpty = false)
                onResult(success, msg)
            } catch (e: Exception) {
                onResult(false, e.localizedMessage ?: "An error occurred during restore")
            }
        }
    }

    companion object {
        private const val TAG = "CscViewModel"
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
