package com.cardpick.app.data

import java.nio.ByteBuffer
import java.nio.ByteOrder

data class ScsiInquiryInfo(
    val peripheralDeviceType: Int,
    val removable: Boolean,
    val vendor: String,
    val product: String,
    val revision: String
)

data class ScsiCapacityInfo(
    val lastLba: Long,
    val blockSize: Int
) {
    val blockCount: Long get() = lastLba + 1L
    val totalBytes: Long get() = blockCount * blockSize.toLong()
}

data class ScsiSenseInfo(
    val senseKey: Int,
    val asc: Int,
    val ascq: Int
) {
    val summary: String
        get() = String.format("SK=0x%02X ASC=0x%02X ASCQ=0x%02X", senseKey, asc, ascq)
}

enum class ScsiSenseAction {
    RETRYABLE,
    ILLEGAL_REQUEST,
    WRITE_PROTECTED,
    MEDIUM_OR_HW_ERROR
}

data class CswResult(
    val signatureOk: Boolean,
    val tag: Int,
    val dataResidue: Int,
    val status: Int
) {
    val isPassed: Boolean get() = signatureOk && status == 0x00
    val isFailed: Boolean get() = signatureOk && status == 0x01
    val isPhaseError: Boolean get() = !signatureOk || status == 0x02
}

data class PartitionInfo(
    val index: Int,
    val typeCode: Int,
    val startLba: Long,
    val sectorCount: Long
)

data class BootSectorSummary(
    val fsType: String,
    val bytesPerSector: Int,
    val sectorsPerCluster: Int,
    val detail: String
)

/**
 * Pure byte-level USB Mass Storage Bulk-Only Transport (MSC-BOT 1.0) + Read-Only SCSI + MBR/exFAT
 * protocol helpers. Completely independent of Android framework classes for deterministic JUnit testing.
 */
object UsbBotProtocol {

    const val CBW_LENGTH = 31
    const val CSW_LENGTH = 13
    const val CBW_SIGNATURE = 0x43425355 // "USBC" little-endian
    const val CSW_SIGNATURE = 0x53425355 // "USBS" little-endian

    const val FLAG_DATA_IN: Byte = 0x80.toByte()
    const val FLAG_DATA_OUT: Byte = 0x00

    const val USB_CLASS_MASS_STORAGE = 8
    const val USB_SUBCLASS_SCSI = 6
    const val USB_PROTOCOL_BOT = 0x50
    const val USB_PROTOCOL_UAS = 0x62

    // USB MSC-BOT class-specific control request constants
    const val CTRL_REQ_TYPE_RESET = 0x21
    const val CTRL_REQ_BOMSR = 0xFF
    const val CTRL_REQ_TYPE_GET_MAX_LUN = 0xA1
    const val CTRL_REQ_GET_MAX_LUN = 0xFE

    // Standard USB CLEAR_FEATURE(ENDPOINT_HALT)
    const val CTRL_REQ_TYPE_CLEAR_ENDPOINT = 0x02
    const val CTRL_REQ_CLEAR_FEATURE = 0x01
    const val FEATURE_ENDPOINT_HALT = 0x00

    fun buildCbw(
        tag: Int,
        dataTransferLength: Int,
        directionIn: Boolean,
        lun: Int,
        cdb: ByteArray
    ): ByteArray {
        require(cdb.size in 1..16) { "CDB length must be 1..16, got ${cdb.size}" }
        val buf = ByteBuffer.allocate(CBW_LENGTH).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(CBW_SIGNATURE)
        buf.putInt(tag)
        buf.putInt(dataTransferLength)
        buf.put(if (directionIn && dataTransferLength > 0) FLAG_DATA_IN else FLAG_DATA_OUT)
        buf.put((lun and 0x0F).toByte())
        buf.put(cdb.size.toByte())
        buf.put(cdb)
        return buf.array()
    }

    fun parseCsw(bytes: ByteArray, length: Int = bytes.size): CswResult? {
        if (length < CSW_LENGTH) return null
        val buf = ByteBuffer.wrap(bytes, 0, CSW_LENGTH).order(ByteOrder.LITTLE_ENDIAN)
        val sig = buf.int
        val tag = buf.int
        val residue = buf.int
        val status = buf.get().toInt() and 0xFF
        return CswResult(
            signatureOk = (sig == CSW_SIGNATURE),
            tag = tag,
            dataResidue = residue,
            status = status
        )
    }

    fun buildTestUnitReadyCdb(): ByteArray = ByteArray(6) // opcode 0x00

