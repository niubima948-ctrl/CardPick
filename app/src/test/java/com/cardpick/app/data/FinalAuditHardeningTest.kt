package com.cardpick.app.data

import com.cardpick.app.ui.CardPickUiState
import com.cardpick.app.ui.CardWriteAnchor
import com.cardpick.app.ui.isCardWriteAnchorStillValid
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException

/**
 * Final blind-audit closure regression tests:
 * - P2-1: CardWriteAnchor validation across USB direct sessionId/volumeId and system/SAF card swaps
 * - P2-2: UsbDirectDriveManager stale sessionId URI rejection (openRandomAccess / openInputStream)
 * - P3-1: XmpRatingStore SAF MIME ("application/octet-stream") & auto-appended .xml suffix guard
 * - P3-3: A7cAssetLibraryStore bounded reading against oversized files
 */
class FinalAuditHardeningTest {

    private fun fileNode(relPath: String, isDir: Boolean = false): UsbFsNode = UsbFsNode(
        name = relPath.substringAfterLast('/'),
        relativePath = relPath,
        isDirectory = isDir,
        sizeBytes = if (isDir) 0L else 4096L,
        lastModifiedMillis = 0L,
        firstCluster = 3L,
        noFatChain = true
    )

    @Test
    fun p2_2_usbDirectDriveManager_rejectsStaleSessionIdUriAndAllowsCurrentSession() {
        val relPath = "DCIM/100MSDCF/DSC00001.JPG"
        val nodes = mapOf(
            "DCIM/100MSDCF" to fileNode("DCIM/100MSDCF", isDir = true),
            relPath to fileNode(relPath, isDir = false)
        )

        // Same sessionId resolves the file node
        val matched = UsbDirectDriveManager.resolveNodeForSession(
            uriScheme = UsbDirectDriveManager.URI_SCHEME,
            uriAuthority = "2",
            relPath = relPath,
            activeSessionId = 2L,
            nodesByRelPath = nodes
        )
        assertNotNull(matched)
        assertEquals(relPath, matched?.relativePath)

        // Stale sessionId (from card A = session 1) must be rejected when card B = session 2 is active
        val stale = UsbDirectDriveManager.resolveNodeForSession(
            uriScheme = UsbDirectDriveManager.URI_SCHEME,
            uriAuthority = "1",
            relPath = relPath,
            activeSessionId = 2L,
            nodesByRelPath = nodes
        )
        assertNull(stale)

        // Wrong scheme or directory node must also return null
        assertNull(
            UsbDirectDriveManager.resolveNodeForSession(
                uriScheme = "file",
                uriAuthority = "2",
                relPath = relPath,
                activeSessionId = 2L,
                nodesByRelPath = nodes
            )
        )
        assertNull(
            UsbDirectDriveManager.resolveNodeForSession(
                uriScheme = UsbDirectDriveManager.URI_SCHEME,
                uriAuthority = "2",
                relPath = "DCIM/100MSDCF",
                activeSessionId = 2L,
                nodesByRelPath = nodes
            )
        )
    }

    @Test
    fun p2_1_cardWriteAnchor_directModeDetectsSessionOrVolumeSwap() {
        val directState = CardPickUiState(isUsbDirectActive = true)
        val anchor = CardWriteAnchor(
            isUsbDirectActive = true,
            directSessionId = 10L,
            directVolumeId = "9016-4EF8",
            autoDirPath = null,
            treeUriString = null
        )

        // Unchanged card & session -> valid
        assertTrue(
            isCardWriteAnchorStillValid(
                anchor = anchor,
                currentState = directState,
                currentDirectSessionId = 10L,
                currentDirectVolumeId = "9016-4EF8"
            )
        )

        // Card swapped during async download -> new sessionId -> rejected
        assertFalse(
            isCardWriteAnchorStillValid(
                anchor = anchor,
                currentState = directState,
                currentDirectSessionId = 11L,
                currentDirectVolumeId = "9016-4EF8"
            )
        )

        // VolumeId changed -> rejected
        assertFalse(
            isCardWriteAnchorStillValid(
                anchor = anchor,
                currentState = directState,
                currentDirectSessionId = 10L,
                currentDirectVolumeId = "ABCD-1234"
            )
        )

        // Card unplugged (session == null) -> rejected
        assertFalse(
            isCardWriteAnchorStillValid(
                anchor = anchor,
                currentState = directState,
                currentDirectSessionId = null,
                currentDirectVolumeId = null
            )
        )

        // Mode switched from direct to system -> rejected
        assertFalse(
            isCardWriteAnchorStillValid(
                anchor = anchor,
                currentState = CardPickUiState(isUsbDirectActive = false, autoDir = File("/storage/9016-4EF8")),
                currentDirectSessionId = 10L,
                currentDirectVolumeId = "9016-4EF8"
            )
        )
    }

