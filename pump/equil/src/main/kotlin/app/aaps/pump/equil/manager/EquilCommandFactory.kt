package app.aaps.pump.equil.manager

import app.aaps.core.interfaces.logging.AAPSLogger
import app.aaps.core.interfaces.profile.Profile
import app.aaps.core.interfaces.utils.DateUtil
import app.aaps.core.keys.interfaces.Preferences
import app.aaps.pump.equil.ble.EquilCommand
import app.aaps.pump.equil.driver.definition.BasalSchedule
import app.aaps.pump.equil.keys.EquilBooleanPreferenceKey
import app.aaps.pump.equil.manager.command.CmdAlarmSet
import app.aaps.pump.equil.manager.command.CmdBasalGet
import app.aaps.pump.equil.manager.command.CmdBasalSet
import app.aaps.pump.equil.manager.command.CmdDevicesGet
import app.aaps.pump.equil.manager.command.CmdExtendedBolusSet
import app.aaps.pump.equil.manager.command.CmdHistoryGet
import app.aaps.pump.equil.manager.command.CmdInsulinChange
import app.aaps.pump.equil.manager.command.CmdInsulinGet
import app.aaps.pump.equil.manager.command.CmdLargeBasalSet
import app.aaps.pump.equil.manager.command.CmdModelSet
import app.aaps.pump.equil.manager.command.CmdResistanceGet
import app.aaps.pump.equil.manager.command.CmdRunningModeGet
import app.aaps.pump.equil.manager.command.CmdSettingSet
import app.aaps.pump.equil.manager.command.CmdStepSet
import app.aaps.pump.equil.manager.command.CmdTempBasalGet
import app.aaps.pump.equil.manager.command.CmdTempBasalSet
import app.aaps.pump.equil.manager.command.CmdTimeSet
import app.aaps.pump.equil.manager.command.plain.PlainAlarmSet
import app.aaps.pump.equil.manager.command.plain.PlainBasalGet
import app.aaps.pump.equil.manager.command.plain.PlainBasalSet
import app.aaps.pump.equil.manager.command.plain.PlainBolus
import app.aaps.pump.equil.manager.command.plain.PlainDevicesGet
import app.aaps.pump.equil.manager.command.plain.PlainExtendedBolusSet
import app.aaps.pump.equil.manager.command.plain.PlainHistoryGet
import app.aaps.pump.equil.manager.command.plain.PlainInsulinChange
import app.aaps.pump.equil.manager.command.plain.PlainInsulinGet
import app.aaps.pump.equil.manager.command.plain.PlainModelSet
import app.aaps.pump.equil.manager.command.plain.PlainOp0A
import app.aaps.pump.equil.manager.command.plain.PlainResistanceGet
import app.aaps.pump.equil.manager.command.plain.PlainRunningModeGet
import app.aaps.pump.equil.manager.command.plain.PlainSerialEcho
import app.aaps.pump.equil.manager.command.plain.PlainSettingSet
import app.aaps.pump.equil.manager.command.plain.PlainStepSet
import app.aaps.pump.equil.manager.command.plain.PlainTempBasalGet
import app.aaps.pump.equil.manager.command.plain.PlainTempBasalSet
import app.aaps.pump.equil.manager.command.plain.PlainTimeSet
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn

/**
 * Builds the command for the protocol the user selected.
 *
 * The two protocols carry the same sub-codes and the same payloads, so every command exists twice and
 * differs only in its framing and its port. The rest of the driver asks for a command by what it
 * does, not by which protocol it speaks, so the choice is made here and nowhere else.
 *
 * The pairing handshake exists only in the encrypted protocol: the plaintext one has no pairing, the
 * pump is paired with the official remote before AAPS ever talks to it.
 */
