package app.aaps.pump.equil.manager.command.plain

import app.aaps.core.interfaces.logging.AAPSLogger
import app.aaps.core.interfaces.logging.LTag
import app.aaps.core.keys.interfaces.Preferences
import app.aaps.pump.equil.database.EquilHistoryRecord
import app.aaps.pump.equil.manager.EquilManager
import app.aaps.pump.equil.manager.plain.EquilPlainPorts
import app.aaps.pump.equil.manager.plain.PlainMessage

/**
 * Reads the insulin remaining. The pump answers with the units as one byte, the same value
 * [app.aaps.pump.equil.manager.command.CmdInsulinGet] reads from `data[6]`, which is `payload[0]`
 * here.
 */
class PlainInsulinGet(
    aapsLogger: AAPSLogger,
    preferences: Preferences,
    equilManager: EquilManager
) : PlainCmd(System.currentTimeMillis(), aapsLogger, preferences, equilManager) {

    var insulin: Int = -1
        private set

    override val port: String = EquilPlainPorts.TIME

    override fun requestData(): ByteArray = byteArrayOf(0x02, EquilPlainPorts.SUB_INSULIN_GET.toByte())

    override fun onReply(reply: PlainMessage) {
        if (!reply.isData || reply.sub != EquilPlainPorts.SUB_INSULIN_GET) {
            aapsLogger.debug(LTag.PUMPCOMM, "PlainInsulinGet: unexpected reply ${payloadHex(reply)}")
            return
        }
        insulin = reply.payload.getOrNull(0)?.toInt()?.and(0xFF) ?: -1
        if (insulin >= 0) {
            equilManager.setStartInsulin(insulin)
            equilManager.setCurrentInsulin(insulin)
        }
        cmdSuccess = true
    }

    override fun getEventType(): EquilHistoryRecord.EventType? = null
}
