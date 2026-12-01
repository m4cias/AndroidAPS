package app.aaps.pump.equil.keys

import app.aaps.core.keys.interfaces.BooleanPreferenceKey
import app.aaps.core.keys.interfaces.TextRef
import app.aaps.pump.equil.R

enum class EquilBooleanPreferenceKey(
    override val key: String,
    override val defaultValue: Boolean,
    private val titleResId: Int,
    private val summaryResId: Int? = null,
) : BooleanPreferenceKey {

    EquilAlarmBattery("key_equil_alarm_battery", true, titleResId = R.string.equil_settings_alarm_battery),
    EquilAlarmInsulin("key_equil_alarm_insulin", true, titleResId = R.string.equil_settings_alarm_insulin),

    /**
     * Talk to the pump in plaintext, the way the official Microtech PDA remote does, instead of the
     * encrypted protocol. Off by default: the encrypted protocol is the one this driver has always
     * used, and the plaintext one is for pumps that only accept the remote's own traffic.
     */
    EquilPlaintext("key_equil_plaintext", false, titleResId = R.string.equil_settings_plaintext, summaryResId = R.string.equil_settings_plaintext_summary),
    ;

    override val title: TextRef = TextRef.AndroidRes(titleResId)
    override val summary: TextRef? = summaryResId?.let { TextRef.AndroidRes(it) }
}
