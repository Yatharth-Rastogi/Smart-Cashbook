package com.example.data.repository

import com.example.data.local.ExpenseDao
import com.example.data.local.ExpenseTemplateDao
import com.example.data.local.ServiceTemplateDao
import com.example.data.local.TransactionDao
import com.example.data.local.SubLedgerDao
import com.example.data.models.CustomerSummary
import com.example.data.models.Expense
import com.example.data.models.ExpenseTemplate
import com.example.data.models.ServiceTemplate
import com.example.data.models.Transaction
import com.example.data.models.SubLedger
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.withLock
import java.text.SimpleDateFormat
import java.util.Locale

class CscRepository(
    private val serviceTemplateDao: ServiceTemplateDao,
    private val transactionDao: TransactionDao,
    private val expenseDao: ExpenseDao,
    private val expenseTemplateDao: ExpenseTemplateDao,
    private val subLedgerDao: SubLedgerDao
) {
    val allTemplates: Flow<List<ServiceTemplate>> = serviceTemplateDao.getAllTemplates()
    val allTransactions: Flow<List<Transaction>> = transactionDao.getAllTransactions()
    val allExpenses: Flow<List<Expense>> = expenseDao.getAllExpenses()
    val allExpenseTemplates: Flow<List<ExpenseTemplate>> = expenseTemplateDao.getAllExpenseTemplates()
    val allSubLedgers: Flow<List<SubLedger>> = subLedgerDao.getAllSubLedgers()
    val customerSummaries: Flow<List<CustomerSummary>> = transactionDao.getCustomerSummaries()

    private val restoreMutex = kotlinx.coroutines.sync.Mutex()


    suspend fun checkAndPrepopulateTemplates() {
        // No-op: Disabled to allow a completely clean start without default templates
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
    fun getExpensesInRange(startDate: Long, endDate: Long): Flow<List<Expense>> = expenseDao.getExpensesInRange(startDate, endDate)
    suspend fun getExpensesInRangeList(startDate: Long, endDate: Long): List<Expense> = expenseDao.getExpensesInRangeList(startDate, endDate)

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

    suspend fun exportBackupJson(): String {
        val templates = serviceTemplateDao.getAllTemplatesList()
        val txs = transactionDao.getAllTransactions().first()
        val exps = expenseDao.getAllExpenses().first()
        val expTemplates = expenseTemplateDao.getAllExpenseTemplatesList()
        
        val sb = StringBuilder()
        sb.append("{\n")
        sb.append("  \"version\": 2,\n")
        sb.append("  \"templates\": [\n")
        templates.forEachIndexed { i, t ->
            sb.append("    {\n")
            sb.append("      \"name\": \"${escapeJson(t.name)}\",\n")
            sb.append("      \"defaultCharge\": ${t.defaultCharge},\n")
            sb.append("      \"defaultCost\": ${t.defaultCost},\n")
            sb.append("      \"isCustom\": ${t.isCustom}\n")
            sb.append("    }${if (i < templates.size - 1) "," else ""}\n")
        }
        sb.append("  ],\n")
        sb.append("  \"transactions\": [\n")
        txs.forEachIndexed { i, tx ->
            sb.append("    {\n")
            sb.append("      \"date\": ${tx.date},\n")
            sb.append("      \"isoTimestamp\": \"${tx.isoTimestamp}\",\n")
            sb.append("      \"dateStr\": \"${tx.formattedDate}\",\n")
            sb.append("      \"timeStr\": \"${tx.formattedTime}\",\n")
            sb.append("      \"customerName\": \"${escapeJson(tx.customerName)}\",\n")
            sb.append("      \"customerMobile\": \"${escapeJson(tx.customerMobile)}\",\n")
            sb.append("      \"serviceName\": \"${escapeJson(tx.serviceName)}\",\n")
            sb.append("      \"amountCharged\": ${tx.amountCharged},\n")
            sb.append("      \"serviceCost\": ${tx.serviceCost},\n")
            sb.append("      \"profit\": ${tx.profit},\n")
            sb.append("      \"paymentMode\": \"${escapeJson(tx.paymentMode)}\",\n")
            sb.append("      \"notes\": \"${escapeJson(tx.notes)}\"\n")
            sb.append("    }${if (i < txs.size - 1) "," else ""}\n")
        }
        sb.append("  ],\n")
        sb.append("  \"expenses\": [\n")
        exps.forEachIndexed { i, exp ->
            sb.append("    {\n")
            sb.append("      \"date\": ${exp.date},\n")
            sb.append("      \"isoTimestamp\": \"${exp.isoTimestamp}\",\n")
            sb.append("      \"dateStr\": \"${exp.formattedDate}\",\n")
            sb.append("      \"timeStr\": \"${exp.formattedTime}\",\n")
            sb.append("      \"category\": \"${escapeJson(exp.category)}\",\n")
            sb.append("      \"amount\": ${exp.amount},\n")
            sb.append("      \"paymentMode\": \"${escapeJson(exp.paymentMode)}\",\n")
            sb.append("      \"notes\": \"${escapeJson(exp.notes)}\",\n")
            sb.append("      \"iconName\": ${if (exp.iconName != null) "\"${escapeJson(exp.iconName)}\"" else "null"},\n")
            sb.append("      \"receiptBase64\": ${if (exp.receiptBase64 != null) "\"${exp.receiptBase64}\"" else "null"}\n")
            sb.append("    }${if (i < exps.size - 1) "," else ""}\n")
        }
        sb.append("  ],\n")
        sb.append("  \"expenseTemplates\": [\n")
        expTemplates.forEachIndexed { i, et ->
            sb.append("    {\n")
            sb.append("      \"name\": \"${escapeJson(et.name)}\",\n")
            sb.append("      \"defaultAmount\": ${et.defaultAmount ?: "null"},\n")
            sb.append("      \"iconName\": ${if (et.iconName != null) "\"${escapeJson(et.iconName)}\"" else "null"},\n")
            sb.append("      \"defaultPaymentMode\": \"${escapeJson(et.defaultPaymentMode)}\"\n")
            sb.append("    }${if (i < expTemplates.size - 1) "," else ""}\n")
        }
        sb.append("  ]\n")
        sb.append("}")
        return sb.toString()
    }

    private fun escapeJson(str: String): String {
        return str.replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
            .replace("\r", "\\r")
            .replace("\t", "\\t")
    }

    suspend fun restoreBackupJson(jsonString: String, context: android.content.Context): Boolean = restoreMutex.withLock {
        try {
            val templatesList = mutableListOf<ServiceTemplate>()
            val transactionsList = mutableListOf<Transaction>()
            val expensesList = mutableListOf<Expense>()
            val expenseTemplatesList = mutableListOf<ExpenseTemplate>()

            val templatesStart = jsonString.indexOf("\"templates\":")
            val transactionsStart = jsonString.indexOf("\"transactions\":")
            val expensesStart = jsonString.indexOf("\"expenses\":")
            val expenseTemplatesStart = jsonString.indexOf("\"expenseTemplates\":")
            
            if (templatesStart == -1 || transactionsStart == -1) return false

            val templatesBlock = getBlockContent(jsonString, templatesStart)
            var idx = 0
            while (true) {
                val objStart = templatesBlock.indexOf("{", idx)
                if (objStart == -1) break
                val objEnd = templatesBlock.indexOf("}", objStart)
                if (objEnd == -1) break
                val objText = templatesBlock.substring(objStart, objEnd + 1)
                
                val name = getValue(objText, "name")
                val defaultCharge = getValue(objText, "defaultCharge").toDoubleOrNull() ?: 0.0
                val defaultCost = getValue(objText, "defaultCost").toDoubleOrNull() ?: 0.0
                val isCustom = getValue(objText, "isCustom").toBoolean()
                
                if (name.isNotEmpty()) {
                    templatesList.add(ServiceTemplate(name = name, defaultCharge = defaultCharge, defaultCost = defaultCost, isCustom = isCustom))
                }
                idx = objEnd
            }

            val transactionsBlock = getBlockContent(jsonString, transactionsStart)
            idx = 0
            while (true) {
                val objStart = transactionsBlock.indexOf("{", idx)
                if (objStart == -1) break
                val objEnd = transactionsBlock.indexOf("}", objStart)
                if (objEnd == -1) break
                val objText = transactionsBlock.substring(objStart, objEnd + 1)
                
                val date = parseTimestamp(objText)
                val customerName = getValue(objText, "customerName")
                val customerMobile = getValue(objText, "customerMobile")
                val serviceName = getValue(objText, "serviceName")
                val amountCharged = getValue(objText, "amountCharged").toDoubleOrNull() ?: 0.0
                val serviceCost = getValue(objText, "serviceCost").toDoubleOrNull() ?: 0.0
                val profit = getValue(objText, "profit").toDoubleOrNull() ?: 0.0
                val paymentMode = getValue(objText, "paymentMode")
                val notes = getValue(objText, "notes")
                
                if (serviceName.isNotEmpty()) {
                    transactionsList.add(Transaction(
                        date = date,
                        customerName = customerName,
                        customerMobile = customerMobile,
                        serviceName = serviceName,
                        amountCharged = amountCharged,
                        serviceCost = serviceCost,
                        profit = profit,
                        paymentMode = paymentMode,
                        notes = notes
                    ))
                }
                idx = objEnd
            }

            if (expensesStart != -1) {
                val expensesBlock = getBlockContent(jsonString, expensesStart)
                idx = 0
                while (true) {
                    val objStart = expensesBlock.indexOf("{", idx)
                    if (objStart == -1) break
                    val objEnd = expensesBlock.indexOf("}", objStart)
                    if (objEnd == -1) break
                    val objText = expensesBlock.substring(objStart, objEnd + 1)
                    
                    val date = parseTimestamp(objText)
                    val category = getValue(objText, "category")
                    val amount = getValue(objText, "amount").toDoubleOrNull() ?: 0.0
                    val paymentMode = getValue(objText, "paymentMode")
                    val notes = getValue(objText, "notes")
                    val iconNameVal = getValue(objText, "iconName")
                    val iconName = if (iconNameVal != "null" && iconNameVal.isNotEmpty()) iconNameVal else null
                    val receiptBase64Val = getValue(objText, "receiptBase64")
                    val receiptBase64 = if (receiptBase64Val != "null" && receiptBase64Val.isNotEmpty()) receiptBase64Val else null
                    
                    var finalReceiptPath: String? = null
                    if (receiptBase64 != null) {
                        try {
                            val decodedBytes = android.util.Base64.decode(receiptBase64, android.util.Base64.DEFAULT)
                            val fileName = "receipt_restored_${System.currentTimeMillis()}_$idx.jpg"
                            val file = java.io.File(context.filesDir, fileName)
                            file.outputStream().use { fos ->
                                fos.write(decodedBytes)
                            }
                            finalReceiptPath = file.absolutePath
                        } catch (e: Exception) {
                            e.printStackTrace()
                        }
                    }
                    
                    if (category.isNotEmpty()) {
                        expensesList.add(Expense(
                            date = date,
                            category = category,
                            amount = amount,
                            paymentMode = paymentMode,
                            notes = notes,
                            iconName = iconName,
                            receiptPath = finalReceiptPath,
                            receiptBase64 = receiptBase64
                        ))
                    }
                    idx = objEnd
                }
            }

            if (expenseTemplatesStart != -1) {
                val templatesBlock = getBlockContent(jsonString, expenseTemplatesStart)
                idx = 0
                while (true) {
                    val objStart = templatesBlock.indexOf("{", idx)
                    if (objStart == -1) break
                    val objEnd = templatesBlock.indexOf("}", objStart)
                    if (objEnd == -1) break
                    val objText = templatesBlock.substring(objStart, objEnd + 1)
                    
                    val name = getValue(objText, "name")
                    val defaultAmountVal = getValue(objText, "defaultAmount")
                    val defaultAmount = if (defaultAmountVal != "null" && defaultAmountVal.isNotEmpty()) defaultAmountVal.toDoubleOrNull() else null
                    val iconNameVal = getValue(objText, "iconName")
                    val iconName = if (iconNameVal != "null" && iconNameVal.isNotEmpty()) iconNameVal else null
                    val defaultPaymentMode = getValue(objText, "defaultPaymentMode").ifEmpty { "Cash" }
                    
                    if (name.isNotEmpty()) {
                        expenseTemplatesList.add(ExpenseTemplate(
                            name = name,
                            defaultAmount = defaultAmount,
                            iconName = iconName,
                            defaultPaymentMode = defaultPaymentMode
                        ))
                    }
                    idx = objEnd
                }
            }

            if (templatesList.isNotEmpty()) {
                val existing = serviceTemplateDao.getAllTemplatesList()
                val existingByName = existing.associateBy { it.name.lowercase().trim() }
                val toInsert = mutableListOf<ServiceTemplate>()
                templatesList.forEach { restored ->
                    val matched = existingByName[restored.name.lowercase().trim()]
                    if (matched != null) {
                        val updated = matched.copy(
                            defaultCharge = restored.defaultCharge,
                            defaultCost = restored.defaultCost,
                            isCustom = restored.isCustom
                        )
                        serviceTemplateDao.updateTemplate(updated)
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
                    "${exp.date}_${exp.category.lowercase().trim()}_${exp.amount}"
                }.toMutableSet()
                val toInsert = mutableListOf<Expense>()
                expensesList.forEach { exp ->
                    val restoredKey = "${exp.date}_${exp.category.lowercase().trim()}_${exp.amount}"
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
                        val updated = matched.copy(
                            defaultAmount = restored.defaultAmount,
                            iconName = restored.iconName,
                            defaultPaymentMode = restored.defaultPaymentMode,
                            isIncome = restored.isIncome
                        )
                        expenseTemplateDao.updateExpenseTemplate(updated)
                    } else {
                        toInsert.add(restored)
                    }
                }
                if (toInsert.isNotEmpty()) {
                    expenseTemplateDao.insertExpenseTemplates(toInsert)
                }
            }
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    private fun getBlockContent(json: String, startIdx: Int): String {
        val listStart = json.indexOf("[", startIdx)
        if (listStart == -1) return ""
        var openBrackets = 1
        var curr = listStart + 1
        while (curr < json.length && openBrackets > 0) {
            if (json[curr] == '[') openBrackets++
            else if (json[curr] == ']') openBrackets--
            curr++
        }
        return json.substring(listStart, curr)
    }

    private fun getValue(json: String, key: String): String {
        val keyToken = "\"$key\":"
        val keyIdx = json.indexOf(keyToken)
        if (keyIdx == -1) return ""
        val valStart = keyIdx + keyToken.length
        var curr = valStart
        while (curr < json.length && (json[curr].isWhitespace() || json[curr] == ',')) {
            curr++
        }
        if (curr >= json.length) return ""
        if (json[curr] == '\"') {
            val strStart = curr + 1
            var strEnd = strStart
            while (strEnd < json.length) {
                if (json[strEnd] == '\"' && json[strEnd - 1] != '\\') {
                    break
                }
                strEnd++
            }
            return json.substring(strStart, strEnd)
                .replace("\\\"", "\"")
                .replace("\\\\", "\\")
                .replace("\\n", "\n")
                .replace("\\r", "\r")
                .replace("\\t", "\t")
        } else {
            var end = curr
            while (end < json.length && json[end] != ',' && json[end] != '\n' && json[end] != '}' && json[end] != ']') {
                end++
            }
            return json.substring(curr, end).trim()
        }
    }

    private fun parseTimestamp(objText: String): Long {
        val directDate = getValue(objText, "date").toLongOrNull()
        if (directDate != null && directDate > 0L) return directDate

        val createdAt = getValue(objText, "createdAt").toLongOrNull()
        if (createdAt != null && createdAt > 0L) return createdAt

        val iso = getValue(objText, "isoTimestamp")
        if (iso.isNotEmpty() && iso != "null") {
            try {
                val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.getDefault())
                val parsed = sdf.parse(iso)
                if (parsed != null) return parsed.time
            } catch (_: Exception) {}
        }

        val dateStr = getValue(objText, "dateStr")
        val timeStr = getValue(objText, "timeStr")
        if (dateStr.isNotEmpty() && dateStr != "null") {
            try {
                val fullStr = if (timeStr.isNotEmpty() && timeStr != "null") "$dateStr $timeStr" else "$dateStr 12:00"
                val pattern = if (timeStr.isNotEmpty() && timeStr != "null") "yyyy-MM-dd HH:mm" else "yyyy-MM-dd"
                val sdf = SimpleDateFormat(pattern, Locale.getDefault())
                val parsed = sdf.parse(fullStr)
                if (parsed != null) return parsed.time
            } catch (_: Exception) {}
        }

        return System.currentTimeMillis()
    }
}
