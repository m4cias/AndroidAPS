package app.aaps.pump.equil.ble

import app.aaps.core.interfaces.queue.CustomCommand
import app.aaps.pump.equil.database.ResolvedResult
import app.aaps.pump.equil.manager.EquilResponse

/**
 * What [EquilBleBase] needs from a command, whichever protocol it speaks.
 *
 * The encrypted [app.aaps.pump.equil.manager.command.BaseCmd] and the plaintext
 * [app.aaps.pump.equil.manager.command.plain.PlainCmd] both implement it, so the link plumbing -
 * connect, scan, the notification gate, the timeouts - is written once.
 */
interface EquilCommand : CustomCommand {

    var resolvedResult: ResolvedResult
    var cmdSuccess: Boolean
    var timeOut: Int
    var connectTimeOut: Int

    /** The code the previous reply handed over, carried into this command. */
    var runCode: String?

    /** The session password, encrypted protocol only. */
    var runPwd: String?

    /** The packets of the first request, or null when the command cannot be built. */
    fun firstResponse(): EquilResponse?

    /** The packets of a follow-up request on an open link, or null when there is nothing to send. */
    fun nextResponse(): EquilResponse?

    /** Feed one received packet in; returns packets to send back, or null when the exchange is not done. */
    fun decodePacket(data: ByteArray): EquilResponse?

    /** Whether this command is a step of the pairing handshake, which is sent on a fresh link. */
    fun isPairStep(): Boolean
}
