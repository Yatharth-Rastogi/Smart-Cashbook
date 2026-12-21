package com.example

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.repository.CloudSyncManager
import com.example.ui.viewmodel.CscViewModel
import com.example.utils.AuthHelper
import com.example.utils.FirebaseInitHelper
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.FirebaseFirestore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("Smart CashBook", appName)
  }

  @Test
  fun `firebase targets standard default database and preserves project and auth config`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val customDbResId = context.resources.getIdentifier(
      "firestore_database_id",
      "string",
      context.packageName
    )
    assertEquals(0, customDbResId)

    assertTrue(FirebaseInitHelper.ensureInitialized(context))
    assertEquals("expense-tracker-mobile-a-2e34e", FirebaseApp.getInstance().options.projectId)
    assertSame(FirebaseFirestore.getInstance(), FirebaseFirestore.getInstance("(default)"))
    assertTrue(AuthHelper.resolveWebClientId(context).isNotBlank())

    val syncManager = CloudSyncManager(context)
    assertNotNull(syncManager.syncStatus.value)
  }

  @Test
  fun `cscViewModel initializes cleanly without NPE`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val vm = CscViewModel(app)
    assertNotNull(vm.activeScopeKey.value)
    assertEquals("", vm.txSearchQuery.value)
    assertEquals("", vm.customerSearchQuery.value)
  }
}
