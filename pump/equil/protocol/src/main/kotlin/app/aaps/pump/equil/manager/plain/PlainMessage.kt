package app.aaps.pump.equil.manager.plain

import app.aaps.pump.equil.manager.Utils

/**
 * One reassembled plaintext message of the official Microtech PDA remote.
 *
 * [data] is the message body, `op(1) || sub(1) || payload`. The pump answers a command either with
 * data (`op` 0x05) or with an acknowledgement (`op` 0x06, `payload` = `01`).
 *
 * The encrypted protocol wraps the same body in a 4-byte request index, so `payload[i]` here is the
 * byte the encrypted command classes read as `data[i + 6]`. That is why the plaintext command
 * classes use the same field offsets as their encrypted counterparts, shifted by 6.
 */
class PlainMessage(
    val port: String,
    val code: String,
    /** The CRC-16 the wire carries, as 4 hex chars. This is what the next request uses as its code. */
    val crc: String,
    val crcOk: Boolean,
    val data: ByteArray
) {

    val op: Int get() = if (data.isNotEmpty()) data[0].toInt() and 0xFF else -1

    /** The sub-code the pump echoes back, e.g. 0x03 for the serial echo. */
    val sub: Int get() = if (data.size > 1) data[1].toInt() and 0xFF else -1

    /** The body after the 2-byte op/sub header. */
    val payload: ByteArray get() = if (data.size > 2) data.copyOfRange(2, data.size) else ByteArray(0)

    val isData: Boolean get() = op == OP_DATA

    val isAck: Boolean get() = op == OP_ACK

    /** The acknowledgement's status byte, `01` on success. */
    val ackStatus: Int get() = if (payload.isNotEmpty()) payload[0].toInt() and 0xFF else -1

    /** Unsigned little-endian 16-bit value at [offset], or -1 when the payload is too short. */
    fun payloadUInt16(offset: Int): Int =
        if (payload.size >= offset + 2) (payload[offset].toInt() and 0xFF) or ((payload[offset + 1].toInt() and 0xFF) shl 8)
        else -1

    /** Unsigned little-endian 32-bit value at [offset], or -1 when the payload is too short. */
    fun payloadUInt32(offset: Int): Int =
        if (payload.size >= offset + 4) Utils.bytes2Int(payload.copyOfRange(offset, offset + 4))
        else -1

    override fun toString(): String =
        "PlainMessage{port=$port, code=$code, crc=$crc, crcOk=$crcOk, op=0x${op.toString(16)}, " +
            "sub=0x${sub.toString(16)}, payload=${Utils.bytesToHex(payload)}}"

    companion object {

        const val OP_DATA = 0x05
        const val OP_ACK = 0x06
    }
}
