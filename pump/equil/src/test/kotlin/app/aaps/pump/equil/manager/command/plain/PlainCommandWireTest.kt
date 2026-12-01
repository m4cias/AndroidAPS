package app.aaps.pump.equil.manager.command.plain

import app.aaps.core.interfaces.logging.AAPSLogger
import app.aaps.core.interfaces.utils.DateUtil
import app.aaps.core.keys.interfaces.Preferences
import app.aaps.pump.equil.driver.definition.BasalSchedule
import app.aaps.pump.equil.driver.definition.BasalScheduleEntry
import app.aaps.pump.equil.manager.EquilManager
import app.aaps.pump.equil.manager.Utils
import app.aaps.pump.equil.manager.plain.EquilPlainCodec
import app.aaps.pump.equil.manager.plain.EquilPlainPorts
import app.aaps.pump.equil.manager.plain.PlainMessage
import org.joda.time.Duration
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

/**
 * Checks each plaintext command against the reference capture of the official remote.
 *
 * The capture is the ground truth: the bytes a command builds must be the bytes the remote sent for
 * the same operation, and the reply the pump sent must be the reply the command accepts.
 */
class PlainCommandWireTest {

    private val aapsLogger: AAPSLogger = mock()
    private val preferences: Preferences = mock()
    private val equilManager: EquilManager = mock()
    private val dateUtil: DateUtil = mock()

    /** The wire bytes of a command, i.e. what the pump sees after reassembly. */
    private fun wire(cmd: PlainCmd): String =
        Utils.bytesToHex(EquilPlainCodec.reassemble(cmd.buildResponse().send.map { it.array() }))

    /** The message body of a command, i.e. the wire without port, code and CRC-16. */
    private fun body(cmd: PlainCmd): String = Utils.bytesToHex(cmd.requestData())

    /** A reply as the pump sent it, from the capture. */
    private fun reply(wireHex: String): PlainMessage {
        val wire = Utils.hexStringToBytes(wireHex)
        return PlainMessage(
            Utils.bytesToHex(wire.copyOfRange(0, 2)),
            Utils.bytesToHex(wire.copyOfRange(2, 4)),
            Utils.bytesToHex(wire.copyOfRange(4, 6)),
            true,
            wire.copyOfRange(6, wire.size)
        )
    }

    // --- the remote's initialisation, in its own order ---

    @Test
    fun `devices get is the remote's opening request`() {
        val cmd = PlainDevicesGet(aapsLogger, preferences, equilManager)
        assertEquals(EquilPlainPorts.DEVICES, cmd.port)
        // Capture message 5: 0000 0000 fa80 0200ff
        assertEquals("00000000FA800200FF", wire(cmd))
    }

    @Test
    fun `devices get accepts the pump's device record`() {
        val cmd = PlainDevicesGet(aapsLogger, preferences, equilManager)
        // Capture message 6, the pump's answer.
        assertTrue(cmd.handleReply(reply("0000FA804EBB050000000000000000020000000000000000D0070000")))
        assertTrue(cmd.cmdSuccess)
    }

    @Test
    fun `serial echo sends the serial BCD encoded`() {
        val cmd = PlainSerialEcho("A0A52F", aapsLogger, preferences, equilManager)
        assertEquals(EquilPlainPorts.SERIAL, cmd.port)
        // Capture message 7: 0101 4ebb 1830 01030a000a05020f
        assertEquals("01030A000A05020F", body(cmd))
    }

    @Test
    fun `serial echo accepts the pump's acknowledgement`() {
        val cmd = PlainSerialEcho("A0A52F", aapsLogger, preferences, equilManager)
        // Capture message 8.
        assertTrue(cmd.handleReply(reply("010118300422060301")))
        assertTrue(cmd.cmdSuccess)
    }

    @Test
    fun `setting set writes the remote's thresholds`() {
        // The remote's own values: lowAlarm 1600, fastBolus 160, occlusion 0, insulinUnit 0,
        // basalThreshold 240, bolusThreshold 1600. Utils.decodeSpeedToUH maps 10.0 U to 1600 and
        // 1.5 U to 240.
        val cmd = PlainSettingSet(10.0, 1.5, aapsLogger, preferences, equilManager)
        assertEquals(EquilPlainPorts.COMMAND, cmd.port)
        // Capture message 11: 0404 21b9 9d25 010500000000000000004006a00000000000f0004006
        assertEquals("010500000000000000004006A00000000000F0004006", body(cmd))
    }

    @Test
    fun `setting set accepts the pump's acknowledgement`() {
        val cmd = PlainSettingSet(10.0, 1.5, aapsLogger, preferences, equilManager)
        // Capture message 12.
        assertTrue(cmd.handleReply(reply("04049d259b05060501")))
        assertTrue(cmd.cmdSuccess)
    }

    @Test
    fun `time set writes the pump clock`() {
        val cmd = PlainTimeSet(aapsLogger, preferences, equilManager)
        assertEquals(EquilPlainPorts.TIME, cmd.port)
        // Capture message 13: 0505 9b05 d683 0100190b1a09350b - 01 00 then year, month, day, hour,
        // minute, second, weekday.
        val data = cmd.requestData()
        assertEquals(0x01, data[0].toInt())
        assertEquals(0x00, data[1].toInt())
        assertEquals(8, data.size)
    }

