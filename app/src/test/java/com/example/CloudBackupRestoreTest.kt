package com.example

import android.content.Context
import android.util.Base64
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.ExpenseTemplateDao
import com.example.data.models.Expense
import com.example.data.models.ExpenseTemplate
import com.example.data.models.SubLedger
import com.example.data.models.Transaction
import com.example.data.repository.CscRepository
import com.example.utils.SecurityUtils
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CloudBackupRestoreTest {

    private lateinit var context: Context
    private lateinit var sourceDb: AppDatabase
    private lateinit var targetDb: AppDatabase
    private lateinit var sourceRepo: CscRepository
    private lateinit var targetRepo: CscRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        sourceDb = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        targetDb = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        sourceRepo = CscRepository(
            sourceDb.serviceTemplateDao(),
            sourceDb.transactionDao(),
            sourceDb.expenseDao(),
            sourceDb.expenseTemplateDao(),
            sourceDb.subLedgerDao(),
            scopeKey = "user_source",
            database = sourceDb
        )
        targetRepo = CscRepository(
            targetDb.serviceTemplateDao(),
            targetDb.transactionDao(),
            targetDb.expenseDao(),
            targetDb.expenseTemplateDao(),
            targetDb.subLedgerDao(),
            scopeKey = "user_target",
            database = targetDb
        )
    }

    @After
    fun tearDown() {
        sourceDb.close()
        targetDb.close()
    }

    @Test
    fun `backup and restore preserves income type subledgers links and monthly budget`() = runBlocking {
        // Seed an unrelated sub-ledger in target FIRST so Room assigns DIFFERENT auto-generated IDs
        targetDb.subLedgerDao().insertSubLedger(SubLedger(name = "Existing Local Folder"))

        val sourceLedgerId = sourceDb.subLedgerDao().insertSubLedger(
            SubLedger(name = "Office Renovation", description = "2026 Upgrade", createdDate = 1700000000000L)
        ).toInt()

        sourceRepo.insertExpense(
            Expense(
                date = 1700000100000L,
                category = "Rent",
                amount = 5000.0,
                paymentMode = "Cash",
                notes = "Shop rent",
                isIncome = false,
                subLedgerId = null
            )
        )
        sourceRepo.insertExpense(
            Expense(
                date = 1700000200000L,
                category = "Commission",
                amount = 2500.0,
                paymentMode = "Online",
                notes = "AEPS payout commission",
                isIncome = true,
                subLedgerId = null
            )
        )
        sourceRepo.insertExpense(
            Expense(
                date = 1700000300000L,
                category = "Paint",
                amount = 1200.0,
                paymentMode = "Cash",
                notes = "Wall paint",
                isIncome = false,
                subLedgerId = sourceLedgerId
            )
        )
        sourceRepo.insertExpense(
            Expense(
                date = 1700000400000L,
                category = "Client Advance",
                amount = 4000.0,
                paymentMode = "Online",
                notes = "Advance payment",
                isIncome = true,
                subLedgerId = sourceLedgerId
            )
        )
        sourceRepo.insertExpenseTemplate(
            ExpenseTemplate(name = "Monthly Bonus", defaultAmount = 1000.0, isIncome = true)
        )
        sourceRepo.insertTransaction(
            Transaction(
                date = 1700000500000L,
                customerName = "Asha",
                customerMobile = "9876543210",
                serviceName = "PAN Card",
                amountCharged = 200.0,
                serviceCost = 107.0,
                profit = 93.0,
                paymentMode = "Cash",
                notes = ""
            )
        )

        val backupJson = sourceRepo.exportBackupJson(
            includeReceiptBase64 = true,
            monthlyBudget = 18500.0,
            displayName = "Rahul"
        )

        val restoreResult = targetRepo.restoreBackupWithDetails(backupJson, context)
        assertTrue(restoreResult.success)
        assertEquals(18500.0, restoreResult.monthlyBudget ?: -1.0, 0.01)
        assertEquals("Rahul", restoreResult.displayName)

        val restoredSubLedgers = targetRepo.allSubLedgers.first()
        val restoredRenovation = restoredSubLedgers.find { it.name == "Office Renovation" }
        assertNotNull(restoredRenovation)
        assertEquals("2026 Upgrade", restoredRenovation!!.description)
        assertTrue(restoredRenovation.id != sourceLedgerId) // Remapped ID proves ID mapping works

        val restoredExpenses = targetRepo.allExpenses.first()
        assertEquals(4, restoredExpenses.size)

        val rent = restoredExpenses.first { it.category == "Rent" }
        assertFalse(rent.isIncome)

        val commission = restoredExpenses.first { it.category == "Commission" }
        assertTrue("Income entry must stay Income after restore", commission.isIncome)

        val paint = restoredExpenses.first { it.category == "Paint" }
        assertFalse(paint.isIncome)
        assertEquals(restoredRenovation.id, paint.subLedgerId)

        val advance = restoredExpenses.first { it.category == "Client Advance" }
        assertTrue("Sub-ledger Income entry must stay Income after restore", advance.isIncome)
        assertEquals(restoredRenovation.id, advance.subLedgerId)
    }

    @Test
    fun `restore parses legacy income variants and remaps subLedgerId when subLedgerName absent`() = runBlocking {
        val legacyJson = """
            {
              "version": 3,
              "monthlyBudget": 12000,
              "templates": [],
              "transactions": [],
              "subLedgers": [
                { "id": 7, "name": "Trip Ledger", "description": "Travel", "createdDate": 1700000000000 }
              ],
              "expenses": [
                { "date": 1700000100000, "category": "Bonus", "amount": 900, "paymentMode": "Cash", "notes": "", "type": "income", "subLedgerId": 7 },
                { "date": 1700000200000, "category": "Fuel", "amount": 300, "paymentMode": "Cash", "notes": "", "is_income": false, "subLedgerId": 7 }
              ]
            }
        """.trimIndent()

        val result = targetRepo.restoreBackupWithDetails(legacyJson, context)
        assertTrue(result.success)
        assertEquals(12000.0, result.monthlyBudget ?: -1.0, 0.01)

        val ledgers = targetRepo.allSubLedgers.first()
        assertEquals(1, ledgers.size)
        val tripLedgerId = ledgers.first().id

        val expenses = targetRepo.allExpenses.first()
        val bonus = expenses.first { it.category == "Bonus" }
        val fuel = expenses.first { it.category == "Fuel" }
        assertTrue(bonus.isIncome)
        assertEquals(tripLedgerId, bonus.subLedgerId)
        assertFalse(fuel.isIncome)
        assertEquals(tripLedgerId, fuel.subLedgerId)
    }

    @Test
    fun `restore rejects invalid json and preserves existing database records`() = runBlocking {
        targetRepo.insertTransaction(
            Transaction(
                date = 1700000000000L,
                customerName = "Existing Customer",
                customerMobile = "9000000000",
                serviceName = "Existing Entry",
                amountCharged = 150.0,
                serviceCost = 50.0,
                profit = 100.0,
                paymentMode = "Cash",
                notes = ""
            )
        )

        val result = targetRepo.restoreBackupWithDetails("{not-valid-json", context)
        assertFalse(result.success)

        val txs = targetRepo.allTransactions.first()
        assertEquals(1, txs.size)
        assertEquals("Existing Entry", txs.first().serviceName)
    }

    @Test
    fun `restore rejects invalid section and field types before mutating database`() = runBlocking {
        val wrongExpensesType = """
            {
              "version": 4,
              "subLedgers": [{ "id": 1, "name": "Should Not Be Inserted" }],
              "expenses": "corrupted"
            }
        """.trimIndent()
        assertFalse(targetRepo.restoreBackupWithDetails(wrongExpensesType, context).success)
        assertTrue(targetRepo.allSubLedgers.first().isEmpty())

        val invalidBudget = """
            {
              "version": 4,
              "monthlyBudget": "not-a-number",
              "subLedgers": [{ "id": 1, "name": "Should Not Be Inserted" }]
            }
        """.trimIndent()
        assertFalse(targetRepo.restoreBackupWithDetails(invalidBudget, context).success)
        assertTrue(targetRepo.allSubLedgers.first().isEmpty())

        val nonObjectArrayItem = """
            {
              "version": 4,
              "subLedgers": [{ "id": 1, "name": "Should Not Be Inserted" }],
              "transactions": ["bad-item"]
            }
        """.trimIndent()
        assertFalse(targetRepo.restoreBackupWithDetails(nonObjectArrayItem, context).success)
        assertTrue(targetRepo.allSubLedgers.first().isEmpty())
    }

    @Test
    fun `mid-restore failure rolls back database transaction and cleans staged receipts without deleting existing files`() = runBlocking {
        val receiptDir = SecurityUtils.getUserReceiptDir(context, "user_rollback_test")
        receiptDir.mkdirs()
        val existingReceipt = File(receiptDir, "existing_keep.jpg")
        existingReceipt.writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3))

        // Seed baseline row in targetDb so we can verify rollback keeps only pre-existing state
        targetDb.subLedgerDao().insertSubLedger(SubLedger(name = "Baseline Ledger"))

        val delegateDao = targetDb.expenseTemplateDao()
        val failingTemplateDao = object : ExpenseTemplateDao by delegateDao {
            override suspend fun insertExpenseTemplates(templates: List<ExpenseTemplate>) {
                throw IllegalStateException("Simulated disk/SQLite failure mid-restore")
            }
        }
        val failingRepo = CscRepository(
            targetDb.serviceTemplateDao(),
            targetDb.transactionDao(),
            targetDb.expenseDao(),
            failingTemplateDao,
            targetDb.subLedgerDao(),
            scopeKey = "user_rollback_test",
            database = targetDb
        )

        val validJpegBase64 = Base64.encodeToString(
            byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0x00, 0x10, 0x4A, 0x46),
            Base64.NO_WRAP
        )
        val backupJson = """
            {
              "version": 4,
              "subLedgers": [{ "id": 5, "name": "Rollback SubLedger", "description": "Temp" }],
              "transactions": [
                {
                  "date": 1700000100000,
                  "customerName": "Test",
                  "customerMobile": "9999999999",
                  "serviceName": "Rollback Tx",
                  "amountCharged": 100.0,
                  "serviceCost": 20.0,
                  "profit": 80.0,
                  "paymentMode": "Cash",
                  "notes": ""
                }
              ],
              "expenses": [
                {
                  "date": 1700000200000,
                  "category": "Rollback Expense",
                  "amount": 500.0,
                  "paymentMode": "Cash",
                  "notes": "",
                  "isIncome": false,
                  "subLedgerId": 5,
                  "receiptBase64": "$validJpegBase64"
                }
              ],
              "expenseTemplates": [
                { "name": "Trigger Failure Template", "defaultAmount": 250.0, "isIncome": false }
              ]
            }
        """.trimIndent()

        val result = failingRepo.restoreBackupWithDetails(backupJson, context)
        assertFalse("Restore must report failure when mid-restore write throws", result.success)

        // Verify ALL earlier writes in the same restore transaction were rolled back
        val subLedgers = targetDb.subLedgerDao().getAllSubLedgersList()
        assertEquals(1, subLedgers.size)
        assertEquals("Baseline Ledger", subLedgers.first().name)
        assertTrue(targetDb.transactionDao().getAllTransactionsList().isEmpty())
        assertTrue(targetDb.expenseDao().getAllExpensesList().isEmpty())

        // Verify newly staged receipt was deleted and existing receipt remains untouched
        val remainingFiles = receiptDir.listFiles().orEmpty().map { it.name }
        assertEquals(listOf("existing_keep.jpg"), remainingFiles)
        assertTrue(existingReceipt.exists())
    }

    @Test
    fun `restore deletes unreferenced staged receipts for duplicate expenses while keeping new and existing receipts`() = runBlocking {
        val scope = "user_dup_receipt_cleanup"
        val receiptDir = SecurityUtils.getUserReceiptDir(context, scope)
        receiptDir.mkdirs()
        receiptDir.listFiles().orEmpty().forEach { it.delete() }

        val existingReceipt = File(receiptDir, "existing_keep.jpg")
        existingReceipt.writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3))

        val repo = CscRepository(
            targetDb.serviceTemplateDao(),
            targetDb.transactionDao(),
            targetDb.expenseDao(),
            targetDb.expenseTemplateDao(),
            targetDb.subLedgerDao(),
            scopeKey = scope,
            database = targetDb
        )

        // Seed an expense that will collide as a duplicate during restore
        repo.insertExpense(
            Expense(
                date = 1700000100000L,
                category = "Rent",
                amount = 5000.0,
                paymentMode = "Cash",
                notes = "Already local",
                receiptPath = existingReceipt.absolutePath,
                isIncome = false,
                subLedgerId = null
            )
        )

        val validJpegBase64 = Base64.encodeToString(
            byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0x00, 0x10, 0x4A, 0x46),
            Base64.NO_WRAP
        )
        val backupJson = """
            {
              "version": 4,
              "expenses": [
                {
                  "date": 1700000100000,
                  "category": "Rent",
                  "amount": 5000.0,
                  "paymentMode": "Cash",
                  "notes": "Duplicate should discard staged receipt",
                  "isIncome": false,
                  "receiptBase64": "$validJpegBase64"
                },
                {
                  "date": 1700000200000,
                  "category": "Supplies",
                  "amount": 750.0,
                  "paymentMode": "Online",
                  "notes": "New expense should keep staged receipt",
                  "isIncome": false,
                  "receiptBase64": "$validJpegBase64"
                }
              ]
            }
        """.trimIndent()

        val result = repo.restoreBackupWithDetails(backupJson, context)
        assertTrue(result.success)

        val expenses = repo.allExpenses.first()
        assertEquals(2, expenses.size)
        val supplies = expenses.first { it.category == "Supplies" }
        assertNotNull(supplies.receiptPath)
        assertTrue("New expense receipt must exist", File(supplies.receiptPath!!).exists())
        assertTrue("Pre-existing receipt must never be deleted", existingReceipt.exists())

        val remainingFiles = receiptDir.listFiles().orEmpty().map { it.absolutePath }.toSet()
        assertEquals(
            "Duplicate expense staged receipt must be deleted after commit",
            setOf(existingReceipt.absolutePath, supplies.receiptPath!!),
            remainingFiles
        )
    }

    @Test
    fun `restore rejects missing or corrupt timestamps amounts and empty required fields with error message`() = runBlocking {
        val invalidCases = listOf(
            "missing timestamp" to """{"version":4,"expenses":[{"category":"Food","amount":120.0,"isIncome":false}]}""",
            "invalid isoTimestamp" to """{"version":4,"expenses":[{"category":"Food","amount":120.0,"isoTimestamp":"2026-13-45T99:00:00"}]}""",
            "missing expense amount" to """{"version":4,"expenses":[{"date":1700000100000,"category":"Food","isIncome":false}]}""",
            "missing tx amountCharged" to """{"version":4,"transactions":[{"date":1700000100000,"serviceName":"Print","serviceCost":10.0}]}""",
            "empty expense category" to """{"version":4,"expenses":[{"date":1700000100000,"category":"   ","amount":50.0}]}""",
            "empty tx serviceName" to """{"version":4,"transactions":[{"date":1700000100000,"serviceName":"","amountCharged":50.0,"serviceCost":10.0}]}""",
            "empty subLedger name" to """{"version":4,"subLedgers":[{"id":1,"name":""}]}""",
            "empty template name" to """{"version":4,"templates":[{"name":"","defaultCharge":100.0,"defaultCost":20.0}]}""",
            "missing template charge" to """{"version":4,"templates":[{"name":"Scan","defaultCost":5.0}]}""",
            "unrecognized entryType" to """{"version":4,"expenses":[{"date":1700000100000,"category":"Other","amount":10.0,"entryType":"banana"}]}"""
        )

        invalidCases.forEach { (label, json) ->
            val result = targetRepo.restoreBackupWithDetails(json, context)
            assertFalse("Case '$label' must fail validation", result.success)
            assertTrue("Case '$label' must return a useful errorMessage", !result.errorMessage.isNullOrBlank())
        }

        assertTrue(targetRepo.isDatabaseEmpty())
    }

    @Test
    fun `restore supports valid v3 isoTimestamp and dateStr formats without substituting current date`() = runBlocking {
        val v3Json = """
            {
              "version": 3,
              "expenses": [
                {
                  "isoTimestamp": "2024-05-10T14:30:00",
                  "category": "Electricity",
                  "amount": 1200.0,
                  "paymentMode": "Online",
                  "entryType": "expense"
                }
              ],
              "transactions": [
                {
                  "dateStr": "2024-05-11",
                  "timeStr": "09:15",
                  "customerName": "Priya",
                  "customerMobile": "9876543210",
                  "serviceName": "Xerox",
                  "amountCharged": 50.0,
                  "serviceCost": 10.0,
                  "paymentMode": "Cash"
                }
              ]
            }
        """.trimIndent()

        val result = targetRepo.restoreBackupWithDetails(v3Json, context)
        assertTrue(result.success)

        val exp = targetRepo.allExpenses.first().single()
        val tx = targetRepo.allTransactions.first().single()
        assertEquals("2024-05-10", exp.formattedDate)
        assertEquals("2024-05-11", tx.formattedDate)
        assertEquals(40.0, tx.profit, 0.01)
    }
}
