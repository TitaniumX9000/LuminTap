package net.stellafield.lumintap;

import android.nfc.tech.IsoDep;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** Real-card ISO-DEP helpers. Keys and session state stay in memory only. */
final class ToolboxProtocols {
    private ToolboxProtocols() {}

    static byte[] hex(String text) {
        String clean = text.replaceAll("[\\s:]", "");
        if ((clean.length() & 1) != 0 || !clean.matches("[0-9a-fA-F]*"))
            throw new IllegalArgumentException("Expected even-length hexadecimal bytes");
        byte[] out = new byte[clean.length() / 2];
        for (int i = 0; i < out.length; i++) out[i] = (byte) Integer.parseInt(clean.substring(2*i, 2*i+2), 16);
        return out;
    }

    static String hex(byte[] data) {
        char[] chars = "0123456789ABCDEF".toCharArray();
        StringBuilder out = new StringBuilder(data.length * 2);
        for (byte b : data) { out.append(chars[(b >>> 4) & 15]); out.append(chars[b & 15]); }
        return out.toString();
    }

    static byte[] join(byte[]... pieces) {
        int length = 0;
        for (byte[] piece : pieces) length += piece.length;
        byte[] out = new byte[length];
        int at = 0;
        for (byte[] piece : pieces) { System.arraycopy(piece, 0, out, at, piece.length); at += piece.length; }
        return out;
    }

    static byte[] apdu(int cla, int ins, int p1, int p2, byte[] data) {
        if (data.length > 255) throw new IllegalArgumentException("Short APDU supports at most 255 data bytes");
        return join(new byte[]{(byte)cla, (byte)ins, (byte)p1, (byte)p2, (byte)data.length}, data, new byte[]{0});
    }

    static byte[] send(IsoDep iso, byte[] command, StringBuilder trace) throws IOException {
        byte[] result = iso.transceive(command);
        trace.append("→ ").append(hex(command)).append('\n');
        trace.append("← ").append(hex(result)).append('\n');
        return result;
    }

    static void status(byte[] response, int sw1, int sw2) throws IOException {
        if (response.length < 2 || (response[response.length-2] & 255) != sw1 || (response[response.length-1] & 255) != sw2)
            throw new IOException("Unexpected card status: " + hex(response));
    }

    static byte[] aesCbc(byte[] key, byte[] iv, byte[] data, boolean decrypt) throws Exception {
        if (key.length != 16 || iv.length != 16 || data.length % 16 != 0)
            throw new IllegalArgumentException("AES-128 CBC needs 16-byte key, IV and complete blocks");
        Cipher cipher = Cipher.getInstance("AES/CBC/NoPadding");
        cipher.init(decrypt ? Cipher.DECRYPT_MODE : Cipher.ENCRYPT_MODE,
                new SecretKeySpec(key, "AES"), new IvParameterSpec(iv));
        return cipher.doFinal(data);
    }

    static byte[] cmac(byte[] key, byte[] data) throws Exception {
        if (key.length != 16) throw new IllegalArgumentException("AES-128 key must be 16 bytes");
        Cipher aes = Cipher.getInstance("AES/ECB/NoPadding");
        aes.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"));
        byte[] l = aes.doFinal(new byte[16]);
        byte[] k1 = doubleBlock(l), k2 = doubleBlock(k1);
        int blocks = Math.max(1, (data.length + 15) / 16);
        boolean complete = data.length != 0 && data.length % 16 == 0;
        byte[] last = new byte[16];
        int lastStart = (blocks - 1) * 16;
        System.arraycopy(data, lastStart, last, 0, data.length - lastStart);
        if (!complete) last[data.length - lastStart] = (byte) 0x80;
        xor(last, complete ? k1 : k2);
        byte[] state = new byte[16];
        for (int i = 0; i < blocks - 1; i++) {
            byte[] block = Arrays.copyOfRange(data, i*16, i*16+16);
            xor(block, state);
            state = aes.doFinal(block);
        }
        xor(last, state);
        return aes.doFinal(last);
    }

    private static byte[] doubleBlock(byte[] block) {
        byte[] out = new byte[16];
        for (int i = 0; i < 16; i++) out[i] = (byte) ((block[i] << 1) | (i < 15 ? (block[i+1] & 255) >>> 7 : 0));
        if ((block[0] & 0x80) != 0) out[15] ^= (byte) 0x87;
        return out;
    }

