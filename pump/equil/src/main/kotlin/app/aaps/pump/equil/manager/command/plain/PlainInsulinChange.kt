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
 * Records an insulin (reservoir) change. Payload: `01 06` + int32_le(32000), the same as
 * [app.aaps.pump.equil.manager.command.CmdInsulinChange].
 *
 * The remote sends `01 06 00 7D 00 00`, i.e. 32000.
 */
class PlainInsulinChange(
    aapsLogger: AAPSLogger,
    preferences: Preferences,
    equilManager: EquilManager
) : PlainCmd(System.currentTimeMillis(), aapsLogger, preferences, equilManager) {

    override val port: String = EquilPlainPorts.COMMAND

    override fun requestData(): ByteArray =
        byteArrayOf(0x01, EquilPlainPorts.SUB_INSULIN_CHANGE.toByte()) + Utils.intToBytes(INSULIN_CHANGE_STEP)

    override fun onReply(reply: PlainMessage) {
        if (!isAck(reply, EquilPlainPorts.SUB_INSULIN_CHANGE)) {
            aapsLogger.debug(LTag.PUMPCOMM, "PlainInsulinChange: unexpected reply ${payloadHex(reply)}")
            return
        }
        cmdSuccess = true
        equilManager.setInsulinChange(ACK_OK)
    }

    override fun getEventType(): EquilHistoryRecord.EventType = EquilHistoryRecord.EventType.CHANGE_INSULIN

    companion object {

        /** The value the remote and the encrypted driver both send. */
        const val INSULIN_CHANGE_STEP = 32000
    }
}
