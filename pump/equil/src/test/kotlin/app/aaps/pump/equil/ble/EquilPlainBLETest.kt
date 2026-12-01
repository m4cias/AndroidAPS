package app.aaps.pump.equil.ble

import app.aaps.core.interfaces.logging.AAPSLogger
import app.aaps.core.interfaces.pump.ble.BleAdapter
import app.aaps.core.interfaces.pump.ble.BleGatt
import app.aaps.core.interfaces.pump.ble.BleScanner
import app.aaps.core.interfaces.rx.bus.RxBus
import app.aaps.core.keys.interfaces.Preferences
import app.aaps.pump.equil.manager.EquilManager
import app.aaps.pump.equil.manager.Utils
import app.aaps.pump.equil.manager.command.plain.PlainBasalGet
import app.aaps.pump.equil.manager.command.plain.PlainDevicesGet
import app.aaps.pump.equil.manager.command.plain.PlainResistanceGet
import app.aaps.pump.equil.manager.plain.EquilPlainCodec
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

/**
 * The plaintext link's session handling: the code and the packet counter carried from one command to
 * the next, and a second command on an open link actually being sent.
 */
class EquilPlainBLETest {

    private val aapsLogger: AAPSLogger = mock()
    private val bleTransport: EquilBleTransport = mock()
    private val gatt: BleGatt = mock()
    private val scanner: BleScanner = mock()
    private val bleAdapter: BleAdapter = mock()
    private val rxBus: RxBus = mock()
    private val equilManager: EquilManager = mock()
    private val preferences: Preferences = mock()

    private lateinit var ble: EquilPlainBLE

    @BeforeEach
    fun setUp() {
        whenever(bleTransport.gatt).thenReturn(gatt)
        whenever(bleTransport.scanner).thenReturn(scanner)
        whenever(bleTransport.adapter).thenReturn(bleAdapter)
        whenever(equilManager.equilState).thenReturn(EquilManager.EquilState().apply { address = "AA:BB:CC:DD:EE:FF" })
        ble = EquilPlainBLE(aapsLogger, bleTransport, rxBus)
        ble.init(equilManager)
    }

    /** Put the link in the state onDescriptorWritten leaves it in. */
    private fun openLink() {
        ble.isConnected = true
        ble.onDescriptorWritten()
    }

    @Test
    fun `the first command on a link carries the zero code`() {
        val cmd = PlainDevicesGet(aapsLogger, preferences, equilManager)
        openLink()

        ble.writeCmd(cmd)

        assertEquals(EquilPlainCodec.ZERO_CODE, cmd.code)
        verify(gatt).writeCharacteristic(any())
    }

    @Test
    fun `a second command on the same link carries the first reply's CRC-16`() {
        val first = PlainDevicesGet(aapsLogger, preferences, equilManager)
        openLink()
        ble.writeCmd(first)
        // The pump's device record, capture message 6. Its CRC-16 is 4EBB.
        first.handleReply(
            app.aaps.pump.equil.manager.plain.PlainMessage(
                "0000", "FA80", "4EBB", true,
                Utils.hexStringToBytes("050000000000000000020000000000000000D0070000")
            )
        )

        val second = PlainResistanceGet(aapsLogger, preferences, equilManager)
        ble.writeCmd(second)

        assertEquals("4EBB", second.code)
    }

    @Test
    fun `a second command on the same link is actually sent`() {
        val first = PlainDevicesGet(aapsLogger, preferences, equilManager)
        openLink()
        ble.writeCmd(first)
        first.handleReply(
            app.aaps.pump.equil.manager.plain.PlainMessage(
                "0000", "FA80", "4EBB", true,
                Utils.hexStringToBytes("050000000000000000020000000000000000D0070000")
            )
        )

        val second = PlainResistanceGet(aapsLogger, preferences, equilManager)
        ble.writeCmd(second)

        val sent = argumentCaptor<ByteArray>()
        // Once for the first command, once for the second.
        verify(gatt, org.mockito.kotlin.times(2)).writeCharacteristic(sent.capture())
            // A resistance read is short enough for one packet.
            val packet = sent.lastValue
            assertEquals(1, sent.allValues.size)
            // The resistance read is `02 02 FF` on port 0415, carrying the code of the reply before it.
            val wire = EquilPlainCodec.reassemble(listOf(packet))
            assertEquals("0415", Utils.bytesToHex(wire.copyOfRange(0, 2)))
            assertEquals("4EBB", Utils.bytesToHex(wire.copyOfRange(2, 4)))
            assertEquals("0202FF", Utils.bytesToHex(wire.copyOfRange(6, wire.size)))
    }

    @Test
    fun `the packet counter continues across commands on one link`() {
        val first = PlainDevicesGet(aapsLogger, preferences, equilManager)
        openLink()
        ble.writeCmd(first)
        first.handleReply(
            app.aaps.pump.equil.manager.plain.PlainMessage(
                "0000", "FA80", "4EBB", true,
                Utils.hexStringToBytes("050000000000000000020000000000000000D0070000")
            )
        )

        val second = PlainBasalGet(aapsLogger, preferences, equilManager)
        ble.writeCmd(second)

        assertEquals(1, second.index)
    }

    @Test
    fun `a plaintext command never scans for the pump`() {
        val cmd = PlainDevicesGet(aapsLogger, preferences, equilManager)

        ble.writeCmd(cmd)

        // No link: it connects straight to the stored address instead of scanning.
        verify(scanner, never()).startScan()
    }
}