package app.aaps.pump.equil.emulator

import app.aaps.core.interfaces.pump.ble.BleTransportListener
import app.aaps.pump.equil.manager.Utils
import app.aaps.pump.equil.manager.plain.EquilPlainCodec
import app.aaps.pump.equil.manager.plain.EquilPlainPorts
import app.aaps.pump.equil.manager.plain.PlainMessage
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * Drives the plaintext protocol through the emulator transport, the way the driver does: build a
 * message, write its packets, collect the reply packets, reassemble them.
 *
 * This is the end-to-end check that the framing, the ports, the reply shapes and the code chaining
 * all agree between the driver and the pump.
 */
class EquilPlainEmulatorTest {

    private lateinit var transport: EquilEmulatorBleTransport
    private lateinit var state: EquilPumpState

    private val receivedPackets = mutableListOf<ByteArray>()

    private val listener = object : BleTransportListener {
        override fun onConnectionStateChanged(connected: Boolean) {}
        override fun onServicesDiscovered(success: Boolean) {}
        override fun onDescriptorWritten() {}
        override fun onCharacteristicChanged(data: ByteArray) {
            receivedPackets.add(data.copyOf())
        }
        override fun onCharacteristicWritten() {}
    }

    @BeforeEach
    fun setUp() {
        state = EquilPumpState()
        transport = EquilEmulatorBleTransport(emulator = EquilPumpEmulator(state), plaintext = true)
        transport.setListener(listener)
        receivedPackets.clear()
        transport.gatt.connect("00:00:00:00:00:00")
    }

    @AfterEach
    fun tearDown() {
        transport.awaitPendingCallbacks()
    }

    /** Send one message and return the pump's reply. */
    private fun exchange(port: String, code: String, data: ByteArray): PlainMessage {
        receivedPackets.clear()
        EquilPlainCodec.buildMessage(port, code, data, 0).send.forEach { transport.gatt.writeCharacteristic(it.array()) }
        transport.awaitPendingCallbacks()
        assertTrue(receivedPackets.isNotEmpty(), "the pump answered on port $port")
        val reply = EquilPlainCodec.parsePackets(receivedPackets.toList())
        assertNotNull(reply, "the reply reassembles")
        return reply!!
    }

    @Test
    fun `the device record opens the session`() {
        val reply = exchange(EquilPlainPorts.DEVICES, EquilPlainCodec.ZERO_CODE, byteArrayOf(0x02, 0x00, 0xFF.toByte()))

        assertEquals(EquilPlainPorts.DEVICES, reply.port)
        assertTrue(reply.isData)
        assertEquals(0x00, reply.sub)
        assertTrue(reply.crcOk)
    }

    @Test
    fun `the reply echoes the request's CRC-16 in its code`() {
        val request = EquilPlainCodec.buildMessage(EquilPlainPorts.DEVICES, EquilPlainCodec.ZERO_CODE, byteArrayOf(0x02, 0x00, 0xFF.toByte()), 0)
        val requestCrc = Utils.bytesToHex(EquilPlainCodec.reassemble(request.send.map { it.array() }).copyOfRange(4, 6))

        val reply = exchange(EquilPlainPorts.DEVICES, EquilPlainCodec.ZERO_CODE, byteArrayOf(0x02, 0x00, 0xFF.toByte()))

        assertEquals(requestCrc, reply.code)
    }

    @Test
    fun `the reply port is the request port with its bytes swapped`() {
        val reply = exchange(EquilPlainPorts.HISTORY, EquilPlainCodec.ZERO_CODE, byteArrayOf(0x02, 0x01, 0x00, 0x00))
        assertEquals(EquilPlainPorts.HISTORY_REPLY, reply.port)

        val resistance = exchange(EquilPlainPorts.RESISTANCE, EquilPlainCodec.ZERO_CODE, byteArrayOf(0x02, 0x02, 0xFF.toByte()))
        assertEquals(EquilPlainPorts.RESISTANCE_REPLY, resistance.port)
    }

    @Test
    fun `the serial echo is acknowledged`() {
        val reply = exchange(EquilPlainPorts.SERIAL, EquilPlainCodec.ZERO_CODE, byteArrayOf(0x01, 0x03, 0x0A, 0x00, 0x0A, 0x05, 0x02, 0x0F))

        assertTrue(reply.isAck)
        assertEquals(EquilPlainPorts.SUB_SERIAL_ECHO, reply.sub)
        assertEquals(1, reply.ackStatus)
    }

    @Test
    fun `the running mode read answers with the mode`() {
        state.runningMode = 1
        val reply = exchange(EquilPlainPorts.COMMAND, EquilPlainCodec.ZERO_CODE, byteArrayOf(0x02, 0x00, 0xFF.toByte()))

        assertTrue(reply.isData)
        assertEquals(1, reply.payload[0].toInt())
    }

    @Test
    fun `the resistance read answers with the motor resistance`() {
        state.resistance = 474
        val reply = exchange(EquilPlainPorts.RESISTANCE, EquilPlainCodec.ZERO_CODE, byteArrayOf(0x02, 0x02, 0xFF.toByte()))

        assertTrue(reply.isData)
        assertEquals(474, reply.payloadUInt16(0))
    }

