package app.aaps.pump.equil.manager.command.plain

import app.aaps.core.interfaces.logging.AAPSLogger
import app.aaps.core.interfaces.logging.LTag
import app.aaps.core.keys.interfaces.Preferences
import app.aaps.pump.equil.data.AlarmMode
import app.aaps.pump.equil.database.EquilHistoryRecord
import app.aaps.pump.equil.manager.EquilManager
import app.aaps.pump.equil.manager.Utils
import app.aaps.pump.equil.manager.plain.EquilPlainPorts
import app.aaps.pump.equil.manager.plain.PlainMessage

/**
 * Sets the alarm mode. Payload: `01 0B` + int32_le(mode), the same as
 * [app.aaps.pump.equil.manager.command.CmdAlarmSet].
 */
class PlainAlarmSet(
    private val mode: Int,
    aapsLogger: AAPSLogger,
    preferences: Preferences,
    equilManager: EquilManager
) : PlainCmd(System.currentTimeMillis(), aapsLogger, preferences, equilManager) {

    override val port: String = EquilPlainPorts.COMMAND

    override fun requestData(): ByteArray =
        byteArrayOf(0x01, EquilPlainPorts.SUB_ALARM_SET.toByte()) + Utils.intToBytes(mode)

    override fun onReply(reply: PlainMessage) {
        if (!isAck(reply, EquilPlainPorts.SUB_ALARM_SET)) {
            aapsLogger.debug(LTag.PUMPCOMM, "PlainAlarmSet: unexpected reply ${payloadHex(reply)}")
            return
        }
        cmdSuccess = true
    }

    override fun getEventType(): EquilHistoryRecord.EventType? =
        when (mode) {
            AlarmMode.MUTE.command           -> EquilHistoryRecord.EventType.SET_ALARM_MUTE
            AlarmMode.TONE.command           -> EquilHistoryRecord.EventType.SET_ALARM_TONE
            AlarmMode.TONE_AND_SHAKE.command -> EquilHistoryRecord.EventType.SET_ALARM_TONE_AND_SHAK
            AlarmMode.SHAKE.command          -> EquilHistoryRecord.EventType.SET_ALARM_SHAKE
            else                             -> null
        }
}
