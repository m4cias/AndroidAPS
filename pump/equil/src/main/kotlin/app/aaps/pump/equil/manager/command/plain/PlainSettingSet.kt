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
 * Writes the delivery settings: the maximum bolus and basal the pump accepts, the occlusion and low
 * reservoir alarms, and the insulin unit size.
 *
 * Payload: `01 05` + int32_le(useTime) + int32_le(autoCloseTime) + uint16_le(lowAlarm) +
 * uint16_le(fastBolus) + uint16_le(occlusion) + uint16_le(insulinUnit) + uint16_le(basalThreshold) +
 * uint16_le(bolusThreshold). The remote sends `01 05 00 00 00 00 00 00 00 00 40 06 A0 00 00 00 00 00
 * F0 00 40 06`, i.e. lowAlarm 1600, fastBolus 160, occlusion 0, insulinUnit 0, basalThreshold 240,
 * bolusThreshold 1600.
 */
class PlainSettingSet(
    maxBolus: Double,
    maxBasal: Double,
    aapsLogger: AAPSLogger,
    preferences: Preferences,
    equilManager: EquilManager
) : PlainCmd(System.currentTimeMillis(), aapsLogger, preferences, equilManager) {

    private val bolusThresholdStep: Int = Utils.decodeSpeedToUH(maxBolus)
    private val basalThresholdStep: Int = Utils.decodeSpeedToUH(maxBasal)

    override val port: String = EquilPlainPorts.COMMAND

    override fun requestData(): ByteArray = Utils.concat(
        byteArrayOf(0x01, EquilPlainPorts.SUB_SETTING_SET.toByte()),
        Utils.intToBytes(0),                       // useTime
        Utils.intToBytes(0),                       // autoCloseTime
        Utils.intToTwoBytes(LOW_ALARM),            // lowAlarm
        Utils.intToTwoBytes(FAST_BOLUS),           // fastBolus
        Utils.intToTwoBytes(OCCLUSION),            // occlusion
        Utils.intToTwoBytes(INSULIN_UNIT),         // insulinUnit
        Utils.intToTwoBytes(basalThresholdStep),   // basalThreshold
        Utils.intToTwoBytes(bolusThresholdStep)    // bolusThreshold
    )

    override fun onReply(reply: PlainMessage) {
        if (!isAck(reply, EquilPlainPorts.SUB_SETTING_SET)) {
            aapsLogger.debug(LTag.PUMPCOMM, "PlainSettingSet: unexpected reply ${payloadHex(reply)}")
            return
        }
        cmdSuccess = true
    }

    override fun getEventType(): EquilHistoryRecord.EventType? = null

    companion object {

        /** The low reservoir alarm threshold the remote writes, in 0.00625 U steps: 0x0640 = 1600. */
        const val LOW_ALARM = 1600

        /** The fast-bolus flag the remote writes: 0x00A0 = 160. */
        const val FAST_BOLUS = 0x00A0

        /** The occlusion alarm threshold the remote writes: 0. */
        const val OCCLUSION = 0

        /** The insulin unit size the remote writes: 0. */
        const val INSULIN_UNIT = 0
    }
}