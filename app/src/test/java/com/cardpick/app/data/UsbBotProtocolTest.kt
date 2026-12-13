package com.cardpick.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class UsbBotProtocolTest {

    @Test
    fun buildCbw_encodesLittleEndianHeaderAndCdb() {
        val cdb = UsbBotProtocol.buildRead10Cdb(lba = 0x0001_2345L, blockCount = 128)
        val cbw = UsbBotProtocol.buildCbw(
            tag = 42,
            dataTransferLength = 65536,
            directionIn = true,
            lun = 1,
            cdb = cdb
        )

        assertEquals(31, cbw.size)
        val bb = ByteBuffer.wrap(cbw).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(UsbBotProtocol.CBW_SIGNATURE, bb.int)
        assertEquals(42, bb.int)
        assertEquals(65536, bb.int)
        assertEquals(UsbBotProtocol.FLAG_DATA_IN, bb.get())
        assertEquals(1.toByte(), bb.get())
        assertEquals(10.toByte(), bb.get())
        // READ(10) opcode = 0x28
        assertEquals(0x28.toByte(), cbw[15])
        // LBA = 0x00012345 big-endian at offset 17..20
        assertEquals(0x00.toByte(), cbw[17])
        assertEquals(0x01.toByte(), cbw[18])
        assertEquals(0x23.toByte(), cbw[19])
        assertEquals(0x45.toByte(), cbw[20])
        // Block count = 128 (0x0080) big-endian at offset 22..23
        assertEquals(0x00.toByte(), cbw[22])
        assertEquals(0x80.toByte(), cbw[23])
    }

    @Test
    fun parseCsw_handlesPassFailAndPhaseError() {
        fun makeCsw(sig: Int, tag: Int, residue: Int, status: Int): ByteArray {
            return ByteBuffer.allocate(13).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(sig)
                .putInt(tag)
                .putInt(residue)
                .put(status.toByte())
                .array()
        }

        val pass = UsbBotProtocol.parseCsw(makeCsw(UsbBotProtocol.CSW_SIGNATURE, 7, 0, 0))
        assertNotNull(pass)
        assertTrue(pass!!.isPassed)
        assertFalse(pass.isFailed)
        assertFalse(pass.isPhaseError)
        assertEquals(7, pass.tag)

        val fail = UsbBotProtocol.parseCsw(makeCsw(UsbBotProtocol.CSW_SIGNATURE, 8, 512, 1))
        assertNotNull(fail)
        assertTrue(fail!!.isFailed)
        assertEquals(512, fail.dataResidue)

        val badSig = UsbBotProtocol.parseCsw(makeCsw(0x12345678, 9, 0, 0))
        assertNotNull(badSig)
        assertTrue(badSig!!.isPhaseError)

        assertNull(UsbBotProtocol.parseCsw(ByteArray(12)))
    }

    @Test
    fun parseReadCapacity10_andInquiry_decodeStandardResponses() {
        // 64GB SD card: 124,735,488 sectors (lastLba = 124735487) * 512 bytes
        val capBytes = ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN)
            .putInt(124_735_487)
            .putInt(512)
            .array()
        val cap = UsbBotProtocol.parseReadCapacity10(capBytes)
        assertNotNull(cap)
        assertEquals(124_735_488L, cap!!.blockCount)
        assertEquals(512, cap.blockSize)
        assertEquals(124_735_488L * 512L, cap.totalBytes)

        val inqBytes = ByteArray(36)
        inqBytes[0] = 0x00 // Direct-access block device
        inqBytes[1] = 0x80.toByte() // Removable
        "Generic ".toByteArray().copyInto(inqBytes, 8)
        "STORAGE DEVICE  ".toByteArray().copyInto(inqBytes, 16)
        "1532".toByteArray().copyInto(inqBytes, 32)
        val inq = UsbBotProtocol.parseInquiry(inqBytes)
        assertNotNull(inq)
        assertTrue(inq!!.removable)
        assertEquals("Generic", inq.vendor)
        assertEquals("STORAGE DEVICE", inq.product)
        assertEquals("1532", inq.revision)
    }

    @Test
    fun parseMbrAndInspectExfatBootSector() {
        val mbr = ByteArray(512)
        mbr[510] = 0x55
        mbr[511] = 0xAA.toByte()
        val p1 = 446
        mbr[p1 + 4] = 0x07 // exFAT / NTFS
        ByteBuffer.wrap(mbr).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(p1 + 8, 32768)
            putInt(p1 + 12, 124_702_720)
        }
        val parts = UsbBotProtocol.parseMbrPartitions(mbr)
        assertEquals(1, parts.size)
        assertEquals(0x07, parts[0].typeCode)
        assertEquals(32768L, parts[0].startLba)
        assertEquals(124_702_720L, parts[0].sectorCount)

        // Sony A7C exFAT boot sector: 512B sectors (shift=9), 128KB cluster (256 sectors, shift=8)
        val exfatBoot = ByteArray(512)
        "EXFAT   ".toByteArray().copyInto(exfatBoot, 3)
        exfatBoot[108] = 9
        exfatBoot[109] = 8
        val summary = UsbBotProtocol.inspectBootSector(exfatBoot)
        assertEquals("exFAT", summary.fsType)
        assertEquals(512, summary.bytesPerSector)
        assertEquals(256, summary.sectorsPerCluster)
        assertTrue(summary.detail.contains("128KB"))
    }
}
