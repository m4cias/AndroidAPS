package app.aaps.pump.equil.manager.plain

import app.aaps.pump.equil.manager.Crc
import app.aaps.pump.equil.manager.EquilResponse
import app.aaps.pump.equil.manager.Utils
import java.nio.ByteBuffer

/**
 * Framing of the official Microtech PDA remote, which talks to the pump in plaintext.
 *
 * The wire layout, verified byte-exactly against all 101 messages of the reference capture:
 *
 * ```
 * wire   = port(2) || code(2) || crc16(2) || data
 * crc16  = CRC-16/ARC over port || code || data, stored little-endian
 * ```
 *
 * and `wire` is chopped into 10-byte chunks, each prefixed with the same 6-byte header the encrypted
 * protocol uses:
 *
 * ```
 * pkt[i] = 00 00 plen off ctrl crc8 || wire[10i : 10i+10]
 *
 *   plen = 6 + number of wire bytes actually carried
 *   off  = 10 * i
 *   ctrl = (index & 0x3F) | 0x40 when data[0] == 0x00 | 0x80 on the last packet
 *   crc8 = CRC-8/Maxim over the first five header bytes
 * ```
 *
 * Bit 6 of the control byte is set exactly when the message body starts with `0x00`, i.e. on the
 * "next" step of a multi-part exchange (`00 01 01`, `00 02 01`). Verified 15/15 both ways on the
 * capture: every message with `data[0] == 0x00` has it, and no other message does.
 *
 * Two rules make an exchange work, both verified on the capture:
 *
 * - **The reply port is the request port with its two bytes swapped**: `0105` -> `0501`,
 *   `0415` -> `1504`; `0000`, `0404`, `0505` and `0101` are their own reply port.
 * - **The code is chained**: `code(reply) == crc16(request)` and
 *   `code(request N+1) == crc16(reply N)`. A fresh connection starts with `0000`. The pump also
 *   accepts `0000` on every request, so the chain is optional but is what the remote does.
 */
object EquilPlainCodec {

    /** Bytes of wire carried by one packet. */
    const val CHUNK = 10

    /** Bytes of header in front of every packet's wire chunk. */
    const val HEADER = 6

    /**
     * Build the BLE packets carrying one plaintext message.
     *
     * @param port 2-byte port as 4 hex chars, e.g. `"0404"`.
     * @param code 2-byte session token as 4 hex chars, `"0000"` for a fresh command.
     * @param data the message body, `op(1) || sub(1) || payload`.
     * @param index the packet counter, bits 0..5 of the control byte.
     */
    fun buildMessage(port: String, code: String, data: ByteArray, index: Int, createTime: Long = System.currentTimeMillis()): EquilResponse {
        val head = Utils.hexStringToBytes(port) + Utils.hexStringToBytes(code)
        val wire = buildWire(head, data)
        val response = EquilResponse(createTime)
        val chunks = if (wire.isEmpty()) listOf(ByteArray(0)) else wire.toList().chunked(CHUNK).map { it.toByteArray() }
        chunks.forEachIndexed { i, chunk ->
            val last = i == chunks.size - 1
            val next = data.isNotEmpty() && data[0] == 0x00.toByte()
            val ctrl = (index and 0x3F) or (if (next) 0x40 else 0x00) or (if (last) 0x80 else 0x00)
            val header = byteArrayOf(0x00, 0x00, (HEADER + chunk.size).toByte(), (CHUNK * i).toByte(), ctrl.toByte(), 0x00)
            header[5] = Crc.crc8Maxim(header.copyOfRange(0, 5)).toByte()
            val packet = ByteArray(HEADER + chunk.size)
            System.arraycopy(header, 0, packet, 0, HEADER)
            System.arraycopy(chunk, 0, packet, HEADER, chunk.size)
            response.add(ByteBuffer.wrap(packet))
        }
        return response
    }

    /** `port(2) || code(2) || crc16(2) || data`, with the CRC little-endian over everything else. */
    fun buildWire(head: ByteArray, data: ByteArray): ByteArray {
        require(head.size == 4) { "head must be port(2) + code(2), was ${head.size} bytes" }
        val crc = Crc.getCRC(head + data)
        // Crc.getCRC returns the CRC big-endian; the wire carries it little-endian.
        return head + byteArrayOf(crc[1], crc[0]) + data
    }

    /**
     * Reassemble the packets of one message into a [PlainMessage].
     *
     * @return null when the packets do not form a message (too short, or a header CRC-8 mismatch).
     */
    fun parseMessage(response: EquilResponse): PlainMessage? = parsePackets(response.send.map { it.array() })

    /** [parseMessage] over raw packets, for a caller that collects them itself. */
    fun parsePackets(packets: List<ByteArray>): PlainMessage? {
        if (packets.isEmpty()) return null
        // Every packet's header CRC-8 must validate: a corrupted continuation packet would otherwise
        // silently corrupt the message body.
        if (packets.any { !validatePacket(it) }) return null
        if (!isMessageStart(packets.first())) return null
        val wire = reassemble(packets)
        if (wire.size < 6) return null
        val port = Utils.bytesToHex(wire.copyOfRange(0, 2))
        val code = Utils.bytesToHex(wire.copyOfRange(2, 4))
        val crcWire = wire.copyOfRange(4, 6)
        val data = wire.copyOfRange(6, wire.size)
        val crc = Crc.getCRC(wire.copyOfRange(0, 4) + data)
        val crcOk = crc[1] == crcWire[0] && crc[0] == crcWire[1]
        return PlainMessage(port, code, Utils.bytesToHex(crcWire), crcOk, data)
    }

    /** Whether [packet] is the last of its message: bit 7 of the control byte. */
    fun isLastPacket(packet: ByteArray): Boolean = packet.size > 4 && (packet[4].toInt() and 0x80) != 0

    /** `wire = pkt0[6:16] || pkt1[6:] || pkt2[6:] ...` */
    fun reassemble(packets: List<ByteArray>): ByteArray {
        if (packets.isEmpty()) return ByteArray(0)
        val out = ArrayList<Byte>()
        packets.forEach { packet ->
            for (j in HEADER until packet.size) out.add(packet[j])
        }
        return out.toByteArray()
    }

    /** CRC-8/Maxim over the first five header bytes. */
    fun validatePacket(packet: ByteArray): Boolean {
        if (packet.size < HEADER) return false
        return (packet[5].toInt() and 0xFF) == Crc.crc8Maxim(packet.copyOfRange(0, 5))
    }

    /**
     * Whether [packet] can start a message: a header CRC-8 that validates and at least the 4 bytes of
     * port and code.
     */
    fun isMessageStart(packet: ByteArray): Boolean =
        packet.size >= HEADER + 4 && validatePacket(packet)

    /** The port the pump answers on: the request port with its two bytes swapped. */
    fun replyPort(port: String): String {
        require(port.length == 4) { "port must be 4 hex chars, was '$port'" }
        return port.substring(2, 4) + port.substring(0, 2)
    }

    /**
     * The code to put on the next request: the CRC-16 of the reply, or `0000` when there is none.
     *
     * The pump echoes the request's CRC-16 in the reply's `code` field, so the reply's own CRC-16 is
     * what the next request must carry. Verified 43/43 on the capture.
     */
    fun nextCode(reply: PlainMessage?): String = reply?.crc ?: ZERO_CODE

    const val ZERO_CODE = "0000"
}
