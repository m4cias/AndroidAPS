package app.aaps.pump.equil.ble

import app.aaps.core.interfaces.profile.Profile
import app.aaps.core.interfaces.queue.CustomCommand
import app.aaps.pump.equil.database.EquilHistoryRecord
import app.aaps.pump.equil.database.ResolvedResult
import app.aaps.pump.equil.manager.EquilResponse

/**
 * What the driver needs from a command, whichever protocol it speaks.
 *
 * The encrypted [app.aaps.pump.equil.manager.command.BaseCmd] and the plaintext
 * [app.aaps.pump.equil.manager.command.plain.PlainCmd] both implement it, so the link plumbing -
 * connect, scan, the notification gate, the timeouts - is written once in [EquilBleBase], and so are
 * the callers: [app.aaps.pump.equil.manager.EquilManager] reads a result through this interface
 * instead of through the concrete command class.
 *
 * The result members default to "this command has no such result", so a command only overrides the
 * ones it actually produces.
 */
interface EquilCommand : CustomCommand {

    var resolvedResult: ResolvedResult
    var cmdSuccess: Boolean
    var timeOut: Int
    var connectTimeOut: Int

    /** The link failed before the answer came: nothing more will come for this command. */
    var failed: Boolean

    /**
     * The command itself went to the pump, after the pump opened the exchange. Without an answer after that the pump
     * may have done it. Before it, the pump cannot have.
     */
    var commandSent: Boolean

    /** When [commandSent] became true. The pump cannot act on the command before it. */
    var commandSentAt: Long

    /** When the command was built; the pump cannot act on it before. */
    val createTime: Long

    /** Whether the pump did what the command asked, as opposed to merely answering. */
    var enacted: Boolean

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

    /** The history event this command records, or null when it records none. */
    fun getEventType(): EquilHistoryRecord.EventType?

    // --- results, for the callers that read them ---

    /** The 24 hourly rates a basal read returned, in U/h. */
    val hourlyRates: List<Double>? get() = null

    /** The history index a history read was for. */
    val historyIndex: Int get() = 0

    /** The remaining time in seconds a temp basal read returned. */
    val tempBasalTime: Int get() = 0

    /** The duration in seconds a bolus was sent with. */
    val bolusSeconds: Int get() = 0

    /** The insulin amount of a bolus, temp basal or extended bolus. */
    val insulinAmount: Double get() = 0.0

    /** The duration in minutes of a temp basal or extended bolus. */
    val durationMinutes: Int get() = 0

    /** The amount of an extended bolus in pump steps (160 per unit), for the pump log's speed. */
    val extendedStep: Int get() = 0

    /** The duration in seconds of an extended bolus, for the pump log's speed. */
    val extendedPumpTime: Int get() = 0

    /** Whether the command cancels a temp basal or extended bolus. */
    val isCancel: Boolean get() = false

    /** The profile a basal set wrote, for the history record. */
    val writtenProfile: Profile? get() = null

    /** The basal schedule a basal set wrote, for the history record. */
    val writtenBasalSchedule: app.aaps.pump.equil.driver.definition.BasalSchedule? get() = null
}
