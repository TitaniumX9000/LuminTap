package net.stellafield.lumintap

import android.nfc.cardemulation.HostApduService
import android.os.Bundle

class ApduService : HostApduService() {
    private val feedback = TapFeedback.Session()
    fun interface Listener {
        fun exchange(command: ByteArray, response: ByteArray)
    }

    override fun processCommandApdu(command: ByteArray?, extras: Bundle?): ByteArray {
        val session = session
        if (session == null || command == null) return ToolboxProtocols.hex("6A82")
        val result = session.reply(command)
        listener?.exchange(command, result)
        return feedback.response(this, result)
    }

    override fun onDeactivated(reason: Int) {
        feedback.reset()
        session?.reset()
    }

    companion object {
        @Volatile var session: ApduLab.Responder? = null
        @Volatile var listener: Listener? = null
    }
}
