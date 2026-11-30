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

    @Test
    fun `every captured message reassembles into a plaintext message`() {
        val frames = loadCapture()
        assertEquals(101, frames.size)
        frames.forEachIndexed { i, frame ->
            // The three messages with a flipped bit have a bad header CRC-8, so they are rejected as
            // capture errors rather than parsed into a wrong message.
            val message = EquilPlainCodec.parseMessage(response(frame.packets))
            if (i in listOf(4, 41, 100)) {
                assertNull(message, "message $i should be rejected")
            } else {
                assertNotNull(message, "message $i did not parse")
                assertEquals(4, message!!.port.length)
                assertEquals(4, message.code.length)
            }
        }
    }

    @Test
    fun `the payload CRC-16 validates for every message but the three sniffer bit errors`() {
        val frames = loadCapture()
        val bad = frames.mapIndexedNotNull { i, frame ->
            val message = EquilPlainCodec.parseMessage(response(frame.packets)) ?: return@mapIndexedNotNull i
            if (message.crcOk) null else i
        }
        // The three failures are the same short 0101 reply, each with one flipped bit; their header
        // CRC-8 fails as well, which is what marks them as capture errors rather than protocol ones.
        assertEquals(listOf(4, 41, 100), bad)
        bad.forEach { i ->
            assertFalse(EquilPlainCodec.validatePacket(frames[i].packets.first()), "message $i should have a bad header CRC-8")
        }
    }

    @Test
    fun `the header CRC-8 validates for every packet but the five sniffer bit errors`() {
        val frames = loadCapture()
        val bad = mutableListOf<Pair<Int, Int>>()
        frames.forEachIndexed { i, frame ->
            frame.packets.forEachIndexed { j, packet ->
                if (!EquilPlainCodec.validatePacket(packet)) bad.add(i to j)
            }
        }
        assertEquals(5, bad.size)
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
            val requestPort = EquilPlainCodec.parseMessage(response(request.packets))!!.port
            val replyPort = EquilPlainCodec.parseMessage(response(reply.packets))!!.port
            assertEquals(EquilPlainCodec.replyPort(requestPort), replyPort, "message ${i + 1}")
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
            val message = EquilPlainCodec.parseMessage(response(frame.packets))!!
            if (frame.direction == "M2S") {
                // A request that opens a connection carries 0000; every later one carries the code of
                // the reply before it. The capture's first message of a connection is not always a
                // request (two connections start with the pump's reply), so both are accepted there.
                val opensConnection = frames.subList(0, i).none { it.accessAddress == frame.accessAddress }
                if (opensConnection) {
                    assertEquals(EquilPlainCodec.ZERO_CODE, message.code, "opening request $i")
                } else {
                    assertEquals(carried, message.code, "request $i")
                }
                checked++
            } else {
                carried = message.code
            }
        }
        assertEquals(58, checked)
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
            val requestMessage = EquilPlainCodec.parseMessage(response(request.packets))!!
            val replyMessage = EquilPlainCodec.parseMessage(response(reply.packets))!!
            // The reply's code is the request's CRC-16, i.e. the two bytes at wire[4:6].
            val requestWire = EquilPlainCodec.reassemble(request.packets)
            assertEquals(Utils.bytesToHex(requestWire.copyOfRange(4, 6)), replyMessage.code, "message ${i + 1}")
            checked++
        }
        assertEquals(43, checked)
    }

    @Test
    fun `rebuilding every captured message reproduces its packets byte for byte`() {
        val frames = loadCapture()
        var rebuilt = 0
        frames.forEachIndexed { i, frame ->
            val message = EquilPlainCodec.parseMessage(response(frame.packets)) ?: return@forEachIndexed
            val index = frame.packets.first()[4].toInt() and 0x3F
            val built = EquilPlainCodec.buildMessage(message.port, message.code, message.data, index)
            val expected = frame.packets.map { Utils.bytesToHex(it) }
            val actual = built.send.map { Utils.bytesToHex(it.array()) }
            assertEquals(expected, actual, "message $i")
            rebuilt++
        }
        assertEquals(98, rebuilt)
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
        assertEquals(6 + 6, packet.size)
        assertEquals(0x80, packet[4].toInt() and 0x80)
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
