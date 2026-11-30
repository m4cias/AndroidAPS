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
 * The unlabelled `01 0A` command the remote sends right before the alarm set.
 *
 * It is acknowledged (`06 0A 01`) but its meaning is unknown: it is absent from the encrypted
 * driver and from the protocol notes. The remote sends `01 0A 01 00 00 00`, i.e. sub-code `0A` with
 * a 4-byte value of 1.
 *
 * It is kept as its own command so the initialisation sequence matches the remote's, and so it can be
 * left out if it turns out to be the command that changes the pump's state.
 */
class PlainOp0A(
    aapsLogger: AAPSLogger,
    preferences: Preferences,
    equilManager: EquilManager
) : PlainCmd(System.currentTimeMillis(), aapsLogger, preferences, equilManager) {

    override val port: String = EquilPlainPorts.COMMAND

    override fun requestData(): ByteArray =
        byteArrayOf(0x01, EquilPlainPorts.SUB_UNLABELLED_0A.toByte()) + Utils.intToBytes(1)

    override fun onReply(reply: PlainMessage) {
        if (!isAck(reply, EquilPlainPorts.SUB_UNLABELLED_0A)) {
            aapsLogger.debug(LTag.PUMPCOMM, "PlainOp0A: unexpected reply ${payloadHex(reply)}")
            return
        }
        cmdSuccess = true
    }

    override fun getEventType(): EquilHistoryRecord.EventType? = null
}
