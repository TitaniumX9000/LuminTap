package net.stellafield.lumintap

import java.util.Arrays

class Type4 {
    private val local: Boolean
    private val capability: ByteArray

    constructor() {
        local = false
        capability = CC
    }

    constructor(file: ByteArray) {
        if (file.size > 4096 || file.size < 2) throw IllegalArgumentException("NDEF > 4096 B")
        local = true
        payload = file.clone()
        capability = CC.clone()
        capability[11] = 16
    }

    var payload: ByteArray = TEXT
    var app: Boolean = false
    var read: Boolean = false
    var file: ByteArray? = null

    fun clear() {
        app = false
        read = false
        file = null
        if (!local && NativeCore.isLoaded()) NativeCore.type4Reset()
    }

    fun exchange(c: ByteArray?): ByteArray {
        if (!local && NativeCore.isLoaded()) {
            return NativeCore.type4Exchange((if (c == null) ByteArray(0) else c))
        }
        if (c == null || c.size < 4) return hex("6700")
        if (c[0].toInt() != 0) return hex("6E00")
        val ins = (c[1].toInt() and 255)
        val p = (c[2].toInt() and 255)
        val q = (c[3].toInt() and 255)
        if (ins == 164 && p == 4) {
            clear()
            app =
                (q == 0 || q == 12) &&
                    (c.size == 12 || c.size == 13) &&
                    c[4].toInt() == 7 &&
                    Arrays.equals(Arrays.copyOfRange(c, 5, 12), hex(AID))
            return hex((if (app) "9000" else "6A82"))
        }
        if (!app) return hex("6985")
        if (ins == 164) {
            file = null
            if (
                p != 0 ||
                    (q != 12 && q != 0) ||
                    c.size < 7 ||
                    c[4].toInt() != 2 ||
                    c[5] != 225.toByte()
            )
                return hex("6A82")
            file =
                (if (c[6].toInt() == 3) capability else (if (c[6].toInt() == 4) payload else null))
            return hex((if (file == null) "6A82" else "9000"))
        }
        if (ins == 214) return hex("6986")
        if (ins != 176) return hex("6D00")
        val file = file
        if (file == null) return hex("6986")
        if (c.size != 5) return hex("6700")
        val start = p * 256 + q
        val n = (c[4].toInt() and 255)
        if (start >= file.size) return hex("6B00")
        val end = Math.min(file.size, start + ((if (n == 0) 256 else n)))
        val b = Arrays.copyOfRange(file, start, end + 2)
        b[b.size - 2] = 144.toByte()
        b[b.size - 1] = 0
        if (file == payload && end == file.size) read = true
        return b
    }

    companion object {
        const val AID: String = "D2760000850101"
        val CC: ByteArray = hex("000F2000FF00FF0406E104010000FF")
        val TEXT: ByteArray = hex("0011D1010D5402656E5461704C6162204B3730")

        fun hex(s: String): ByteArray {
            val b = ByteArray(s.length / 2)
            for (i in 0 until b.size) {
                b[i] = Integer.parseInt(s.substring(2 * i, 2 * i + 2), 16).toByte()
            }
            return b
        }

        fun encodeTextFile(lang: String, text: String): ByteArray {
            if (NativeCore.isLoaded()) {
                return NativeCore.encodeNdefText(lang, text)
            }
            val l = lang.toByteArray(java.nio.charset.StandardCharsets.UTF_8)
            val t = text.toByteArray(java.nio.charset.StandardCharsets.UTF_8)
            val pl = 1 + l.size + t.size
            val rl = 4 + pl
            val out = ByteArray(2 + rl)
            out[0] = ((((rl shr 8)) and 255)).toByte()
            out[1] = ((rl and 255)).toByte()
            out[2] = 209.toByte()
            out[3] = 1
            out[4] = pl.toByte()
            out[5] = 'T'.code.toByte()
            out[6] = l.size.toByte()
            System.arraycopy(l, 0, out, 7, l.size)
            System.arraycopy(t, 0, out, 7 + l.size, t.size)
            return out
        }

        fun test(): Boolean {
            val t = Type4()
            val commands =
                arrayOf(
                    "00B0000002",
                    "00A4040007" + AID + "00",
                    "00A4000C02E103",
                    "00B000000F",
                    "00A4000C02E104",
                    "00B0000002",
                    "00B0000211",
                    "00D600000100",
                    "00B0FFFF02",
                )
            val answers =
                arrayOf(
                    "6985",
                    "9000",
                    "9000",
                    "000F2000FF00FF0406E104010000FF9000",
                    "9000",
                    "00119000",
                    "D1010D5402656E5461704C6162204B37309000",
                    "6986",
                    "6B00",
                )
            for (i in 0 until commands.size) {
                if (!Arrays.equals(t.exchange(hex(commands[i])), hex(answers[i]))) return false
            }
            t.clear()
            return true
        }
    }
}
