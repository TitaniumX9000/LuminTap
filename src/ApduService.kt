package net.stellafield.lumintap

import android.nfc.cardemulation.HostApduService
import android.os.Bundle

class ApduService : HostApduService() {
    private val feedback = TapFeedback.Session()
    fun interface Listener {
        fun exchange(command: ByteArray, response: ByteArray)
    }

    override fun processCommandApdu(command: ByteArray?, extras: Bundle?): ByteArray {
        val debug = foreground
        if (command == null) return ToolboxProtocols.hex("6A82")
        val result = debug?.responder?.reply(command) ?: WalletHce.reply(this,command)
        debug?.listener?.exchange(command, result)
        return feedback.response(this, result)
    }

    override fun onDeactivated(reason: Int) {
        feedback.reset()
        WalletHce.reset()
        session?.reset()
    }

    companion object {
        private class Foreground(val responder: ApduLab.Responder, val listener: Listener)
        @Volatile private var foreground: Foreground? = null
        val session get() = foreground?.responder

        internal fun attach(responder: ApduLab.Responder, listener: Listener) {
            WalletHce.reset()
            foreground = Foreground(responder, listener)
            FieldMonitorSvc.refreshPlan()
        }

        internal fun detach(owner: ApduLab.Responder) {
            if (session !== owner) return
            foreground = null
            WalletHce.reset()
            FieldMonitorSvc.refreshPlan()
        }
    }
}
