package net.stellafield.lumintap;

import java.nio.charset.StandardCharsets;

/**
 * JNI bridge to LuminTap's Rust core (`liblumintap_core.so`).
 *
 * All core NFC-A identity validation, chip classification, Type-4 NDEF APDU
 * processing, TSV/JSON backup serialization, NCI baseline policy, RF field
 * debouncing, and card visual presets execute inside the Rust library.
 */
final class NativeCore {
    private static volatile boolean loaded = false;
    private static volatile String loadError = "";

    static synchronized void ensureLoaded() {
        if (loaded) return;
        try {
            System.loadLibrary("lumintap_core");
            loaded = true;
            loadError = "";
        } catch (Throwable t) {
            loaded = false;
            loadError = t.getClass().getSimpleName() + ": " + String.valueOf(t.getMessage());
        }
    }

    static boolean isLoaded() {
        ensureLoaded();
        return loaded;
    }

    static String getLoadError() {
        return loadError;
    }

    // Native Rust JNI entry points
    static native String engineVersion();
    static native boolean selfTest();
    static native String validateIdentity(String uidHex, String atqaHex, int sak);
    static native boolean isRandomRidPrefix(byte[] uid);
    static native String classifyChip(byte[] atqa, int sak, int uidLen);
    static native String formatUidSpaced(byte[] uid);
    static native String formatUidMasked(byte[] uid);
    static native byte[] parseHex(String hex);
    static native String hexEncode(byte[] data);
    static native boolean shouldPreApplyBaseline(String device, boolean hasDerpFestStateApi);
    static native byte[] baselineParams(String device, boolean hasDerpFestStateApi);
    static native String statusMessage(int code);
    static native byte[] type4Exchange(byte[] apdu);
    static native void type4Reset();
    static native void type4SetText(String lang, String text);
    static native void type4SetPayload(byte[] payload);
    static native long type4Stats();
    static native byte[] encodeNdefText(String lang, String text);
    static native String decodeNdefText(byte[] payload);
    static native boolean fieldOnEvent(boolean active, long nowMs);
    static native int normalizeRevertSeconds(int seconds);
    static native String exportJsonFromTsv(String tsv, String autoCardId);
    static native String importJsonToTsv(String json);
    static native int themeStartColor(int styleId);
    static native int themeEndColor(int styleId);
    static native int themeAccentColor(int styleId);
    static native String themeLabel(int styleId);

    // DIY Toolbox encrypted card engine (SHA-256 + HMAC-SHA256 + CTR)
    private static native boolean diyToolboxConfigureEncoded(String keys, String payloads);
    static native byte[] diyToolboxExchange(byte[] apdu, long seedMs);
    static native void diyToolboxReset();
    static native long diyToolboxStats();
    static native String diyToolboxCiphertextHex(int sector);
    static native String diyPreviewHex(String key, String payload, int sector);
    private static native String diyToolboxVirtualTapEncoded(
            String keys, String payloads, String readerKey, int sector, long seedMs);

    static boolean configureDiyToolbox(String[] keys, String[] payloads) {
        return isLoaded() && diyToolboxConfigureEncoded(encodeDiyToolboxValues(keys), encodeDiyToolboxValues(payloads));
    }

    static String diyToolboxVirtualTap(
            String[] keys, String[] payloads, String readerKey, int sector, long seedMs) {
        return diyToolboxVirtualTapEncoded(
                encodeDiyToolboxValues(keys), encodeDiyToolboxValues(payloads), readerKey, sector, seedMs);
    }

    private static String encodeDiyToolboxValues(String[] values) {
        if (values == null || values.length != 16) {
            throw new IllegalArgumentException("Exactly 16 sector values are required");
        }
        StringBuilder encoded = new StringBuilder();
        for (String value : values) {
            String safeValue = value == null ? "" : value;
            encoded.append(safeValue.getBytes(StandardCharsets.UTF_8).length).append(':').append(safeValue);
        }
        return encoded.toString();
    }

    // NFC Auto On/Off Schedule
    static native boolean schedInOffWindow(int nowMin, int offMin, int onMin);
    static native int schedNextTransition(int nowMin, int offMin, int onMin);

    // Safe wrappers used across the Android shell
    static String safeVersion() {
        return isLoaded() ? engineVersion() : "fallback";
    }

    static boolean safeSelfTest() {
        return isLoaded() && selfTest();
    }

    static String safeValidate(String uidHex, String atqaHex, int sak) {
        if (isLoaded()) return validateIdentity(uidHex, atqaHex, sak);
        try {
            byte[] u = AccessIdentity.parseHexFallback(uidHex);
            if (u.length != 4 && u.length != 7 && u.length != 10) return "UID length must be 4, 7, or 10 bytes";
            byte[] a = AccessIdentity.parseHexFallback(atqaHex);
            if (a.length != 2) return "ATQA must be exactly 2 bytes";
            if (sak < 0 || sak > 255) return "SAK must be between 0x00 and 0xFF";
            return "";
        } catch (IllegalArgumentException e) {
            return e.getMessage() == null ? "Invalid hex" : e.getMessage();
        }
    }

    static boolean safeIsRandomRidPrefix(byte[] uid) {
        if (uid == null || uid.length != 4) return false;
        return isLoaded() ? isRandomRidPrefix(uid) : ((uid[0] & 0xFF) == 0x08);
    }

    static String safeClassify(byte[] atqa, int sak, int uidLen) {
        if (isLoaded()) return classifyChip(atqa, sak, uidLen);
        if ((sak & 0x20) != 0) return "ISO-DEP / Type 4";
        if (sak == 0x08) return "MIFARE Classic 1K";
        if (sak == 0x18) return "MIFARE Classic 4K";
        if (sak == 0x00) return "Type 2 (NTAG/UL)";
        return "NFC-A " + uidLen + "B";
    }

    static int safeThemeStart(int styleId) {
        if (isLoaded()) return themeStartColor(styleId);
        return Theme.FALLBACK_THEMES[Math.abs(styleId) % Theme.FALLBACK_THEMES.length][0];
    }

    static int safeThemeEnd(int styleId) {
        if (isLoaded()) return themeEndColor(styleId);
        return Theme.FALLBACK_THEMES[Math.abs(styleId) % Theme.FALLBACK_THEMES.length][1];
    }

    static int safeThemeAccent(int styleId) {
        if (isLoaded()) return themeAccentColor(styleId);
        return Theme.FALLBACK_THEMES[Math.abs(styleId) % Theme.FALLBACK_THEMES.length][2];
    }

    static String safeThemeLabel(int styleId) {
        if (isLoaded()) return themeLabel(styleId);
        return Theme.FALLBACK_THEME_NAMES[Math.abs(styleId) % Theme.FALLBACK_THEME_NAMES.length];
    }
}
