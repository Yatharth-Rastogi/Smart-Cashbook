package com.example

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.LegacyMigrationOutcome
import com.example.data.models.Expense
import com.example.data.models.SubLedger
import com.example.data.repository.CloudBackupTimeoutException
import com.example.data.repository.CloudDownloadOutcome
import com.example.data.repository.CloudSyncGateway
import com.example.data.repository.CloudSyncManager
import com.example.data.repository.CscRepository
import com.example.data.repository.FirestoreOpType
import com.example.data.repository.NoInternetException
import com.example.data.repository.StaleAccountSessionException
import com.example.ui.viewmodel.CscViewModel
import com.example.ui.viewmodel.SignOutState
import com.example.utils.SecurityUtils
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

private class FakeCloudSyncGateway : CloudSyncGateway {
    override var isConfigured: Boolean = true
    var isOnline: Boolean = true
    var delayInitialAuthCallback: Boolean = false
    var activeUid: String? = null
    var activeEmail: String? = null
    var authChangedListener: ((String?, String?) -> Unit)? = null

    val pendingMetadataCallbacks = mutableListOf<Pair<String, (Long?) -> Unit>>()
    var uploadHandler: suspend (uid: String, email: String, json: String, ts: Long) -> Unit =
        { _, _, _, _ -> }
    var downloadHandler: suspend (uid: String) -> CloudDownloadOutcome =
        { CloudDownloadOutcome.DocumentMissing }
    var uploadedPayloads = mutableListOf<Triple<String, String, Long>>()
    var signOutCalls = 0
    var nextSignInResult: Pair<String?, String?> = null to null

    override fun unavailableMessage(): String = "Unavailable"
    override fun hasInternetConnection(): Boolean = isOnline
    override fun currentUid(): String? = activeUid
    override fun currentEmail(): String? = activeEmail

    override fun startAuthListener(
        onAuthChanged: (uid: String?, email: String?) -> Unit,
        onConfigError: (String) -> Unit
    ) {
        authChangedListener = onAuthChanged
        if (!delayInitialAuthCallback) {
            onAuthChanged(activeUid, activeEmail)
        }
    }

    override fun fetchLastUpdated(
        uid: String,
        onSuccess: (Long?) -> Unit,
        onFailure: (Throwable) -> Unit
    ) {
        pendingMetadataCallbacks.add(uid to onSuccess)
    }

    override suspend fun signInWithGoogle(idToken: String): Pair<String?, String?> {
        activeUid = nextSignInResult.first
        activeEmail = nextSignInResult.second
        return nextSignInResult
    }

    override suspend fun signOut() {
        signOutCalls++
        activeUid = null
        activeEmail = null
    }

    override suspend fun uploadBackup(
        uid: String,
        email: String,
        jsonContent: String,
        timestampMillis: Long
    ) {
        uploadHandler(uid, email, jsonContent, timestampMillis)
        uploadedPayloads.add(Triple(uid, jsonContent, timestampMillis))
    }

    override suspend fun downloadBackup(uid: String): CloudDownloadOutcome =
        downloadHandler(uid)

    override fun logFirestoreError(
        exception: Throwable,
        operationType: FirestoreOpType,
        path: String?
    ) = Unit

