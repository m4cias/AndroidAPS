package app.aaps.pump.equil.manager.command.plain

import app.aaps.core.interfaces.logging.AAPSLogger
import app.aaps.core.interfaces.logging.LTag
import app.aaps.core.keys.interfaces.Preferences
import app.aaps.core.utils.notifyAll
import app.aaps.pump.equil.ble.EquilCommand
import app.aaps.pump.equil.database.EquilHistoryRecord
import app.aaps.pump.equil.database.ResolvedResult
import app.aaps.pump.equil.manager.EquilManager
import app.aaps.pump.equil.manager.EquilResponse
import app.aaps.pump.equil.manager.Utils
import app.aaps.pump.equil.manager.plain.EquilPlainCodec
import app.aaps.pump.equil.manager.plain.PlainMessage

/**
 * One command of the official Microtech PDA remote, which talks to the pump in plaintext.
 *
 * The exchange is one request and one reply, not the encrypted protocol's four phases: the pump
 * answers a command either with data (`op` 0x05) or with an acknowledgement (`op` 0x06, `01`). The
 * reply's CRC-16 becomes the code of the next request, so a command that follows another on the same
 * link carries [code] forward.
 *
 * The sub-codes are the same as in the encrypted protocol, so the payload builders are the same; only
 * the port and the framing differ. The pump's reply body starts at `payload[0]`, which is the byte the
 * encrypted command classes read as `data[6]`.
 */
abstract class PlainCmd(
    override val createTime: Long,
    val aapsLogger: AAPSLogger,
    val preferences: Preferences,
    val equilManager: EquilManager
) : EquilCommand {

    override var resolvedResult: ResolvedResult = ResolvedResult.NONE
    override var timeOut = 22000
    override var connectTimeOut = 15000

    /** The port this command is sent to. */
    abstract val port: String

    /** The message body, `op(1) || sub(1) || payload`. */
    abstract fun requestData(): ByteArray

    /** Called with the pump's reply. Set [cmdSuccess] when the command did what it should. */
    abstract fun onReply(reply: PlainMessage)

    abstract override fun getEventType(): EquilHistoryRecord.EventType?

    override var cmdSuccess: Boolean = false
    override var failed: Boolean = false
    override var commandSent: Boolean = false
    override var commandSentAt: Long = 0
    override var enacted: Boolean = true

    /** The code to put on this request: the previous reply's CRC-16, or `0000` for a fresh command. */
    var code: String = EquilPlainCodec.ZERO_CODE

    /** The packet counter, bits 0..5 of the control byte. */
    var index: Int = 0

    /** The reply, once it arrived. */
    var reply: PlainMessage? = null

    /** The packets of the reply received so far; a reply can span several. */
    private val received = ArrayList<ByteArray>()

    /** The plaintext protocol has no password; the code is the whole session state. */
    override var runCode: String?
        get() = code
        set(value) {
            if (value != null) code = value
        }

    override var runPwd: String? = null

    override val statusDescription: String = this.javaClass.getSimpleName()

    /** Build the packets carrying this command. */
    fun buildResponse(): EquilResponse = EquilPlainCodec.buildMessage(port, code, requestData(), index, createTime)

    override fun firstResponse(): EquilResponse? = buildResponse()

    /**
     * A plaintext command is one request and one reply, so there is never a follow-up to send on an
     * open link. The pump's reply is the answer to the request that opened it.
     */
    override fun nextResponse(): EquilResponse? = null

    /**
     * Feed one received packet in.
     *
     * The plaintext protocol has no per-packet acknowledgement, so nothing is decoded until the last
     * packet of the message has arrived; until then there is nothing to send back.
     */
    override fun decodePacket(data: ByteArray): EquilResponse? {
        received.add(data)
        if (!EquilPlainCodec.isLastPacket(data)) return null
        val packets = ArrayList(received)
        received.clear()
        val message = EquilPlainCodec.parsePackets(packets) ?: return null
        handleReply(message)
        return null
    }

    /** The plaintext protocol has no pairing handshake. */
    override fun isPairStep(): Boolean = false

    /**
     * Handle one reassembled reply.
     *
     * @return true when the reply completed the command, so the caller stops waiting.
     */
    fun handleReply(message: PlainMessage): Boolean {
        reply = message
        if (!message.crcOk) {
            aapsLogger.debug(LTag.PUMPCOMM, "$statusDescription: reply CRC-16 mismatch, ignoring")
            return false
        }
        if (message.port != EquilPlainCodec.replyPort(port)) {
            aapsLogger.debug(LTag.PUMPCOMM, "$statusDescription: reply on port ${message.port}, expected ${EquilPlainCodec.replyPort(port)}")
            return false
        }
        return try {
            onReply(message)
            true
        } catch (e: Exception) {
            aapsLogger.error(LTag.PUMPCOMM, "$statusDescription: could not handle the reply", e)
            false
        } finally {
            // The caller waits on this command's monitor; a reply that did not complete it leaves the
            // wait running, so only a completed one wakes it.
            if (cmdSuccess) synchronized(this) { notifyAll() }
        }
    }

    /** Whether the reply is the acknowledgement of this command's sub-code. */
    protected fun isAck(message: PlainMessage, sub: Int): Boolean =
        message.isAck && message.sub == sub && message.ackStatus == 1

    /** The reply's payload as hex, for logging. */
    protected fun payloadHex(message: PlainMessage): String = Utils.bytesToHex(message.payload)

    companion object {

        /** The pump's acknowledgement status byte on success. */
        const val ACK_OK = 1
    }
}
