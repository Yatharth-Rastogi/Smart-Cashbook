package com.example.data.repository

import android.content.Context
import android.util.Base64
import android.util.Log
import com.example.data.local.ExpenseDao
import com.example.data.local.ExpenseTemplateDao
import com.example.data.local.ServiceTemplateDao
import com.example.data.local.SubLedgerDao
import com.example.data.local.TransactionDao
import com.example.data.models.CustomerSummary
import com.example.data.models.Expense
import com.example.data.models.ExpenseTemplate
import com.example.data.models.ServiceTemplate
import com.example.data.models.SubLedger
import com.example.data.models.Transaction
import com.example.utils.SecurityUtils
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale

data class RestoreResult(
    val success: Boolean,
    val monthlyBudget: Double? = null,
    val displayName: String? = null
)

class CscRepository(
    private val serviceTemplateDao: ServiceTemplateDao,
    private val transactionDao: TransactionDao,
    private val expenseDao: ExpenseDao,
    private val expenseTemplateDao: ExpenseTemplateDao,
    private val subLedgerDao: SubLedgerDao,
    private val scopeKey: String = "guest"
) {
    val allTemplates: Flow<List<ServiceTemplate>> = serviceTemplateDao.getAllTemplates()
    val allTransactions: Flow<List<Transaction>> = transactionDao.getAllTransactions()
    val allExpenses: Flow<List<Expense>> = expenseDao.getAllExpenses()
    val allExpenseTemplates: Flow<List<ExpenseTemplate>> = expenseTemplateDao.getAllExpenseTemplates()
    val allSubLedgers: Flow<List<SubLedger>> = subLedgerDao.getAllSubLedgers()
    val customerSummaries: Flow<List<CustomerSummary>> = transactionDao.getCustomerSummaries()

    private val restoreMutex = Mutex()

    suspend fun checkAndPrepopulateTemplates() {
        // No-op: Disabled to allow a completely clean start without default templates
    }

    suspend fun isDatabaseEmpty(): Boolean {
        return transactionDao.getCount() == 0 &&
            expenseDao.getAllExpensesList().isEmpty() &&
            subLedgerDao.getAllSubLedgersList().isEmpty() &&
            serviceTemplateDao.getAllTemplatesList().isEmpty() &&
            expenseTemplateDao.getAllExpenseTemplatesList().isEmpty()
    }

    suspend fun insertTemplate(template: ServiceTemplate) = serviceTemplateDao.insertTemplate(template)
    suspend fun updateTemplate(template: ServiceTemplate) = serviceTemplateDao.updateTemplate(template)
    suspend fun deleteTemplate(template: ServiceTemplate) = serviceTemplateDao.deleteTemplate(template)

    suspend fun insertTransaction(transaction: Transaction) = transactionDao.insertTransaction(transaction)
    suspend fun updateTransaction(transaction: Transaction) = transactionDao.updateTransaction(transaction)
    suspend fun deleteTransaction(transaction: Transaction) = transactionDao.deleteTransaction(transaction)
    suspend fun clearAllTransactions() = transactionDao.deleteAllTransactions()
    suspend fun getTransactionCount(): Int = transactionDao.getCount()

    // Expense operations
    suspend fun insertExpense(expense: Expense) = expenseDao.insertExpense(expense)
    suspend fun updateExpense(expense: Expense) = expenseDao.updateExpense(expense)
    suspend fun deleteExpense(expense: Expense) = expenseDao.deleteExpense(expense)
    suspend fun clearAllExpenses() = expenseDao.deleteAllExpenses()
    fun getExpensesInRange(startDate: Long, endDate: Long): Flow<List<Expense>> =
        expenseDao.getExpensesInRange(startDate, endDate)

    suspend fun getExpensesInRangeList(startDate: Long, endDate: Long): List<Expense> =
        expenseDao.getExpensesInRangeList(startDate, endDate)

    // Sub-Ledger operations
    suspend fun insertSubLedger(subLedger: SubLedger) = subLedgerDao.insertSubLedger(subLedger)
    suspend fun updateSubLedger(subLedger: SubLedger) = subLedgerDao.updateSubLedger(subLedger)
    suspend fun deleteSubLedger(subLedger: SubLedger) = subLedgerDao.deleteSubLedger(subLedger)
    suspend fun clearAllSubLedgers() = subLedgerDao.deleteAllSubLedgers()

    // Expense Template operations
    suspend fun insertExpenseTemplate(template: ExpenseTemplate) = expenseTemplateDao.insertExpenseTemplate(template)
    suspend fun updateExpenseTemplate(template: ExpenseTemplate) = expenseTemplateDao.updateExpenseTemplate(template)
    suspend fun deleteExpenseTemplate(template: ExpenseTemplate) = expenseTemplateDao.deleteExpenseTemplate(template)
    suspend fun clearAllExpenseTemplates() = expenseTemplateDao.deleteAllExpenseTemplates()
    suspend fun clearAllServiceTemplates() = serviceTemplateDao.deleteAllTemplates()

    fun getTransactionsForCustomer(name: String, mobile: String): Flow<List<Transaction>> =
        transactionDao.getTransactionsForCustomer(name, mobile)

    fun getTransactionsInRange(startDate: Long, endDate: Long): Flow<List<Transaction>> =
        transactionDao.getTransactionsInRange(startDate, endDate)

    suspend fun getTransactionsInRangeList(startDate: Long, endDate: Long): List<Transaction> =
        transactionDao.getTransactionsInRangeList(startDate, endDate)

    suspend fun exportBackupJson(
        includeReceiptBase64: Boolean = true,
        monthlyBudget: Double? = null,
        displayName: String? = null
    ): String {
        val templates = serviceTemplateDao.getAllTemplatesList()
        val txs = transactionDao.getAllTransactions().first()
        val exps = expenseDao.getAllExpenses().first()
        val expTemplates = expenseTemplateDao.getAllExpenseTemplatesList()
        val subLedgers = subLedgerDao.getAllSubLedgersList()
        val subLedgerNameById = subLedgers.associate { it.id to it.name.take(120) }

        val root = JSONObject()
        root.put("version", 4)
        if (monthlyBudget != null && monthlyBudget.isFinite() && monthlyBudget >= 0.0) {
            root.put("monthlyBudget", monthlyBudget)
        }
        if (!displayName.isNullOrBlank()) {
            root.put("displayName", displayName.trim().take(30))
        }

        val templatesArr = JSONArray()
        templates.forEach { t ->
            templatesArr.put(JSONObject().apply {
                put("name", t.name.take(120))
                put("defaultCharge", t.defaultCharge)
                put("defaultCost", t.defaultCost)
                put("isCustom", t.isCustom)
            })
        }
        root.put("templates", templatesArr)

        val txArr = JSONArray()
        txs.forEach { tx ->
            txArr.put(JSONObject().apply {
                put("date", tx.date)
                put("isoTimestamp", tx.isoTimestamp)
                put("dateStr", tx.formattedDate)
                put("timeStr", tx.formattedTime)
                put("customerName", tx.customerName.take(120))
                put("customerMobile", tx.customerMobile.take(30))
                put("serviceName", tx.serviceName.take(120))
                put("amountCharged", tx.amountCharged)
                put("serviceCost", tx.serviceCost)
                put("profit", tx.profit)
                put("paymentMode", tx.paymentMode.take(40))
                put("notes", tx.notes.take(500))
            })
        }
        root.put("transactions", txArr)

        val expArr = JSONArray()
        exps.forEach { exp ->
            expArr.put(JSONObject().apply {
                put("date", exp.date)
                put("isoTimestamp", exp.isoTimestamp)
                put("dateStr", exp.formattedDate)
                put("timeStr", exp.formattedTime)
                put("category", exp.category.take(120))
                put("amount", exp.amount)
                put("paymentMode", exp.paymentMode.take(40))
                put("notes", exp.notes.take(500))
                put("isIncome", exp.isIncome)
                put("entryType", if (exp.isIncome) "income" else "expense")
                if (exp.subLedgerId != null) {
                    put("subLedgerId", exp.subLedgerId)
                    val ledgerName = subLedgerNameById[exp.subLedgerId]
                    if (!ledgerName.isNullOrBlank()) {
                        put("subLedgerName", ledgerName)
                    }
                }
                if (exp.iconName != null) put("iconName", exp.iconName.take(60)) else put("iconName", JSONObject.NULL)
                if (includeReceiptBase64 && exp.receiptBase64 != null) {
                    put("receiptBase64", exp.receiptBase64)
                } else {
                    put("receiptBase64", JSONObject.NULL)
                }
            })
        }
        root.put("expenses", expArr)

        val expTempArr = JSONArray()
        expTemplates.forEach { et ->
            expTempArr.put(JSONObject().apply {
                put("name", et.name.take(120))
                if (et.defaultAmount != null) put("defaultAmount", et.defaultAmount) else put("defaultAmount", JSONObject.NULL)
                if (et.iconName != null) put("iconName", et.iconName.take(60)) else put("iconName", JSONObject.NULL)
                put("defaultPaymentMode", et.defaultPaymentMode.take(40))
                put("isIncome", et.isIncome)
                put("entryType", if (et.isIncome) "income" else "expense")
            })
        }
        root.put("expenseTemplates", expTempArr)

        val subLedgersArr = JSONArray()
        subLedgers.forEach { sl ->
            subLedgersArr.put(JSONObject().apply {
                put("id", sl.id)
                put("name", sl.name.take(120))
                put("description", sl.description.take(300))
                put("createdDate", sl.createdDate)
            })
        }
        root.put("subLedgers", subLedgersArr)

        return root.toString(2)
    }

    suspend fun restoreBackupJson(jsonString: String, context: Context): Boolean =
        restoreBackupWithDetails(jsonString, context).success

    suspend fun restoreBackupWithDetails(jsonString: String, context: Context): RestoreResult = restoreMutex.withLock {
        if (jsonString.isBlank() || jsonString.toByteArray(Charsets.UTF_8).size > SecurityUtils.MAX_LOCAL_BACKUP_BYTES) {
            return@withLock RestoreResult(false)
        }

        return@withLock try {
            val root = JSONObject(jsonString)
            val hasRecognizedSection = root.has("templates") ||
                root.has("transactions") ||
                root.has("expenses") ||
                root.has("expenseTemplates") ||
                root.has("subLedgers") ||
                root.has("monthlyBudget")
            if (!hasRecognizedSection) return@withLock RestoreResult(false)

            val restoredMonthlyBudget: Double? = when {
                root.has("monthlyBudget") && !root.isNull("monthlyBudget") -> {
                    val v = root.optDouble("monthlyBudget", Double.NaN)
                    if (v.isFinite() && v >= 0.0) v else null
                }
                root.has("monthly_budget") && !root.isNull("monthly_budget") -> {
                    val v = root.optDouble("monthly_budget", Double.NaN)
                    if (v.isFinite() && v >= 0.0) v else null
                }
                else -> null
            }

            val restoredDisplayName: String? = when {
                root.has("displayName") && !root.isNull("displayName") ->
                    root.optString("displayName", "").trim().take(30).ifEmpty { null }
                root.has("userName") && !root.isNull("userName") ->
                    root.optString("userName", "").trim().take(30).ifEmpty { null }
                else -> null
            }

            val templatesList = mutableListOf<ServiceTemplate>()
            val transactionsList = mutableListOf<Transaction>()
            val expenseTemplatesList = mutableListOf<ExpenseTemplate>()

            // 1. Parse and restore Sub-Ledgers FIRST so newly generated Room IDs can be mapped onto expenses
            val oldIdToNewSubLedgerId = mutableMapOf<Int, Int>()
            val nameLowerToSubLedgerId = mutableMapOf<String, Int>()
            subLedgerDao.getAllSubLedgersList().forEach { existingSl ->
                nameLowerToSubLedgerId[existingSl.name.lowercase().trim()] = existingSl.id
                oldIdToNewSubLedgerId[existingSl.id] = existingSl.id
            }

            val subLedgersArr = root.optJSONArray("subLedgers")
            if (subLedgersArr != null) {
                for (i in 0 until subLedgersArr.length()) {
                    val obj = subLedgersArr.optJSONObject(i) ?: continue
                    val name = obj.optString("name", "").trim().take(120)
                    if (name.isEmpty()) continue
                    val oldId = if (obj.has("id") && !obj.isNull("id")) {
                        obj.optInt("id", -1).takeIf { it > 0 }
                    } else null
                    val description = obj.optString("description", "").trim().take(300)
                    val createdDate = obj.optLong("createdDate", System.currentTimeMillis()).let {
                        if (it > 0L) it else System.currentTimeMillis()
                    }
                    val nameKey = name.lowercase().trim()
                    val resolvedId = nameLowerToSubLedgerId[nameKey] ?: run {
                        val insertedId = subLedgerDao.insertSubLedger(
                            SubLedger(
                                name = name,
                                description = description,
                                createdDate = createdDate
                            )
                        ).toInt()
                        nameLowerToSubLedgerId[nameKey] = insertedId
                        insertedId
                    }
                    if (oldId != null) {
                        oldIdToNewSubLedgerId[oldId] = resolvedId
                    }
                }
            }
            val validSubLedgerIds = nameLowerToSubLedgerId.values.toSet()

            // 2. Parse Service Templates & Transactions
            val templatesArr = root.optJSONArray("templates") ?: JSONArray()
            for (i in 0 until templatesArr.length()) {
                val obj = templatesArr.optJSONObject(i) ?: continue
                val name = obj.optString("name", "").trim().take(120)
                if (name.isEmpty()) continue
                val defaultCharge = sanitizeAmount(obj.optDouble("defaultCharge", 0.0))
                val defaultCost = sanitizeAmount(obj.optDouble("defaultCost", 0.0))
                val isCustom = obj.optBoolean("isCustom", true)
                templatesList.add(
                    ServiceTemplate(
                        name = name,
                        defaultCharge = defaultCharge,
                        defaultCost = defaultCost,
                        isCustom = isCustom
                    )
                )
            }

            val txArr = root.optJSONArray("transactions") ?: JSONArray()
            for (i in 0 until txArr.length()) {
                val obj = txArr.optJSONObject(i) ?: continue
                val serviceName = obj.optString("serviceName", "").trim().take(120)
                if (serviceName.isEmpty()) continue
                val date = parseTimestamp(obj)
                val customerName = obj.optString("customerName", "").trim().take(120)
                val customerMobile = obj.optString("customerMobile", "").trim().take(30)
                val amountCharged = sanitizeAmount(obj.optDouble("amountCharged", 0.0))
                val serviceCost = sanitizeAmount(obj.optDouble("serviceCost", 0.0))
                val rawProfit = obj.optDouble("profit", amountCharged - serviceCost)
                val profit = if (rawProfit.isFinite()) rawProfit else (amountCharged - serviceCost)
                val paymentMode = obj.optString("paymentMode", "Cash").trim().take(40).ifEmpty { "Cash" }
                val notes = obj.optString("notes", "").trim().take(500)

                transactionsList.add(
                    Transaction(
                        date = date,
                        customerName = customerName,
                        customerMobile = customerMobile,
                        serviceName = serviceName,
                        amountCharged = amountCharged,
                        serviceCost = serviceCost,
                        profit = profit,
                        paymentMode = paymentMode,
                        notes = notes
                    )
                )
            }

            // 3. Parse Daily Entries (Expenses & Income) with subLedgerId mapping & tolerant isIncome parsing
            val expensesList = mutableListOf<Expense>()
            val receiptDir = SecurityUtils.getUserReceiptDir(context, scopeKey)
            val expArr = root.optJSONArray("expenses")
            if (expArr != null) {
                for (i in 0 until expArr.length()) {
                    val obj = expArr.optJSONObject(i) ?: continue
                    val category = obj.optString("category", "").trim().take(120)
                    if (category.isEmpty()) continue
                    val date = parseTimestamp(obj)
                    val amount = sanitizeAmount(obj.optDouble("amount", 0.0))
                    val paymentMode = obj.optString("paymentMode", "Cash").trim().take(40).ifEmpty { "Cash" }
                    val notes = obj.optString("notes", "").trim().take(500)
                    val isIncome = parseIsIncome(obj)
                    val rawSubLedgerId = if (obj.has("subLedgerId") && !obj.isNull("subLedgerId")) {
                        obj.optInt("subLedgerId", -1).takeIf { it > 0 }
                    } else null
                    val rawSubLedgerName = if (obj.has("subLedgerName") && !obj.isNull("subLedgerName")) {
                        obj.optString("subLedgerName", "").trim().lowercase(Locale.ROOT).ifEmpty { null }
                    } else null
                    val resolvedSubLedgerId = rawSubLedgerName?.let { nameLowerToSubLedgerId[it] }
                        ?: rawSubLedgerId?.let { oldIdToNewSubLedgerId[it] }
                        ?: rawSubLedgerId?.takeIf { it in validSubLedgerIds }

                    val iconName = if (obj.isNull("iconName")) null else obj.optString("iconName", "").trim().take(60).ifEmpty { null }
                    val receiptBase64Raw = if (obj.isNull("receiptBase64")) null else obj.optString("receiptBase64", "").trim().ifEmpty { null }

                    var finalReceiptPath: String? = null
                    var safeBase64: String? = null
                    if (receiptBase64Raw != null && receiptBase64Raw.length <= SecurityUtils.MAX_RECEIPT_BYTES * 2) {
                        try {
                            val decodedBytes = Base64.decode(receiptBase64Raw, Base64.DEFAULT)
                            if (SecurityUtils.isValidImageBytes(decodedBytes)) {
                                val safeFile = SecurityUtils.resolveSafeChildFile(
                                    receiptDir,
                                    "receipt_restored_${System.currentTimeMillis()}_$i.jpg"
                                )
                                if (safeFile != null) {
                                    safeFile.outputStream().use { fos -> fos.write(decodedBytes) }
                                    finalReceiptPath = safeFile.absolutePath
                                    safeBase64 = receiptBase64Raw
                                }
                            } else {
                                Log.w(TAG, "Skipped invalid or oversized receipt attachment during restore")
                            }
                        } catch (e: Exception) {
                            Log.w(TAG, "Failed to decode receipt image during restore", e)
                        }
                    }

                    expensesList.add(
                        Expense(
                            date = date,
                            category = category,
                            amount = amount,
                            paymentMode = paymentMode,
                            notes = notes,
                            iconName = iconName,
                            receiptPath = finalReceiptPath,
                            receiptBase64 = safeBase64,
                            isIncome = isIncome,
                            subLedgerId = resolvedSubLedgerId
                        )
                    )
                }
            }

            // 4. Parse Expense/Income Templates
            val expTempArr = root.optJSONArray("expenseTemplates")
            if (expTempArr != null) {
                for (i in 0 until expTempArr.length()) {
                    val obj = expTempArr.optJSONObject(i) ?: continue
                    val name = obj.optString("name", "").trim().take(120)
                    if (name.isEmpty()) continue
                    val defaultAmount = if (obj.isNull("defaultAmount")) null else {
                        val v = obj.optDouble("defaultAmount", Double.NaN)
                        if (v.isFinite() && v >= 0.0) v else null
                    }
                    val iconName = if (obj.isNull("iconName")) null else obj.optString("iconName", "").trim().take(60).ifEmpty { null }
                    val defaultPaymentMode = obj.optString("defaultPaymentMode", "Cash").trim().take(40).ifEmpty { "Cash" }
                    val isIncome = parseIsIncome(obj)
                    expenseTemplatesList.add(
                        ExpenseTemplate(
                            name = name,
                            defaultAmount = defaultAmount,
                            iconName = iconName,
                            defaultPaymentMode = defaultPaymentMode,
                            isIncome = isIncome
                        )
                    )
                }
            }

            if (templatesList.isNotEmpty()) {
                val existing = serviceTemplateDao.getAllTemplatesList()
                val existingByName = existing.associateBy { it.name.lowercase().trim() }
                val toInsert = mutableListOf<ServiceTemplate>()
                templatesList.forEach { restored ->
                    val matched = existingByName[restored.name.lowercase().trim()]
                    if (matched != null) {
                        serviceTemplateDao.updateTemplate(
                            matched.copy(
                                defaultCharge = restored.defaultCharge,
                                defaultCost = restored.defaultCost,
                                isCustom = restored.isCustom
                            )
                        )
                    } else {
                        toInsert.add(restored)
                    }
                }
                if (toInsert.isNotEmpty()) {
                    serviceTemplateDao.insertTemplates(toInsert)
                }
            }

            if (transactionsList.isNotEmpty()) {
                val existingTxs = transactionDao.getAllTransactionsList()
                val existingKeys = existingTxs.map { tx ->
                    "${tx.date}_${tx.customerName.lowercase().trim()}_${tx.serviceName.lowercase().trim()}_${tx.amountCharged}"
                }.toMutableSet()
                val toInsert = mutableListOf<Transaction>()
                transactionsList.forEach { tx ->
                    val restoredKey = "${tx.date}_${tx.customerName.lowercase().trim()}_${tx.serviceName.lowercase().trim()}_${tx.amountCharged}"
                    if (!existingKeys.contains(restoredKey)) {
                        toInsert.add(tx)
                        existingKeys.add(restoredKey)
                    }
                }
                if (toInsert.isNotEmpty()) {
                    transactionDao.insertTransactions(toInsert)
                }
            }

            if (expensesList.isNotEmpty()) {
                val existingExps = expenseDao.getAllExpensesList()
                val existingKeys = existingExps.map { exp ->
                    "${exp.date}_${exp.category.lowercase().trim()}_${exp.amount}_${exp.isIncome}_${exp.subLedgerId ?: -1}"
                }.toMutableSet()
                val toInsert = mutableListOf<Expense>()
                expensesList.forEach { exp ->
                    val restoredKey = "${exp.date}_${exp.category.lowercase().trim()}_${exp.amount}_${exp.isIncome}_${exp.subLedgerId ?: -1}"
                    if (!existingKeys.contains(restoredKey)) {
                        toInsert.add(exp)
                        existingKeys.add(restoredKey)
                    }
                }
                if (toInsert.isNotEmpty()) {
                    expenseDao.insertExpenses(toInsert)
                }
            }

            if (expenseTemplatesList.isNotEmpty()) {
                val existing = expenseTemplateDao.getAllExpenseTemplatesList()
                val existingByName = existing.associateBy { it.name.lowercase().trim() }
                val toInsert = mutableListOf<ExpenseTemplate>()
                expenseTemplatesList.forEach { restored ->
                    val matched = existingByName[restored.name.lowercase().trim()]
                    if (matched != null) {
                        expenseTemplateDao.updateExpenseTemplate(
                            matched.copy(
                                defaultAmount = restored.defaultAmount,
                                iconName = restored.iconName,
                                defaultPaymentMode = restored.defaultPaymentMode,
                                isIncome = restored.isIncome
                            )
                        )
                    } else {
                        toInsert.add(restored)
                    }
                }
                if (toInsert.isNotEmpty()) {
                    expenseTemplateDao.insertExpenseTemplates(toInsert)
                }
            }

            RestoreResult(
                success = true,
                monthlyBudget = restoredMonthlyBudget,
                displayName = restoredDisplayName
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to restore backup JSON", e)
            RestoreResult(false)
        }
    }

    private fun parseIsIncome(obj: JSONObject): Boolean {
        for (key in listOf("isIncome", "is_income", "income")) {
            if (obj.has(key) && !obj.isNull(key)) {
                when (val raw = obj.opt(key)) {
                    is Boolean -> return raw
                    is Number -> return raw.toInt() != 0
                    is String -> {
                        val norm = raw.trim().lowercase(Locale.ROOT)
                        if (norm == "true" || norm == "1" || norm == "yes" || norm == "income") return true
                        if (norm == "false" || norm == "0" || norm == "no" || norm == "expense") return false
                    }
                }
            }
        }
        for (typeKey in listOf("entryType", "type")) {
            if (obj.has(typeKey) && !obj.isNull(typeKey)) {
                val typeVal = obj.optString(typeKey, "").trim().lowercase(Locale.ROOT)
                if (typeVal == "income" || typeVal == "credit") return true
                if (typeVal == "expense" || typeVal == "debit") return false
            }
        }
        return false
    }

    private fun sanitizeAmount(value: Double): Double {
        return if (value.isFinite() && value >= 0.0) value else 0.0
    }

    private fun parseTimestamp(obj: JSONObject): Long {
        val directDate = obj.optLong("date", 0L)
        if (directDate > 0L) return directDate

        val createdAt = obj.optLong("createdAt", 0L)
        if (createdAt > 0L) return createdAt

        val iso = if (obj.isNull("isoTimestamp")) "" else obj.optString("isoTimestamp", "")
        if (iso.isNotEmpty()) {
            try {
                val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.getDefault())
                val parsed = sdf.parse(iso)
                if (parsed != null) return parsed.time
            } catch (_: Exception) {
            }
        }

        val dateStr = if (obj.isNull("dateStr")) "" else obj.optString("dateStr", "")
        val timeStr = if (obj.isNull("timeStr")) "" else obj.optString("timeStr", "")
        if (dateStr.isNotEmpty()) {
            try {
                val fullStr = if (timeStr.isNotEmpty()) "$dateStr $timeStr" else "$dateStr 12:00"
                val pattern = if (timeStr.isNotEmpty()) "yyyy-MM-dd HH:mm" else "yyyy-MM-dd"
                val sdf = SimpleDateFormat(pattern, Locale.getDefault())
                val parsed = sdf.parse(fullStr)
                if (parsed != null) return parsed.time
            } catch (_: Exception) {
            }
        }

        return System.currentTimeMillis()
    }

    companion object {
        private const val TAG = "CscRepository"
    }
}
