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
 * Sets an extended bolus. Payload: `01 03` + int32_le(0) + int32_le(0) + int32_le(step) +
 * int32_le(seconds), the same as [app.aaps.pump.equil.manager.command.CmdExtendedBolusSet].
 */
class PlainExtendedBolusSet(
    private val insulin: Double,
    private val durationInMinutes: Int,
    private val cancel: Boolean,
    aapsLogger: AAPSLogger,
    preferences: Preferences,
    equilManager: EquilManager
) : PlainCmd(System.currentTimeMillis(), aapsLogger, preferences, equilManager) {

    private val step: Int = if (insulin != 0.0) (insulin / 0.05 * 8).toInt() else 0
    private val pumpTime: Int = if (insulin != 0.0) durationInMinutes * 60 else 0

    override val insulinAmount: Double get() = insulin
    override val durationMinutes: Int get() = durationInMinutes
    override val isCancel: Boolean get() = cancel
    override val extendedStep: Int get() = step
    override val extendedPumpTime: Int get() = pumpTime

    override val port: String = EquilPlainPorts.COMMAND

    override fun requestData(): ByteArray = Utils.concat(
        byteArrayOf(0x01, EquilPlainPorts.SUB_BOLUS.toByte()),
        Utils.intToBytes(0),
        Utils.intToBytes(0),
        Utils.intToBytes(step),
        Utils.intToBytes(pumpTime)
    )

    override fun onReply(reply: PlainMessage) {
        if (!isAck(reply, EquilPlainPorts.SUB_BOLUS)) {
            aapsLogger.debug(LTag.PUMPCOMM, "PlainExtendedBolusSet: unexpected reply ${payloadHex(reply)}")
            return
        }
        cmdSuccess = true
    }

    override fun getEventType(): EquilHistoryRecord.EventType? =
        if (cancel) EquilHistoryRecord.EventType.CANCEL_EXTENDED_BOLUS
        else EquilHistoryRecord.EventType.SET_EXTENDED_BOLUS
}
