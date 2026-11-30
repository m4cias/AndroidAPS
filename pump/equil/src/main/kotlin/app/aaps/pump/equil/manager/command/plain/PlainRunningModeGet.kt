package app.aaps.pump.equil.manager.command.plain

import app.aaps.core.interfaces.logging.AAPSLogger
import app.aaps.core.interfaces.logging.LTag
import app.aaps.core.keys.interfaces.Preferences
import app.aaps.pump.equil.database.EquilHistoryRecord
import app.aaps.pump.equil.manager.EquilManager
import app.aaps.pump.equil.manager.plain.EquilPlainPorts
import app.aaps.pump.equil.manager.plain.PlainMessage

/**
 * Reads the pump's running mode. The remote sends `02 00 FF` on port `0404` and the pump answers with
 * `05 00 <mode> ...`.
 *
 * The encrypted driver reads the mode from `data[6]`, which is `payload[0]` here.
 */
class PlainRunningModeGet(
    aapsLogger: AAPSLogger,
    preferences: Preferences,
    equilManager: EquilManager
) : PlainCmd(System.currentTimeMillis(), aapsLogger, preferences, equilManager) {

    var mode: Int = -1
        private set

    override val port: String = EquilPlainPorts.COMMAND

    override fun requestData(): ByteArray = byteArrayOf(0x02, EquilPlainPorts.SUB_RUNNING_MODE_GET.toByte(), 0xFF.toByte())

    override fun onReply(reply: PlainMessage) {
        if (!reply.isData || reply.sub != EquilPlainPorts.SUB_RUNNING_MODE_GET) {
            aapsLogger.debug(LTag.PUMPCOMM, "PlainRunningModeGet: unexpected reply ${payloadHex(reply)}")
            return
        }
        mode = reply.payload.getOrNull(0)?.toInt()?.and(0xFF) ?: -1
        aapsLogger.debug(LTag.PUMPCOMM, "PlainRunningModeGet: mode=$mode")
        if (mode >= 0) equilManager.setRunMode(mode)
        equilManager.setLastDataTime(System.currentTimeMillis())
        cmdSuccess = true
    }

    override fun getEventType(): EquilHistoryRecord.EventType? = null
}
