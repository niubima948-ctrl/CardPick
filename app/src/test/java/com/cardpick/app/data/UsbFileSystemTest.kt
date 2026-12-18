package com.cardpick.app.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class UsbFileSystemTest {

    /**
     * Sparse in-memory RawBlockDevice for deterministic exFAT / FAT32 / GPT testing.
     */
    private class SparseFakeBlockDevice(
        override val blockSize: Int = 512,
        override val blockCount: Long = 2_000_000L
    ) : RawBlockDevice {
        private val sectors = HashMap<Long, ByteArray>()

        fun writeSector(lba: Long, data: ByteArray, offset: Int = 0) {
            val sec = ByteArray(blockSize)
            val copyLen = minOf(blockSize, data.size - offset)
            System.arraycopy(data, offset, sec, 0, copyLen)
            sectors[lba] = sec
        }

        fun writeBytes(startLba: Long, data: ByteArray) {
            var pos = 0
            var lba = startLba
            while (pos < data.size) {
                writeSector(lba, data, pos)
                pos += blockSize
                lba++
            }
        }

        override fun readSectors(lba: Long, sectorCount: Int, dest: ByteArray, destOffset: Int): Boolean {
            if (lba < 0L || sectorCount <= 0 || lba + sectorCount > blockCount) return false
            for (i in 0 until sectorCount) {
                val sec = sectors[lba + i]
                val targetOff = destOffset + i * blockSize
                if (sec != null) {
                    System.arraycopy(sec, 0, dest, targetOff, blockSize)
                } else {
                    dest.fill(0, targetOff, targetOff + blockSize)
                }
            }
            return true
        }

        override fun close() {}
    }

    private fun putU16Le(buf: ByteArray, off: Int, value: Int) {
        buf[off] = (value and 0xFF).toByte()
        buf[off + 1] = ((value ushr 8) and 0xFF).toByte()
    }

    private fun putU32Le(buf: ByteArray, off: Int, value: Long) {
        buf[off] = (value and 0xFFL).toByte()
        buf[off + 1] = ((value ushr 8) and 0xFFL).toByte()
        buf[off + 2] = ((value ushr 16) and 0xFFL).toByte()
        buf[off + 3] = ((value ushr 24) and 0xFFL).toByte()
    }

    private fun putU64Le(buf: ByteArray, off: Int, value: Long) {
        putU32Le(buf, off, value and 0xFFFF_FFFFL)
        putU32Le(buf, off + 4, (value ushr 32) and 0xFFFF_FFFFL)
    }

    private fun buildMbr(partType: Int, startLba: Long, sectorCount: Long): ByteArray {
        val mbr = ByteArray(512)
        mbr[446 + 4] = partType.toByte()
        putU32Le(mbr, 446 + 8, startLba)
        putU32Le(mbr, 446 + 12, sectorCount)
        mbr[510] = 0x55
        mbr[511] = 0xAA.toByte()
        return mbr
    }

    private fun buildExFatDirSet(
        name: String,
        isDir: Boolean,
        firstCluster: Long,
        dataLength: Long,
        noFatChain: Boolean
    ): ByteArray {
        val nameEntries = (name.length + 14) / 15
        val secondaryCount = 1 + nameEntries
        val out = ByteArray((1 + secondaryCount) * 32)

        // 0x85 File Entry
        out[0] = 0x85.toByte()
        out[1] = secondaryCount.toByte()
        putU16Le(out, 4, if (isDir) 0x10 else 0x20)
        // 2026-12-12 02:30:00 -> year=46(2026-1980), month=12, day=12, hr=2, min=30, sec=0
        val dosTs = (46L shl 25) or (12L shl 21) or (12L shl 16) or (2L shl 11) or (30L shl 5)
        putU32Le(out, 12, dosTs)

        // 0xC0 Stream Extension
        val c0 = 32
        out[c0] = 0xC0.toByte()
        out[c0 + 1] = (if (noFatChain) 0x03 else 0x01).toByte()
        out[c0 + 3] = name.length.toByte()
        putU64Le(out, c0 + 8, dataLength)
        putU32Le(out, c0 + 20, firstCluster)
        putU64Le(out, c0 + 24, dataLength)

        // 0xC1 File Name Entries
        var charIdx = 0
        for (n in 0 until nameEntries) {
            val base = (2 + n) * 32
            out[base] = 0xC1.toByte()
            for (k in 0 until 15) {
                if (charIdx >= name.length) break
                val ch = name[charIdx++].code
                putU16Le(out, base + 2 + k * 2, ch)
            }
        }
        putU16Le(out, 2, computeExFatEntrySetChecksum(out, 0, 1 + secondaryCount))
        return out
    }

    @Test
    fun exFatMountScanAndReadContiguousAndFragmentedFiles() {
        val dev = SparseFakeBlockDevice()
        val partStart = 2048L
        val fatOffset = 24L
        val fatLen = 64L
        val heapOffset = 128L
        val spc = 2 // 1KB cluster for easy multi-cluster testing

        dev.writeSector(0L, buildMbr(0x07, partStart, 1_000_000L))

        // exFAT Boot Sector
        val boot = ByteArray(512)
        "EXFAT   ".toByteArray(Charsets.US_ASCII).copyInto(boot, 3)
        putU32Le(boot, 80, fatOffset)
        putU32Le(boot, 84, fatLen)
        putU32Le(boot, 88, heapOffset)
        putU32Le(boot, 92, 1000L) // clusterCount
        putU32Le(boot, 96, 2L)    // rootCluster = 2
        boot[108] = 9             // 512 bytes/sector
        boot[109] = 1             // 2 sectors/cluster = 1024B
        boot[510] = 0x55
        boot[511] = 0xAA.toByte()
        dev.writeSector(partStart, boot)

        // FAT table:
        // cluster 2 (root) -> EOC
        // cluster 3 (DCIM dir) -> EOC
        // cluster 10 -> 14 -> 11 -> EOC (fragmented file across 3 non-adjacent clusters!)
        val fat = ByteArray(512)
        putU32Le(fat, 2 * 4, 0xFFFF_FFFFL)
        putU32Le(fat, 3 * 4, 0xFFFF_FFFFL)
        putU32Le(fat, 10 * 4, 14L)
        putU32Le(fat, 14 * 4, 11L)
        putU32Le(fat, 11 * 4, 0xFFFF_FFFFL)
        dev.writeSector(partStart + fatOffset, fat)

        // Root directory at cluster 2: Volume Label "SONY_A7C" + Dir "DCIM" at cluster 3
        val rootBuf = ByteArray(1024)
        rootBuf[0] = 0x83.toByte()
        rootBuf[1] = 8.toByte()
        "SONY_A7C".forEachIndexed { idx, ch -> putU16Le(rootBuf, 2 + idx * 2, ch.code) }
        val dcimEntry = buildExFatDirSet("DCIM", isDir = true, firstCluster = 3L, dataLength = 1024L, noFatChain = true)
        dcimEntry.copyInto(rootBuf, 32)
        dev.writeBytes(partStart + heapOffset + (2L - 2L) * spc, rootBuf)

        // DCIM directory at cluster 3:
        // 1) Contiguous photo DSC00001.JPG (2500 bytes, clusters 5..7, NoFatChain=true)
        // 2) Fragmented file DSC00002.JPG (2400 bytes, clusters 10 -> 14 -> 11, NoFatChain=false)
        val dcimBuf = ByteArray(1024)
        val file1Entry = buildExFatDirSet("DSC00001.JPG", isDir = false, firstCluster = 5L, dataLength = 2500L, noFatChain = true)
        val file2Entry = buildExFatDirSet("DSC00002.JPG", isDir = false, firstCluster = 10L, dataLength = 2400L, noFatChain = false)
        file1Entry.copyInto(dcimBuf, 0)
        file2Entry.copyInto(dcimBuf, file1Entry.size)
        dev.writeBytes(partStart + heapOffset + (3L - 2L) * spc, dcimBuf)

        // Write File 1 payload (clusters 5, 6, 7 contiguous)
        val payload1 = ByteArray(2500) { ((it * 31 + 7) and 0xFF).toByte() }
        dev.writeBytes(partStart + heapOffset + (5L - 2L) * spc, payload1)

        // Write File 2 payload across clusters 10 (0..1023), 14 (1024..2047), 11 (2048..2399)
        val payload2 = ByteArray(2400) { ((it * 17 + 3) and 0xFF).toByte() }
        dev.writeBytes(partStart + heapOffset + (10L - 2L) * spc, payload2.copyOfRange(0, 1024))
        dev.writeBytes(partStart + heapOffset + (14L - 2L) * spc, payload2.copyOfRange(1024, 2048))
        dev.writeBytes(partStart + heapOffset + (11L - 2L) * spc, payload2.copyOfRange(2048, 2400))

        // Mount & verify
        val fs = UsbFileSystem.mountBestPartition(dev)
        assertNotNull(fs)
        assertEquals("exFAT", fs!!.fsType)
        assertEquals("SONY_A7C", fs.volumeLabel)

        val rootNodes = fs.listRoot()
        assertEquals(1, rootNodes.size)
        assertEquals("DCIM", rootNodes[0].name)
        assertTrue(rootNodes[0].isDirectory)

        val dcimNodes = fs.listNodeChildren(rootNodes[0])
        assertEquals(2, dcimNodes.size)

        val node1 = dcimNodes.first { it.name == "DSC00001.JPG" }
        val node2 = dcimNodes.first { it.name == "DSC00002.JPG" }
        assertEquals("DCIM/DSC00001.JPG", node1.relativePath)
        assertTrue(node1.lastModifiedMillis > 0L)

        // Verify InputStream full read on contiguous NoFatChain=true file
        val read1 = fs.openInputStream(node1).use { it.readBytes() }
        assertArrayEquals(payload1, read1)

        // Verify InputStream full read on fragmented NoFatChain=false file
        val read2 = fs.openInputStream(node2).use { it.readBytes() }
        assertArrayEquals(payload2, read2)

        // Verify RandomAccessReader mid-file slice crossing cluster boundaries (offset 900, len 1250)
        val slice = ByteArray(1250)
        val got = fs.openRandomAccess(node2).use { it.readAt(900L, slice, 0, 1250) }
        assertEquals(1250, got)
        assertArrayEquals(payload2.copyOfRange(900, 900 + 1250), slice)
    }

    @Test
    fun fat32MountScanLfnAndReadFragmentedFile() {
        val dev = SparseFakeBlockDevice()
        val partStart = 2048L
        val reserved = 32
        val numFats = 2
        val fatSize32 = 1024L
        val dataStart = reserved.toLong() + numFats * fatSize32 // 2080
        val spc = 2 // 1KB clusters

        dev.writeSector(0L, buildMbr(0x0C, partStart, 500_000L))

        // FAT32 Boot Sector
        val boot = ByteArray(512)
        putU16Le(boot, 11, 512)
        boot[13] = spc.toByte()
        putU16Le(boot, 14, reserved)
        boot[16] = numFats.toByte()
        putU16Le(boot, 17, 0) // rootEntryCount = 0
        putU16Le(boot, 22, 0) // fatSize16 = 0
        putU32Le(boot, 32, 300_000L) // >= 65525 clusters
        putU32Le(boot, 36, fatSize32)
        putU32Le(boot, 44, 2L) // rootCluster = 2
        "CAMERA_FAT ".toByteArray(Charsets.US_ASCII).copyInto(boot, 71)
        "FAT32   ".toByteArray(Charsets.US_ASCII).copyInto(boot, 82)
        boot[510] = 0x55
        boot[511] = 0xAA.toByte()
        dev.writeSector(partStart, boot)

        // FAT: cluster 2 (root) -> EOC, cluster 4 -> 6 -> EOC (fragmented 1500B file)
        val fat = ByteArray(512)
        putU32Le(fat, 2 * 4, 0x0FFF_FFFFL)
        putU32Le(fat, 4 * 4, 6L)
        putU32Le(fat, 6 * 4, 0x0FFF_FFFFL)
        dev.writeSector(partStart + reserved, fat)

        // Build LFN + 8.3 entry for "Sony_Photo_01.jpg"
        val shortName = "SONY_P~1JPG".toByteArray(Charsets.US_ASCII)
        var cksum = 0
        for (b in shortName) {
            cksum = (((cksum and 1) shl 7) or ((cksum ushr 1) and 0x7F)) + (b.toInt() and 0xFF)
            cksum = cksum and 0xFF
        }

        val rootDir = ByteArray(1024)
        // LFN entry #2 (last, seq = 0x42): chars "01.jpg"
        writeLfnEntry(rootDir, 0, 0x42, cksum, "01.jpg")
        // LFN entry #1 (seq = 0x01): chars "Sony_Photo_"
        writeLfnEntry(rootDir, 32, 0x01, cksum, "Sony_Photo_")
        // 8.3 entry at offset 64
        shortName.copyInto(rootDir, 64)
        rootDir[64 + 11] = 0x20 // archive file
        putU16Le(rootDir, 64 + 20, 0) // cluster hi
        putU16Le(rootDir, 64 + 26, 4) // cluster lo = 4
        putU32Le(rootDir, 64 + 28, 1500L) // size = 1500B
        dev.writeBytes(partStart + dataStart, rootDir)

        val payload = ByteArray(1500) { ((it * 13 + 5) and 0xFF).toByte() }
        dev.writeBytes(partStart + dataStart + (4L - 2L) * spc, payload.copyOfRange(0, 1024))
        dev.writeBytes(partStart + dataStart + (6L - 2L) * spc, payload.copyOfRange(1024, 1500))

        val fs = UsbFileSystem.mountBestPartition(dev)
        assertNotNull(fs)
        assertEquals("FAT32", fs!!.fsType)
        assertEquals("CAMERA_FAT", fs.volumeLabel)

        val files = fs.listRoot()
        assertEquals(1, files.size)
        assertEquals("Sony_Photo_01.jpg", files[0].name)
        assertEquals(1500L, files[0].sizeBytes)

        val got = fs.openInputStream(files[0]).use { it.readBytes() }
        assertArrayEquals(payload, got)
    }

    @Test
    fun gptProtectiveMbrMountsExFatPartition() {
        val dev = SparseFakeBlockDevice()
        val partStart = 4096L

        // Protective MBR (0xEE)
        dev.writeSector(0L, buildMbr(0xEE, 1L, 1_999_999L))

        // GPT Header at LBA 1
        val gptHdr = ByteArray(512)
        "EFI PART".toByteArray(Charsets.US_ASCII).copyInto(gptHdr, 0)
        putU64Le(gptHdr, 72, 2L) // entries at LBA 2
        putU32Le(gptHdr, 80, 128L)
        putU32Le(gptHdr, 84, 128L)
        dev.writeSector(1L, gptHdr)

        // GPT Partition Entry 0 at LBA 2
        val gptEntries = ByteArray(512)
        gptEntries[0] = 0x11 // non-zero Type GUID
        putU64Le(gptEntries, 32, partStart)
        putU64Le(gptEntries, 40, partStart + 500_000L)
        dev.writeSector(2L, gptEntries)

        // Minimal exFAT boot sector at partStart
        val boot = ByteArray(512)
        "EXFAT   ".toByteArray(Charsets.US_ASCII).copyInto(boot, 3)
        putU32Le(boot, 80, 24L)
        putU32Le(boot, 84, 64L)
        putU32Le(boot, 88, 128L)
        putU32Le(boot, 92, 1000L)
        putU32Le(boot, 96, 2L)
        boot[108] = 9
        boot[109] = 1
        boot[510] = 0x55
        boot[511] = 0xAA.toByte()
        dev.writeSector(partStart, boot)

        val fs = UsbFileSystem.mountBestPartition(dev)
        assertNotNull(fs)
        assertEquals("exFAT", fs!!.fsType)
        assertEquals(partStart, fs.partitionStartLba)
    }

    @Test
    fun silentZeroSectorDetectorAndBytesEqualWorkCorrectly() {
        val clean = ByteArray(2048) { ((it % 251) + 1).toByte() }
        val copy = clean.copyOf()
        assertTrue(UsbBotBlockDevice.bytesEqual(clean, 0, copy, 0, clean.size))
        assertFalse(UsbBotBlockDevice.containsZeroSector(clean, 0, clean.size, 512))

        // Corrupt 1 byte
        copy[1024] = 0
        assertFalse(UsbBotBlockDevice.bytesEqual(clean, 0, copy, 0, clean.size))

        // Zero-fill sector #2 (512..1023) -> must be detected
        for (i in 512 until 1024) clean[i] = 0
        assertTrue(UsbBotBlockDevice.containsZeroSector(clean, 0, clean.size, 512))

        // Single non-zero byte inside that sector -> NOT an all-zero sector
        clean[700] = 0x42
        assertFalse(UsbBotBlockDevice.containsZeroSector(clean, 0, clean.size, 512))
    }

    private fun writeLfnEntry(buf: ByteArray, base: Int, seq: Int, checksum: Int, text: String) {
        buf[base] = seq.toByte()
        buf[base + 11] = 0x0F
        buf[base + 13] = checksum.toByte()
        val offsets = intArrayOf(
            base + 1, base + 3, base + 5, base + 7, base + 9,
            base + 14, base + 16, base + 18, base + 20, base + 22, base + 24,
            base + 28, base + 30
        )
        for (i in offsets.indices) {
            val code = when {
                i < text.length -> text[i].code
                i == text.length -> 0x0000
                else -> 0xFFFF
            }
            putU16Le(buf, offsets[i], code)
        }
    }
}
