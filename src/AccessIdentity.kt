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
        return NativeCore.safeClassify(atqa, sak, uid.size)
    }

    fun uidHex(): String {
        return hex(uid)
    }

    fun uidFormatted(): String {
        return (if (NativeCore.isLoaded()) NativeCore.formatUidSpaced(uid) else hexSpaced(uid))
    }

    fun uidMasked(): String {
        if (NativeCore.isLoaded()) return NativeCore.formatUidMasked(uid)
        if (uid.size <= 2) return hexSpaced(uid)
        val sb = StringBuilder()
        for (i in 0 until uid.size) {
            if (i > 0) sb.append(' ')
            if (i == 0 || i == uid.size - 1)
                sb.append(String.format(Locale.ROOT, "%02X", (uid[i].toInt() and 255)))
            else sb.append("\u2022\u2022")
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
        fun hex(bytes: ByteArray): String {
            if (NativeCore.isLoaded()) return NativeCore.hexEncode(bytes)
            val sb = StringBuilder(bytes.size * 2)
            for (b in bytes) {
                sb.append(String.format(Locale.ROOT, "%02X", (b.toInt() and 255)))
            }
            return sb.toString()
        }

        fun hexSpaced(bytes: ByteArray): String {
            val sb = StringBuilder(bytes.size * 3)
            for (i in 0 until bytes.size) {
                if (i > 0) sb.append(' ')
                sb.append(String.format(Locale.ROOT, "%02X", (bytes[i].toInt() and 255)))
            }
            return sb.toString()
        }

        fun parseHex(s: String?): ByteArray {
            if (NativeCore.isLoaded()) {
                val res = NativeCore.parseHex((s.orEmpty()))
                if (res.size == 0 && s != null && !s.trim().isEmpty()) {
                    throw IllegalArgumentException("Invalid hex string")
                }
                return res
            }
            return parseHexFallback(s)
        }

        fun parseHexFallback(s: String?): ByteArray {
            val clean = (if (s == null) "" else s.replace(Regex("[^0-9A-Fa-f]"), ""))
            if (clean.length % 2 != 0) throw IllegalArgumentException("Odd hex length")
            val out = ByteArray(clean.length / 2)
            for (i in 0 until out.size) {
                out[i] = Integer.parseInt(clean.substring(i * 2, i * 2 + 2), 16).toByte()
            }
            return out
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