    @Test
    fun `time set accepts the pump's acknowledgement`() {
        val cmd = PlainTimeSet(aapsLogger, preferences, equilManager)
        // Capture message 14.
        assertTrue(cmd.handleReply(reply("0505d6830fc2060001")))
        assertTrue(cmd.cmdSuccess)
    }

    @Test
    fun `the unlabelled 0A step is the remote's own`() {
        val cmd = PlainOp0A(aapsLogger, preferences, equilManager)
        // Capture message 15: 0404 0fc2 38b2 010a01000000
        assertEquals("010A01000000", body(cmd))
    }

    @Test
    fun `alarm set writes the tone`() {
        val cmd = PlainAlarmSet(1, aapsLogger, preferences, equilManager)
        // Capture message 17: 0404 fe98 31ff 010b01000000
        assertEquals("010B01000000", body(cmd))
    }

    @Test
    fun `insulin change writes the remote's step`() {
        val cmd = PlainInsulinChange(aapsLogger, preferences, equilManager)
        // Capture message 19: 0404 3465 2d3a 0106007d0000
        assertEquals("0106007D0000", body(cmd))
    }

    // --- reads ---

    @Test
    fun `running mode get reads the mode`() {
        val cmd = PlainRunningModeGet(aapsLogger, preferences, equilManager)
        // The encrypted protocol's read, on the plaintext port: 02 00 FF.
        assertEquals("0200FF", body(cmd))
        // 05 00 + mode 1.
        assertTrue(cmd.handleReply(reply("04040000B703050001000000")))
        assertEquals(1, cmd.mode)
        assertTrue(cmd.cmdSuccess)
    }

    @Test
    fun `resistance get reads the motor resistance`() {
        val cmd = PlainResistanceGet(aapsLogger, preferences, equilManager)
        assertEquals(EquilPlainPorts.RESISTANCE, cmd.port)
        // Capture message 71: 0415 d5be 951f 0202ff
        assertEquals("0202FF", body(cmd))
        // Capture message 72: 1504 951f 679d 0502da010000 - resistance 0x01DA = 474.
        whenever(equilManager.getResistanceThreshold()).thenReturn(400)
        assertTrue(cmd.handleReply(reply("1504951F679D0502DA010000")))
        assertEquals(474, cmd.resistance)
        assertTrue(cmd.enacted)
    }

    @Test
    fun `resistance get reports the piston as not reached below the threshold`() {
        val cmd = PlainResistanceGet(aapsLogger, preferences, equilManager)
        whenever(equilManager.getResistanceThreshold()).thenReturn(500)
        assertTrue(cmd.handleReply(reply("1504951F679D0502DA010000")))
        assertEquals(474, cmd.resistance)
        assertFalse(cmd.enacted)
    }

    @Test
    fun `history get reads one record`() {
        val cmd = PlainHistoryGet(0x2A, aapsLogger, preferences, dateUtil, equilManager)
        assertEquals(EquilPlainPorts.HISTORY, cmd.port)
        // Capture message 21: 0105 ddfb 73e6 02010000 - index 0.
        assertEquals("02010000", body(PlainHistoryGet(0, aapsLogger, preferences, dateUtil, equilManager)))
        // Capture message 22: 0501 73e6 ff6c 0501 190b1a09012a5f0000000000890504080000
        assertTrue(cmd.handleReply(reply("050173E6FF6C0501190B1A09012A5F0000000000890504080000")))
        assertEquals(0x2A, cmd.historyIndex)
        // The record's own index is 0x0589 = 1417, low byte first.
        assertEquals(1417, cmd.recordIndex)
        assertEquals(8, cmd.type)
        assertTrue(cmd.cmdSuccess)
    }

    @Test
    fun `step set writes the prime step`() {
        val cmd = PlainStepSet(0x78, aapsLogger, preferences, equilManager)
        // Capture message 24: 0404 0000 b703 010700000000 - the remote primes with step 0.
        assertEquals("010700000000", body(PlainStepSet(0, aapsLogger, preferences, equilManager)))
        // The driver primes with the step it wants, in the same layout.
        assertEquals("010778000000", body(cmd))
    }

    @Test
    fun `bolus writes the amount and the duration`() {
        // 1 U at the standard speed: 160 steps, 40 s.
        val cmd = PlainBolus(1.0, aapsLogger, preferences, equilManager, 40)
        // The bolus layout is the encrypted one shifted by 6:
        // 01 03 + int32_le(step) + int32_le(seconds) + int32_le(0) + int32_le(0).
        assertEquals("0103A0000000280000000000000000000000", body(cmd))
    }

    @Test
    fun `bolus accepts the pump's acknowledgement`() {
        val cmd = PlainBolus(1.0, aapsLogger, preferences, equilManager, 40)
        assertTrue(cmd.handleReply(reply("04040000B703060301")))
        assertTrue(cmd.cmdSuccess)
    }

