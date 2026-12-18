package com.cardpick.app.data

/**
 * Physical LBA fence wrapping a single mounted partition [partitionStartLba, partitionStartLba + partitionSectorCount).
 *
 * Security & reliability invariants:
 * 1. Only this windowed view is ever passed to the native FatFs bridge; C code sees relative LBA 0
 *    mapped to the partition VBR and is mathematically prevented from touching MBR (LBA 0), GPT
 *    headers/tables, or any other partition on the SD card.
 * 2. Every read inside a write transaction is unconditionally routed to [WritableRawBlockDevice.readSectorsVerified]
 *    (bit-exact double-read verification), preventing GL3224/USB-3.0 transient silent zero-fill from
 *    corrupting FatFs allocation bitmaps or directory tables.
 * 3. [close] is intentionally a no-op because the underlying [delegate] belongs to [UsbDirectSession].
 */
class PartitionWindowBlockDevice(
    private val delegate: WritableRawBlockDevice,
    val partitionStartLba: Long,
    val partitionSectorCount: Long
) : WritableRawBlockDevice {

    init {
        require(partitionStartLba >= 0L) { "partitionStartLba must be >= 0, got $partitionStartLba" }
        require(partitionSectorCount > 0L) { "partitionSectorCount must be > 0, got $partitionSectorCount" }
        require(
            partitionStartLba <= delegate.blockCount &&
                partitionSectorCount <= delegate.blockCount - partitionStartLba
        ) {
            "Partition window [$partitionStartLba, +$partitionSectorCount) exceeds device blockCount=${delegate.blockCount}"
        }
    }

    override val blockSize: Int
        get() = delegate.blockSize

    override val blockCount: Long
        get() = partitionSectorCount

    private fun checkFence(relLba: Long, sectorCount: Int) {
        if (relLba < 0L || sectorCount <= 0 || relLba > partitionSectorCount ||
            sectorCount.toLong() > partitionSectorCount - relLba
        ) {
            runCatching {
                OtgDiagnostics.log(
                    "USB-WRITE",
                    "LBA 围栏拦截越界访问 relLba=$relLba count=$sectorCount window=$partitionSectorCount"
                )
            }
            throw IndexOutOfBoundsException(
                "Partition LBA fence violation: relLba=$relLba count=$sectorCount window=$partitionSectorCount"
            )
        }
    }

    override fun queryWriteProtected(): Boolean = delegate.queryWriteProtected()

    override fun readSectors(lba: Long, sectorCount: Int, dest: ByteArray, destOffset: Int): Boolean {
        checkFence(lba, sectorCount)
        return delegate.readSectorsVerified(partitionStartLba + lba, sectorCount, dest, destOffset)
    }

    override fun readSectorsVerified(lba: Long, sectorCount: Int, dest: ByteArray, destOffset: Int): Boolean {
        checkFence(lba, sectorCount)
        return delegate.readSectorsVerified(partitionStartLba + lba, sectorCount, dest, destOffset)
    }

    override fun writeSectorsVerified(lba: Long, sectorCount: Int, src: ByteArray, srcOffset: Int): Boolean {
        checkFence(lba, sectorCount)
        return delegate.writeSectorsVerified(partitionStartLba + lba, sectorCount, src, srcOffset)
    }

    override fun flushCache(): Boolean = delegate.flushCache()

    override fun close() {
        // Intentionally no-op: delegate lifecycle is owned by UsbDirectSession.
    }
}
