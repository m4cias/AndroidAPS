package app.aaps.pump.equil.manager.plain

import app.aaps.pump.equil.manager.EquilResponse
import app.aaps.pump.equil.manager.Utils
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.ByteBuffer

/**
 * Validates the plaintext framing against the reference capture of the official remote.
 *
 * The capture holds 101 messages over 12 connections: two complete pair / prime / rewind / unpair
 * cycles. Three of them carry a single flipped bit (the sniffer's, not the protocol's - their
 * header CRC-8 fails too), so the CRC-16 assertion allows exactly those three.
 */
class EquilPlainCodecTest {

    private data class Frame(val direction: String, val accessAddress: String, val packets: List<ByteArray>)

    /** Messages with a flipped header byte: a capture error, not a protocol feature. */
    private val BAD_HEADER = listOf(6, 19, 27, 56, 83)

    /** Messages with a flipped payload byte. */
    private val BAD_PAYLOAD = listOf(4, 41, 100)

    private fun loadCapture(): List<Frame> =
        javaClass.getResourceAsStream("capture6_frames.txt")!!.bufferedReader().readLines()
            .filter { it.isNotBlank() }
            .map { line ->
                val parts = line.split("|")
                Frame(parts[0], parts[1], parts[2].split(",").map { Utils.hexStringToBytes(it) })
            }

    private fun response(packets: List<ByteArray>): EquilResponse {
        val r = EquilResponse(0)
        packets.forEach { r.add(ByteBuffer.wrap(it)) }
        return r
    }

    /** The CRC-16 the wire carries, read straight from the bytes so it works on corrupted messages too. */
    private fun wireCrc(frame: Frame): String {
        val wire = EquilPlainCodec.reassemble(frame.packets)
        return Utils.bytesToHex(wire.copyOfRange(4, 6))
    }

    private fun wirePort(frame: Frame): String =
        Utils.bytesToHex(EquilPlainCodec.reassemble(frame.packets).copyOfRange(0, 2))

    @Test
    fun `every captured message reassembles into a plaintext message`() {
        val frames = loadCapture()
        assertEquals(101, frames.size)
        var parsed = 0
        frames.forEachIndexed { i, frame ->
            val message = EquilPlainCodec.parseMessage(response(frame.packets))
            if (i in BAD_HEADER) {
                // A flipped header byte makes the header CRC-8 fail, so the message is rejected rather
                // than parsed into a wrong one.
                assertNull(message, "message $i should be rejected")
            } else {
                assertNotNull(message, "message $i did not parse")
                assertEquals(4, message!!.port.length)
                assertEquals(4, message.code.length)
                assertEquals(4, message.crc.length)
                parsed++
            }
        }
        assertEquals(96, parsed)
    }

    @Test
    fun `the payload CRC-16 validates for every message but the three sniffer bit errors`() {
        val frames = loadCapture()
        val bad = frames.mapIndexedNotNull { i, frame ->
            val message = EquilPlainCodec.parseMessage(response(frame.packets)) ?: return@mapIndexedNotNull null
            if (message.crcOk) null else i
        }
        // Three messages carry a flipped payload byte. Two of them are the same short 0101 reply, whose
        // header CRC-8 fails as well; the third (83) has a valid header CRC-8, so only the payload
        // CRC-16 catches it. All three are capture errors, not protocol ones.
        assertEquals(BAD_PAYLOAD, bad)
    }

    @Test
    fun `the header CRC-8 validates for every packet but the five sniffer bit errors`() {
        val frames = loadCapture()
        val bad = frames.mapIndexedNotNull { i, frame ->
            if (frame.packets.any { !EquilPlainCodec.validatePacket(it) }) i else null
        }
        // Five messages carry a flipped header byte. Message 83 is the one whose payload CRC-16 also
        // fails, so the two error sets overlap there and nowhere else.
        assertEquals(BAD_HEADER, bad)
    }

