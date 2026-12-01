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
 * Writes the basal profile. The remote sends an all-zero profile during its initialisation; the
 * driver sends the real one, because a zeroed profile would leave the pump without basal.
 *
 * Payload: `01 02` + 48 half hours, each the insulin of that half hour in 0.00625 U steps, two bytes
 * low byte first, duplicated - the same encoding [app.aaps.pump.equil.manager.command.CmdBasalSet]
 * uses.
 */
class PlainBasalSet(
    private val basalSchedule: app.aaps.pump.equil.driver.definition.BasalSchedule,
    aapsLogger: AAPSLogger,
    preferences: Preferences,
    equilManager: EquilManager
) : PlainCmd(System.currentTimeMillis(), aapsLogger, preferences, equilManager) {

    override val port: String = EquilPlainPorts.COMMAND

    override val writtenBasalSchedule: app.aaps.pump.equil.driver.definition.BasalSchedule get() = basalSchedule

    override fun requestData(): ByteArray {
        val entries = basalSchedule.getEntries()
        val rates = ByteArray(entries.size * 4)
        entries.forEachIndexed { i, entry ->
            val bs = Utils.basalToByteArray(entry.rate / 2f)
            rates[i * 4] = bs[1]
            rates[i * 4 + 1] = bs[0]
            rates[i * 4 + 2] = bs[1]
            rates[i * 4 + 3] = bs[0]
        }
        return byteArrayOf(0x01, EquilPlainPorts.SUB_BASAL_SET.toByte()) + rates
    }

    override fun onReply(reply: PlainMessage) {
        if (!isAck(reply, EquilPlainPorts.SUB_BASAL_SET)) {
            aapsLogger.debug(LTag.PUMPCOMM, "PlainBasalSet: unexpected reply ${payloadHex(reply)}")
            return
        }
        cmdSuccess = true
    }

    override fun getEventType(): EquilHistoryRecord.EventType = EquilHistoryRecord.EventType.SET_BASAL_PROFILE
}
