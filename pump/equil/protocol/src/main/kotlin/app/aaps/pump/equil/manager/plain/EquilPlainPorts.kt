package app.aaps.pump.equil.manager.plain

/**
 * Ports and sub-codes of the official Microtech PDA remote.
 *
 * The sub-codes are the same as in the encrypted protocol - only the port differs, and the reply
 * port is the request port with its two bytes swapped (see [EquilPlainCodec.replyPort]).
 *
 * Verified against the reference capture of a complete pair / prime / rewind / unpair cycle.
 */
object EquilPlainPorts {

    /** Device record. The only port that answers before the pump is initialised. */
    const val DEVICES = "0000"

    /** Serial echo, the remote's second command. */
    const val SERIAL = "0101"

    /** History read. Answers on [HISTORY_REPLY]. */
    const val HISTORY = "0105"
    const val HISTORY_REPLY = "0501"

    /** Settings, basal, bolus, prime, alarm, insulin change. */
    const val COMMAND = "0404"

    /** Resistance read. Answers on [RESISTANCE_REPLY]. */
    const val RESISTANCE = "0415"
    const val RESISTANCE_REPLY = "1504"

    /** Clock and insulin remaining. */
    const val TIME = "0505"

    // --- sub-codes, identical to the encrypted protocol ---

    const val SUB_MODEL_SET = 0x00
    const val SUB_TIME_SET = 0x00
    const val SUB_HISTORY_GET = 0x01
    const val SUB_BASAL_SET = 0x02
    const val SUB_BASAL_GET = 0x02
    const val SUB_RESISTANCE_GET = 0x02
    const val SUB_BOLUS = 0x03
    const val SUB_TEMP_BASAL_SET = 0x04
    const val SUB_TEMP_BASAL_GET = 0x04
    const val SUB_SETTING_SET = 0x05
    const val SUB_INSULIN_CHANGE = 0x06
    const val SUB_STEP_SET = 0x07
    const val SUB_INSULIN_GET = 0x07
    const val SUB_UNLABELLED_0A = 0x0A
    const val SUB_ALARM_SET = 0x0B

    /**
     * The running mode read keeps the encrypted protocol's sub-code. The remote's own `02 01 FF` on
     * port `0404` is a different, unlabelled read - it answers a 4-byte value that is 1 during the
     * prime and 0 after it - so it is not the running mode and the driver does not use it.
     */
    const val SUB_RUNNING_MODE_GET = 0x00
    const val SUB_SERIAL_ECHO = 0x03

    /** First byte of a command body: a set/read request. */
    const val OP_REQUEST = 0x01

    /** First byte of a command body: a read request. */
    const val OP_READ = 0x02

    /** First byte of a command body: the "next" step of a multi-part exchange. */
    const val OP_NEXT = 0x00
}