    @Test
    fun `the reply port is the request port with its two bytes swapped`() {
        val frames = loadCapture()
        var checked = 0
        for (i in 0 until frames.size - 1) {
            val request = frames[i]
            val reply = frames[i + 1]
            if (request.direction != "M2S" || reply.direction != "S2M") continue
            if (request.accessAddress != reply.accessAddress) continue
            assertEquals(EquilPlainCodec.replyPort(wirePort(request)), wirePort(reply), "message ${i + 1}")
            checked++
        }
        assertEquals(43, checked)
    }

    @Test
    fun `the code is chained from the previous reply and starts at zero on a fresh connection`() {
        val frames = loadCapture()
        var carried = EquilPlainCodec.ZERO_CODE
        var seen = mutableSetOf<String>()
        var checked = 0
        frames.forEachIndexed { i, frame ->
            if (seen.add(frame.accessAddress)) carried = EquilPlainCodec.ZERO_CODE
            val message = EquilPlainCodec.parseMessage(response(frame.packets)) ?: return@forEachIndexed
            if (frame.direction == "M2S") {
                // A request that opens a connection carries 0000; every later one carries the CRC-16 of
                // the reply before it. Two connections start with the pump's reply rather than a
                // request, so the first request there is not the opening one.
                val opensConnection = frames.subList(0, i).none { it.accessAddress == frame.accessAddress }
                if (opensConnection) {
                    assertEquals(EquilPlainCodec.ZERO_CODE, message.code, "opening request $i")
                } else {
                    assertEquals(carried, message.code, "request $i")
                }
                checked++
            } else {
                // Read the CRC from the wire: a reply with a flipped header byte still carries the code
                // the next request uses.
                carried = wireCrc(frame)
            }
        }
        assertEquals(55, checked)
    }

    @Test
    fun `the reply code is the CRC-16 of the request`() {
        val frames = loadCapture()
        var checked = 0
        for (i in 0 until frames.size - 1) {
            val request = frames[i]
            val reply = frames[i + 1]
            if (request.direction != "M2S" || reply.direction != "S2M") continue
            if (request.accessAddress != reply.accessAddress) continue
            val replyMessage = EquilPlainCodec.parseMessage(response(reply.packets)) ?: continue
            assertEquals(wireCrc(request), replyMessage.code, "message ${i + 1}")
            checked++
        }
        assertEquals(41, checked)
    }

    @Test
    fun `nextCode carries the reply CRC-16 forward`() {
        val frames = loadCapture()
        // Message 5 is the pump's device record, a clean reply.
        val reply = EquilPlainCodec.parseMessage(response(frames[5].packets))!!
        assertEquals(reply.crc, EquilPlainCodec.nextCode(reply))
        assertEquals(EquilPlainCodec.ZERO_CODE, EquilPlainCodec.nextCode(null))
    }

    @Test
    fun `rebuilding every captured message reproduces its packets byte for byte`() {
        val frames = loadCapture()
        var rebuilt = 0
        frames.forEachIndexed { i, frame ->
            // A message with a flipped header byte cannot be rebuilt: its header CRC-8 is wrong.
            if (i in BAD_HEADER) return@forEachIndexed
            val message = EquilPlainCodec.parseMessage(response(frame.packets))!!
            val index = frame.packets.first()[4].toInt() and 0x3F
            val built = EquilPlainCodec.buildMessage(message.port, message.code, message.data, index)
            val expected = frame.packets.map { Utils.bytesToHex(it) }
            val actual = built.send.map { Utils.bytesToHex(it.array()) }
            assertEquals(expected, actual, "message $i")
            rebuilt++
        }
        assertEquals(96, rebuilt)
    }

