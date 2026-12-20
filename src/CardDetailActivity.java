package net.stellafield.lumintap;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.graphics.Color;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Full-screen Material Design 3 Card Detail & Live Customization screen.
 *
 * Opened when tapping any saved card on the Home wallet deck. Supports live
 * editing of card name, note, 8 MD3 color themes, 4 card surface finishes
 * (Waves / Minimal / Grid / Lines), 8 category icons, hex parameters, auto-wake
 * toggle, and instant Start/Stop emulation.
 */
public class CardDetailActivity extends Activity {
    static final String EXTRA_CARD_ID = "card_id";

    private Theme t;
    private CardStore store;
    private AccessBackend backend;
    private AccessIdentity card;
    private final ExecutorService nfcExec = Executors.newSingleThreadExecutor();
    private volatile boolean nfcBusy = false;

    private FrameLayout previewBox;
    private LinearLayout actionBox;
    private TextView paramsText;
    private EditText nameIn, noteIn;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        t = Theme.of(this);
        Theme.applyEdgeToEdge(this, t);
        store = new CardStore(this);
        backend = new AccessBackend(this);

        String id = getIntent() == null ? "" : getIntent().getStringExtra(EXTRA_CARD_ID);
        card = store.findById(id);
        if (card == null) {
            finish();
            return;
        }

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(t.bg);

        // Pinned top bar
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

        TextView title = Theme.text(this, getString(R.string.card_detail_title), 24, t.onSurface, true);
        bar.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        View copyBtn = Theme.iconCircleButton(this, R.drawable.ic_copy, t.surface, t.onSurface, 40, "Copy", () -> {
            copy("LuminTap Card", card.name + " | " + card.summaryLine());
            toast(getString(R.string.toast_params_copied));
        });
        bar.addView(copyBtn);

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

        // Live Virtual Card Preview
        previewBox = new FrameLayout(this);
        LinearLayout.LayoutParams pvLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pvLp.bottomMargin = Theme.dp(this, 14);
        root.addView(previewBox, pvLp);

        // Primary Emulate / Stop button
        actionBox = new LinearLayout(this);
        actionBox.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams abLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        abLp.bottomMargin = Theme.dp(this, 18);
        root.addView(actionBox, abLp);

        // Section: Appearance Customization
        root.addView(sectionHeader(getString(R.string.detail_customize)));
        LinearLayout customCard = groupCard();
        customCard.setPadding(Theme.dp(this, 18), Theme.dp(this, 16), Theme.dp(this, 18), Theme.dp(this, 18));
        root.addView(customCard);

        customCard.addView(fieldLabel(getString(R.string.detail_name)));
        nameIn = inputField(getString(R.string.editor_name_hint), card.name);
        customCard.addView(nameIn, mb(14));

        customCard.addView(fieldLabel(getString(R.string.detail_theme)));
        HorizontalScrollView colorScroll = new HorizontalScrollView(this);
        colorScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout colorRow = new LinearLayout(this);
        colorRow.setOrientation(LinearLayout.HORIZONTAL);
        colorRow.setPadding(0, Theme.dp(this, 4), 0, Theme.dp(this, 14));
        colorScroll.addView(colorRow);
        customCard.addView(colorScroll);

        customCard.addView(fieldLabel(getString(R.string.detail_pattern)));
        LinearLayout patRow = new LinearLayout(this);
        patRow.setOrientation(LinearLayout.HORIZONTAL);
        patRow.setPadding(0, Theme.dp(this, 4), 0, Theme.dp(this, 14));
        customCard.addView(patRow);

        customCard.addView(fieldLabel(getString(R.string.detail_icon)));
        HorizontalScrollView iconScroll = new HorizontalScrollView(this);
        iconScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout iconRow = new LinearLayout(this);
        iconRow.setOrientation(LinearLayout.HORIZONTAL);
        iconRow.setPadding(0, Theme.dp(this, 4), 0, Theme.dp(this, 14));
        iconScroll.addView(iconRow);
        customCard.addView(iconScroll);

