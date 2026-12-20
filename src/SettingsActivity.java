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
        boolean desiredOn = store.isAutoEnabled();
        AccessIdentity autoCard = store.findById(store.getAutoCardId());

        String autoSub = autoCard != null
                ? getString(R.string.set_auto_sub_card, autoCard.name)
                : getString(R.string.set_auto_sub_empty);
        if (desiredOn && FieldMonitorSvc.starting && !FieldMonitorSvc.running) {
            autoSub = autoSub + "  ·  " + getString(R.string.badge_starting);
        }

        addSwitchRow(g3, R.drawable.ic_bolt, getString(R.string.set_auto_toggle),
                autoSub, desiredOn, true, (sw, subTv, checked) -> {
                    if (checked) {
                        if (autoCard == null) {
                            List<AccessIdentity> all = store.list();
                            if (all.isEmpty()) {
                                toast(getString(R.string.toast_need_card));
                                sw.setChecked(false);
                                return;
                            }
                            store.setAutoCardId(all.get(0).id);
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
                            subTv.setText(getString(R.string.set_auto_sub_card, cur.name)
                                    + "  ·  " + getString(R.string.badge_starting));
                        }
                        toast(getString(R.string.toast_auto_on));
                    } else {
                        store.setAutoEnabled(false);
                        FieldMonitorSvc.stop(this);
                        AccessIdentity cur = store.findById(store.getAutoCardId());
                        subTv.setText(cur != null
                                ? getString(R.string.set_auto_sub_card, cur.name)
                                : getString(R.string.set_auto_sub_empty));
                        toast(getString(R.string.toast_auto_off));
                    }
                });

        boolean schedOn = store.isScheduleEnabled();
        int offMin = store.getScheduleOffMin();
        int onMin = store.getScheduleOnMin();
        String schedSub = NfcScheduler.formatMin(offMin) + " → " + NfcScheduler.formatMin(onMin);
        if (schedOn) {
            int[] nx = NfcScheduler.nextTransition(NfcScheduler.currentMinuteOfDay(), offMin, onMin);
            if (nx[1] > 0) {
                schedSub = nx[0] == 1
                        ? getString(R.string.set_sched_next_on, NfcScheduler.formatMin(onMin))
                        : getString(R.string.set_sched_next_off, NfcScheduler.formatMin(offMin));
            }
        }
        addSwitchRow(g3, R.drawable.ic_restore, getString(R.string.set_sched_enable),
                schedSub, schedOn, true, (sw, subTv, checked) -> {
                    if (checked) {
                        if (offMin == onMin) {
                            toast(getString(R.string.toast_sched_same));
                            sw.setChecked(false);
                            return;
                        }
                        if (!backend.hasWriteSecureSettings()) {
                            toast(getString(R.string.toast_need_nfc_perm));
                            sw.setChecked(false);
                            return;
                        }
                        store.setScheduleEnabled(true);
                        NfcScheduler.reschedule(this, true);
                        int[] nx = NfcScheduler.nextTransition(NfcScheduler.currentMinuteOfDay(), offMin, onMin);
                        subTv.setText(nx[0] == 1
                                ? getString(R.string.set_sched_next_on, NfcScheduler.formatMin(onMin))
                                : getString(R.string.set_sched_next_off, NfcScheduler.formatMin(offMin)));
                        toast(getString(R.string.toast_sched_on));
                    } else {
                        store.setScheduleEnabled(false);
                        NfcScheduler.cancel(this);
                        subTv.setText(NfcScheduler.formatMin(offMin) + " → " + NfcScheduler.formatMin(onMin));
                        toast(getString(R.string.toast_sched_off));
                    }
                });

        addSwitchRow(g3, R.drawable.ic_nfc, getString(R.string.set_auto_scan),
                getString(R.string.set_auto_scan_sub),
                store.isAutoScanOnLaunch(), false, (sw, subTv, checked) -> store.setAutoScanOnLaunch(checked));

        addSectionHeader(getString(R.string.settings_manage));
        LinearLayout menu = createGroupCard();
        addPermissionSummary(menu);
        addNavRow(menu, R.drawable.ic_tile, getString(R.string.set_sec_quick), null,
                null, 0, 0, true, () -> openScreen(R.string.set_sec_quick));
        addNavRow(menu, R.drawable.ic_code, getString(R.string.set_sec_tools), null,
                null, 0, 0, true, () -> openScreen(R.string.set_sec_tools));
        addNavRow(menu, R.drawable.ic_info, getString(R.string.set_sec_about), null,
                version(), t.surfaceHigh, t.onSurface, false, () -> openScreen(R.string.set_sec_about));

        addSectionHeader(getString(R.string.settings_preferences));
        LinearLayout gSched = createGroupCard();
        addNavRow(gSched, R.drawable.ic_stop, getString(R.string.set_sched_off_time),
                null,
                NfcScheduler.formatMin(offMin), t.surfaceHigh, t.onSurface, true,
                () -> pickScheduleTime(false));

        addNavRow(gSched, R.drawable.ic_play, getString(R.string.set_sched_on_time),
                null,
                NfcScheduler.formatMin(onMin), t.primaryCont, t.onPrimaryCont, true,
                () -> pickScheduleTime(true));

        addNavRow(gSched, R.drawable.ic_restore, getString(R.string.set_auto_timeout),
                null,
                getString(R.string.seconds_fmt, store.getAutoRevertSeconds()),
                t.primaryCont, t.onPrimaryCont, true, this::pickTimeout);

        addSwitchRow(gSched, R.drawable.ic_vibrate, getString(R.string.set_auto_haptic),
                getString(R.string.set_auto_haptic_sub),
                store.isAutoHaptic(), true, (sw, subTv, checked) -> store.setAutoHaptic(checked));

        addSwitchRow(gSched, R.drawable.ic_eye_off, getString(R.string.set_hide_uid),
                getString(R.string.set_hide_uid_sub),
                store.isUidHidden(), false, (sw, subTv, checked) -> {
                    store.setUidHidden(checked);
                    StopReceiver.sendRefresh(this);
                });

    }

    private void addPermissionSummary(LinearLayout menu) {
        AccessBackend.TagLaunchState launch = backend.checkTagLaunchState();
        boolean write = backend.hasWriteSecureSettings();
        boolean exact = NfcScheduler.canScheduleExactAlarms(this);
        boolean notifications = notificationsAllowed();
        boolean complete = write && exact && notifications && launch != AccessBackend.TagLaunchState.DENIED;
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

    private void renderPermissions() {
        LinearLayout g1 = createGroupCard();

        AccessBackend.TagLaunchState launchState = backend.checkTagLaunchState();
        String launchBadge = launchState == AccessBackend.TagLaunchState.ALLOWED ? getString(R.string.badge_allowed)
                : (launchState == AccessBackend.TagLaunchState.DENIED ? getString(R.string.badge_denied)
                : getString(R.string.badge_unsupported));
        int launchBg = launchState == AccessBackend.TagLaunchState.ALLOWED ? t.okCont
                : (launchState == AccessBackend.TagLaunchState.DENIED ? t.warnCont : t.surfaceHigh);
        int launchFg = launchState == AccessBackend.TagLaunchState.ALLOWED ? t.onOkCont
                : (launchState == AccessBackend.TagLaunchState.DENIED ? t.onWarnCont : t.onSurfaceVar);
        addNavRow(g1, R.drawable.ic_nfc, getString(R.string.set_launch_nfc),
                getString(R.string.set_launch_nfc_sub),
                launchBadge, launchBg, launchFg, true, () -> {
                    if (!AccessBackend.openLaunchViaNfcSettings(this)) {
                        toast(getString(R.string.toast_no_settings_page));
                    }
                });

        boolean secureOk = backend.hasWriteSecureSettings();
        boolean shizukuInst = ShizukuGrant.isInstalled(this);
        boolean shizukuRun = shizukuInst && ShizukuGrant.isRunning(this);
        boolean shizukuAuth = shizukuRun && ShizukuGrant.isPermissionGranted(this);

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

        String shizukuSub;
        String shizukuBadge;
        int shizukuBg;
        int shizukuFg;
        if (shizukuRun && shizukuAuth && !secureOk) {
            shizukuSub = getString(R.string.set_shizuku_grant_now);
            shizukuBadge = getString(R.string.badge_grant);
            shizukuBg = t.primaryCont;
            shizukuFg = t.onPrimaryCont;
        } else if (shizukuRun && shizukuAuth) {
            shizukuSub = getString(R.string.set_shizuku_authorized);
            shizukuBadge = getString(R.string.badge_authorized);
            shizukuBg = t.okCont;
            shizukuFg = t.onOkCont;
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
                    } else if (shizukuRun && !secureOk) {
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
        sw.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (buttonView.isPressed() || buttonView.getTag() == Boolean.TRUE) {
                buttonView.setTag(Boolean.FALSE);
                cb.onChange(sw, st, isChecked);
            }
        });
        row.addView(sw);
        row.setOnClickListener(v -> {
            sw.setTag(Boolean.TRUE);
            sw.toggle();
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

    private void pickScheduleTime(boolean isOnTime) {
        int cur = isOnTime ? store.getScheduleOnMin() : store.getScheduleOffMin();
        new android.app.TimePickerDialog(this, (view, hourOfDay, minute) -> {
            int val = hourOfDay * 60 + minute;
            if (isOnTime) store.setScheduleOnMin(val);
            else store.setScheduleOffMin(val);
            if (store.isScheduleEnabled()) {
                NfcScheduler.reschedule(this, true);
            }
            render();
        }, cur / 60, cur % 60, true).show();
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
