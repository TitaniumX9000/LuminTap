package net.stellafield.lumintap

import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView

internal fun PanelHost.addSectionHeader(title: String) {
    addSectionHeader(title, 16f)
}

internal fun PanelHost.addSectionHeader(title: String, topDp: Float) {
    val tv = Theme.text(this, title, 15f, t.primary, true)
    tv.setPadding(Theme.dp(this, 8f), Theme.dp(this, topDp), 0, Theme.dp(this, 8f))
    content.addView(tv)
}

internal fun PanelHost.createGroupCard(): LinearLayout {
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

internal fun PanelHost.addDivider(group: LinearLayout) {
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

internal fun PanelHost.addNavRow(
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
    rowLabel(row, iconRes, title, sub)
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
    val chev = Theme.tintedIcon(this, R.drawable.ic_chevron, Theme.withAlpha(t.onSurfaceVar, 160))
    val clp = LinearLayout.LayoutParams(Theme.dp(this, 20f), Theme.dp(this, 20f))
    clp.leftMargin = Theme.dp(this, 4f)
    row.addView(chev, clp)
    group.addView(row)
    if (divider) addDivider(group)
}

internal fun interface SwitchCallback {
    fun onChange(sw: Switch, subTv: TextView, checked: Boolean)
}

internal fun PanelHost.addSwitchRow(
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

internal fun PanelHost.addSwitchRow(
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
    val st = rowLabel(row, iconRes, title, sub)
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
        val arrow = Theme.tintedIcon(this, R.drawable.ic_chevron, t.onSurfaceVar)
        row.addView(arrow, Theme.dp(this, 20f), Theme.dp(this, 20f))
        val separator = View(this)
        separator.setBackgroundColor(t.surfaceHigh)
        val lp = LinearLayout.LayoutParams(Theme.dp(this, 1f), Theme.dp(this, 28f))
        lp.setMargins(Theme.dp(this, 10f), 0, Theme.dp(this, 10f), 0)
        row.addView(separator, lp)
    }
    row.addView(sw, LinearLayout.LayoutParams(-2,-2).apply { marginStart = Theme.dp(this@addSwitchRow, if (details == null) 12 else 2) })
    row.setOnClickListener({ v -> if (details != null) details.run() else sw.toggle() })
    group.addView(row)
    if (divider) addDivider(group)
}

internal fun PanelHost.addInfoRow(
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
    rowLabel(row, iconRes, title, sub)
    group.addView(row)
    if (divider) addDivider(group)
}

private fun PanelHost.rowLabel(row: LinearLayout, iconRes: Int, title: String, sub: String?): TextView {
    val iv = Theme.settingsRowIcon(this, iconRes)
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
    return st
}
