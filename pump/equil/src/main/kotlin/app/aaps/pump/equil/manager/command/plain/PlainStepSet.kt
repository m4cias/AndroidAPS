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
 * Moves the piston by [step] units of 0.00625 U. Used for fill and for priming the cannula.
 *
 * Payload: `01 07` + int32_le(step). The remote sends `01 07 78 00 00 00`, i.e. 120.
 */
class PlainStepSet(
    private val step: Int,
    aapsLogger: AAPSLogger,
    preferences: Preferences,
    equilManager: EquilManager
) : PlainCmd(System.currentTimeMillis(), aapsLogger, preferences, equilManager) {

    override val port: String = EquilPlainPorts.COMMAND

    override fun requestData(): ByteArray =
        byteArrayOf(0x01, EquilPlainPorts.SUB_STEP_SET.toByte()) + Utils.intToBytes(step)

    override fun onReply(reply: PlainMessage) {
        if (!isAck(reply, EquilPlainPorts.SUB_STEP_SET)) {
            aapsLogger.debug(LTag.PUMPCOMM, "PlainStepSet: unexpected reply ${payloadHex(reply)}")
            return
        }
        cmdSuccess = true
    }

    override fun getEventType(): EquilHistoryRecord.EventType? = null
}
