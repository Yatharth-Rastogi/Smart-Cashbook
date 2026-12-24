package com.example.data.repository

import android.content.Context
import android.util.Base64
import android.util.Log
import androidx.room.withTransaction
import com.example.data.local.AppDatabase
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
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.UUID

data class RestoreResult(
    val success: Boolean,
    val monthlyBudget: Double? = null,
    val displayName: String? = null
)

private data class ParsedSubLedger(
    val oldId: Int?,
    val subLedger: SubLedger
)

private data class ParsedExpenseRecord(
    val expense: Expense,
    val rawSubLedgerId: Int?,
    val rawSubLedgerName: String?,
    val receiptBase64Raw: String?
)

class CscRepository(
    private val serviceTemplateDao: ServiceTemplateDao,
    private val transactionDao: TransactionDao,
    private val expenseDao: ExpenseDao,
    private val expenseTemplateDao: ExpenseTemplateDao,
    private val subLedgerDao: SubLedgerDao,
    private val scopeKey: String = "guest",
    private val database: AppDatabase? = null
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

    private suspend fun <T> runInTransactionIfAvailable(block: suspend () -> T): T {
        val db = database
        return if (db != null) {
            db.withTransaction { block() }
        } else {
            block()
        }
    }

    private fun requireJsonArraySection(root: JSONObject, key: String): JSONArray? {
        if (!root.has(key) || root.isNull(key)) return null
        val raw = root.opt(key)
        if (raw !is JSONArray) {
            throw IllegalArgumentException("Backup section '$key' must be a JSON array")
        }
        return raw
    }

    private fun requireFiniteNonNegativeNumber(obj: JSONObject, key: String, defaultValue: Double? = null): Double {
        if (!obj.has(key) || obj.isNull(key)) {
            return defaultValue ?: throw IllegalArgumentException("Missing required numeric field '$key'")
        }
        val raw = obj.opt(key)
        val num = when (raw) {
            is Number -> raw.toDouble()
            else -> throw IllegalArgumentException("Field '$key' must be a finite number")
        }
        if (!num.isFinite() || num < 0.0) {
            throw IllegalArgumentException("Field '$key' must be a finite non-negative number")
        }
        return num
    }

    private fun requireOptionalString(obj: JSONObject, key: String): String? {
        if (!obj.has(key) || obj.isNull(key)) return null
        val raw = obj.opt(key)
        if (raw !is String) {
            throw IllegalArgumentException("Field '$key' must be a string")
        }
        return raw
    }

    private fun deleteStagedFiles(files: List<File>) {
        files.forEach { file ->
            try {
                if (file.exists()) {
                    file.delete()
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to remove staged receipt file after rollback", e)
            }
        }
    }

    suspend fun restoreBackupWithDetails(jsonString: String, context: Context): RestoreResult = restoreMutex.withLock {
        if (jsonString.isBlank() || jsonString.toByteArray(Charsets.UTF_8).size > SecurityUtils.MAX_LOCAL_BACKUP_BYTES) {
            return@withLock RestoreResult(false)
        }

        val stagedReceiptFiles = mutableListOf<File>()
        return@withLock try {
            // Phase 1: Validate JSON structure, section types, and individual records BEFORE any mutation
            val root = JSONObject(jsonString)
            val hasRecognizedSection = root.has("templates") ||
                root.has("transactions") ||
                root.has("expenses") ||
                root.has("expenseTemplates") ||
                root.has("subLedgers") ||
                root.has("monthlyBudget") ||
                root.has("monthly_budget")
            if (!hasRecognizedSection) return@withLock RestoreResult(false)

            val restoredMonthlyBudget: Double? = when {
                root.has("monthlyBudget") && !root.isNull("monthlyBudget") ->
                    requireFiniteNonNegativeNumber(root, "monthlyBudget")
                root.has("monthly_budget") && !root.isNull("monthly_budget") ->
                    requireFiniteNonNegativeNumber(root, "monthly_budget")
                else -> null
            }

            val restoredDisplayName: String? = when {
                root.has("displayName") && !root.isNull("displayName") ->
                    requireOptionalString(root, "displayName")?.trim()?.take(30)?.ifEmpty { null }
                root.has("userName") && !root.isNull("userName") ->
                    requireOptionalString(root, "userName")?.trim()?.take(30)?.ifEmpty { null }
                else -> null
            }

            val subLedgersArr = requireJsonArraySection(root, "subLedgers")
            val templatesArr = requireJsonArraySection(root, "templates")
            val txArr = requireJsonArraySection(root, "transactions")
            val expArr = requireJsonArraySection(root, "expenses")
            val expTempArr = requireJsonArraySection(root, "expenseTemplates")

            val parsedSubLedgers = mutableListOf<ParsedSubLedger>()
            if (subLedgersArr != null) {
                for (i in 0 until subLedgersArr.length()) {
                    val elem = subLedgersArr.opt(i)
                    if (elem == null || elem == JSONObject.NULL) continue
                    val obj = elem as? JSONObject
                        ?: throw IllegalArgumentException("subLedgers[$i] must be a JSON object")
                    val name = requireOptionalString(obj, "name")?.trim()?.take(120).orEmpty()
                    if (name.isEmpty()) continue
                    val oldId = if (obj.has("id") && !obj.isNull("id")) {
                        val rawId = obj.opt("id")
                        if (rawId !is Number) throw IllegalArgumentException("subLedgers[$i].id must be numeric")
                        rawId.toInt().takeIf { it > 0 }
                    } else null
                    val description = requireOptionalString(obj, "description")?.trim()?.take(300).orEmpty()
                    val createdDate = if (obj.has("createdDate") && !obj.isNull("createdDate")) {
                        val rawCreated = obj.opt("createdDate")
                        if (rawCreated !is Number) throw IllegalArgumentException("subLedgers[$i].createdDate must be numeric")
                        rawCreated.toLong().let { if (it > 0L) it else System.currentTimeMillis() }
                    } else System.currentTimeMillis()

                    parsedSubLedgers.add(
                        ParsedSubLedger(
                            oldId = oldId,
                            subLedger = SubLedger(
                                name = name,
                                description = description,
                                createdDate = createdDate
                            )
                        )
                    )
                }
            }

            val parsedTemplates = mutableListOf<ServiceTemplate>()
            if (templatesArr != null) {
                for (i in 0 until templatesArr.length()) {
                    val elem = templatesArr.opt(i)
                    if (elem == null || elem == JSONObject.NULL) continue
                    val obj = elem as? JSONObject
                        ?: throw IllegalArgumentException("templates[$i] must be a JSON object")
                    val name = requireOptionalString(obj, "name")?.trim()?.take(120).orEmpty()
                    if (name.isEmpty()) continue
                    val defaultCharge = requireFiniteNonNegativeNumber(obj, "defaultCharge", 0.0)
                    val defaultCost = requireFiniteNonNegativeNumber(obj, "defaultCost", 0.0)
                    val isCustom = obj.optBoolean("isCustom", true)
                    parsedTemplates.add(
                        ServiceTemplate(
                            name = name,
                            defaultCharge = defaultCharge,
                            defaultCost = defaultCost,
                            isCustom = isCustom
                        )
                    )
                }
            }

            val parsedTransactions = mutableListOf<Transaction>()
            if (txArr != null) {
                for (i in 0 until txArr.length()) {
                    val elem = txArr.opt(i)
                    if (elem == null || elem == JSONObject.NULL) continue
                    val obj = elem as? JSONObject
                        ?: throw IllegalArgumentException("transactions[$i] must be a JSON object")
                    val serviceName = requireOptionalString(obj, "serviceName")?.trim()?.take(120).orEmpty()
                    if (serviceName.isEmpty()) continue
                    val date = parseTimestamp(obj)
                    val customerName = requireOptionalString(obj, "customerName")?.trim()?.take(120).orEmpty()
                    val customerMobile = requireOptionalString(obj, "customerMobile")?.trim()?.take(30).orEmpty()
                    val amountCharged = requireFiniteNonNegativeNumber(obj, "amountCharged", 0.0)
                    val serviceCost = requireFiniteNonNegativeNumber(obj, "serviceCost", 0.0)
                    val rawProfit = if (obj.has("profit") && !obj.isNull("profit")) {
                        val p = obj.opt("profit")
                        if (p is Number && p.toDouble().isFinite()) p.toDouble() else (amountCharged - serviceCost)
                    } else (amountCharged - serviceCost)
                    val paymentMode = requireOptionalString(obj, "paymentMode")?.trim()?.take(40)?.ifEmpty { "Cash" } ?: "Cash"
                    val notes = requireOptionalString(obj, "notes")?.trim()?.take(500).orEmpty()

                    parsedTransactions.add(
                        Transaction(
                            date = date,
                            customerName = customerName,
                            customerMobile = customerMobile,
                            serviceName = serviceName,
                            amountCharged = amountCharged,
                            serviceCost = serviceCost,
                            profit = rawProfit,
                            paymentMode = paymentMode,
                            notes = notes
                        )
                    )
                }
            }

            val parsedExpenses = mutableListOf<ParsedExpenseRecord>()
            if (expArr != null) {
                for (i in 0 until expArr.length()) {
                    val elem = expArr.opt(i)
                    if (elem == null || elem == JSONObject.NULL) continue
                    val obj = elem as? JSONObject
                        ?: throw IllegalArgumentException("expenses[$i] must be a JSON object")
                    val category = requireOptionalString(obj, "category")?.trim()?.take(120).orEmpty()
                    if (category.isEmpty()) continue
                    val date = parseTimestamp(obj)
                    val amount = requireFiniteNonNegativeNumber(obj, "amount", 0.0)
                    val paymentMode = requireOptionalString(obj, "paymentMode")?.trim()?.take(40)?.ifEmpty { "Cash" } ?: "Cash"
                    val notes = requireOptionalString(obj, "notes")?.trim()?.take(500).orEmpty()
                    val isIncome = parseIsIncome(obj)
                    val rawSubLedgerId = if (obj.has("subLedgerId") && !obj.isNull("subLedgerId")) {
                        val rawId = obj.opt("subLedgerId")
                        if (rawId !is Number) throw IllegalArgumentException("expenses[$i].subLedgerId must be numeric")
                        rawId.toInt().takeIf { it > 0 }
                    } else null
                    val rawSubLedgerName = requireOptionalString(obj, "subLedgerName")
                        ?.trim()
                        ?.lowercase(Locale.ROOT)
                        ?.ifEmpty { null }
                    val iconName = requireOptionalString(obj, "iconName")?.trim()?.take(60)?.ifEmpty { null }
                    val receiptBase64Raw = requireOptionalString(obj, "receiptBase64")?.trim()?.ifEmpty { null }

                    parsedExpenses.add(
                        ParsedExpenseRecord(
                            expense = Expense(
                                date = date,
                                category = category,
                                amount = amount,
                                paymentMode = paymentMode,
                                notes = notes,
                                iconName = iconName,
                                receiptPath = null,
                                receiptBase64 = null,
                                isIncome = isIncome,
                                subLedgerId = null
                            ),
                            rawSubLedgerId = rawSubLedgerId,
                            rawSubLedgerName = rawSubLedgerName,
                            receiptBase64Raw = receiptBase64Raw
                        )
                    )
                }
            }

            val parsedExpenseTemplates = mutableListOf<ExpenseTemplate>()
            if (expTempArr != null) {
                for (i in 0 until expTempArr.length()) {
                    val elem = expTempArr.opt(i)
                    if (elem == null || elem == JSONObject.NULL) continue
                    val obj = elem as? JSONObject
                        ?: throw IllegalArgumentException("expenseTemplates[$i] must be a JSON object")
                    val name = requireOptionalString(obj, "name")?.trim()?.take(120).orEmpty()
                    if (name.isEmpty()) continue
                    val defaultAmount = if (obj.has("defaultAmount") && !obj.isNull("defaultAmount")) {
                        requireFiniteNonNegativeNumber(obj, "defaultAmount")
                    } else null
                    val iconName = requireOptionalString(obj, "iconName")?.trim()?.take(60)?.ifEmpty { null }
                    val defaultPaymentMode = requireOptionalString(obj, "defaultPaymentMode")?.trim()?.take(40)?.ifEmpty { "Cash" } ?: "Cash"
                    val isIncome = parseIsIncome(obj)

                    parsedExpenseTemplates.add(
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

            // Phase 2: Stage new receipt files safely (never deleting existing receipt files)
            val receiptDir = SecurityUtils.getUserReceiptDir(context, scopeKey)
            val restoreBatchToken = UUID.randomUUID().toString().take(8)
            val stagedExpenses = parsedExpenses.mapIndexed { index, record ->
                var finalReceiptPath: String? = null
                var safeBase64: String? = null
                val rawB64 = record.receiptBase64Raw
                if (rawB64 != null && rawB64.length <= SecurityUtils.MAX_RECEIPT_BYTES * 2) {
                    try {
                        val decodedBytes = Base64.decode(rawB64, Base64.DEFAULT)
                        if (SecurityUtils.isValidImageBytes(decodedBytes)) {
                            val stagedFile = SecurityUtils.resolveSafeChildFile(
                                receiptDir,
                                "receipt_restored_${System.currentTimeMillis()}_${restoreBatchToken}_$index.jpg"
                            )
                            if (stagedFile != null) {
                                stagedFile.outputStream().use { fos -> fos.write(decodedBytes) }
                                stagedReceiptFiles.add(stagedFile)
                                finalReceiptPath = stagedFile.absolutePath
                                safeBase64 = rawB64
                            }
                        } else {
                            Log.w(TAG, "Skipped invalid or oversized receipt attachment during restore")
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "Failed to decode receipt image during restore", e)
                    }
                }
                record.copy(
                    expense = record.expense.copy(
                        receiptPath = finalReceiptPath,
                        receiptBase64 = safeBase64
                    )
                )
            }

            // Phase 3: Apply all database changes atomically inside a single Room transaction
            runInTransactionIfAvailable {
                val oldIdToNewSubLedgerId = mutableMapOf<Int, Int>()
                val nameLowerToSubLedgerId = mutableMapOf<String, Int>()
                subLedgerDao.getAllSubLedgersList().forEach { existingSl ->
                    nameLowerToSubLedgerId[existingSl.name.lowercase(Locale.ROOT).trim()] = existingSl.id
                    oldIdToNewSubLedgerId[existingSl.id] = existingSl.id
                }

                parsedSubLedgers.forEach { parsed ->
                    val nameKey = parsed.subLedger.name.lowercase(Locale.ROOT).trim()
                    val resolvedId = nameLowerToSubLedgerId[nameKey] ?: run {
                        val insertedId = subLedgerDao.insertSubLedger(parsed.subLedger).toInt()
                        nameLowerToSubLedgerId[nameKey] = insertedId
                        insertedId
                    }
                    if (parsed.oldId != null) {
                        oldIdToNewSubLedgerId[parsed.oldId] = resolvedId
                    }
                }
                val validSubLedgerIds = nameLowerToSubLedgerId.values.toSet()

                if (parsedTemplates.isNotEmpty()) {
                    val existing = serviceTemplateDao.getAllTemplatesList()
                    val existingByName = existing.associateBy { it.name.lowercase(Locale.ROOT).trim() }
                    val toInsert = mutableListOf<ServiceTemplate>()
                    parsedTemplates.forEach { restored ->
                        val matched = existingByName[restored.name.lowercase(Locale.ROOT).trim()]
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

                if (parsedTransactions.isNotEmpty()) {
                    val existingTxs = transactionDao.getAllTransactionsList()
                    val existingKeys = existingTxs.map { tx ->
                        "${tx.date}_${tx.customerName.lowercase(Locale.ROOT).trim()}_${tx.serviceName.lowercase(Locale.ROOT).trim()}_${tx.amountCharged}"
                    }.toMutableSet()
                    val toInsert = mutableListOf<Transaction>()
                    parsedTransactions.forEach { tx ->
                        val restoredKey = "${tx.date}_${tx.customerName.lowercase(Locale.ROOT).trim()}_${tx.serviceName.lowercase(Locale.ROOT).trim()}_${tx.amountCharged}"
                        if (!existingKeys.contains(restoredKey)) {
                            toInsert.add(tx)
                            existingKeys.add(restoredKey)
                        }
                    }
                    if (toInsert.isNotEmpty()) {
                        transactionDao.insertTransactions(toInsert)
                    }
                }

                if (stagedExpenses.isNotEmpty()) {
                    val existingExps = expenseDao.getAllExpensesList()
                    val existingKeys = existingExps.map { exp ->
                        "${exp.date}_${exp.category.lowercase(Locale.ROOT).trim()}_${exp.amount}_${exp.isIncome}_${exp.subLedgerId ?: -1}"
                    }.toMutableSet()
                    val toInsert = mutableListOf<Expense>()
                    stagedExpenses.forEach { record ->
                        val resolvedSubLedgerId = record.rawSubLedgerName?.let { nameLowerToSubLedgerId[it] }
                            ?: record.rawSubLedgerId?.let { oldIdToNewSubLedgerId[it] }
                            ?: record.rawSubLedgerId?.takeIf { it in validSubLedgerIds }
                        val resolvedExpense = record.expense.copy(subLedgerId = resolvedSubLedgerId)
                        val restoredKey = "${resolvedExpense.date}_${resolvedExpense.category.lowercase(Locale.ROOT).trim()}_${resolvedExpense.amount}_${resolvedExpense.isIncome}_${resolvedExpense.subLedgerId ?: -1}"
                        if (!existingKeys.contains(restoredKey)) {
                            toInsert.add(resolvedExpense)
                            existingKeys.add(restoredKey)
                        }
                    }
                    if (toInsert.isNotEmpty()) {
                        expenseDao.insertExpenses(toInsert)
                    }
                }

                if (parsedExpenseTemplates.isNotEmpty()) {
                    val existing = expenseTemplateDao.getAllExpenseTemplatesList()
                    val existingByName = existing.associateBy { it.name.lowercase(Locale.ROOT).trim() }
                    val toInsert = mutableListOf<ExpenseTemplate>()
                    parsedExpenseTemplates.forEach { restored ->
                        val matched = existingByName[restored.name.lowercase(Locale.ROOT).trim()]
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
            }

            RestoreResult(
                success = true,
                monthlyBudget = restoredMonthlyBudget,
                displayName = restoredDisplayName
            )
        } catch (e: Exception) {
            deleteStagedFiles(stagedReceiptFiles)
            Log.e(TAG, "Failed to restore backup JSON; changes rolled back", e)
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
