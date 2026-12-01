package app.aaps.pump.equil.emulator

import app.aaps.core.interfaces.logging.AAPSLogger
import app.aaps.core.interfaces.logging.LTag
import app.aaps.pump.equil.manager.Utils
import app.aaps.pump.equil.manager.plain.EquilPlainCodec
import app.aaps.pump.equil.manager.plain.EquilPlainPorts
import app.aaps.pump.equil.manager.plain.PlainMessage

/**
 * Emulates the pump's plaintext protocol, the one the official Microtech PDA remote speaks.
 *
 * The exchange is one request and one reply: the pump answers a command either with data (`op` 0x05,
 * `sub`, payload) or with an acknowledgement (`op` 0x06, `sub`, `01`). The reply's `code` field echoes
 * the request's CRC-16, and the reply's own CRC-16 becomes the code of the next request - both rules
 * are what the real pump does, verified on the reference capture.
 *
 * The state it reports is the same [EquilPumpState] the encrypted emulator uses, so a test can drive
 * either protocol against one pump.
 */
class EquilPlainPumpEmulator(
    val state: EquilPumpState = EquilPumpState(),
    private val aapsLogger: AAPSLogger? = null
) {

    /**
     * Handle one reassembled request.
     *
     * @return the reply message, or null when the request is not one this emulator knows.
     */
    fun processMessage(request: PlainMessage): PlainMessage? {
        val data = request.data
        if (data.size < 2) {
            aapsLogger?.debug(LTag.PUMPEMULATOR, "PlainEmulator: request too short ${Utils.bytesToHex(data)}")
            return null
        }
        val op = data[0].toInt() and 0xFF
        val sub = data[1].toInt() and 0xFF
        val payload = data.copyOfRange(2, data.size)
        aapsLogger?.debug(LTag.PUMPEMULATOR, "PlainEmulator: port=${request.port} op=$op sub=$sub payload=${Utils.bytesToHex(payload)}")

        val body = when (request.port) {
            EquilPlainPorts.DEVICES  -> devicesGet(op, sub)
            EquilPlainPorts.SERIAL   -> serialEcho(op, sub)
            EquilPlainPorts.HISTORY  -> historyGet(op, sub, payload)
            EquilPlainPorts.RESISTANCE -> resistanceGet(op, sub)
            EquilPlainPorts.TIME     -> timePort(op, sub, payload)
            EquilPlainPorts.COMMAND  -> commandPort(op, sub, payload)
            else                     -> null
        } ?: return null

        // The reply echoes the request's CRC-16 in its code field; its own CRC-16 is what the next
        // request carries, and buildMessage computes it.
        return EquilPlainCodec.parsePackets(
            EquilPlainCodec.buildMessage(EquilPlainCodec.replyPort(request.port), request.crc, body, 0).send.map { it.array() }
        )
    }

    // --- ports ---

    private fun devicesGet(op: Int, sub: Int): ByteArray? {
        if (op != EquilPlainPorts.OP_READ || sub != 0x00) return null
        // The record the captured pump sends: mostly zeroed, with 0x07D0 = 2000 at offset 17.
        val record = ByteArray(20)
        record[17] = 0xD0.toByte()
        record[18] = 0x07
        return dataReply(0x00, record)
    }

    private fun serialEcho(op: Int, sub: Int): ByteArray? {
        if (op != EquilPlainPorts.OP_REQUEST || sub != EquilPlainPorts.SUB_SERIAL_ECHO) return null
        return ack(EquilPlainPorts.SUB_SERIAL_ECHO)
    }

    private fun historyGet(op: Int, sub: Int, payload: ByteArray): ByteArray? {
        if (op != EquilPlainPorts.OP_READ || sub != EquilPlainPorts.SUB_HISTORY_GET) return null
        // The index is a 16-bit value, low byte first.
        val index = if (payload.size >= 2) (payload[0].toInt() and 0xFF) or ((payload[1].toInt() and 0xFF) shl 8) else 0
        val event = state.historyEvents.firstOrNull { it.index == index } ?: state.historyEvents.lastOrNull()
        val record = ByteArray(18)
        if (event != null) {
            record[0] = event.year.toByte()
            record[1] = event.month.toByte()
            record[2] = event.day.toByte()
            record[3] = event.hour.toByte()
            record[4] = event.minute.toByte()
            record[5] = event.second.toByte()
            record[6] = event.battery.toByte()
            record[7] = event.insulin.toByte()
            record[8] = (event.rate and 0xFF).toByte()
            record[9] = ((event.rate shr 8) and 0xFF).toByte()
            record[10] = (event.largeRate and 0xFF).toByte()
            record[11] = ((event.largeRate shr 8) and 0xFF).toByte()
            record[12] = (event.index and 0xFF).toByte()
            record[13] = ((event.index shr 8) and 0xFF).toByte()
            record[15] = event.type.toByte()
            record[16] = event.level.toByte()
            record[17] = event.parm.toByte()
        }
        return dataReply(EquilPlainPorts.SUB_HISTORY_GET, record)
    }

    private fun resistanceGet(op: Int, sub: Int): ByteArray? {
        if (op != EquilPlainPorts.OP_READ || sub != EquilPlainPorts.SUB_RESISTANCE_GET) return null
        return dataReply(EquilPlainPorts.SUB_RESISTANCE_GET, uint16(state.resistance))
    }

    private fun timePort(op: Int, sub: Int, payload: ByteArray): ByteArray? = when {
        op == EquilPlainPorts.OP_REQUEST && sub == EquilPlainPorts.SUB_TIME_SET -> {
            state.pumpTimeMillis = System.currentTimeMillis()
            ack(EquilPlainPorts.SUB_TIME_SET)
        }
        op == EquilPlainPorts.OP_REQUEST && sub == EquilPlainPorts.SUB_MODEL_SET -> {
            state.runningMode = if (payload.size >= 4) Utils.bytes2Int(payload.copyOfRange(0, 4)) else state.runningMode
            ack(EquilPlainPorts.SUB_MODEL_SET)
        }
        op == EquilPlainPorts.OP_READ && sub == EquilPlainPorts.SUB_INSULIN_GET ->
            dataReply(EquilPlainPorts.SUB_INSULIN_GET, byteArrayOf(state.currentInsulin.toByte()))
        else -> null
    }

    private fun commandPort(op: Int, sub: Int, payload: ByteArray): ByteArray? = when {
        op == EquilPlainPorts.OP_READ && sub == EquilPlainPorts.SUB_RUNNING_MODE_GET ->
            dataReply(EquilPlainPorts.SUB_RUNNING_MODE_GET, byteArrayOf(state.runningMode.toByte()))

        op == EquilPlainPorts.OP_READ && sub == EquilPlainPorts.SUB_TEMP_BASAL_GET ->
            dataReply(
                EquilPlainPorts.SUB_TEMP_BASAL_GET,
                Utils.intToBytes(if (state.isTempBasalRunning) state.tempBasalStep else 0) +
                    Utils.intToBytes(if (state.isTempBasalRunning) state.tempBasalDuration else 0)
            )

        op == EquilPlainPorts.OP_READ && sub == EquilPlainPorts.SUB_BASAL_GET -> {
            val rates = ByteArray(96)
            state.basalRates.forEachIndexed { i, rate ->
                rates[i * 2] = (rate and 0xFF).toByte()
                rates[i * 2 + 1] = ((rate shr 8) and 0xFF).toByte()
            }
            dataReply(EquilPlainPorts.SUB_BASAL_GET, rates)
        }

        op == EquilPlainPorts.OP_REQUEST && sub == EquilPlainPorts.SUB_BASAL_SET -> {
            // 48 half hours, each two bytes low byte first, duplicated.
            for (i in 0 until 24) {
                val lo = payload.getOrNull(i * 4)?.toInt()?.and(0xFF) ?: 0
                val hi = payload.getOrNull(i * 4 + 1)?.toInt()?.and(0xFF) ?: 0
                state.basalRates[i] = (hi shl 8) or lo
            }
            ack(EquilPlainPorts.SUB_BASAL_SET)
        }

        op == EquilPlainPorts.OP_REQUEST && sub == EquilPlainPorts.SUB_SETTING_SET -> {
            state.basalThresholdStep = uint16At(payload, 12)
            state.bolusThresholdStep = uint16At(payload, 14)
            ack(EquilPlainPorts.SUB_SETTING_SET)
        }

        op == EquilPlainPorts.OP_REQUEST && sub == EquilPlainPorts.SUB_STEP_SET -> {
            state.resistance = state.resistance.coerceAtLeast(0)
            ack(EquilPlainPorts.SUB_STEP_SET)
        }

        op == EquilPlainPorts.OP_REQUEST && sub == EquilPlainPorts.SUB_ALARM_SET -> {
            state.alarmMode = if (payload.size >= 4) Utils.bytes2Int(payload.copyOfRange(0, 4)) else state.alarmMode
            ack(EquilPlainPorts.SUB_ALARM_SET)
        }

        op == EquilPlainPorts.OP_REQUEST && sub == EquilPlainPorts.SUB_INSULIN_CHANGE -> {
            state.currentInsulin = 150
            ack(EquilPlainPorts.SUB_INSULIN_CHANGE)
        }

        op == EquilPlainPorts.OP_REQUEST && sub == EquilPlainPorts.SUB_UNLABELLED_0A ->
            ack(EquilPlainPorts.SUB_UNLABELLED_0A)

        op == EquilPlainPorts.OP_REQUEST && sub == EquilPlainPorts.SUB_BOLUS -> {
            val step = if (payload.size >= 4) Utils.bytes2Int(payload.copyOfRange(0, 4)) else 0
            val seconds = if (payload.size >= 8) Utils.bytes2Int(payload.copyOfRange(4, 8)) else 0
            state.lastBolusStep = step
            state.lastBolusStepTime = seconds
            state.lastBolusTime = System.currentTimeMillis()
            ack(EquilPlainPorts.SUB_BOLUS)
        }

        op == EquilPlainPorts.OP_REQUEST && sub == EquilPlainPorts.SUB_TEMP_BASAL_SET -> {
            val step = if (payload.size >= 4) Utils.bytes2Int(payload.copyOfRange(0, 4)) else 0
            val seconds = if (payload.size >= 8) Utils.bytes2Int(payload.copyOfRange(4, 8)) else 0
            state.isTempBasalRunning = step != 0 && seconds != 0
            state.tempBasalStep = step
            state.tempBasalDuration = seconds
            state.tempBasalStartTime = System.currentTimeMillis()
            ack(EquilPlainPorts.SUB_TEMP_BASAL_SET)
        }

        else -> null
    }

    // --- reply bodies ---

    private fun dataReply(sub: Int, payload: ByteArray): ByteArray =
        byteArrayOf(0x05, sub.toByte()) + payload

    private fun ack(sub: Int): ByteArray = byteArrayOf(0x06, sub.toByte(), 0x01)

    private fun uint16(value: Int): ByteArray = byteArrayOf((value and 0xFF).toByte(), ((value shr 8) and 0xFF).toByte())

    private fun uint16At(payload: ByteArray, offset: Int): Int {
        val lo = payload.getOrNull(offset)?.toInt()?.and(0xFF) ?: return 0
        val hi = payload.getOrNull(offset + 1)?.toInt()?.and(0xFF) ?: return 0
        return (hi shl 8) or lo
    }
}
