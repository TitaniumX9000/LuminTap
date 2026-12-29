package net.stellafield.lumintap

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.drawable.Icon
import android.widget.LinearLayout
import android.widget.ScrollView

internal fun PanelHost.dayNames(): Array<String> {
    val locale = resources.configuration.locales[0]
    return Array(7) { java.time.DayOfWeek.of(it + 1).getDisplayName(java.time.format.TextStyle.SHORT, locale) }
}

internal fun PanelHost.repeatLabel(days: Int): String = when (days) {
    NfcPlan.ALL -> getString(R.string.days_all)
    31 -> getString(R.string.days_week)
    96 -> getString(R.string.days_weekend)
    else -> dayNames().filterIndexed { i, _ -> days and (1 shl i) != 0 }.joinToString(" ")
}

private fun PanelHost.widgetGuide() {
    val restricted = getSystemService(android.app.ActivityManager::class.java)?.isBackgroundRestricted
    val status = when (restricted) {
        true -> getString(R.string.diag_restricted)
        false -> getString(R.string.diag_normal)
        null -> null
    }
    Theme.dialog(this)
        .setTitle(R.string.widget_guide)
        .setMessage(listOfNotNull(status, getString(R.string.widget_manual),
            getString(R.string.widget_placeholder), getString(R.string.widget_tap_help)).joinToString("\n\n"))
        .setNeutralButton(R.string.widget_app_info) { _, _ ->
            val details = Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                android.net.Uri.fromParts("package", packageName, null))
            runCatching { startActivity(details) }.onFailure { toast(getString(R.string.widget_info_manual)) }
        }
        .setNegativeButton(R.string.btn_close, null)
        .setPositiveButton(R.string.widget_refresh) { _, _ -> CardWidget.refresh(this) }
        .show()
}

internal fun PanelHost.automationPage() {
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
            AppState.publish(this)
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
            repeatLabel(rule.window.days) + (if (rule.warm) " · " + getString(R.string.uid_warm) else ""), true) { editWindow(index, true) }
    }
    row(schedule, R.drawable.ic_add, getString(R.string.card_rule_add), null, false) { editWindow(-1, true) }

    val desktop = createGroupCard()
    fun pinWidget(provider: Class<*>) {
        val manager = android.appwidget.AppWidgetManager.getInstance(this)
        val requested = runCatching {
            manager.isRequestPinAppWidgetSupported && manager.requestPinAppWidget(
                ComponentName(this, provider), null, null)
        }.getOrDefault(false)
        if (!requested) widgetGuide()
    }
    row(desktop, R.drawable.ic_tile, getString(R.string.widget_add), getString(R.string.widget_help), true) {
        pinWidget(CardWidget::class.java)
    }
    row(desktop, R.drawable.ic_cat_card, getString(R.string.mini_widget), getString(R.string.mini_help), true) {
        pinWidget(MiniWidget::class.java)
    }
    row(desktop, R.drawable.ic_info, getString(R.string.widget_guide),
        getString(R.string.widget_guide_sub), true) { widgetGuide() }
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

internal fun PanelHost.pinCard() {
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

internal fun PanelHost.chooseTimer(external: Boolean) {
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

internal fun PanelHost.tokenDialog(card: AccessIdentity, seconds: Int) {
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

internal fun PanelHost.editWindow(index: Int, cardMode: Boolean = false) {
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
    var warm = cardMode && rules.getOrNull(index)?.warm == true
    if (cardMode) addSwitchRow(panel, R.drawable.ic_cat_card, getString(R.string.uid_warm),
        getString(R.string.uid_warm_help), warm, false) { _, _, checked -> warm = checked }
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
            val rule = CardRule(window, store.findById(cardId)?.id ?: return@save, warm)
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

internal fun PanelHost.saveWindows(plan: NfcPlan) {
    store.saveSchedule(plan)
    NfcScheduler.reschedule(this)
    render()
}
