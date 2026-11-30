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
 * Reads the running temp basal. The pump answers with int32_le(step) + int32_le(seconds), the same
 * layout [app.aaps.pump.equil.manager.command.CmdTempBasalGet] reads from `data[6..13]`, which is
 * `payload[0..7]` here.
 */
class PlainTempBasalGet(
    aapsLogger: AAPSLogger,
    preferences: Preferences,
    equilManager: EquilManager
) : PlainCmd(System.currentTimeMillis(), aapsLogger, preferences, equilManager) {

    var step: Int = 0
        private set
    var time: Int = 0
        private set

    override val port: String = EquilPlainPorts.COMMAND

    override fun requestData(): ByteArray = byteArrayOf(0x02, EquilPlainPorts.SUB_TEMP_BASAL_GET.toByte())

    override fun onReply(reply: PlainMessage) {
        if (!reply.isData || reply.sub != EquilPlainPorts.SUB_TEMP_BASAL_GET) {
            aapsLogger.debug(LTag.PUMPCOMM, "PlainTempBasalGet: unexpected reply ${payloadHex(reply)}")
            return
        }
        step = reply.payloadUInt32(0)
        time = reply.payloadUInt32(4)
        aapsLogger.debug(LTag.PUMPCOMM, "PlainTempBasalGet: step=$step time=$time")
        cmdSuccess = true
    }

    override fun getEventType(): EquilHistoryRecord.EventType? = null
}