    private static void xor(byte[] left, byte[] right) {
        for (int i = 0; i < left.length; i++) left[i] ^= right[i];
    }

    static byte[] mac8(byte[] full) {
        byte[] out = new byte[8];
        for (int i = 0; i < 8; i++) out[i] = full[2*i+1];
        return out;
    }

    static void requireNtag424(IsoDep iso, StringBuilder trace) throws IOException {
        byte[] first = send(iso, hex("9060000000"), trace);
        status(first, 0x91, 0xAF);
        if (first.length != 9 || first[0] != 4 || first[1] != 4 || first[3] != 0x30
                || first[5] != 0x11 || first[6] != 5)
            throw new IOException("Card is not identified as NTAG 424 DNA");
        byte[] second = send(iso, hex("90AF000000"), trace);
        status(second, 0x91, 0xAF);
        if (second.length != 9 || second[0] != 4 || second[1] != 4 || second[2] != 2)
            throw new IOException("Unexpected NTAG 424 software version");
        status(send(iso, hex("90AF000000"), trace), 0x91, 0);
    }

    static byte[] rotate(byte[] input) {
        byte[] out = Arrays.copyOf(input, input.length);
        System.arraycopy(input, 1, out, 0, input.length-1);
        out[out.length-1] = input[0];
        return out;
    }

    static final class Ev2Session {
        final byte[] encKey, macKey, ti;
        int counter;
        Ev2Session(byte[] encKey, byte[] macKey, byte[] ti) {
            this.encKey = encKey; this.macKey = macKey; this.ti = ti;
        }
    }

    static Ev2Session authenticateEv2First(IsoDep iso, int keyNo, byte[] key, StringBuilder trace) throws Exception {
        if (key.length != 16 || keyNo < 0 || keyNo > 15) throw new IllegalArgumentException("EV2 key is 16 bytes; key number is 0–15");
        byte[] first = send(iso, apdu(0x90, 0x71, 0, 0, new byte[]{(byte)keyNo, 0}), trace);
        status(first, 0x91, 0xAF);
        if (first.length != 18) throw new IOException("Expected encrypted 16-byte RndB");
        byte[] rndB = aesCbc(key, new byte[16], Arrays.copyOf(first, 16), true);
        byte[] rndA = new byte[16]; new SecureRandom().nextBytes(rndA);
        byte[] challenge = join(rndA, rotate(rndB));
        byte[] encrypted = aesCbc(key, new byte[16], challenge, false);
        byte[] second = send(iso, apdu(0x90, 0xAF, 0, 0, encrypted), trace);
        status(second, 0x91, 0x00);
        if (second.length != 34) throw new IOException("Expected encrypted 32-byte EV2 response");
        byte[] plain = aesCbc(key, new byte[16], Arrays.copyOf(second, 32), true);
        if (!MessageDigest.isEqual(rotate(rndA), Arrays.copyOfRange(plain, 4, 20)))
            throw new IOException("EV2 mutual authentication failed: RndA mismatch");
        byte[] ti = Arrays.copyOf(plain, 4);
        return new Ev2Session(cmac(key, sessionVector(rndA, rndB, true)),
                cmac(key, sessionVector(rndA, rndB, false)), ti);
    }

    private static byte[] sessionVector(byte[] a, byte[] b, boolean enc) {
        byte[] sv = new byte[32];
        sv[0] = (byte)(enc ? 0xA5 : 0x5A); sv[1] = (byte)(enc ? 0x5A : 0xA5);
        sv[3] = 1; sv[5] = (byte)0x80;
        System.arraycopy(a, 0, sv, 6, 2);
        for (int i = 0; i < 6; i++) sv[8+i] = (byte)(a[2+i] ^ b[i]);
        System.arraycopy(b, 6, sv, 14, 10);
        System.arraycopy(a, 8, sv, 24, 8);
        return sv;
    }

