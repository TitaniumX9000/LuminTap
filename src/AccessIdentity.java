package net.stellafield.lumintap;

import java.util.Arrays;
import java.util.Locale;

/**
 * Immutable NFC-A public identity (UID / ATQA / SAK) with visual metadata.
 * Delegates validation, formatting, and chip classification to `NativeCore` (Rust).
 * Never stores or copies encrypted MIFARE Classic sectors or keys.
 */
final class AccessIdentity {
    final String id;
    final String name;
    final byte[] uid;
    final byte[] atqa;
    final int sak;
    final String note;
    final long createdAt;
    final int styleId;
    final int iconId;
    final int patternId;

    AccessIdentity(String id, String name, byte[] uid, byte[] atqa, int sak,
                   String note, long createdAt) {
        this(id, name, uid, atqa, sak, note, createdAt, 0, 0, 0);
    }

    AccessIdentity(String id, String name, byte[] uid, byte[] atqa, int sak,
                   String note, long createdAt, int styleId, int iconId) {
        this(id, name, uid, atqa, sak, note, createdAt, styleId, iconId, 0);
    }

    AccessIdentity(String id, String name, byte[] uid, byte[] atqa, int sak,
                   String note, long createdAt, int styleId, int iconId, int patternId) {
        if (uid == null || (uid.length != 4 && uid.length != 7 && uid.length != 10)) {
            throw new IllegalArgumentException("Invalid UID length");
        }
        if (atqa == null || atqa.length != 2 || sak < 0 || sak > 255) {
            throw new IllegalArgumentException("Invalid NFC-A identity");
        }
        this.id = id == null ? "" : id;
        this.name = (name == null || name.trim().isEmpty()) ? ("NFC-A " + uid.length + "B") : name.trim();
        this.uid = uid.clone();
        this.atqa = atqa.clone();
        this.sak = sak;
        this.note = note == null ? "" : note.trim();
        this.createdAt = createdAt;
        this.styleId = Math.abs(styleId) % 8;
        this.iconId = Math.abs(iconId) % 8;
        this.patternId = Math.abs(patternId) % 4;
    }

    /** NCI LA_BIT_FRAME_SDD maps directly to SENS_RES byte 1 (atqa[0]), no reversal. */
    byte bitFrameSdd() {
        return atqa[0];
    }

    /** NCI LA_PLATFORM_CONFIG maps directly to SENS_RES byte 2 (atqa[1]), no reversal. */
    byte platformConfig() {
        return atqa[1];
    }

    /** NCI LA_SEL_INFO maps directly to SAK byte. */
    byte selInfo() {
        return (byte) sak;
    }

    boolean isLegacyTypeA() {
        return (sak & 0x20) == 0;
    }

    String chipLabel() {
        return NativeCore.safeClassify(atqa, sak, uid.length);
    }

    String uidHex() {
        return hex(uid);
    }

    String uidFormatted() {
        return NativeCore.isLoaded() ? NativeCore.formatUidSpaced(uid) : hexSpaced(uid);
    }

    String uidMasked() {
        if (NativeCore.isLoaded()) return NativeCore.formatUidMasked(uid);
        if (uid.length <= 2) return hexSpaced(uid);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < uid.length; i++) {
            if (i > 0) sb.append(' ');
            if (i == 0 || i == uid.length - 1) sb.append(String.format(Locale.ROOT, "%02X", uid[i] & 0xFF));
            else sb.append("••");
        }
        return sb.toString();
    }

    String uidDisplay(boolean masked) {
        return masked ? uidMasked() : uidFormatted();
    }

    String atqaHex() {
        return hex(atqa);
    }

    String sakHex() {
        return String.format(Locale.ROOT, "%02X", sak);
    }

    String summaryLine() {
        return "UID " + uidFormatted() + "  ·  ATQA " + atqaHex() + "  ·  SAK " + sakHex();
    }

    boolean sameHardware(AccessIdentity other) {
        return other != null
                && Arrays.equals(uid, other.uid)
                && Arrays.equals(atqa, other.atqa)
                && sak == other.sak;
    }

    static String hex(byte[] bytes) {
        if (NativeCore.isLoaded()) return NativeCore.hexEncode(bytes);
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(String.format(Locale.ROOT, "%02X", b & 0xFF));
        }
        return sb.toString();
    }

    static String hexSpaced(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 3);
        for (int i = 0; i < bytes.length; i++) {
            if (i > 0) sb.append(' ');
            sb.append(String.format(Locale.ROOT, "%02X", bytes[i] & 0xFF));
        }
        return sb.toString();
    }

    static byte[] parseHex(String s) {
        if (NativeCore.isLoaded()) {
            byte[] res = NativeCore.parseHex(s == null ? "" : s);
            if (res.length == 0 && s != null && !s.trim().isEmpty()) {
                throw new IllegalArgumentException("Invalid hex string");
            }
            return res;
        }
        return parseHexFallback(s);
    }

    static byte[] parseHexFallback(String s) {
        String clean = s == null ? "" : s.replaceAll("[^0-9A-Fa-f]", "");
        if (clean.length() % 2 != 0) throw new IllegalArgumentException("Odd hex length");
        byte[] out = new byte[clean.length() / 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) Integer.parseInt(clean.substring(i * 2, i * 2 + 2), 16);
        }
        return out;
    }

    static int guessIconId(String name) {
        if (name == null) return 7;
        String n = name.toLowerCase(Locale.ROOT);
        if (n.contains("校") || n.contains("学") || n.contains("campus") || n.contains("school")) return 1;
        if (n.contains("车") || n.contains("地铁") || n.contains("公交") || n.contains("transit") || n.contains("bus")) return 2;
        if (n.contains("家") || n.contains("公寓") || n.contains("小区") || n.contains("home")) return 3;
        if (n.contains("司") || n.contains("工") || n.contains("办") || n.contains("work") || n.contains("office")) return 4;
        if (n.contains("停") || n.contains("库") || n.contains("park")) return 5;
        if (n.contains("钥") || n.contains("锁") || n.contains("key")) return 6;
        if (n.contains("门") || n.contains("禁") || n.contains("door")) return 0;
        return 7;
    }
}
