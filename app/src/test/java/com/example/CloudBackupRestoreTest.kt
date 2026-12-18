package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.models.Expense
import com.example.data.models.ExpenseTemplate
import com.example.data.models.SubLedger
import com.example.data.models.Transaction
import com.example.data.repository.CscRepository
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
            scopeKey = "user_source"
        )
        targetRepo = CscRepository(
            targetDb.serviceTemplateDao(),
            targetDb.transactionDao(),
            targetDb.expenseDao(),
            targetDb.expenseTemplateDao(),
            targetDb.subLedgerDao(),
            scopeKey = "user_target"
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
}