    fun emitAuth(uid: String?, email: String?) {
        activeUid = uid
        activeEmail = email
        authChangedListener?.invoke(uid, email)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CashBookDataSafetyTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var app: Application
    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `guest and multiple google accounts use isolated local databases`() = runBlocking {
        val guestScope = "guest"
        val accountAScope = SecurityUtils.scopeIdForUser("uid_alpha_123")
        val accountBScope = SecurityUtils.scopeIdForUser("uid_beta_456")

        assertNotEquals(guestScope, accountAScope)
        assertNotEquals(guestScope, accountBScope)
        assertNotEquals(accountAScope, accountBScope)

        val guestDb = AppDatabase.getDatabase(app, guestScope)
        val dbA = AppDatabase.getDatabase(app, accountAScope)
        val dbB = AppDatabase.getDatabase(app, accountBScope)

        guestDb.subLedgerDao().deleteAllSubLedgers()
        dbA.subLedgerDao().deleteAllSubLedgers()
        dbB.subLedgerDao().deleteAllSubLedgers()

        guestDb.subLedgerDao().insertSubLedger(SubLedger(name = "Guest Ledger"))
        dbA.subLedgerDao().insertSubLedger(SubLedger(name = "Account A Ledger"))
        dbB.subLedgerDao().insertSubLedger(SubLedger(name = "Account B Ledger"))

        assertEquals(listOf("Guest Ledger"), guestDb.subLedgerDao().getAllSubLedgersList().map { it.name })
        assertEquals(listOf("Account A Ledger"), dbA.subLedgerDao().getAllSubLedgersList().map { it.name })
        assertEquals(listOf("Account B Ledger"), dbB.subLedgerDao().getAllSubLedgersList().map { it.name })
    }

    @Test
    fun `cloud sync rejects mismatched uid and stale session epochs`() = runBlocking {
        val gateway = FakeCloudSyncGateway()
        val manager = CloudSyncManager(gateway)
        gateway.emitAuth("uid_alpha", "alpha@example.com")

        val sessionA = manager.captureActiveSession()!!
        val wrongUidResult = manager.backupToCloud("{}", expectedUid = "uid_beta", expectedEpoch = sessionA.epoch)
        assertTrue(wrongUidResult.isFailure)
        assertTrue(wrongUidResult.exceptionOrNull() is StaleAccountSessionException)
        assertTrue(gateway.uploadedPayloads.isEmpty())

        val restoreWrongUid = manager.restoreFromCloud(expectedUid = "uid_beta", expectedEpoch = sessionA.epoch)
        assertTrue(restoreWrongUid.isFailure)
        assertTrue(restoreWrongUid.exceptionOrNull() is StaleAccountSessionException)
    }

    @Test
    fun `cloud backup rejects payload exceeding 900KB limit`() = runBlocking {
        val gateway = FakeCloudSyncGateway()
        val manager = CloudSyncManager(gateway)
        gateway.emitAuth("uid_alpha", "alpha@example.com")
        val session = manager.captureActiveSession()!!

        val oversizedJson = "x".repeat(SecurityUtils.MAX_CLOUD_BACKUP_BYTES + 10)
        val result = manager.backupToCloud(oversizedJson, expectedUid = session.uid, expectedEpoch = session.epoch)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is IllegalArgumentException)
        assertTrue(result.exceptionOrNull()?.message?.contains("900 KB") == true)
        assertTrue(gateway.uploadedPayloads.isEmpty())
    }

    @Test
    fun `mid-flight account switch discards stale backup and restore results`() = runBlocking {
        val gateway = FakeCloudSyncGateway()
        val manager = CloudSyncManager(gateway)
        gateway.emitAuth("uid_alpha", "alpha@example.com")
        val sessionA = manager.captureActiveSession()!!

        val uploadStarted = CompletableDeferred<Unit>()
        val releaseUpload = CompletableDeferred<Unit>()
        gateway.uploadHandler = { _, _, _, _ ->
            uploadStarted.complete(Unit)
            releaseUpload.await()
        }

        val backupDeferred = async {
            manager.backupToCloud("{}", expectedUid = sessionA.uid, expectedEpoch = sessionA.epoch)
        }
        uploadStarted.await()
        gateway.emitAuth("uid_beta", "beta@example.com")
        val sessionB = manager.captureActiveSession()!!
        releaseUpload.complete(Unit)

        val backupResult = backupDeferred.await()
        assertTrue(backupResult.isFailure)
        assertTrue(backupResult.exceptionOrNull() is StaleAccountSessionException)
        assertNull("Account A upload completion must not set Account B lastSyncTime", manager.lastSyncTime.value)

        // Now verify mid-flight restore discard
        val downloadStarted = CompletableDeferred<Unit>()
        val releaseDownload = CompletableDeferred<Unit>()
        gateway.downloadHandler = {
            downloadStarted.complete(Unit)
            releaseDownload.await()
            CloudDownloadOutcome.Success("""{"version":4,"transactions":[]}""")
        }

        val restoreDeferred = async {
            manager.restoreFromCloud(expectedUid = sessionB.uid, expectedEpoch = sessionB.epoch)
        }
        downloadStarted.await()
        gateway.emitAuth("uid_gamma", "gamma@example.com")
        releaseDownload.complete(Unit)

        val restoreResult = restoreDeferred.await()
        assertTrue(restoreResult.isFailure)
        assertTrue(restoreResult.exceptionOrNull() is StaleAccountSessionException)
    }

