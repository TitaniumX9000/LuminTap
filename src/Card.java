package net.stellafield.lumintap;

import android.nfc.cardemulation.HostApduService;
import android.os.Bundle;
import java.util.Arrays;

/**
 * HCE service multiplexing:
 * 1. NFC Forum Type 4 NDEF test (`D2760000850101`)
 * 2. Cipher Card Toy Sandbox (`F05441504C414254` — "TAPLABT")
 *
 * Both execute directly inside Rust `NativeCore`.
 */
public class Card extends HostApduService {
    static final String TOY_AID = "F05441504C414254";
    private static final byte[] TOY_AID_BYTES = Type4.hex(TOY_AID);

    static byte[] payload = Type4.TEXT;
    static volatile boolean active;
    static volatile boolean toyActive;
    static int reads, commands;
    private boolean routingToToy = false;
    final Type4 t = new Type4();

    static void setCustomPayload(byte[] data) {
        if (data != null && data.length > 0) {
            payload = data;
            if (NativeCore.isLoaded()) NativeCore.type4SetPayload(data);
        }
    }

    @Override
    public byte[] processCommandApdu(byte[] c, Bundle b) {
        if (c != null && c.length >= 13 && c[0] == 0x00 && c[1] == (byte) 0xA4 && c[2] == 0x04 && c[4] == 8) {
            byte[] aid = Arrays.copyOfRange(c, 5, 13);
            routingToToy = Arrays.equals(aid, TOY_AID_BYTES);
        }

        if (toyActive && routingToToy && NativeCore.isLoaded()) {
            commands++;
            return NativeCore.toyExchange(c == null ? new byte[0] : c, System.currentTimeMillis());
        }

        if (!active) {
            t.clear();
            return Type4.hex("6A82");
        }
        t.payload = payload;
        commands++;
        if (NativeCore.isLoaded()) {
            byte[] resp = NativeCore.type4Exchange(c == null ? new byte[0] : c);
            long stats = NativeCore.type4Stats();
            reads = (int) (stats & 0xFFFFFFFFL);
            return resp;
        }
        boolean before = t.read;
        byte[] result = t.exchange(c);
        if (t.read && !before) reads++;
        return result;
    }

    @Override
    public void onDeactivated(int reason) {
        routingToToy = false;
        t.clear();
        if (NativeCore.isLoaded()) NativeCore.toyReset();
    }
}
