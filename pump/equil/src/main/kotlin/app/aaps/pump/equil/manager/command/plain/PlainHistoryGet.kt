package app.aaps.pump.equil.manager.command.plain

import app.aaps.core.interfaces.logging.AAPSLogger
import app.aaps.core.interfaces.logging.LTag
import app.aaps.core.interfaces.utils.DateUtil
import app.aaps.core.keys.interfaces.Preferences
import app.aaps.pump.equil.database.EquilHistoryRecord
import app.aaps.pump.equil.manager.EquilManager
import app.aaps.pump.equil.manager.Utils
import app.aaps.pump.equil.manager.plain.EquilPlainPorts
import app.aaps.pump.equil.manager.plain.PlainMessage
import java.util.Calendar

/**
 * Reads one history record. The remote sends `02 01` + int32_le(index) on port `0105` and the pump
 * answers on `0501` with a 20-byte record.
 *
 * The record layout is the same as in the encrypted protocol, shifted by 6: the encrypted driver
 * reads `data[6..23]`, which is `payload[0..17]` here.
 */
class PlainHistoryGet(
    private val currentIndex: Int,
    aapsLogger: AAPSLogger,
    preferences: Preferences,
    private val dateUtil: DateUtil,
    equilManager: EquilManager
) : PlainCmd(System.currentTimeMillis(), aapsLogger, preferences, equilManager) {

    var battery: Int = 0
        private set
    var medicine: Int = 0
        private set
    var rate: Int = 0
        private set
    var largeRate: String = ""
        private set
    var timestamp: Long = 0L
        private set

    /** The index the pump reported in the record. */
    var recordIndex: Int = 0
        private set
    var type: Int = 0
        private set
    var level: Int = 0
        private set
    var parm: Int = 0
        private set

    override val historyIndex: Int get() = currentIndex

    override val port: String = EquilPlainPorts.HISTORY

    override fun requestData(): ByteArray =
        byteArrayOf(0x02, EquilPlainPorts.SUB_HISTORY_GET.toByte()) + Utils.intToTwoBytes(currentIndex)

    override fun onReply(reply: PlainMessage) {
        if (!reply.isData || reply.sub != EquilPlainPorts.SUB_HISTORY_GET) {
            aapsLogger.debug(LTag.PUMPCOMM, "PlainHistoryGet: unexpected reply ${payloadHex(reply)}")
            return
        }
        val p = reply.payload
        if (p.size < RECORD_SIZE) {
            aapsLogger.debug(LTag.PUMPCOMM, "PlainHistoryGet: short record ${payloadHex(reply)}")
            return
        }
        val calendar = Calendar.getInstance()
        calendar.set(Calendar.YEAR, 2000 + (p[0].toInt() and 0xFF))
        calendar.set(Calendar.MONTH, (p[1].toInt() and 0xFF) - 1)
        calendar.set(Calendar.DAY_OF_MONTH, p[2].toInt() and 0xFF)
        calendar.set(Calendar.HOUR_OF_DAY, p[3].toInt() and 0xFF)
        calendar.set(Calendar.MINUTE, p[4].toInt() and 0xFF)
        calendar.set(Calendar.SECOND, p[5].toInt() and 0xFF)
        calendar.set(Calendar.MILLISECOND, 0)
        timestamp = calendar.timeInMillis
        battery = p[6].toInt() and 0xFF
        medicine = p[7].toInt() and 0xFF
        rate = Utils.bytesToInt(p[9], p[8])
        largeRate = Utils.bytesToHex(byteArrayOf(p[10], p[11]))
        recordIndex = Utils.bytesToInt(p[13], p[12])
        type = p[15].toInt() and 0xFF
        level = p[16].toInt() and 0xFF
        parm = p[17].toInt() and 0xFF
        if (currentIndex != 0) equilManager.decodeHistory(encryptedLayout(reply))
        equilManager.setLastDataTime(System.currentTimeMillis())
        aapsLogger.debug(LTag.PUMPCOMM, toString())
        cmdSuccess = true
    }

    /**
     * The record in the layout [EquilManager.decodeHistory] expects: the encrypted protocol's
     * `data[6..]`, i.e. the payload behind a 6-byte prefix.
     */
    private fun encryptedLayout(reply: PlainMessage): ByteArray = ByteArray(6) + reply.payload

    override fun toString(): String =
        "PlainHistoryGet{battery=$battery, medicine=$medicine, rate=$rate, largeRate=$largeRate, " +
            "date=${dateUtil.dateAndTimeAndSecondsString(timestamp)}, index=$recordIndex, type=$type, level=$level, parm=$parm}"

    override fun getEventType(): EquilHistoryRecord.EventType? = null

    companion object {

        /** Bytes of history record the pump sends. */
        const val RECORD_SIZE = 18
    }
}