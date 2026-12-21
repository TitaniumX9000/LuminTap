package net.stellafield.lumintap;

import static net.stellafield.lumintap.ToolboxProtocols.hex;
import java.util.Arrays;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import javax.crypto.Mac;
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
        // Captured with the 1.6.0 Rust engine on vermeer using fixture data only.
        String trace = card.virtualTap(keys, data, keys[1], 1, 123456L);
        check(trace.contains("730B926EB4152433 9000"));
        check(trace.contains("AUTH S01 53E42991DAF5DB8F"));
        check(trace.contains("12C7CD11DFD60AC9BA 9000"));
        check(trace.endsWith("DECRYPTED: hello-NFC"));
        check(card.virtualTap(keys,data,"wrong",1,42).endsWith("6982 (DENIED)"));
        String raw = "00FFAABB".repeat(16);
        data[15] = "lt:block64:" + raw;
        keys[15] = "中文 key";
        check(card.virtualTap(keys,data,keys[15],15,99).endsWith("DECRYPTED HEX: " + raw));
        check(card.configure(keys,data));
        check(hex(card.exchange(hex("00B0010000"))).equals("6985"));
        check(hex(card.exchange(hex("00A4040008F05441504C414254"))).equals("9000"));
        check(hex(card.exchange(hex("00B0010000"))).equals("6982"));
        byte[] nonce = card.exchange(hex("0084000008"));
        check(nonce.length == 10);
        Mac mac = Mac.getInstance("HmacSHA256");
        byte[] key = MessageDigest.getInstance("SHA-256").digest(
            ("LuminTapDIYToolboxKey-v1:" + keys[1]).getBytes(StandardCharsets.UTF_8));
        mac.init(new SecretKeySpec(key,"HmacSHA256"));
        mac.update(nonce,0,8);
        mac.update((byte)1);
        byte[] verify = hex("0020000108" + hex(Arrays.copyOf(mac.doFinal(),8)));
        check(hex(card.exchange(verify)).equals("9000"));
        check(hex(card.exchange(hex("00B0010000"))).equals("12C7CD11DFD60AC9BA9000"));
        check(hex(card.exchange(verify)).equals("6300"));
        card.reset();
        check(hex(card.exchange(hex("00B0010000"))).equals("6985"));
        check(Type4.Companion.test());
        byte[] text = Type4.Companion.encodeTextFile("zh","中".repeat(80));
        check(text.length == 228 && text[1] == (byte)226);
        AccessIdentity id = new AccessIdentity("a","test",hex("08112233"),hex("0400"),40,"",1L);
        check(id.uidMasked().equals("08 •• •• 33"));
        check(id.chipLabel().equals("Classic 1K · ISO-DEP"));
        check(AccessIdentity.Companion.randomRid(id.getUid()));
        System.out.println("Legacy trace, binary sector, live session, NDEF and identity checks passed");
    }
}