    @Test
    fun p2_1_cardWriteAnchor_systemFileModeDetectsCardDirectorySwap() {
        val cardADir = File("/storage/1111-2222")
        val cardBDir = File("/storage/3333-4444")
        val anchor = CardWriteAnchor(
            isUsbDirectActive = false,
            directSessionId = null,
            directVolumeId = null,
            autoDirPath = cardADir.absolutePath,
            treeUriString = null
        )

        assertTrue(
            isCardWriteAnchorStillValid(
                anchor = anchor,
                currentState = CardPickUiState(isUsbDirectActive = false, autoDir = cardADir),
                currentDirectSessionId = null,
                currentDirectVolumeId = null
            )
        )
        assertFalse(
            isCardWriteAnchorStillValid(
                anchor = anchor,
                currentState = CardPickUiState(isUsbDirectActive = false, autoDir = cardBDir),
                currentDirectSessionId = null,
                currentDirectVolumeId = null
            )
        )
        assertFalse(
            isCardWriteAnchorStillValid(
                anchor = anchor,
                currentState = CardPickUiState(isUsbDirectActive = false, autoDir = null),
                currentDirectSessionId = null,
                currentDirectVolumeId = null
            )
        )

        // SAF treeUri swap / detach must also be rejected
        val safAnchor = CardWriteAnchor(
            isUsbDirectActive = false,
            directSessionId = null,
            directVolumeId = null,
            autoDirPath = null,
            treeUriString = "content://com.android.externalstorage.documents/tree/1111-2222%3A"
        )
        assertTrue(
            isCardWriteAnchorStillValid(
                anchor = safAnchor,
                currentState = CardPickUiState(isUsbDirectActive = false),
                currentDirectSessionId = null,
                currentDirectVolumeId = null,
                currentTreeUriString = "content://com.android.externalstorage.documents/tree/1111-2222%3A"
            )
        )
        assertFalse(
            isCardWriteAnchorStillValid(
                anchor = safAnchor,
                currentState = CardPickUiState(isUsbDirectActive = false),
                currentDirectSessionId = null,
                currentDirectVolumeId = null,
                currentTreeUriString = "content://com.android.externalstorage.documents/tree/3333-4444%3A"
            )
        )
        assertFalse(
            isCardWriteAnchorStillValid(
                anchor = safAnchor,
                currentState = CardPickUiState(isUsbDirectActive = false),
                currentDirectSessionId = null,
                currentDirectVolumeId = null,
                currentTreeUriString = null
            )
        )
    }