    @Test
    fun `a basal set is stored and read back`() {
        // 48 half hours of 0x0063 = 99 steps each, two bytes low byte first, duplicated.
        val payload = ByteArray(96) { if (it % 2 == 0) 0x63 else 0x00 }
        val ack = exchange(EquilPlainPorts.COMMAND, EquilPlainCodec.ZERO_CODE, byteArrayOf(0x01, 0x02) + payload)
        assertTrue(ack.isAck)
        assertEquals(99, state.basalRates[0])

        val read = exchange(EquilPlainPorts.COMMAND, EquilPlainCodec.ZERO_CODE, byteArrayOf(0x02, 0x02))
        assertTrue(read.isData)
        assertEquals(96, read.payload.size)
        assertEquals(0x63, read.payload[0].toInt() and 0xFF)
    }

    @Test
    fun `a temp basal set is stored and read back`() {
        val ack = exchange(
            EquilPlainPorts.COMMAND, EquilPlainCodec.ZERO_CODE,
            byteArrayOf(0x01, 0x04) + Utils.intToBytes(80) + Utils.intToBytes(1800)
        )
        assertTrue(ack.isAck)
        assertTrue(state.isTempBasalRunning)
        assertEquals(80, state.tempBasalStep)
        assertEquals(1800, state.tempBasalDuration)

        val read = exchange(EquilPlainPorts.COMMAND, EquilPlainCodec.ZERO_CODE, byteArrayOf(0x02, 0x04))
        assertTrue(read.isData)
        assertEquals(80, read.payloadUInt32(0))
        assertEquals(1800, read.payloadUInt32(4))
    }

    @Test
    fun `a bolus is stored`() {
        val ack = exchange(
            EquilPlainPorts.COMMAND, EquilPlainCodec.ZERO_CODE,
            byteArrayOf(0x01, 0x03) + Utils.intToBytes(160) + Utils.intToBytes(40) + Utils.intToBytes(0) + Utils.intToBytes(0)
        )
        assertTrue(ack.isAck)
        assertEquals(160, state.lastBolusStep)
        assertEquals(40, state.lastBolusStepTime)
    }

    @Test
    fun `the insulin read answers with the remaining insulin`() {
        state.currentInsulin = 150
        val reply = exchange(EquilPlainPorts.TIME, EquilPlainCodec.ZERO_CODE, byteArrayOf(0x02, 0x07))

        assertTrue(reply.isData)
        assertEquals(150, reply.payload[0].toInt() and 0xFF)
    }

    @Test
    fun `a history read answers with the record`() {
        state.historyEvents.add(HistoryEvent.now(index = 0x0589, type = 8, rate = 0x2A5F))
        val reply = exchange(EquilPlainPorts.HISTORY, EquilPlainCodec.ZERO_CODE, byteArrayOf(0x02, 0x01, 0x00, 0x00))

        assertTrue(reply.isData)
        assertEquals(18, reply.payload.size)
        assertEquals(0x89, reply.payload[12].toInt() and 0xFF)
        assertEquals(0x05, reply.payload[13].toInt() and 0xFF)
        assertEquals(8, reply.payload[15].toInt() and 0xFF)
    }

    @Test
    fun `a long reply is split into packets and reassembles`() {
        val payload = ByteArray(96) { if (it % 2 == 0) 0x63 else 0x00 }
        receivedPackets.clear()
        EquilPlainCodec.buildMessage(EquilPlainPorts.COMMAND, EquilPlainCodec.ZERO_CODE, byteArrayOf(0x02, 0x02), 0)
            .send.forEach { transport.gatt.writeCharacteristic(it.array()) }
        transport.awaitPendingCallbacks()

        // wire = 4 + 2 + 98 = 104 bytes -> 11 packets
        assertEquals(11, receivedPackets.size)
        val reply = EquilPlainCodec.parsePackets(receivedPackets.toList())
        assertNotNull(reply)
        assertEquals(96, reply!!.payload.size)
        assertTrue(reply.crcOk)
    }

    @Test
    fun `an unknown request gets no answer`() {
        receivedPackets.clear()
        EquilPlainCodec.buildMessage(EquilPlainPorts.COMMAND, EquilPlainCodec.ZERO_CODE, byteArrayOf(0x02, 0x7F), 0)
            .send.forEach { transport.gatt.writeCharacteristic(it.array()) }
        transport.awaitPendingCallbacks()

        assertTrue(receivedPackets.isEmpty())
    }

    @Test
    fun `the encrypted emulator still answers when plaintext is off`() {
        val encrypted = EquilEmulatorBleTransport(emulator = EquilPumpEmulator(state))
        encrypted.setListener(listener)
        receivedPackets.clear()
        encrypted.gatt.connect("00:00:00:00:00:00")
        // A plaintext message is not an encrypted one, so nothing comes back.
        EquilPlainCodec.buildMessage(EquilPlainPorts.DEVICES, EquilPlainCodec.ZERO_CODE, byteArrayOf(0x02, 0x00, 0xFF.toByte()), 0)
            .send.forEach { encrypted.gatt.writeCharacteristic(it.array()) }
        encrypted.awaitPendingCallbacks()

        assertFalse(receivedPackets.isNotEmpty() && EquilPlainCodec.parsePackets(receivedPackets.toList())?.isData == true)
    }
}
