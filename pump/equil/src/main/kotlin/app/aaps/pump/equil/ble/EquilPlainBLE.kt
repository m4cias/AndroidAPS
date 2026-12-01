package app.aaps.pump.equil.ble

import app.aaps.core.interfaces.logging.AAPSLogger
import app.aaps.core.interfaces.rx.bus.RxBus
import app.aaps.pump.equil.manager.EquilResponse
import app.aaps.pump.equil.manager.command.plain.PlainCmd
import app.aaps.pump.equil.manager.plain.EquilPlainCodec
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn

/**
 * The BLE link for the plaintext protocol of the official Microtech PDA remote.
 *
 * The link plumbing is the same as for the encrypted protocol and lives in [EquilBleBase]; what
 * differs is the session: the plaintext protocol has no password and no pairing handshake, and the
 * only state carried from one command to the next is the code, which is the previous reply's CRC-16.
 */
@SingleIn(AppScope::class)
@Inject
class EquilPlainBLE(
    aapsLogger: AAPSLogger,
    bleTransport: EquilBleTransport,
    rxBus: RxBus
) : EquilBleBase(aapsLogger, bleTransport, rxBus) {

    /** The plaintext protocol has no pairing step, so every command connects to the stored pump. */
    override fun macFor(cmd: EquilCommand): String = equilManager?.equilState?.address ?: error("Unknown MAC address")

    /** The plaintext protocol has no pairing step, so a scan is only ever the advertisement harvest. */
    override fun autoScanFor(cmd: EquilCommand): Boolean = false

    /**
     * Carry the code forward. The pump echoes the request's CRC-16 in the reply's `code` field, so the
     * next request must carry the reply's own CRC-16, not the one it echoed.
     *
     * The packet counter continues too, as it does on the remote: it counts the messages on the link,
     * not the packets of one message.
     */
    override fun carrySession(prev: EquilCommand, cmd: EquilCommand) {
        val prevPlain = prev as? PlainCmd
        val plain = cmd as? PlainCmd
        cmd.runCode = EquilPlainCodec.nextCode(prevPlain?.reply)
        if (prevPlain != null && plain != null) {
            plain.index = (prevPlain.index + 1) and 0x3F
        }
    }

    /**
     * The plaintext protocol has no follow-up step: a command that follows another on an open link is
     * a fresh request, carrying the code and the counter of the one before it.
     */
    override fun continuationFor(cmd: EquilCommand): EquilResponse? = cmd.firstResponse()
}