    @Test
    fun p3_3_assetLibraryStore_boundedReadRejectsOversizedFileAndStream() {
        val max = A7cPluginProtocol.MAX_ZVC_BYTES
        val validBytes = ByteArray(1024) { (it % 251).toByte() }
        val readValid = A7cAssetLibraryStore.readBoundedStreamBytes(
            ByteArrayInputStream(validBytes),
            displayName = "look_ok.bin",
            maxBytes = max
        )
        assertArrayEquals(validBytes, readValid)

        // Stream exceeding MAX_ZVC_BYTES must throw IOException before OOM
        val oversizedStream = ByteArrayInputStream(ByteArray(max + 1))
        try {
            A7cAssetLibraryStore.readBoundedStreamBytes(
                oversizedStream,
                displayName = "fake_huge.bin",
                maxBytes = max
            )
            fail("Expected IOException for oversized stream")
        } catch (expected: IOException) {
            assertTrue(expected.message.orEmpty().contains("素材文件过大"))
        }

        // File exceeding MAX_ZVC_BYTES must also be rejected immediately
        val tmp = File.createTempFile("cardpick_oversized_", ".bin")
        try {
            tmp.writeBytes(ByteArray(max + 1))
            try {
                A7cAssetLibraryStore.readBoundedFileBytes(tmp, "fake_huge.bin", maxBytes = max)
                fail("Expected IOException for oversized file")
            } catch (expected: IOException) {
                assertTrue(expected.message.orEmpty().contains("素材文件过大"))
            }
        } finally {
            tmp.delete()
        }

        // Generic I/O failure on stream must NOT be misreported as oversized file
        val brokenStream = object : java.io.InputStream() {
            override fun read(): Int = throw IOException("SAF permission revoked")
            override fun read(b: ByteArray, off: Int, len: Int): Int = throw IOException("SAF permission revoked")
        }
        try {
            A7cAssetLibraryStore.readBoundedStreamBytes(
                brokenStream,
                displayName = "look_ok.bin",
                maxBytes = max
            )
            fail("Expected IOException for broken stream")
        } catch (expected: IOException) {
            assertFalse(expected.message.orEmpty().contains("素材文件过大"))
            assertTrue(expected.message.orEmpty().contains("读取素材文件失败"))
        }
    }

    @Test
    fun p3_1_xmpRatingStore_safCreateUsesOctetStreamAndGuardsAutoAppendedXmlSuffix() {
        assertEquals("application/octet-stream", XmpRatingStore.SAF_XMP_MIME_TYPE)
        assertTrue(XmpRatingStore.isValidSafXmpDisplayName("DSC00001.xmp", "DSC00001.xmp"))
        assertTrue(XmpRatingStore.isValidSafXmpDisplayName("DSC00001.XMP", "DSC00001.xmp"))
        assertFalse(XmpRatingStore.isValidSafXmpDisplayName("DSC00001.xmp.xml", "DSC00001.xmp"))

        // Case 1: Provider honors exact filename -> succeeds directly
        var usedMime = ""
        val okRes = XmpRatingStore.createVerifiedSafXmpDocument(
            targetName = "DSC00001.xmp",
            createDocument = { mime, name ->
                usedMime = mime
                "doc://$name"
            },
            queryDisplayName = { "DSC00001.xmp" },
            renameDocument = { _, _ -> fail("Should not rename when display name matches"); null },
            deleteDocument = { fail("Should not delete when display name matches") }
        )
        assertEquals("application/octet-stream", usedMime)
        assertEquals("doc://DSC00001.xmp", okRes.getOrNull())

        // Case 2: Provider appends .xml, rename succeeds -> returns renamed doc
        val renamedRes = XmpRatingStore.createVerifiedSafXmpDocument(
            targetName = "DSC00001.xmp",
            createDocument = { _, _ -> "doc://DSC00001.xmp.xml" },
            queryDisplayName = { doc -> doc.removePrefix("doc://") },
            renameDocument = { _, newName -> "doc://$newName" },
            deleteDocument = { fail("Should not delete when rename succeeds") }
        )
        assertEquals("doc://DSC00001.xmp", renamedRes.getOrNull())

        // Case 3: Provider appends .xml and rename fails -> deletes broken file and returns failure
        var deletedDoc: String? = null
        val failRes = XmpRatingStore.createVerifiedSafXmpDocument(
            targetName = "DSC00001.xmp",
            createDocument = { _, _ -> "doc://DSC00001.xmp.xml" },
            queryDisplayName = { "DSC00001.xmp.xml" },
            renameDocument = { _, _ -> null },
            deleteDocument = { doc -> deletedDoc = doc }
        )
        assertTrue(failRes.isFailure)
        assertEquals("doc://DSC00001.xmp.xml", deletedDoc)
        assertTrue(failRes.exceptionOrNull()?.message.orEmpty().contains("DSC00001.xmp.xml"))

        // Case 4: Provider renames to a new URI whose name is still invalid -> deletes the NEW renamed URI
        var deletedRenamedDoc: String? = null
        val badRenameRes = XmpRatingStore.createVerifiedSafXmpDocument(
            targetName = "DSC00001.xmp",
            createDocument = { _, _ -> "doc://DSC00001.xmp.xml" },
            queryDisplayName = { doc -> doc.removePrefix("doc://") },
            renameDocument = { _, _ -> "doc://DSC00001.xmp.bin" },
            deleteDocument = { doc -> deletedRenamedDoc = doc }
        )
        assertTrue(badRenameRes.isFailure)
        assertEquals("doc://DSC00001.xmp.bin", deletedRenamedDoc)
        assertTrue(badRenameRes.exceptionOrNull()?.message.orEmpty().contains("DSC00001.xmp.bin"))
    }