        customCard.addView(fieldLabel(getString(R.string.detail_note)));
        noteIn = inputField(getString(R.string.detail_note_hint), card.note);
        customCard.addView(noteIn);

        final Runnable[] renderSelectors = new Runnable[1];
        renderSelectors[0] = () -> {
            // Color swatches
            colorRow.removeAllViews();
            for (int i = 0; i < 8; i++) {
                final int idx = i;
                boolean sel = card.styleId == i;
                FrameLayout sw = new FrameLayout(this);
                int cStart = NativeCore.safeThemeStart(i);
                sw.setBackground(sel
                        ? Theme.roundedStroke(this, cStart, t.onSurface, 2.5f, 100)
                        : Theme.rounded(this, cStart, 100));
                if (sel) {
                    ImageView ck = new ImageView(this);
                    ck.setImageResource(R.drawable.ic_check);
                    ck.setColorFilter(Color.WHITE);
                    sw.addView(ck, new FrameLayout.LayoutParams(Theme.dp(this, 20), Theme.dp(this, 20), Gravity.CENTER));
                }
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Theme.dp(this, 38), Theme.dp(this, 38));
                lp.rightMargin = Theme.dp(this, 10);
                sw.setOnClickListener(v -> {
                    saveCardUpdate(card.name, card.uid, card.atqa, card.sak, card.note, idx, card.iconId, card.patternId);
                    renderSelectors[0].run();
                });
                colorRow.addView(sw, lp);
            }

            // Finish pattern pills
            patRow.removeAllViews();
            for (int i = 0; i < 4; i++) {
                final int idx = i;
                boolean sel = card.patternId == i;
                TextView p = Theme.text(this, Theme.patternName(this, i), 12.5f,
                        sel ? t.onPrimaryCont : t.onSurfaceVar, sel);
                p.setGravity(Gravity.CENTER);
                p.setBackground(Theme.rippleRounded(this, sel ? t.primaryCont : t.surface,
                        Theme.withAlpha(t.primary, 0x26), 14));
                p.setPadding(Theme.dp(this, 6), Theme.dp(this, 10), Theme.dp(this, 6), Theme.dp(this, 10));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (i < 3) lp.rightMargin = Theme.dp(this, 8);
                p.setOnClickListener(v -> {
                    saveCardUpdate(card.name, card.uid, card.atqa, card.sak, card.note, card.styleId, card.iconId, idx);
                    renderSelectors[0].run();
                });
                patRow.addView(p, lp);
            }

            // Category icons
            iconRow.removeAllViews();
            for (int i = 0; i < Theme.ICON_RES.length; i++) {
                final int idx = i;
                boolean sel = card.iconId == i;
                LinearLayout chip = new LinearLayout(this);
                chip.setOrientation(LinearLayout.VERTICAL);
                chip.setGravity(Gravity.CENTER);
                chip.setMinimumWidth(Theme.dp(this, 66));
                chip.setBackground(Theme.rippleRounded(this, sel ? t.primaryCont : t.surface,
                        Theme.withAlpha(t.primary, 0x26), 16));
                chip.setPadding(Theme.dp(this, 10), Theme.dp(this, 9), Theme.dp(this, 10), Theme.dp(this, 9));
                ImageView iv = new ImageView(this);
                iv.setImageResource(Theme.ICON_RES[i]);
                iv.setColorFilter(sel ? t.onPrimaryCont : t.onSurfaceVar);
                chip.addView(iv, new LinearLayout.LayoutParams(Theme.dp(this, 20), Theme.dp(this, 20)));
                TextView lbl = Theme.text(this, Theme.iconName(this, i), 11,
                        sel ? t.onPrimaryCont : t.onSurfaceVar, sel);
                lbl.setSingleLine(true);
                lbl.setGravity(Gravity.CENTER);
                lbl.setPadding(0, Theme.dp(this, 3), 0, 0);
                chip.addView(lbl, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.rightMargin = Theme.dp(this, 8);
                chip.setOnClickListener(v -> {
                    saveCardUpdate(card.name, card.uid, card.atqa, card.sak, card.note, card.styleId, idx, card.patternId);
                    renderSelectors[0].run();
                });
                iconRow.addView(chip, lp);
            }
        };

