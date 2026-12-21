package net.stellafield.lumintap;

import static net.stellafield.lumintap.ToolboxProtocols.hex;
import java.util.Arrays;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import javax.crypto.Mac;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

public final class CoreParityTest {
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    public static void main(String[] args) throws Exception {
        DiyProtocol card = DiyProtocol.INSTANCE;
        String[] keys = new String[16], data = new String[16];
        Arrays.fill(keys, "example-key");
        Arrays.fill(data, "hello-NFC");
        String trace = card.virtualTap(keys, data, keys[1], 1);
        check(trace.endsWith("DECRYPTED: hello-NFC"));
        check(card.virtualTap(keys,data,"wrong",1).endsWith("6982 (DENIED)"));
        String raw = "00FFAABB".repeat(16);
        data[15] = "lt:block64:" + raw;
        keys[15] = "中文 key";
        check(card.virtualTap(keys,data,keys[15],15).endsWith("DECRYPTED HEX: " + raw));
        check(card.configure(keys,data));
        check(hex(card.exchange(hex("00B0010000"))).equals("6985"));
        check(hex(card.exchange(hex("00A4040008F05441504C414254"))).equals("9000"));
        check(hex(card.exchange(hex("00B0010000"))).equals("6982"));
        check(hex(card.exchange(hex("00CA000000"))).equals("020000259000"));
        check(hex(card.exchange(hex("0084000008"))).equals("6700"));
        byte[] nonce = card.exchange(hex("0084000010"));
        check(nonce.length == 18);
        byte[] aad = hex("0201" + hex(Arrays.copyOf(nonce,16)));
        Mac mac = Mac.getInstance("HmacSHA256");
        byte[] key = MessageDigest.getInstance("SHA-256").digest(
            ("LuminTapDIYToolbox-v2:auth:" + keys[1]).getBytes(StandardCharsets.UTF_8));
        mac.init(new SecretKeySpec(key,"HmacSHA256"));
        byte[] verify = hex("0020000110" + hex(Arrays.copyOf(mac.doFinal(aad),16)));
        check(hex(card.exchange(verify)).equals("9000"));
        check(hex(card.exchange(hex("00B0020000"))).equals("6982"));
        byte[] frame = card.exchange(hex("00B0010000"));
        check(frame.length==39 && hex(frame).endsWith("9000"));
        check(!Arrays.equals(frame,card.exchange(hex("00B0010000"))));
        Cipher aes = Cipher.getInstance("AES/GCM/NoPadding");
        byte[] enc = MessageDigest.getInstance("SHA-256").digest(
            ("LuminTapDIYToolbox-v2:enc:" + keys[1]).getBytes(StandardCharsets.UTF_8));
        aes.init(Cipher.DECRYPT_MODE,new SecretKeySpec(enc,"AES"),new GCMParameterSpec(128,frame,0,12));
        aes.updateAAD(aad);
        check(Arrays.equals(aes.doFinal(frame,12,frame.length-14),data[1].getBytes(StandardCharsets.UTF_8)));
        check(hex(card.exchange(verify)).equals("6300"));
        check(hex(card.exchange(hex("00B0010000"))).equals("6982"));
        card.reset();
        check(hex(card.exchange(hex("00B0010000"))).equals("6985"));
        check(Type4.Companion.test());
        byte[] text = Type4.Companion.encodeTextFile("zh","中".repeat(80));
        check(text.length == 228 && text[1] == (byte)226);
        AccessIdentity id = new AccessIdentity("a","test",hex("08112233"),hex("0400"),40,"",1L);
        check(id.uidMasked().equals("08 •• •• 33"));
        check(id.chipLabel().equals("Classic 1K · ISO-DEP"));
        check(AccessIdentity.Companion.randomRid(id.getUid()));
        System.out.println("AES-GCM v2 interop, binary sector, live session, NDEF and identity checks passed");
    }
}
