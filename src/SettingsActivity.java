package net.stellafield.lumintap;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.StatusBarManager;
import android.app.role.RoleManager;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import java.util.List;

/**
 * Full-screen Material Design 3 grouped Settings page (English & Chinese).
 *
 * Fixes the Auto-Wake switch double-tap bug by using `store.isAutoEnabled()`
 * immediately as the switch state while listening to `Home.ACTION_STATE_CHANGED`
 * broadcasts from `FieldMonitorSvc` once registration completes.
 */
public class SettingsActivity extends Activity {
    static final String EXTRA_SCREEN = "settings_screen";
    private int screen;
    private Theme t;
    private AccessBackend backend;
    private CardStore store;
    private LinearLayout content;

    private final BroadcastReceiver stateRx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (content != null) render();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        t = Theme.of(this);
        Theme.applyEdgeToEdge(this, t);
        backend = new AccessBackend(this);
        store = new CardStore(this);

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(t.bg);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(t.bg);
        bar.setPadding(Theme.dp(this, 18), Theme.dp(this, 44), Theme.dp(this, 18), Theme.dp(this, 12));
        page.addView(bar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        View back = Theme.iconCircleButton(this, R.drawable.ic_back, t.surface, t.onSurface, 42, "Back", this::finish);
        LinearLayout.LayoutParams bkLp = new LinearLayout.LayoutParams(Theme.dp(this, 42), Theme.dp(this, 42));
        bkLp.rightMargin = Theme.dp(this, 12);
        bar.addView(back, bkLp);

        screen = getIntent().getIntExtra(EXTRA_SCREEN, R.string.settings_title);
        bar.addView(Theme.text(this, getString(screen), 26, t.onSurface, true));

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Theme.dp(this, 18), Theme.dp(this, 4), Theme.dp(this, 18), Theme.dp(this, 40));
        scroll.addView(root);
        page.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        page.setOnApplyWindowInsetsListener((v, insets) -> {
            bar.setPadding(Theme.dp(this, 18), insets.getSystemWindowInsetTop() + Theme.dp(this, 10),
                    Theme.dp(this, 18), Theme.dp(this, 10));
            root.setPadding(Theme.dp(this, 18), Theme.dp(this, 4),
                    Theme.dp(this, 18), insets.getSystemWindowInsetBottom() + Theme.dp(this, 36));
            return insets;
        });

        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        root.addView(content);

        IntentFilter filter = new IntentFilter(Home.ACTION_STATE_CHANGED);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(stateRx, filter, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(stateRx, filter);

        setContentView(page);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (content != null) render();
    }

    @Override
    protected void onDestroy() {
        try { unregisterReceiver(stateRx); } catch (Throwable ignored) {}
        super.onDestroy();
    }

    private void render() {
        content.removeAllViews();
        if (screen == R.string.permissions_title) renderPermissions();
        else if (screen == R.string.set_sec_about) renderAbout();
        else if (screen == R.string.set_sec_tools) renderTools();
        else if (screen == R.string.set_sec_quick) renderQuick();
        else if (screen == R.string.set_auto_toggle) renderAuto();
        else if (screen == R.string.set_sec_schedule) renderSchedule();
        else renderMain();
    }

    private void openScreen(int title) {
        startActivity(new Intent(this, SettingsActivity.class).putExtra(EXTRA_SCREEN, title));
    }

    private boolean notificationsAllowed() {
        return getSystemService(android.app.NotificationManager.class).areNotificationsEnabled();
    }