    @Test
    fun rollbackGuard_neverDeletesPreExistingOrProtectedCoreMod() {
        // Protected core mods must NEVER be deleted on rollback even if not snapshotted
        assertFalse(shouldDeleteWrittenModOnRollback("MenuTouchFull.mod", hadPreExistingFileOnCard = false))
        assertFalse(shouldDeleteWrittenModOnRollback("LookPicker.mod", hadPreExistingFileOnCard = false))
        assertFalse(shouldDeleteWrittenModOnRollback("menutouchfull.mod", hadPreExistingFileOnCard = true))
        // Any pre-existing optional mod must NOT be deleted when its original snapshot was unavailable
        assertFalse(shouldDeleteWrittenModOnRollback("AspectCrop.mod", hadPreExistingFileOnCard = true))
        // Only genuinely newly added non-core mods may be deleted on rollback
        assertTrue(shouldDeleteWrittenModOnRollback("AspectCrop.mod", hadPreExistingFileOnCard = false))
        assertTrue(shouldDeleteWrittenModOnRollback("SoftSkinMenu.mod", hadPreExistingFileOnCard = false))
    }

    @Test
    fun optA_refreshDirtyDirectoriesCore_handlesAbsentDirWithoutFullRescanAndFallsBackOnIoError() {
        val nodes = linkedMapOf(
            "DCIM" to fileNode("DCIM", isDir = true),
            "DCIM/100MSDCF/DSC00001.JPG" to fileNode("DCIM/100MSDCF/DSC00001.JPG"),
            "mods" to fileNode("mods", isDir = true),
            "mods/Old.mod" to fileNode("mods/Old.mod"),
            "CROP" to fileNode("CROP", isDir = true),
            "CROP/Stale.JPG" to fileNode("CROP/Stale.JPG")
        )
        val rootEntries = listOf(
            fileNode("DCIM", isDir = true),
            fileNode("mods", isDir = true)
        )
        val modsEntries = listOf(
            fileNode("mods/LookPicker.mod")
        )

        var listRootCalls = 0
        val ok = UsbDirectDriveManager.refreshDirtyDirectoriesCore(
            nodesByRelPath = nodes,
            dirtyParentDirs = setOf("", "mods", "ZVC", "SOUNDS", "CROP"),
            listRoot = {
                listRootCalls++
                rootEntries
            },
            listChildren = { dir ->
                if (dir.relativePath.equals("mods", ignoreCase = true)) modsEntries else emptyList()
            }
        )
        assertTrue("Absent optional dirs must NOT trigger full-card fallback", ok)
        assertEquals("Root should be enumerated once per incremental refresh", 1, listRootCalls)
        assertTrue("Untouched DCIM photo must stay cached", "DCIM/100MSDCF/DSC00001.JPG" in nodes)
        assertTrue("New mod must be indexed", "mods/LookPicker.mod" in nodes)
        assertFalse("Old mod must be pruned", "mods/Old.mod" in nodes)
        assertFalse("Absent CROP dir must be pruned", "CROP" in nodes)
        assertFalse("Absent CROP children must be pruned", "CROP/Stale.JPG" in nodes)

        // Genuine I/O failure on listRoot or listChildren must still return false to trigger full fallback
        assertFalse(
            UsbDirectDriveManager.refreshDirtyDirectoriesCore(
                nodesByRelPath = nodes,
                dirtyParentDirs = setOf("", "mods"),
                listRoot = { null },
                listChildren = { emptyList() }
            )
        )
        assertFalse(
            UsbDirectDriveManager.refreshDirtyDirectoriesCore(
                nodesByRelPath = nodes,
                dirtyParentDirs = setOf("mods"),
                listRoot = { rootEntries },
                listChildren = { null }
            )
        )
    }

