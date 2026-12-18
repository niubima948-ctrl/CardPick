package com.cardpick.app.data

enum class OtgFallbackReason {
    MOUNT_TIMEOUT,
    VOLUME_UNMOUNTABLE,
    UNEXPECTED_DROP,
    EMPTY_RESCAN,
    READ_ANOMALY
}

data class OtgFallbackRecommendation(
    val deviceKey: String,
    val reason: OtgFallbackReason
)

/**
 * Pure Kotlin state machine for passive, low-noise USB Direct-Drive fallback recommendations
 * when `enableUsbDirectDrive == false`.
 *
 * Anti-false-positive guarantees:
 * - Never triggers when USB Direct-Drive is already enabled or claiming/active/in internal handoff.
 * - Never triggers mount timeout unless All Files Access is granted.
 * - Ignores user-initiated system EJECT (`ACTION_MEDIA_EJECT`) followed by unmount/unplug.
 * - Counts read anomalies strictly on the OS `file://` path (threshold >= 2).
 * - Emits AT MOST ONCE per [deviceKey] per physical plug-in session; resets upon USB detach.
 */
class OtgFallbackAdvisor(
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    companion object {
        const val MOUNT_TIMEOUT_MS = 5_000L
        const val EJECT_GRACE_WINDOW_MS = 10_000L
        const val READ_ANOMALY_THRESHOLD = 2
    }

    private data class DeviceSession(
        var attachedAtMs: Long,
        var volumeMounted: Boolean = false,
        var ejectedAtMs: Long? = null,
        var readAnomalyCount: Int = 0
    )

    private val sessions = HashMap<String, DeviceSession>()
    private val recommendedDevices = HashSet<String>()
    private val lastNonZeroCountByVolume = HashMap<String, Int>()

    @Synchronized
    fun onUsbAttached(deviceKey: String) {
        val now = clock()
        sessions[deviceKey] = DeviceSession(attachedAtMs = now)
    }

    @Synchronized
    fun onUsbDetached(deviceKey: String?) {
        if (deviceKey == null) {
            sessions.clear()
            recommendedDevices.clear()
            lastNonZeroCountByVolume.clear()
        } else {
            sessions.remove(deviceKey)
            recommendedDevices.remove(deviceKey)
            // Also clear volume counts when the only/active USB device detaches
            if (sessions.isEmpty()) {
                lastNonZeroCountByVolume.clear()
            }
        }
    }

    @Synchronized
    fun onVolumeMounted(deviceKey: String) {
        val session = sessions.getOrPut(deviceKey) { DeviceSession(attachedAtMs = clock()) }
        session.volumeMounted = true
        session.ejectedAtMs = null
    }

    @Synchronized
    fun onVolumeEjected(deviceKey: String) {
        val session = sessions.getOrPut(deviceKey) { DeviceSession(attachedAtMs = clock()) }
        session.ejectedAtMs = clock()
    }

    @Synchronized
    fun onVolumeUnmountable(
        deviceKey: String,
        hasAllFilesAccess: Boolean,
        isClaimingOrActive: Boolean,
        isDirectDriveEnabled: Boolean
    ): OtgFallbackRecommendation? {
        if (isDirectDriveEnabled || isClaimingOrActive || !hasAllFilesAccess) return null
        return emitOnce(deviceKey, OtgFallbackReason.VOLUME_UNMOUNTABLE)
    }

    @Synchronized
    fun onMountTimeoutCheck(
        deviceKey: String,
        hasAllFilesAccess: Boolean,
        isClaimingOrActive: Boolean,
        isDirectDriveEnabled: Boolean
    ): OtgFallbackRecommendation? {
        if (isDirectDriveEnabled || isClaimingOrActive || !hasAllFilesAccess) return null
        val session = sessions[deviceKey] ?: return null
        if (session.volumeMounted) return null
        if (clock() - session.attachedAtMs < MOUNT_TIMEOUT_MS) return null
        return emitOnce(deviceKey, OtgFallbackReason.MOUNT_TIMEOUT)
    }

    @Synchronized
    fun onVolumeRemoved(
        deviceKey: String,
        usbStillOnline: Boolean,
        isClaimingOrActive: Boolean,
        isDirectDriveEnabled: Boolean
    ): OtgFallbackRecommendation? {
        if (isDirectDriveEnabled || isClaimingOrActive || !usbStillOnline) return null
        val session = sessions[deviceKey]
        val ejectedAt = session?.ejectedAtMs
        if (ejectedAt != null && (clock() - ejectedAt) <= EJECT_GRACE_WINDOW_MS) {
            return null
        }
        return emitOnce(deviceKey, OtgFallbackReason.UNEXPECTED_DROP)
    }

    @Synchronized
    fun onDirectoryScanned(
        deviceKey: String,
        volumePath: String,
        photoCount: Int,
        isVolumeStillMounted: Boolean,
        isDirectDriveEnabled: Boolean,
        isClaimingOrActive: Boolean = false
    ): OtgFallbackRecommendation? {
        if (isDirectDriveEnabled || isClaimingOrActive) return null
        val prevCount = lastNonZeroCountByVolume[volumePath] ?: 0
        if (photoCount > 0) {
            lastNonZeroCountByVolume[volumePath] = photoCount
            val session = sessions.getOrPut(deviceKey) { DeviceSession(attachedAtMs = clock()) }
            session.volumeMounted = true
            return null
        }
        if (photoCount == 0 && prevCount > 0 && isVolumeStillMounted) {
            return emitOnce(deviceKey, OtgFallbackReason.EMPTY_RESCAN)
        }
        return null
    }

    @Synchronized
    fun onReadAnomaly(
        deviceKey: String,
        isFileScheme: Boolean,
        isDirectDriveEnabled: Boolean,
        isClaimingOrActive: Boolean = false
    ): OtgFallbackRecommendation? {
        if (!isFileScheme || isDirectDriveEnabled || isClaimingOrActive) return null
        val session = sessions.getOrPut(deviceKey) { DeviceSession(attachedAtMs = clock()) }
        session.readAnomalyCount += 1
        if (session.readAnomalyCount >= READ_ANOMALY_THRESHOLD) {
            return emitOnce(deviceKey, OtgFallbackReason.READ_ANOMALY)
        }
        return null
    }

    private fun emitOnce(deviceKey: String, reason: OtgFallbackReason): OtgFallbackRecommendation? {
        if (!recommendedDevices.add(deviceKey)) return null
        return OtgFallbackRecommendation(deviceKey = deviceKey, reason = reason)
    }
}