    @Test
    fun `temp basal set writes the rate and the duration`() {
        val cmd = PlainTempBasalSet(1.0, 30, false, aapsLogger, preferences, equilManager)
        // 1 U/h is 80 half-steps; 30 min is 1800 s.
        assertEquals("01045000000008070000", body(cmd))
    }

    @Test
    fun `temp basal get reads the running temp basal`() {
        val cmd = PlainTempBasalGet(aapsLogger, preferences, equilManager)
        assertEquals("0204", body(cmd))
        // 05 04 + int32_le(step) + int32_le(seconds)
        assertTrue(cmd.handleReply(reply("04040000B70305045000000008070000")))
        assertEquals(80, cmd.step)
        assertEquals(1800, cmd.time)
        assertTrue(cmd.cmdSuccess)
    }

    @Test
    fun `basal set writes 48 half hours`() {
        val schedule = BasalSchedule((0..23).map { BasalScheduleEntry(1.0, Duration.standardHours(it.toLong())) })
        val cmd = PlainBasalSet(schedule, aapsLogger, preferences, equilManager)
        val data = cmd.requestData()
        assertEquals(0x01, data[0].toInt())
        assertEquals(0x02, data[1].toInt())
        // 24 hours x 4 bytes
        assertEquals(2 + 96, data.size)
    }

    @Test
    fun `basal get reads 48 half hours`() {
        val cmd = PlainBasalGet(aapsLogger, preferences, equilManager)
        assertEquals("0202", body(cmd))
        // 48 half hours of 0x0063 = 99 steps = 0.61875 U/h each.
        val payload = ByteArray(96) { if (it % 2 == 0) 0x63 else 0x00 }
        assertTrue(cmd.handleReply(reply("04040000B7030502" + Utils.bytesToHex(payload))))
        assertNotNull(cmd.hourlyRates)
        assertEquals(24, cmd.hourlyRates!!.size)
        assertEquals(1.2375, cmd.hourlyRates!!.first(), 1e-9)
    }

    @Test
    fun `insulin get reads the remaining insulin`() {
        val cmd = PlainInsulinGet(aapsLogger, preferences, equilManager)
        assertEquals(EquilPlainPorts.TIME, cmd.port)
        assertEquals("0207", body(cmd))
        assertTrue(cmd.handleReply(reply("05050000B703050796000000")))
        assertEquals(150, cmd.insulin)
    }

    @Test
    fun `model set writes the running mode`() {
        val cmd = PlainModelSet(1, aapsLogger, preferences, equilManager)
        assertEquals(EquilPlainPorts.TIME, cmd.port)
        assertEquals("010001000000", body(cmd))
    }

    // --- the framing rules the driver relies on ---

    @Test
    fun `a command carries the code it was given`() {
        val cmd = PlainDevicesGet(aapsLogger, preferences, equilManager)
        cmd.code = "4EBB"
        val wire = EquilPlainCodec.reassemble(cmd.buildResponse().send.map { it.array() })
        assertEquals("4EBB", Utils.bytesToHex(wire.copyOfRange(2, 4)))
    }

    @Test
    fun `a command with no reply yet carries the zero code`() {
        val cmd = PlainDevicesGet(aapsLogger, preferences, equilManager)
        assertEquals(EquilPlainCodec.ZERO_CODE, cmd.code)
    }

    @Test
    fun `a reply on the wrong port is ignored`() {
        val cmd = PlainDevicesGet(aapsLogger, preferences, equilManager)
        // A history reply, not a device record.
        assertFalse(cmd.handleReply(reply("050173E6FF6C0501190B1A09012A5F0000000000890504080000")))
        assertFalse(cmd.cmdSuccess)
    }

    @Test
    fun `a reply with a bad CRC is ignored`() {
        val cmd = PlainDevicesGet(aapsLogger, preferences, equilManager)
        val good = reply("0000FA804EBB050000000000000000020000000000000000D0070000")
        val bad = PlainMessage(good.port, good.code, good.crc, false, good.data)
        assertFalse(cmd.handleReply(bad))
        assertFalse(cmd.cmdSuccess)
    }

    @Test
    fun `a reply split over several packets is reassembled`() {
        val cmd = PlainBasalGet(aapsLogger, preferences, equilManager)
        val payload = ByteArray(96) { if (it % 2 == 0) 0x63 else 0x00 }
        val packets = EquilPlainCodec.buildMessage("0404", "0000", byteArrayOf(0x05, 0x02) + payload, 0).send.map { it.array() }
        assertTrue(packets.size > 1)
        packets.forEachIndexed { i, packet ->
            assertNull(cmd.decodePacket(packet))
            if (i < packets.lastIndex) assertNull(cmd.hourlyRates)
        }
        assertNotNull(cmd.hourlyRates)
        assertTrue(cmd.cmdSuccess)
    }

    @Test
    fun `a plaintext command has no follow-up and no pairing step`() {
        val cmd = PlainDevicesGet(aapsLogger, preferences, equilManager)
        assertNull(cmd.nextResponse())
        assertFalse(cmd.isPairStep())
    }
}
