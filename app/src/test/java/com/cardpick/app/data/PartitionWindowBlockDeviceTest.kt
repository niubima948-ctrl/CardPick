package com.cardpick.app.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PartitionWindowBlockDeviceTest {

    private class FakeWritableBlockDevice(
        override val blockSize: Int = 512,
        override val blockCount: Long = 100L
    ) : WritableRawBlockDevice {
        val data = ByteArray((blockCount * blockSize).toInt())
        var unverifiedReads = 0
        var verifiedReads = 0
        var verifiedWrites = 0
        var flushCalls = 0
        var closed = false
        var writeProtected = false
        val touchedPhysicalLbas = mutableListOf<Long>()

        override fun queryWriteProtected(): Boolean = writeProtected

        override fun readSectors(lba: Long, sectorCount: Int, dest: ByteArray, destOffset: Int): Boolean {
            unverifiedReads++
            System.arraycopy(data, (lba * blockSize).toInt(), dest, destOffset, sectorCount * blockSize)
            return true
        }

        override fun readSectorsVerified(lba: Long, sectorCount: Int, dest: ByteArray, destOffset: Int): Boolean {
            verifiedReads++
            touchedPhysicalLbas.add(lba)
            System.arraycopy(data, (lba * blockSize).toInt(), dest, destOffset, sectorCount * blockSize)
            return true
        }

        override fun writeSectorsVerified(lba: Long, sectorCount: Int, src: ByteArray, srcOffset: Int): Boolean {
            verifiedWrites++
            touchedPhysicalLbas.add(lba)
            System.arraycopy(src, srcOffset, data, (lba * blockSize).toInt(), sectorCount * blockSize)
            return true
        }

        override fun flushCache(): Boolean {
            flushCalls++
            return true
        }

        override fun close() {
            closed = true
        }
    }

    @Test
    fun translatesRelativeLbaAndForcesDoubleReadVerification() {
        val fake = FakeWritableBlockDevice(blockSize = 512, blockCount = 100L)
        // Mark MBR at LBA 0 and partition VBR at LBA 20
        fake.data[0] = 0x11
        fake.data[20 * 512] = 0x22
        val window = PartitionWindowBlockDevice(fake, partitionStartLba = 20L, partitionSectorCount = 50L)

        val readBuf = ByteArray(512)
        assertTrue(window.readSectors(0L, 1, readBuf, 0))
        assertEquals(0x22.toByte(), readBuf[0])
        assertEquals(0, fake.unverifiedReads)
        assertEquals(1, fake.verifiedReads)
        assertEquals(listOf(20L), fake.touchedPhysicalLbas)

        val writeBuf = ByteArray(512) { 0x33 }
        assertTrue(window.writeSectorsVerified(49L, 1, writeBuf, 0))
        assertEquals(1, fake.verifiedWrites)
        assertEquals(0x33.toByte(), fake.data[69 * 512])
        // MBR at LBA 0 untouched
        assertEquals(0x11.toByte(), fake.data[0])

        assertTrue(window.flushCache())
        assertEquals(1, fake.flushCalls)
        fake.writeProtected = true
        assertTrue(window.queryWriteProtected())

        // Closing window must NOT close delegate owned by UsbDirectSession
        window.close()
        assertFalse(fake.closed)
    }

    @Test
    fun blocksOutOfBoundsReadsAndWritesBeforeTouchingDelegate() {
        val fake = FakeWritableBlockDevice(blockSize = 512, blockCount = 100L)
        val window = PartitionWindowBlockDevice(fake, partitionStartLba = 20L, partitionSectorCount = 10L)
        val buf = ByteArray(1024)

        val invalidCalls = listOf<() -> Unit>(
            { window.readSectors(-1L, 1, buf, 0) },
            { window.readSectors(0L, 0, buf, 0) },
            { window.readSectors(10L, 1, buf, 0) },
            { window.readSectors(9L, 2, buf, 0) },
            { window.readSectors(Long.MAX_VALUE, 1, buf, 0) },
            { window.writeSectorsVerified(-1L, 1, buf, 0) },
            { window.writeSectorsVerified(10L, 1, buf, 0) },
            { window.writeSectorsVerified(9L, 2, buf, 0) }
        )

        for (call in invalidCalls) {
            val ex = runCatching(call).exceptionOrNull()
            assertTrue("Expected IndexOutOfBoundsException, got $ex", ex is IndexOutOfBoundsException)
        }
        assertEquals(0, fake.verifiedReads)
        assertEquals(0, fake.verifiedWrites)
        assertTrue(fake.touchedPhysicalLbas.isEmpty())
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsWindowExceedingDeviceCapacity() {
        val fake = FakeWritableBlockDevice(blockSize = 512, blockCount = 64L)
        PartitionWindowBlockDevice(fake, partitionStartLba = 32L, partitionSectorCount = 33L)
    }

    @Test
    fun resolvePartitionSectorCount_respectsMbrHintAndSuperfloppyBounds() {
        val fake = FakeWritableBlockDevice(blockSize = 512, blockCount = 1000L)
        // MBR hint strictly bounded
        assertEquals(
            400L,
            UsbFileSystem.resolvePartitionSectorCount(fake, partStartLba = 100L, partSectorCountHint = 400L, fsVolumeFsSectors = 400L, fsBytesPerSector = 512)
        )
        // Superfloppy uses FS volume length
        assertEquals(
            800L,
            UsbFileSystem.resolvePartitionSectorCount(fake, partStartLba = 0L, partSectorCountHint = 0L, fsVolumeFsSectors = 800L, fsBytesPerSector = 512)
        )
        // Clamps to available device sectors
        assertEquals(
            900L,
            UsbFileSystem.resolvePartitionSectorCount(fake, partStartLba = 100L, partSectorCountHint = 1500L, fsVolumeFsSectors = 1500L, fsBytesPerSector = 512)
        )
    }

    @Test
    fun multiSectorReadWrite_roundTripsCleanly() {
        val fake = FakeWritableBlockDevice(blockSize = 512, blockCount = 200L)
        val window = PartitionWindowBlockDevice(fake, partitionStartLba = 64L, partitionSectorCount = 64L)
        val payload = ByteArray(1536) { ((it * 17) xor 0x5A).toByte() }
        val readBack = ByteArray(1536)

        assertTrue(window.writeSectorsVerified(10L, 3, payload, 0))
        assertTrue(window.readSectors(10L, 3, readBack, 0))
        assertArrayEquals(payload, readBack)
    }
}