    fun buildInquiryCdb(allocLen: Int = 36): ByteArray = byteArrayOf(
        0x12,
        0x00,
        0x00,
        0x00,
        (allocLen and 0xFF).toByte(),
        0x00
    )

    fun buildRequestSenseCdb(allocLen: Int = 18): ByteArray = byteArrayOf(
        0x03,
        0x00,
        0x00,
        0x00,
        (allocLen and 0xFF).toByte(),
        0x00
    )

    fun buildReadCapacity10Cdb(): ByteArray = byteArrayOf(
        0x25, 0, 0, 0, 0, 0, 0, 0, 0, 0
    )

    /**
     * Builds a 10-byte SCSI READ(10) CDB.
     */
    fun buildRead10Cdb(lba: Long, blockCount: Int): ByteArray {
        require(lba >= 0L && lba <= 0xFFFF_FFFFL) { "LBA out of READ(10) range: $lba" }
        require(blockCount in 1..0xFFFF) { "Block count out of READ(10) range: $blockCount" }
        return byteArrayOf(
            0x28,
            0x00,
            ((lba ushr 24) and 0xFF).toByte(),
            ((lba ushr 16) and 0xFF).toByte(),
            ((lba ushr 8) and 0xFF).toByte(),
            (lba and 0xFF).toByte(),
            0x00,
            ((blockCount ushr 8) and 0xFF).toByte(),
            (blockCount and 0xFF).toByte(),
            0x00
        )
    }

    /**
     * Builds a 6-byte SCSI MODE SENSE(6) CDB (opcode 0x1A) to inspect write-protect status (WP bit).
     */
    fun buildModeSense6Cdb(pageCode: Int = 0x3F, allocLen: Int = 192): ByteArray {
        require(allocLen in 4..0xFF) { "MODE SENSE(6) allocLen out of range: $allocLen" }
        return byteArrayOf(
            0x1A,
            0x00,
            (pageCode and 0x3F).toByte(),
            0x00,
            (allocLen and 0xFF).toByte(),
            0x00
        )
    }

    /**
     * Builds a 10-byte SCSI MODE SENSE(10) CDB (opcode 0x5A) for bridges that reject MODE SENSE(6).
     */
    fun buildModeSense10Cdb(pageCode: Int = 0x3F, allocLen: Int = 192): ByteArray {
        require(allocLen in 8..0xFFFF) { "MODE SENSE(10) allocLen out of range: $allocLen" }
        return byteArrayOf(
            0x5A,
            0x00,
            (pageCode and 0x3F).toByte(),
            0x00,
            0x00,
            0x00,
            0x00,
            ((allocLen ushr 8) and 0xFF).toByte(),
            (allocLen and 0xFF).toByte(),
            0x00
        )
    }

    /**
     * Parses the Device-Specific Parameter WP bit (byte 2, bit 7) from a MODE SENSE(6) header.
     */
    fun parseModeSense6WriteProtected(bytes: ByteArray, length: Int = bytes.size): Boolean? {
        if (length < 4 || bytes.size < 4) return null
        return (bytes[2].toInt() and 0x80) != 0
    }

    /**
     * Parses the Device-Specific Parameter WP bit (byte 3, bit 7) from a MODE SENSE(10) header.
     */
    fun parseModeSense10WriteProtected(bytes: ByteArray, length: Int = bytes.size): Boolean? {
        if (length < 8 || bytes.size < 8) return null
        return (bytes[3].toInt() and 0x80) != 0
    }

    /**
     * Builds a 10-byte SCSI WRITE(10) CDB (opcode 0x2A).
     * When [fua] is true, sets Force Unit Access (cdb[1] = 0x08) to bypass volatile device cache.
     */
    fun buildWrite10Cdb(lba: Long, blockCount: Int, fua: Boolean = true): ByteArray {
        require(lba >= 0L && lba <= 0xFFFF_FFFFL) { "LBA out of WRITE(10) range: $lba" }
        require(blockCount in 1..0xFFFF) { "Block count out of WRITE(10) range: $blockCount" }
        return byteArrayOf(
            0x2A,
            if (fua) 0x08 else 0x00,
            ((lba ushr 24) and 0xFF).toByte(),
            ((lba ushr 16) and 0xFF).toByte(),
            ((lba ushr 8) and 0xFF).toByte(),
            (lba and 0xFF).toByte(),
            0x00,
            ((blockCount ushr 8) and 0xFF).toByte(),
            (blockCount and 0xFF).toByte(),
            0x00
        )
    }