@SingleIn(AppScope::class)
@Inject
class EquilCommandFactory(
    private val aapsLogger: AAPSLogger,
    private val preferences: Preferences,
    private val dateUtil: DateUtil
) {

    /** Whether the user selected the plaintext protocol of the official remote. */
    val plaintext: Boolean
        get() = preferences.get(EquilBooleanPreferenceKey.EquilPlaintext)

    fun runningModeGet(equilManager: EquilManager): EquilCommand =
        if (plaintext) PlainRunningModeGet(aapsLogger, preferences, equilManager)
        else CmdRunningModeGet(aapsLogger, preferences, equilManager)

    fun tempBasalGet(equilManager: EquilManager): EquilCommand =
        if (plaintext) PlainTempBasalGet(aapsLogger, preferences, equilManager)
        else CmdTempBasalGet(aapsLogger, preferences, equilManager)

    fun tempBasalSet(insulin: Double, durationInMinutes: Int, cancel: Boolean, equilManager: EquilManager): EquilCommand =
        if (plaintext) PlainTempBasalSet(insulin, durationInMinutes, cancel, aapsLogger, preferences, equilManager)
        else CmdTempBasalSet(insulin, durationInMinutes, aapsLogger, preferences, equilManager).apply { this.cancel = cancel }

    fun extendedBolusSet(insulin: Double, durationInMinutes: Int, cancel: Boolean, equilManager: EquilManager): EquilCommand =
        if (plaintext) PlainExtendedBolusSet(insulin, durationInMinutes, cancel, aapsLogger, preferences, equilManager)
        else CmdExtendedBolusSet(insulin, durationInMinutes, cancel, aapsLogger, preferences, equilManager)

    fun bolus(insulin: Double, secondsPerUnit: Int, equilManager: EquilManager): EquilCommand =
        if (plaintext) PlainBolus(insulin, aapsLogger, preferences, equilManager, secondsPerUnit)
        else CmdLargeBasalSet(insulin, aapsLogger, preferences, equilManager, secondsPerUnit)

    fun historyGet(index: Int, equilManager: EquilManager): EquilCommand =
        if (plaintext) PlainHistoryGet(index, aapsLogger, preferences, dateUtil, equilManager)
        else CmdHistoryGet(index, aapsLogger, preferences, dateUtil, equilManager)

    fun basalGet(equilManager: EquilManager): EquilCommand =
        if (plaintext) PlainBasalGet(aapsLogger, preferences, equilManager)
        else CmdBasalGet(aapsLogger, preferences, equilManager)

    fun basalSet(basalSchedule: BasalSchedule, profile: Profile, equilManager: EquilManager): EquilCommand =
        if (plaintext) PlainBasalSet(basalSchedule, aapsLogger, preferences, equilManager)
        else CmdBasalSet(basalSchedule, profile, aapsLogger, preferences, equilManager)

    fun settingSet(maxBolus: Double, maxBasal: Double, equilManager: EquilManager): EquilCommand =
        if (plaintext) PlainSettingSet(maxBolus, maxBasal, aapsLogger, preferences, equilManager)
        else CmdSettingSet(maxBolus, maxBasal, aapsLogger, preferences, equilManager)

    fun stepSet(sendConfig: Boolean, step: Int, equilManager: EquilManager): EquilCommand =
        if (plaintext) PlainStepSet(step, aapsLogger, preferences, equilManager)
        else CmdStepSet(sendConfig, step, aapsLogger, preferences, equilManager)

    fun resistanceGet(equilManager: EquilManager): EquilCommand =
        if (plaintext) PlainResistanceGet(aapsLogger, preferences, equilManager)
        else CmdResistanceGet(aapsLogger, preferences, equilManager)

    fun alarmSet(mode: Int, equilManager: EquilManager): EquilCommand =
        if (plaintext) PlainAlarmSet(mode, aapsLogger, preferences, equilManager)
        else CmdAlarmSet(mode, aapsLogger, preferences, equilManager)

    fun timeSet(equilManager: EquilManager): EquilCommand =
        if (plaintext) PlainTimeSet(aapsLogger, preferences, equilManager)
        else CmdTimeSet(aapsLogger, preferences, equilManager)

    fun devicesGet(equilManager: EquilManager): EquilCommand =
        if (plaintext) PlainDevicesGet(aapsLogger, preferences, equilManager)
        else CmdDevicesGet(aapsLogger, preferences, equilManager)

    fun insulinGet(equilManager: EquilManager): EquilCommand =
        if (plaintext) PlainInsulinGet(aapsLogger, preferences, equilManager)
        else CmdInsulinGet(aapsLogger, preferences, equilManager)

    fun modelSet(mode: Int, equilManager: EquilManager): EquilCommand =
        if (plaintext) PlainModelSet(mode, aapsLogger, preferences, equilManager)
        else CmdModelSet(mode, aapsLogger, preferences, equilManager)

    fun insulinChange(equilManager: EquilManager): EquilCommand =
        if (plaintext) PlainInsulinChange(aapsLogger, preferences, equilManager)
        else CmdInsulinChange(aapsLogger, preferences, equilManager)

    /**
     * The remote's serial echo, the second step of its initialisation. The encrypted protocol has no
     * equivalent: it pairs instead, which is what [CmdPair] does.
     */
    fun serialEcho(serialNumber: String, equilManager: EquilManager): EquilCommand =
        PlainSerialEcho(serialNumber, aapsLogger, preferences, equilManager)

    /**
     * The remote's unlabelled `01 0A` step. The pump acknowledges it, but what it does is unknown; it
     * is a candidate for the state change that dropped the pump's full advertisement payload. Kept as
     * its own command so it can be left out.
     */
    fun op0A(equilManager: EquilManager): EquilCommand = PlainOp0A(aapsLogger, preferences, equilManager)
}
