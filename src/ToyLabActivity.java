package net.stellafield.lumintap;

import android.app.Activity;
import android.content.ComponentName;
import android.nfc.NfcAdapter;
import android.nfc.cardemulation.CardEmulation;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.util.Collections;

/**
 * Educational Encrypted Smartcard Sandbox ("Cipher Card Lab") powered by Rust.
 *
 * Uses pure-Rust SHA-256, HMAC-SHA256 challenge-response authentication, and
 * SHA-256-CTR stream encryption. Supports both in-app Virtual Tap APDU tracing
 * and real over-the-air HCE emulation on private AID `F05441504C414254`.
 */
public class ToyLabActivity extends Activity {
    static final String EXTRA_CARD_ID = "card_id";

    private static final String[] PROTO_LABELS = {
        "Classic 1K + ISO-DEP (0400/28)",
        "DESFire / ISO-DEP (0344/20)",
        "CPU Dual (0004/28)",
        "Legacy NFC-A (0400/08)"
    };
    private static final String[] PROTO_ATQA = {"0400", "0344", "0004", "0400"};
    private static final int[] PROTO_SAK = {0x28, 0x20, 0x28, 0x08};

    private Theme t;
    private CardStore store;
    private NfcAdapter nfc;
    private CardEmulation ce;
    private ComponentName service;
    private AccessIdentity linkedCard;
    private int selectedProto = 0;

    private EditText cardKeyIn, sectorIn, payloadIn, readerKeyIn, walletNameIn, walletUidIn;
    private TextView cipherTv, traceTv, hceStatusTv;
    private LinearLayout hceBtnBox, protoRow;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        t = Theme.of(this);
        Theme.applyEdgeToEdge(this, t);
        store = new CardStore(this);
        String editId = getIntent() == null ? null : getIntent().getStringExtra(EXTRA_CARD_ID);
        if (editId != null && !editId.isEmpty()) {
            linkedCard = store.findById(editId);
        }
        CardStore.ToyProfile linkedProfile = linkedCard != null ? store.getToyProfile(linkedCard.id) : null;
        nfc = NfcAdapter.getDefaultAdapter(this);
        if (nfc != null) {
            ce = CardEmulation.getInstance(nfc);
            service = new ComponentName(this, Card.class);
        }

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(t.bg);

        // Pinned MD3 header bar
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(t.bg);
        bar.setPadding(Theme.dp(this, 18), Theme.dp(this, 44), Theme.dp(this, 18), Theme.dp(this, 10));
        page.addView(bar);

        View back = Theme.iconCircleButton(this, R.drawable.ic_back, t.surface, t.onSurface, 42, "Back", this::finish);
        LinearLayout.LayoutParams bkLp = new LinearLayout.LayoutParams(Theme.dp(this, 42), Theme.dp(this, 42));
        bkLp.rightMargin = Theme.dp(this, 12);
        bar.addView(back, bkLp);