    /**
     * Builds a 10-byte SCSI SYNCHRONIZE CACHE(10) CDB (opcode 0x35).
     * Default (lba=0, blockCount=0) flushes the entire logical unit's volatile cache.
     */
    fun buildSynchronizeCache10Cdb(lba: Long = 0L, blockCount: Int = 0): ByteArray {
        require(lba >= 0L && lba <= 0xFFFF_FFFFL) { "LBA out of SYNCHRONIZE CACHE(10) range: $lba" }
        require(blockCount in 0..0xFFFF) { "Block count out of SYNCHRONIZE CACHE(10) range: $blockCount" }
        return byteArrayOf(
            0x35,
            0x00,
            ((lba ushr 24) and 0xFF).toByte(),
            ((lba ushr 16) and 0xFF).toByte(),
            ((lba ushr 8) and 0xFF).toByte(),
            (lba and 0xFF).toByte(),
            0x00,
            ((blockCount ushr 8) and 0xFF).toByte(),
            (blockCount and 0xFF).toByte(),
            0x00
        )
    }

    /**
     * Classifies SCSI REQUEST SENSE output so callers avoid blind retries on write-protect or
     * unsupported command flags (e.g. FUA=1 / SYNCHRONIZE CACHE).
     */
    fun classifySense(sense: ScsiSenseInfo?): ScsiSenseAction {
        if (sense == null) return ScsiSenseAction.RETRYABLE
        if (sense.senseKey == 0x07 || sense.asc == 0x27) {
            return ScsiSenseAction.WRITE_PROTECTED
        }
        return when (sense.senseKey) {
            0x05 -> ScsiSenseAction.ILLEGAL_REQUEST
            0x00, 0x01, 0x02, 0x06, 0x0B -> ScsiSenseAction.RETRYABLE
            0x03, 0x04 -> ScsiSenseAction.MEDIUM_OR_HW_ERROR
            else -> ScsiSenseAction.MEDIUM_OR_HW_ERROR
        }
    }

    fun parseInquiry(bytes: ByteArray, length: Int = bytes.size): ScsiInquiryInfo? {
        if (length < 36) return null
        val devType = bytes[0].toInt() and 0x1F
        val removable = (bytes[1].toInt() and 0x80) != 0
        val vendor = asciiTrim(bytes, 8, 8)
        val product = asciiTrim(bytes, 16, 16)
        val revision = asciiTrim(bytes, 32, 4)
        return ScsiInquiryInfo(devType, removable, vendor, product, revision)
    }

    fun parseReadCapacity10(bytes: ByteArray, length: Int = bytes.size): ScsiCapacityInfo? {
        if (length < 8) return null
        val buf = ByteBuffer.wrap(bytes, 0, 8).order(ByteOrder.BIG_ENDIAN)
        val lastLba = buf.int.toLong() and 0xFFFF_FFFFL
        val blockSize = buf.int
        if (blockSize <= 0 || blockSize > 65536) return null
        return ScsiCapacityInfo(lastLba = lastLba, blockSize = blockSize)
    }

    fun parseRequestSense(bytes: ByteArray, length: Int = bytes.size): ScsiSenseInfo? {
        if (length < 14) return null
        val senseKey = bytes[2].toInt() and 0x0F
        val asc = bytes[12].toInt() and 0xFF
        val ascq = bytes[13].toInt() and 0xFF
        return ScsiSenseInfo(senseKey, asc, ascq)
    }

