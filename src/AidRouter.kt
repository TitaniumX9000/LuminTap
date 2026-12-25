package net.stellafield.lumintap

/** A new SELECT by name always ends the preceding application, even on malformed input. */
internal class AidRouter {
    private var selected: ApduLab.Responder? = null

    fun reset() {
        selected?.reset()
        selected = null
    }

    fun reply(routes: Collection<ApduLab.Responder>, command: ByteArray): ByteArray {
        if (command.size >= 3 && command[1] == 0xA4.toByte() && command[2].toInt() == 4) {
            reset()
            val n = command.getOrNull(4)?.toInt() ?: 0
            if (command[0].toInt() == 0 && n in 5..16 && command.size in (5+n)..(6+n)) {
                val aid = ToolboxProtocols.hex(command.copyOfRange(5,5+n))
                selected = routes.firstOrNull { it.aid() == aid }
            }
        }
        return selected?.reply(command) ?: ToolboxProtocols.hex("6A82")
    }

}
