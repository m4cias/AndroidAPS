package app.aaps.pump.equil.manager.command.plain

import app.aaps.core.interfaces.logging.AAPSLogger
import app.aaps.core.interfaces.logging.LTag
import app.aaps.core.keys.interfaces.Preferences
import app.aaps.pump.equil.database.EquilHistoryRecord
import app.aaps.pump.equil.manager.EquilManager
import app.aaps.pump.equil.manager.Utils
import app.aaps.pump.equil.manager.plain.EquilPlainPorts
import app.aaps.pump.equil.manager.plain.PlainMessage

/**
 * The remote's second command: it echoes the pump's serial back, BCD-encoded.
 *
 * The remote sends `01 03` followed by the serial it read from the advertisement, e.g.
 * `01 03 0A 00 0A 05 02 0F` for serial `A0A52F`. The pump acknowledges with `06 03 01`.
 *
 * The serial is BCD: each character becomes one nibble, so `A0A52F` is `0A 00 0A 05 02 0F`. The
 * encrypted driver builds the same bytes in `CmdPair` via `convertString` + hex decode.
 */
class PlainSerialEcho(
    private val serialNumber: String,
    aapsLogger: AAPSLogger,
    preferences: Preferences,
    equilManager: EquilManager
) : PlainCmd(System.currentTimeMillis(), aapsLogger, preferences, equilManager) {

    override val port: String = EquilPlainPorts.SERIAL

    override fun requestData(): ByteArray =
        byteArrayOf(0x01, EquilPlainPorts.SUB_SERIAL_ECHO.toByte()) + bcdSerial()

    override fun onReply(reply: PlainMessage) {
        if (!isAck(reply, EquilPlainPorts.SUB_SERIAL_ECHO)) {
            aapsLogger.debug(LTag.PUMPCOMM, "PlainSerialEcho: unexpected reply ${payloadHex(reply)}")
            return
        }
        cmdSuccess = true
    }

    override fun getEventType(): EquilHistoryRecord.EventType? = null

    /** `A0A52F` -> `0A 00 0A 05 02 0F`: each character becomes one nibble, prefixed with `0`. */
    private fun bcdSerial(): ByteArray {
        val digits = serialNumber.filter { it.isLetterOrDigit() }
        require(digits.length % 2 == 0) { "serial must have an even number of characters, was '$serialNumber'" }
        return Utils.hexStringToBytes(digits.map { "0$it" }.joinToString(""))
    }
}