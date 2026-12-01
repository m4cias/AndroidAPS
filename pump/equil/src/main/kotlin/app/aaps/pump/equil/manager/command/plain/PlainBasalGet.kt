package app.aaps.pump.equil.manager.command.plain

import app.aaps.core.interfaces.logging.AAPSLogger
import app.aaps.core.interfaces.logging.LTag
import app.aaps.core.keys.interfaces.Preferences
import app.aaps.pump.equil.database.EquilHistoryRecord
import app.aaps.pump.equil.manager.EquilManager
import app.aaps.pump.equil.manager.Utils
import app.aaps.pump.equil.manager.plain.EquilPlainPorts
import app.aaps.pump.equil.manager.plain.PlainMessage
import java.math.BigDecimal

/**
 * Reads the basal the pump runs. The pump answers with its 48 half hours, each the insulin of that
 * half hour in 0.00625 U steps, two bytes low byte first - the same encoding
 * [PlainBasalSet] sends.
 *
 * The encrypted driver reads the rates from `data[6..]`, which is `payload[0..]` here.
 */
class PlainBasalGet(
    aapsLogger: AAPSLogger,
    preferences: Preferences,
    equilManager: EquilManager
) : PlainCmd(System.currentTimeMillis(), aapsLogger, preferences, equilManager) {

    /** The insulin of each hour of the day from midnight, in U/h, as the pump reported it. */
    override var hourlyRates: List<Double>? = null
        private set

    override val port: String = EquilPlainPorts.COMMAND

    override fun requestData(): ByteArray = byteArrayOf(0x02, EquilPlainPorts.SUB_BASAL_GET.toByte())

    override fun onReply(reply: PlainMessage) {
        if (!reply.isData || reply.sub != EquilPlainPorts.SUB_BASAL_GET) {
            aapsLogger.debug(LTag.PUMPCOMM, "PlainBasalGet: unexpected reply ${payloadHex(reply)}")
            return
        }
        val p = reply.payload
        // Too short for the 48 half hours: an ack, not the answer.
        if (p.size < 2 * HALF_HOURS) {
            aapsLogger.debug(LTag.PUMPCOMM, "PlainBasalGet: short reply ${payloadHex(reply)}")
            return
        }
        val rates = (0 until 24).map { hour ->
            STEP.multiply(BigDecimal(halfHour(p, 2 * hour) + halfHour(p, 2 * hour + 1))).toDouble()
        }
        aapsLogger.debug(LTag.PUMPCOMM, "PlainBasalGet hourly rates: $rates")
        hourlyRates = rates
        cmdSuccess = true
    }

    private fun halfHour(p: ByteArray, index: Int): Int =
        Utils.bytesToInt(p[2 * index + 1], p[2 * index])

    override fun getEventType(): EquilHistoryRecord.EventType? = null

    companion object {

        private const val HALF_HOURS = 48
        private val STEP = BigDecimal("0.00625")
    }
}
