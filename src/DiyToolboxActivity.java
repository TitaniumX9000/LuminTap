package net.stellafield.lumintap;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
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
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import java.util.Collections;

/**
 * Encrypted smartcard configuration and HCE simulator powered by Rust.
 *
 * Uses pure-Rust SHA-256, HMAC-SHA256 challenge-response authentication, and
 * SHA-256-CTR stream encryption. Supports both in-app Virtual Tap APDU tracing
 * and real over-the-air HCE emulation on private AID `F05441504C414254`.
 */
public class DiyToolboxActivity extends Activity {
    static final String EXTRA_CARD_ID = "card_id";

    static Intent fromScan(Activity context, AccessIdentity card) {
        return new Intent(context, DiyToolboxActivity.class)
                .putExtra("scan_uid", card.uid).putExtra("scan_atqa", card.atqa)
                .putExtra("scan_sak", card.sak).putExtra("scan_note", card.note)
                .putExtra("scan_style", card.styleId).putExtra("scan_name", card.name);
    }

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
    private AccessIdentity source;
    private EditText atqaIn, sakIn;
    private boolean identityUnlocked;
    private boolean profileEdited;

    private EditText sharedKeyIn, readerKeyIn, walletNameIn, walletUidIn;
    private String[] sectorKeys, payloads;
    private int selectedSector;
    private TextView sectorSummary;
    private TextView cipherTv, traceTv, hceStatusTv;
    private LinearLayout hceBtnBox, sharedKeyRow;
    private Spinner preset;

    private Spinner keyModeSpinner;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        t = Theme.of(this);
        Theme.applyEdgeToEdge(this, t);
        store = new CardStore(this);
        String editId = getIntent() == null ? null : getIntent().getStringExtra(EXTRA_CARD_ID);
        if (editId != null && !editId.isEmpty()) {
            linkedCard = store.findById(editId);
            if (linkedCard == null) { finish(); return; }
            source = linkedCard;
        } else if (getIntent().hasExtra("scan_uid")) {
            Intent scan = getIntent();
            source = new AccessIdentity("scan", scan.getStringExtra("scan_name"),
                    scan.getByteArrayExtra("scan_uid"), scan.getByteArrayExtra("scan_atqa"),
                    scan.getIntExtra("scan_sak", 0), scan.getStringExtra("scan_note"),
                    System.currentTimeMillis(), scan.getIntExtra("scan_style", 0), 0, 0);
            for (AccessIdentity existing : store.list()) {
                if (existing.sameHardware(source)) {
                    source = linkedCard = existing;
                    break;
                }
            }
        }
        CardStore.DiyToolboxProfile linkedProfile = linkedCard != null ? store.getDiyToolboxProfile(linkedCard.id) : null;
        CardStore.DiyToolboxProfile config = linkedProfile != null ? linkedProfile :
                source == null ? store.getDiyToolboxConfig() :
                new CardStore.DiyToolboxProfile(false, 1, null, null, null);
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

        bar.addView(Theme.text(this, getString(R.string.diy_toolbox_title), 24, t.onSurface, true));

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

        sectorKeys = config.sectorKeys.clone();
        payloads = config.payloads.clone();
        selectedSector = config.selectedSector;

        View physicalReader = Theme.pillButton(this, getString(R.string.physical_reader),
                R.drawable.ic_nfc, t.primary, t.onPrimary, 0x33FFFFFF,
                () -> startActivity(new Intent(this, ReaderToolboxActivity.class)));
        root.addView(physicalReader, mb(12));

