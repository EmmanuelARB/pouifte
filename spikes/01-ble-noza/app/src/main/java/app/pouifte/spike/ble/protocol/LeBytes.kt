package app.pouifte.spike.ble.protocol

/**
 * Little-endian byte readers shared by the BLE characteristic parsers.
 * All values are read as unsigned unless noted; s16 applies two's complement.
 */
internal fun ByteArray.u8At(offset: Int): Int = this[offset].toInt() and 0xFF

internal fun ByteArray.u16LeAt(offset: Int): Int = u8At(offset) or (u8At(offset + 1) shl 8)

internal fun ByteArray.s16LeAt(offset: Int): Int =
    u16LeAt(offset).let { if (it >= 0x8000) it - 0x10000 else it }

internal fun ByteArray.u24LeAt(offset: Int): Long =
    u8At(offset).toLong() or
        (u8At(offset + 1).toLong() shl 8) or
        (u8At(offset + 2).toLong() shl 16)

internal fun ByteArray.u32LeAt(offset: Int): Long =
    u8At(offset).toLong() or
        (u8At(offset + 1).toLong() shl 8) or
        (u8At(offset + 2).toLong() shl 16) or
        (u8At(offset + 3).toLong() shl 24)
