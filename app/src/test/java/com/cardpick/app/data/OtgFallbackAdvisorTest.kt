package com.cardpick.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class OtgFallbackAdvisorTest {

    @Test
    fun `mount timeout triggers at 5 seconds only with all files access and resets after detach`() {
        var now = 10_000L
        val advisor = OtgFallbackAdvisor(clock = { now })
        val dev = "0x05E3:0x0747:/dev/bus/usb/002/002"

        advisor.onUsbAttached(dev)

        // Before 5s -> no recommendation
        now += 4_999L
        assertNull(
            advisor.onMountTimeoutCheck(
                deviceKey = dev,
                hasAllFilesAccess = true,
                isClaimingOrActive = false,
                isDirectDriveEnabled = false
            )
        )

        // At 5s without all-files permission -> no recommendation
        now += 1L
        assertNull(
            advisor.onMountTimeoutCheck(
                deviceKey = dev,
                hasAllFilesAccess = false,
                isClaimingOrActive = false,
                isDirectDriveEnabled = false
            )
        )

        // At 5s with all-files permission -> triggers MOUNT_TIMEOUT
        val rec = advisor.onMountTimeoutCheck(
            deviceKey = dev,
            hasAllFilesAccess = true,
            isClaimingOrActive = false,
            isDirectDriveEnabled = false
        )
        assertNotNull(rec)
        assertEquals(OtgFallbackReason.MOUNT_TIMEOUT, rec!!.reason)

        // Second check in same session -> suppressed (at most once per plug-in session)
        assertNull(
            advisor.onVolumeRemoved(
                deviceKey = dev,
                usbStillOnline = true,
                isClaimingOrActive = false,
                isDirectDriveEnabled = false
            )
        )

        // Detach resets session -> next plug-in can recommend again
        advisor.onUsbDetached(dev)
        now += 1_000L
        advisor.onUsbAttached(dev)
        now += 5_000L
        val second = advisor.onMountTimeoutCheck(
            deviceKey = dev,
            hasAllFilesAccess = true,
            isClaimingOrActive = false,
            isDirectDriveEnabled = false
        )
        assertNotNull(second)
        assertEquals(OtgFallbackReason.MOUNT_TIMEOUT, second!!.reason)
    }

    @Test
    fun `volume mounted cancels mount timeout`() {
        var now = 1_000L
        val advisor = OtgFallbackAdvisor(clock = { now })
        val dev = "dev1"

        advisor.onUsbAttached(dev)
        now += 1_200L
        advisor.onVolumeMounted(dev)
        now += 10_000L

        assertNull(
            advisor.onMountTimeoutCheck(
                deviceKey = dev,
                hasAllFilesAccess = true,
                isClaimingOrActive = false,
                isDirectDriveEnabled = false
            )
        )
    }

    @Test
    fun `claiming or direct drive enabled suppresses all recommendations`() {
        var now = 1_000L
        val advisor = OtgFallbackAdvisor(clock = { now })
        val dev = "dev1"

        advisor.onUsbAttached(dev)
        now += 6_000L

        assertNull(
            advisor.onVolumeRemoved(
                deviceKey = dev,
                usbStillOnline = true,
                isClaimingOrActive = true,
                isDirectDriveEnabled = false
            )
        )
        assertNull(
            advisor.onVolumeRemoved(
                deviceKey = dev,
                usbStillOnline = true,
                isClaimingOrActive = false,
                isDirectDriveEnabled = true
            )
        )
        assertNull(
            advisor.onVolumeUnmountable(
                deviceKey = dev,
                hasAllFilesAccess = true,
                isClaimingOrActive = true,
                isDirectDriveEnabled = false
            )
        )
    }

    @Test
    fun `intentional system eject suppresses drop recommendation while unexpected drop triggers`() {
        var now = 1_000L
        val advisor = OtgFallbackAdvisor(clock = { now })
        val dev = "dev1"

        advisor.onUsbAttached(dev)
        advisor.onVolumeEjected(dev)
        now += 500L
        assertNull(
            advisor.onVolumeRemoved(
                deviceKey = dev,
                usbStillOnline = true,
                isClaimingOrActive = false,
                isDirectDriveEnabled = false
            )
        )

        // Fresh attach without eject -> unexpected drop while USB online triggers
        advisor.onUsbDetached(dev)
        now += 2_000L
        advisor.onUsbAttached(dev)
        val rec = advisor.onVolumeRemoved(
            deviceKey = dev,
            usbStillOnline = true,
            isClaimingOrActive = false,
            isDirectDriveEnabled = false
        )
        assertNotNull(rec)
        assertEquals(OtgFallbackReason.UNEXPECTED_DROP, rec!!.reason)
    }

    @Test
    fun `empty rescan while mounted triggers only when previously non-empty`() {
        val advisor = OtgFallbackAdvisor()
        val dev = "dev1"
        val vol = "/storage/1234-5678/DCIM"

        // Empty card on first scan -> no false alarm
        assertNull(
            advisor.onDirectoryScanned(
                deviceKey = dev,
                volumePath = vol,
                photoCount = 0,
                isVolumeStillMounted = true,
                isDirectDriveEnabled = false
            )
        )

        // Card has 42 photos
        assertNull(
            advisor.onDirectoryScanned(
                deviceKey = dev,
                volumePath = vol,
                photoCount = 42,
                isVolumeStillMounted = true,
                isDirectDriveEnabled = false
            )
        )

        // Suddenly scans 0 while still mounted -> zombie FUSE mount!
        val rec = advisor.onDirectoryScanned(
            deviceKey = dev,
            volumePath = vol,
            photoCount = 0,
            isVolumeStillMounted = true,
            isDirectDriveEnabled = false
        )
        assertNotNull(rec)
        assertEquals(OtgFallbackReason.EMPTY_RESCAN, rec!!.reason)
    }

    @Test
    fun `read anomaly requires 2 hits strictly on file scheme`() {
        val advisor = OtgFallbackAdvisor()
        val dev = "dev1"

        // Non-file scheme (e.g. content:// or usbdirect://) ignored
        assertNull(advisor.onReadAnomaly(dev, isFileScheme = false, isDirectDriveEnabled = false))
        assertNull(advisor.onReadAnomaly(dev, isFileScheme = false, isDirectDriveEnabled = false))

        // First file:// hit does not trigger yet
        assertNull(advisor.onReadAnomaly(dev, isFileScheme = true, isDirectDriveEnabled = false))

        // Second file:// hit triggers READ_ANOMALY
        val rec = advisor.onReadAnomaly(dev, isFileScheme = true, isDirectDriveEnabled = false)
        assertNotNull(rec)
        assertEquals(OtgFallbackReason.READ_ANOMALY, rec!!.reason)
    }
}
