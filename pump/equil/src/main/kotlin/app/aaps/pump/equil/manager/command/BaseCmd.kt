package app.aaps.pump.equil.manager.command

import app.aaps.core.interfaces.logging.AAPSLogger
import app.aaps.core.interfaces.logging.LTag
import app.aaps.core.keys.interfaces.Preferences
import app.aaps.pump.equil.ble.EquilCommand
import app.aaps.pump.equil.database.EquilHistoryRecord
import app.aaps.pump.equil.database.ResolvedResult
import app.aaps.pump.equil.keys.EquilStringKey
import app.aaps.pump.equil.manager.EquilCmdModel
import app.aaps.pump.equil.manager.EquilManager
import app.aaps.pump.equil.manager.EquilPacketCodec
import app.aaps.pump.equil.manager.EquilResponse

abstract class BaseCmd(
    override val createTime: Long,
    val aapsLogger: AAPSLogger,
    val preferences: Preferences,
    val equilManager: EquilManager
) : EquilCommand {

    override var resolvedResult: ResolvedResult = ResolvedResult.NONE
    override var timeOut = 22000
    override var connectTimeOut = 15000

    var port: String = "0404"
    var config: Boolean = false
    var isEnd: Boolean = false
    @Volatile override var cmdSuccess: Boolean = false

    /** The link failed before the answer came: nothing more will come for this command. */
    @Volatile override var failed: Boolean = false

    /**
     * The command itself went to the pump, after the pump opened the exchange. Without an answer after that the pump
     * may have done it. Before it, the pump cannot have.
     */
    @Volatile override var commandSent: Boolean = false

    /** When [commandSent] became true. The pump cannot act on the command before it. */
    @Volatile override var commandSentAt: Long = 0
    override var enacted = true
    var response: EquilResponse? = null
    override var runPwd: String? = null
    override var runCode: String? = null

    abstract fun getEquilResponse(): EquilResponse?
    abstract fun getNextEquilResponse(): EquilResponse?
    abstract fun decodeEquilPacket(data: ByteArray): EquilResponse?

    override fun firstResponse(): EquilResponse? = getEquilResponse()
    override fun nextResponse(): EquilResponse? = getNextEquilResponse()
    override fun decodePacket(data: ByteArray): EquilResponse? = decodeEquilPacket(data)

    abstract fun decode(): EquilResponse?
    abstract fun decodeConfirm(): EquilResponse?

    abstract override fun getEventType(): EquilHistoryRecord.EventType?

    override val statusDescription: String = this.javaClass.getSimpleName()

    fun checkData(data: ByteArray): Boolean {
        val resp = response ?: return false
        val valid = EquilPacketCodec.validatePacket(data, resp)
        if (!valid) aapsLogger.debug(LTag.PUMPCOMM, "checkData error")
        return valid
    }

    fun getEquilDevices(): String = preferences.get(EquilStringKey.Device)
    fun getEquilPassWord(): String = preferences.get(EquilStringKey.Password)
    override fun isPairStep(): Boolean = false

    fun responseCmd(equilCmdModel: EquilCmdModel, port: String?): EquilResponse {
        val result = EquilPacketCodec.buildPackets(equilCmdModel, port, reqIndex, createTime)
        reqIndex++
        return result
    }

    open fun decodeModel(): EquilCmdModel = EquilPacketCodec.parseModel(requireNotNull(response))

    fun isEnd(b: Byte): Boolean = EquilPacketCodec.isEnd(b)

    fun getIndex(b: Byte): Int = EquilPacketCodec.getIndex(b)

    fun convertString(input: String): String {
        val sb = StringBuilder()
        for (ch in input.toCharArray()) {
            sb.append("0").append(ch)
        }
        return sb.toString()
    }

    companion object {

        const val DEFAULT_PORT: String = "0F0F"
        var reqIndex: Int = 0
        var pumpReqIndex: Int = 10
        var rspIndex: Int = -1
    }
}
