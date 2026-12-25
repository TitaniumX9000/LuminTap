package net.stellafield.lumintap;

import static net.stellafield.lumintap.ToolboxProtocols.hex;
import java.util.Arrays;

public final class ApduLabTest {
    private static final String AID = ApduLab.SAMPLE_AID;
    private static final String SELECT = "00A4040007" + AID;
    private static final String KEY = "000102030405060708090A0B0C0D0E0F";
    private static void expect(ApduLab.Session s, String command, String expected) {
        String actual = hex(s.reply(hex(command)));
        if (!actual.equals(expected)) throw new AssertionError(actual + " != " + expected);
    }
    private static void invalid(Runnable call) {
        try { call.run(); throw new AssertionError(); }
        catch (IllegalArgumentException expected) {}
    }
    private static void multiAid() {
        AidRouter router = new AidRouter();
        java.util.List<ApduLab.Responder> routes = Arrays.asList(
            new ApduLab.Session("F001020304", "019000", ApduLab.SAMPLE_RULE, ApduLab.RAW, ""),
            new ApduLab.Session("F001020305", "029000", ApduLab.SAMPLE_RULE, ApduLab.RAW, ""));
        String[][] vectors = {
            { ApduLab.READ, "6A82" },
            { "00A4040005F001020304", "019000" },
            { "00A4040005F00102030500", "029000" },
            { "00A4040005F001020306", "6A82" },
            { ApduLab.READ, "6A82" },
            { "00A4040005F001020304", "019000" },
            { "00A4040010FF", "6A82" },
            { ApduLab.READ, "6A82" }
        };
        for (String[] v : vectors)
            if (!hex(router.reply(routes, hex(v[0]))).equals(v[1])) throw new AssertionError(v[0]);
        router.reply(routes, hex(vectors[1][0]));
        router.reset();
        if (!hex(router.reply(routes, hex(ApduLab.READ))).equals("6A82"))
            throw new AssertionError("Selection survived field loss");
    }

