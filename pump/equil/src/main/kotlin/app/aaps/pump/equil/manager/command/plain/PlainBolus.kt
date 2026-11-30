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
 * Sets a bolus. Payload: `01 03` + int32_le(step) + int32_le(seconds) + int32_le(0) + int32_le(0),
 * the same as [app.aaps.pump.equil.manager.command.CmdLargeBasalSet].
 *
 * The pump takes the amount in 0.00625 U steps (160 per unit) and the duration in seconds, so the
 * duration sets the bolus speed.
 */
class PlainBolus(
    insulin: Double,
    aapsLogger: AAPSLogger,
    preferences: Preferences,
    equilManager: EquilManager,
    secondsPerUnit: Int = app.aaps.pump.equil.EquilConst.EQUIL_BOLUS_SECONDS_PER_UNIT_STANDARD
) : PlainCmd(System.currentTimeMillis(), aapsLogger, preferences, equilManager) {

    private val step: Int
    private val stepTime: Int

    init {
        if (insulin != 0.0) {
            step = (insulin / 0.05 * 8).toInt()
            // Whole seconds, at least 1: a small bolus at a fast speed would otherwise be sent with 0 s.
            stepTime = (insulin * secondsPerUnit).toInt().coerceAtLeast(1)
        } else {
            step = 0
            stepTime = 0
        }
    }

    override val port: String = EquilPlainPorts.COMMAND

    override fun requestData(): ByteArray = Utils.concat(
        byteArrayOf(0x01, EquilPlainPorts.SUB_BOLUS.toByte()),
        Utils.intToBytes(step),
        Utils.intToBytes(stepTime),
        Utils.intToBytes(0),
        Utils.intToBytes(0)
    )

    override fun onReply(reply: PlainMessage) {
        if (!isAck(reply, EquilPlainPorts.SUB_BOLUS)) {
            aapsLogger.debug(LTag.PUMPCOMM, "PlainBolus: unexpected reply ${payloadHex(reply)}")
            return
        }
        cmdSuccess = true
    }

    override fun getEventType(): EquilHistoryRecord.EventType? =
        if (step == 0) EquilHistoryRecord.EventType.CANCEL_BOLUS
        else EquilHistoryRecord.EventType.SET_BOLUS
}