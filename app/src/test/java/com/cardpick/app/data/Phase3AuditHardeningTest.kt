package com.cardpick.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.FileNotFoundException

/**
 * Phase 3 & code-review regression tests exercising real production helpers:
 * - OPT-1: UsbDirectDriveManager.pruneStaleNodesForDirtyDir (direct-child eviction + deleted-subdir cascade)
 * - Blocker 1: runSafFreeSpaceCheckBestEffort (ignores FileNotFoundException / UnsupportedOperationException,
 *   throws InsufficientSafSpaceException only when available bytes are confirmed below requiredBytes)
 * - Blocker 2: extractVolumeIdFromSafDocId & extractVolumeIdFromMountPath
 */
class Phase3AuditHardeningTest {

    private fun node(
        relPath: String,
        isDir: Boolean = false,
        size: Long = 1024L
    ): UsbFsNode = UsbFsNode(
        name = relPath.substringAfterLast('/'),
        relativePath = relPath,
        isDirectory = isDir,
        sizeBytes = if (isDir) 0L else size,
        lastModifiedMillis = 0L,
        firstCluster = 2L,
        noFatChain = true
    )

    @Test
    fun opt1_pruneStaleNodesForDirtyDir_evictsOnlyDirectChildrenAndKeepsSiblingDirs() {
        val map = linkedMapOf(
            "DCIM" to node("DCIM", isDir = true),
            "DCIM/100MSDCF" to node("DCIM/100MSDCF", isDir = true),
            "DCIM/100MSDCF/DSC00001.JPG" to node("DCIM/100MSDCF/DSC00001.JPG"),
            "DCIM/100MSDCF/DSC00002.JPG" to node("DCIM/100MSDCF/DSC00002.JPG"),
            "DCIM/100MSDCF/SUB" to node("DCIM/100MSDCF/SUB", isDir = true),
            "DCIM/100MSDCF/SUB/NESTED.JPG" to node("DCIM/100MSDCF/SUB/NESTED.JPG"),
            "DCIM/101MSDCF/DSC00099.JPG" to node("DCIM/101MSDCF/DSC00099.JPG")
        )

        val refreshed = listOf(
            node("DCIM/100MSDCF/DSC00001.JPG"),
            node("DCIM/100MSDCF/DSC00001.XMP", size = 512L),
            node("DCIM/100MSDCF/SUB", isDir = true)
        )
        UsbDirectDriveManager.pruneStaleNodesForDirtyDir(map, "/DCIM/100MSDCF/", refreshed)

        assertTrue("DCIM/100MSDCF/DSC00001.JPG" in map)
        assertTrue("DCIM/100MSDCF/DSC00001.XMP" in map)
        assertFalse("DCIM/100MSDCF/DSC00002.JPG" in map)
        assertTrue("DCIM/100MSDCF/SUB/NESTED.JPG" in map)
        assertTrue("DCIM/101MSDCF/DSC00099.JPG" in map)
    }

    @Test
    fun opt1_pruneStaleNodesForDirtyDir_cascadesRemovalOfDeletedSubdirectoryDescendants() {
        val map = linkedMapOf(
            "DCIM" to node("DCIM", isDir = true),
            "DCIM/100MSDCF" to node("DCIM/100MSDCF", isDir = true),
            "DCIM/100MSDCF/DSC00001.JPG" to node("DCIM/100MSDCF/DSC00001.JPG"),
            "DCIM/100MSDCF/DEEP/NESTED.JPG" to node("DCIM/100MSDCF/DEEP/NESTED.JPG"),
            "DCIM/101MSDCF" to node("DCIM/101MSDCF", isDir = true),
            "DCIM/101MSDCF/DSC00099.JPG" to node("DCIM/101MSDCF/DSC00099.JPG")
        )

        // 100MSDCF was deleted/renamed, only 101MSDCF remains under DCIM
        val refreshed = listOf(node("DCIM/101MSDCF", isDir = true))
        UsbDirectDriveManager.pruneStaleNodesForDirtyDir(map, "DCIM", refreshed)

        assertFalse("DCIM/100MSDCF" in map)
        assertFalse("DCIM/100MSDCF/DSC00001.JPG" in map)
        assertFalse("DCIM/100MSDCF/DEEP/NESTED.JPG" in map)
        assertTrue("DCIM/101MSDCF" in map)
        assertTrue("DCIM/101MSDCF/DSC00099.JPG" in map)
    }