        TextWatcher tw = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                String nm = nameIn.getText().toString().trim();
                String nt = noteIn.getText().toString().trim();
                if (!nm.isEmpty()) {
                    saveCardUpdate(nm, card.uid, card.atqa, card.sak, nt, card.styleId, card.iconId, card.patternId);
                }
            }
        };
        nameIn.addTextChangedListener(tw);
        noteIn.addTextChangedListener(tw);

        // Section: NFC-A Parameters & Options
        root.addView(sectionHeader(getString(R.string.detail_params)));
        LinearLayout paramCard = groupCard();
        root.addView(paramCard);

        paramsText = Theme.text(this, "", 12.5f, t.onSurface, false);
        paramsText.setTypeface(Theme.mono());
        paramsText.setPadding(Theme.dp(this, 18), Theme.dp(this, 16), Theme.dp(this, 18), Theme.dp(this, 12));
        paramsText.setOnClickListener(v -> {
            copy("LuminTap UID", card.uidFormatted());
            toast(getString(R.string.toast_uid_copied, card.uidFormatted()));
        });
        paramCard.addView(paramsText);
        paramCard.addView(divider());

        // Edit hex params row
        paramCard.addView(actionRow(R.drawable.ic_edit, getString(R.string.detail_edit_hex), t.onSurface, () ->
                Theme.dialog(this).setTitle(R.string.identity_edit).setMessage(R.string.identity_warning)
                        .setNegativeButton(android.R.string.cancel, null)
                        .setPositiveButton(R.string.identity_unlock, (dialog, which) ->
                CardEditorDialog.show(this, getString(R.string.editor_edit_title), card, true, updated -> {
                    card = store.update(updated);
                    nameIn.setText(card.name);
                    noteIn.setText(card.note);
                    renderSelectors[0].run();
                    refreshPreviewAndActions();
                    StopReceiver.sendRefresh(this);
                    toast(getString(R.string.toast_updated, card.name));
                })).show()));
        paramCard.addView(divider());

        paramCard.addView(actionRow(R.drawable.ic_code, getString(R.string.detail_open_cipher), t.primary,
                () -> startActivity(new android.content.Intent(this, DiyToolboxActivity.class)
                        .putExtra(DiyToolboxActivity.EXTRA_CARD_ID, card.id))));
        paramCard.addView(divider());

        // Auto-wake switch row
        LinearLayout autoRow = new LinearLayout(this);
        autoRow.setOrientation(LinearLayout.HORIZONTAL);
        autoRow.setGravity(Gravity.CENTER_VERTICAL);
        autoRow.setPadding(Theme.dp(this, 16), Theme.dp(this, 12), Theme.dp(this, 14), Theme.dp(this, 12));
        ImageView aiv = new ImageView(this);
        aiv.setImageResource(R.drawable.ic_bolt);
        aiv.setColorFilter(t.primary);
        LinearLayout.LayoutParams ailp = new LinearLayout.LayoutParams(Theme.dp(this, 22), Theme.dp(this, 22));
        ailp.rightMargin = Theme.dp(this, 14);
        autoRow.addView(aiv, ailp);
        LinearLayout acol = new LinearLayout(this);
        acol.setOrientation(LinearLayout.VERTICAL);
        acol.addView(Theme.text(this, getString(R.string.detail_auto_wake), 15, t.onSurface, true));
        acol.addView(Theme.text(this, getString(R.string.detail_auto_wake_sub), 11.5f, t.onSurfaceVar, false));
        autoRow.addView(acol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Switch autoSw = new Switch(this);
        autoSw.setChecked(card.id.equals(store.getAutoCardId()));
        autoSw.setOnCheckedChangeListener((btn, checked) -> {
            store.setAutoCardId(checked ? card.id : "");
            FieldMonitorSvc.refreshNotification(this);
            refreshPreviewAndActions();
            StopReceiver.sendRefresh(this);
            toast(checked ? getString(R.string.toast_auto_set, card.name) : getString(R.string.toast_auto_clear));
        });
        autoRow.addView(autoSw);
        autoRow.setOnClickListener(v -> autoSw.toggle());
        paramCard.addView(autoRow);
        paramCard.addView(divider());

        // Delete card row
        paramCard.addView(actionRow(R.drawable.ic_delete, getString(R.string.detail_delete_card), t.error, () ->
                Theme.dialog(this)
                        .setTitle(getString(R.string.detail_delete_confirm_title))
                        .setMessage(getString(R.string.detail_delete_confirm_msg, card.name))
                        .setPositiveButton(getString(R.string.btn_delete), (d, w) -> {
                            boolean activeNow = isCurrentActive();
                            if (activeNow) nfcExec.execute(() -> backend.stopAndRestore());
                            store.delete(card.id);
                            FieldMonitorSvc.refreshNotification(this);
                            StopReceiver.sendRefresh(this);
                            toast(getString(R.string.toast_deleted, card.name));
                            finish();
                        })
                        .setNegativeButton(getString(R.string.btn_cancel), null)
                        .show()));

        setContentView(page);
        renderSelectors[0].run();
        refreshPreviewAndActions();
    }

    private boolean isCurrentActive() {
        AccessIdentity active = backend.getActiveIdentity();
        return active != null && active.sameHardware(card);
    }

    private void saveCardUpdate(String name, byte[] uid, byte[] atqa, int sak, String note,
                                int styleId, int iconId, int patternId) {
        card = store.update(new AccessIdentity(card.id, name, uid, atqa, sak, note, card.createdAt, styleId, iconId, patternId));
        if (isCurrentActive()) {
            // Update active visual metadata cleanly without dropping RF emulation
            getSharedPreferences("lumintap_backend", MODE_PRIVATE).edit()
                    .putString("active_name", card.name)
                    .putInt("active_style", card.styleId)
                    .putInt("active_icon", card.iconId)
                    .putInt("active_pattern", card.patternId)
                    .apply();
            Notifier.showActive(this, card);
        }
        Quick.refresh(this);
        FieldMonitorSvc.refreshNotification(this);
        StopReceiver.sendRefresh(this);
        refreshPreviewAndActions();
    }

    private void refreshPreviewAndActions() {
        boolean isActive = isCurrentActive();
        boolean isAuto = card.id.equals(store.getAutoCardId());
        boolean isCipher = store.hasDiyToolboxProfile(card.id);
        boolean hideUid = store.isUidHidden();

        previewBox.removeAllViews();
        previewBox.addView(new VirtualCardView(this, card, isActive, isAuto, hideUid, isCipher, null, null, null, null));

        actionBox.removeAllViews();
        View mainBtn = Theme.pillButton(
                this,
                getString(isActive ? R.string.btn_stop_emu : R.string.btn_start_emu),
                isActive ? R.drawable.ic_stop : R.drawable.ic_nfc,
                isActive ? t.errorCont : t.primary,
                isActive ? t.onErrorCont : t.onPrimary,
                0x33FFFFFF,
                this::toggleEmulation);
        actionBox.addView(mainBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Theme.dp(this, 52)));

        paramsText.setText(
                "UID       " + card.uidDisplay(hideUid)
                        + "\nATQA      " + card.atqaHex() + "   (SDD " + String.format("%02X", card.bitFrameSdd() & 0xFF)
                        + " · PLAT " + String.format("%02X", card.platformConfig() & 0xFF) + ")"
                        + "\nSAK       " + card.sakHex() + "   (" + card.chipLabel() + ")"
                        + "\nTYPE      " + (card.isLegacyTypeA() ? "Legacy Type-A" : "ISO-DEP / Type 4 capable")
        );
    }

    private void toggleEmulation() {
        if (nfcBusy) return;
        nfcBusy = true;
        boolean stop = isCurrentActive();
        toast(stop ? getString(R.string.toast_restoring) : getString(R.string.toast_starting, card.name));
        nfcExec.execute(() -> {
            android.nfc.NfcAdapter nfc = android.nfc.NfcAdapter.getDefaultAdapter(this);
            android.nfc.cardemulation.CardEmulation ce = nfc != null ? android.nfc.cardemulation.CardEmulation.getInstance(nfc) : null;
            android.content.ComponentName svc = new android.content.ComponentName(this, Card.class);
            AccessBackend.Result res;
            if (stop) {
                Card.diyToolboxActive = false;
                if (ce != null) try { ce.removeAidsForService(svc, "other"); } catch (Throwable ignored) {}
                res = backend.stopAndRestore();
            } else {
                res = backend.apply(card);
                CardStore.DiyToolboxProfile tp = store.getDiyToolboxProfile(card.id);
                if (res.ok && tp != null && ce != null) {
                    if (NativeCore.isLoaded()) {
                        NativeCore.configureDiyToolbox(tp.effectiveSectorKeys(), tp.payloads);
                    }
                    try {
                        ce.registerAidsForService(svc, "other", java.util.Collections.singletonList(Card.DIY_TOOLBOX_AID));
                        Card.diyToolboxActive = true;
                    } catch (Throwable ignored) {}
                }
            }
            StopReceiver.sendRefresh(this);
            runOnUiThread(() -> {
                nfcBusy = false;
                if (isFinishing() || isDestroyed()) return;
                toast(res.message);
                refreshPreviewAndActions();
            });
        });
    }

    private TextView sectionHeader(String s) {
        TextView tv = Theme.text(this, s, 12.5f, t.primary, true);
        tv.setPadding(Theme.dp(this, 8), Theme.dp(this, 8), 0, Theme.dp(this, 8));
        return tv;
    }

    private LinearLayout groupCard() {
        LinearLayout ll = new LinearLayout(this);
        ll.setOrientation(LinearLayout.VERTICAL);
        ll.setBackground(Theme.roundedStroke(this, t.surfaceLow, Theme.withAlpha(t.outlineVar, 100), 0.7f, 22));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Theme.dp(this, 12);
        ll.setLayoutParams(lp);
        return ll;
    }

    private View divider() {
        View d = new View(this);
        d.setBackgroundColor(Theme.withAlpha(t.outlineVar, 120));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Theme.dp(this, 0.7f)));
        lp.leftMargin = Theme.dp(this, 52);
        d.setLayoutParams(lp);
        return d;
    }

    private View actionRow(int iconRes, String label, int color, Runnable onClick) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(Theme.rippleRounded(this, Color.TRANSPARENT, Theme.withAlpha(color, 0x1A), 18));
        row.setPadding(Theme.dp(this, 16), Theme.dp(this, 14), Theme.dp(this, 16), Theme.dp(this, 14));
        ImageView iv = new ImageView(this);
        iv.setImageResource(iconRes);
        iv.setColorFilter(color);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(Theme.dp(this, 21), Theme.dp(this, 21));
        ilp.rightMargin = Theme.dp(this, 14);
        row.addView(iv, ilp);
        row.addView(Theme.text(this, label, 15, color, true));
        row.setOnClickListener(v -> onClick.run());
        return row;
    }

    private TextView fieldLabel(String s) {
        TextView tv = Theme.text(this, s, 11.5f, t.onSurfaceVar, true);
        tv.setPadding(Theme.dp(this, 2), 0, 0, Theme.dp(this, 5));
        return tv;
    }

    private EditText inputField(String hint, String value) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setHintTextColor(Theme.withAlpha(t.onSurfaceVar, 140));
        et.setText(value);
        et.setTextColor(t.onSurface);
        et.setTextSize(15);
        et.setInputType(InputType.TYPE_CLASS_TEXT);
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

    private void copy(String label, String text) {
        ClipboardManager cm = getSystemService(ClipboardManager.class);
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText(label, text));
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (card != null && store != null) {
            AccessIdentity reloaded = store.findById(card.id);
            if (reloaded != null) {
                card = reloaded;
                if (!nameIn.getText().toString().equals(card.name)) nameIn.setText(card.name);
                refreshPreviewAndActions();
            }
        }
    }

    @Override
    protected void onDestroy() {
        nfcExec.shutdown();
        super.onDestroy();
    }
}
