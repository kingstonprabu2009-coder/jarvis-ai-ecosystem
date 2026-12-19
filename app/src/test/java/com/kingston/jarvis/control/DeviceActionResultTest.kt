package com.kingston.jarvis.control

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceActionResultTest {
    @Test fun acceptedMessageAloneDoesNotCountAsVerifiedCompletion() {
        val result = DeviceActionResult("Android accepted the request; result not verified.")
        assertFalse(result.verified)
    }

    @Test fun explicitVerificationIsRequiredForCompletedTaskStep() {
        val result = DeviceActionResult("OK", verified = true)
        assertTrue(result.verified)
    }

    @Test fun stopSessionCannotBeMistakenForVerifiedTaskCompletion() {
        val result = DeviceActionResult("Stopping the Live session.", stopSession = true)
        assertFalse(result.verified)
    }

    @Test fun acceptedAppLaunchIsNotForegroundVerification() {
        val result = DeviceActionResult("Android accepted the app-open request; foreground state is not verified.")
        assertFalse(result.verified)
    }

    @Test fun acceptedAccessibilityTapIsNotResultingScreenVerification() {
        val result = DeviceActionResult("Android accepted the tap; resulting screen state is not yet verified.")
        assertFalse(result.verified)
    }
}