    @Test
    fun safFreeSpaceCheck_ignoresDirectoryFileNotFoundExceptionAndThrowsOnlyOnInsufficientSpace() {
        // Android ExternalStorageProvider throws FileNotFoundException on directory URIs: must be ignored
        runSafFreeSpaceCheckBestEffort(requiredBytes = 4096L) {
            throw FileNotFoundException("Not a file: directory URI")
        }

        // UnsupportedOperationException / SecurityException must also be ignored
        runSafFreeSpaceCheckBestEffort(requiredBytes = 4096L) {
            throw UnsupportedOperationException("statvfs unsupported")
        }

        // Unpopulated statvfs (null) passes cleanly
        runSafFreeSpaceCheckBestEffort(requiredBytes = 4096L) { null }

        // Sufficient space passes cleanly
        runSafFreeSpaceCheckBestEffort(requiredBytes = 4096L) { 65536L }

        // Confirmed 0 free bytes must also throw InsufficientSafSpaceException
        try {
            runSafFreeSpaceCheckBestEffort(requiredBytes = 4096L) { 0L }
            fail("Expected InsufficientSafSpaceException when available bytes == 0")
        } catch (expected: InsufficientSafSpaceException) {
            assertTrue(expected.message.orEmpty().contains("可用空间不足"))
        }

        // Confirmed insufficient positive free space must throw InsufficientSafSpaceException
        try {
            runSafFreeSpaceCheckBestEffort(requiredBytes = 4096L) { 1024L }
            fail("Expected InsufficientSafSpaceException when available bytes < requiredBytes")
        } catch (expected: InsufficientSafSpaceException) {
            assertTrue(expected.message.orEmpty().contains("可用空间不足"))
        }
    }

    @Test
    fun volumeIdExtraction_parsesSafDocIdsAndRemovableMountPathsAccurately() {
        assertEquals("9016-4EF8", extractVolumeIdFromSafDocId("9016-4EF8:DCIM/100MSDCF"))
        assertEquals("9016-4EF8", extractVolumeIdFromSafDocId("9016-4EF8:"))
        assertNull(extractVolumeIdFromSafDocId("primary:DCIM"))
        assertNull(extractVolumeIdFromSafDocId(""))
        assertNull(extractVolumeIdFromSafDocId(null))

        assertEquals("9016-4EF8", extractVolumeIdFromMountPath("/storage/9016-4EF8/DCIM/100MSDCF"))
        assertEquals("9016-4EF8", extractVolumeIdFromMountPath("/storage/9016-4EF8"))
        assertNull(extractVolumeIdFromMountPath("/storage/emulated/0/DCIM"))
        assertEquals("SD_CARD_A", extractVolumeIdFromMountPath("/mnt/media_rw/SD_CARD_A/DCIM"))
    }

    @Test
    fun a7cPluginUpdater_readBoundedBytes_enforcesExactAndOverflowLimits() {
        val exact = ByteArray(1024) { (it % 127).toByte() }
        val readExact = A7cPluginUpdater.readBoundedBytes(java.io.ByteArrayInputStream(exact), maxBytes = 1024)
        assertEquals(1024, readExact.size)

        val overflow = ByteArray(1025) { 0x5A }
        try {
            A7cPluginUpdater.readBoundedBytes(java.io.ByteArrayInputStream(overflow), maxBytes = 1024)
            fail("Expected IOException when stream exceeds maxBytes")
        } catch (expected: java.io.IOException) {
            assertTrue(expected.message.orEmpty().contains("1024"))
        }

        // Verify configured constants match audit requirements (1 MiB manifests, 16 MiB zips)
        assertEquals(1 * 1024 * 1024, A7cPluginUpdater.MAX_MANIFEST_BYTES)
        assertEquals(16 * 1024 * 1024, A7cPluginUpdater.MAX_ZIP_BYTES)
    }
}
