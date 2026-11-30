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
 * Reads the pump's device record. This is the only command the pump answers before it is
 * initialised, so it opens every session.
 *
 * Reply payload (20 bytes) from the reference capture:
 * `00 00 00 00 00 00 00 00 02 00 00 00 00 00 00 00 00 D0 07 00 00`, i.e. a mostly zeroed record with
 * `0x07D0` = 2000 at offset 17. The firmware version is not in it on the pump that was captured; the
 * encrypted `CmdDevicesGet` reads it from `data[18]`/`data[19]`, which is `payload[12]`/`payload[13]`
 * here.
 */
class PlainDevicesGet(
    aapsLogger: AAPSLogger,
    preferences: Preferences,
    equilManager: EquilManager
) : PlainCmd(System.currentTimeMillis(), aapsLogger, preferences, equilManager) {

    override val port: String = EquilPlainPorts.DEVICES

    override fun requestData(): ByteArray = byteArrayOf(0x02, 0x00, 0xFF.toByte())

    override fun onReply(reply: PlainMessage) {
        if (!reply.isData) return
        aapsLogger.debug(LTag.PUMPCOMM, "PlainDevicesGet: ${payloadHex(reply)}")
        val major = reply.payload.getOrNull(12)?.toInt()?.and(0xFF)
        val minor = reply.payload.getOrNull(13)?.toInt()?.and(0xFF)
        if (major != null && minor != null && major != 0) equilManager.setFirmwareVersion("$major.$minor")
        cmdSuccess = true
    }

    override fun getEventType(): EquilHistoryRecord.EventType = EquilHistoryRecord.EventType.READ_DEVICES
}
