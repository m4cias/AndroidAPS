package app.aaps.pump.equil.manager.command.plain

import app.aaps.core.interfaces.logging.AAPSLogger
import app.aaps.core.interfaces.logging.LTag
import app.aaps.core.keys.interfaces.Preferences
import app.aaps.pump.equil.database.EquilHistoryRecord
import app.aaps.pump.equil.manager.EquilManager
import app.aaps.pump.equil.manager.Utils
import app.aaps.pump.equil.manager.plain.EquilPlainPorts
import app.aaps.pump.equil.manager.plain.PlainMessage
import java.util.Calendar

/**
 * Sets the pump's clock. Payload: `01 00` + year-2000, month, day, hour, minute, second.
 *
 * The remote sends this on port `0505`, the same port the encrypted driver uses.
 */
class PlainTimeSet(
    aapsLogger: AAPSLogger,
    preferences: Preferences,
    equilManager: EquilManager
) : PlainCmd(System.currentTimeMillis(), aapsLogger, preferences, equilManager) {

    override val port: String = EquilPlainPorts.TIME

    override fun requestData(): ByteArray {
        val calendar = Calendar.getInstance()
        return byteArrayOf(
            0x01, EquilPlainPorts.SUB_TIME_SET.toByte(),
            (calendar.get(Calendar.YEAR) - 2000).toByte(),
            (calendar.get(Calendar.MONTH) + 1).toByte(),
            calendar.get(Calendar.DAY_OF_MONTH).toByte(),
            calendar.get(Calendar.HOUR_OF_DAY).toByte(),
            calendar.get(Calendar.MINUTE).toByte(),
            calendar.get(Calendar.SECOND).toByte()
        )
    }

    override fun onReply(reply: PlainMessage) {
        if (!isAck(reply, EquilPlainPorts.SUB_TIME_SET)) {
            aapsLogger.debug(LTag.PUMPCOMM, "PlainTimeSet: unexpected reply ${payloadHex(reply)}")
            return
        }
        cmdSuccess = true
    }

    override fun getEventType(): EquilHistoryRecord.EventType = EquilHistoryRecord.EventType.SET_TIME
}
