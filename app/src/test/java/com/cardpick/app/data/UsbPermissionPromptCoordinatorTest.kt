package com.cardpick.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class UsbPermissionPromptCoordinatorTest {

    @Test
    fun inFlight_suppressesBothAutoPassiveAndUserExplicit() {
        var now = 1_000L
        val coordinator = UsbPermissionPromptCoordinator(clock = { now })

        assertEquals(
            UsbPromptDecision.ALLOW,
            coordinator.tryBeginPrompt("dev-a", UsbPromptTrigger.AUTO_PASSIVE)
        )
        assertEquals(
            UsbPromptDecision.SUPPRESS_IN_FLIGHT,
            coordinator.tryBeginPrompt("dev-a", UsbPromptTrigger.AUTO_PASSIVE)
        )
        assertEquals(
            UsbPromptDecision.SUPPRESS_IN_FLIGHT,
            coordinator.tryBeginPrompt("dev-a", UsbPromptTrigger.USER_EXPLICIT)
        )

        coordinator.onPromptFinished("dev-a", UsbPromptOutcome.GRANTED)
        now += UsbPermissionPromptCoordinator.GRANTED_COOLDOWN_MS
        assertEquals(
            UsbPromptDecision.ALLOW,
            coordinator.tryBeginPrompt("dev-a", UsbPromptTrigger.AUTO_PASSIVE)
        )
    }

    @Test
    fun denied_silencesAutoPassiveForEntireAttachSession() {
        var now = 10_000L
        val coordinator = UsbPermissionPromptCoordinator(clock = { now })

        assertEquals(
            UsbPromptDecision.ALLOW,
            coordinator.tryBeginPrompt("dev-a", UsbPromptTrigger.AUTO_PASSIVE)
        )
        coordinator.onPromptFinished("dev-a", UsbPromptOutcome.DENIED)

        // Immediately after dialog dismiss (onResume bounce)
        assertEquals(
            UsbPromptDecision.SUPPRESS_DENIED,
            coordinator.tryBeginPrompt("dev-a", UsbPromptTrigger.AUTO_PASSIVE)
        )
        // Even 1 hour later, still silenced for AUTO_PASSIVE in the same attach session
        now += 3_600_000L
        assertEquals(
            UsbPromptDecision.SUPPRESS_DENIED,
            coordinator.tryBeginPrompt("dev-a", UsbPromptTrigger.AUTO_PASSIVE)
        )
    }

    @Test
    fun timedOutAndFailed_imposeFailureCooldownForAutoPassive() {
        var now = 5_000L
        val coordinator = UsbPermissionPromptCoordinator(clock = { now })

        // TIMED_OUT
        assertEquals(
            UsbPromptDecision.ALLOW,
            coordinator.tryBeginPrompt("dev-a", UsbPromptTrigger.AUTO_PASSIVE)
        )
        coordinator.onPromptFinished("dev-a", UsbPromptOutcome.TIMED_OUT)

        assertEquals(
            UsbPromptDecision.SUPPRESS_COOLDOWN,
            coordinator.tryBeginPrompt("dev-a", UsbPromptTrigger.AUTO_PASSIVE)
        )
        now += UsbPermissionPromptCoordinator.FAILURE_COOLDOWN_MS - 1L
        assertEquals(
            UsbPromptDecision.SUPPRESS_COOLDOWN,
            coordinator.tryBeginPrompt("dev-a", UsbPromptTrigger.AUTO_PASSIVE)
        )
        now += 1L
        assertEquals(
            UsbPromptDecision.ALLOW,
            coordinator.tryBeginPrompt("dev-a", UsbPromptTrigger.AUTO_PASSIVE)
        )

        // FAILED
        coordinator.onPromptFinished("dev-a", UsbPromptOutcome.FAILED)
        assertEquals(
            UsbPromptDecision.SUPPRESS_COOLDOWN,
            coordinator.tryBeginPrompt("dev-a", UsbPromptTrigger.AUTO_PASSIVE)
        )
        now += UsbPermissionPromptCoordinator.FAILURE_COOLDOWN_MS
        assertEquals(
            UsbPromptDecision.ALLOW,
            coordinator.tryBeginPrompt("dev-a", UsbPromptTrigger.AUTO_PASSIVE)
        )
    }

    @Test
    fun granted_imposesShortCooldownAgainstSameMomentReentry() {
        var now = 2_000L
        val coordinator = UsbPermissionPromptCoordinator(clock = { now })

        assertEquals(
            UsbPromptDecision.ALLOW,
            coordinator.tryBeginPrompt("dev-a", UsbPromptTrigger.AUTO_PASSIVE)
        )
        coordinator.onPromptFinished("dev-a", UsbPromptOutcome.GRANTED)

        assertEquals(
            UsbPromptDecision.SUPPRESS_COOLDOWN,
            coordinator.tryBeginPrompt("dev-a", UsbPromptTrigger.AUTO_PASSIVE)
        )
        now += UsbPermissionPromptCoordinator.GRANTED_COOLDOWN_MS - 1L
        assertEquals(
            UsbPromptDecision.SUPPRESS_COOLDOWN,
            coordinator.tryBeginPrompt("dev-a", UsbPromptTrigger.AUTO_PASSIVE)
        )
        now += 1L
        assertEquals(
            UsbPromptDecision.ALLOW,
            coordinator.tryBeginPrompt("dev-a", UsbPromptTrigger.AUTO_PASSIVE)
        )
    }

    @Test
    fun userExplicit_penetratesAndClearsDeniedAndCooldown() {
        var now = 1_000L
        val coordinator = UsbPermissionPromptCoordinator(clock = { now })

        // Penetrate DENIED
        assertEquals(
            UsbPromptDecision.ALLOW,
            coordinator.tryBeginPrompt("dev-a", UsbPromptTrigger.AUTO_PASSIVE)
        )
        coordinator.onPromptFinished("dev-a", UsbPromptOutcome.DENIED)
        assertEquals(
            UsbPromptDecision.SUPPRESS_DENIED,
            coordinator.tryBeginPrompt("dev-a", UsbPromptTrigger.AUTO_PASSIVE)
        )
        assertEquals(
            UsbPromptDecision.ALLOW,
            coordinator.tryBeginPrompt("dev-a", UsbPromptTrigger.USER_EXPLICIT)
        )

        // Cancel clears in-flight without restoring DENIED
        coordinator.onPromptCancelled("dev-a")
        assertEquals(
            UsbPromptDecision.ALLOW,
            coordinator.tryBeginPrompt("dev-a", UsbPromptTrigger.AUTO_PASSIVE)
        )

        // Penetrate FAILED cooldown
        coordinator.onPromptFinished("dev-a", UsbPromptOutcome.FAILED)
        now += 500L
        assertEquals(
            UsbPromptDecision.SUPPRESS_COOLDOWN,
            coordinator.tryBeginPrompt("dev-a", UsbPromptTrigger.AUTO_PASSIVE)
        )
        assertEquals(
            UsbPromptDecision.ALLOW,
            coordinator.tryBeginPrompt("dev-a", UsbPromptTrigger.USER_EXPLICIT)
        )
    }

    @Test
    fun physicalDetachAndNewDevice_resetCoordinatorState() {
        val now = 1_000L
        val coordinator = UsbPermissionPromptCoordinator(clock = { now })

        assertEquals(
            UsbPromptDecision.ALLOW,
            coordinator.tryBeginPrompt("dev-a", UsbPromptTrigger.AUTO_PASSIVE)
        )
        coordinator.onPromptFinished("dev-a", UsbPromptOutcome.DENIED)
        assertEquals(
            UsbPromptDecision.SUPPRESS_DENIED,
            coordinator.tryBeginPrompt("dev-a", UsbPromptTrigger.AUTO_PASSIVE)
        )

        // Detaching specific device resets it
        coordinator.onDeviceDetached("dev-a")
        assertEquals(
            UsbPromptDecision.ALLOW,
            coordinator.tryBeginPrompt("dev-a", UsbPromptTrigger.AUTO_PASSIVE)
        )

        // Denied again -> observing a different device clears old device entry
        coordinator.onPromptFinished("dev-a", UsbPromptOutcome.DENIED)
        coordinator.onActiveDeviceObserved("dev-b")
        assertEquals(
            UsbPromptDecision.ALLOW,
            coordinator.tryBeginPrompt("dev-a", UsbPromptTrigger.AUTO_PASSIVE)
        )
        coordinator.onPromptFinished("dev-a", UsbPromptOutcome.DENIED)

        // Detaching all resets everything
        coordinator.onDeviceDetached(null)
        assertEquals(
            UsbPromptDecision.ALLOW,
            coordinator.tryBeginPrompt("dev-a", UsbPromptTrigger.AUTO_PASSIVE)
        )
    }
}
