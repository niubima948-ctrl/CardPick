package com.cardpick.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class A7cModsBackupStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun backupsAreStrictlyIsolatedBetweenFw200AndFw203OnSameCard() {
        val root = tempFolder.newFolder("backup_root")
        val fw200Bytes = A7cPluginRepositoryTest.buildValidSmodBytes(version = 2, hookCount = 1)
        val fw203Bytes = A7cPluginRepositoryTest.buildValidSmodBytes(version = 2, hookCount = 2)

        val meta200 = A7cModsBackupStore.saveBackupAtomicToDir(
            backupRoot = root,
            volumeLabel = "A7C_CARD",
            previousTag = "v1.2.0",
            modEntries = listOf("MenuTouchFull.mod" to fw200Bytes),
            volumeId = "VOL-1234",
            firmwareChannel = A7cFirmwareChannel.FW_200
        )
        assertEquals(A7cFirmwareChannel.FW_200, meta200.firmwareChannel)

        // FW 2.03 must NOT see FW 2.00 backup
        assertNull(
            A7cModsBackupStore.loadBackupMetaFromDir(
                backupRoot = root,
                volumeLabel = "A7C_CARD",
                volumeId = "VOL-1234",
                firmwareChannel = A7cFirmwareChannel.FW_203
            )
        )
        assertEquals(
            0,
            A7cModsBackupStore.loadBackupFilesFromDir(
                backupRoot = root,
                volumeLabel = "A7C_CARD",
                volumeId = "VOL-1234",
                firmwareChannel = A7cFirmwareChannel.FW_203
            ).size
        )

        // Save FW 2.03 backup on the same card
        val meta203 = A7cModsBackupStore.saveBackupAtomicToDir(
            backupRoot = root,
            volumeLabel = "A7C_CARD",
            previousTag = "v1.1.0",
            modEntries = listOf("LookPicker.mod" to fw203Bytes),
            volumeId = "VOL-1234",
            firmwareChannel = A7cFirmwareChannel.FW_203
        )
        assertEquals(A7cFirmwareChannel.FW_203, meta203.firmwareChannel)

        // Both backups coexist independently without overwriting each other
        val loaded200 = A7cModsBackupStore.loadBackupMetaFromDir(
            backupRoot = root,
            volumeLabel = "A7C_CARD",
            volumeId = "VOL-1234",
            firmwareChannel = A7cFirmwareChannel.FW_200
        )
        val loaded203 = A7cModsBackupStore.loadBackupMetaFromDir(
            backupRoot = root,
            volumeLabel = "A7C_CARD",
            volumeId = "VOL-1234",
            firmwareChannel = A7cFirmwareChannel.FW_203
        )
        assertNotNull(loaded200)
        assertNotNull(loaded203)
        assertEquals(listOf("MenuTouchFull.mod"), loaded200!!.fileNames)
        assertEquals(listOf("LookPicker.mod"), loaded203!!.fileNames)
        assertEquals(A7cFirmwareChannel.FW_200, loaded200.firmwareChannel)
        assertEquals(A7cFirmwareChannel.FW_203, loaded203.firmwareChannel)
    }
}