    @Test
    fun `stale metadata callback from previous account cannot overwrite current account`() {
        val gateway = FakeCloudSyncGateway()
        val manager = CloudSyncManager(gateway)

        gateway.emitAuth("uid_alpha", "alpha@example.com")
        assertEquals(1, gateway.pendingMetadataCallbacks.size)
        val staleCallback = gateway.pendingMetadataCallbacks.first().second

        gateway.emitAuth("uid_beta", "beta@example.com")
        assertEquals(2, gateway.pendingMetadataCallbacks.size)
        val currentCallback = gateway.pendingMetadataCallbacks.last().second

        currentCallback(2000L)
        assertEquals(2000L, manager.lastSyncTime.value)
        assertEquals("Cloud backup found", manager.syncStatus.value)

        // Late callback from Account A must be completely ignored
        staleCallback(999L)
        assertEquals(2000L, manager.lastSyncTime.value)
        assertEquals("Cloud backup found", manager.syncStatus.value)
    }

    private fun awaitUntil(timeoutMs: Long = 5000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            testDispatcher.scheduler.advanceUntilIdle()
            if (predicate()) return
            Thread.sleep(15)
        }
        testDispatcher.scheduler.advanceUntilIdle()
    }

    @Test
    fun `logout keeps user signed in on backup failure supports retry and explicit sign out anyway`() = runTest(testDispatcher) {
        val gateway = FakeCloudSyncGateway()
        var failNextUpload = true
        gateway.uploadHandler = { _, _, _, _ ->
            if (failNextUpload) {
                throw IllegalStateException("Network offline")
            }
        }
        gateway.emitAuth("uid_logout_test", "logout@example.com")

        val manager = CloudSyncManager(gateway)
        val vm = CscViewModel(app, manager)
        vm.setAuthChoice("google")
        advanceUntilIdle()
        val logoutScope = SecurityUtils.scopeIdForUser("uid_logout_test")

        // Create an unsynced change so sign-out attempts cloud backup
        vm.updateMonthlyBudget(5000.0)
        assertTrue(vm.hasUnsyncedChanges(logoutScope))

        // 1. Failed backup must keep user signed in and expose BackupFailed state
        vm.signOutFromCloud()
        awaitUntil { vm.signOutState.value is SignOutState.BackupFailed }
        assertTrue(vm.signOutState.value is SignOutState.BackupFailed)
        assertTrue(vm.isLoggedIn.value)
        assertEquals("google", vm.authChoice.value)
        assertEquals(0, gateway.signOutCalls)

        // 2. Dismissing keeps user signed in cleanly
        vm.dismissSignOutBackupDialog()
        assertEquals(SignOutState.Idle, vm.signOutState.value)
        assertTrue(vm.isLoggedIn.value)

        // 3. Explicit "Sign Out Anyway" works without getting trapped
        vm.signOutFromCloud(forceWithoutBackup = true)
        awaitUntil { !vm.isLoggedIn.value && vm.signOutState.value == SignOutState.Idle }
        assertEquals(SignOutState.Idle, vm.signOutState.value)
        assertFalse(vm.isLoggedIn.value)
        assertEquals("none", vm.authChoice.value)
        assertEquals(1, gateway.signOutCalls)
        // Still marked unsynced so the next session remembers pending local edits
        assertTrue(vm.hasUnsyncedChanges(logoutScope))

        // 4. Re-sign-in and verify Retry succeeds when network returns and clears unsynced flag
        gateway.emitAuth("uid_logout_test", "logout@example.com")
        vm.setAuthChoice("google")
        advanceUntilIdle()
        failNextUpload = true
        vm.signOutFromCloud()
        awaitUntil { vm.signOutState.value is SignOutState.BackupFailed }
        assertTrue(vm.signOutState.value is SignOutState.BackupFailed)

        failNextUpload = false
        vm.retrySignOutBackup()
        awaitUntil { !vm.isLoggedIn.value && vm.signOutState.value == SignOutState.Idle }
        assertEquals(SignOutState.Idle, vm.signOutState.value)
        assertFalse(vm.isLoggedIn.value)
        assertEquals(2, gateway.signOutCalls)
        assertFalse(vm.hasUnsyncedChanges(logoutScope))
    }

    @Test
    fun `backup over 900KB falls back to omitting receipt base64 while keeping local receipt intact`() = runTest(testDispatcher) {
        val gateway = FakeCloudSyncGateway()
        gateway.emitAuth("uid_receipt_fallback", "receipt@example.com")
        val scope = SecurityUtils.scopeIdForUser("uid_receipt_fallback")

        val db = AppDatabase.getDatabase(app, scope)
        db.expenseDao().deleteAllExpenses()
        val receiptDir = SecurityUtils.getUserReceiptDir(app, scope)
        receiptDir.mkdirs()
        val localReceipt = File(receiptDir, "keep_local.jpg")
        val jpegBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3, 4)
        localReceipt.writeBytes(jpegBytes)

        // Single huge receiptBase64 pushes initial export over 900 KB
        val hugeReceiptBase64 = "A".repeat(SecurityUtils.MAX_CLOUD_BACKUP_BYTES + 20_000)
        db.expenseDao().insertExpense(
            Expense(
                date = 1700000000000L,
                category = "Equipment",
                amount = 1500.0,
                paymentMode = "Online",
                notes = "Printer invoice",
                receiptPath = localReceipt.absolutePath,
                receiptBase64 = hugeReceiptBase64,
                isIncome = false
            )
        )

        val manager = CloudSyncManager(gateway)
        val vm = CscViewModel(app, manager)
        vm.setAuthChoice("google")
        advanceUntilIdle()

        var backupSuccess: Boolean? = null
        var backupMessage: String? = null
        vm.backupToCloud { ok, msg ->
            backupSuccess = ok
            backupMessage = msg
        }
        awaitUntil { backupSuccess != null }

        assertEquals(true, backupSuccess)
        assertNotNull(backupMessage)
        assertTrue(backupMessage!!.contains("omitted", ignoreCase = true))
        assertTrue(vm.lastBackupNotice.value!!.contains("900 KB"))
        assertEquals(1, gateway.uploadedPayloads.size)
        val uploadedJson = gateway.uploadedPayloads.first().second
        assertTrue(uploadedJson.toByteArray(Charsets.UTF_8).size <= SecurityUtils.MAX_CLOUD_BACKUP_BYTES)
        assertFalse(uploadedJson.contains("AAAA"))
        assertTrue("Local receipt file must stay untouched", localReceipt.exists())
        assertEquals(1, db.expenseDao().getAllExpensesList().size)
    }

    @Test
    fun `legacy migration moves db and sidecars and marks complete only on success`() {
        val dir = tempFolder.newFolder("db_ok")
        val legacy = File(dir, "csc_manager_database")
        val target = File(dir, "csc_manager_db_guest")
        val legacyWal = File(legacy.path + "-wal")
        val legacyShm = File(legacy.path + "-shm")
        val legacyJournal = File(legacy.path + "-journal")

        legacy.writeText("main-db-data")
        legacyWal.writeText("wal-data")
        legacyShm.writeText("shm-data")
        legacyJournal.writeText("journal-data")

        val prefs = app.getSharedPreferences("test_mig_ok", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        val outcome = AppDatabase.migrateLegacyDatabaseFiles(legacy, target, prefs)
        assertEquals(LegacyMigrationOutcome.MIGRATED, outcome)
        assertTrue(prefs.getBoolean("legacy_db_migrated", false))
        assertFalse(legacy.exists())
        assertFalse(legacyWal.exists())
        assertFalse(legacyShm.exists())
        assertFalse(legacyJournal.exists())
        assertEquals("main-db-data", target.readText())
        assertEquals("wal-data", File(target.path + "-wal").readText())
        assertEquals("shm-data", File(target.path + "-shm").readText())
        assertEquals("journal-data", File(target.path + "-journal").readText())
    }

    @Test
    fun `legacy migration never overwrites existing target db and preserves legacy db`() {
        val dir = tempFolder.newFolder("db_conflict")
        val legacy = File(dir, "csc_manager_database")
        val legacyWal = File(legacy.path + "-wal")
        val target = File(dir, "csc_manager_db_guest")
        legacy.writeText("legacy-important-data")
        legacyWal.writeText("legacy-wal-data")
        target.writeText("existing-target-data")

        val prefs = app.getSharedPreferences("test_mig_conflict", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        val outcome = AppDatabase.migrateLegacyDatabaseFiles(legacy, target, prefs)
        assertEquals(LegacyMigrationOutcome.TARGET_EXISTS_PRESERVED, outcome)
        assertTrue(prefs.getBoolean("legacy_db_migrated", false))
        assertTrue(prefs.getBoolean("legacy_db_migration_conflict", false))

        val conflictInfo = AppDatabase.getLegacyMigrationConflict(prefs)
        assertTrue(conflictInfo.hasConflict)
        assertEquals("csc_manager_database", conflictInfo.legacyDbName)
        assertEquals("csc_manager_db_guest", conflictInfo.targetDbName)
        assertNotNull(conflictInfo.detectedAtMillis)

        assertEquals("existing-target-data", target.readText())
        assertEquals("legacy-important-data", legacy.readText())
        assertEquals("legacy-wal-data", legacyWal.readText())
    }

    @Test
    fun `legacy migration rolls back and stays retryable when sidecar conflict occurs`() {
        val dir = tempFolder.newFolder("db_rollback")
        val legacy = File(dir, "csc_manager_database")
        val target = File(dir, "csc_manager_db_guest")
        val legacyWal = File(legacy.path + "-wal")
        val targetWal = File(target.path + "-wal")

        legacy.writeText("legacy-main")
        legacyWal.writeText("legacy-wal")
        targetWal.writeText("conflicting-target-wal")

        val prefs = app.getSharedPreferences("test_mig_rollback", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        val outcome = AppDatabase.migrateLegacyDatabaseFiles(legacy, target, prefs)
        assertEquals(LegacyMigrationOutcome.FAILED, outcome)
        assertFalse(prefs.getBoolean("legacy_db_migrated", false))
        assertTrue("Main legacy DB must be rolled back", legacy.exists())
        assertEquals("legacy-main", legacy.readText())
        assertFalse("Partial target DB must not remain", target.exists())
        assertTrue(legacyWal.exists())
    }

    @Test
    fun `legacy migration recovers interrupted move when only sidecars remain`() {
        val dir = tempFolder.newFolder("db_interrupted")
        val legacy = File(dir, "csc_manager_database")
        val target = File(dir, "csc_manager_db_guest")
        val legacyWal = File(legacy.path + "-wal")

        target.writeText("already-moved-main")
        legacyWal.writeText("remaining-wal")

        val prefs = app.getSharedPreferences("test_mig_interrupted", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        val outcome = AppDatabase.migrateLegacyDatabaseFiles(legacy, target, prefs)
        assertEquals(LegacyMigrationOutcome.MIGRATED, outcome)
        assertTrue(prefs.getBoolean("legacy_db_migrated", false))
        assertFalse(legacyWal.exists())
        assertEquals("remaining-wal", File(target.path + "-wal").readText())
    }

    @Test
    fun `backup export does not leak another accounts in-memory budget or display name`() = runTest(testDispatcher) {
        val gateway = FakeCloudSyncGateway()
        gateway.emitAuth("uid_one", "one@example.com")
        val scopeOne = SecurityUtils.scopeIdForUser("uid_one")
        val prefsOne = SecurityUtils.getScopedPrefs(app, scopeOne)
        prefsOne.edit().putFloat("monthly_budget", 25000f).commit()
        SecurityUtils.putEncryptedString(prefsOne, "user_name", "Account One")

        val manager = CloudSyncManager(gateway)
        val vm = CscViewModel(app, manager)
        vm.setAuthChoice("google")
        advanceUntilIdle()
        assertEquals(25000.0, vm.monthlyBudget.value, 0.01)

        // Switch to Account Two with empty prefs
        gateway.emitAuth("uid_two", "two@example.com")
        val scopeTwo = SecurityUtils.scopeIdForUser("uid_two")
        SecurityUtils.getScopedPrefs(app, scopeTwo).edit().clear().commit()
        advanceUntilIdle()

        val exportedForTwo = vm.getBackupJson()
        assertFalse("Account One budget must not leak into Account Two backup", exportedForTwo.contains("25000"))
        assertFalse("Account One name must not leak into Account Two backup", exportedForTwo.contains("Account One"))
        assertTrue(exportedForTwo.contains("\"displayName\":\"Admin\"") || exportedForTwo.contains("\"displayName\": \"Admin\""))
    }

    @Test
    fun `offline backup fails immediately without calling upload and marks status offline`() = runBlocking {
        val gateway = FakeCloudSyncGateway()
        gateway.isOnline = false
        val manager = CloudSyncManager(gateway)
        gateway.emitAuth("uid_offline", "offline@example.com")
        val session = manager.captureActiveSession()!!

        val result = manager.backupToCloud("{}", expectedUid = session.uid, expectedEpoch = session.epoch)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is NoInternetException)
        assertTrue(gateway.uploadedPayloads.isEmpty())
        assertEquals("Offline — saved locally", manager.syncStatus.value)
    }

    @Test
    fun `hanging upload times out cleanly instead of blocking sign out forever`() = runBlocking {
        val gateway = FakeCloudSyncGateway()
        gateway.isOnline = true
        gateway.uploadHandler = { _, _, _, _ ->
            // Simulate Firestore offline write queue or dead router that never completes
            CompletableDeferred<Unit>().await()
        }
        val manager = CloudSyncManager(gateway)
        manager.backupTimeoutMillis = 150L
        gateway.emitAuth("uid_timeout", "timeout@example.com")
        val session = manager.captureActiveSession()!!

        val result = manager.backupToCloud("{}", expectedUid = session.uid, expectedEpoch = session.epoch)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is CloudBackupTimeoutException)
        assertEquals("Backup timed out — saved locally", manager.syncStatus.value)
    }

    @Test
    fun `offline sign out shows no-internet dialog immediately while local writes persist`() = runTest(testDispatcher) {
        val gateway = FakeCloudSyncGateway()
        gateway.isOnline = false
        gateway.emitAuth("uid_offline_user", "offlineuser@example.com")
        val scope = SecurityUtils.scopeIdForUser("uid_offline_user")
        val db = AppDatabase.getDatabase(app, scope)
        db.transactionDao().deleteAllTransactions()
        db.expenseDao().deleteAllExpenses()

        val manager = CloudSyncManager(gateway)
        val vm = CscViewModel(app, manager)
        vm.setAuthChoice("google")
        advanceUntilIdle()

        // Local writes must succeed completely offline
        vm.addTransaction(
            customerName = "Offline Client",
            customerMobile = "9876543210",
            serviceName = "Cash Deposit",
            amountCharged = 500.0,
            serviceCost = 400.0,
            paymentMode = "Cash",
            notes = "Saved with Wi-Fi off"
        )
        vm.addExpense(
            category = "Tea",
            amount = 40.0,
            paymentMode = "Cash",
            notes = "Offline entry",
            isIncome = false
        )
        awaitUntil {
            runBlocking {
                db.transactionDao().getAllTransactionsList().isNotEmpty() &&
                    db.expenseDao().getAllExpensesList().isNotEmpty()
            }
        }
        assertEquals(1, db.transactionDao().getAllTransactionsList().size)
        assertEquals(1, db.expenseDao().getAllExpensesList().size)

        // Signing out offline must NOT hang at BackingUp; it must show BackupFailed(isOffline = true)
        vm.signOutFromCloud()
        awaitUntil { vm.signOutState.value is SignOutState.BackupFailed }
        val failed = vm.signOutState.value as SignOutState.BackupFailed
        assertTrue("Offline sign-out failure must set isOffline = true", failed.isOffline)
        assertTrue(failed.message.contains("No internet", ignoreCase = true))
        assertTrue(vm.isLoggedIn.value)
        assertEquals(0, gateway.signOutCalls)

        // Explicit Sign Out Anyway completes cleanly even while offline
        vm.signOutFromCloud(forceWithoutBackup = true)
        awaitUntil { !vm.isLoggedIn.value && vm.signOutState.value == SignOutState.Idle }
        assertFalse(vm.isLoggedIn.value)
        assertEquals(1, gateway.signOutCalls)
        // Local data remains safely stored after sign-out
        assertEquals(1, db.transactionDao().getAllTransactionsList().size)
        assertEquals(1, db.expenseDao().getAllExpensesList().size)
    }

    @Test
    fun `offline sign out with no unsynced changes skips backup and signs out without dialog`() = runTest(testDispatcher) {
        val gateway = FakeCloudSyncGateway()
        gateway.isOnline = false
        gateway.emitAuth("uid_clean_offline", "clean@example.com")
        val scope = SecurityUtils.scopeIdForUser("uid_clean_offline")
        SecurityUtils.getScopedPrefs(app, scope).edit()
            .putBoolean(CscViewModel.KEY_HAS_UNSYNCED_CHANGES, false)
            .commit()

        val manager = CloudSyncManager(gateway)
        val vm = CscViewModel(app, manager)
        vm.setAuthChoice("google")
        advanceUntilIdle()

        assertFalse(vm.hasUnsyncedChanges(scope))
        vm.signOutFromCloud()
        awaitUntil { !vm.isLoggedIn.value && vm.signOutState.value == SignOutState.Idle }

        assertEquals(SignOutState.Idle, vm.signOutState.value)
        assertFalse(vm.isLoggedIn.value)
        assertEquals("none", vm.authChoice.value)
        assertEquals(1, gateway.signOutCalls)
        assertTrue(gateway.uploadedPayloads.isEmpty())
    }

    @Test
    fun `guest budget display name and records remain intact after google sign in and sign out`() = runTest(testDispatcher) {
        val gateway = FakeCloudSyncGateway()
        gateway.isOnline = true
        gateway.nextSignInResult = "uid_google_switch" to "google@example.com"

        val guestDb = AppDatabase.getDatabase(app, "guest")
        val googleScope = SecurityUtils.scopeIdForUser("uid_google_switch")
        val googleDb = AppDatabase.getDatabase(app, googleScope)
        guestDb.transactionDao().deleteAllTransactions()
        guestDb.subLedgerDao().deleteAllSubLedgers()
        googleDb.transactionDao().deleteAllTransactions()
        googleDb.subLedgerDao().deleteAllSubLedgers()
        SecurityUtils.getScopedPrefs(app, "guest").edit().clear().commit()
        SecurityUtils.getScopedPrefs(app, googleScope).edit().clear().commit()

        val manager = CloudSyncManager(gateway)
        val vm = CscViewModel(app, manager)

        // 1. Continue as guest and save budget, name, sub-ledger, and transaction
        vm.setAuthChoice("guest")
        advanceUntilIdle()
        vm.updateMonthlyBudget(12345.0)
        vm.setDisplayName("Guest Owner")
        vm.addSubLedger("Guest Folder", "Local only")
        vm.addTransaction("Guest Client", "9999999999", "Cash In", 200.0, 50.0, "Cash", "")
        awaitUntil {
            runBlocking {
                guestDb.subLedgerDao().getAllSubLedgersList().isNotEmpty() &&
                    guestDb.transactionDao().getAllTransactionsList().isNotEmpty()
            }
        }
        assertEquals(12345.0, vm.monthlyBudget.value, 0.01)
        assertEquals("Guest Owner", vm.userDisplayName.value)

        // 2. Sign in with Google — guest data/budget/name must be isolated
        var signInOk: Boolean? = null
        vm.completeGoogleSignIn("fake-token", "Google User", "google@example.com") { ok, _, _, _ ->
            signInOk = ok
        }
        awaitUntil { signInOk != null }
        assertEquals(true, signInOk)
        assertEquals(googleScope, vm.activeScopeKey.value)
        assertEquals(0.0, vm.monthlyBudget.value, 0.01)
        assertEquals("Google User", vm.userDisplayName.value)
        assertTrue(googleDb.subLedgerDao().getAllSubLedgersList().isEmpty())

        // 3. Sign out from Google — memory state resets cleanly to neutral on Welcome screen
        vm.signOutFromCloud()
        awaitUntil { !vm.isLoggedIn.value && vm.authChoice.value == "none" }
        assertEquals(0.0, vm.monthlyBudget.value, 0.01)
        assertEquals("Admin", vm.userDisplayName.value)

        // 4. Continue as Guest again — budget, display name, sub-ledger, and entry MUST all return
        vm.setAuthChoice("guest")
        advanceUntilIdle()
        assertEquals(12345.0, vm.monthlyBudget.value, 0.01)
        assertEquals("Guest Owner", vm.userDisplayName.value)
        assertEquals(listOf("Guest Folder"), guestDb.subLedgerDao().getAllSubLedgersList().map { it.name })
        assertEquals(1, guestDb.transactionDao().getAllTransactionsList().size)
    }

    @Test
    fun `delayed initial auth listener for same account allows in-flight backup and restore`() = runBlocking {
        val gateway = FakeCloudSyncGateway().apply {
            delayInitialAuthCallback = true
            activeUid = "uid_delayed_same"
            activeEmail = "delayed@example.com"
        }
        val manager = CloudSyncManager(gateway)
        assertFalse("Auth callback has not fired yet", manager.isLoggedIn.value)

        // Firebase auth is already available; capture session before delayed listener fires
        val session = manager.captureActiveSession()
        assertNotNull(session)
        assertEquals("uid_delayed_same", session!!.uid)
        assertTrue(manager.isLoggedIn.value)

        val uploadStarted = CompletableDeferred<Unit>()
        val releaseUpload = CompletableDeferred<Unit>()
        gateway.uploadHandler = { _, _, _, _ ->
            uploadStarted.complete(Unit)
            releaseUpload.await()
        }

        val backupDeferred = async {
            manager.backupToCloud("""{"version":4}""", expectedUid = session.uid, expectedEpoch = session.epoch)
        }
        uploadStarted.await()
        // Delayed listener finally fires for the SAME authenticated account
        gateway.emitAuth("uid_delayed_same", "delayed@example.com")
        releaseUpload.complete(Unit)

        val backupResult = backupDeferred.await()
        assertTrue("Same-account delayed listener must not fail backup", backupResult.isSuccess)
        assertEquals(1, gateway.uploadedPayloads.size)

        // Repeat for restore with delayed listener firing mid-download for the SAME account
        val gateway2 = FakeCloudSyncGateway().apply {
            delayInitialAuthCallback = true
            activeUid = "uid_delayed_same"
            activeEmail = "delayed@example.com"
        }
        val manager2 = CloudSyncManager(gateway2)
        val session2 = manager2.captureActiveSession()!!
        val downloadStarted = CompletableDeferred<Unit>()
        val releaseDownload = CompletableDeferred<Unit>()
        gateway2.downloadHandler = {
            downloadStarted.complete(Unit)
            releaseDownload.await()
            CloudDownloadOutcome.Success("""{"version":4,"transactions":[]}""")
        }

        val restoreDeferred = async {
            manager2.restoreFromCloud(expectedUid = session2.uid, expectedEpoch = session2.epoch)
        }
        downloadStarted.await()
        gateway2.emitAuth("uid_delayed_same", "delayed@example.com")
        releaseDownload.complete(Unit)

        val restoreResult = restoreDeferred.await()
        assertTrue("Same-account delayed listener must not fail restore", restoreResult.isSuccess)
    }

    @Test
    fun `delayed initial auth listener for different account rejects cross-account backup and restore`() = runBlocking {
        val gateway = FakeCloudSyncGateway().apply {
            delayInitialAuthCallback = true
            activeUid = "uid_alpha_delayed"
            activeEmail = "alpha@example.com"
        }
        val manager = CloudSyncManager(gateway)
        val sessionA = manager.captureActiveSession()!!

        val uploadStarted = CompletableDeferred<Unit>()
        val releaseUpload = CompletableDeferred<Unit>()
        gateway.uploadHandler = { _, _, _, _ ->
            uploadStarted.complete(Unit)
            releaseUpload.await()
        }

        val backupDeferred = async {
            manager.backupToCloud("""{"version":4}""", expectedUid = sessionA.uid, expectedEpoch = sessionA.epoch)
        }
        uploadStarted.await()
        // Delayed listener delivers a DIFFERENT account while backup is in flight
        gateway.emitAuth("uid_beta_delayed", "beta@example.com")
        releaseUpload.complete(Unit)

        val backupResult = backupDeferred.await()
        assertTrue(backupResult.isFailure)
        assertTrue(backupResult.exceptionOrNull() is StaleAccountSessionException)
        assertNull("Stale Account A completion must not update Account B lastSyncTime", manager.lastSyncTime.value)
    }
}