    @Test
    fun handoffReclaim_preservesSessionIdOnlyForIdenticalCardAndRejectsCardSwap() {
        val anchor = UsbDirectHandoffAnchor(
            sessionId = 7L,
            vendorId = 0x05E3,
            productId = 0x0747,
            deviceKey = "1507:1863:/dev/bus/usb/002/002",
            volumeSerialNumber = "9016-4EF8",
            volumeId = "9016-4EF8",
            partitionStartLba = 32768L,
            partitionSectorCount = 124_702_720L
        )

        // 1. Exact same card reclaimed after Safe Write Handoff -> preserve sessionId so live UI URIs stay valid
        assertTrue(
            UsbDirectDriveManager.shouldPreserveSessionIdOnReclaim(
                anchor = anchor,
                reclaimedVendorId = 0x05E3,
                reclaimedProductId = 0x0747,
                reclaimedDeviceKey = "1507:1863:/dev/bus/usb/002/002",
                reclaimedVolumeSerial = "9016-4EF8",
                reclaimedVolumeId = "9016-4EF8",
                reclaimedPartitionStartLba = 32768L,
                reclaimedPartitionSectorCount = 124_702_720L
            )
        )

        // 2. Same card even if bus-reset incremented /dev/bus/usb node -> serial + geometry + VID:PID match -> preserve
        assertTrue(
            UsbDirectDriveManager.shouldPreserveSessionIdOnReclaim(
                anchor = anchor,
                reclaimedVendorId = 0x05E3,
                reclaimedProductId = 0x0747,
                reclaimedDeviceKey = "1507:1863:/dev/bus/usb/002/003",
                reclaimedVolumeSerial = "9016-4EF8",
                reclaimedVolumeId = "9016-4EF8",
                reclaimedPartitionStartLba = 32768L,
                reclaimedPartitionSectorCount = 124_702_720L
            )
        )

        // 3. Different SD card swapped in during handoff (different volume serial) -> MUST mint new sessionId
        assertFalse(
            UsbDirectDriveManager.shouldPreserveSessionIdOnReclaim(
                anchor = anchor,
                reclaimedVendorId = 0x05E3,
                reclaimedProductId = 0x0747,
                reclaimedDeviceKey = "1507:1863:/dev/bus/usb/002/002",
                reclaimedVolumeSerial = "ABCD-1234",
                reclaimedVolumeId = "ABCD-1234",
                reclaimedPartitionStartLba = 32768L,
                reclaimedPartitionSectorCount = 124_702_720L
            )
        )

        // 4. Different partition geometry (size or start LBA) -> MUST mint new sessionId
        assertFalse(
            UsbDirectDriveManager.shouldPreserveSessionIdOnReclaim(
                anchor = anchor,
                reclaimedVendorId = 0x05E3,
                reclaimedProductId = 0x0747,
                reclaimedDeviceKey = "1507:1863:/dev/bus/usb/002/002",
                reclaimedVolumeSerial = "9016-4EF8",
                reclaimedVolumeId = "9016-4EF8",
                reclaimedPartitionStartLba = 32768L,
                reclaimedPartitionSectorCount = 62_333_952L
            )
        )

        // 5. Different reader VID:PID -> MUST mint new sessionId
        assertFalse(
            UsbDirectDriveManager.shouldPreserveSessionIdOnReclaim(
                anchor = anchor,
                reclaimedVendorId = 0x054C,
                reclaimedProductId = 0x0D29,
                reclaimedDeviceKey = "1356:3369:/dev/bus/usb/001/002",
                reclaimedVolumeSerial = "9016-4EF8",
                reclaimedVolumeId = "9016-4EF8",
                reclaimedPartitionStartLba = 32768L,
                reclaimedPartitionSectorCount = 124_702_720L
            )
        )

        // 6. Card without volume serial falls back to strict deviceKey + volumeId + partition geometry
        val noSerialAnchor = anchor.copy(volumeSerialNumber = "", volumeId = "SONY_A7C · USB 直连")
        assertTrue(
            UsbDirectDriveManager.shouldPreserveSessionIdOnReclaim(
                anchor = noSerialAnchor,
                reclaimedVendorId = 0x05E3,
                reclaimedProductId = 0x0747,
                reclaimedDeviceKey = "1507:1863:/dev/bus/usb/002/002",
                reclaimedVolumeSerial = "",
                reclaimedVolumeId = "SONY_A7C · USB 直连",
                reclaimedPartitionStartLba = 32768L,
                reclaimedPartitionSectorCount = 124_702_720L
            )
        )
        assertFalse(
            UsbDirectDriveManager.shouldPreserveSessionIdOnReclaim(
                anchor = noSerialAnchor,
                reclaimedVendorId = 0x05E3,
                reclaimedProductId = 0x0747,
                reclaimedDeviceKey = "1507:1863:/dev/bus/usb/002/003",
                reclaimedVolumeSerial = "",
                reclaimedVolumeId = "SONY_A7C · USB 直连",
                reclaimedPartitionStartLba = 32768L,
                reclaimedPartitionSectorCount = 124_702_720L
            )
        )
        assertFalse(
            UsbDirectDriveManager.shouldPreserveSessionIdOnReclaim(
                anchor = null,
                reclaimedVendorId = 0x05E3,
                reclaimedProductId = 0x0747,
                reclaimedDeviceKey = "1507:1863:/dev/bus/usb/002/002",
                reclaimedVolumeSerial = "9016-4EF8",
                reclaimedVolumeId = "9016-4EF8",
                reclaimedPartitionStartLba = 32768L,
                reclaimedPartitionSectorCount = 124_702_720L
            )
        )
    }

