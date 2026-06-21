package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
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
    assertEquals("Device Settings", appName)
  }

  @Test
  fun `verify pin verification logic`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val prefs = DeviceSettingsPrefs(context)
    
    // Set explicit pins for test validation
    prefs.realPin = "1111"
    prefs.duressPin = "2222"
    prefs.emergencyNumber = "555666777"

    // Set state and submit real pin
    SosPendingManager.resetToIdle()
    val isRealPinCorrect = SosPendingManager.submitPin(context, "1111")
    assertTrue(isRealPinCorrect)
    assertEquals(SosState.CANCELLED_BY_REAL_PIN, SosPendingManager.state.value)

    // Reset and submit duress pin
    SosPendingManager.resetToIdle()
    val isDuressPinCorrect = SosPendingManager.submitPin(context, "2222")
    assertTrue(isDuressPinCorrect)
    assertEquals(SosState.TRIGGERED_BY_DURESS_PIN, SosPendingManager.state.value)

    // Reset and verify wrong pin returns false and leaves state unaltered
    SosPendingManager.resetToIdle()
    val isWrongPinCorrect = SosPendingManager.submitPin(context, "9999")
    assertFalse(isWrongPinCorrect)
    assertEquals(SosState.IDLE, SosPendingManager.state.value)
  }

  @Test
  fun `verify LocationHelper standard coordinates values`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val result = LocationHelper.getOfflineLocation(context)
    
    // In unconfigured Robolectric test environment, cached GPS coordinates are empty, so it returns null
    org.junit.Assert.assertNull(result)
  }
}
