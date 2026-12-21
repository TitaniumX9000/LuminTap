package net.stellafield.lumintap

import android.nfc.cardemulation.HostApduService
import android.os.Bundle
import java.util.Arrays

class Card : HostApduService() {
    private var routingToDiyToolbox: Boolean = false
    val t: Type4 = Type4()

    override fun processCommandApdu(c: ByteArray?, b: Bundle?): ByteArray {
        if (
            c != null &&
                c.size >= 13 &&
                c[0].toInt() == 0 &&
                c[1] == 164.toByte() &&
                c[2].toInt() == 4 &&
                c[4].toInt() == 8
        ) {
            val aid = Arrays.copyOfRange(c, 5, 13)
            routingToDiyToolbox = Arrays.equals(aid, DIY_TOOLBOX_AID_BYTES)
        }
        if (diyToolboxActive && routingToDiyToolbox && NativeCore.isLoaded()) {
            commands++
            return NativeCore.diyToolboxExchange(
                (if (c == null) ByteArray(0) else c),
                System.currentTimeMillis(),
            )
        }
        if (!active) {
            t.clear()
            return Type4.hex("6A82")
        }
        t.payload = payload
        commands++
        if (NativeCore.isLoaded()) {
            val resp = NativeCore.type4Exchange((if (c == null) ByteArray(0) else c))
            val stats = NativeCore.type4Stats()
            reads = ((stats and 4294967295L)).toInt()
            return resp
        }
        val before = t.read
        val result = t.exchange(c)
        if (t.read && !before) reads++
        return result
    }

    override fun onDeactivated(reason: Int) {
        routingToDiyToolbox = false
        t.clear()
        if (NativeCore.isLoaded()) NativeCore.diyToolboxReset()
    }

    companion object {
        const val DIY_TOOLBOX_AID: String = "F05441504C414254"
        private val DIY_TOOLBOX_AID_BYTES: ByteArray = Type4.hex(DIY_TOOLBOX_AID)
        var payload: ByteArray = Type4.TEXT
        @Volatile var active: Boolean = false
        @Volatile var diyToolboxActive: Boolean = false
        var reads: Int = 0
        var commands: Int = 0

        fun setCustomPayload(data: ByteArray?) {
            if (data != null && data.size > 0) {
                payload = data
                if (NativeCore.isLoaded()) NativeCore.type4SetPayload(data)
            }
        }
    }
}
