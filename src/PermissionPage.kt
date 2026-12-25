package net.stellafield.lumintap

import android.content.Intent
import android.provider.Settings
import android.view.View
import android.widget.LinearLayout

internal fun PanelHost.addPermissionSummary(menu: LinearLayout) {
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

internal fun PanelHost.renderPermissions() {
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
                PanelHost.offerTagLaunch(this, backend, this::render)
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

internal fun PanelHost.mark(view: View,target: Int) {
    if (target != focusTarget) return
    focusTarget = 0
    AccessGuide.highlight(view,t)
}