    /**
     * Parses primary MBR partitions from LBA 0 (512 bytes).
     * Note: If a protective GPT partition (type 0xEE) is found, callers can inspect LBA 1..N with [parseGptHeader]/[parseGptPartitions].
     */
    fun parseMbrPartitions(sector0: ByteArray): List<PartitionInfo> {
        if (sector0.size < 512) return emptyList()
        val sig0 = sector0[510].toInt() and 0xFF
        val sig1 = sector0[511].toInt() and 0xFF
        if (sig0 != 0x55 || sig1 != 0xAA) return emptyList()

        val result = mutableListOf<PartitionInfo>()
        val buf = ByteBuffer.wrap(sector0).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until 4) {
            val base = 446 + i * 16
            val typeCode = sector0[base + 4].toInt() and 0xFF
            val startLba = buf.getInt(base + 8).toLong() and 0xFFFF_FFFFL
            val sectorCount = buf.getInt(base + 12).toLong() and 0xFFFF_FFFFL
            if (typeCode != 0 && startLba > 0L && sectorCount > 0L) {
                result.add(PartitionInfo(i + 1, typeCode, startLba, sectorCount))
            }
        }
        return result
    }

    data class GptHeaderInfo(
        val partitionEntriesStartLba: Long,
        val numPartitionEntries: Int,
        val sizeOfPartitionEntry: Int
    )

    fun parseGptHeader(sector1: ByteArray): GptHeaderInfo? {
        if (sector1.size < 92) return null
        // Signature "EFI PART"
        val sig = asciiTrim(sector1, 0, 8)
        if (sig != "EFI PART") return null
        val buf = ByteBuffer.wrap(sector1).order(ByteOrder.LITTLE_ENDIAN)
        val entriesLba = buf.getLong(72)
        val numEntries = buf.getInt(80)
        val entrySize = buf.getInt(84)
        if (entriesLba < 2L || numEntries <= 0 || numEntries > 1024 || entrySize < 128 || entrySize > 1024) {
            return null
        }
        return GptHeaderInfo(entriesLba, numEntries, entrySize)
    }

    fun parseGptPartitions(entriesBytes: ByteArray, header: GptHeaderInfo): List<PartitionInfo> {
        val result = mutableListOf<PartitionInfo>()
        val buf = ByteBuffer.wrap(entriesBytes).order(ByteOrder.LITTLE_ENDIAN)
        val maxEntries = minOf(header.numPartitionEntries, entriesBytes.size / header.sizeOfPartitionEntry)
        for (i in 0 until maxEntries) {
            val base = i * header.sizeOfPartitionEntry
            // Type GUID is 16 bytes; all zeros means unused entry
            var allZero = true
            for (k in 0 until 16) {
                if (entriesBytes[base + k] != 0.toByte()) {
                    allZero = false
                    break
                }
            }
            if (allZero) continue
            val firstLba = buf.getLong(base + 32)
            val lastLba = buf.getLong(base + 40)
            if (firstLba > 0L && lastLba >= firstLba) {
                result.add(
                    PartitionInfo(
                        index = i + 1,
                        typeCode = 0xEE,
                        startLba = firstLba,
                        sectorCount = (lastLba - firstLba) + 1L
                    )
                )
            }
        }
        return result
    }

    /**
     * Inspects a partition boot sector (512 bytes) to identify exFAT / FAT32 / NTFS.
     */
    fun inspectBootSector(sector: ByteArray): BootSectorSummary {
        if (sector.size < 512) {
            return BootSectorSummary("UNKNOWN", 0, 0, "sector<512B")
        }
        val oem = asciiTrim(sector, 3, 8)
        if (oem == "EXFAT") {
            val bpsShift = sector[108].toInt() and 0xFF
            val spcShift = sector[109].toInt() and 0xFF
            val bps = if (bpsShift in 9..12) 1 shl bpsShift else 0
            val spc = if (spcShift in 0..25) 1 shl spcShift else 0
            val clusterKb = (bps.toLong() * spc.toLong()) / 1024L
            return BootSectorSummary(
                fsType = "exFAT",
                bytesPerSector = bps,
                sectorsPerCluster = spc,
                detail = "OEM=EXFAT 簇大小=${clusterKb}KB"
            )
        }
        val fat32Tag = asciiTrim(sector, 82, 8)
        val fat16Tag = asciiTrim(sector, 54, 8)
        val buf = ByteBuffer.wrap(sector).order(ByteOrder.LITTLE_ENDIAN)
        val bps = buf.getShort(11).toInt() and 0xFFFF
        val spc = sector[13].toInt() and 0xFF
        return when {
            fat32Tag.startsWith("FAT32") -> BootSectorSummary(
                fsType = "FAT32",
                bytesPerSector = bps,
                sectorsPerCluster = spc,
                detail = "OEM=$oem 簇大小=${(bps * spc) / 1024}KB"
            )
            fat16Tag.startsWith("FAT") -> BootSectorSummary(
                fsType = fat16Tag,
                bytesPerSector = bps,
                sectorsPerCluster = spc,
                detail = "OEM=$oem"
            )
            oem == "NTFS" -> BootSectorSummary("NTFS", bps, spc, "OEM=NTFS")
            else -> BootSectorSummary("OTHER($oem)", bps, spc, "OEM=$oem")
        }
    }

    private fun asciiTrim(bytes: ByteArray, offset: Int, len: Int): String {
        val sb = StringBuilder(len)
        for (i in offset until (offset + len).coerceAtMost(bytes.size)) {
            val ch = bytes[i].toInt() and 0xFF
            sb.append(if (ch in 0x20..0x7E) ch.toChar() else ' ')
        }
        return sb.toString().trim()
    }
}
