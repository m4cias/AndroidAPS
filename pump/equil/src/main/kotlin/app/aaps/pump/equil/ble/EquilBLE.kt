package app.aaps.pump.equil.ble

import app.aaps.core.interfaces.logging.AAPSLogger
import app.aaps.core.interfaces.rx.bus.RxBus
import app.aaps.pump.equil.manager.command.CmdDevicesOldGet
import app.aaps.pump.equil.manager.command.CmdInsulinGet
import app.aaps.pump.equil.manager.command.CmdPair
import app.aaps.pump.equil.manager.command.CmdRunningModeGet
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn

/**
 * The BLE link for the encrypted protocol.
 *
 * All the link plumbing lives in [EquilBleBase]; this only says which MAC a command connects to and
 * whether it may scan for the pump.
 */
@SingleIn(AppScope::class)
@Inject
class EquilBLE(
    aapsLogger: AAPSLogger,
    bleTransport: EquilBleTransport,
    rxBus: RxBus
) : EquilBleBase(aapsLogger, bleTransport, rxBus) {

    /** Pairing and the pre-pairing device read carry their own address; everything else uses the stored one. */
    override fun macFor(cmd: EquilCommand): String = when (cmd) {
        is CmdPair          -> cmd.address
        is CmdDevicesOldGet -> cmd.address
        else                -> equilManager?.equilState?.address ?: error("Unknown MAC address")
    }

    /** A run-mode or insulin read may have to find the pump first; every other command knows its address. */
    override fun autoScanFor(cmd: EquilCommand): Boolean =
        cmd is CmdRunningModeGet || cmd is CmdInsulinGet
}