    static boolean verifySunPlain(byte[] key, byte[] uid, byte[] counter, byte[] macInput, byte[] suppliedMac) throws Exception {
        if (key.length != 16 || uid.length != 7 || counter.length != 3 || suppliedMac.length != 8)
            throw new IllegalArgumentException("SUN requires AES-128 key, 7-byte UID, 3-byte counter, 8-byte CMAC");
        byte[] sv2 = join(new byte[]{0x3c, (byte)0xc3, 0, 1, 0, (byte)0x80}, uid, counter);
        byte[] sessionKey = cmac(key, sv2);
        return MessageDigest.isEqual(mac8(cmac(sessionKey, macInput)), suppliedMac);
    }

    private static byte[] le3(int value) {
        return new byte[]{(byte)value, (byte)(value >>> 8), (byte)(value >>> 16)};
    }

    private static byte[] counterBytes(int value) {
        return new byte[]{(byte)value, (byte)(value >>> 8)};
    }

    static byte[] securePayload(Ev2Session session, int ins, byte[] header,
            byte[] plainData) throws Exception {
        byte[] encrypted = new byte[0];
        if (plainData != null) {
            byte[] ivInput = new byte[16];
            ivInput[0] = (byte)0xA5; ivInput[1] = 0x5A;
            System.arraycopy(session.ti, 0, ivInput, 2, 4);
            System.arraycopy(counterBytes(session.counter), 0, ivInput, 6, 2);
            byte[] iv = aesCbc(session.encKey, new byte[16], ivInput, false);
            int padded = ((plainData.length + 16) / 16) * 16;
            byte[] data = Arrays.copyOf(plainData, padded);
            data[plainData.length] = (byte)0x80;
            encrypted = aesCbc(session.encKey, iv, data, false);
        }
        byte[] macInput = join(new byte[]{(byte)ins}, counterBytes(session.counter),
                session.ti, header, encrypted);
        return join(header, encrypted, mac8(cmac(session.macKey, macInput)));
    }

    static byte[] secureCommand(IsoDep iso, Ev2Session session, int ins, byte[] header,
            byte[] plainData, StringBuilder trace) throws Exception {
        byte[] payload = securePayload(session, ins, header, plainData);
        byte[] response = send(iso, apdu(0x90, ins, 0, 0, payload), trace);
        status(response, 0x91, 0x00);
        if (response.length < 10) throw new IOException("Missing secure response CMAC");
        int next = session.counter + 1;
        byte[] responseData = Arrays.copyOf(response, response.length - 10);
        byte[] expected = mac8(cmac(session.macKey,
                join(new byte[]{0}, counterBytes(next), session.ti, responseData)));
        byte[] actual = Arrays.copyOfRange(response, response.length - 10, response.length - 2);
        if (!MessageDigest.isEqual(expected, actual)) throw new IOException("Card response CMAC failed");
        session.counter = next;
        return responseData;
    }

    static void writeNdef(IsoDep iso, Ev2Session session, byte[] ndefFile, StringBuilder trace) throws Exception {
        if (ndefFile.length > 256) throw new IllegalArgumentException("NTAG 424 DNA NDEF file exceeds 256 bytes");
        secureCommand(iso, session, 0x8D, join(new byte[]{2}, le3(0), le3(2)),
                new byte[2], trace);
        for (int offset = 2; offset < ndefFile.length; offset += 32) {
            byte[] chunk = Arrays.copyOfRange(ndefFile, offset, Math.min(offset + 32, ndefFile.length));
            byte[] header = join(new byte[]{2}, le3(offset), le3(chunk.length));
            secureCommand(iso, session, 0x8D, header, chunk, trace);
        }
        secureCommand(iso, session, 0x8D, join(new byte[]{2}, le3(0), le3(2)),
                Arrays.copyOf(ndefFile, 2), trace);
    }

    static void enablePlainSun(IsoDep iso, Ev2Session session, int uidOffset,
            int counterOffset, int macInputOffset, int macOffset, int fileReadKeyNo,
            StringBuilder trace) throws Exception {
        if (fileReadKeyNo < 0 || fileReadKeyNo > 4) throw new IllegalArgumentException("SDM file read key number is 0–4");
        byte[] settings = join(
                new byte[]{0x40, 0, (byte)0xE0, (byte)0xC1, (byte)0xFF, (byte)(0xE0 | fileReadKeyNo)},
                le3(uidOffset), le3(counterOffset), le3(macInputOffset), le3(macOffset));
        secureCommand(iso, session, 0x5F, new byte[]{2}, settings, trace);
    }
}
