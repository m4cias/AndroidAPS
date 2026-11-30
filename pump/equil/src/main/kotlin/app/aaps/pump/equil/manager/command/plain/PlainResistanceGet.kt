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
 * Reads the motor resistance, which tells whether the piston has reached the insulin.
 *
 * The remote sends `02 02 FF` on port `0415` and the pump answers on `1504` with
 * `05 02 DA 01 00 00`, i.e. resistance 0x01DA = 474. The encrypted driver reads the same value from
 * `data[7]`/`data[6]`, which is `payload[1]`/`payload[0]` here.
 */
class PlainResistanceGet(
    aapsLogger: AAPSLogger,
    preferences: Preferences,
    equilManager: EquilManager
) : PlainCmd(System.currentTimeMillis(), aapsLogger, preferences, equilManager) {

    /** The resistance the pump reported, or -1 when it has not answered yet. */
    var resistance: Int = -1
        private set

    override val port: String = EquilPlainPorts.RESISTANCE

    override fun requestData(): ByteArray = byteArrayOf(0x02, EquilPlainPorts.SUB_RESISTANCE_GET.toByte(), 0xFF.toByte())

    override fun onReply(reply: PlainMessage) {
        if (!reply.isData || reply.sub != EquilPlainPorts.SUB_RESISTANCE_GET) {
            aapsLogger.debug(LTag.PUMPCOMM, "PlainResistanceGet: unexpected reply ${payloadHex(reply)}")
            return
        }
        resistance = reply.payloadUInt16(0)
        val threshold = equilManager.getResistanceThreshold()
        enacted = resistance >= threshold
        aapsLogger.debug(
            LTag.PUMPCOMM,
            "PlainResistanceGet: resistance=$resistance, threshold=$threshold, enacted=$enacted " +
                "(pin ${if (enacted) "REACHED" else "NOT reached"} piston)"
        )
        cmdSuccess = true
    }
    override fun getEventType(): EquilHistoryRecord.EventType? = null
}
