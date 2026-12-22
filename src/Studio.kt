package net.stellafield.lumintap

import net.stellafield.lumintap.ToolboxProtocols.hex

internal object Studio {
    fun inspect(bytes: ByteArray): String {
        require(bytes.size <= 4096)
        val ascii = bytes.map { if (it in 32..126) it.toInt().toChar() else '·' }.joinToString("")
        val utf = runCatching { bytes.decodeToString(throwOnInvalidSequence = true) }
            .getOrNull()?.takeIf { text -> text.none { it.isISOControl() } }
        val tree = runCatching { tlv(bytes) }.getOrNull()
        return listOfNotNull("ASCII  $ascii", utf?.let { "UTF-8  $it" },
            tree?.let { "BER-TLV\n$it" }).joinToString("\n")
    }

    fun tlv(data: ByteArray): String {
        require(data.size in 1..4096)
        val out = StringBuilder()
        var pos = 0
        var nodes = 0
        fun parse(end: Int, depth: Int) {
            require(depth <= 8)
            fun take(): Int {
                require(pos < end)
                return data[pos++].toInt() and 255
            }
            while (pos < end) {
                require(++nodes <= 128)
                val start = pos
                val first = take()
                require(first != 0 && first != 255)
                if (first and 31 == 31) {
                    do {
                        require(pos - start < 4)
                        val next = take()
                        require(pos != start + 2 || next and 127 != 0)
                    } while (next and 128 != 0)
                }
                val tag = hex(data.copyOfRange(start, pos))
                val size = when (val n = take()) {
                    129 -> take()
                    130 -> take() * 256 + take()
                    in 0..127 -> n
                    else -> error("length")
                }
                val limit = pos + size
                require(limit <= end)
                out.append("  ".repeat(depth)).append(tag).append(" [").append(size).append("]")
                if (first and 32 != 0) {
                    out.append('\n')
                    parse(limit, depth + 1)
                } else {
                    out.append(' ').append(hex(data.copyOfRange(pos, limit))).append('\n')
                    pos = limit
                }
            }
        }
        parse(data.size, 0)
        return out.toString().trimEnd()
    }

    // Export only protocol metadata, never payloads, card identifiers, or arbitrary error strings.
    fun sanitized(text: String): String = text.lineSequence().mapNotNull { line ->
        when {
            line.startsWith("→ ") -> runCatching { "→ " + ApduTrace.header(hex(line.drop(2))) }.getOrNull()
            line.startsWith("← ") -> runCatching { "← " + ApduTrace.status(hex(line.drop(2))) }.getOrNull()
            line.matches(Regex("RTT [0-9]+ µs|ASSERT (PASS|FAIL) · step [0-9]+")) -> line
            else -> null
        }
    }.joinToString("\n")

    fun wifi(ssid: String, password: String): ByteArray {
        val name = ssid.toByteArray()
        val secret = password.toByteArray()
        require(name.size in 1..32 && (secret.size in 8..63 || secret.isEmpty()))
        fun attr(id: Int, value: ByteArray) =
            byteArrayOf((id shr 8).toByte(), id.toByte(), (value.size shr 8).toByte(), value.size.toByte()) + value
        val open = secret.isEmpty()
        return attr(0x100E, attr(0x1026, byteArrayOf(1)) + attr(0x1045, name) +
            attr(0x1003, byteArrayOf(0, if (open) 1 else 32)) +
            attr(0x100F, byteArrayOf(0, if (open) 1 else 8)) +
            attr(0x1027, secret) + attr(0x1020, ByteArray(6) { -1 }))
    }
}