    public static void main(String[] args) throws Exception {
        multiAid();
        ApduLab.Session replay = new ApduLab.Session(AID,"9000",ApduLab.SAMPLE_RULE,ApduLab.RAW,"");
        ApduTrace captured = new ApduTrace();
        captured.add("→ " + SELECT + "\n← 9000\n→ " + ApduLab.READ + "\n← 4C756D696E5461709000");
        if (!ApduTrace.replay(captured.text(),replay).startsWith("✓ 2/2")) throw new AssertionError("Replay");
        if (!ApduTrace.replay("→ " + SELECT + "\n← 6A82",replay).contains("≠ #1")) throw new AssertionError("Mismatch");
        invalid(() -> ApduTrace.replay("→ " + SELECT,replay));
        invalid(() -> ApduTrace.replay("← 9000",replay));
        Studio studio = Studio.INSTANCE;
        if (!studio.tlv(hex("6F058403414243")).contains("84 [3] 414243")) throw new AssertionError();
        invalid(() -> studio.tlv(hex("6F028402")));
        invalid(() -> studio.tlv(hex("6F82010000")));
        String safe = studio.sanitized("UID: SECRET\n→ 80CA000003414243\n← 4445469000\nSUN URL: SECRET");
        if (safe.contains("SECRET") || safe.contains("414243") || safe.contains("444546") || !safe.contains("SW1")) throw new AssertionError(safe);
        String url = "https://example.com/测试";
        int[] qr = QrCodec.INSTANCE.render(url);
        if (!url.equals(QrCodec.INSTANCE.read(qr, QrCodec.SIZE, QrCodec.SIZE))) throw new AssertionError("QR");
        invalid(() -> studio.wifi("", "password"));
        if (!hex(studio.wifi("Studio", "passphrase")).startsWith("100E")) throw new AssertionError("WSC");
        StringBuilder checks = new StringBuilder();
        ApduLab.run(c -> hex("AABB9000"), "", "80CA000000 => SW=9000\n80CA000000 => AABB9000", "", ApduLab.RAW, checks);
        if (!checks.toString().contains("ASSERT PASS · step 2") || !checks.toString().contains("RTT")) throw new AssertionError(checks);
        try {
            ApduLab.run(c -> hex("6A82"), "", "80CA000000 => SW=9000", "", ApduLab.RAW, checks);
            throw new AssertionError("false pass");
        } catch (Exception expected) { if (!(expected instanceof java.io.IOException)) throw expected; }
        ApduLab.Session peer = PeerProtocol.INSTANCE.card();
        if (!PeerProtocol.INSTANCE.verify(peer::reply))
            throw new AssertionError("Peer SELECT + READ");
        if (PeerProtocol.INSTANCE.verify(c -> hex("9000")) ||
                PeerProtocol.INSTANCE.verify(c -> hex("6A82")))
            throw new AssertionError("Peer accepted wrong payload or missing route");
        peer.reset();
        expect(peer, ApduLab.READ, "6999");
        ApduLab.Session open = new ApduLab.Session(AID, "6F009000",
                "# note\n80 CA 00 00 00 => 41429000\n00B0000002 => 01029000", 2, "");
        expect(open, ApduLab.READ, "6999");
        expect(open, SELECT, "6F009000");
        expect(open, ApduLab.READ, "41429000");
        expect(open, "00B0000002", "01029000");
        expect(open, "00B0000003", "6D00");
        expect(open, "00A4040005F001020304", "6A82");
        expect(open, ApduLab.READ, "6999");
        for (String id : new String[]{"F001020304", "F00102030405060708090A0B0C0D0E0F"}) {
            ApduLab.Session edge = new ApduLab.Session(id, "9000", "", 2, "");
            ApduLab.run(edge::reply, id, "", "", 2, new StringBuilder());
            expect(edge, ApduLab.READ, "6D00");
        }
        for (String ok : new String[]{"00840000", "0084000008", "00DA000001FF", "00DA000001FF00",
                "00B00000000100", "00DA0000000001FF", "00DA0000000001FF0000"})
            ApduLab.command(ok);
        for (String bad : new String[]{"00", "not hex", "00DA000002FF", "008400000000", "0084000000000001"})
            invalid(() -> ApduLab.command(bad));
        invalid(() -> ApduLab.aid("01020304"));
        invalid(() -> new ApduLab.Session(AID, "90", "", 2, ""));
        invalid(() -> new ApduLab.Session(AID, "9000", ApduLab.SAMPLE_RULE + "\n" + ApduLab.SAMPLE_RULE, 2, ""));
        invalid(() -> new ApduLab.Session(AID, "9000", "00A4040000 => 9000", 2, ""));
        for (int algorithm : new int[]{0, 1}) {
            ApduLab.Session s = new ApduLab.Session(AID, "9000", ApduLab.SAMPLE_RULE, algorithm, KEY);
            expect(s, SELECT + "00", "9000");
            expect(s, ApduLab.READ, "6982");
            expect(s, ApduLab.AUTH + "0000000000000000", "6985");
            expect(s, "0084000008", "6C10");
            byte[] r = s.reply(hex(ApduLab.CHALLENGE));
            if (r.length != 18) throw new AssertionError();
            byte[] proof = ApduLab.mac(algorithm, hex(KEY), Arrays.copyOf(r, 16));
            String correct = ApduLab.AUTH + hex(proof);
            proof[0] ^= 1;
            expect(s, ApduLab.AUTH + hex(proof), "6982");
            expect(s, correct, "6985");
            StringBuilder log = new StringBuilder();
            ApduLab.run(s::reply, AID, ApduLab.SAMPLE_AUTH, KEY, algorithm, log);
            if (!log.toString().contains("4C756D696E5461709000")) throw new AssertionError(log);
            expect(s, SELECT, "9000");
            expect(s, ApduLab.READ, "6982");
            s.reset();
            expect(s, ApduLab.READ, "6999");
        }
        ApduLab.Session flow = new ApduLab.Session(AID, "9000",
                "start -> ready | 80CA000000 => 019000\nready -> start | 80CA000000 => 029000", 2, "");
        expect(flow, SELECT, "9000");
        expect(flow, ApduLab.READ, "019000");
        expect(flow, ApduLab.READ, "029000");
        expect(flow, ApduLab.READ, "019000");
        expect(flow, SELECT, "9000");
        expect(flow, ApduLab.READ, "019000");
        ApduLab.Session locked = new ApduLab.Session(AID, "9000",
                "?start -> ready | 80CA000000 => 019000\nready | 80CA000000 => 029000", 1, KEY);
        expect(locked, SELECT, "9000");
        expect(locked, ApduLab.READ, "019000");
        expect(locked, ApduLab.READ, "6982");
        ApduLab.run(locked::reply, "", ApduLab.SAMPLE_AUTH, KEY, 1, new StringBuilder());
        expect(locked, ApduLab.READ, "029000");
        locked.reset();
        expect(locked, SELECT, "9000");
        expect(locked, ApduLab.READ, "019000");
        expect(locked, ApduLab.READ, "6982");
        ApduLab.Session fallback = new ApduLab.Session(AID, "9000",
                "80CA000000 => 009000\nstart -> next | 80CA000000 => 019000", 2, "");
        expect(fallback, SELECT, "9000");
        expect(fallback, ApduLab.READ, "019000");
        expect(fallback, ApduLab.READ, "009000");
        invalid(() -> new ApduLab.Session(AID, "9000", "start -> | 80CA000000 => 9000", 2, ""));
        ApduTrace trace = new ApduTrace();
        trace.add("→ 00A4040007F04C554D494E0100\n← 6A82");
        for (String part : new String[]{"CLA 00", "INS A4", "P1 04", "P2 00", "Lc 7", "Le 256", "SW1 6A", "SW2 82"})
            if (!trace.text().contains(part)) throw new AssertionError(trace.text());
        if (!ApduTrace.header(hex("00B00000000000")).contains("Le 65536")) throw new AssertionError();
        trace.clear();
        if (!trace.empty()) throw new AssertionError();
        byte[] payload = new byte[4096];
        payload[0] = 15;
        payload[1] = (byte)254;
        payload[4095] = 42;
        Type4 ndef = new Type4(payload);
        String[] inputs = {"00A4040007D276000085010100", "00A4000C02E103", "00B000000F", "00A4000C02E104",
                "00B0000002", "00B00FFF01", "00D600000101"};
        String[] outputs = {"9000","9000","000F2000FF00FF0406E104100000FF9000","9000","0FFE9000","2A9000","6986"};
        for (int i = 0; i < inputs.length; i++) {
            if (!hex(ndef.exchange(hex(inputs[i]))).equals(outputs[i])) throw new AssertionError(inputs[i]);
        }
        ndef.clear();
        if (!hex(ndef.exchange(hex("00B0000002"))).equals("6985")) throw new AssertionError();
        System.out.println("APDU, trace, state transitions and Type 4 tests passed");
    }
}
