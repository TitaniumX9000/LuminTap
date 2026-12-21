package net.stellafield.lumintap

import java.nio.charset.StandardCharsets

object NativeCore {
    @Volatile private var loaded: Boolean = false
    @Volatile private var loadError: String = ""

    @Synchronized
    fun ensureLoaded() {
        if (loaded) return
        try {
            System.loadLibrary("lumintap_core")
            loaded = true
            loadError = ""
        } catch (t: Throwable) {
            loaded = false
            loadError = t.javaClass.simpleName + ": " + t.message.toString()
        }
    }

    fun isLoaded(): Boolean {
        ensureLoaded()
        return loaded
    }

    fun getLoadError(): String {
        return loadError
    }

    @JvmStatic external fun engineVersion(): String

    @JvmStatic external fun selfTest(): Boolean

    @JvmStatic external fun validateIdentity(uidHex: String, atqaHex: String, sak: Int): String

    @JvmStatic external fun isRandomRidPrefix(uid: ByteArray?): Boolean

    @JvmStatic external fun classifyChip(atqa: ByteArray, sak: Int, uidLen: Int): String

    @JvmStatic external fun formatUidSpaced(uid: ByteArray): String

    @JvmStatic external fun formatUidMasked(uid: ByteArray): String

    @JvmStatic external fun parseHex(hex: String?): ByteArray

    @JvmStatic external fun hexEncode(data: ByteArray): String

    @JvmStatic
    external fun shouldPreApplyBaseline(device: String, hasDerpFestStateApi: Boolean): Boolean

    @JvmStatic external fun baselineParams(device: String, hasDerpFestStateApi: Boolean): ByteArray

    @JvmStatic external fun statusMessage(code: Int): String

    @JvmStatic external fun type4Exchange(apdu: ByteArray?): ByteArray

    @JvmStatic external fun type4Reset()

    @JvmStatic external fun type4SetText(lang: String, text: String)

    @JvmStatic external fun type4SetPayload(payload: ByteArray?)

    @JvmStatic external fun type4Stats(): Long

    @JvmStatic external fun encodeNdefText(lang: String, text: String): ByteArray

    @JvmStatic external fun decodeNdefText(payload: ByteArray): String

    @JvmStatic external fun fieldOnEvent(active: Boolean, nowMs: Long): Boolean

    @JvmStatic external fun normalizeRevertSeconds(seconds: Int): Int

    @JvmStatic external fun exportJsonFromTsv(tsv: String?, autoCardId: String): String

    @JvmStatic external fun importJsonToTsv(json: String?): String

    @JvmStatic external fun themeStartColor(styleId: Int): Int

    @JvmStatic external fun themeEndColor(styleId: Int): Int

    @JvmStatic external fun themeAccentColor(styleId: Int): Int

    @JvmStatic external fun themeLabel(styleId: Int): String

    private @JvmStatic external fun diyToolboxConfigureEncoded(
        keys: String,
        payloads: String,
    ): Boolean

    @JvmStatic external fun diyToolboxExchange(apdu: ByteArray?, seedMs: Long): ByteArray

    @JvmStatic external fun diyToolboxReset()

    @JvmStatic external fun diyToolboxStats(): Long

    @JvmStatic external fun diyToolboxCiphertextHex(sector: Int): String

    @JvmStatic external fun diyPreviewHex(key: String, payload: String, sector: Int): String

    private @JvmStatic external fun diyToolboxVirtualTapEncoded(
        keys: String,
        payloads: String,
        readerKey: String,
        sector: Int,
        seedMs: Long,
    ): String

    fun configureDiyToolbox(keys: Array<String>, payloads: Array<String>): Boolean {
        return isLoaded() &&
            diyToolboxConfigureEncoded(
                encodeDiyToolboxValues(keys),
                encodeDiyToolboxValues(payloads),
            )
    }

    fun diyToolboxVirtualTap(
        keys: Array<String>,
        payloads: Array<String>,
        readerKey: String,
        sector: Int,
        seedMs: Long,
    ): String {
        return diyToolboxVirtualTapEncoded(
            encodeDiyToolboxValues(keys),
            encodeDiyToolboxValues(payloads),
            readerKey,
            sector,
            seedMs,
        )
    }

    private fun encodeDiyToolboxValues(values: Array<String>?): String {
        if (values == null || values.size != 16) {
            throw IllegalArgumentException("Exactly 16 sector values are required")
        }
        val encoded = StringBuilder()
        for (value in values) {
            val safeValue = (value.orEmpty())
            encoded
                .append(safeValue.toByteArray(StandardCharsets.UTF_8).size)
                .append(':')
                .append(safeValue)
        }
        return encoded.toString()
    }

    @JvmStatic external fun schedInOffWindow(nowMin: Int, offMin: Int, onMin: Int): Boolean

    @JvmStatic external fun schedNextTransition(nowMin: Int, offMin: Int, onMin: Int): Int

    fun safeVersion(): String {
        return (if (isLoaded()) engineVersion() else "fallback")
    }

    fun safeSelfTest(): Boolean {
        return isLoaded() && selfTest()
    }

    fun safeValidate(uidHex: String, atqaHex: String, sak: Int): String {
        if (isLoaded()) return validateIdentity(uidHex, atqaHex, sak)
        try {
            val u = AccessIdentity.parseHexFallback(uidHex)
            if (u.size != 4 && u.size != 7 && u.size != 10)
                return "UID length must be 4, 7, or 10 bytes"
            val a = AccessIdentity.parseHexFallback(atqaHex)
            if (a.size != 2) return "ATQA must be exactly 2 bytes"
            if (sak < 0 || sak > 255) return "SAK must be between 0x00 and 0xFF"
            return ""
        } catch (e: IllegalArgumentException) {
            return e.message ?: "Invalid hex"
        }
    }

    fun safeIsRandomRidPrefix(uid: ByteArray?): Boolean {
        if (uid == null || uid.size != 4) return false
        return (if (isLoaded()) isRandomRidPrefix(uid) else (((uid[0].toInt() and 255)) == 8))
    }

    fun safeClassify(atqa: ByteArray, sak: Int, uidLen: Int): String {
        if (isLoaded()) return classifyChip(atqa, sak, uidLen)
        if (((sak and 32)) != 0) return "ISO-DEP / Type 4"
        if (sak == 8) return "MIFARE Classic 1K"
        if (sak == 24) return "MIFARE Classic 4K"
        if (sak == 0) return "Type 2 (NTAG/UL)"
        return "NFC-A " + uidLen + "B"
    }

    fun safeThemeStart(styleId: Int): Int {
        if (isLoaded()) return themeStartColor(styleId)
        return Theme.FALLBACK_THEMES[Math.abs(styleId) % Theme.FALLBACK_THEMES.size][0]
    }

    fun safeThemeEnd(styleId: Int): Int {
        if (isLoaded()) return themeEndColor(styleId)
        return Theme.FALLBACK_THEMES[Math.abs(styleId) % Theme.FALLBACK_THEMES.size][1]
    }

    fun safeThemeAccent(styleId: Int): Int {
        if (isLoaded()) return themeAccentColor(styleId)
        return Theme.FALLBACK_THEMES[Math.abs(styleId) % Theme.FALLBACK_THEMES.size][2]
    }

    fun safeThemeLabel(styleId: Int): String {
        if (isLoaded()) return themeLabel(styleId)
        return Theme.FALLBACK_THEME_NAMES[Math.abs(styleId) % Theme.FALLBACK_THEME_NAMES.size]
    }
}
