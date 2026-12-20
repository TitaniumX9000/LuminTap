package net.stellafield.lumintap;

import java.util.Arrays;

/**
 * ISO 7816-4 / NFC Forum Type 4 Tag helper delegating to Rust `NativeCore`.
 * Falls back cleanly to identical Java logic only when the native library is absent.
 */
final class Type4 {
    static final String AID = "D2760000850101";
    static final byte[] CC = hex("000F2000FF00FF0406E104010000FF");
    static final byte[] TEXT = hex("0011D1010D5402656E5461704C6162204B3730");

    byte[] payload = TEXT;
    boolean app, read;
    byte[] file;

    static byte[] hex(String s) {
        byte[] b = new byte[s.length() / 2];
        for (int i = 0; i < b.length; i++) {
            b[i] = (byte) Integer.parseInt(s.substring(2 * i, 2 * i + 2), 16);
        }
        return b;
    }

    static byte[] encodeTextFile(String lang, String text) {
        if (NativeCore.isLoaded()) {
            return NativeCore.encodeNdefText(lang, text);
        }
        byte[] l = lang.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        byte[] t = text.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        int pl = 1 + l.length + t.length;
        int rl = 4 + pl;
        byte[] out = new byte[2 + rl];
        out[0] = (byte) ((rl >> 8) & 0xFF);
        out[1] = (byte) (rl & 0xFF);
        out[2] = (byte) 0xD1;
        out[3] = 0x01;
        out[4] = (byte) pl;
        out[5] = 'T';
        out[6] = (byte) l.length;
        System.arraycopy(l, 0, out, 7, l.length);
        System.arraycopy(t, 0, out, 7 + l.length, t.length);
        return out;
    }

    void clear() {
        app = false;
        read = false;
        file = null;
        if (NativeCore.isLoaded()) NativeCore.type4Reset();
    }

    byte[] exchange(byte[] c) {
        if (NativeCore.isLoaded()) {
            return NativeCore.type4Exchange(c == null ? new byte[0] : c);
        }
        if (c == null || c.length < 4) return hex("6700");
        if (c[0] != 0) return hex("6E00");
        int ins = c[1] & 255, p = c[2] & 255, q = c[3] & 255;
        if (ins == 164 && p == 4) {
            clear();
            app = (q == 0 || q == 12) && (c.length == 12 || c.length == 13)
                    && c[4] == 7 && Arrays.equals(Arrays.copyOfRange(c, 5, 12), hex(AID));
            return hex(app ? "9000" : "6A82");
        }
        if (!app) return hex("6985");
        if (ins == 164) {
            file = null;
            if (p != 0 || (q != 12 && q != 0) || c.length < 7 || c[4] != 2 || c[5] != (byte) 225) return hex("6A82");
            file = c[6] == 3 ? CC : c[6] == 4 ? payload : null;
            return hex(file == null ? "6A82" : "9000");
        }
        if (ins == 214) return hex("6986");
        if (ins != 176) return hex("6D00");
        if (file == null) return hex("6986");
        if (c.length != 5) return hex("6700");
        int start = p * 256 + q, n = c[4] & 255;
        if (start >= file.length) return hex("6B00");
        int end = Math.min(file.length, start + (n == 0 ? 256 : n));
        byte[] b = Arrays.copyOfRange(file, start, end + 2);
        b[b.length - 2] = (byte) 144;
        b[b.length - 1] = 0;
        if (file == payload && end == file.length) read = true;
        return b;
    }

    static boolean test() {
        Type4 t = new Type4();
        String[] commands = {"00B0000002", "00A4040007" + AID + "00", "00A4000C02E103", "00B000000F", "00A4000C02E104", "00B0000002", "00B0000211", "00D600000100", "00B0FFFF02"};
        String[] answers = {"6985", "9000", "9000", "000F2000FF00FF0406E104010000FF9000", "9000", "00119000", "D1010D5402656E5461704C6162204B37309000", "6986", "6B00"};
        for (int i = 0; i < commands.length; i++) {
            if (!Arrays.equals(t.exchange(hex(commands[i])), hex(answers[i]))) return false;
        }
        t.clear();
        return true;
    }
}
