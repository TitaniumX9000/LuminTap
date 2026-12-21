package net.stellafield.lumintap;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.nfc.NdefMessage;
import android.nfc.NdefRecord;
import android.nfc.NfcAdapter;
import android.nfc.Tag;
import android.nfc.cardemulation.CardEmulation;
import android.nfc.tech.MifareClassic;
import android.nfc.tech.Ndef;
import android.nfc.tech.NfcA;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * LuminTap 1.1.0 — Material Design 3 Expressive NFC-A Access Card Wallet.
 *
 * - Powered by Rust core (`liblumintap_core.so` v1.1.0)
 * - Full Light/Dark dynamic theming (recreates cleanly on `uiMode` / `locale` change)
 * - System-following English (default) & Simplified Chinese (`values-zh`)
 * - Tap any saved card to open `CardDetailActivity` for full appearance customization
 * - Quick 1-tap Emulate/Stop pill directly on every card
 * - Built-in `DiyToolboxActivity` encrypted smartcard tool (SHA-256 · HMAC · CTR)
 * - Calm Standby launch by default (never auto-enters reader mode on restart)
 * - First-use prompt & Settings jump for Android's "Launch via NFC"
 */
public class Home extends Activity {
    static final String ACTION_STATE_CHANGED = "net.stellafield.lumintap.STATE_CHANGED";
    static final String ACTION_START_TYPE4 = "net.stellafield.lumintap.START_TYPE4";

    Theme t;
    NfcAdapter nfc;
    CardEmulation ce;
    ComponentName service;
    AccessBackend backend;
    CardStore store;

    FrameLayout frame;
    ScrollView scroll;
    LinearLayout root, heroCard, heroActions, bannerBox, scannedBox, walletList;
    PulseHeroView heroPulse;
    TextView statusPill, heroTitle, heroSub, heroMeta, sectionCount, snackbarText;
    LinearLayout snackbar;
    ImageView eyeIcon;

    boolean scanning, ready, hceActive, foregroundResumed;
    volatile boolean nfcBusy;
    int generation;
    AccessIdentity lastScanned;
    String lastScanHint = "";
    final ExecutorService nfcExec = Executors.newSingleThreadExecutor();

    final Runnable hideSnack = () -> {
        if (snackbar != null) {
            snackbar.animate().alpha(0f).translationY(Theme.dp(this, 24)).setDuration(180)
                    .withEndAction(() -> snackbar.setVisibility(View.GONE)).start();
        }
    };

    final BroadcastReceiver stateRx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            refreshUi();
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        NativeCore.ensureLoaded();
        t = Theme.of(this);
        Theme.applyEdgeToEdge(this, t);

        backend = new AccessBackend(this);
        store = new CardStore(this);
        Card.setCustomPayload(Type4.encodeTextFile("en", store.getNdefText()));
        nfc = NfcAdapter.getDefaultAdapter(this);
        if (nfc != null) {
            try { ce = CardEmulation.getInstance(nfc); } catch (UnsupportedOperationException | IllegalStateException ignored) { ce = null; }
            service = new ComponentName(this, Card.class);
        }
        ready = NativeCore.isLoaded() ? NativeCore.safeSelfTest() : Type4.test();

