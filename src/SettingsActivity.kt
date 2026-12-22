package net.stellafield.lumintap

import android.app.Activity
import android.app.AlertDialog
import android.app.StatusBarManager
import android.app.role.RoleManager
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class SettingsActivity : LocalActivity() {
    private var screen: Int = 0
    private lateinit var t: Theme
    private lateinit var backend: AccessBackend
    private lateinit var store: CardStore
    private lateinit var content: LinearLayout
    private val stateRx: BroadcastReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                if (this@SettingsActivity::content.isInitialized) render()
            }
        }

    protected override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        t = Theme.of(this)
        Theme.applyEdgeToEdge(this, t)
        backend = AccessBackend(this)
        store = CardStore(this)
        val page = LinearLayout(this)
        page.orientation = LinearLayout.VERTICAL
        page.setBackgroundColor(t.bg)
        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setBackgroundColor(t.bg)
        bar.setPadding(
            Theme.dp(this, 18f),
            Theme.dp(this, 44f),
            Theme.dp(this, 18f),
            Theme.dp(this, 12f),
        )
        page.addView(
            bar,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )
        val back =
            Theme.iconCircleButton(
                this,
                R.drawable.ic_back,
                t.surface,
                t.onSurface,
                42,
                "Back",
                this::finish,
            )
        val bkLp = LinearLayout.LayoutParams(Theme.dp(this, 42f), Theme.dp(this, 42f))
        bkLp.rightMargin = Theme.dp(this, 12f)
        bar.addView(back, bkLp)
        if (savedInstanceState == null) focusTarget = intent.getIntExtra(AccessGuide.TARGET,0)
        screen = getIntent().getIntExtra(EXTRA_SCREEN, R.string.settings_title)
        bar.addView(Theme.text(this, getString(screen), 29f, t.onSurface, true))
        val scroll = ScrollView(this)
        scroll.setVerticalScrollBarEnabled(false)
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(
            Theme.dp(this, 18f),
            Theme.dp(this, 4f),
            Theme.dp(this, 18f),
            Theme.dp(this, 40f),
        )
        scroll.addView(root)
        page.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        page.setOnApplyWindowInsetsListener({ v, insets ->
            bar.setPadding(
                Theme.dp(this, 18f),
                insets.getSystemWindowInsetTop() + Theme.dp(this, 10f),
                Theme.dp(this, 18f),
                Theme.dp(this, 10f),
            )
            root.setPadding(
                Theme.dp(this, 18f),
                Theme.dp(this, 4f),
                Theme.dp(this, 18f),
                insets.getSystemWindowInsetBottom() + Theme.dp(this, if (screen == R.string.studio || screen == R.string.settings_title) 96 else 36),
            )
            insets
        })
        content = LinearLayout(this)
        content.orientation = LinearLayout.VERTICAL
        root.addView(content)
        val filter = IntentFilter(Home.ACTION_STATE_CHANGED)
        if (Build.VERSION.SDK_INT >= 33)
            registerReceiver(stateRx, filter, Context.RECEIVER_NOT_EXPORTED)
        else registerReceiver(stateRx, filter)
        setContentView(page)
        if (screen == R.string.settings_title || screen == R.string.studio) {
            back.visibility = View.GONE
            LuminPages.attach(this,if (screen == R.string.studio) 1 else 2)
        }
    }

    protected override fun onResume() {
        super.onResume()
        if (this::content.isInitialized) render()
    }

    protected override fun onDestroy() {
        try {
            unregisterReceiver(stateRx)
        } catch (ignored: Throwable) {}
        super.onDestroy()
    }

    private fun render() {
        content.removeAllViews()
        if (screen == R.string.studio) renderStudio()
        else if (screen == R.string.automation) automationPage()
        else if (screen == R.string.diagnostics) diagnostics()
        else if (screen == R.string.permissions_title) renderPermissions()
        else if (screen == R.string.set_sec_about) renderAbout()
        else if (screen == R.string.set_sec_tools) renderTools()
        else if (screen == R.string.set_sec_quick) renderQuick()
        else if (screen == R.string.set_auto_toggle) renderAuto()
        else if (screen == R.string.set_sec_schedule) renderSchedule() else renderMain()
    }

    private fun openScreen(title: Int) {
        startActivity(Intent(this, SettingsActivity::class.java).putExtra(EXTRA_SCREEN, title))
    }

    private fun notificationsAllowed(): Boolean {
        return getSystemService(android.app.NotificationManager::class.java)
            .areNotificationsEnabled()
    }

    private fun version(): String {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName.orEmpty()
        } catch (ignored: PackageManager.NameNotFoundException) {
            return "\u2014"
        }
    }

    private var peer: PeerCheck? = null

    override fun onPause() {
        peer?.stop()
        super.onPause()
    }

    private fun diagnostics() {
        fun label(ok: Boolean) = getString(if (ok) R.string.diag_yes else R.string.diag_no)
        val status = createGroupCard()
        val adapter = android.nfc.NfcAdapter.getDefaultAdapter(this)
        val nfc = if (adapter?.isEnabled == false) getString(R.string.ui_off) else "NFC · " + label(adapter != null)
        val hce = packageManager.hasSystemFeature(PackageManager.FEATURE_NFC_HOST_CARD_EMULATION)
        val restricted = getSystemService(android.app.ActivityManager::class.java)?.isBackgroundRestricted
        val info = listOf(
            nfc + "\nHCE · " + label(hce),
            "UID · " + backend.checkCapability().name,
            getString(R.string.diag_rf) + " · " + (if (FieldMonitorSvc.running) label(true) else getString(R.string.diag_idle)),
            getString(R.string.feature_exact) + " · " + label(NfcScheduler.canScheduleExactAlarms(this)),
            getString(if (restricted == true) R.string.diag_restricted else R.string.diag_normal)
        )
        addInfoRow(status, R.drawable.ic_nfc, Build.MODEL + " · Android " + Build.VERSION.RELEASE,
            info.joinToString("\n") + "\n\n" + getString(R.string.diag_limits), false)

        fun action(group: LinearLayout, id: Int, divider: Boolean = true, block: () -> Unit) {
            val icon = when(id) {
                R.string.peer_card -> R.drawable.ic_cat_card
                R.string.peer_verify -> R.drawable.ic_check
                R.string.peer_uid -> R.drawable.ic_cat_key
                R.string.peer_ndef -> R.drawable.ic_code
                R.string.peer_reset -> R.drawable.ic_restore
                R.string.diag_view -> R.drawable.ic_eye
                else -> R.drawable.ic_delete
            }
            addNavRow(group, icon, getString(id), null, null, 0, 0, divider, Runnable(block))
        }
        mark(status,R.string.diagnostics)
        val tests = createGroupCard()
        addInfoRow(tests, R.drawable.ic_info, getString(R.string.peer), getString(R.string.peer_help), true)
        fun start(mode: PeerCheck.Mode) {
            val check = peer ?: PeerCheck(this).also { peer = it }
            check.start(mode)
        }
        if (hce) action(tests, R.string.peer_card) { start(PeerCheck.Mode.CARD) }
        action(tests, R.string.peer_verify, false) { start(PeerCheck.Mode.APDU) }
        val compare = createGroupCard()
        addInfoRow(compare, R.drawable.ic_info, "NFC-A", getString(R.string.peer_compare), true)
        action(compare, R.string.peer_uid) { start(PeerCheck.Mode.UID) }
        action(compare, R.string.peer_ndef) { start(PeerCheck.Mode.NDEF) }
        action(compare, R.string.peer_reset, false) { peer?.stop(); peer = null; toast(getString(R.string.peer_reset)) }

        val logs = createGroupCard()
        addSwitchRow(logs, R.drawable.ic_code, getString(R.string.diag_log), getString(R.string.diag_log_help),
            Diagnostics.enabled(this), true, { _, _, checked -> Diagnostics.enable(this, checked) })
        action(logs, R.string.diag_view) {
            val report = Diagnostics.report(this, backend)
            Theme.dialog(this).setTitle(R.string.diagnostics).setMessage(report)
                .setNeutralButton(R.string.diag_issue) { _, _ -> copy("LuminTap",report); openProject("issues/new") }
                .setPositiveButton(R.string.diag_copy) { _, _ -> copy("LuminTap", report) }
                .setNegativeButton(android.R.string.cancel, null).show()
        }
        action(logs, R.string.diag_clear, false) { Diagnostics.clear(this); toast(getString(R.string.diag_clear)) }
    }

    private fun renderMain() {
        val g3 = createGroupCard()
        addAutoSwitch(g3, true, Runnable { openScreen(R.string.set_auto_toggle) })
        addScheduleSwitch(g3, true, Runnable { openScreen(R.string.set_sec_schedule) })
        addSwitchRow(
            g3,
            R.drawable.ic_nfc,
            getString(R.string.set_auto_scan),
            getString(R.string.set_auto_scan_sub),
            store.isAutoScanOnLaunch(),
            false,
            { sw, subTv, checked -> store.setAutoScanOnLaunch(checked) },
        )
        addSectionHeader(getString(R.string.settings_preferences))
        val gSched = createGroupCard()
        addSwitchRow(
            gSched,
            R.drawable.ic_eye_off,
            getString(R.string.set_hide_uid),
            getString(R.string.set_hide_uid_sub),
            store.isUidHidden(),
            true,
            { sw, subTv, checked ->
                store.setUidHidden(checked)
                StopReceiver.sendRefresh(this)
            },
        )
        addSwitchRow(
            gSched,
            R.drawable.ic_vibrate,
            getString(R.string.set_auto_haptic),
            getString(R.string.set_auto_haptic_sub),
            store.isAutoHaptic(),
            true,
            { _, _, checked ->
                store.setAutoHaptic(checked)
                FieldEvents.refresh(this)
                if (checked) TapFeedback.pulse(this)
            },
        )
        addNavRow(gSched, R.drawable.ic_palette, getString(R.string.theme_mode), themeName(),
            null, 0, 0, true, Runnable { chooseTheme() })
        addNavRow(gSched, R.drawable.ic_globe, getString(R.string.language), languageName(),
            null, 0, 0, false, Runnable { chooseLanguage() })
        addSectionHeader(getString(R.string.settings_manage))
        val menu = createGroupCard()
        addNavRow(menu, R.drawable.ic_route, getString(R.string.automation),
            getString(R.string.automate_sub), null, 0, 0, true, Runnable { openScreen(R.string.automation) })
        addPermissionSummary(menu)
        addNavRow(menu, R.drawable.ic_monitor, getString(R.string.diagnostics), getString(R.string.diag_sub),
            null, 0, 0, true, Runnable { openScreen(R.string.diagnostics) })
        addNavRow(
            menu,
            R.drawable.ic_tile,
            getString(R.string.set_sec_quick),
            null,
            null,
            0,
            0,
            true,
            Runnable { openScreen(R.string.set_sec_quick) },
        )
        addNavRow(
            menu,
            R.drawable.ic_archive,
            getString(R.string.set_sec_tools),
            null,
            null,
            0,
            0,
            true,
            Runnable { openScreen(R.string.set_sec_tools) },
        )
        addNavRow(
            menu,
            R.drawable.ic_info,
            getString(R.string.set_sec_about),
            null,
            version(),
            t.surfaceHigh,
            t.onSurface,
            false,
            Runnable { openScreen(R.string.set_sec_about) },
        )
    }

    private fun autoSummary(card: AccessIdentity, details: Runnable?): String {
        return (if (details == null) getString(R.string.set_auto_sub_card, card.name)
        else card.name + " \u00b7 " + getString(R.string.seconds_fmt, store.getAutoRevertSeconds()))
    }

    private fun addAutoSwitch(g3: LinearLayout, divider: Boolean, details: Runnable?) {
        val desiredOn = store.isAutoEnabled()
        val autoCard: AccessIdentity? = store.findById(store.currentCardId())
        var autoSub =
            (if (autoCard != null) autoSummary(autoCard, details)
            else getString(R.string.set_auto_sub_empty))
        if (desiredOn && FieldMonitorSvc.starting && !FieldMonitorSvc.running) {
            autoSub = autoSub + "  \u00b7  " + getString(R.string.badge_starting)
        }
        addSwitchRow(
            g3,
            R.drawable.ic_bolt,
            getString(R.string.set_auto_toggle),
            autoSub,
            desiredOn,
            divider,
            details,
            handle@{ sw, subTv, checked ->
                if (checked) {
                    if (store.findById(store.getAutoCardId()) == null) {
                        sw.setChecked(false)
                        pickAutoCard()
                        return@handle
                    }
                    if (AccessGuide.blocked(this,backend)) {
                        sw.setChecked(false)
                        return@handle
                    }
                    store.setAutoEnabled(true)
                    FieldMonitorSvc.start(this)
                    val cur: AccessIdentity? = store.findById(store.currentCardId())
                    if (cur != null) {
                        subTv.setText(
                            autoSummary(cur, details) +
                                "  \u00b7  " +
                                getString(R.string.badge_starting)
                        )
                    }
                    toast(getString(R.string.toast_auto_on))
                } else {
                    store.setAutoEnabled(false)
                    FieldMonitorSvc.stop(this)
                    val cur: AccessIdentity? = store.findById(store.currentCardId())
                    subTv.setText(
                        (if (cur != null) autoSummary(cur, details)
                        else getString(R.string.set_auto_sub_empty))
                    )
                    toast(getString(R.string.toast_auto_off))
                }
            },
        )
    }

    private fun renderAuto() {
        val gSched = createGroupCard()
        addAutoSwitch(gSched, true, null)
        val selected: AccessIdentity? = store.findById(store.getAutoCardId())
        addNavRow(
            gSched,
            R.drawable.ic_cat_card,
            getString(R.string.auto_default),
            (if (selected == null) getString(R.string.set_auto_sub_empty) else selected.name),
            null,
            0,
            0,
            true,
            this::pickAutoCard,
        )
        addNavRow(
            gSched,
            R.drawable.ic_restore,
            getString(R.string.set_auto_timeout),
            null,
            getString(R.string.seconds_fmt, store.getAutoRevertSeconds()),
            t.primaryCont,
            t.onPrimaryCont,
            false,
            this::pickTimeout,
        )
    }

    private fun pickAutoCard() {
        val cards = store.list()
        if (cards.isEmpty()) {
            toast(getString(R.string.toast_need_card))
            return
        }
        var selected = -1
        val names = Array(cards.size) { "" }
        for (i in 0 until cards.size) {
            names[i] = cards.get(i).name
            if ((cards.get(i).id == store.getAutoCardId())) selected = i
        }
        Theme.dialog(this)
            .setTitle(R.string.auto_default)
            .setSingleChoiceItems(
                names,
                selected,
                { d, index ->
                    store.setAutoCardId(cards.get(index).id)
                    FieldMonitorSvc.refreshNotification(this)
                    d.dismiss()
                    render()
                },
            )
            .setNegativeButton(R.string.btn_cancel, null)
            .show()
    }

    private fun scheduleSummary(): String {
        val plan = store.schedule()
        if (!plan.usable()) return getString(R.string.schedule_add)
        if (!store.isScheduleEnabled()) {
            if (plan.windows.size > 1) return getString(R.string.schedule_count, plan.windows.size)
            val w = plan.windows.first()
            return windowLabel(w) + " · " + repeatLabel(w.days)
        }
        val next: java.time.ZonedDateTime? = plan.next(java.time.ZonedDateTime.now())
        if (next == null) return getString(R.string.set_sched_sub_off)
        return getString(
            (if (plan.offAt(next)) R.string.set_sched_next_off else R.string.set_sched_next_on),
            dayNames()[next.dayOfWeek.value - 1] + " " + NfcScheduler.formatMin(next.getHour() * 60 + next.getMinute()),
        )
    }

    private fun windowLabel(w: NfcPlan.Window): String {
        return NfcScheduler.formatMin(w.off) + " \u2192 " + NfcScheduler.formatMin(w.on) +
            (if (w.off > w.on) " · " + getString(R.string.overnight) else "")
    }

    private fun addScheduleSwitch(group: LinearLayout, divider: Boolean, details: Runnable?) {
        addSwitchRow(
            group,
            R.drawable.ic_clock,
            getString(R.string.set_sched_enable),
            scheduleSummary(),
            store.isScheduleEnabled(),
            divider,
            details,
            handle@{ sw, label, checked ->
                val plan = store.schedule()
                if (checked && plan.windows.indices.any { plan.conflicts(it) }) {
                    sw.isChecked = false
                    toast(getString(R.string.legacy_conflict))
                    if (details != null) openScreen(R.string.set_sec_schedule)
                    return@handle
                }
                if (checked && !plan.usable()) {
                    sw.setChecked(false)
                    editWindow(-1)
                    return@handle
                }
                if (checked && !backend.hasWriteSecureSettings()) {
                    sw.setChecked(false)
                    AccessGuide.open(this,R.string.set_write_secure)
                    return@handle
                }
                store.setScheduleEnabled(checked)
                NfcScheduler.reschedule(this)
                label.setText(scheduleSummary())
                if (details == null) render()
                toast(
                    getString((if (checked) R.string.toast_sched_on else R.string.toast_sched_off))
                )
            },
        )
    }

    private fun renderSchedule() {
        val group = createGroupCard()
        addScheduleSwitch(group, true, null)
        addInfoRow(
            group,
            R.drawable.ic_nfc,
            getString(R.string.schedule_daily),
            getString(R.string.schedule_explain),
            false,
        )
        addDivider(group)
        addInfoRow(group, R.drawable.ic_bolt, getString(R.string.power), getString(R.string.power_help), false)
        val plan = store.schedule()
        if (store.isScheduleEnabled() && plan.offAt(java.time.ZonedDateTime.now())) {
            val bypass = NfcScheduler.overrideActive(this)
            addDivider(group)
            addNavRow(group, R.drawable.ic_nfc, getString(if (bypass) R.string.radio_reset else R.string.radio_override),
                null, null, 0, 0, false, Runnable {
                    if (bypass) NfcScheduler.reschedule(this)
                    else if (NfcScheduler.temporaryOn(this)) Diagnostics.log(this, Diagnostics.Event.RADIO_OVERRIDE)
                    else if (!backend.hasWriteSecureSettings()) AccessGuide.open(this,R.string.set_write_secure)
                    else toast(getString(R.string.toast_need_nfc_perm))
                    render()
                })
        }
        addSectionHeader(getString(R.string.schedule_windows))
        val windows = createGroupCard()
        val entries = plan.windows
        if (entries.indices.any { plan.conflicts(it) })
            addInfoRow(windows, R.drawable.ic_info, getString(R.string.schedule_duplicate), getString(R.string.legacy_conflict), true)
        for (i in 0 until entries.size) {
            val index = i
            val w = entries.get(i)
            addNavRow(
                windows,
                R.drawable.ic_restore,
                windowLabel(w),
                repeatLabel(w.days),
                if (plan.conflicts(i)) "!" else null,
                t.warnCont,
                t.onWarnCont,
                true,
                Runnable { editWindow(index) },
            )
        }
        addNavRow(
            windows,
            R.drawable.ic_add,
            getString(R.string.schedule_add),
            null,
            null,
            0,
            0,
            false,
            Runnable { editWindow(-1) },
        )
    }

    private fun addPermissionSummary(menu: LinearLayout) {
        val launch = backend.checkTagLaunchState()
        val write = backend.hasWriteSecureSettings()
        val exact = NfcScheduler.canScheduleExactAlarms(this)
        val notifications = notificationsAllowed()
        val complete =
            write &&
                exact &&
                notifications &&
                (launch == AccessBackend.TagLaunchState.ALLOWED ||
                    launch == AccessBackend.TagLaunchState.UNSUPPORTED)
        val cap = backend.checkCapability()
        val features: java.util.ArrayList<String> = java.util.ArrayList()
        if (cap == AccessBackend.Capability.NO_NFC) features.add(getString(R.string.set_sec_tools))
        else {
            features.add(
                getString(
                    (if (cap == AccessBackend.Capability.NFC_OFF) R.string.hero_nfc_off_title
                    else R.string.feature_scan)
                )
            )
            if (cap == AccessBackend.Capability.READY)
                features.add(getString(R.string.set_auto_toggle))
            if (write)
                features.add(
                    getString((if (exact) R.string.feature_exact else R.string.set_sec_schedule))
                )
            if (
                cap != AccessBackend.Capability.NFC_OFF &&
                    launch == AccessBackend.TagLaunchState.ALLOWED
            )
                features.add(getString(R.string.set_launch_nfc))
        }
        addNavRow(
            menu,
            R.drawable.ic_shield,
            getString(R.string.permissions_title),
            features.joinToString(" \u00b7 "),
            getString((if (complete) R.string.permissions_ok else R.string.permissions_partial)),
            (if (complete) t.okCont else t.warnCont),
            (if (complete) t.onOkCont else t.onWarnCont),
            true,
            Runnable { openScreen(R.string.permissions_title) },
        )
    }

    private fun renderPermissions() {
        val g1 = createGroupCard()
        val launchState = backend.checkTagLaunchState()
        val missing = launchState == AccessBackend.TagLaunchState.UNLISTED
        val launchBadge =
            (if (missing) getString(R.string.launch_unlisted)
            else
                (if (launchState == AccessBackend.TagLaunchState.ALLOWED)
                    getString(R.string.badge_allowed)
                else
                    ((if (launchState == AccessBackend.TagLaunchState.DENIED)
                        getString(R.string.badge_denied)
                    else
                        getString(
                            (if (launchState == AccessBackend.TagLaunchState.UNKNOWN)
                                R.string.badge_launch_unknown
                            else R.string.badge_unsupported)
                        )))))
        val launchBg =
            (if (launchState == AccessBackend.TagLaunchState.ALLOWED) t.okCont
            else
                ((if (launchState == AccessBackend.TagLaunchState.DENIED) t.warnCont
                else t.surfaceHigh)))
        val launchFg =
            (if (launchState == AccessBackend.TagLaunchState.ALLOWED) t.onOkCont
            else
                ((if (launchState == AccessBackend.TagLaunchState.DENIED) t.onWarnCont
                else t.onSurfaceVar)))
        addNavRow(
            g1,
            R.drawable.ic_nfc,
            getString(R.string.set_launch_nfc),
            getString(
                (if (missing) R.string.launch_register_info
                else
                    (if (launchState == AccessBackend.TagLaunchState.ALLOWED)
                        R.string.launch_allowed_sub
                    else R.string.set_launch_nfc_sub))
            ),
            launchBadge,
            launchBg,
            launchFg,
            true,
            Runnable task@{
                if (missing) {
                    offerTagLaunch(this, backend, this::render)
                    return@task
                }
                if (!AccessBackend.openLaunchViaNfcSettings(this)) {
                    toast(getString(R.string.toast_no_settings_page))
                }
            },
        )
        val secure = AccessOptions.panel(this,backend,focusTarget == R.string.set_write_secure,false,this::render)
        g1.addView(secure)
        mark(secure.getChildAt(0),R.string.set_write_secure)
        addDivider(g1)
        addNavRow(
            g1,
            R.drawable.ic_settings,
            getString(R.string.set_sys_nfc),
            getString(R.string.set_sys_nfc_sub),
            null,
            0,
            0,
            true,
            Runnable { NfcPages.open(this) },
        )
        mark(g1.getChildAt(g1.childCount-2),R.string.set_sys_nfc)
        val notifOk = notificationsAllowed()
        addNavRow(
            g1,
            R.drawable.ic_bell,
            getString(R.string.set_notif),
            getString(R.string.set_notif_sub),
            getString((if (notifOk) R.string.badge_on else R.string.badge_off)),
            (if (notifOk) t.okCont else t.surfaceHigh),
            (if (notifOk) t.onOkCont else t.onSurfaceVar),
            true,
            Runnable {
                startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName())
                )
            },
        )
        val exactOk = NfcScheduler.canScheduleExactAlarms(this)
        addNavRow(
            g1,
            R.drawable.ic_clock,
            getString(R.string.set_sched_alarm_perm),
            getString((if (exactOk) R.string.set_sched_alarm_ok else R.string.set_sched_alarm_no)),
            getString((if (exactOk) R.string.badge_granted else R.string.badge_needed)),
            (if (exactOk) t.okCont else t.warnCont),
            (if (exactOk) t.onOkCont else t.onWarnCont),
            false,
            Runnable { NfcScheduler.openExactAlarmSettings(this) },
        )
        mark(g1.getChildAt(g1.childCount-1),R.string.set_sched_alarm_perm)
    }

    private var focusTarget = 0
    private fun mark(view: View,target: Int) {
        if (target != focusTarget) return
        focusTarget = 0
        AccessGuide.highlight(view,t)
    }

    private fun renderQuick() {
        val g2 = createGroupCard()
        val walletHeld = isWalletRoleHeld()
        addNavRow(
            g2,
            R.drawable.ic_wallet,
            getString(R.string.set_wallet_role),
            getString(R.string.set_wallet_role_sub),
            getString((if (walletHeld) R.string.badge_set else R.string.badge_unset)),
            (if (walletHeld) t.primaryCont else t.surfaceHigh),
            (if (walletHeld) t.onPrimaryCont else t.onSurfaceVar),
            true,
            this::requestWalletRole,
        )
        addNavRow(
            g2,
            R.drawable.ic_tile,
            getString(R.string.set_qs_tile),
            getString(R.string.set_qs_tile_sub),
            null,
            0,
            0,
            false,
            this::addQsTile,
        )
    }

    private fun renderStudio() {
        fun tool(group: LinearLayout, icon: Int, title: Int, detail: Int, last: Boolean, action: () -> Unit) {
            addNavRow(group, icon, getString(title), getString(detail), null, 0, 0, !last, Runnable(action))
        }
        addSectionHeader(getString(R.string.studio_cards))
        val cards = createGroupCard()
        tool(cards, R.drawable.ic_code, R.string.apdu_hce, R.string.studio_apdu, false) {
            startActivity(Intent(this, ApduActivity::class.java))
        }
        tool(cards, R.drawable.ic_nfc, R.string.ndef_title, R.string.studio_ndef, false) {
            startActivity(Intent(this, NdefActivity::class.java))
        }
        tool(cards, R.drawable.ic_lock, R.string.studio_private, R.string.studio_private_help, true) {
            startActivity(Intent(this, DiyToolboxActivity::class.java))
        }
        addSectionHeader(getString(R.string.studio_reader))
        val readers = createGroupCard()
        tool(readers, R.drawable.ic_nfc, R.string.physical_reader, R.string.studio_reader_help, false) {
            startActivity(Intent(this, ReaderToolboxActivity::class.java))
        }
        tool(readers, R.drawable.ic_code, R.string.studio_bytes, R.string.studio_bytes_help, false) {
            val input = EditText(this).apply { hint = "6F 05 84 03 41 42 43"; typeface = Theme.mono() }
            Theme.dialog(this).setTitle(R.string.studio_bytes).setView(input)
                .setNegativeButton(R.string.btn_cancel, null).setPositiveButton(R.string.studio_decode) { _, _ ->
                    runCatching {
                        val data = ToolboxProtocols.hex(input.text.toString())
                        require(data.isNotEmpty())
                        val result = Studio.inspect(data)
                        Theme.dialog(this).setTitle("HEX · " + data.size + " B")
                            .setMessage(result).setPositiveButton(android.R.string.ok, null).show()
                    }.onFailure { toast(getString(R.string.studio_invalid)) }
                }.show()
        }
        tool(readers, R.drawable.ic_info, R.string.diagnostics, R.string.diag_sub, true) {
            openScreen(R.string.diagnostics)
        }
    }

    private fun renderTools() {
        val g5 = createGroupCard()
        for (save in listOf(true,false)) {
            addNavRow(g5, if (save) R.drawable.ic_shield else R.drawable.ic_restore,
                getString(if (save) R.string.vault_save else R.string.vault_load),null,null,0,0,true,
                Runnable { WalletVault(this).pick(save) })
        }
        addNavRow(
            g5,
            R.drawable.ic_upload,
            getString(R.string.set_export),
            getString(R.string.set_export_sub),
            null,
            0,
            0,
            true,
            Runnable {
                Theme.dialog(this)
                    .setTitle(R.string.set_export)
                    .setMessage(getString(R.string.backup_contents, store.list().size))
                    .setPositiveButton(R.string.backup_file) { _, _ ->
                        startActivityForResult(
                            Intent(Intent.ACTION_CREATE_DOCUMENT)
                                .addCategory(Intent.CATEGORY_OPENABLE)
                                .setType("application/json")
                                .putExtra(Intent.EXTRA_TITLE, "LuminTap-cards.json"),
                            SAVE_BACKUP,
                        )
                    }
                    .setNeutralButton(android.R.string.copy) { _, _ ->
                        copy("LuminTap Backup JSON", store.exportJson())
                        toast(getString(R.string.toast_export_title))
                    }
                    .setNegativeButton(android.R.string.cancel, null)
                    .show()
            },
        )
        addNavRow(
            g5,
            R.drawable.ic_download,
            getString(R.string.set_import),
            getString(R.string.set_import_sub),
            null,
            0,
            0,
            true,
            Runnable { showImportDialog() },
        )
        addNavRow(
            g5,
            R.drawable.ic_code,
            getString(R.string.ndef_title),
            null,
            null,
            0,
            0,
            true,
            Runnable { startActivity(Intent(this, NdefActivity::class.java)) },
        )
        addNavRow(
            g5,
            R.drawable.ic_restore,
            getString(R.string.set_force_restore),
            getString(R.string.set_force_restore_sub),
            null,
            0,
            0,
            false,
            Runnable {
                Thread(
                        Runnable {
                            val res = backend.stopAndRestore()
                            StopReceiver.sendRefresh(this)
                            runOnUiThread(Runnable { toast(res.message) })
                        },
                        "LuminTapRestore",
                    )
                    .start()
            },
        )
    }

    private fun renderAbout() {
        val g6 = createGroupCard()
        addNavRow(g6, R.drawable.ic_spark, getString(R.string.guide_replay), null, null, 0, 0, true,
            Runnable { startActivity(Intent(this, Welcome::class.java).putExtra("replay",true)) })
        val coreDesc = "Kotlin · Android JCA"
        val appVer = version()
        addInfoRow(g6, R.drawable.ic_info, "LuminTap " + appVer, coreDesc, true)
        addInfoRow(
            g6,
            R.drawable.ic_restore,
            getString(R.string.set_sec_schedule),
            getString(R.string.schedule_explain),
            true,
        )
        addInfoRow(
            g6,
            R.drawable.ic_shield,
            getString(R.string.set_about_api),
            backend.apiFlavorLabel() +
                " \u00b7 " +
                Build.DEVICE +
                " (Android " +
                Build.VERSION.RELEASE +
                ")",
            true,
        )
        val installed = appVer
        addNavRow(
            g6,
            R.drawable.ic_restore,
            getString(R.string.update_check),
            getString(R.string.update_network_hint),
            null,
            0,
            0,
            true,
            Runnable { checkUpdate(installed) },
        )
        addNavRow(
            g6,
            R.drawable.ic_download,
            getString(R.string.release_page),
            "GitHub Releases",
            null,
            0,
            0,
            true,
            Runnable { openProject("releases") },
        )
        addNavRow(
            g6,
            R.drawable.ic_code,
            getString(R.string.issue_page),
            "GitHub Issues",
            null,
            0,
            0,
            true,
            Runnable { openProject("issues") },
        )
        addInfoRow(
            g6,
            R.drawable.ic_code,
            getString(R.string.set_about_license),
            getString(R.string.set_about_license_sub),
            false,
        )
    }

    private var checkingUpdate: Boolean = false

    private fun checkUpdate(installed: String) {
        if (checkingUpdate) return
        checkingUpdate = true
        toast(getString(R.string.update_wait))
        Thread(
                Runnable {
                    var tag: String? = null
                    var problem = ""
                    var http: java.net.HttpURLConnection? = null
                    try {
                        http =
                            java.net
                                .URL(
                                    "https://api.github.com/repos/TitaniumX9000/LuminTap/releases/latest"
                                )
                                .openConnection() as java.net.HttpURLConnection
                        http.setRequestProperty("User-Agent", "LuminTap/" + installed)
                        http.setRequestProperty("Accept", "application/vnd.github+json")
                        http.setConnectTimeout(8000)
                        http.setReadTimeout(8000)
                        val status = http.getResponseCode()
                        problem = "API \u00b7 HTTP " + status
                        if (status == 200) {
                            android.util
                                .JsonReader(
                                    java.io.InputStreamReader(
                                        http.getInputStream(),
                                        java.nio.charset.StandardCharsets.UTF_8,
                                    )
                                )
                                .use { reader ->
                                    reader.beginObject()
                                    while (reader.hasNext()) {
                                        if (("tag_name" == reader.nextName())) {
                                            val candidate = reader.nextString()
                                            ReleaseVersion.compareVersions(candidate, installed)
                                            tag = candidate
                                            break
                                        }
                                        reader.skipValue()
                                    }
                                }
                        }
                    } catch (failure: Exception) {
                        problem = "API \u00b7 " + failure.javaClass.simpleName
                        tag = null
                    } finally {
                        if (http != null) http.disconnect()
                    }
                    if (tag == null) {
                        var redirect: java.net.HttpURLConnection? = null
                        try {
                            val base = "https://github.com/TitaniumX9000/LuminTap/releases/"
                            redirect =
                                java.net.URL(base + "latest").openConnection()
                                    as java.net.HttpURLConnection
                            redirect.setInstanceFollowRedirects(false)
                            redirect.setConnectTimeout(8000)
                            redirect.setReadTimeout(8000)
                            val code = redirect.getResponseCode()
                            problem += "\nGitHub \u00b7 HTTP " + code
                            val location: String? = redirect.getHeaderField("Location")
                            if (
                                code >= 300 &&
                                    code < 400 &&
                                    location != null &&
                                    location.startsWith(base + "tag/")
                            ) {
                                val candidate = location.substring((base + "tag/").length)
                                ReleaseVersion.compareVersions(candidate, installed)
                                tag = candidate
                            }
                        } catch (failure: Exception) {
                            problem += "\nGitHub \u00b7 " + failure.javaClass.simpleName
                            tag = null
                        } finally {
                            if (redirect != null) redirect.disconnect()
                        }
                    }
                    val latest: String? = tag
                    val diagnostic = problem
                    runOnUiThread(
                        Runnable task@{
                            checkingUpdate = false
                            if (isFinishing() || isDestroyed()) return@task
                            val title =
                                (if (latest == null) R.string.update_failed
                                else
                                    (if (ReleaseVersion.compareVersions(latest, installed) > 0)
                                        R.string.update_found
                                    else R.string.update_current))
                            val result =
                                Theme.dialog(this)
                                    .setTitle(title)
                                    .setMessage(
                                        (if (latest == null)
                                            getString(
                                                (if (diagnostic.contains("UnknownHostException"))
                                                    R.string.update_dns
                                                else R.string.update_retry)
                                            )
                                        else getString(R.string.update_versions, installed, latest))
                                    )
                                    .setNegativeButton(android.R.string.cancel, null)
                                    .setPositiveButton(
                                        R.string.release_page,
                                        { d, w ->
                                            openProject(
                                                (if (latest == null) "releases"
                                                else "releases/tag/" + latest.trim())
                                            )
                                        },
                                    )
                            if (latest == null)
                                result.setNeutralButton(
                                    R.string.btn_go_settings,
                                    { d, w ->
                                        val details =
                                            Intent(
                                                android.provider.Settings
                                                    .ACTION_APPLICATION_DETAILS_SETTINGS,
                                                android.net.Uri.parse("package:" + getPackageName()),
                                            )
                                        try {
                                            startActivity(details)
                                        } catch (e: android.content.ActivityNotFoundException) {
                                            toast(getString(R.string.toast_no_settings_page))
                                        }
                                    },
                                )
                            result.show()
                        }
                    )
                },
                "GitHubRelease",
            )
            .start()
    }

    private fun openProject(page: String) {
        val url = "https://github.com/TitaniumX9000/LuminTap/" + page
        try {
            startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)))
        } catch (e: Exception) {
            copy("GitHub", url)
            toast(getString(R.string.link_copied))
        }
    }

    private fun addSectionHeader(title: String) {
        val tv = Theme.text(this, title, 15f, t.primary, true)
        tv.setPadding(Theme.dp(this, 8f), Theme.dp(this, 16f), 0, Theme.dp(this, 8f))
        content.addView(tv)
    }

    private fun createGroupCard(): LinearLayout {
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.setBackground(Theme.rounded(this, t.surface, 28f))
        content.addView(
            card,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )
        if (content.childCount > 1 && content.getChildAt(content.childCount-2) is LinearLayout)
            (card.layoutParams as LinearLayout.LayoutParams).topMargin = Theme.dp(this,16)
        card.clipToOutline = true
        return card
    }

    private fun addDivider(group: LinearLayout) {
        val div = View(this)
        div.setBackgroundColor(t.bg)
        val lp =
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                Theme.dp(this, 3f),
            )
        lp.leftMargin = 0
        group.addView(div, lp)
    }

    private fun addNavRow(
        group: LinearLayout,
        iconRes: Int,
        title: String,
        sub: String?,
        badge: String?,
        badgeBg: Int,
        badgeFg: Int,
        divider: Boolean,
        onClick: Runnable,
    ) {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setBackground(
            Theme.rippleRounded(this, Color.TRANSPARENT, Theme.withAlpha(t.primary, 26), 20f)
        )
        row.setPadding(
            Theme.dp(this, 16f),
            Theme.dp(this, 14f),
            Theme.dp(this, 14f),
            Theme.dp(this, 14f),
        )
        Expressive.press(row)
        row.setOnClickListener({ v -> onClick.run() })
        val iv = ImageView(this)
        iv.setImageResource(iconRes)
        val tint = intArrayOf(0xff147574.toInt(),0xff525dae.toInt(),0xff885887.toInt(),0xff995526.toInt())[iconRes and 3]
        iv.setColorFilter(if (t.dark) Theme.blend(tint,Color.WHITE,0.65f) else tint)
        iv.background = Theme.rounded(this,Theme.blend(t.surface,tint,if (t.dark) 0.34f else 0.14f),20f)
        val pad = Theme.dp(this,8)
        iv.setPadding(pad,pad,pad,pad)
        val ilp = LinearLayout.LayoutParams(Theme.dp(this, 38f), Theme.dp(this, 38f))
        ilp.rightMargin = Theme.dp(this, 16f)
        row.addView(iv, ilp)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.addView(Theme.text(this, title, 15.5F, t.onSurface, true))
        val st = Theme.text(this, sub, 12f, t.onSurfaceVar, false)
        st.setPadding(0, Theme.dp(this, 2f), 0, 0)
        if (sub != null && !sub.isEmpty()) col.addView(st)
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (badge != null) {
            val b = Theme.text(this, badge, 11.5F, badgeFg, true)
            b.setBackground(Theme.rounded(this, badgeBg, 100f))
            b.setPadding(
                Theme.dp(this, 10f),
                Theme.dp(this, 4f),
                Theme.dp(this, 10f),
                Theme.dp(this, 4f),
            )
            val blp =
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
            blp.leftMargin = Theme.dp(this, 8f)
            row.addView(b, blp)
        }
        val chev = ImageView(this)
        chev.setImageResource(R.drawable.ic_chevron)
        chev.setColorFilter(Theme.withAlpha(t.onSurfaceVar, 160))
        val clp = LinearLayout.LayoutParams(Theme.dp(this, 20f), Theme.dp(this, 20f))
        clp.leftMargin = Theme.dp(this, 4f)
        row.addView(chev, clp)
        group.addView(row)
        if (divider) addDivider(group)
    }

    fun interface SwitchCallback {
        fun onChange(sw: Switch, subTv: TextView, checked: Boolean)
    }

    private fun addSwitchRow(
        group: LinearLayout,
        iconRes: Int,
        title: String,
        sub: String,
        checked: Boolean,
        divider: Boolean,
        cb: SwitchCallback,
    ) {
        addSwitchRow(group, iconRes, title, sub, checked, divider, null, cb)
    }

    private fun addSwitchRow(
        group: LinearLayout,
        iconRes: Int,
        title: String,
        sub: String,
        checked: Boolean,
        divider: Boolean,
        details: Runnable?,
        cb: SwitchCallback,
    ) {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(
            Theme.dp(this, 16f),
            Theme.dp(this, 13f),
            Theme.dp(this, 14f),
            Theme.dp(this, 13f),
        )
        val iv = ImageView(this)
        iv.setImageResource(iconRes)
        val tint = intArrayOf(0xff147574.toInt(),0xff525dae.toInt(),0xff885887.toInt(),0xff995526.toInt())[iconRes and 3]
        iv.setColorFilter(if (t.dark) Theme.blend(tint,Color.WHITE,0.65f) else tint)
        iv.background = Theme.rounded(this,Theme.blend(t.surface,tint,if (t.dark) 0.34f else 0.14f),20f)
        val pad = Theme.dp(this,8)
        iv.setPadding(pad,pad,pad,pad)
        val ilp = LinearLayout.LayoutParams(Theme.dp(this, 38f), Theme.dp(this, 38f))
        ilp.rightMargin = Theme.dp(this, 16f)
        row.addView(iv, ilp)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.addView(Theme.text(this, title, 15.5F, t.onSurface, true))
        val st = Theme.text(this, sub, 12f, t.onSurfaceVar, false)
        st.setPadding(0, Theme.dp(this, 2f), 0, 0)
        col.addView(st)
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val sw = LuminSwitch(this)
        sw.setChecked(checked)
        sw.setContentDescription(title)
        sw.setOnCheckedChangeListener(
            handle@{ button, value ->
                if (button.getTag() == true) return@handle
                button.setTag(true)
                try {
                    cb.onChange(sw, st, value)
                } finally {
                    button.setTag(null)
                }
            }
        )
        if (details != null) {
            val arrow = ImageView(this)
            arrow.setImageResource(R.drawable.ic_chevron)
            arrow.setColorFilter(t.onSurfaceVar)
            row.addView(arrow, Theme.dp(this, 20f), Theme.dp(this, 20f))
            val separator = View(this)
            separator.setBackgroundColor(t.surfaceHigh)
            val lp = LinearLayout.LayoutParams(Theme.dp(this, 1f), Theme.dp(this, 28f))
            lp.setMargins(Theme.dp(this, 10f), 0, Theme.dp(this, 10f), 0)
            row.addView(separator, lp)
        }
        row.addView(sw, LinearLayout.LayoutParams(-2,-2).apply { marginStart = Theme.dp(this@SettingsActivity, if (details == null) 12 else 2) })
        row.setOnClickListener({ v -> if (details != null) details.run() else sw.toggle() })
        group.addView(row)
        if (divider) addDivider(group)
    }

    private fun addInfoRow(
        group: LinearLayout,
        iconRes: Int,
        title: String,
        sub: String,
        divider: Boolean,
    ) {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(
            Theme.dp(this, 16f),
            Theme.dp(this, 14f),
            Theme.dp(this, 16f),
            Theme.dp(this, 14f),
        )
        val iv = ImageView(this)
        iv.setImageResource(iconRes)
        val tint = intArrayOf(0xff147574.toInt(),0xff525dae.toInt(),0xff885887.toInt(),0xff995526.toInt())[iconRes and 3]
        iv.setColorFilter(if (t.dark) Theme.blend(tint,Color.WHITE,0.65f) else tint)
        iv.background = Theme.rounded(this,Theme.blend(t.surface,tint,if (t.dark) 0.34f else 0.14f),20f)
        val pad = Theme.dp(this,8)
        iv.setPadding(pad,pad,pad,pad)
        val ilp = LinearLayout.LayoutParams(Theme.dp(this, 38f), Theme.dp(this, 38f))
        ilp.rightMargin = Theme.dp(this, 16f)
        row.addView(iv, ilp)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.addView(Theme.text(this, title, 15f, t.onSurface, true))
        val st = Theme.text(this, sub, 12f, t.onSurfaceVar, false)
        st.setPadding(0, Theme.dp(this, 2f), 0, 0)
        col.addView(st)
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        group.addView(row)
        if (divider) addDivider(group)
    }

    private fun dayNames(): Array<String> {
        val locale = resources.configuration.locales[0]
        return Array(7) { java.time.DayOfWeek.of(it + 1).getDisplayName(java.time.format.TextStyle.SHORT, locale) }
    }

    private fun repeatLabel(days: Int): String = when (days) {
        NfcPlan.ALL -> getString(R.string.days_all)
        31 -> getString(R.string.days_week)
        96 -> getString(R.string.days_weekend)
        else -> dayNames().filterIndexed { i, _ -> days and (1 shl i) != 0 }.joinToString(" ")
    }

    private fun automationPage() {
        fun row(group: LinearLayout, icon: Int, title: String, sub: String?, divider: Boolean, click: () -> Unit) {
            addNavRow(group, icon, title, sub, null, 0, 0, divider, Runnable(click))
        }

        val timer = createGroupCard()
        val deadline = backend.temporaryUntil()
        if (deadline > 0) {
            val end = System.currentTimeMillis() + deadline - android.os.SystemClock.elapsedRealtime()
            val until = android.text.format.DateFormat.getTimeFormat(this).format(java.util.Date(end))
            row(timer, R.drawable.ic_stop, getString(R.string.timer_end),
                getString(R.string.timer_now, until), false) {
                backend.stopTemporary()
                StopReceiver.sendRefresh(this)
                render()
            }
        } else {
            row(timer, R.drawable.ic_restore, getString(R.string.timer), getString(R.string.timer_help), false) {
                chooseTimer(false)
            }
        }

        val schedule = createGroupCard()
        addInfoRow(schedule, R.drawable.ic_cat_card, getString(R.string.card_rules),
            getString(R.string.rule_help), true)
        store.rules().forEachIndexed { index, rule ->
            val name = store.findById(rule.id)?.name ?: "—"
            row(schedule, R.drawable.ic_restore, name, windowLabel(rule.window) + " · " +
                repeatLabel(rule.window.days), true) { editWindow(index, true) }
        }
        row(schedule, R.drawable.ic_add, getString(R.string.card_rule_add), null, false) { editWindow(-1, true) }

        val desktop = createGroupCard()
        row(desktop, R.drawable.ic_tile, getString(R.string.widget_add), getString(R.string.widget_help), true) {
            val manager = android.appwidget.AppWidgetManager.getInstance(this)
            val requested = runCatching {
                manager.isRequestPinAppWidgetSupported && manager.requestPinAppWidget(
                    ComponentName(this, CardWidget::class.java), null, null)
            }.getOrDefault(false)
            if (!requested) toast(getString(R.string.widget_manual))
        }
        row(desktop, R.drawable.ic_cat_card, getString(R.string.pin_card), getString(R.string.pin_help), false) {
            pinCard()
        }

        val external = createGroupCard()
        val count = Automation.count(this)
        row(external, R.drawable.ic_code, getString(R.string.external_add), getString(R.string.external_help), count > 0) {
            chooseTimer(true)
        }
        if (count > 0) row(external, R.drawable.ic_stop, getString(R.string.external_revoke, count), null, false) {
            Theme.dialog(this).setTitle(getString(R.string.external_revoke, count))
                .setNegativeButton(R.string.btn_cancel, null)
                .setPositiveButton(android.R.string.ok) { _, _ ->
                    Automation.revoke(this)
                    toast(getString(R.string.external_done))
                    render()
                }.show()
        }
    }

    private fun pinCard() {
        val cards = store.list()
        val profiles = HceProfiles.list(this, null)
        val labels = cards.map { it.name + " · UID" } + profiles.map { it.name + " · " + it.type }
        if (labels.isEmpty()) return toast(getString(R.string.pin_empty))
        Theme.dialog(this).setTitle(R.string.pin_card).setItems(labels.toTypedArray()) { _, i ->
            val shortcut = Intent(this, QuickToggle::class.java).setAction(QuickToggle.ACTION_TOGGLE)
            val id = if (i < cards.size) {
                shortcut.putExtra(QuickToggle.EXTRA_CARD_ID, cards[i].id)
                "uid-" + cards[i].id
            } else {
                val profile = profiles[i - cards.size]
                shortcut.putExtra(HceProfiles.ID, profile.id)
                "hce-" + profile.id
            }
            val pinned = runCatching {
                val manager = getSystemService(android.content.pm.ShortcutManager::class.java)!!
                val info = android.content.pm.ShortcutInfo.Builder(this, id)
                    .setShortLabel(labels[i]).setIntent(shortcut)
                    .setIcon(Icon.createWithResource(this, R.mipmap.ic_launcher)).build()
                manager.isRequestPinShortcutSupported && manager.requestPinShortcut(info, null)
            }.getOrDefault(false)
            if (!pinned) toast(getString(R.string.pin_fail))
        }.show()
    }

    private fun chooseTimer(external: Boolean) {
        if (!external && AccessGuide.blocked(this,backend)) return
        if (!NfcScheduler.canScheduleExactAlarms(this)) {
            AccessGuide.open(this,R.string.set_sched_alarm_perm)
            return
        }
        val cards = store.list()
        if (cards.isEmpty()) return toast(getString(R.string.timer_no_card))
        Theme.dialog(this).setTitle(if (external) R.string.external_issue else R.string.timer)
            .setItems(cards.map { it.name }.toTypedArray()) { _, i ->
                val card = cards[i]
                val options = Automation.durations.map { getString(R.string.seconds_fmt, it) }
                Theme.dialog(this).setTitle(card.name).setItems(options.toTypedArray()) { _, j ->
                    val seconds = Automation.durations[j]
                    if (external) tokenDialog(card, seconds)
                    else {
                        val result = backend.temporary(card, seconds)
                        toast(result.message)
                        render()
                    }
                }.show()
            }.show()
    }

    private fun tokenDialog(card: AccessIdentity, seconds: Int) {
        val component = ComponentName(this, AutomationReceiver::class.java)
        fun copyToken(command: Boolean) {
            if (store.findById(card.id) == null) return
            val token = Automation.issue(this, card.id, seconds)
            val value = if (command) Automation.vFlow(component.flattenToString(), token) else token
            val clip = ClipData.newPlainText("LuminTap", value)
            clip.description.extras = android.os.PersistableBundle().apply {
                putBoolean("android.content.extra.IS_SENSITIVE", true)
            }
            getSystemService(ClipboardManager::class.java)?.setPrimaryClip(clip)
            render()
        }
        Theme.dialog(this).setTitle(card.name + " · " + getString(R.string.seconds_fmt, seconds))
            .setMessage(getString(R.string.studio_vflow_note) + "\n\n" + getString(R.string.external_details) +
                "\n\nAction\n" + Automation.RUN + "\n\nPackage\n" + packageName + "\n\nClass\n" + component.className)
            .setNegativeButton(R.string.btn_cancel, null)
            .setNeutralButton(R.string.external_copy) { _, _ -> copyToken(false) }
            .setPositiveButton(R.string.studio_vflow) { _, _ -> copyToken(true) }.show()
    }

    private fun editWindow(index: Int, cardMode: Boolean = false) {
        val rules = store.rules().toMutableList()
        val entries = if (cardMode) rules.map { it.window }.toMutableList() else store.schedule().windows
        if (index >= entries.size) return
        val cards = store.list()
        if (cardMode && cards.isEmpty()) return toast(getString(R.string.timer_no_card))
        val old = entries.getOrNull(index) ?: when {
            cardMode -> NfcPlan.Window(480, 1080, 31)
            entries.isEmpty() -> NfcPlan.Window(1380, 420)
            else -> NfcPlan.Window(750, 810)
        }
        var days = old.days
        val times = intArrayOf(old.off, old.on)
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun line(label: () -> String, click: (() -> Unit) -> Unit) {
            val row = Theme.text(this, label(), 16f, t.primary, true)
            val pad = Theme.dp(this, 16f)
            row.setPadding(pad, pad, pad, pad)
            row.setOnClickListener { click { row.text = label() } }
            panel.addView(row)
        }
        var cardId = rules.getOrNull(index)?.id ?: cards.firstOrNull()?.id
        if (cardMode) line({ getString(R.string.rule_card) + "    " +
                (cards.firstOrNull { it.id == cardId }?.name ?: "—") }) { update ->
            Theme.dialog(this).setTitle(R.string.rule_card).setItems(cards.map { it.name }.toTypedArray()) { _, i ->
                cardId = cards[i].id
                update()
            }.show()
        }
        for (i in 0..1) {
            val title = if (cardMode) {
                if (i == 0) R.string.card_rule_from else R.string.rule_until
            } else if (i == 0) R.string.set_sched_off_time else R.string.set_sched_on_time
            line({ getString(title) + "    " + NfcScheduler.formatMin(times[i]) }) { update ->
                android.app.TimePickerDialog(this, { _, h, m ->
                    times[i] = h * 60 + m
                    update()
                }, times[i] / 60, times[i] % 60, true).show()
            }
        }
        line({ getString(R.string.repeat_days) + "    " + repeatLabel(days) }) { update ->
            val checked = BooleanArray(7) { days and (1 shl it) != 0 }
            Theme.dialog(this).setTitle(R.string.repeat_days)
                .setMultiChoiceItems(dayNames(), checked) { _, i, value -> checked[i] = value }
                .setNegativeButton(R.string.btn_cancel, null)
                .setPositiveButton(android.R.string.ok) { _, _ ->
                    val mask = checked.indices.sumOf { if (checked[it]) 1 shl it else 0 }
                    if (mask == 0) toast(getString(R.string.days_missing))
                    else {
                        days = mask
                        update()
                    }
                }.show()
        }
        val note = Theme.text(this, getString(R.string.days_hint), 13f, t.onSurfaceVar, false)
        val pad = Theme.dp(this, 16f)
        note.setPadding(pad, 0, pad, pad)
        panel.addView(note)
        val builder = Theme.dialog(this).setTitle(if (cardMode) R.string.card_rules else R.string.schedule_windows)
            .setView(ScrollView(this).apply { addView(panel) })
            .setNegativeButton(R.string.btn_cancel, null).setPositiveButton(R.string.btn_save, null)
        if (index >= 0) builder.setNeutralButton(R.string.btn_delete) { _, _ ->
            if (cardMode) {
                rules.removeAt(index)
                store.saveRules(rules)
                render()
            } else {
                entries.removeAt(index)
                saveWindows(NfcPlan(entries))
            }
        }
        val dialog = builder.show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener save@{
            if (times[0] == times[1]) {
                note.text = getString(R.string.toast_sched_same)
                return@save
            }
            val window = NfcPlan.Window(times[0], times[1], days)
            val conflict = NfcPlan(entries).conflict(window, index)
            if (conflict >= 0) {
                val other = entries[conflict]
                note.text = getString(R.string.conflict, windowLabel(other) + " · " + repeatLabel(other.days))
                note.setTextColor(t.primary)
                return@save
            }
            if (cardMode) {
                val rule = CardRule(window, store.findById(cardId)?.id ?: return@save)
                if (index < 0) rules.add(rule) else rules[index] = rule
                store.saveRules(rules)
                render()
            } else {
                val draft = entries.toMutableList()
                if (index < 0) draft.add(window) else draft[index] = window
                draft.sortBy { it.off }
                val plan = NfcPlan(draft)
                if (!plan.usable()) {
                    note.text = getString(R.string.schedule_full)
                    return@save
                }
                saveWindows(plan)
            }
            dialog.dismiss()
        }
    }

    private fun saveWindows(plan: NfcPlan) {
        store.saveSchedule(plan)
        NfcScheduler.reschedule(this)
        render()
    }

    private fun pickTimeout() {
        val labels =
            arrayOf(
                getString(R.string.seconds_fmt, 10),
                getString(R.string.seconds_rec_fmt, 15),
                getString(R.string.seconds_fmt, 30),
                getString(R.string.seconds_fmt, 60),
            )
        val values = intArrayOf(10, 15, 30, 60)
        Theme.dialog(this)
            .setTitle(getString(R.string.set_auto_timeout))
            .setItems(
                labels,
                { d, which ->
                    store.setAutoRevertSeconds(values[which])
                    FieldMonitorSvc.refreshNotification(this)
                    toast(getString(R.string.toast_timeout_set, store.getAutoRevertSeconds()))
                    render()
                },
            )
            .show()
    }

    private fun showImportDialog(contents: String = "") {
        val input = EditText(this)
        input.setText(contents)
        input.setHint(getString(R.string.toast_import_hint))
        input.setMinLines(4)
        input.setTextSize(13f)
        input.setTypeface(Theme.mono())
        input.setPadding(
            Theme.dp(this, 18f),
            Theme.dp(this, 14f),
            Theme.dp(this, 18f),
            Theme.dp(this, 14f),
        )
        Theme.dialog(this)
            .setTitle(getString(R.string.toast_import_title))
            .setNeutralButton(R.string.backup_open) { _, _ ->
                startActivityForResult(
                    Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("*/*")
                        .putExtra(
                            Intent.EXTRA_MIME_TYPES,
                            arrayOf("application/json", "text/plain", "application/octet-stream"),
                        ),
                    OPEN_BACKUP,
                )
            }
            .setView(input)
            .setPositiveButton(
                getString(R.string.btn_save),
                { d, w ->
                    val n = store.importJson(input.getText().toString())
                    if (n < 0) toast(getString(R.string.toast_import_err))
                    else {
                        toast(getString(R.string.toast_import_ok, n))
                        StopReceiver.sendRefresh(this)
                        render()
                    }
                },
            )
            .setNegativeButton(getString(R.string.btn_cancel), null)
            .show()
    }

    private fun isWalletRoleHeld(): Boolean {
        if (Build.VERSION.SDK_INT >= 35) {
            val rm: RoleManager? = getSystemService(RoleManager::class.java)
            return rm != null &&
                rm.isRoleAvailable(RoleManager.ROLE_WALLET) &&
                rm.isRoleHeld(RoleManager.ROLE_WALLET)
        }
        return false
    }

    private fun requestWalletRole() {
        if (Build.VERSION.SDK_INT >= 35) {
            val rm: RoleManager? = getSystemService(RoleManager::class.java)
            if (
                rm != null &&
                    rm.isRoleAvailable(RoleManager.ROLE_WALLET) &&
                    !rm.isRoleHeld(RoleManager.ROLE_WALLET)
            ) {
                try {
                    startActivityForResult(
                        rm.createRequestRoleIntent(RoleManager.ROLE_WALLET),
                        4001,
                    )
                    return
                } catch (ignored: Exception) {}
            }
        }
        try {
            startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
        } catch (ignored: Exception) {
            NfcPages.open(this)
        }
    }

    private fun addQsTile() {
        if (Build.VERSION.SDK_INT >= 33) {
            getSystemService(StatusBarManager::class.java)
                .requestAddTileService(
                    ComponentName(this, Quick::class.java),
                    "LuminTap",
                    Icon.createWithResource(this, R.drawable.ic_tile),
                    getMainExecutor(),
                    { r ->
                        toast(
                            getString(
                                (if (r == 1 || r == 2) R.string.toast_tile_ready
                                else R.string.toast_tile_manual)
                            )
                        )
                    },
                )
        } else {
            toast(getString(R.string.toast_tile_manual))
        }
    }

    protected override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        if (req == 4201 || req == 4202) {
            if (res == RESULT_OK) data?.data?.let { WalletVault(this).password(it,req == 4201) }
            return
        }
        if (req == OPEN_BACKUP || req == SAVE_BACKUP) {
            if (res != RESULT_OK) return
            val uri = data?.data ?: return
            val snapshot = if (req == SAVE_BACKUP) store.exportJson() else null
            Thread {
                    val result = runCatching {
                        if (snapshot != null) {
                            requireNotNull(contentResolver.openOutputStream(uri, "wt"))
                                .bufferedWriter()
                                .use { it.write(snapshot) }
                            null
                        } else {
                            requireNotNull(contentResolver.openInputStream(uri))
                                .bufferedReader()
                                .use { reader ->
                                    val chars = CharArray(8192)
                                    val text = StringBuilder()
                                    while (true) {
                                        val n = reader.read(chars)
                                        if (n < 0) break
                                        require(text.length + n <= 1048576)
                                        text.append(chars, 0, n)
                                    }
                                    text.toString().removePrefix("\uFEFF")
                                }
                        }
                    }
                    runOnUiThread {
                        if (!isFinishing && !isDestroyed)
                            result.fold(
                                onSuccess = { text ->
                                    if (text == null) toast(getString(R.string.dump_done))
                                    else showImportDialog(text)
                                },
                                onFailure = {
                                    toast(
                                        getString(
                                            if (snapshot == null) R.string.backup_read_error
                                            else R.string.dump_failed
                                        )
                                    )
                                },
                            )
                    }
                }
                .start()
            return
        }
        if (req == 4001) {
            toast(
                getString(
                    (if (isWalletRoleHeld()) R.string.toast_wallet_set
                    else R.string.toast_wallet_unchanged)
                )
            )
            render()
        }
    }

    private fun copy(label: String, text: String) {
        val cm: ClipboardManager? = getSystemService(ClipboardManager::class.java)
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    companion object {
        const val EXTRA_SCREEN: String = "settings_screen"

        fun offerTagLaunch(
            activity: android.app.Activity,
            backend: AccessBackend,
            refresh: Runnable,
        ) {
            Theme.dialog(activity)
                .setTitle(R.string.dialog_launch_nfc_title)
                .setMessage(R.string.launch_register_info)
                .setNegativeButton(R.string.btn_not_now, null)
                .setPositiveButton(
                    R.string.launch_register,
                    { dialog, which ->
                        val ok = backend.registerTagLaunch()
                        android.widget.Toast.makeText(
                                activity,
                                (if (ok) R.string.launch_registered
                                else R.string.set_launch_nfc_sub),
                                android.widget.Toast.LENGTH_LONG,
                            )
                            .show()
                        refresh.run()
                    },
                )
                .show()
        }
    }
}

private const val SAVE_BACKUP = 4101
private const val OPEN_BACKUP = 4102