        root.addView(Theme.pillButton(this, getString(R.string.dump_import), R.drawable.ic_download,
                t.surfaceHigh, t.onSurface, 0x22000000, () -> Theme.dialog(this)
                    .setItems(new String[]{"Binary · 1 KiB", "Hex · TXT / MCT"}, (d, which) -> {
                        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                            .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), which == 0 ? 71 : 72);
                    }).show()), mb(16));

        // DIY Toolbox card configuration
        LinearLayout cfgCard = groupCard();
        cfgCard.setPadding(Theme.dp(this, 18), Theme.dp(this, 16), Theme.dp(this, 18), Theme.dp(this, 16));
        root.addView(cfgCard);

        cfgCard.addView(fieldLabel(getString(R.string.diy_toolbox_key_mode)));
        keyModeSpinner = Theme.dropdown(this, getResources().getStringArray(R.array.diy_toolbox_key_modes));
        keyModeSpinner.setSelection(config.perSectorKeys ? 1 : 0);
        cfgCard.addView(keyModeSpinner, mb(12));

        sharedKeyRow = new LinearLayout(this);
        sharedKeyRow.setOrientation(LinearLayout.VERTICAL);
        sharedKeyRow.addView(fieldLabel(getString(R.string.diy_toolbox_shared_key)));
        sharedKeyIn = inputField(config.sharedKey, false);
        addKey(sharedKeyRow, sharedKeyIn, 12);
        cfgCard.addView(sharedKeyRow);

        sectorSummary = Theme.text(this, "", 14, t.onSurface, true);
        cfgCard.addView(sectorSummary, mb(10));
        cfgCard.addView(Theme.pillButton(this, getString(R.string.sector_editor), R.drawable.ic_code,
                t.primaryCont, t.onPrimaryCont, 0x22000000, () -> editBlocks(null)), mb(16));
        cfgCard.addView(fieldLabel(getString(R.string.diy_toolbox_ciphertext)));
        cipherTv = Theme.text(this, "—", 12, t.primary, true);
        cipherTv.setTypeface(Theme.mono());
        cipherTv.setBackground(Theme.rounded(this, t.surface, 12));
        cipherTv.setPadding(Theme.dp(this, 12), Theme.dp(this, 10), Theme.dp(this, 12), Theme.dp(this, 10));
        cfgCard.addView(cipherTv, mb(14));

        // HCE Broadcast Toggle
        hceStatusTv = Theme.text(this, getString(R.string.diy_toolbox_aid_label, Card.DIY_TOOLBOX_AID), 11.5f, t.onSurfaceVar, false);
        hceStatusTv.setTypeface(Theme.mono());
        cfgCard.addView(hceStatusTv, mb(8));

        hceBtnBox = new LinearLayout(this);
        hceBtnBox.setOrientation(LinearLayout.HORIZONTAL);
        cfgCard.addView(hceBtnBox);

        // Save / Add as Multi-Protocol Encrypted Card into Wallet
        LinearLayout walletCard = groupCard();
        walletCard.setPadding(Theme.dp(this, 18), Theme.dp(this, 16), Theme.dp(this, 18), Theme.dp(this, 16));
        root.addView(walletCard);

        walletCard.addView(fieldLabel(getString(R.string.diy_toolbox_wallet_name)));
        walletNameIn = inputField(source != null ? source.name : "DIY Toolbox Card", false);
        walletCard.addView(walletNameIn, mb(12));

        walletCard.addView(fieldLabel(getString(R.string.diy_toolbox_wallet_uid)));
        walletUidIn = inputField(source != null ? source.uidFormatted() : "04 54 41 50", true);
        walletCard.addView(walletUidIn, mb(12));

        walletCard.addView(fieldLabel(getString(R.string.diy_toolbox_wallet_proto)));
        setupIdentity(walletCard);

        View addWalletBtn = Theme.pillButton(
                this,
                getString(linkedCard != null ? R.string.diy_toolbox_btn_update_wallet : R.string.diy_toolbox_btn_add_wallet),
                R.drawable.ic_wallet,
                t.primary, t.onPrimary, 0x33FFFFFF,
                this::saveToWallet);
        walletCard.addView(addWalletBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Virtual Reader Test Card
        LinearLayout simCard = groupCard();
        simCard.setPadding(Theme.dp(this, 18), Theme.dp(this, 16), Theme.dp(this, 18), Theme.dp(this, 16));
        root.addView(simCard);

        simCard.addView(fieldLabel(getString(R.string.diy_toolbox_reader_key)));
        readerKeyIn = inputField(store.getDiyToolboxReaderKey(), false);
        addKey(simCard, readerKeyIn, 12);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        View tapBtn = Theme.pillButton(this, getString(R.string.diy_toolbox_btn_tap), R.drawable.ic_nfc,
                t.primary, t.onPrimary, 0x33FFFFFF, () -> runTrace(readerKeyIn.getText().toString()));
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.15f);
        tLp.rightMargin = Theme.dp(this, 8);
        btnRow.addView(tapBtn, tLp);

        View badBtn = Theme.pillButton(this, getString(R.string.diy_toolbox_btn_wrong_key), R.drawable.ic_lock,
                t.surfaceHigh, t.onSurface, Theme.withAlpha(t.error, 0x22), () -> {
                    String wrong = currentConfiguration().effectiveSectorKeys()[parsedSector()] + "-wrong";
                    readerKeyIn.setText(wrong);
                    runTrace(wrong);
                });
        btnRow.addView(badBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        simCard.addView(btnRow, mb(14));

        simCard.addView(fieldLabel(getString(R.string.diy_toolbox_trace_title)));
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
            @Override public void afterTextChanged(Editable s) { profileEdited = true; syncToRust(); }
        };
        sharedKeyIn.addTextChangedListener(watcher);
        setContentView(page);
        updateKeyModeViews();
        keyModeSpinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
                updateKeyModeViews();
                syncToRust();
            }

            @Override
            public void onNothingSelected(android.widget.AdapterView<?> parent) {}
        });
        syncToRust();
        renderHceButton();
        runTrace(readerKeyIn.getText().toString());
    }

    private int parsedSector() { return selectedSector; }

    private void updateKeyModeViews() {
        sharedKeyRow.setVisibility(keyModeSpinner.getSelectedItemPosition() == 1 ? View.GONE : View.VISIBLE);
    }

    private CardStore.DiyToolboxProfile currentConfiguration() {
        return new CardStore.DiyToolboxProfile(keyModeSpinner.getSelectedItemPosition() == 1,
                selectedSector, sharedKeyIn.getText().toString(), sectorKeys, payloads);
    }

    private void syncToRust() {
        sectorSummary.setText(getString(R.string.diy_toolbox_sector_title, selectedSector)
                + "  ·  " + (ToolboxFiles.binary(payloads[selectedSector]) ? "64 B" :
                payloads[selectedSector].getBytes(java.nio.charset.StandardCharsets.UTF_8).length + " B"));
        CardStore.DiyToolboxProfile config = currentConfiguration();
        if (source == null) store.setDiyToolboxConfig(config);

        if (source != null && NativeCore.isLoaded()) {
            String ct = NativeCore.diyPreviewHex(config.effectiveSectorKeys()[selectedSector],
                    config.payloads[selectedSector], selectedSector);
            cipherTv.setText(ct.isEmpty() ? "—" : spacedHex(ct));
        } else if (NativeCore.isLoaded()) {
            if (!NativeCore.configureDiyToolbox(config.effectiveSectorKeys(), config.payloads)) {
                cipherTv.setText("Failed to configure sectors");
                return;
            }
            String ct = NativeCore.diyToolboxCiphertextHex(config.selectedSector);
            cipherTv.setText(ct.isEmpty() ? "(empty)" : spacedHex(ct));
        } else {
            cipherTv.setText("Rust native core required");
        }
    }

    private void runTrace(String rKey) {
        syncToRust();
        if (source == null) store.setDiyToolboxReaderKey(rKey);
        if (!NativeCore.isLoaded()) {
            traceTv.setText("liblumintap_core.so not loaded.");
            return;
        }
        CardStore.DiyToolboxProfile config = currentConfiguration();
        String trace = NativeCore.diyToolboxVirtualTap(
                config.effectiveSectorKeys(), config.payloads, rKey, config.selectedSector, System.currentTimeMillis());
        traceTv.setText(trace);
    }

    private void renderHceButton() {
        hceBtnBox.removeAllViews();
        boolean on = Card.diyToolboxActive;
        View btn = Theme.pillButton(
                this,
                getString(on ? R.string.diy_toolbox_btn_hce_stop : R.string.diy_toolbox_btn_hce_start),
                on ? R.drawable.ic_stop : R.drawable.ic_lock,
                on ? t.errorCont : t.primaryCont,
                on ? t.onErrorCont : t.onPrimaryCont,
                0x26000000,
                () -> {
                    if (Card.diyToolboxActive) stopDiyToolboxHce();
                    else startDiyToolboxHce();
                });
        hceBtnBox.addView(btn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void startDiyToolboxHce() {
        if (nfc == null || !nfc.isEnabled() || ce == null || service == null) {
            Toast.makeText(this, getString(R.string.hero_nfc_off_sub), Toast.LENGTH_SHORT).show();
            return;
        }
        CardStore.DiyToolboxProfile config = currentConfiguration();
        if (!NativeCore.configureDiyToolbox(config.effectiveSectorKeys(), config.payloads)) {
            Toast.makeText(this, R.string.toast_type4_fail, Toast.LENGTH_SHORT).show();
            return;
        }
        boolean ok = ce.registerAidsForService(service, "other", Collections.singletonList(Card.DIY_TOOLBOX_AID));
        if (ok) {
            Card.diyToolboxActive = true;
            StopReceiver.sendRefresh(this);
            Toast.makeText(this, getString(R.string.diy_toolbox_hce_started), Toast.LENGTH_SHORT).show();
        } else {
            Toast.makeText(this, getString(R.string.toast_type4_fail), Toast.LENGTH_SHORT).show();
        }
        renderHceButton();
    }

    private void stopDiyToolboxHce() {
        Card.diyToolboxActive = false;
        if (ce != null && service != null) {
            try { ce.removeAidsForService(service, "other"); } catch (Throwable ignored) {}
        }
        StopReceiver.sendRefresh(this);
        Toast.makeText(this, getString(R.string.diy_toolbox_hce_stopped), Toast.LENGTH_SHORT).show();
        renderHceButton();
    }

    private void addKey(LinearLayout parent, EditText field, int margin) {
        LinearLayout row = new LinearLayout(this);
        row.addView(field, new LinearLayout.LayoutParams(0, -2, 1));
        View menu = Theme.pillButton(this, getString(R.string.key_template), 0,
                t.primaryCont, t.onPrimaryCont, 0x22000000, () -> {
            String[] keys = {"FFFFFFFFFFFF", "000000000000", "A0A1A2A3A4A5", "B0B1B2B3B4B5",
                    "FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFF", "00000000000000000000000000000000"};
            Theme.dialog(this).setTitle(R.string.key_template)
                    .setItems(keys, (d, i) -> field.setText(keys[i])).show();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.leftMargin = Theme.dp(this, 8);
        row.addView(menu, lp);
        parent.addView(row, mb(margin));
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if ((request != 71 && request != 72) || result != RESULT_OK || data == null || data.getData() == null) return;
        new Thread(() -> {
            try (java.io.InputStream in = getContentResolver().openInputStream(data.getData())) {
                byte[] bytes = ToolboxFiles.read(in, request == 71);
                runOnUiThread(() -> { if (!isFinishing() && !isDestroyed()) editBlocks(ToolboxProtocols.hex(bytes)); });
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this, R.string.dump_error, Toast.LENGTH_LONG).show());
            }
        }).start();
    }

    private void editBlocks(String dump) {
        new SectorEditor(dump).open();
    }

    private final class SectorEditor {
        final String[] values = payloads.clone(), keys = sectorKeys.clone();
        final EditText[] blocks = new EditText[4];
        final EditText text = inputField("", false), key = inputField("", true);
        final LinearLayout hex = new LinearLayout(DiyToolboxActivity.this);
        final LinearLayout modes = new LinearLayout(DiyToolboxActivity.this);
        final TextView hint = fieldLabel(getString(R.string.text_hint));
        final boolean importing;
        int sector = selectedSector;
        boolean binary;
        Spinner picker;
        String lastText;

        SectorEditor(String dump) {
            importing = dump != null;
            if (importing) {
                sector = 0;
                for (int i = 0; i < 16; i++)
                    values[i] = ToolboxFiles.PREFIX + dump.substring(i * 128, i * 128 + 128);
            }
        }

        void open() {
            DiyToolboxActivity ctx = DiyToolboxActivity.this;
            ScrollView scroll = new ScrollView(ctx);
            LinearLayout body = new LinearLayout(ctx);
            body.setOrientation(LinearLayout.VERTICAL);
            int pad = Theme.dp(ctx, 18);
            body.setPadding(pad, pad, pad, pad);
            scroll.addView(body);
            if (importing) body.addView(fieldLabel(getString(R.string.import_preview)), mb(8));
            String[] names = new String[16];
            for (int i = 0; i < 16; i++) names[i] = getString(R.string.diy_toolbox_sector_title, i);
            picker = Theme.dropdown(ctx, names);
            picker.setSelection(sector);
            body.addView(picker, mb(12));
            body.addView(modes, mb(12));
            if (keyModeSpinner.getSelectedItemPosition() == 1) {
                body.addView(fieldLabel(getString(R.string.diy_toolbox_sector_key)));
                addKey(body, key, 12);
            }
            text.setSingleLine(false);
            text.setMinLines(3);
            text.setGravity(Gravity.TOP);
            body.addView(text, mb(8));
            body.addView(hint);
            hex.setOrientation(LinearLayout.VERTICAL);
            body.addView(hex);
            for (int j = 0; j < 4; j++) {
                EditText f = blocks[j] = inputField("", true);
                f.setTextSize(13);
                f.setSingleLine(false);
                f.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS |
                        InputType.TYPE_TEXT_FLAG_MULTI_LINE);
                hex.addView(Theme.text(ctx, "B" + j + (j == 3 ? " · Key A / ACL / Key B" : ""), 12, t.onSurfaceVar, true));
                hex.addView(f, mb(10));
                if (j == 3) {
                    f.setBackground(Theme.rounded(ctx, t.tertiaryCont, 12));
                    f.setTextColor(t.onTertiaryCont);
                    hex.addView(Theme.pillButton(ctx, getString(R.string.key_template), 0, t.tertiaryCont,
                            t.onTertiaryCont, 0x22000000, () -> trailerMenu(f)));
                }
            }
            render(ToolboxFiles.binary(values[sector]));
            picker.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
                @Override public void onNothingSelected(android.widget.AdapterView<?> parent) {}
                @Override public void onItemSelected(android.widget.AdapterView<?> parent, View v, int i, long id) {
                    if (i == sector) return;
                    if (!capture()) { picker.setSelection(sector); return; }
                    sector = i;
                    render(binary && (ToolboxFiles.binary(values[i]) ||
                            values[i].getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= 48));
                    scroll.scrollTo(0, 0);
                }
            });
            android.app.AlertDialog dialog = Theme.dialog(ctx).setTitle(R.string.sector_editor).setView(scroll)
                    .setNegativeButton(R.string.btn_cancel, null).setPositiveButton(R.string.btn_save, null).show();
            dialog.getButton(-1).setOnClickListener(v -> {
                if (!capture()) return;
                payloads = values;
                sectorKeys = keys;
                selectedSector = sector;
                profileEdited = true;
                runTrace(readerKeyIn.getText().toString());
                dialog.dismiss();
            });
        }

        boolean capture() {
            keys[sector] = key.getText().toString();
            if (binary) {
                StringBuilder data = new StringBuilder();
                for (EditText f : blocks) {
                    String block = f.getText().toString();
                    if (!block.matches("[0-9A-Fa-f]{32}")) {
                        f.requestFocus();
                        f.setError(getString(R.string.block_error));
                        return false;
                    }
                    data.append(block);
                }
                if (!data.toString().equalsIgnoreCase(ToolboxFiles.sector(values[sector])))
                    values[sector] = ToolboxFiles.PREFIX + data;
            } else {
                String edited = text.getText().toString();
                try {
                    if (!edited.equals(lastText)) values[sector] = ToolboxFiles.fromText(values[sector], edited);
                } catch (IllegalArgumentException e) {
                    text.setError(getString(R.string.sector_overflow));
                    return false;
                }
            }
            return true;
        }

        void render(boolean asHex) {
            DiyToolboxActivity ctx = DiyToolboxActivity.this;
            String value = values[sector];
            if (asHex) {
                String data;
                try { data = ToolboxFiles.sector(value); }
                catch (IllegalArgumentException e) { text.setError(getString(R.string.sector_overflow)); return; }
                for (int j = 0; j < 4; j++) {
                    blocks[j].setError(null);
                    blocks[j].setText(data.substring(j * 32, j * 32 + 32));
                }
                ((TextView) hex.getChildAt(0)).setText(sector == 0 ? "B0 " + getString(R.string.block_zero) : "B0");
                blocks[0].setBackground(Theme.rounded(ctx, sector == 0 ? t.warnCont : t.surface, 12));
                blocks[0].setTextColor(sector == 0 ? t.onWarnCont : t.onSurface);
            } else {
                lastText = ToolboxFiles.display(value);
                text.setError(null);
                text.setText(lastText);
            }
            key.setText(keys[sector]);
            binary = asHex;
            hex.setVisibility(binary ? View.VISIBLE : View.GONE);
            text.setVisibility(binary ? View.GONE : View.VISIBLE);
            hint.setVisibility(!binary && ToolboxFiles.binary(value) ? View.VISIBLE : View.GONE);
            modes.removeAllViews();
            modes.setBackground(Theme.rounded(ctx, t.surface, 24));
            for (boolean useHex : new boolean[]{false, true}) {
                boolean active = useHex == binary;
                View tab = Theme.pillButton(ctx, useHex ? "Hex" : "Text", 0,
                        active ? t.primaryCont : 0, active ? t.onPrimaryCont : t.onSurfaceVar,
                        0x22000000, () -> { if (binary != useHex && capture()) render(useHex); });
                tab.setSelected(active);
                modes.addView(tab, new LinearLayout.LayoutParams(0, -2, 1));
            }
        }

        void trailerMenu(EditText f) {
            DiyToolboxActivity ctx = DiyToolboxActivity.this;
            String[] templates = {"FFFFFFFFFFFF", "000000000000", "A0A1A2A3A4A5", "B0B1B2B3B4B5"};
            Theme.dialog(ctx).setItems(new String[]{"Key A", "Key B", "Key A + B"}, (d, side) ->
                Theme.dialog(ctx).setItems(templates, (dialog, k) -> {
                    String value = f.getText().toString();
                    if (!value.matches("[0-9A-Fa-f]{32}")) { f.setError(getString(R.string.block_error)); return; }
                    f.setText((side == 1 ? value.substring(0, 12) : templates[k]) + value.substring(12, 20)
                            + (side == 0 ? value.substring(20) : templates[k]));
                }).show()).show();
        }
    }

    private void setupIdentity(LinearLayout group) {
        String[] labels = java.util.Arrays.copyOf(PROTO_LABELS, PROTO_LABELS.length + 1);
        int custom = PROTO_LABELS.length;
        labels[custom] = getString(R.string.identity_custom);
        atqaIn = inputField(source == null ? PROTO_ATQA[0] : source.atqaHex(), true);
        sakIn = inputField(source == null ? "28" : source.sakHex(), true);
        preset = Theme.dropdown(this, labels);
        preset.setSelection(source == null ? 0 : custom);
        group.addView(preset, mb(12));
        group.addView(fieldLabel(getString(R.string.editor_atqa)));
        group.addView(atqaIn, mb(12));
        group.addView(fieldLabel(getString(R.string.editor_sak)));
        group.addView(sakIn, mb(12));
        setIdentityEditable(source == null);
        preset.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) {}
            @Override public void onItemSelected(android.widget.AdapterView<?> parent, View view, int i, long id) {
                if (!identityUnlocked || i == custom) return;
                atqaIn.setText(PROTO_ATQA[i]);
                sakIn.setText(String.format(java.util.Locale.ROOT, "%02X", PROTO_SAK[i]));
            }
        });
        TextWatcher manual = new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) {}
            public void afterTextChanged(Editable s) {
                if (atqaIn.hasFocus() || sakIn.hasFocus()) preset.setSelection(custom);
            }
        };
        atqaIn.addTextChangedListener(manual);
        sakIn.addTextChangedListener(manual);
        if (source == null) return;
        TextView locked = Theme.text(this, getString(R.string.identity_locked), 12, t.onSurfaceVar, false);
        group.addView(locked, mb(8));
        View unlock = Theme.pillButton(this, getString(R.string.identity_edit), R.drawable.ic_edit,
                t.surfaceHigh, t.onSurface, 0x22000000, null);
        unlock.setOnClickListener(v -> Theme.dialog(this).setTitle(R.string.identity_edit)
                .setMessage(R.string.identity_warning)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.identity_unlock, (d, w) -> {
                    setIdentityEditable(true);
                    locked.setVisibility(View.GONE);
                    unlock.setVisibility(View.GONE);
                    walletUidIn.requestFocus();
                }).show());
        group.addView(unlock, mb(12));
    }

    private void setIdentityEditable(boolean editable) {
        identityUnlocked = editable;
        walletUidIn.setEnabled(editable);
        atqaIn.setEnabled(editable);
        sakIn.setEnabled(editable);
        preset.setEnabled(editable);
    }

    private void saveToWallet() {
        String name = walletNameIn.getText().toString().trim();
        if (name.isEmpty()) name = source == null ? "DIY Toolbox Card" : source.name;
        String uidStr = identityUnlocked ? walletUidIn.getText().toString().trim() : source.uidFormatted();
        String atqaStr = identityUnlocked ? atqaIn.getText().toString().trim() : source.atqaHex();
        String sakHex = identityUnlocked ? sakIn.getText().toString().trim() : source.sakHex();
        if (!sakHex.matches("[0-9a-fA-F]{2}")) { sakIn.setError(getString(R.string.editor_sak)); return; }
        int sak = Integer.parseInt(sakHex, 16);
        if (!uidStr.matches("[0-9a-fA-F :]+")) { walletUidIn.setError(getString(R.string.diy_toolbox_wallet_uid)); return; }
        if (!atqaStr.matches("[0-9a-fA-F]{4}")) { atqaIn.setError(getString(R.string.editor_atqa)); return; }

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
        CardStore.DiyToolboxProfile config = currentConfiguration();
        int sec = config.selectedSector;
        String note = source != null ? source.note :
                "DIY Toolbox · S" + String.format("%02d", sec) + " · HCE " + Card.DIY_TOOLBOX_AID;
        for (AccessIdentity other : store.list()) {
            if (linkedCard != null && other.id.equals(linkedCard.id)) continue;
            if (other.sak == sak && java.util.Arrays.equals(uid, other.uid)
                    && java.util.Arrays.equals(atqa, other.atqa)) {
                Toast.makeText(this, R.string.identity_duplicate, Toast.LENGTH_LONG).show();
                return;
            }
        }

        AccessIdentity saved;
        boolean wasUpdate = linkedCard != null;
        if (wasUpdate) {
            saved = store.update(new AccessIdentity(
                    linkedCard.id, name, uid, atqa, sak, note,
                    linkedCard.createdAt, linkedCard.styleId, linkedCard.iconId, linkedCard.patternId));
        } else if (source != null) {
            saved = store.save(name, uid, atqa, sak, note, source.styleId, source.iconId, source.patternId);
        } else {
            saved = store.save(name, uid, atqa, sak, note, 6, 6, 2); // Indigo Mist, Key icon, Grid finish
        }
        if (source == null || profileEdited || config.perSectorKeys || store.hasDiyToolboxProfile(saved.id))
            store.setDiyToolboxProfile(saved.id, config);
        syncToRust();
        StopReceiver.sendRefresh(this);
        Toast.makeText(this,
                getString(wasUpdate ? R.string.diy_toolbox_wallet_updated : R.string.diy_toolbox_wallet_added, saved.name),
                Toast.LENGTH_SHORT).show();
        linkedCard = saved;
        if (source != null) {
            setResult(RESULT_OK);
            finish();
        }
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
