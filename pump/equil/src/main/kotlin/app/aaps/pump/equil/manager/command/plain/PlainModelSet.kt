package app.aaps.pump.equil.manager.command.plain

import app.aaps.core.interfaces.logging.AAPSLogger
import app.aaps.core.interfaces.logging.LTag
import app.aaps.core.keys.interfaces.Preferences
import app.aaps.pump.equil.data.RunMode
import app.aaps.pump.equil.database.EquilHistoryRecord
import app.aaps.pump.equil.manager.EquilManager
import app.aaps.pump.equil.manager.Utils
import app.aaps.pump.equil.manager.plain.EquilPlainPorts
import app.aaps.pump.equil.manager.plain.PlainMessage

/**
 * Sets the running mode: run or suspend. Payload: `01 00` + int32_le(mode), the same as
 * [app.aaps.pump.equil.manager.command.CmdModelSet].
 *
 * The remote sends this on port `0505`, the same port the encrypted driver uses.
 */
class PlainModelSet(
    private val mode: Int,
    aapsLogger: AAPSLogger,
    preferences: Preferences,
    equilManager: EquilManager
) : PlainCmd(System.currentTimeMillis(), aapsLogger, preferences, equilManager) {

    override val port: String = EquilPlainPorts.TIME

    override fun requestData(): ByteArray =
        byteArrayOf(0x01, EquilPlainPorts.SUB_MODEL_SET.toByte()) + Utils.intToBytes(mode)

    override fun onReply(reply: PlainMessage) {
        if (!isAck(reply, EquilPlainPorts.SUB_MODEL_SET)) {
            aapsLogger.debug(LTag.PUMPCOMM, "PlainModelSet: unexpected reply ${payloadHex(reply)}")
            return
        }
        cmdSuccess = true
    }

    override fun getEventType(): EquilHistoryRecord.EventType? =
        when (mode) {
            0, 2 -> EquilHistoryRecord.EventType.SUSPEND_DELIVERY
            1    -> EquilHistoryRecord.EventType.RESUME_DELIVERY
            else -> null
        }
}