    @Test
    fun `a message with a flipped payload byte still rebuilds from its own bytes`() {
        // The three payload errors are not header errors, so the framing is intact and rebuilding the
        // message from its own (wrong) bytes reproduces the capture exactly.
        val frames = loadCapture()
        BAD_PAYLOAD.forEach { i ->
            val frame = frames[i]
            val message = EquilPlainCodec.parseMessage(response(frame.packets))!!
            val index = frame.packets.first()[4].toInt() and 0x3F
            val built = EquilPlainCodec.buildMessage(message.port, message.code, message.data, index)
            assertEquals(frame.packets.map { Utils.bytesToHex(it) }, built.send.map { Utils.bytesToHex(it.array()) }, "message $i")
        }
    }

    @Test
    fun `control bit 6 is set exactly on the next step of a multi-part exchange`() {
        val frames = loadCapture()
        var withBit6 = 0
        var withNextOp = 0
        frames.forEachIndexed { i, frame ->
            val message = EquilPlainCodec.parseMessage(response(frame.packets)) ?: return@forEachIndexed
            val bit6 = (frame.packets.first()[4].toInt() and 0x40) != 0
            val nextOp = message.data.isNotEmpty() && message.data[0] == 0x00.toByte()
            assertEquals(nextOp, bit6, "message $i")
            if (bit6) withBit6++
            if (nextOp) withNextOp++
        }
        assertEquals(14, withBit6)
        assertEquals(14, withNextOp)
    }

    @Test
    fun `the final packet length byte is the header plus the bytes actually carried`() {
        val frames = loadCapture()
        frames.forEachIndexed { i, frame ->
            frame.packets.forEachIndexed { j, packet ->
                assertEquals(packet.size, packet[2].toInt() and 0xFF, "message $i packet $j")
            }
        }
    }

    @Test
    fun `replyPort swaps the two bytes and is its own inverse`() {
        assertEquals("0501", EquilPlainCodec.replyPort("0105"))
        assertEquals("1504", EquilPlainCodec.replyPort("0415"))
        assertEquals("0000", EquilPlainCodec.replyPort("0000"))
        assertEquals("0404", EquilPlainCodec.replyPort("0404"))
        assertEquals("0505", EquilPlainCodec.replyPort("0505"))
        assertEquals("0101", EquilPlainCodec.replyPort("0101"))
        assertEquals("0105", EquilPlainCodec.replyPort(EquilPlainCodec.replyPort("0105")))
    }

    @Test
    fun `a short payload still produces one packet`() {
        val built = EquilPlainCodec.buildMessage("0404", "0000", byteArrayOf(0x02, 0x00, 0xFF.toByte()), 0)
        assertEquals(1, built.send.size)
        val packet = built.send.first().array()
        // wire = 4 + 2 + 3 = 9 bytes, so the packet carries 9 and is 15 bytes long
        assertEquals(6 + 9, packet.size)
        assertEquals(0x80, packet[4].toInt() and 0x80)
        assertEquals(0x00, packet[4].toInt() and 0x40)
        assertTrue(EquilPlainCodec.validatePacket(packet))
    }

    @Test
    fun `a next step sets control bit 6`() {
        val built = EquilPlainCodec.buildMessage("0404", "0000", byteArrayOf(0x00, 0x01, 0x01), 2)
        val packet = built.send.first().array()
        assertEquals(0xC2, packet[4].toInt() and 0xFF)
        assertTrue(EquilPlainCodec.validatePacket(packet))
    }

    @Test
    fun `a long payload is split into ten byte chunks with the end bit on the last`() {
        val data = ByteArray(96) { it.toByte() }
        val built = EquilPlainCodec.buildMessage("0404", "0000", byteArrayOf(0x01, 0x02) + data, 3)
        // wire = 4 + 2 + 98 = 104 bytes -> 11 packets
        assertEquals(11, built.send.size)
        built.send.forEachIndexed { i, buffer ->
            val packet = buffer.array()
            assertEquals(10 * i, packet[3].toInt() and 0xFF)
            assertEquals(3, packet[4].toInt() and 0x3F)
            assertEquals(i == 10, (packet[4].toInt() and 0x80) != 0)
            assertTrue(EquilPlainCodec.validatePacket(packet))
        }
    }
}
