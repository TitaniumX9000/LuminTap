package net.stellafield.lumintap;

import android.app.Activity;
import android.nfc.NdefMessage;
import android.nfc.NdefRecord;
import android.nfc.NfcAdapter;
import android.nfc.Tag;
import android.nfc.tech.IsoDep;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** ISO-DEP reader for physical CPU cards, NTAG 424 DNA and DESFire EV2/EV3. */
public class ReaderToolboxActivity extends Activity {
    private static final byte[] NDEF_AID = ToolboxProtocols.hex("D2760000850101");
    private NfcAdapter nfc;
    private Spinner mode, isoAlgorithm;
    private EditText aid, script, key, keyNo, sunUrl, macOffset;
    private TextView log;
    private volatile boolean armed;
    private volatile boolean busy;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        nfc = NfcAdapter.getDefaultAdapter(this);
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int gap = Theme.dp(this, 20);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            root.setPadding(gap, gap + insets.getSystemWindowInsetTop(), gap, gap + insets.getSystemWindowInsetBottom());
            return insets;
        });
        scroll.addView(root);
        Theme t = Theme.of(this);
        Theme.applyEdgeToEdge(this, t);
        scroll.setBackgroundColor(t.bg);
        root.addView(Theme.text(this, getString(R.string.reader_title), 24, t.onSurface, true));
        mode = Theme.dropdown(this, new String[]{"ISO 7816-4 · APDU", "NTAG 424 DNA · SUN verify",
                "NTAG 424 DNA · SUN write", "DESFire EV2/EV3 · AES"});
        isoAlgorithm = Theme.dropdown(this, new String[]{"AES-CMAC-8", "HMAC-SHA256-8", "Raw APDU"});
        root.addView(mode, spacing());
        root.addView(isoAlgorithm, spacing());
        aid = field(root, "AID · Hex", "");
        script = field(root, "ISO APDU lines; {CHALLENGE} and {MAC} supported", "0084000008\n0082000008{MAC}");
        key = field(root, "AES-128 key hex (or HMAC key hex for ISO)", "");
        key.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        keyNo = field(root, "Key number", "0");
        sunUrl = field(root, "SUN URL base for writing", "https://example.com/scan");
        macOffset = field(root, "SUN CMAC input offset in NDEF file (verify; blank = MAC offset)", "");
        mode.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onNothingSelected(android.widget.AdapterView<?> p) {}
            @Override public void onItemSelected(android.widget.AdapterView<?> p, View v, int i, long id) {
                isoAlgorithm.setVisibility(i == 0 ? View.VISIBLE : View.GONE);
                visible(aid, i == 0 || i == 3);
                visible(script, i == 0);
                visible(keyNo, i == 2 || i == 3);
                visible(sunUrl, i == 2);
                visible(macOffset, i == 1);
            }
        });
        root.addView(Theme.pillButton(this, getString(R.string.reader_start), R.drawable.ic_nfc,
                t.primary, t.onPrimary, 0x33FFFFFF, this::arm), spacing());
        root.addView(Theme.pillButton(this, getString(R.string.reader_stop), R.drawable.ic_stop,
                t.surfaceHigh, t.onSurface, 0x22000000, this::disarm), spacing());
        log = Theme.text(this, "", 13, t.onSurfaceVar, false);
        log.setTextIsSelectable(true);
        log.setTypeface(Theme.mono());
        root.addView(log);
        setContentView(scroll);
    }

    private EditText field(LinearLayout root, String label, String value) {
        Theme t = Theme.of(this);
        TextView text = Theme.text(this, label, 12, t.primary, true);
        root.addView(text);
        EditText input = new EditText(this);
        input.setTag(text);
        input.setText(value);
        input.setTypeface(Theme.mono());
        input.setTextSize(14);
        input.setTextColor(t.onSurface);
        input.setBackground(Theme.rounded(this, t.surface, 16));
        int pad = Theme.dp(this, 14);
        input.setPadding(pad, pad, pad, pad);
        root.addView(input, spacing());
        return input;
    }

    private void visible(EditText field, boolean show) {
        field.setVisibility(show ? View.VISIBLE : View.GONE);
        ((View) field.getTag()).setVisibility(field.getVisibility());
    }

    private LinearLayout.LayoutParams spacing() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, Theme.dp(this, 6), 0, Theme.dp(this, 14));
        return lp;
    }

    private void arm() {
        if (nfc == null || !nfc.isEnabled()) { log.setText("NFC is unavailable or disabled"); return; }
        if (armed || busy) return;
        final int selected = mode.getSelectedItemPosition();
        final int algorithm = isoAlgorithm.getSelectedItemPosition();
        final String aidText = aid.getText().toString(), scriptText = script.getText().toString();
        final String keyText = key.getText().toString(), keyNumber = keyNo.getText().toString();
        final String urlText = sunUrl.getText().toString(), inputOffset = macOffset.getText().toString();
        armed = true;
        log.setText("Waiting for an ISO-DEP card…");
        nfc.enableReaderMode(this, tag -> onTag(tag, selected, algorithm, aidText, scriptText, keyText, keyNumber, urlText, inputOffset), NfcAdapter.FLAG_READER_NFC_A | NfcAdapter.FLAG_READER_NFC_B
                | NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK, null);
    }

    private void disarm() {
        armed = false;
        if (nfc != null) try { nfc.disableReaderMode(this); } catch (Exception ignored) {}
        if (log != null) log.append("\nReader stopped");
    }

    @Override protected void onPause() { disarm(); super.onPause(); }

    private synchronized void onTag(Tag tag, int selected, int algorithm, String aidText, String scriptText, String keyText, String keyNumber, String urlText, String inputOffset) {
        if (!armed || busy) return;
        busy = true;
        StringBuilder trace = new StringBuilder();
        IsoDep iso = IsoDep.get(tag);
        if (iso == null) {
            runOnUiThread(() -> log.setText("This tag does not support ISO-DEP"));
            busy = false; return;
        }
        try {
            iso.connect(); iso.setTimeout(5000);
            trace.append("UID: ").append(ToolboxProtocols.hex(tag.getId())).append('\n');
            switch (selected) {
                case 0: runIso(iso, aidText, scriptText, keyText, algorithm, trace); break;
                case 1: verifySun(iso, keyText, inputOffset, trace); break;
                case 2: writeSun(iso, keyText, keyNumber, urlText, trace); break;
                case 3: authenticateDesfire(iso, aidText, keyText, keyNumber, trace); break;
                default: throw new IllegalArgumentException("Unknown protocol");
            }
        } catch (Exception ex) {
            trace.append("ERROR: ").append(ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage());
        } finally {
            try { iso.close(); } catch (Exception ignored) {}
            armed = false; busy = false;
            runOnUiThread(() -> { nfc.disableReaderMode(this); log.setText(trace.toString()); });
        }
    }

    private void runIso(IsoDep iso, String aidText, String scriptText, String keyText,
            int algorithm, StringBuilder trace) throws Exception {
        if (!aidText.trim().isEmpty()) {
            byte[] selectedAid = ToolboxProtocols.hex(aidText);
            if (selectedAid.length < 5 || selectedAid.length > 16) throw new IllegalArgumentException("AID must be 5–16 bytes");
            ToolboxProtocols.status(ToolboxProtocols.send(iso,
                    ToolboxProtocols.apdu(0, 0xA4, 4, 0, selectedAid), trace), 0x90, 0);
        }
        byte[] challenge = null;
        for (String line : scriptText.split("\\R")) {
            line = line.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            if (line.contains("{CHALLENGE}")) {
                if (challenge == null) throw new IllegalArgumentException("Challenge unavailable before GET CHALLENGE");
                line = line.replace("{CHALLENGE}", ToolboxProtocols.hex(challenge));
            }
            if (line.contains("{MAC}")) {
                if (challenge == null) throw new IllegalArgumentException("Challenge unavailable before MAC");
                byte[] suppliedKey = ToolboxProtocols.hex(keyText);
                byte[] mac;
                if (algorithm == 0) mac = ToolboxProtocols.mac8(ToolboxProtocols.cmac(suppliedKey, challenge));
                else if (algorithm == 1) {
                    Mac hmac = Mac.getInstance("HmacSHA256");
                    hmac.init(new SecretKeySpec(suppliedKey, "HmacSHA256"));
                    mac = Arrays.copyOf(hmac.doFinal(challenge), 8);
                } else throw new IllegalArgumentException("Raw APDU mode does not generate {MAC}");
                line = line.replace("{MAC}", ToolboxProtocols.hex(mac));
            }
            byte[] command = ToolboxProtocols.hex(line);
            byte[] response = ToolboxProtocols.send(iso, command, trace);
            if (command.length >= 2 && (command[1] & 255) == 0x84) {
                ToolboxProtocols.status(response, 0x90, 0);
                challenge = Arrays.copyOf(response, response.length - 2);
            }
        }
    }

    private void authenticateDesfire(IsoDep iso, String aidText, String keyText, String keyNumber, StringBuilder trace) throws Exception {
        byte[] selectedAid = ToolboxProtocols.hex(aidText);
        if (selectedAid.length != 0) {
            if (selectedAid.length != 3) throw new IllegalArgumentException("DESFire native AID must be 3 bytes (little-endian)");
            ToolboxProtocols.status(ToolboxProtocols.send(iso,
                    ToolboxProtocols.apdu(0x90, 0x5A, 0, 0, selectedAid), trace), 0x91, 0);
        }
        ToolboxProtocols.Ev2Session session = ToolboxProtocols.authenticateEv2First(iso,
                Integer.parseInt(keyNumber.trim()), ToolboxProtocols.hex(keyText), trace);
        trace.append("EV2 mutual authentication OK; TI=").append(ToolboxProtocols.hex(session.ti)).append('\n');
    }

    private static byte[] readNdefFile(IsoDep iso, StringBuilder trace) throws Exception {
        ToolboxProtocols.status(ToolboxProtocols.send(iso,
                ToolboxProtocols.apdu(0, 0xA4, 4, 0, NDEF_AID), trace), 0x90, 0);
        ToolboxProtocols.status(ToolboxProtocols.send(iso,
                ToolboxProtocols.apdu(0, 0xA4, 0, 0x0C, ToolboxProtocols.hex("E104")), trace), 0x90, 0);
        byte[] first = ToolboxProtocols.send(iso, ToolboxProtocols.hex("00B0000002"), trace);
        ToolboxProtocols.status(first, 0x90, 0);
        int length = ((first[0] & 255) << 8) | (first[1] & 255);
        if (length < 1 || length > 254) throw new IllegalArgumentException("Invalid NTAG NDEF length: " + length);
        byte[] result = new byte[length+2]; result[0] = first[0]; result[1] = first[1];
        int offset = 2;
        while (offset < result.length) {
            int take = Math.min(128, result.length - offset);
            byte[] response = ToolboxProtocols.send(iso,
                    new byte[]{0, (byte)0xB0, (byte)(offset >>> 8), (byte)offset, (byte)take}, trace);
            ToolboxProtocols.status(response, 0x90, 0);
            if (response.length != take+2) throw new IllegalArgumentException("Short NDEF read");
            System.arraycopy(response, 0, result, offset, take); offset += take;
        }
        return result;
    }

    private void verifySun(IsoDep iso, String keyText, String inputOffset, StringBuilder trace) throws Exception {
        byte[] file = readNdefFile(iso, trace);
        NdefMessage message = new NdefMessage(Arrays.copyOfRange(file, 2, file.length));
        NdefRecord[] records = message.getRecords();
        if (records.length == 0 || records[0].toUri() == null) throw new IllegalArgumentException("NDEF has no URI record");
        String url = records[0].toUri().toString();
        trace.append("SUN URL: ").append(url).append('\n');
        String uid = query(url, "uid"), counter = query(url, "ctr"), mac = query(url, "cmac");
        byte[] uidBytes = ToolboxProtocols.hex(uid), counterBytes = ToolboxProtocols.hex(counter), macBytes = ToolboxProtocols.hex(mac);
        if (counterBytes.length != 3) throw new IllegalArgumentException("SUN counter must be 3 bytes");
        byte[] leCounter = new byte[]{counterBytes[2], counterBytes[1], counterBytes[0]};
        int macAt = indexOf(file, mac.getBytes(StandardCharsets.US_ASCII));
        if (macAt < 0) throw new IllegalArgumentException("CMAC not found in NDEF file");
        int start = inputOffset.trim().isEmpty() ? macAt : Integer.parseInt(inputOffset.trim());
        if (start < 0 || start > macAt) throw new IllegalArgumentException("Invalid CMAC input offset");
        boolean valid = ToolboxProtocols.verifySunPlain(ToolboxProtocols.hex(keyText), uidBytes,
                leCounter, Arrays.copyOfRange(file, start, macAt), macBytes);
        trace.append(valid ? "SUN CMAC VALID" : "SUN CMAC INVALID").append('\n');
    }

    private static String query(String url, String key) {
        for (String part : url.substring(url.indexOf('?') + 1).split("&")) {
            String prefix = key + "=";
            if (part.startsWith(prefix)) return part.substring(prefix.length());
        }
        throw new IllegalArgumentException("SUN URL lacks " + key + " parameter");
    }

    private static int indexOf(byte[] haystack, byte[] needle) {
        outer: for (int i = 0; i <= haystack.length - needle.length; i++) {
            for (int j = 0; j < needle.length; j++) if (haystack[i+j] != needle[j]) continue outer;
            return i;
        }
        return -1;
    }

    private void writeSun(IsoDep iso, String keyText, String keyNumber, String urlText, StringBuilder trace) throws Exception {
        if (!urlText.startsWith("https://")) throw new IllegalArgumentException("SUN URL must start with https://");
        byte[] keyBytes = ToolboxProtocols.hex(keyText);
        int authKey = Integer.parseInt(keyNumber.trim());
        if (authKey < 0 || authKey > 4) throw new IllegalArgumentException("NTAG key number must be 0–4");
        String sep = urlText.contains("?") ? "&" : "?";
        String url = urlText + sep + "uid=11111111111111&ctr=222222&cmac=3333333333333333";
        byte[] ndef = new NdefMessage(new NdefRecord[]{NdefRecord.createUri(url)}).toByteArray();
        byte[] file = ToolboxProtocols.join(new byte[]{(byte)(ndef.length >>> 8), (byte)ndef.length}, ndef);
        int uidAt = indexOf(file, "11111111111111".getBytes(StandardCharsets.US_ASCII));
        int ctrAt = indexOf(file, "222222".getBytes(StandardCharsets.US_ASCII));
        int macAt = indexOf(file, "3333333333333333".getBytes(StandardCharsets.US_ASCII));
        if (file.length > 256 || uidAt < 0 || ctrAt < 0 || macAt < 0)
            throw new IllegalArgumentException("SUN NDEF template exceeds tag capacity or lacks mirrors");
        ToolboxProtocols.status(ToolboxProtocols.send(iso,
                ToolboxProtocols.apdu(0, 0xA4, 4, 0, NDEF_AID), trace), 0x90, 0);
        ToolboxProtocols.requireNtag424(iso, trace);
        ToolboxProtocols.Ev2Session session = ToolboxProtocols.authenticateEv2First(iso, authKey, keyBytes, trace);
        ToolboxProtocols.writeNdef(iso, session, file, trace);
        ToolboxProtocols.enablePlainSun(iso, session, uidAt, ctrAt, macAt, macAt, authKey, trace);
        trace.append("SUN NDEF and SDM configuration written. Re-tap in verify mode with the same key.\n");
    }
}
