package net.stellafield.lumintap

import java.util.Arrays
import java.util.Locale

class AccessIdentity {
    val id: String
    val name: String
    val uid: ByteArray
    val atqa: ByteArray
    val sak: Int
    val note: String
    val createdAt: Long
    val styleId: Int
    val iconId: Int
    val patternId: Int

    constructor(
        id: String,
        name: String,
        uid: ByteArray,
        atqa: ByteArray,
        sak: Int,
        note: String,
        createdAt: Long,
    ) : this(id, name, uid, atqa, sak, note, createdAt, 0, 0, 0)

    constructor(
        id: String,
        name: String,
        uid: ByteArray,
        atqa: ByteArray,
        sak: Int,
        note: String,
        createdAt: Long,
        styleId: Int,
        iconId: Int,
    ) : this(id, name, uid, atqa, sak, note, createdAt, styleId, iconId, 0)

    constructor(
        id: String?,
        name: String?,
        uid: ByteArray?,
        atqa: ByteArray?,
        sak: Int,
        note: String?,
        createdAt: Long,
        styleId: Int,
        iconId: Int,
        patternId: Int,
    ) {
        if (uid == null || (uid.size != 4 && uid.size != 7 && uid.size != 10)) {
            throw IllegalArgumentException("Invalid UID length")
        }
        if (atqa == null || atqa.size != 2 || sak < 0 || sak > 255) {
            throw IllegalArgumentException("Invalid NFC-A identity")
        }
        this.id = (id.orEmpty())
        this.name =
            (if ((name == null || name.trim().isEmpty())) ("NFC-A " + uid.size + "B")
            else name.trim())
        this.uid = uid.clone()
        this.atqa = atqa.clone()
        this.sak = sak
        this.note = (if (note == null) "" else note.trim())
        this.createdAt = createdAt
        this.styleId = Math.abs(styleId) % 8
        this.iconId = Math.abs(iconId) % 8
        this.patternId = Math.abs(patternId) % 4
    }

    fun bitFrameSdd(): Byte {
        return atqa[0]
    }

    fun platformConfig(): Byte {
        return atqa[1]
    }

    fun selInfo(): Byte {
        return sak.toByte()
    }

    fun isLegacyTypeA(): Boolean {
        return ((sak and 32)) == 0
    }

    fun chipLabel(): String {
        fun matches(a: Int, b: Int) =
            (atqa[0].toInt() == a && atqa[1].toInt() == b) ||
                (atqa[0].toInt() == b && atqa[1].toInt() == a)
        return when {
            sak == 9 && matches(4, 0) -> "MIFARE Mini"
            sak == 40 && matches(4, 0) -> "Classic 1K · ISO-DEP"
            sak == 136 && matches(4, 0) -> "Classic 1K (INF)"
            sak == 0 && matches(68, 0) -> "NTAG / UL"
            sak == 32 && matches(68, 3) -> "DESFire"
            sak and 32 != 0 -> if (sak and 8 != 0) "CPU / Dual" else "ISO-DEP / Type 4"
            sak == 8 -> "Classic 1K"
            sak == 24 -> "Classic 4K"
            sak == 0 -> "Type 2 (NTAG/UL)"
            uid.size == 7 -> "NFC-A 7B"
            uid.size == 10 -> "NFC-A 10B"
            else -> "NFC-A"
        }
    }

    fun uidHex(): String {
        return hex(uid)
    }

    fun uidFormatted(): String {
        return hexSpaced(uid)
    }

    fun uidMasked(): String {
        if (uid.size <= 2) return hexSpaced(uid)
        val sb = StringBuilder()
        for (i in 0 until uid.size) {
            if (i > 0) sb.append(' ')
            if (i == 0 || i == uid.size - 1) appendByte(sb, uid[i]) else sb.append("\u2022\u2022")
        }
        return sb.toString()
    }

    fun uidDisplay(masked: Boolean): String {
        return (if (masked) uidMasked() else uidFormatted())
    }

    fun atqaHex(): String {
        return hex(atqa)
    }

    fun sakHex(): String {
        return String.format(Locale.ROOT, "%02X", sak)
    }

    fun summaryLine(): String {
        return "UID " + uidFormatted() + "  \u00b7  ATQA " + atqaHex() + "  \u00b7  SAK " + sakHex()
    }

    fun sameHardware(other: AccessIdentity?): Boolean {
        return other != null &&
            Arrays.equals(uid, other.uid) &&
            Arrays.equals(atqa, other.atqa) &&
            sak == other.sak
    }

    companion object {
        private const val digits = "0123456789ABCDEF"

        private fun appendByte(out: StringBuilder, b: Byte) {
            val n = b.toInt() and 255
            out.append(digits[n ushr 4]).append(digits[n and 15])
        }

        fun hex(bytes: ByteArray) = ToolboxProtocols.hex(bytes)

        fun hexSpaced(bytes: ByteArray) =
            buildString(bytes.size * 3) {
                for (b in bytes) {
                    if (isNotEmpty()) append(' ')
                    appendByte(this, b)
                }
            }

        fun parseHex(s: String?) =
            ToolboxProtocols.hex(s.orEmpty().replace("-", "").replace("_", ""))

        fun randomRid(uid: ByteArray?) = uid?.size == 4 && uid[0].toInt() == 8

        fun validate(uid: String, atqa: String, sak: Int): String =
            try {
                when {
                    parseHex(uid).size !in listOf(4, 7, 10) -> "UID must contain 4, 7 or 10 bytes"
                    parseHex(atqa).size != 2 -> "ATQA must contain 2 bytes"
                    sak !in 0..255 -> "Invalid SAK"
                    else -> ""
                }
            } catch (e: IllegalArgumentException) {
                "Invalid hex"
            }

        fun guessIconId(name: String?): Int {
            if (name == null) return 7
            val n = name.lowercase(Locale.ROOT)
            if (
                n.contains("\u6821") ||
                    n.contains("\u5b66") ||
                    n.contains("campus") ||
                    n.contains("school")
            )
                return 1
            if (
                n.contains("\u8f66") ||
                    n.contains("\u5730\u94c1") ||
                    n.contains("\u516c\u4ea4") ||
                    n.contains("transit") ||
                    n.contains("bus")
            )
                return 2
            if (
                n.contains("\u5bb6") ||
                    n.contains("\u516c\u5bd3") ||
                    n.contains("\u5c0f\u533a") ||
                    n.contains("home")
            )
                return 3
            if (
                n.contains("\u53f8") ||
                    n.contains("\u5de5") ||
                    n.contains("\u529e") ||
                    n.contains("work") ||
                    n.contains("office")
            )
                return 4
            if (n.contains("\u505c") || n.contains("\u5e93") || n.contains("park")) return 5
            if (n.contains("\u94a5") || n.contains("\u9501") || n.contains("key")) return 6
            if (n.contains("\u95e8") || n.contains("\u7981") || n.contains("door")) return 0
            return 7
        }
    }
}
