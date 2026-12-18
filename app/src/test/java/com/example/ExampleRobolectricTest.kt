package com.example

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.ui.viewmodel.CscViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
  fun `cscViewModel initializes cleanly without NPE`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val vm = CscViewModel(app)
    assertNotNull(vm.activeScopeKey.value)
    assertEquals("", vm.txSearchQuery.value)
    assertEquals("", vm.customerSearchQuery.value)
  }
}