    private String version() {
        try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; }
        catch (PackageManager.NameNotFoundException ignored) { return "—"; }
    }

    private void renderMain() {
        LinearLayout g3 = createGroupCard();
        addAutoSwitch(g3, true, () -> openScreen(R.string.set_auto_toggle));
        addScheduleSwitch(g3, true, () -> openScreen(R.string.set_sec_schedule));
        addSwitchRow(g3, R.drawable.ic_nfc, getString(R.string.set_auto_scan),
                getString(R.string.set_auto_scan_sub),
                store.isAutoScanOnLaunch(), false, (sw, subTv, checked) -> store.setAutoScanOnLaunch(checked));

        addSectionHeader(getString(R.string.settings_preferences));
        LinearLayout gSched = createGroupCard();
        addSwitchRow(gSched, R.drawable.ic_eye_off, getString(R.string.set_hide_uid),
                getString(R.string.set_hide_uid_sub),
                store.isUidHidden(), false, (sw, subTv, checked) -> {
                    store.setUidHidden(checked);
                    StopReceiver.sendRefresh(this);
                });

        addSectionHeader(getString(R.string.settings_manage));
        LinearLayout menu = createGroupCard();
        addPermissionSummary(menu);
        addNavRow(menu, R.drawable.ic_tile, getString(R.string.set_sec_quick), null,
                null, 0, 0, true, () -> openScreen(R.string.set_sec_quick));
        addNavRow(menu, R.drawable.ic_code, getString(R.string.set_sec_tools), null,
                null, 0, 0, true, () -> openScreen(R.string.set_sec_tools));
        addNavRow(menu, R.drawable.ic_info, getString(R.string.set_sec_about), null,
                version(), t.surfaceHigh, t.onSurface, false, () -> openScreen(R.string.set_sec_about));

    }

    private String autoSummary(AccessIdentity card, Runnable details) {
        return details == null ? getString(R.string.set_auto_sub_card, card.name)
                : card.name + " · " + getString(R.string.seconds_fmt, store.getAutoRevertSeconds());
    }

    private void addAutoSwitch(LinearLayout g3, boolean divider, Runnable details) {
        boolean desiredOn = store.isAutoEnabled();
        AccessIdentity autoCard = store.findById(store.getAutoCardId());

        String autoSub = autoCard != null
                ? autoSummary(autoCard, details)
                : getString(R.string.set_auto_sub_empty);
        if (desiredOn && FieldMonitorSvc.starting && !FieldMonitorSvc.running) {
            autoSub = autoSub + "  ·  " + getString(R.string.badge_starting);
        }

        addSwitchRow(g3, R.drawable.ic_bolt, getString(R.string.set_auto_toggle),
                autoSub, desiredOn, divider, details, (sw, subTv, checked) -> {
                    if (checked) {
                        if (autoCard == null) {
                            sw.setChecked(false);
                            pickAutoCard();
                            return;
                        }
                        if (backend.checkCapability() != AccessBackend.Capability.READY) {
                            toast(getString(R.string.toast_need_nfc_perm));
                            sw.setChecked(false);
                            return;
                        }
                        store.setAutoEnabled(true);
                        FieldMonitorSvc.start(this);
                        AccessIdentity cur = store.findById(store.getAutoCardId());
                        if (cur != null) {
                            subTv.setText(autoSummary(cur, details)
                                    + "  ·  " + getString(R.string.badge_starting));
                        }
                        toast(getString(R.string.toast_auto_on));
                    } else {
                        store.setAutoEnabled(false);
                        FieldMonitorSvc.stop(this);
                        AccessIdentity cur = store.findById(store.getAutoCardId());
                        subTv.setText(cur != null
                                ? autoSummary(cur, details)
                                : getString(R.string.set_auto_sub_empty));
                        toast(getString(R.string.toast_auto_off));
                    }
                });

    }

    private void renderAuto() {
        LinearLayout gSched = createGroupCard();
        addAutoSwitch(gSched, true, null);
        AccessIdentity selected = store.findById(store.getAutoCardId());
        addNavRow(gSched, R.drawable.ic_cat_card, getString(R.string.auto_default),
                selected == null ? getString(R.string.set_auto_sub_empty) : selected.name,
                null, 0, 0, true, this::pickAutoCard);
        addNavRow(gSched, R.drawable.ic_restore, getString(R.string.set_auto_timeout),
                null,
                getString(R.string.seconds_fmt, store.getAutoRevertSeconds()),
                t.primaryCont, t.onPrimaryCont, true, this::pickTimeout);

        addSwitchRow(gSched, R.drawable.ic_vibrate, getString(R.string.set_auto_haptic),
                getString(R.string.set_auto_haptic_sub),
                store.isAutoHaptic(), false, (sw, subTv, checked) -> store.setAutoHaptic(checked));

    }

    private void pickAutoCard() {
        List<AccessIdentity> cards = store.list();
        if (cards.isEmpty()) {
            toast(getString(R.string.toast_need_card));
            return;
        }
        int selected = -1;
        String[] names = new String[cards.size()];
        for (int i = 0; i < cards.size(); i++) {
            names[i] = cards.get(i).name;
            if (cards.get(i).id.equals(store.getAutoCardId())) selected = i;
        }
        Theme.dialog(this).setTitle(R.string.auto_default)
                .setSingleChoiceItems(names, selected, (d, index) -> {
                    store.setAutoCardId(cards.get(index).id);
                    FieldMonitorSvc.refreshNotification(this);
                    d.dismiss();
                    render();
                }).setNegativeButton(R.string.btn_cancel, null).show();
    }

    private String scheduleSummary() {
        NfcPlan plan = store.schedule();
        if (!plan.usable()) return getString(R.string.schedule_add);
        if (!store.isScheduleEnabled()) {
            if (plan.windows.size() > 1) return getString(R.string.schedule_count, plan.windows.size());
            return windowLabel(plan.windows.get(0));
        }
        java.time.ZonedDateTime next = plan.next(java.time.ZonedDateTime.now());
        if (next == null) return getString(R.string.set_sched_sub_off);
        return getString(plan.offAt(next) ? R.string.set_sched_next_off : R.string.set_sched_next_on,
                NfcScheduler.formatMin(next.getHour() * 60 + next.getMinute()));
    }

    private String windowLabel(NfcPlan.Window w) {
        return NfcScheduler.formatMin(w.off) + " → " + NfcScheduler.formatMin(w.on);
    }

    private void addScheduleSwitch(LinearLayout group, boolean divider, Runnable details) {
        addSwitchRow(group, R.drawable.ic_restore, getString(R.string.set_sched_enable),
                scheduleSummary(), store.isScheduleEnabled(), divider, details, (sw, label, checked) -> {
                    if (checked && !store.schedule().usable()) {
                        sw.setChecked(false);
                        editWindow(-1);
                        return;
                    }
                    if (checked && !backend.hasWriteSecureSettings()) {
                        sw.setChecked(false);
                        toast(getString(R.string.toast_need_nfc_perm));
                        return;
                    }
                    store.setScheduleEnabled(checked);
                    NfcScheduler.reschedule(this);
                    label.setText(scheduleSummary());
                    toast(getString(checked ? R.string.toast_sched_on : R.string.toast_sched_off));
                });
    }

    private void renderSchedule() {
        LinearLayout group = createGroupCard();
        addScheduleSwitch(group, true, null);
        addInfoRow(group, R.drawable.ic_nfc, getString(R.string.schedule_daily),
                getString(R.string.schedule_explain), false);
        addSectionHeader(getString(R.string.schedule_windows));
        LinearLayout windows = createGroupCard();
        List<NfcPlan.Window> entries = store.schedule().windows;
        for (int i = 0; i < entries.size(); i++) {
            int index = i;
            NfcPlan.Window w = entries.get(i);
            addNavRow(windows, R.drawable.ic_restore, windowLabel(w),
                    w.off > w.on ? getString(R.string.schedule_overnight) : null,
                    null, 0, 0, true, () -> editWindow(index));
        }
        addNavRow(windows, R.drawable.ic_add, getString(R.string.schedule_add), null,
                null, 0, 0, false, () -> editWindow(-1));
    }

    private void addPermissionSummary(LinearLayout menu) {
        AccessBackend.TagLaunchState launch = backend.checkTagLaunchState();
        boolean write = backend.hasWriteSecureSettings();
        boolean exact = NfcScheduler.canScheduleExactAlarms(this);
        boolean notifications = notificationsAllowed();
        boolean complete = write && exact && notifications
                && (launch == AccessBackend.TagLaunchState.ALLOWED || launch == AccessBackend.TagLaunchState.UNSUPPORTED);
        AccessBackend.Capability cap = backend.checkCapability();
        java.util.ArrayList<String> features = new java.util.ArrayList<>();
        if (cap == AccessBackend.Capability.NO_NFC) features.add(getString(R.string.set_sec_tools));
        else {
            features.add(getString(cap == AccessBackend.Capability.NFC_OFF ? R.string.hero_nfc_off_title : R.string.feature_scan));
            if (cap == AccessBackend.Capability.READY) features.add(getString(R.string.set_auto_toggle));
            if (write) features.add(getString(exact ? R.string.feature_exact : R.string.set_sec_schedule));
            if (cap != AccessBackend.Capability.NFC_OFF && launch == AccessBackend.TagLaunchState.ALLOWED)
                features.add(getString(R.string.set_launch_nfc));
        }
        addNavRow(menu, R.drawable.ic_shield, getString(R.string.permissions_title),
                String.join(" · ", features), getString(complete ? R.string.permissions_ok : R.string.permissions_partial),
                complete ? t.okCont : t.warnCont, complete ? t.onOkCont : t.onWarnCont, true,
                () -> openScreen(R.string.permissions_title));
    }

    static void offerTagLaunch(android.app.Activity activity, AccessBackend backend, Runnable refresh) {
        Theme.dialog(activity)
                .setTitle(R.string.dialog_launch_nfc_title)
                .setMessage(R.string.launch_register_info)
                .setNegativeButton(R.string.btn_not_now, null)
                .setPositiveButton(R.string.launch_register, (dialog, which) -> {
                    boolean ok = backend.registerTagLaunch();
                    android.widget.Toast.makeText(activity, ok ? R.string.launch_registered
                            : R.string.set_launch_nfc_sub, android.widget.Toast.LENGTH_LONG).show();
                    refresh.run();
                }).show();
    }

    private void renderPermissions() {
        LinearLayout g1 = createGroupCard();

        AccessBackend.TagLaunchState launchState = backend.checkTagLaunchState();
        boolean missing = launchState == AccessBackend.TagLaunchState.UNLISTED;
        String launchBadge = missing ? getString(R.string.launch_unlisted) : launchState == AccessBackend.TagLaunchState.ALLOWED ? getString(R.string.badge_allowed)
                : (launchState == AccessBackend.TagLaunchState.DENIED ? getString(R.string.badge_denied)
                : getString(launchState == AccessBackend.TagLaunchState.UNKNOWN
                        ? R.string.badge_launch_unknown : R.string.badge_unsupported));
        int launchBg = launchState == AccessBackend.TagLaunchState.ALLOWED ? t.okCont
                : (launchState == AccessBackend.TagLaunchState.DENIED ? t.warnCont : t.surfaceHigh);
        int launchFg = launchState == AccessBackend.TagLaunchState.ALLOWED ? t.onOkCont
                : (launchState == AccessBackend.TagLaunchState.DENIED ? t.onWarnCont : t.onSurfaceVar);
        addNavRow(g1, R.drawable.ic_nfc, getString(R.string.set_launch_nfc),
                getString(missing ? R.string.launch_register_info
                        : launchState == AccessBackend.TagLaunchState.ALLOWED
                        ? R.string.launch_allowed_sub : R.string.set_launch_nfc_sub),
                launchBadge, launchBg, launchFg, true, () -> {
                    if (missing) {
                        offerTagLaunch(this, backend, this::render);
                        return;
                    }
                    if (!AccessBackend.openLaunchViaNfcSettings(this)) {
                        toast(getString(R.string.toast_no_settings_page));
                    }
                });

        boolean secureOk = backend.hasWriteSecureSettings();
        boolean shizukuInst = !secureOk && ShizukuGrant.isInstalled(this);
        boolean shizukuRun = shizukuInst && ShizukuGrant.isRunning(this);

        addNavRow(g1, R.drawable.ic_shield, getString(R.string.set_write_secure),
                getString(secureOk ? R.string.set_write_secure_ok
                        : (shizukuRun ? R.string.set_shizuku_grant_now : R.string.set_write_secure_no)),
                getString(secureOk ? R.string.badge_granted : R.string.badge_needed),
                secureOk ? t.okCont : t.warnCont,
                secureOk ? t.onOkCont : t.onWarnCont,
                true, () -> {
                    if (!secureOk && shizukuRun) {
                        runShizukuGrant();
                    } else {
                        copy("LuminTap ADB Grant", AccessBackend.ADB_GRANT_CMD);
                        toast(getString(R.string.toast_adb_copied));
                    }
                });

        if (!secureOk) addShizukuGrant(g1, shizukuInst, shizukuRun);

        boolean notifOk = notificationsAllowed();
        addNavRow(g1, R.drawable.ic_bell, getString(R.string.set_notif),
                getString(R.string.set_notif_sub),
                getString(notifOk ? R.string.badge_on : R.string.badge_off),
                notifOk ? t.okCont : t.surfaceHigh,
                notifOk ? t.onOkCont : t.onSurfaceVar,
                true, () -> startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName())));

        addNavRow(g1, R.drawable.ic_settings, getString(R.string.set_sys_nfc),
                getString(R.string.set_sys_nfc_sub),
                null, 0, 0, true,
                () -> NfcPages.open(this));

        boolean exactOk = NfcScheduler.canScheduleExactAlarms(this);
        addNavRow(g1, R.drawable.ic_bell, getString(R.string.set_sched_alarm_perm),
                getString(exactOk ? R.string.set_sched_alarm_ok : R.string.set_sched_alarm_no),
                getString(exactOk ? R.string.badge_granted : R.string.badge_needed),
                exactOk ? t.okCont : t.warnCont,
                exactOk ? t.onOkCont : t.onWarnCont,
                false, () -> NfcScheduler.openExactAlarmSettings(this));

    }

    private void addShizukuGrant(LinearLayout g1, boolean shizukuInst, boolean shizukuRun) {
        boolean shizukuAuth = shizukuRun && ShizukuGrant.isPermissionGranted(this);
        String shizukuSub;
        String shizukuBadge;
        int shizukuBg;
        int shizukuFg;
        if (shizukuAuth) {
            shizukuSub = getString(R.string.set_shizuku_grant_now);
            shizukuBadge = getString(R.string.badge_grant);
            shizukuBg = t.primaryCont;
            shizukuFg = t.onPrimaryCont;
        } else if (shizukuRun) {
            shizukuSub = getString(R.string.set_shizuku_need_auth);
            shizukuBadge = getString(R.string.badge_authorize);
            shizukuBg = t.warnCont;
            shizukuFg = t.onWarnCont;
        } else if (shizukuInst) {
            shizukuSub = getString(R.string.set_shizuku_stopped);
            shizukuBadge = getString(R.string.badge_stopped);
            shizukuBg = t.surfaceHigh;
            shizukuFg = t.onSurfaceVar;
        } else {
            shizukuSub = getString(R.string.set_shizuku_missing);
            shizukuBadge = getString(R.string.badge_unsupported);
            shizukuBg = t.surfaceHigh;
            shizukuFg = t.onSurfaceVar;
        }
        addNavRow(g1, R.drawable.ic_bolt, getString(R.string.set_shizuku),
                shizukuSub, shizukuBadge, shizukuBg, shizukuFg, true, () -> {
                    if (shizukuRun && !shizukuAuth) {
                        if (ShizukuGrant.requestPermission(this, ShizukuGrant.REQ_CODE_SECURE_SETTINGS)) {
                            toast(getString(R.string.toast_shizuku_requested));
                        } else {
                            toast(getString(R.string.toast_shizuku_failed, "IPC"));
                        }
                    } else if (shizukuRun) {
                        runShizukuGrant();
                    } else if (shizukuInst) {
                        if (!ShizukuGrant.openShizuku(this)) {
                            copy("LuminTap ADB Grant", AccessBackend.ADB_GRANT_CMD);
                            toast(getString(R.string.toast_adb_copied));
                        }
                    } else {
                        copy("LuminTap ADB Grant", AccessBackend.ADB_GRANT_CMD);
                        toast(getString(R.string.toast_adb_copied));
                    }
                });

    }

    private void renderQuick() {
        LinearLayout g2 = createGroupCard();

        boolean walletHeld = isWalletRoleHeld();
        addNavRow(g2, R.drawable.ic_wallet, getString(R.string.set_wallet_role),
                getString(R.string.set_wallet_role_sub),
                getString(walletHeld ? R.string.badge_set : R.string.badge_unset),
                walletHeld ? t.primaryCont : t.surfaceHigh,
                walletHeld ? t.onPrimaryCont : t.onSurfaceVar,
                true, this::requestWalletRole);

        addNavRow(g2, R.drawable.ic_tile, getString(R.string.set_qs_tile),
                getString(R.string.set_qs_tile_sub),
                null, 0, 0, false, this::addQsTile);

    }

    private void renderTools() {
        LinearLayout g5 = createGroupCard();

        addNavRow(g5, R.drawable.ic_lock, getString(R.string.set_diy_toolbox_lab),
                getString(R.string.set_diy_toolbox_lab_sub),
                null, 0, 0, true,
                () -> startActivity(new Intent(this, DiyToolboxActivity.class)));

        addNavRow(g5, R.drawable.ic_upload, getString(R.string.set_export),
                getString(R.string.set_export_sub),
                null, 0, 0, true, () -> {
                    String json = store.exportJson();
                    copy("LuminTap Backup JSON", json);
                    Theme.dialog(this)
                            .setTitle(getString(R.string.toast_export_title))
                            .setMessage(getString(R.string.toast_export_msg, store.list().size()))
                            .setPositiveButton(getString(R.string.btn_ok), null)
                            .show();
                });

        addNavRow(g5, R.drawable.ic_download, getString(R.string.set_import),
                getString(R.string.set_import_sub),
                null, 0, 0, true, this::showImportDialog);

        addNavRow(g5, R.drawable.ic_code, getString(R.string.set_type4),
                getString(R.string.set_type4_sub, store.getNdefText()),
                null, 0, 0, true, this::showType4Dialog);

        addNavRow(g5, R.drawable.ic_restore, getString(R.string.set_force_restore),
                getString(R.string.set_force_restore_sub),
                null, 0, 0, false, () -> new Thread(() -> {
                    AccessBackend.Result res = backend.stopAndRestore();
                    StopReceiver.sendRefresh(this);
                    runOnUiThread(() -> toast(res.message));
                }, "LuminTapRestore").start());

    }

    private void renderAbout() {
        LinearLayout g6 = createGroupCard();
        boolean nativeOk = NativeCore.isLoaded();
        String coreDesc = nativeOk
                ? ("liblumintap_core.so v" + NativeCore.safeVersion() + " · " + (NativeCore.safeSelfTest() ? "OK" : "ERR"))
                : "Java fallback mode";
        String appVer = version();
        addInfoRow(g6, R.drawable.ic_info, "LuminTap " + appVer, coreDesc, true);
        addInfoRow(g6, R.drawable.ic_restore, getString(R.string.set_sec_schedule),
                getString(R.string.schedule_explain), true);
        addInfoRow(g6, R.drawable.ic_shield, getString(R.string.set_about_api),
                backend.apiFlavorLabel() +  " · "
                        + Build.DEVICE + " (Android " + Build.VERSION.RELEASE + ")", true);
        addNavRow(g6, R.drawable.ic_copy, getString(R.string.set_compat_report),
                getString(R.string.set_compat_report_sub),
                null, 0, 0, true, () -> {
                    copy("LuminTap Compatibility Report", backend.buildCompatibilityReport());
                    toast(getString(R.string.toast_compat_copied));
                });
        final String installed = appVer;
        addNavRow(g6, R.drawable.ic_restore, getString(R.string.update_check), getString(R.string.update_network_hint),
                null, 0, 0, true, () -> checkUpdate(installed));
        addNavRow(g6, R.drawable.ic_download, getString(R.string.release_page), "GitHub Releases",
                null, 0, 0, true, () -> openProject("releases"));
        addNavRow(g6, R.drawable.ic_code, getString(R.string.issue_page), "GitHub Issues",
                null, 0, 0, true, () -> openProject("issues"));
        addInfoRow(g6, R.drawable.ic_code, getString(R.string.set_about_license),
                getString(R.string.set_about_license_sub), false);
    }

    private boolean checkingUpdate;

    private void checkUpdate(String installed) {
        if (checkingUpdate) return;
        checkingUpdate = true;
        toast(getString(R.string.update_wait));
        new Thread(() -> {
            String tag = null;
            String problem = "";
            java.net.HttpURLConnection http = null;
            try {
                http = (java.net.HttpURLConnection) new java.net.URL(
                        "https://api.github.com/repos/TitaniumX9000/LuminTap/releases/latest").openConnection();
                http.setRequestProperty("User-Agent", "LuminTap/" + installed);
                http.setRequestProperty("Accept", "application/vnd.github+json");
                http.setConnectTimeout(8000);
                http.setReadTimeout(8000);
                int status = http.getResponseCode();
                problem = "API · HTTP " + status;
                if (status == 200) {
                    try (android.util.JsonReader reader = new android.util.JsonReader(
                            new java.io.InputStreamReader(http.getInputStream(), java.nio.charset.StandardCharsets.UTF_8))) {
                        reader.beginObject();
                        while (reader.hasNext()) {
                            if ("tag_name".equals(reader.nextName())) {
                                String candidate = reader.nextString();
                                ReleaseVersion.compareVersions(candidate, installed);
                                tag = candidate;
                                break;
                            }
                            reader.skipValue();
                        }
                    }
                }
            } catch (Exception failure) {
                problem = "API · " + failure.getClass().getSimpleName();
                tag = null;
            } finally {
                if (http != null) http.disconnect();
            }
            if (tag == null) {
                // GitHub's public release redirect also works when the API is rate limited.
                java.net.HttpURLConnection redirect = null;
                try {
                    String base = "https://github.com/TitaniumX9000/LuminTap/releases/";
                    redirect = (java.net.HttpURLConnection) new java.net.URL(base + "latest").openConnection();
                    redirect.setInstanceFollowRedirects(false);
                    redirect.setConnectTimeout(8000);
                    redirect.setReadTimeout(8000);
                    int code = redirect.getResponseCode();
                    problem += "\nGitHub · HTTP " + code;
                    String location = redirect.getHeaderField("Location");
                    if (code >= 300 && code < 400 && location != null && location.startsWith(base + "tag/")) {
                        String candidate = location.substring((base + "tag/").length());
                        ReleaseVersion.compareVersions(candidate, installed);
                        tag = candidate;
                    }
                } catch (Exception failure) {
                    problem += "\nGitHub · " + failure.getClass().getSimpleName();
                    tag = null;
                } finally {
                    if (redirect != null) redirect.disconnect();
                }
            }
            String latest = tag;
            String diagnostic = problem;
            runOnUiThread(() -> {
                checkingUpdate = false;
                if (isFinishing() || isDestroyed()) return;
                int title = latest == null ? R.string.update_failed :
                        ReleaseVersion.compareVersions(latest, installed) > 0 ? R.string.update_found : R.string.update_current;
                AlertDialog.Builder result = Theme.dialog(this).setTitle(title)
                        .setMessage(latest == null ? getString(diagnostic.contains("UnknownHostException")
                                ? R.string.update_dns : R.string.update_retry) :
                                getString(R.string.update_versions, installed, latest))
                        .setNegativeButton(android.R.string.cancel, null)
                        .setPositiveButton(R.string.release_page, (d, w) -> openProject(
                                latest == null ? "releases" : "releases/tag/" + latest.trim()));
                if (latest == null) result.setNeutralButton(R.string.btn_go_settings, (d, w) -> {
                    Intent details = new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            android.net.Uri.parse("package:" + getPackageName()));
                    try { startActivity(details); }
                    catch (android.content.ActivityNotFoundException e) { toast(getString(R.string.toast_no_settings_page)); }
                });
                result.show();
            });
        }, "GitHubRelease").start();
    }

    private void openProject(String page) {
        String url = "https://github.com/TitaniumX9000/LuminTap/" + page;
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)));
        } catch (android.content.ActivityNotFoundException | SecurityException e) {
            copy("GitHub", url);
            toast(getString(R.string.link_copied));
        }
    }

    private void addSectionHeader(String title) {
        TextView tv = Theme.text(this, title, 12.5f, t.primary, true);
        tv.setPadding(Theme.dp(this, 8), Theme.dp(this, 16), 0, Theme.dp(this, 8));
        content.addView(tv);
    }

    private LinearLayout createGroupCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Theme.rounded(this, t.surfaceLow, 24));
        content.addView(card, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return card;
    }

    private void addDivider(LinearLayout group) {
        View div = new View(this);
        div.setBackgroundColor(Theme.withAlpha(t.outlineVar, 120));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Theme.dp(this, 0.7f)));
        lp.leftMargin = Theme.dp(this, 56);
        group.addView(div, lp);
    }

    private void addNavRow(LinearLayout group, int iconRes, String title, String sub,
                           String badge, int badgeBg, int badgeFg, boolean divider, Runnable onClick) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(Theme.rippleRounded(this, Color.TRANSPARENT, Theme.withAlpha(t.primary, 0x1A), 20));
        row.setPadding(Theme.dp(this, 16), Theme.dp(this, 14), Theme.dp(this, 14), Theme.dp(this, 14));
        row.setOnClickListener(v -> onClick.run());

        ImageView iv = new ImageView(this);
        iv.setImageResource(iconRes);
        iv.setColorFilter(t.primary);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(Theme.dp(this, 22), Theme.dp(this, 22));
        ilp.rightMargin = Theme.dp(this, 16);
        row.addView(iv, ilp);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(Theme.text(this, title, 15.5f, t.onSurface, true));
        TextView st = Theme.text(this, sub, 12, t.onSurfaceVar, false);
        st.setPadding(0, Theme.dp(this, 2), 0, 0);
        if (sub != null && !sub.isEmpty()) col.addView(st);
        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (badge != null) {
            TextView b = Theme.text(this, badge, 11.5f, badgeFg, true);
            b.setBackground(Theme.rounded(this, badgeBg, 100));
            b.setPadding(Theme.dp(this, 10), Theme.dp(this, 4), Theme.dp(this, 10), Theme.dp(this, 4));
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            blp.leftMargin = Theme.dp(this, 8);
            row.addView(b, blp);
        }

        ImageView chev = new ImageView(this);
        chev.setImageResource(R.drawable.ic_chevron);
        chev.setColorFilter(Theme.withAlpha(t.onSurfaceVar, 160));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(Theme.dp(this, 20), Theme.dp(this, 20));
        clp.leftMargin = Theme.dp(this, 4);
        row.addView(chev, clp);

        group.addView(row);
        if (divider) addDivider(group);
    }

    interface SwitchCallback { void onChange(Switch sw, TextView subTv, boolean checked); }

    private void addSwitchRow(LinearLayout group, int iconRes, String title, String sub,
                              boolean checked, boolean divider, SwitchCallback cb) {
        addSwitchRow(group, iconRes, title, sub, checked, divider, null, cb);
    }

    private void addSwitchRow(LinearLayout group, int iconRes, String title, String sub,
                              boolean checked, boolean divider, Runnable details, SwitchCallback cb) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Theme.dp(this, 16), Theme.dp(this, 13), Theme.dp(this, 14), Theme.dp(this, 13));

        ImageView iv = new ImageView(this);
        iv.setImageResource(iconRes);
        iv.setColorFilter(t.primary);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(Theme.dp(this, 22), Theme.dp(this, 22));
        ilp.rightMargin = Theme.dp(this, 16);
        row.addView(iv, ilp);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(Theme.text(this, title, 15.5f, t.onSurface, true));
        TextView st = Theme.text(this, sub, 12, t.onSurfaceVar, false);
        st.setPadding(0, Theme.dp(this, 2), 0, 0);
        col.addView(st);
        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Switch sw = new Switch(this);
        sw.setChecked(checked);
        sw.setContentDescription(title);
        sw.setOnCheckedChangeListener((button, value) -> {
            if (button.getTag() == Boolean.TRUE) return;
            button.setTag(Boolean.TRUE);
            try { cb.onChange(sw, st, value); }
            finally { button.setTag(null); }
        });
        if (details != null) {
            ImageView arrow = new ImageView(this);
            arrow.setImageResource(R.drawable.ic_chevron);
            arrow.setColorFilter(t.onSurfaceVar);
            row.addView(arrow, Theme.dp(this, 20), Theme.dp(this, 20));
            View separator = new View(this);
            separator.setBackgroundColor(t.surfaceHigh);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Theme.dp(this, 1), Theme.dp(this, 28));
            lp.setMargins(Theme.dp(this, 10), 0, Theme.dp(this, 10), 0);
            row.addView(separator, lp);
        }
        row.addView(sw);
        row.setOnClickListener(v -> {
            if (details != null) details.run();
            else sw.toggle();
        });

        group.addView(row);
        if (divider) addDivider(group);
    }

    private void addInfoRow(LinearLayout group, int iconRes, String title, String sub, boolean divider) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Theme.dp(this, 16), Theme.dp(this, 14), Theme.dp(this, 16), Theme.dp(this, 14));

        ImageView iv = new ImageView(this);
        iv.setImageResource(iconRes);
        iv.setColorFilter(t.primary);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(Theme.dp(this, 22), Theme.dp(this, 22));
        ilp.rightMargin = Theme.dp(this, 16);
        row.addView(iv, ilp);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(Theme.text(this, title, 15, t.onSurface, true));
        TextView st = Theme.text(this, sub, 12, t.onSurfaceVar, false);
        st.setPadding(0, Theme.dp(this, 2), 0, 0);
        col.addView(st);
        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        group.addView(row);
        if (divider) addDivider(group);
    }

    private void editWindow(int index) {
        List<NfcPlan.Window> entries = store.schedule().windows;
        if (index >= entries.size()) return;
        NfcPlan.Window old = index < 0 ? new NfcPlan.Window(entries.isEmpty() ? 1380 : 750,
                entries.isEmpty() ? 420 : 810) : entries.get(index);
        int[] times = {old.off, old.on};
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < 2; i++) {
            int field = i;
            int label = i == 0 ? R.string.set_sched_off_time : R.string.set_sched_on_time;
            TextView line = Theme.text(this, "", 16, t.primary, true);
            int pad = Theme.dp(this, 20);
            line.setPadding(pad, pad, pad, pad);
            Runnable update = () -> line.setText(getString(label) + "    " + NfcScheduler.formatMin(times[field]));
            update.run();
            line.setOnClickListener(v -> new android.app.TimePickerDialog(this, (picker, h, m) -> {
                times[field] = h * 60 + m;
                update.run();
            }, times[field] / 60, times[field] % 60, true).show());
            panel.addView(line);
        }
        AlertDialog.Builder builder = Theme.dialog(this).setTitle(R.string.schedule_windows)
                .setView(panel).setNegativeButton(R.string.btn_cancel, null)
                .setPositiveButton(R.string.btn_save, null);
        if (index >= 0) builder.setNeutralButton(R.string.btn_delete, (d, which) -> {
            entries.remove(index);
            saveWindows(new NfcPlan(entries));
        });
        AlertDialog dialog = builder.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (times[0] == times[1]) {
                toast(getString(R.string.toast_sched_same));
                return;
            }
            List<NfcPlan.Window> draft = new java.util.ArrayList<>(entries);
            NfcPlan.Window window = new NfcPlan.Window(times[0], times[1]);
            for (int i = 0; i < draft.size(); i++) {
                if (i != index && draft.get(i).off == window.off && draft.get(i).on == window.on) {
                    toast(getString(R.string.schedule_duplicate));
                    return;
                }
            }
            if (index < 0) draft.add(window);
            else draft.set(index, window);
            draft.sort(java.util.Comparator.comparingInt(w -> w.off));
            NfcPlan plan = new NfcPlan(draft);
            if (!plan.usable()) {
                toast(getString(R.string.schedule_full));
                return;
            }
            dialog.dismiss();
            saveWindows(plan);
        });
    }

    private void saveWindows(NfcPlan plan) {
        store.saveSchedule(plan);
        NfcScheduler.reschedule(this);
        render();
    }

    private void pickTimeout() {
        String[] labels = {
            getString(R.string.seconds_fmt, 10),
            getString(R.string.seconds_rec_fmt, 15),
            getString(R.string.seconds_fmt, 30),
            getString(R.string.seconds_fmt, 60)
        };
        int[] values = {10, 15, 30, 60};
        Theme.dialog(this)
                .setTitle(getString(R.string.set_auto_timeout))
                .setItems(labels, (d, which) -> {
                    store.setAutoRevertSeconds(values[which]);
                    FieldMonitorSvc.refreshNotification(this);
                    toast(getString(R.string.toast_timeout_set, store.getAutoRevertSeconds()));
                    render();
                })
                .show();
    }

    private void showImportDialog() {
        EditText input = new EditText(this);
        input.setHint(getString(R.string.toast_import_hint));
        input.setMinLines(4);
        input.setTextSize(13);
        input.setTypeface(Theme.mono());
        input.setPadding(Theme.dp(this, 18), Theme.dp(this, 14), Theme.dp(this, 18), Theme.dp(this, 14));
        Theme.dialog(this)
                .setTitle(getString(R.string.toast_import_title))
                .setView(input)
                .setPositiveButton(getString(R.string.btn_save), (d, w) -> {
                    int n = store.importJson(input.getText().toString());
                    if (n < 0) toast(getString(R.string.toast_import_err));
                    else {
                        toast(getString(R.string.toast_import_ok, n));
                        StopReceiver.sendRefresh(this);
                        render();
                    }
                })
                .setNegativeButton(getString(R.string.btn_cancel), null)
                .show();
    }

    private void showType4Dialog() {
        EditText input = new EditText(this);
        input.setText(store.getNdefText());
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setPadding(Theme.dp(this, 18), Theme.dp(this, 14), Theme.dp(this, 18), Theme.dp(this, 14));
        Theme.dialog(this)
                .setTitle(getString(R.string.set_type4))
                .setMessage(getString(R.string.toast_type4_msg))
                .setView(input)
                .setPositiveButton(getString(R.string.toast_type4_start), (d, w) -> {
                    store.setNdefText(input.getText().toString());
                    Intent i = new Intent(this, Home.class)
                            .setAction(Home.ACTION_START_TYPE4)
                            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                    startActivity(i);
                    finish();
                })
                .setNegativeButton(getString(R.string.btn_cancel), null)
                .show();
    }

    private boolean isWalletRoleHeld() {
        if (Build.VERSION.SDK_INT >= 35) {
            RoleManager rm = getSystemService(RoleManager.class);
            return rm != null && rm.isRoleAvailable(RoleManager.ROLE_WALLET) && rm.isRoleHeld(RoleManager.ROLE_WALLET);
        }
        return false;
    }

    private void requestWalletRole() {
        if (Build.VERSION.SDK_INT >= 35) {
            RoleManager rm = getSystemService(RoleManager.class);
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_WALLET) && !rm.isRoleHeld(RoleManager.ROLE_WALLET)) {
                try {
                    startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_WALLET), 4001);
                    return;
                } catch (Exception ignored) {}
            }
        }
        try {
            startActivity(new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS));
        } catch (Exception ignored) {
            NfcPages.open(this);
        }
    }

    private void addQsTile() {
        if (Build.VERSION.SDK_INT >= 33) {
            getSystemService(StatusBarManager.class).requestAddTileService(
                    new ComponentName(this, Quick.class),
                    "LuminTap",
                    Icon.createWithResource(this, R.drawable.ic_tile),
                    getMainExecutor(),
                    r -> toast(getString(r == 1 || r == 2 ? R.string.toast_tile_ready : R.string.toast_tile_manual)));
        } else {
            toast(getString(R.string.toast_tile_manual));
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == 4001) {
            toast(getString(isWalletRoleHeld() ? R.string.toast_wallet_set : R.string.toast_wallet_unchanged));
            render();
        }
    }

    private void copy(String label, String text) {
        ClipboardManager cm = getSystemService(ClipboardManager.class);
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText(label, text));
    }

    private void runShizukuGrant() {
        ShizukuGrant.grantWriteSecureSettings(this, (ok, detail) -> runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            if (ok) {
                toast(getString(R.string.toast_shizuku_granted));
            } else if ("Requested Shizuku permission".equals(detail)) {
                toast(getString(R.string.toast_shizuku_requested));
            } else {
                toast(getString(R.string.toast_shizuku_failed, detail));
            }
            render();
        }));
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
}
