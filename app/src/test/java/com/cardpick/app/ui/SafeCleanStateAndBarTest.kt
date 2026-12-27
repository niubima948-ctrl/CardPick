package com.cardpick.app.ui

import com.cardpick.app.data.FlagFilter
import com.cardpick.app.data.ImportFilter
import com.cardpick.app.data.SdSafeCleanResult
import com.cardpick.app.data.SdStorageScanResult
import com.cardpick.app.data.StorageBucketStats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SafeCleanStateAndBarTest {

    @Test
    fun computeStorageBarFractions_normalAndDegradedAndClamped() {
        val normal = SdStorageScanResult(
            isPluginCard = true,
            totalCapacityBytes = 1000L,
            availableBytes = 500L,
            mediaBucket = StorageBucketStats(fileCount = 2, totalBytes = 400L),
            pickedBucket = StorageBucketStats(fileCount = 1, totalBytes = 80L),
            pluginBucket = StorageBucketStats(fileCount = 3, totalBytes = 1L), // tiny non-zero -> sliver
            systemBucket = StorageBucketStats(fileCount = 1, totalBytes = 19L)
        )
        val fNormal = computeStorageBarFractions(normal)
        assertTrue(fNormal.media > 0.3f)
        assertTrue(fNormal.picked > 0.05f)
        assertTrue(fNormal.plugin > 0f)
        assertTrue(fNormal.system > 0f)
        assertTrue(fNormal.usedSum <= 1.0001f)

        val degraded = SdStorageScanResult(
            isPluginCard = false,
            totalCapacityBytes = null,
            availableBytes = 500L,
            mediaBucket = StorageBucketStats(fileCount = 1, totalBytes = 500L),
            pluginBucket = StorageBucketStats(fileCount = 2, totalBytes = 200L)
        )
        val fDegraded = computeStorageBarFractions(degraded)
        assertEquals(0f, fDegraded.plugin, 0.0001f) // Hidden on standard card
        assertTrue(fDegraded.usedSum <= 1.0001f)

        val empty = SdStorageScanResult(
            isPluginCard = true,
            totalCapacityBytes = 1000L,
            availableBytes = 1000L
        )
        val fEmpty = computeStorageBarFractions(empty)
        assertEquals(0f, fEmpty.usedSum, 0.0001f)
    }

    @Test
    fun applyPostSafeCleanUiReset_clearsAllTransientSelectionAndFilterStates() {
        val dirty = CardPickUiState(
            isScanning = true,
            hasSonyAvfInfo = true,
            selectedKeys = setOf("a", "b"),
            previewPhotoKey = "a",
            compareMode = CompareModeState.PickingSecond("a"),
            importFilter = ImportFilter.IMPORTED,
            flagFilter = FlagFilter.PICKED,
            selectedStarFilters = setOf(4, 5),
            selectedLookFilter = "FL",
            cacheSizeBytes = 99999L,
            deleteLockedFilesOnClean = true,
            storageScanState = StorageScanUiState.Scanning
        )
        val result = SdSafeCleanResult(deletedFiles = 10, freedBytes = 4096L)
        val reset = applyPostSafeCleanUiReset(dirty, cacheSizeBytes = 0L, result = result, isPluginCard = true)

        assertFalse(reset.isScanning)
        assertFalse(reset.hasSonyAvfInfo)
        assertTrue(reset.allPhotos.isEmpty())
        assertTrue(reset.selectedKeys.isEmpty())
        assertNull(reset.previewPhotoKey)
        assertEquals(CompareModeState.Inactive, reset.compareMode)
        assertEquals(ImportFilter.ALL, reset.importFilter)
        assertEquals(FlagFilter.ALL, reset.flagFilter)
        assertTrue(reset.selectedStarFilters.isEmpty())
        assertNull(reset.selectedLookFilter)
        assertNull(reset.lookLogSnapshot)
        assertEquals(0L, reset.cacheSizeBytes)
        assertFalse(reset.deleteLockedFilesOnClean)
        assertEquals(StorageScanUiState.Idle, reset.storageScanState)
        assertEquals(SafeCleanPhase.Finished(result, true), reset.safeCleanPhase)
    }

    @Test
    fun resolveDeletedPhotoKeysAfterClean_handlesFullAndPartialClean() {
        val entries = listOf(
            Triple("DSC00001.JPG|100", "DSC00001.JPG", "DCIM/100MSDCF/DSC00001.JPG"),
            Triple("DSC00002.JPG|200", "DSC00002.JPG", "DCIM/100MSDCF/DSC00002.JPG")
        )

        val fullRes = SdSafeCleanResult(deletedFiles = 2, skippedLockedFiles = 0, failedFiles = 0, cancelled = false)
        assertEquals(
            setOf("DSC00001.JPG|100", "DSC00002.JPG|200"),
            resolveDeletedKeysByDescriptor(entries, fullRes)
        )

        val partialRes = SdSafeCleanResult(
            deletedFiles = 1,
            skippedLockedFiles = 1,
            deletedRelativePaths = setOf("DCIM/100MSDCF/DSC00001.JPG")
        )
        assertEquals(
            setOf("DSC00001.JPG|100"),
            resolveDeletedKeysByDescriptor(entries, partialRes)
        )
    }
}