        buildLayout();

        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 3001);
        }

        IntentFilter filter = new IntentFilter(ACTION_STATE_CHANGED);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(stateRx, filter, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(stateRx, filter);

        handleIncomingIntent(getIntent());
        refreshUi();

        if (store.isAutoScanOnLaunch() && !backend.isActiveLocally() && !hceActive) {
            startReader();
        }
    }

    private void buildLayout() {
        frame = new FrameLayout(this);
        frame.setBackgroundColor(t.bg);

        scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Theme.dp(this, 20), Theme.dp(this, 48), Theme.dp(this, 20), Theme.dp(this, 96));
        scroll.addView(root);
        frame.addView(scroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        frame.setOnApplyWindowInsetsListener((v, insets) -> {
            int top = insets.getSystemWindowInsetTop();
            int bot = insets.getSystemWindowInsetBottom();
            root.setPadding(Theme.dp(this, 20), top + Theme.dp(this, 14),
                    Theme.dp(this, 20), bot + Theme.dp(this, 40));
            FrameLayout.LayoutParams snLp = (FrameLayout.LayoutParams) snackbar.getLayoutParams();
            snLp.bottomMargin = bot + Theme.dp(this, 20);
            snackbar.setLayoutParams(snLp);
            return insets;
        });

        // Top App Bar
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tLp.bottomMargin = Theme.dp(this, 18);
        root.addView(top, tLp);

        LinearLayout brandCol = new LinearLayout(this);
        brandCol.setOrientation(LinearLayout.VERTICAL);
        brandCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        top.addView(brandCol);

        TextView title = Theme.text(this, "LuminTap", 30, t.onSurface, true);
        title.setLetterSpacing(-0.02f);
        brandCol.addView(title);

        statusPill = Theme.text(this, getString(R.string.status_idle), 11.5f, t.onSurfaceVar, true);
        statusPill.setPadding(Theme.dp(this, 11), Theme.dp(this, 5), Theme.dp(this, 11), Theme.dp(this, 5));
        statusPill.setOnClickListener(v -> showStatusDetail());
        LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        spLp.rightMargin = Theme.dp(this, 6);
        top.addView(statusPill, spLp);

        LinearLayout eyeBtn = new LinearLayout(this);
        eyeBtn.setGravity(Gravity.CENTER);
        eyeBtn.setBackground(Theme.rippleRounded(this, t.surface, Theme.withAlpha(t.primary, 0x22), 100));
        eyeBtn.setContentDescription("Toggle UID mask");
        eyeBtn.setClickable(true);
        eyeBtn.setOnClickListener(v -> {
            boolean next = !store.isUidHidden();
            store.setUidHidden(next);
            updateEyeIcon();
            refreshUi();
            showSnack(getString(next ? R.string.toast_uid_hidden : R.string.toast_uid_shown));
        });
        eyeIcon = new ImageView(this);
        eyeIcon.setColorFilter(t.onSurfaceVar);
        eyeBtn.addView(eyeIcon, new LinearLayout.LayoutParams(Theme.dp(this, 20), Theme.dp(this, 20)));
        LinearLayout.LayoutParams ebLp = new LinearLayout.LayoutParams(Theme.dp(this, 40), Theme.dp(this, 40));
        ebLp.rightMargin = Theme.dp(this, 6);
        top.addView(eyeBtn, ebLp);
        updateEyeIcon();

        top.addView(Theme.iconCircleButton(
                this, R.drawable.ic_settings, t.surface, t.onSurface, 40, "Settings",
                () -> startActivity(new Intent(this, SettingsActivity.class))));

        // Hero Status Card
        heroCard = new LinearLayout(this);
        heroCard.setOrientation(LinearLayout.VERTICAL);
        heroCard.setPadding(Theme.dp(this, 22), Theme.dp(this, 20), Theme.dp(this, 20), Theme.dp(this, 20));
        heroCard.setElevation(Theme.dp(this, 1));
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hLp.bottomMargin = Theme.dp(this, 16);
        root.addView(heroCard, hLp);

        LinearLayout heroTop = new LinearLayout(this);
        heroTop.setOrientation(LinearLayout.HORIZONTAL);
        heroTop.setGravity(Gravity.CENTER_VERTICAL);
        heroCard.addView(heroTop);

        LinearLayout heroTextCol = new LinearLayout(this);
        heroTextCol.setOrientation(LinearLayout.VERTICAL);
        heroTextCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        heroTop.addView(heroTextCol);

        heroTitle = Theme.text(this, getString(R.string.hero_ready_title), 24, t.onSurface, true);
        heroTextCol.addView(heroTitle);

        heroSub = Theme.text(this, getString(R.string.hero_ready_sub), 13.5f, t.onSurfaceVar, false);
        heroSub.setPadding(0, Theme.dp(this, 4), Theme.dp(this, 8), Theme.dp(this, 2));
        heroTextCol.addView(heroSub);

        heroMeta = Theme.text(this, "", 11.5f, t.onSurfaceVar, true);
        heroMeta.setTypeface(Theme.mono());
        heroMeta.setMaxLines(2);
        heroMeta.setEllipsize(TextUtils.TruncateAt.END);
        heroMeta.setPadding(0, Theme.dp(this, 4), Theme.dp(this, 8), 0);
        heroMeta.setVisibility(View.GONE);
        heroTextCol.addView(heroMeta);

        heroPulse = new PulseHeroView(this);
        heroTop.addView(heroPulse, new LinearLayout.LayoutParams(Theme.dp(this, 64), Theme.dp(this, 64)));

        heroActions = new LinearLayout(this);
        heroActions.setOrientation(LinearLayout.HORIZONTAL);
        heroActions.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams haLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        haLp.topMargin = Theme.dp(this, 16);
        heroCard.addView(heroActions, haLp);

        // Contextual banner (Launch via NFC)
        bannerBox = new LinearLayout(this);
        bannerBox.setOrientation(LinearLayout.VERTICAL);
        bannerBox.setVisibility(View.GONE);
        LinearLayout.LayoutParams bnLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bnLp.bottomMargin = Theme.dp(this, 14);
        root.addView(bannerBox, bnLp);

        // Scanned card prompt
        scannedBox = new LinearLayout(this);
        scannedBox.setOrientation(LinearLayout.VERTICAL);
        scannedBox.setVisibility(View.GONE);
        LinearLayout.LayoutParams scLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        scLp.bottomMargin = Theme.dp(this, 18);
        root.addView(scannedBox, scLp);

        // Section header: My Cards
        LinearLayout secRow = new LinearLayout(this);
        secRow.setOrientation(LinearLayout.HORIZONTAL);
        secRow.setGravity(Gravity.CENTER_VERTICAL);
        secRow.setPadding(Theme.dp(this, 4), Theme.dp(this, 6), Theme.dp(this, 4), Theme.dp(this, 10));
        root.addView(secRow);

        TextView secTitle = Theme.text(this, getString(R.string.section_my_cards), 13.5f, t.primary, true);
        secRow.addView(secTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        sectionCount = Theme.text(this, "", 12, t.onSurfaceVar, true);
        secRow.addView(sectionCount);

        walletList = new LinearLayout(this);
        walletList.setOrientation(LinearLayout.VERTICAL);
        root.addView(walletList);

        // DIY Toolbox shortcut card
        LinearLayout diyToolboxRow = new LinearLayout(this);
        diyToolboxRow.setOrientation(LinearLayout.HORIZONTAL);
        diyToolboxRow.setGravity(Gravity.CENTER_VERTICAL);
        diyToolboxRow.setBackground(Theme.rippleBordered(this, t.surfaceLow, Theme.withAlpha(t.outlineVar, 120), 0.9f,
                Theme.withAlpha(t.primary, 0x22), 20));
        diyToolboxRow.setPadding(Theme.dp(this, 16), Theme.dp(this, 14), Theme.dp(this, 14), Theme.dp(this, 14));
        LinearLayout.LayoutParams diyToolboxLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        diyToolboxLp.topMargin = Theme.dp(this, 6);
        diyToolboxRow.setOnClickListener(v -> startActivity(new Intent(this, DiyToolboxActivity.class)));

        FrameLayout diyToolboxIconWrap = new FrameLayout(this);
        diyToolboxIconWrap.setBackground(Theme.rounded(this, t.tertiaryCont, 14));
        LinearLayout.LayoutParams tiwLp = new LinearLayout.LayoutParams(Theme.dp(this, 40), Theme.dp(this, 40));
        tiwLp.rightMargin = Theme.dp(this, 12);
        diyToolboxIconWrap.setLayoutParams(tiwLp);
        ImageView diyToolboxIv = new ImageView(this);
        diyToolboxIv.setImageResource(R.drawable.ic_lock);
        diyToolboxIv.setColorFilter(t.onTertiaryCont);
        diyToolboxIconWrap.addView(diyToolboxIv, new FrameLayout.LayoutParams(Theme.dp(this, 20), Theme.dp(this, 20), Gravity.CENTER));
        diyToolboxRow.addView(diyToolboxIconWrap);

        LinearLayout diyToolboxCol = new LinearLayout(this);
        diyToolboxCol.setOrientation(LinearLayout.VERTICAL);
        diyToolboxCol.addView(Theme.text(this, getString(R.string.diy_toolbox_banner_title), 14.5f, t.onSurface, true));
        diyToolboxRow.addView(diyToolboxCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        ImageView diyToolboxChev = new ImageView(this);
        diyToolboxChev.setImageResource(R.drawable.ic_chevron);
        diyToolboxChev.setColorFilter(t.onSurfaceVar);
        diyToolboxRow.addView(diyToolboxChev, new LinearLayout.LayoutParams(Theme.dp(this, 20), Theme.dp(this, 20)));
        root.addView(diyToolboxRow, diyToolboxLp);

        // Floating Snackbar
        snackbar = new LinearLayout(this);
        snackbar.setOrientation(LinearLayout.HORIZONTAL);
        snackbar.setGravity(Gravity.CENTER_VERTICAL);
        snackbar.setBackground(Theme.rounded(this, t.snackBg, 16));
        snackbar.setPadding(Theme.dp(this, 18), Theme.dp(this, 13), Theme.dp(this, 18), Theme.dp(this, 13));
        snackbar.setElevation(Theme.dp(this, 8));
        FrameLayout.LayoutParams snLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        snLp.setMargins(Theme.dp(this, 16), 0, Theme.dp(this, 16), Theme.dp(this, 24));
        snackbar.setVisibility(View.GONE);
        snackbarText = Theme.text(this, "", 13.5f, t.snackFg, true);
        snackbar.addView(snackbarText);
        frame.addView(snackbar, snLp);

        setContentView(frame);
    }

    private void updateEyeIcon() {
        if (eyeIcon != null) {
            eyeIcon.setImageResource(store.isUidHidden() ? R.drawable.ic_eye_off : R.drawable.ic_eye);
        }
    }

    private void showSnack(String msg) {
        if (snackbar == null) return;
        snackbar.removeCallbacks(hideSnack);
        snackbarText.setText(msg);
        snackbar.setVisibility(View.VISIBLE);
        snackbar.setAlpha(0f);
        snackbar.setTranslationY(Theme.dp(this, 24));
        snackbar.animate().alpha(1f).translationY(0f).setDuration(190).start();
        snackbar.postDelayed(hideSnack, 2600);
    }

    private void copyToClipboard(String label, String text, String toastMsg) {
        ClipboardManager cm = getSystemService(ClipboardManager.class);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText(label, text));
            showSnack(toastMsg);
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIncomingIntent(intent);
    }

    private void handleIncomingIntent(Intent intent) {
        if (intent == null) return;
        if (ACTION_START_TYPE4.equals(intent.getAction())) {
            Card.setCustomPayload(Type4.encodeTextFile("en", store.getNdefText()));
            startType4Hce();
            return;
        }
        if (!NfcAdapter.ACTION_TECH_DISCOVERED.equals(intent.getAction())) return;
        Tag tag = intent.getParcelableExtra(NfcAdapter.EXTRA_TAG);
        if (tag != null) processTag(tag);
    }

    private void maybePromptFirstRunPermissions() {
        if (!store.hasPromptedLaunchNfc()) {
            AccessBackend.TagLaunchState state = backend.checkTagLaunchState();
            if (state == AccessBackend.TagLaunchState.UNLISTED) {
                store.setPromptedLaunchNfc(true);
                SettingsActivity.offerTagLaunch(this, backend, this::refreshUi);
                return;
            }
            if (state == AccessBackend.TagLaunchState.DENIED && AccessBackend.canOpenLaunchViaNfcSettings(this)) {
                store.setPromptedLaunchNfc(true);
                Theme.dialog(this)
                        .setTitle(getString(R.string.dialog_launch_nfc_title))
                        .setMessage(getString(R.string.dialog_launch_nfc_msg))
                        .setPositiveButton(getString(R.string.btn_go_settings), (d, w) -> {
                            if (!AccessBackend.openLaunchViaNfcSettings(this)) {
                                showSnack(getString(R.string.toast_no_settings_page));
                            }
                        })
                        .setNegativeButton(getString(R.string.btn_not_now), null)
                        .show();
                return;
            }
        }
        maybePromptSchedulePerm();
    }

    private void maybePromptSchedulePerm() {
        if (store.hasPromptedSchedulePerm()) return;
        if (NfcScheduler.canScheduleExactAlarms(this) && backend.hasWriteSecureSettings()) {
            store.setPromptedSchedulePerm(true);
            return;
        }
        store.setPromptedSchedulePerm(true);
        Theme.dialog(this)
                .setTitle(getString(R.string.dialog_sched_perm_title))
                .setMessage(backend.hasWriteSecureSettings() ? R.string.ui_exact_only
                        : NfcScheduler.canScheduleExactAlarms(this) ? R.string.ui_secure_only
                        : R.string.dialog_sched_perm_msg)
                .setPositiveButton(getString(R.string.btn_go_settings), (d, w) -> {
                    if (!NfcScheduler.canScheduleExactAlarms(this)) {
                        NfcScheduler.openExactAlarmSettings(this);
                    } else {
                        startActivity(new Intent(this, SettingsActivity.class)
                                .putExtra(SettingsActivity.EXTRA_SCREEN, R.string.permissions_title));
                    }
                })
                .setNegativeButton(getString(R.string.btn_not_now), null)
                .show();
    }

    private void processTag(Tag tag) {
        Set<String> techSet = new LinkedHashSet<>();
        for (String n : tag.getTechList()) techSet.add(n.substring(n.lastIndexOf('.') + 1));
        byte[] uid = tag.getId();
        NfcA nfcA = NfcA.get(tag);
        byte[] atqa = nfcA != null ? nfcA.getAtqa() : null;
        int sak = nfcA != null ? (nfcA.getSak() & 0xFFFF) : -1;
        Ndef ndef = Ndef.get(tag);
        String text = decodeNdef(ndef == null ? null : ndef.getCachedNdefMessage());
        if (text != null) {
            byte[] msg = new NdefMessage(NdefRecord.createTextRecord("en", text)).toByteArray();
            byte[] bytes = new byte[msg.length + 2];
            bytes[1] = (byte) msg.length;
            System.arraycopy(msg, 0, bytes, 2, msg.length);
            Card.setCustomPayload(bytes);
        }
        if (uid != null && atqa != null && atqa.length == 2 && sak >= 0 && sak <= 255
                && (uid.length == 4 || uid.length == 7 || uid.length == 10)) {
            int autoStyle = Math.abs(uid[0]) % 8;
            String hint = buildScanHint(tag, uid);
            lastScanned = new AccessIdentity("scan", "NFC-A Card", uid, atqa, sak,
                    String.join(" · ", techSet), System.currentTimeMillis(), autoStyle, 0, 0);
            lastScanHint = hint;
            stopReader();
            renderScanned(lastScanned);
            refreshUi();
            showSnack(getString(R.string.scanned_header, lastScanned.chipLabel()));
        }
    }

    /** Lightweight, read-only check using standard default key. */
    private String buildScanHint(Tag tag, byte[] uid) {
        StringBuilder sb = new StringBuilder();
        if (NativeCore.safeIsRandomRidPrefix(uid)) {
            sb.append(getString(R.string.hint_random_rid_08));
        }
        MifareClassic mc = MifareClassic.get(tag);
        if (mc != null) {
            boolean anyLocked = false;
            boolean checked = false;
            try {
                mc.connect();
                int sectorsToCheck = Math.min(4, mc.getSectorCount());
                for (int s = 0; s < sectorsToCheck; s++) {
                    checked = true;
                    boolean ok = mc.authenticateSectorWithKeyA(s, MifareClassic.KEY_DEFAULT)
                            || mc.authenticateSectorWithKeyB(s, MifareClassic.KEY_DEFAULT);
                    if (!ok) {
                        anyLocked = true;
                        break;
                    }
                }
            } catch (Throwable ignored) {
                // Skip silently if tag moved away before probe finished
            } finally {
                try { mc.close(); } catch (Throwable ignored) {}
            }
            if (checked) {
                if (sb.length() > 0) sb.append("\n\n");
                sb.append(getString(anyLocked ? R.string.hint_m1_encrypted : R.string.hint_m1_default_key));
            }
        }
        return sb.toString();
    }

    private void renderScanned(AccessIdentity id) {
        scannedBox.removeAllViews();
        scannedBox.setVisibility(View.VISIBLE);
        scannedBox.setBackground(Theme.roundedStroke(this, t.surfaceHigh, Theme.withAlpha(t.primary, 90), 1.2f, 24));
        scannedBox.setPadding(Theme.dp(this, 18), Theme.dp(this, 16), Theme.dp(this, 18), Theme.dp(this, 16));

        LinearLayout hdr = new LinearLayout(this);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        scannedBox.addView(hdr);

        TextView badge = Theme.text(this, getString(R.string.scanned_header, id.chipLabel()), 12, t.primary, true);
        hdr.addView(badge, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView dismiss = Theme.text(this, getString(R.string.btn_close), 12, t.onSurfaceVar, true);
        dismiss.setPadding(Theme.dp(this, 8), Theme.dp(this, 2), 0, Theme.dp(this, 2));
        dismiss.setOnClickListener(v -> {
            scannedBox.setVisibility(View.GONE);
            lastScanned = null;
        });
        hdr.addView(dismiss);

        TextView spec = Theme.text(this, id.summaryLine(), 14.5f, t.onSurface, true);
        spec.setTypeface(Theme.mono());
        spec.setPadding(0, Theme.dp(this, 8), 0, Theme.dp(this, 2));
        scannedBox.addView(spec);

        if (!id.note.isEmpty()) {
            scannedBox.addView(Theme.text(this, id.note, 12, t.onSurfaceVar, false));
        }

        if (lastScanHint != null && !lastScanHint.isEmpty()) {
            TextView hintTv = Theme.text(this, lastScanHint, 12, t.onWarnCont, false);
            hintTv.setBackground(Theme.rounded(this, t.warnCont, 14));
            hintTv.setPadding(Theme.dp(this, 12), Theme.dp(this, 10), Theme.dp(this, 12), Theme.dp(this, 10));
            hintTv.setLineSpacing(Theme.dp(this, 2), 1f);
            LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            hlp.topMargin = Theme.dp(this, 10);
            scannedBox.addView(hintTv, hlp);
        }

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rLp.topMargin = Theme.dp(this, 14);
        scannedBox.addView(row, rLp);

        View save = Theme.pillButton(this, getString(R.string.btn_save_card), R.drawable.ic_check,
                t.primary, t.onPrimary, 0x33FFFFFF, () ->
                        CardEditorDialog.show(this, getString(R.string.editor_save_title), id, false, saved -> {
                            store.save(saved.name, saved.uid, saved.atqa, saved.sak, saved.note,
                                    saved.styleId, saved.iconId, saved.patternId);
                            scannedBox.setVisibility(View.GONE);
                            lastScanned = null;
                            refreshUi();
                            showSnack(getString(R.string.toast_saved, saved.name));
                        }));
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        sLp.rightMargin = Theme.dp(this, 8);
        row.addView(save, sLp);

        View emu = Theme.pillButton(this, getString(R.string.btn_emulate_now), R.drawable.ic_nfc,
                t.primaryCont, t.onPrimaryCont, Theme.withAlpha(t.primary, 0x26), () -> applyAccessCard(id));
        row.addView(emu, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        View edit = Theme.pillButton(this, getString(R.string.detail_open_cipher), R.drawable.ic_edit,
                t.surface, t.primary, Theme.withAlpha(t.primary, 0x20), () ->
                        startActivityForResult(DiyToolboxActivity.fromScan(this, id), 801));
        LinearLayout.LayoutParams editLp = new LinearLayout.LayoutParams(-1, -2);
        editLp.topMargin = Theme.dp(this, 8);
        scannedBox.addView(edit, editLp);
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == 801 && result == RESULT_OK) {
            lastScanned = null;
            scannedBox.setVisibility(View.GONE);
            refreshUi();
        }
    }

    private void onHeroAction() {
        if (backend.isActiveLocally()) {
            stopAccessEmulation();
        } else if (Card.diyToolboxActive) {
            Card.diyToolboxActive = false;
            if (ce != null && service != null) {
                try { ce.removeAidsForService(service, "other"); } catch (Throwable ignored) {}
            }
            refreshUi();
        } else if (hceActive) {
            stopType4Hce();
            refreshUi();
        } else if (scanning) {
            stopReader();
            refreshUi();
        } else {
            startReader();
        }
    }

    private void showStatusDetail() {
        AccessBackend.Capability cap = backend.checkCapability();
        String engine = NativeCore.isLoaded() ? ("Rust Core " + NativeCore.safeVersion()) : "Java fallback";
        if (cap == AccessBackend.Capability.READY) {
            showSnack(backend.apiFlavorLabel() + " · " + engine);
        } else if (cap == AccessBackend.Capability.NO_PERMISSION) {
            showSnack(getString(R.string.hero_no_perm_sub));
        } else if (cap == AccessBackend.Capability.NFC_OFF) {
            showSnack(getString(R.string.hero_nfc_off_title));
        } else {
            showSnack(getString(R.string.hero_readonly_hint));
        }
    }

    private void refreshUi() {
        AccessBackend.Capability cap = backend.checkCapability();
        AccessIdentity active = backend.getActiveIdentity();
        boolean hideUid = store.isUidHidden();
        heroSub.setVisibility(View.VISIBLE);
        heroActions.removeAllViews();
        bannerBox.removeAllViews();
        bannerBox.setVisibility(View.GONE);

        if (active != null) {
            int cStart = NativeCore.safeThemeStart(active.styleId);
            int cAccent = NativeCore.safeThemeAccent(active.styleId);
            statusPill.setText(getString(R.string.status_emulating));
            statusPill.setTextColor(Theme.blend(cStart, Color.BLACK, 0.4f));
            statusPill.setBackground(Theme.rounded(this, cAccent, 100));

            heroCard.setBackground(Theme.rounded(this, Theme.blend(cStart, 0xFF0A1412, 0.25f), 28));
            heroTitle.setText(active.name);
            heroTitle.setTextColor(Color.WHITE);
            heroSub.setText(getString(R.string.hero_emu_sub));
            heroSub.setTextColor(0xDDFFFFFF);
            heroMeta.setVisibility(View.VISIBLE);
            heroMeta.setText(active.uidDisplay(hideUid) + " · " + active.chipLabel());
            heroMeta.setTextColor(cAccent);
            heroPulse.setState(PulseHeroView.Mode.EMULATING, cAccent);

            heroActions.addView(Theme.pillButton(this, getString(R.string.btn_stop_emu), R.drawable.ic_stop,
                    cAccent, Theme.blend(cStart, Color.BLACK, 0.45f), 0x33000000, this::stopAccessEmulation));
        } else if (Card.diyToolboxActive) {
            statusPill.setText(getString(R.string.status_diy_toolbox));
            statusPill.setTextColor(t.onTertiaryCont);
            statusPill.setBackground(Theme.rounded(this, t.tertiaryCont, 100));

            heroCard.setBackground(Theme.rounded(this, t.tertiaryCont, 28));
            heroTitle.setText(getString(R.string.hero_diy_toolbox_title));
            heroTitle.setTextColor(t.onTertiaryCont);
            heroSub.setText("AID " + Card.DIY_TOOLBOX_AID);
            heroSub.setTextColor(Theme.withAlpha(t.onTertiaryCont, 210));
            heroMeta.setVisibility(View.GONE);
            heroPulse.setState(PulseHeroView.Mode.EMULATING, t.onTertiaryCont);

            heroActions.addView(Theme.pillButton(this, getString(R.string.diy_toolbox_btn_hce_stop), R.drawable.ic_stop,
                    t.onTertiaryCont, t.tertiaryCont, 0x33000000, this::onHeroAction));
        } else if (hceActive) {
            statusPill.setText(getString(R.string.status_type4));
            statusPill.setTextColor(t.onPrimaryCont);
            statusPill.setBackground(Theme.rounded(this, t.primaryCont, 100));

            heroCard.setBackground(Theme.rounded(this, t.surfaceHigh, 28));
            heroTitle.setText(getString(R.string.hero_type4_title));
            heroTitle.setTextColor(t.onSurface);
            heroSub.setText("APDU " + Card.commands + "  ·  Reads " + Card.reads);
            heroSub.setTextColor(t.onSurfaceVar);
            heroMeta.setVisibility(View.VISIBLE);
            heroMeta.setText("AID " + Type4.AID + " · " + store.getNdefText());
            heroMeta.setTextColor(t.primary);
            heroPulse.setState(PulseHeroView.Mode.EMULATING, t.primary);

            heroActions.addView(Theme.pillButton(this, getString(R.string.btn_exit_test), R.drawable.ic_stop,
                    t.primary, t.onPrimary, 0x33FFFFFF, this::onHeroAction));
        } else if (cap == AccessBackend.Capability.NFC_OFF || cap == AccessBackend.Capability.NO_PERMISSION) {
            boolean nfcOff = cap == AccessBackend.Capability.NFC_OFF;
            statusPill.setText(getString(nfcOff ? R.string.status_nfc_off : R.string.status_no_perm));
            statusPill.setTextColor(t.onWarnCont);
            statusPill.setBackground(Theme.rounded(this, t.warnCont, 100));

            heroCard.setBackground(Theme.rounded(this, t.warnCont, 28));
            heroTitle.setText(getString(nfcOff ? R.string.hero_nfc_off_title : R.string.hero_no_perm_title));
            heroTitle.setTextColor(t.onWarnCont);
            heroSub.setText(getString(nfcOff ? R.string.hero_nfc_off_sub : R.string.hero_no_perm_sub));
            heroSub.setTextColor(t.onWarnCont);
            heroMeta.setVisibility(View.GONE);
            heroPulse.setState(PulseHeroView.Mode.WARNING, t.onWarnCont);

            if (nfcOff) {
                heroActions.addView(Theme.pillButton(this, getString(R.string.btn_open_nfc), R.drawable.ic_settings,
                        t.onWarnCont, t.warnCont, 0x22FFFFFF,
                        () -> NfcPages.open(this)));
            } else {
                boolean shizukuRun = ShizukuGrant.isRunning(this);
                if (shizukuRun) {
                    View grantBtn = Theme.pillButton(this, getString(R.string.btn_grant_shizuku), R.drawable.ic_bolt,
                            t.onWarnCont, t.warnCont, 0x22FFFFFF,
                            () -> ShizukuGrant.grantWriteSecureSettings(this, (ok, detail) -> runOnUiThread(() -> {
                                if (isFinishing() || isDestroyed()) return;
                                if (ok) {
                                    showSnack(getString(R.string.toast_shizuku_granted));
                                } else if ("Requested Shizuku permission".equals(detail)) {
                                    showSnack(getString(R.string.toast_shizuku_requested));
                                } else {
                                    showSnack(getString(R.string.toast_shizuku_failed, detail));
                                }
                                refreshUi();
                            })));
                    LinearLayout.LayoutParams gLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    gLp.rightMargin = Theme.dp(this, 8);
                    heroActions.addView(grantBtn, gLp);
                } else {
                    View copy = Theme.pillButton(this, getString(R.string.btn_copy_adb), R.drawable.ic_copy,
                            t.onWarnCont, t.warnCont, 0x22FFFFFF,
                            () -> copyToClipboard("LuminTap ADB Grant", AccessBackend.ADB_GRANT_CMD,
                                    getString(R.string.toast_adb_copied)));
                    LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    cLp.rightMargin = Theme.dp(this, 8);
                    heroActions.addView(copy, cLp);
                }
                heroActions.addView(Theme.pillButton(this, getString(R.string.btn_recheck), R.drawable.ic_restore,
                        Theme.withAlpha(t.onWarnCont, 32), t.onWarnCont, 0x22FFFFFF, this::refreshUi));
            }
        } else {
            statusPill.setText(getString(scanning ? R.string.status_reading : R.string.status_idle));
            statusPill.setTextColor(scanning ? t.onPrimaryCont : t.onSurfaceVar);
            statusPill.setBackground(Theme.rounded(this, scanning ? t.primaryCont : t.surfaceHigh, 100));

            heroCard.setBackground(Theme.rounded(this, scanning ? t.primaryCont : t.surface, 28));
            heroTitle.setText(getString(scanning ? R.string.hero_scanning_title : R.string.hero_ready_title));
            heroTitle.setTextColor(scanning ? t.onPrimaryCont : t.onSurface);
            heroSub.setVisibility(View.GONE);
            heroSub.setTextColor(scanning ? t.onPrimaryCont : t.onSurfaceVar);
            if (cap != AccessBackend.Capability.READY) {
                heroMeta.setVisibility(View.VISIBLE);
                heroMeta.setText(getString(R.string.hero_readonly_hint));
                heroMeta.setTextColor(t.error);
            } else if (FieldMonitorSvc.running) {
                heroMeta.setVisibility(View.VISIBLE);
                heroMeta.setText(getString(R.string.hero_auto_hint, store.getAutoRevertSeconds()));
                heroMeta.setTextColor(scanning ? t.onPrimaryCont : t.primary);
            } else {
                heroMeta.setVisibility(View.GONE);
            }
            heroPulse.setState(scanning ? PulseHeroView.Mode.SCANNING : PulseHeroView.Mode.IDLE, t.primary);

            View primaryBtn = Theme.pillButton(this,
                    getString(scanning ? R.string.btn_stop_read : R.string.btn_start_read),
                    scanning ? R.drawable.ic_stop : R.drawable.ic_nfc,
                    scanning ? t.surfaceLow : t.primary,
                    scanning ? t.onSurface : t.onPrimary,
                    scanning ? Theme.withAlpha(t.onSurface, 0x1F) : 0x33FFFFFF,
                    this::onHeroAction);
            LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            pLp.rightMargin = Theme.dp(this, 10);
            heroActions.addView(primaryBtn, pLp);

            if (!scanning) {
                heroActions.addView(Theme.pillButton(this, getString(R.string.btn_add_manual), R.drawable.ic_add,
                        t.surfaceLow, t.onSurface, Theme.withAlpha(t.primary, 0x22),
                        () -> CardEditorDialog.show(this, getString(R.string.editor_new_title), null, true, saved -> {
                            store.save(saved.name, saved.uid, saved.atqa, saved.sak, saved.note,
                                    saved.styleId, saved.iconId, saved.patternId);
                            refreshUi();
                            showSnack(getString(R.string.toast_saved, saved.name));
                        })));
            }
        }

        if (backend.checkTagLaunchState() == AccessBackend.TagLaunchState.DENIED) {
            bannerBox.setVisibility(View.VISIBLE);
            bannerBox.setBackground(Theme.rounded(this, t.tertiaryCont, 20));
            bannerBox.setPadding(Theme.dp(this, 16), Theme.dp(this, 12), Theme.dp(this, 14), Theme.dp(this, 12));
            LinearLayout bRow = new LinearLayout(this);
            bRow.setOrientation(LinearLayout.HORIZONTAL);
            bRow.setGravity(Gravity.CENTER_VERTICAL);
            bannerBox.addView(bRow);

            LinearLayout bText = new LinearLayout(this);
            bText.setOrientation(LinearLayout.VERTICAL);
            bText.addView(Theme.text(this, getString(R.string.banner_launch_nfc_title), 13.5f, t.onTertiaryCont, true));
            bText.addView(Theme.text(this, getString(R.string.banner_launch_nfc_sub), 11.5f,
                    Theme.withAlpha(t.onTertiaryCont, 200), false));
            bRow.addView(bText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView go = Theme.text(this, getString(R.string.btn_enable), 13, t.tertiaryCont, true);
            go.setBackground(Theme.rippleRounded(this, t.onTertiaryCont, 0x22FFFFFF, 100));
            go.setPadding(Theme.dp(this, 14), Theme.dp(this, 7), Theme.dp(this, 14), Theme.dp(this, 7));
            go.setOnClickListener(v -> AccessBackend.openLaunchViaNfcSettings(this));
            bRow.addView(go);
        }

        renderWallet();
    }

    private void renderWallet() {
        walletList.removeAllViews();
        List<AccessIdentity> cards = store.list();
        AccessIdentity active = backend.getActiveIdentity();
        String autoId = store.getAutoCardId();
        boolean hideUid = store.isUidHidden();

        sectionCount.setText(cards.isEmpty() ? "" : getString(R.string.card_count_fmt, cards.size()));

        if (cards.isEmpty()) {
            LinearLayout empty = new LinearLayout(this);
            empty.setOrientation(LinearLayout.VERTICAL);
            empty.setGravity(Gravity.CENTER_HORIZONTAL);
            empty.setBackground(Theme.roundedStroke(this, t.surfaceLow, t.outlineVar, 1f, 24));
            empty.setPadding(Theme.dp(this, 24), Theme.dp(this, 30), Theme.dp(this, 24), Theme.dp(this, 28));

            ImageView iv = new ImageView(this);
            iv.setImageResource(R.drawable.ic_cat_card);
            iv.setColorFilter(Theme.withAlpha(t.primary, 180));
            empty.addView(iv, new LinearLayout.LayoutParams(Theme.dp(this, 36), Theme.dp(this, 36)));

            TextView et = Theme.text(this, getString(R.string.empty_title), 16, t.onSurface, true);
            et.setPadding(0, Theme.dp(this, 10), 0, Theme.dp(this, 4));
            empty.addView(et);
            walletList.addView(empty);
            return;
        }

        for (AccessIdentity c : cards) {
            boolean isCurrent = active != null && active.sameHardware(c);
            boolean isAuto = c.id.equals(autoId);
            boolean isCipher = store.hasDiyToolboxProfile(c.id);
            VirtualCardView vcv = new VirtualCardView(
                    this, c, isCurrent, isAuto, hideUid, isCipher,
                    // Tapping card body opens full CardDetailActivity for customization!
                    () -> {
                        Intent i = new Intent(this, CardDetailActivity.class)
                                .putExtra(CardDetailActivity.EXTRA_CARD_ID, c.id);
                        startActivity(i);
                    },
                    null,
                    () -> copyToClipboard("LuminTap UID", c.uidFormatted(),
                            getString(R.string.toast_uid_copied, c.uidFormatted())),
                    // Right-side mini pill gives instant 1-tap Emulate / Stop!
                    () -> {
                        if (isCurrent) stopAccessEmulation();
                        else applyAccessCard(c);
                    }
            );
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = Theme.dp(this, 14);
            walletList.addView(vcv, lp);
        }
    }

    private void enableFgDispatch() {
        if (!foregroundResumed || nfc == null || !nfc.isEnabled() || scanning || hceActive) return;
        try {
            Intent intent = new Intent(this, getClass()).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
            int flags = Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0;
            PendingIntent pi = PendingIntent.getActivity(this, 0, intent, flags);
            IntentFilter[] filters = new IntentFilter[]{new IntentFilter(NfcAdapter.ACTION_TECH_DISCOVERED)};
            String[][] techLists = new String[][]{
                new String[]{NfcA.class.getName()},
                new String[]{MifareClassic.class.getName()},
                new String[]{android.nfc.tech.IsoDep.class.getName()}
            };
            nfc.enableForegroundDispatch(this, pi, filters, techLists);
        } catch (Throwable ignored) {}
    }

    private void disableFgDispatch() {
        if (nfc == null) return;
        try { nfc.disableForegroundDispatch(this); } catch (Throwable ignored) {}
    }

    private void stopReader() {
        generation++;
        if (scanning && nfc != null) {
            try { nfc.disableReaderMode(this); } catch (Throwable ignored) {}
            scanning = false;
        }
        enableFgDispatch();
    }

    private void stopType4Hce() {
        hceActive = false;
        Card.active = false;
        if (ce != null && service != null) {
            try { ce.removeAidsForService(service, "other"); } catch (Throwable ignored) {}
        }
    }

    private void startReader() {
        stopType4Hce();
        disableFgDispatch();
        generation++;
        if (scanning && nfc != null) {
            try { nfc.disableReaderMode(this); } catch (Throwable ignored) {}
            scanning = false;
        }
        if (nfc == null || !nfc.isEnabled()) {
            enableFgDispatch();
            refreshUi();
            return;
        }
        int current = generation;
        scanning = true;
        nfc.enableReaderMode(this, tag -> runOnUiThread(() -> {
            if (!scanning || generation != current) return;
            processTag(tag);
        }), NfcAdapter.FLAG_READER_NFC_A | NfcAdapter.FLAG_READER_NFC_B
                | NfcAdapter.FLAG_READER_NFC_F | NfcAdapter.FLAG_READER_NFC_V, null);
        refreshUi();
    }

    private void applyAccessCard(AccessIdentity id) {
        if (nfcBusy) return;
        nfcBusy = true;
        stopReader();
        stopType4Hce();
        scannedBox.setVisibility(View.GONE);
        showSnack(getString(R.string.toast_starting, id.name));
        nfcExec.execute(() -> {
            AccessBackend.Result res = backend.apply(id);
            // If this card carries a multi-protocol encrypted diyToolbox profile, activate its HCE AID too!
            CardStore.DiyToolboxProfile tp = store.getDiyToolboxProfile(id.id);
            if (res.ok && tp != null && ce != null && service != null) {
                if (NativeCore.isLoaded()) {
                    NativeCore.configureDiyToolbox(tp.effectiveSectorKeys(), tp.payloads);
                }
                try {
                    ce.registerAidsForService(service, "other", Collections.singletonList(Card.DIY_TOOLBOX_AID));
                    Card.diyToolboxActive = true;
                } catch (Throwable ignored) {}
            } else if (res.ok && Card.diyToolboxActive && ce != null && service != null) {
                Card.diyToolboxActive = false;
                try { ce.removeAidsForService(service, "other"); } catch (Throwable ignored) {}
            }
            runOnUiThread(() -> {
                nfcBusy = false;
                if (isFinishing() || isDestroyed()) return;
                showSnack(res.message);
                refreshUi();
            });
        });
    }

    private void stopAccessEmulation() {
        if (nfcBusy) return;
        nfcBusy = true;
        stopReader();
        stopType4Hce();
        showSnack(getString(R.string.toast_restoring));
        nfcExec.execute(() -> {
            Card.diyToolboxActive = false;
            if (ce != null && service != null) {
                try { ce.removeAidsForService(service, "other"); } catch (Throwable ignored) {}
            }
            AccessBackend.Result res = backend.stopAndRestore();
            runOnUiThread(() -> {
                nfcBusy = false;
                if (isFinishing() || isDestroyed()) return;
                showSnack(res.message);
                refreshUi();
            });
        });
    }

    private void startType4Hce() {
        if (ce == null) { showSnack(getString(R.string.toast_type4_fail)); return; }
        if (!ready || nfc == null || !nfc.isEnabled() || nfcBusy) return;
        stopReader();
        Runnable register = () -> {
            hceActive = ce.registerAidsForService(service, "other", Collections.singletonList(Type4.AID));
            if (!hceActive) {
                showSnack(getString(R.string.toast_type4_fail));
                refreshUi();
                return;
            }
            Card.active = true;
            showSnack(getString(R.string.toast_type4_on));
            refreshUi();
        };
        if (backend.isActiveLocally()) {
            nfcBusy = true;
            nfcExec.execute(() -> {
                backend.stopAndRestore();
                runOnUiThread(() -> {
                    nfcBusy = false;
                    if (!isFinishing() && !isDestroyed()) register.run();
                });
            });
        } else {
            register.run();
        }
    }

    static String decodeNdef(NdefMessage m) {
        if (m == null || m.getRecords().length != 1) return null;
        NdefRecord r = m.getRecords()[0];
        byte[] p = r.getPayload();
        if (r.getTnf() != 1 || !Arrays.equals(r.getType(), NdefRecord.RTD_TEXT) || p.length < 2) return null;
        if (NativeCore.isLoaded()) {
            String s = NativeCore.decodeNdefText(p);
            return s == null || s.isEmpty() ? null : s;
        }
        int start = 1 + (p[0] & 63);
        if (start >= p.length) return null;
        return new String(p, start, p.length - start,
                (p[0] & 128) == 0 ? java.nio.charset.StandardCharsets.UTF_8 : java.nio.charset.StandardCharsets.UTF_16);
    }

    @Override
    protected void onResume() {
        super.onResume();
        foregroundResumed = true;
        if (Intent.ACTION_MAIN.equals(getIntent().getAction())) maybePromptFirstRunPermissions();
        if (store.isAutoEnabled() && !FieldMonitorSvc.running && !FieldMonitorSvc.starting
                && store.findById(store.getAutoCardId()) != null
                && backend.checkCapability() == AccessBackend.Capability.READY) {
            FieldMonitorSvc.start(this);
        }
        updateEyeIcon();
        refreshUi();
        enableFgDispatch();
    }

    @Override
    protected void onPause() {
        foregroundResumed = false;
        disableFgDispatch();
        stopReader();
        if (hceActive) stopType4Hce();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        try { unregisterReceiver(stateRx); } catch (Throwable ignored) {}
        nfcExec.shutdown();
        super.onDestroy();
    }
}