    @Test
    fun opt2_filterClearableKeys_preservesPendingSyncWhenPhotoReRatedInFlight() {
        val succeededKeys = listOf("DSC00001.JPG|100", "DSC00002.JPG|200", "DSC00003.JPG|300")
        val snapshotRevisions = mapOf(
            "DSC00001.JPG|100" to 1L,
            "DSC00002.JPG|200" to 2L,
            "DSC00003.JPG|300" to 3L
        )
        // DSC00001 unchanged & not re-queued -> safe to clear
        // DSC00002 re-rated in flight (revision bumped to 5L) -> MUST NOT clear
        // DSC00003 re-enqueued in pendingQueueKeys -> MUST NOT clear
        val currentRevisions = mapOf(
            "DSC00001.JPG|100" to 1L,
            "DSC00002.JPG|200" to 5L,
            "DSC00003.JPG|300" to 3L
        )
        val pendingQueueKeys = setOf("DSC00003.JPG|300")

        val clearable = com.cardpick.app.ui.DirectXmpSyncPolicy.filterClearableKeys(
            succeededKeys = succeededKeys,
            snapshotRevisions = snapshotRevisions,
            currentRevisions = currentRevisions,
            pendingQueueKeys = pendingQueueKeys
        )
        assertEquals(setOf("DSC00001.JPG|100"), clearable)
    }
}
