package com.cardpick.app.data

enum class UsbPromptTrigger {
    USER_EXPLICIT,
    AUTO_PASSIVE
}

enum class UsbPromptOutcome {
    GRANTED,
    DENIED,
    TIMED_OUT,
    FAILED
}

enum class UsbPromptDecision {
    ALLOW,
    SUPPRESS_IN_FLIGHT,
    SUPPRESS_DENIED,
    SUPPRESS_COOLDOWN
}

/**
 * Pure-Kotlin per-device deduplication and cooldown state machine for USB permission prompts.
 *
 * Guarantees:
 * - While a prompt/mount for [deviceKey] is in flight, all new triggers (even [UsbPromptTrigger.USER_EXPLICIT])
 *   are ignored.
 * - [UsbPromptOutcome.DENIED] permanently silences [UsbPromptTrigger.AUTO_PASSIVE] for the current
 *   physical attach session.
 * - [UsbPromptOutcome.TIMED_OUT] and [UsbPromptOutcome.FAILED] impose a 4.5s cooldown on
 *   [UsbPromptTrigger.AUTO_PASSIVE] to neutralize post-dialog `onResume` bounces.
 * - [UsbPromptOutcome.GRANTED] imposes a 1.5s short cooldown against same-moment re-entry from
 *   Intent + Broadcast + `onResume`.
 * - [UsbPromptTrigger.USER_EXPLICIT] immediately penetrates denied/cooldown states and clears them.
 * - Physical detach or observing a different device resets stale state.
 */
class UsbPermissionPromptCoordinator(
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    companion object {
        const val FAILURE_COOLDOWN_MS = 4_500L
        const val GRANTED_COOLDOWN_MS = 1_500L
    }

    private data class DevicePromptState(
        var inFlight: Boolean = false,
        var deniedInSession: Boolean = false,
        var cooldownUntilMs: Long = 0L
    )

    private val states = HashMap<String, DevicePromptState>()

    @Synchronized
    fun tryBeginPrompt(deviceKey: String, trigger: UsbPromptTrigger): UsbPromptDecision {
        val state = states.getOrPut(deviceKey) { DevicePromptState() }
        if (state.inFlight) {
            return UsbPromptDecision.SUPPRESS_IN_FLIGHT
        }
        if (trigger == UsbPromptTrigger.USER_EXPLICIT) {
            state.deniedInSession = false
            state.cooldownUntilMs = 0L
            state.inFlight = true
            return UsbPromptDecision.ALLOW
        }
        if (state.deniedInSession) {
            return UsbPromptDecision.SUPPRESS_DENIED
        }
        if (clock() < state.cooldownUntilMs) {
            return UsbPromptDecision.SUPPRESS_COOLDOWN
        }
        state.inFlight = true
        return UsbPromptDecision.ALLOW
    }

    @Synchronized
    fun onPromptFinished(deviceKey: String, outcome: UsbPromptOutcome) {
        val state = states.getOrPut(deviceKey) { DevicePromptState() }
        state.inFlight = false
        when (outcome) {
            UsbPromptOutcome.GRANTED -> {
                state.deniedInSession = false
                state.cooldownUntilMs = clock() + GRANTED_COOLDOWN_MS
            }
            UsbPromptOutcome.DENIED -> {
                state.deniedInSession = true
                state.cooldownUntilMs = 0L
            }
            UsbPromptOutcome.TIMED_OUT,
            UsbPromptOutcome.FAILED -> {
                state.deniedInSession = false
                state.cooldownUntilMs = clock() + FAILURE_COOLDOWN_MS
            }
        }
    }

    @Synchronized
    fun onPromptCancelled(deviceKey: String) {
        states[deviceKey]?.inFlight = false
    }

    @Synchronized
    fun onDeviceDetached(deviceKey: String?) {
        if (deviceKey == null) {
            states.clear()
        } else {
            states.remove(deviceKey)
        }
    }

    @Synchronized
    fun onActiveDeviceObserved(currentDeviceKey: String?) {
        if (currentDeviceKey == null) {
            states.clear()
            return
        }
        val iter = states.keys.iterator()
        while (iter.hasNext()) {
            if (iter.next() != currentDeviceKey) {
                iter.remove()
            }
        }
    }
}