        bar.addView(Theme.text(this, getString(R.string.toy_title), 24, t.onSurface, true));

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Theme.dp(this, 18), Theme.dp(this, 6), Theme.dp(this, 18), Theme.dp(this, 40));
        scroll.addView(root);
        page.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        page.setOnApplyWindowInsetsListener((v, insets) -> {
            bar.setPadding(Theme.dp(this, 18), insets.getSystemWindowInsetTop() + Theme.dp(this, 10),
                    Theme.dp(this, 18), Theme.dp(this, 10));
            root.setPadding(Theme.dp(this, 18), Theme.dp(this, 6),
                    Theme.dp(this, 18), insets.getSystemWindowInsetBottom() + Theme.dp(this, 36));
            return insets;
        });

        // Disclaimer banner
        LinearLayout disc = new LinearLayout(this);
        disc.setOrientation(LinearLayout.VERTICAL);
        disc.setBackground(Theme.rounded(this, t.tertiaryCont, 20));
        disc.setPadding(Theme.dp(this, 16), Theme.dp(this, 14), Theme.dp(this, 16), Theme.dp(this, 14));
        disc.addView(Theme.text(this, getString(R.string.toy_disclaimer), 12, t.onTertiaryCont, false));
        root.addView(disc, mb(16));

        // Toy Card Config Card
        LinearLayout cfgCard = groupCard();
        cfgCard.setPadding(Theme.dp(this, 18), Theme.dp(this, 16), Theme.dp(this, 18), Theme.dp(this, 16));
        root.addView(cfgCard);

        cfgCard.addView(fieldLabel(getString(R.string.toy_card_key)));
        cardKeyIn = inputField(linkedProfile != null ? linkedProfile.key : store.getToyKey(), false);
        cfgCard.addView(cardKeyIn, mb(12));

        cfgCard.addView(fieldLabel(getString(R.string.toy_sector)));
        sectorIn = inputField(String.valueOf(linkedProfile != null ? linkedProfile.sector : store.getToySector()), false);
        sectorIn.setInputType(InputType.TYPE_CLASS_NUMBER);
        cfgCard.addView(sectorIn, mb(12));

        cfgCard.addView(fieldLabel(getString(R.string.toy_payload)));
        payloadIn = inputField(linkedProfile != null ? linkedProfile.payload : store.getToyPayload(), false);
        cfgCard.addView(payloadIn, mb(12));

        cfgCard.addView(fieldLabel(getString(R.string.toy_ciphertext)));
        cipherTv = Theme.text(this, "—", 12, t.primary, true);
        cipherTv.setTypeface(Theme.mono());
        cipherTv.setBackground(Theme.rounded(this, t.surface, 12));
        cipherTv.setPadding(Theme.dp(this, 12), Theme.dp(this, 10), Theme.dp(this, 12), Theme.dp(this, 10));
        cfgCard.addView(cipherTv, mb(14));

        // HCE Broadcast Toggle
        hceStatusTv = Theme.text(this, getString(R.string.toy_aid_label, Card.TOY_AID), 11.5f, t.onSurfaceVar, false);
        hceStatusTv.setTypeface(Theme.mono());
        cfgCard.addView(hceStatusTv, mb(8));

        hceBtnBox = new LinearLayout(this);
        hceBtnBox.setOrientation(LinearLayout.HORIZONTAL);
        cfgCard.addView(hceBtnBox);

        // Save / Add as Multi-Protocol Encrypted Card into Wallet
        LinearLayout walletCard = groupCard();
        walletCard.setPadding(Theme.dp(this, 18), Theme.dp(this, 16), Theme.dp(this, 18), Theme.dp(this, 16));
        root.addView(walletCard);

        walletCard.addView(fieldLabel(getString(R.string.toy_wallet_name)));
        walletNameIn = inputField(linkedCard != null ? linkedCard.name : "Cipher Lab Card", false);
        walletCard.addView(walletNameIn, mb(12));

        walletCard.addView(fieldLabel(getString(R.string.toy_wallet_uid)));
        walletUidIn = inputField(linkedCard != null ? linkedCard.uidFormatted() : "04 54 41 50", true);
        walletCard.addView(walletUidIn, mb(12));

        walletCard.addView(fieldLabel(getString(R.string.toy_wallet_proto)));
        if (linkedCard != null) {
            for (int i = 0; i < PROTO_ATQA.length; i++) {
                if (PROTO_ATQA[i].equalsIgnoreCase(linkedCard.atqaHex()) && PROTO_SAK[i] == linkedCard.sak) {
                    selectedProto = i;
                    break;
                }
            }
        }
        android.widget.HorizontalScrollView protoScroll = new android.widget.HorizontalScrollView(this);
        protoScroll.setHorizontalScrollBarEnabled(false);
        protoRow = new LinearLayout(this);
        protoRow.setOrientation(LinearLayout.HORIZONTAL);
        protoRow.setPadding(0, Theme.dp(this, 4), 0, Theme.dp(this, 14));
        protoScroll.addView(protoRow);
        walletCard.addView(protoScroll);
        renderProtoChips();

        View addWalletBtn = Theme.pillButton(
                this,
                getString(linkedCard != null ? R.string.toy_btn_update_wallet : R.string.toy_btn_add_wallet),
                R.drawable.ic_wallet,
                t.primary, t.onPrimary, 0x33FFFFFF,
                this::saveToWallet);
        walletCard.addView(addWalletBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Virtual Reader Test Card
        LinearLayout simCard = groupCard();
        simCard.setPadding(Theme.dp(this, 18), Theme.dp(this, 16), Theme.dp(this, 18), Theme.dp(this, 16));
        root.addView(simCard);

        simCard.addView(fieldLabel(getString(R.string.toy_reader_key)));
        readerKeyIn = inputField(store.getToyReaderKey(), false);
        simCard.addView(readerKeyIn, mb(12));

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        View tapBtn = Theme.pillButton(this, getString(R.string.toy_btn_tap), R.drawable.ic_nfc,
                t.primary, t.onPrimary, 0x33FFFFFF, () -> runTrace(readerKeyIn.getText().toString()));
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.15f);
        tLp.rightMargin = Theme.dp(this, 8);
        btnRow.addView(tapBtn, tLp);

        View badBtn = Theme.pillButton(this, getString(R.string.toy_btn_wrong_key), R.drawable.ic_lock,
                t.surfaceHigh, t.onSurface, Theme.withAlpha(t.error, 0x22), () -> {
                    String wrong = cardKeyIn.getText().toString() + "-wrong";
                    readerKeyIn.setText(wrong);
                    runTrace(wrong);
                });
        btnRow.addView(badBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        simCard.addView(btnRow, mb(14));

        simCard.addView(fieldLabel(getString(R.string.toy_trace_title)));
        traceTv = Theme.text(this, "", 11.5f, t.onSurface, false);
        traceTv.setTypeface(Theme.mono());
        traceTv.setBackground(Theme.rounded(this, t.dark ? 0xFF0A0F0E : 0xFF131B1A, 14));
        traceTv.setTextColor(0xFF9DF2E3);
        traceTv.setPadding(Theme.dp(this, 14), Theme.dp(this, 12), Theme.dp(this, 14), Theme.dp(this, 12));
        traceTv.setLineSpacing(Theme.dp(this, 3), 1f);
        simCard.addView(traceTv);

        TextWatcher watcher = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) { syncToRust(); }
        };
        cardKeyIn.addTextChangedListener(watcher);
        sectorIn.addTextChangedListener(watcher);
        payloadIn.addTextChangedListener(watcher);

        setContentView(page);
        syncToRust();
        renderHceButton();
        runTrace(readerKeyIn.getText().toString());
    }

    private int parsedSector() {
        try {
            return Math.max(0, Math.min(15, Integer.parseInt(sectorIn.getText().toString().trim())));
        } catch (Exception ignored) {
            return 1;
        }
    }

    private void syncToRust() {
        String key = cardKeyIn.getText().toString();
        if (key.isEmpty()) key = "lumintap-demo-key";
        int sec = parsedSector();
        String body = payloadIn.getText().toString();
        store.setToyKey(key);
        store.setToySector(sec);
        store.setToyPayload(body);

        if (NativeCore.isLoaded()) {
            NativeCore.toyConfigure(key, sec, body);
            String ct = NativeCore.toyCiphertextHex();
            cipherTv.setText(ct.isEmpty() ? "(empty)" : spacedHex(ct));
        } else {
            cipherTv.setText("Rust native core required");
        }
    }

    private void runTrace(String rKey) {
        syncToRust();
        store.setToyReaderKey(rKey);
        if (!NativeCore.isLoaded()) {
            traceTv.setText("liblumintap_core.so not loaded.");
            return;
        }
        String key = cardKeyIn.getText().toString();
        if (key.isEmpty()) key = "lumintap-demo-key";
        String trace = NativeCore.toyVirtualTap(
                key, rKey, parsedSector(), payloadIn.getText().toString(), System.currentTimeMillis());
        traceTv.setText(trace);
    }

    private void renderHceButton() {
        hceBtnBox.removeAllViews();
        boolean on = Card.toyActive;
        View btn = Theme.pillButton(
                this,
                getString(on ? R.string.toy_btn_hce_stop : R.string.toy_btn_hce_start),
                on ? R.drawable.ic_stop : R.drawable.ic_lock,
                on ? t.errorCont : t.primaryCont,
                on ? t.onErrorCont : t.onPrimaryCont,
                0x26000000,
                () -> {
                    if (Card.toyActive) stopToyHce();
                    else startToyHce();
                });
        hceBtnBox.addView(btn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void startToyHce() {
        if (nfc == null || !nfc.isEnabled() || ce == null || service == null) {
            Toast.makeText(this, getString(R.string.hero_nfc_off_sub), Toast.LENGTH_SHORT).show();
            return;
        }
        syncToRust();
        boolean ok = ce.registerAidsForService(service, "other", Collections.singletonList(Card.TOY_AID));
        if (ok) {
            Card.toyActive = true;
            StopReceiver.sendRefresh(this);
            Toast.makeText(this, getString(R.string.toy_hce_started), Toast.LENGTH_SHORT).show();
        } else {
            Toast.makeText(this, getString(R.string.toast_type4_fail), Toast.LENGTH_SHORT).show();
        }
        renderHceButton();
    }

    private void stopToyHce() {
        Card.toyActive = false;
        if (ce != null && service != null) {
            try { ce.removeAidsForService(service, "other"); } catch (Throwable ignored) {}
        }
        StopReceiver.sendRefresh(this);
        Toast.makeText(this, getString(R.string.toy_hce_stopped), Toast.LENGTH_SHORT).show();
        renderHceButton();
    }

    private void renderProtoChips() {
        protoRow.removeAllViews();
        for (int i = 0; i < PROTO_LABELS.length; i++) {
            final int idx = i;
            boolean sel = selectedProto == i;
            TextView chip = Theme.text(this, PROTO_LABELS[i], 11.5f,
                    sel ? t.onPrimaryCont : t.onSurfaceVar, sel);
            chip.setSingleLine(true);
            chip.setBackground(Theme.rippleRounded(this, sel ? t.primaryCont : t.surface,
                    Theme.withAlpha(t.primary, 0x26), 14));
            chip.setPadding(Theme.dp(this, 12), Theme.dp(this, 8), Theme.dp(this, 12), Theme.dp(this, 8));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = Theme.dp(this, 8);
            chip.setOnClickListener(v -> {
                selectedProto = idx;
                renderProtoChips();
            });
            protoRow.addView(chip, lp);
        }
    }

    private void saveToWallet() {
        String name = walletNameIn.getText().toString().trim();
        if (name.isEmpty()) name = "Cipher Lab Card";
        String uidStr = walletUidIn.getText().toString().trim();
        String atqaStr = PROTO_ATQA[selectedProto];
        int sak = PROTO_SAK[selectedProto];

        String err = NativeCore.safeValidate(uidStr, atqaStr, sak);
        if (!err.isEmpty()) {
            Toast.makeText(this, err, Toast.LENGTH_SHORT).show();
            return;
        }
        byte[] uid = AccessIdentity.parseHexFallback(uidStr);
        if (NativeCore.safeIsRandomRidPrefix(uid)) {
            Toast.makeText(this, getString(R.string.hint_random_rid_08), Toast.LENGTH_LONG).show();
        }
        byte[] atqa = AccessIdentity.parseHexFallback(atqaStr);
        String key = cardKeyIn.getText().toString();
        if (key.isEmpty()) key = "lumintap-demo-key";
        int sec = parsedSector();
        String body = payloadIn.getText().toString();
        String note = "Multi-Protocol Cipher · S" + String.format("%02d", sec) + " · HCE " + Card.TOY_AID;

        AccessIdentity saved;
        boolean wasUpdate = linkedCard != null;
        if (wasUpdate) {
            saved = store.update(new AccessIdentity(
                    linkedCard.id, name, uid, atqa, sak, note,
                    linkedCard.createdAt, linkedCard.styleId, linkedCard.iconId, linkedCard.patternId));
        } else {
            saved = store.save(name, uid, atqa, sak, note, 6, 6, 2); // Indigo Mist, Key icon, Grid finish
        }
        store.setToyProfile(saved.id, key, sec, body);
        syncToRust();
        StopReceiver.sendRefresh(this);
        Toast.makeText(this,
                getString(wasUpdate ? R.string.toy_wallet_updated : R.string.toy_wallet_added, saved.name),
                Toast.LENGTH_SHORT).show();
        linkedCard = saved;
    }

    private static String spacedHex(String hex) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < hex.length(); i += 2) {
            if (i > 0) sb.append(' ');
            sb.append(hex, i, Math.min(i + 2, hex.length()));
        }
        return sb.toString();
    }

    private LinearLayout groupCard() {
        LinearLayout ll = new LinearLayout(this);
        ll.setOrientation(LinearLayout.VERTICAL);
        ll.setBackground(Theme.roundedStroke(this, t.surfaceLow, Theme.withAlpha(t.outlineVar, 100), 0.7f, 22));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Theme.dp(this, 14);
        ll.setLayoutParams(lp);
        return ll;
    }

    private TextView fieldLabel(String s) {
        TextView tv = Theme.text(this, s, 11.5f, t.primary, true);
        tv.setPadding(Theme.dp(this, 2), 0, 0, Theme.dp(this, 5));
        return tv;
    }

    private EditText inputField(String value, boolean mono) {
        EditText et = new EditText(this);
        et.setText(value);
        et.setTextColor(t.onSurface);
        et.setTextSize(14.5f);
        et.setTypeface(mono ? Theme.mono() : Theme.font(false));
        et.setBackground(Theme.roundedStroke(this, t.surface, t.outlineVar, 1f, 14));
        et.setPadding(Theme.dp(this, 14), Theme.dp(this, 10), Theme.dp(this, 14), Theme.dp(this, 10));
        et.setSingleLine(true);
        return et;
    }

    private LinearLayout.LayoutParams mb(int dp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Theme.dp(this, dp);
        return lp;
    }
}
