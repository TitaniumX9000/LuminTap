package net.stellafield.lumintap

import android.widget.LinearLayout

internal fun PanelHost.autoSummary(card: AccessIdentity, details: Runnable?): String {
    return (if (details == null) getString(R.string.set_auto_sub_card, card.name)
    else card.name + " \u00b7 " + getString(R.string.seconds_fmt, store.getAutoRevertSeconds()))
}

internal fun PanelHost.addAutoSwitch(g3: LinearLayout, divider: Boolean, details: Runnable?) {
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

internal fun PanelHost.renderAuto() {
    val gSched = createGroupCard()
    addAutoSwitch(gSched, true, null)
    addInfoRow(gSched, R.drawable.ic_cat_card, getString(R.string.uid_warm),
        getString(R.string.uid_first), true)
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

internal fun PanelHost.pickAutoCard() {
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

internal fun PanelHost.scheduleSummary(): String {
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

internal fun PanelHost.windowLabel(w: NfcPlan.Window): String {
    return NfcScheduler.formatMin(w.off) + " \u2192 " + NfcScheduler.formatMin(w.on) +
        (if (w.off > w.on) " · " + getString(R.string.overnight) else "")
}

internal fun PanelHost.addScheduleSwitch(group: LinearLayout, divider: Boolean, details: Runnable?) {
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

internal fun PanelHost.renderSchedule() {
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

internal fun PanelHost.pickTimeout() {
    val labels =
        arrayOf(
            getString(R.string.seconds_rec_fmt, 10),
            getString(R.string.seconds_fmt, 15),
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
