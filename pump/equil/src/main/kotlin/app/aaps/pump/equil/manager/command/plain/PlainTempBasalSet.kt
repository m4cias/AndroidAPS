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
 * Sets a temp basal. Payload: `01 04` + int32_le(step) + int32_le(seconds), the same as
 * [app.aaps.pump.equil.manager.command.CmdTempBasalSet].
 */
class PlainTempBasalSet(
    private val insulin: Double,
    private val durationInMinutes: Int,
    private val cancel: Boolean,
    aapsLogger: AAPSLogger,
    preferences: Preferences,
    equilManager: EquilManager
) : PlainCmd(System.currentTimeMillis(), aapsLogger, preferences, equilManager) {

    private val step: Int = if (insulin != 0.0) (insulin / 0.05 * 8).toInt() / 2 else 0
    private val pumpTime: Int = durationInMinutes * 60

    override val insulinAmount: Double get() = insulin
    override val durationMinutes: Int get() = durationInMinutes
    override val isCancel: Boolean get() = cancel

    override val port: String = EquilPlainPorts.COMMAND

    override fun requestData(): ByteArray = Utils.concat(
        byteArrayOf(0x01, EquilPlainPorts.SUB_TEMP_BASAL_SET.toByte()),
        Utils.intToBytes(step),
        Utils.intToBytes(pumpTime)
    )

    override fun onReply(reply: PlainMessage) {
        if (!isAck(reply, EquilPlainPorts.SUB_TEMP_BASAL_SET)) {
            aapsLogger.debug(LTag.PUMPCOMM, "PlainTempBasalSet: unexpected reply ${payloadHex(reply)}")
            return
        }
        cmdSuccess = true
    }

    override fun getEventType(): EquilHistoryRecord.EventType? =
        if (cancel) EquilHistoryRecord.EventType.CANCEL_TEMPORARY_BASAL
        else EquilHistoryRecord.EventType.SET_TEMPORARY_BASAL
}
