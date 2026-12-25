package net.stellafield.lumintap

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

class Theme {
    val dark: Boolean
    val bg: Int
    val surfaceLow: Int
    val surface: Int
    val surfaceHigh: Int
    val surfaceHighest: Int
    val primary: Int
    val onPrimary: Int
    val primaryCont: Int
    val onPrimaryCont: Int
    val tertiaryCont: Int
    val onTertiaryCont: Int
    val onSurface: Int
    val onSurfaceVar: Int
    val outline: Int
    val outlineVar: Int
    val error: Int
    val errorCont: Int
    val onErrorCont: Int
    val warnCont: Int
    val onWarnCont: Int
    val okCont: Int
    val onOkCont: Int
    val snackBg: Int
    val snackFg: Int

    private constructor(ctx: Context) {
        dark =
            ((ctx.getResources().getConfiguration().uiMode and Configuration.UI_MODE_NIGHT_MASK)) ==
                Configuration.UI_MODE_NIGHT_YES
        if (dark) {
            bg = 0xff182127.toInt()
            surfaceLow =
                blend(bg, sysColor(ctx, android.R.color.system_neutral1_800, -15393508), 0.55F)
            surface = 0xff253137.toInt()
            surfaceHigh = sysColor(ctx, android.R.color.system_neutral2_800, -14537428)
            surfaceHighest = blend(surfaceHigh, -1, 0.08F)
            primary = sysColor(ctx, android.R.color.system_accent1_200, -9444142)
            onPrimary = sysColor(ctx, android.R.color.system_accent1_800, -16763087)
            primaryCont = sysColor(ctx, android.R.color.system_accent1_700, -16756665)
            onPrimaryCont = sysColor(ctx, android.R.color.system_accent1_100, -6096919)
            tertiaryCont = sysColor(ctx, android.R.color.system_accent3_700, -13940386)
            onTertiaryCont = sysColor(ctx, android.R.color.system_accent3_100, -3610881)
            onSurface = sysColor(ctx, android.R.color.system_neutral1_50, -1971480)
            onSurfaceVar = sysColor(ctx, android.R.color.system_neutral2_200, -5850955)
            outline = sysColor(ctx, android.R.color.system_neutral2_500, -11311517)
            outlineVar = sysColor(ctx, android.R.color.system_neutral2_700, -13746885)
            error = -19285
            errorCont = -10740448
            onErrorCont = -9514
            warnCont = -12439020
            onWarnCont = -8293
            okCont = -15254229
            onOkCont = -5902139
            snackBg = -1971480
            snackFg = -15459301
        } else {
            bg = 0xffecf3f5.toInt()
            surfaceLow = -1
            surface = 0xfff9fcfd.toInt()
            surfaceHigh = sysColor(ctx, android.R.color.system_neutral2_100, -2102552)
            surfaceHighest = blend(surfaceHigh, -16777216, 0.04F)
            primary = sysColor(ctx, android.R.color.system_accent1_600, -16749984)
            onPrimary = -1
            primaryCont = sysColor(ctx, android.R.color.system_accent1_100, -6425885)
            onPrimaryCont = sysColor(ctx, android.R.color.system_accent1_900, -16768996)
            tertiaryCont = sysColor(ctx, android.R.color.system_accent3_100, -3283457)
            onTertiaryCont = sysColor(ctx, android.R.color.system_accent3_900, -16769742)
            onSurface = sysColor(ctx, android.R.color.system_neutral1_900, -15459301)
            onSurfaceVar = sysColor(ctx, android.R.color.system_neutral2_600, -11837861)
            outline = sysColor(ctx, android.R.color.system_neutral2_400, -8679797)
            outlineVar = sysColor(ctx, android.R.color.system_neutral2_200, -3417898)
            error = -4580838
            errorCont = -9514
            onErrorCont = -12517374
            warnCont = -5192
            onWarnCont = -12702720
            okCont = -2820639
            onOkCont = -16107232
            snackBg = -14603479
            snackFg = -722697
        }
    }

    companion object {
        val ICON_RES: IntArray =
            intArrayOf(
                R.drawable.ic_cat_door,
                R.drawable.ic_cat_campus,
                R.drawable.ic_cat_transit,
                R.drawable.ic_cat_home,
                R.drawable.ic_cat_work,
                R.drawable.ic_cat_park,
                R.drawable.ic_cat_key,
                R.drawable.ic_cat_card,
            )
        val ICON_NAME_RES: IntArray =
            intArrayOf(
                R.string.cat_door,
                R.string.cat_campus,
                R.string.cat_transit,
                R.string.cat_home,
                R.string.cat_work,
                R.string.cat_park,
                R.string.cat_key,
                R.string.cat_card,
            )
        val PATTERN_NAME_RES: IntArray =
            intArrayOf(
                R.string.pattern_waves,
                R.string.pattern_minimal,
                R.string.pattern_grid,
                R.string.pattern_diagonal,
            )
        private val ROW_ICON_TINTS =
            intArrayOf(0xff147574.toInt(), 0xff525dae.toInt(), 0xff885887.toInt(), 0xff995526.toInt())

        fun iconFor(iconId: Int): Int {
            return ICON_RES[Math.abs(iconId) % ICON_RES.size]
        }

        fun dialog(ctx: Context): android.app.AlertDialog.Builder {
            val t = of(ctx)
            return object :
                android.app.AlertDialog.Builder(
                    ctx,
                    (if (t.dark) android.R.style.Theme_Material_Dialog_Alert
                    else android.R.style.Theme_Material_Light_Dialog_Alert),
                ) {
                override fun create(): android.app.AlertDialog {
                    val dialog = super.create()
                    dialog.setOnShowListener({ d ->
                        dialog.window?.setBackgroundDrawable(
                            android.graphics.drawable.InsetDrawable(
                                Theme.rounded(ctx, t.surfaceHigh, 28f),
                                Theme.dp(ctx, 16f),
                            )
                        )
                        for (id in intArrayOf(-1, -2, -3)) {
                            val button: android.widget.Button? = dialog.getButton(id)
                            if (button == null) continue
                            button.setAllCaps(false)
                            button.setTextColor(t.primary)
                            button.setBackground(
                                Theme.rippleRounded(ctx, 0, Theme.withAlpha(t.primary, 32), 24f)
                            )
                        }
                    })
                    return dialog
                }
            }
        }

        fun iconName(ctx: Context, iconId: Int): String {
            return ctx.getString(ICON_NAME_RES[Math.abs(iconId) % ICON_NAME_RES.size])
        }

        fun patternName(ctx: Context, patternId: Int): String {
            return ctx.getString(PATTERN_NAME_RES[Math.abs(patternId) % PATTERN_NAME_RES.size])
        }

        fun tintedIcon(ctx: Context, iconRes: Int, tint: Int): ImageView {
            return ImageView(ctx).apply {
                setImageResource(iconRes)
                setColorFilter(tint)
            }
        }

        fun settingsRowIcon(ctx: Context, iconRes: Int): ImageView {
            val t = of(ctx)
            val tint = ROW_ICON_TINTS[iconRes and 3]
            return tintedIcon(ctx, iconRes, if (t.dark) blend(tint, Color.WHITE, 0.65f) else tint)
                .apply {
                    background =
                        rounded(
                            ctx,
                            blend(t.surface, tint, if (t.dark) 0.34f else 0.14f),
                            20f,
                        )
                    val pad = dp(ctx, 8)
                    setPadding(pad, pad, pad, pad)
                }
        }

        fun of(ctx: Context): Theme {
            return Theme(ctx)
        }

        private fun sysColor(ctx: Context, resId: Int, fallback: Int): Int {
            if (Build.VERSION.SDK_INT >= 31) {
                try {
                    return ctx.getColor(resId)
                } catch (ignored: Throwable) {}
            }
            return fallback
        }

        fun blend(c1: Int, c2: Int, ratio: Float): Int {
            val inv = 1f - ratio
            val a = Math.round(Color.alpha(c1) * inv + Color.alpha(c2) * ratio)
            val r = Math.round(Color.red(c1) * inv + Color.red(c2) * ratio)
            val g = Math.round(Color.green(c1) * inv + Color.green(c2) * ratio)
            val b = Math.round(Color.blue(c1) * inv + Color.blue(c2) * ratio)
            return Color.argb(a, r, g, b)
        }

        fun withAlpha(color: Int, alpha: Int): Int {
            return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))
        }

        fun dp(ctx: Context, n: Int): Int = dp(ctx, n.toFloat())

        fun dp(ctx: Context, n: Float): Int {
            return Math.round(n * ctx.getResources().getDisplayMetrics().density)
        }

        fun applyEdgeToEdge(act: Activity, t: Theme) {
            val w = act.getWindow()
            if (Build.VERSION.SDK_INT >= 30) {
                w.setDecorFitsSystemWindows(false)
            }
            w.setStatusBarColor(Color.TRANSPARENT)
            w.setNavigationBarColor(Color.TRANSPARENT)
            val lightBg = Color.luminance(t.bg) > 0.5
            val decor = w.getDecorView()
            var flags = decor.getSystemUiVisibility()
            if (Build.VERSION.SDK_INT >= 23) {
                if (lightBg) flags = flags or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                else flags = flags and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv()
            }
            if (Build.VERSION.SDK_INT >= 26) {
                if (lightBg) flags = flags or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
                else flags = flags and View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR.inv()
            }
            decor.setSystemUiVisibility(flags)
        }

        fun rounded(ctx: Context, color: Int, radiusDp: Float): GradientDrawable {
            val d = GradientDrawable()
            d.setColor(color)
            d.setCornerRadius(dp(ctx, radiusDp).toFloat())
            return d
        }

        fun roundedStroke(
            ctx: Context,
            color: Int,
            strokeColor: Int,
            strokeDp: Float,
            radiusDp: Float,
        ): GradientDrawable {
            val d = rounded(ctx, color, radiusDp)
            d.setStroke(Math.max(1, dp(ctx, strokeDp)), strokeColor)
            return d
        }

        fun rippleRounded(ctx: Context, bgColor: Int, rippleColor: Int, radiusDp: Float): Drawable {
            val content = rounded(ctx, bgColor, radiusDp)
            val mask = rounded(ctx, Color.WHITE, radiusDp)
            return RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask)
        }

        fun rippleBordered(
            ctx: Context,
            bgColor: Int,
            strokeColor: Int,
            strokeDp: Float,
            rippleColor: Int,
            radiusDp: Float,
        ): Drawable {
            val content = roundedStroke(ctx, bgColor, strokeColor, strokeDp, radiusDp)
            val mask = rounded(ctx, Color.WHITE, radiusDp)
            return RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask)
        }

        fun font(medium: Boolean): Typeface {
            return Typeface.create(
                (if (medium) "sans-serif-medium" else "sans-serif"),
                Typeface.NORMAL,
            )
        }

        fun mono(): Typeface {
            return Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        }

        fun text(ctx: Context, s: String?, sp: Float, color: Int, medium: Boolean): TextView {
            val v = TextView(ctx)
            v.setText(s)
            v.setTextSize(sp)
            v.setTextColor(color)
            v.typeface = if (medium && sp >= 18f) Typeface.create(Typeface.DEFAULT, 720, false) else font(medium)
            if (medium && sp >= 18f) v.letterSpacing = -.026f
            if (medium && sp >= 21f) v.isAccessibilityHeading = true
            return v
        }

        fun dropdown(ctx: Context, labels: Array<String>): android.widget.Spinner {
            val t = of(ctx)
            val spinner = android.widget.Spinner(ctx, android.widget.Spinner.MODE_DROPDOWN)
            spinner.setDropDownHorizontalOffset(0)
            spinner.setDropDownVerticalOffset(dp(ctx, 4f))
            spinner.addOnLayoutChangeListener { v, l, top, r, bottom, _, _, _, _ ->
                val w = r - l
                val h = bottom - top
                if (w > 0 && spinner.dropDownWidth != w) {
                    spinner.dropDownWidth = w
                }
                if (h > 0) {
                    val targetOffset = h + dp(ctx, 4f)
                    if (spinner.dropDownVerticalOffset != targetOffset) {
                        spinner.dropDownVerticalOffset = targetOffset
                    }
                }
            }
            spinner.setBackground(rippleRounded(ctx, t.surface, withAlpha(t.primary, 32), 16f))
            spinner.setPopupBackgroundDrawable(rounded(ctx, t.surfaceHigh, 18f))
            spinner.setAdapter(
                object :
                    android.widget.ArrayAdapter<String>(
                        ctx,
                        android.R.layout.simple_spinner_item,
                        labels,
                    ) {
                    private fun item(i: Int, menu: Boolean): TextView {
                        val selected = menu && i == spinner.getSelectedItemPosition()
                        val label =
                            Theme.text(
                                ctx,
                                labels[i],
                                14f,
                                (if (selected) t.onPrimaryCont else t.onSurface),
                                selected,
                            )
                        label.gravity = Gravity.CENTER_VERTICAL
                        label.setMinHeight(dp(ctx, 50f))
                        label.setPadding(dp(ctx, 14f), dp(ctx, 8f), dp(ctx, 14f), dp(ctx, 8f))
                        if (!menu) {
                            val arrow =
                                ctx.getDrawable(R.drawable.ic_arrow_drop_down)!!.mutate()
                            arrow.setTint(t.primary)
                            arrow.setBounds(0, 0, dp(ctx, 18f), dp(ctx, 18f))
                            label.setCompoundDrawablesRelativeWithIntrinsicBounds(
                                null,
                                null,
                                arrow,
                                null,
                            )
                            label.compoundDrawablePadding = dp(ctx, 8f)
                        } else if (selected) label.setBackground(rounded(ctx, t.primaryCont, 14f))
                        return label
                    }

                    override fun getView(i: Int, v: View?, p: ViewGroup): View {
                        return item(i, false)
                    }

                    override fun getDropDownView(i: Int, v: View?, p: ViewGroup): View {
                        return item(i, true)
                    }
                }
            )
            return spinner
        }

        fun pillButton(
            ctx: Context,
            label: String,
            iconRes: Int,
            bg: Int,
            fg: Int,
            ripple: Int,
            onClick: Runnable?,
        ): LinearLayout {
            val b = LinearLayout(ctx)
            b.orientation = LinearLayout.HORIZONTAL
            b.gravity = Gravity.CENTER
            b.setBackground(rippleRounded(ctx, bg, ripple, 100f))
            b.setPadding(
                dp(ctx, (if (iconRes != 0) 15 else 20)),
                dp(ctx, 11f),
                dp(ctx, 18f),
                dp(ctx, 11f),
            )
            b.setMinimumHeight(dp(ctx, 50f))
            Expressive.press(b)
            b.setClickable(true)
            b.setFocusable(true)
            if (iconRes != 0) {
                val iv = tintedIcon(ctx, iconRes, fg)
                val ilp = LinearLayout.LayoutParams(dp(ctx, 18f), dp(ctx, 18f))
                ilp.rightMargin = dp(ctx, 8f)
                iv.setLayoutParams(ilp)
                b.addView(iv)
            }
            val tv = text(ctx, label, 14f, fg, true)
            tv.setMaxLines(2)
            tv.gravity = Gravity.CENTER
            tv.ellipsize = android.text.TextUtils.TruncateAt.END
            b.addView(tv)
            b.setOnClickListener({ v -> if (onClick != null) onClick.run() })
            return b
        }

        fun iconCircleButton(
            ctx: Context,
            iconRes: Int,
            bg: Int,
            fg: Int,
            sizeDp: Int,
            desc: String,
            onClick: Runnable?,
        ): View {
            val box = LinearLayout(ctx)
            box.gravity = Gravity.CENTER
            box.setBackground(rippleRounded(ctx, bg, withAlpha(fg, 38), 100f))
            box.setLayoutParams(ViewGroup.LayoutParams(dp(ctx, sizeDp), dp(ctx, sizeDp)))
            Expressive.press(box)
            box.setContentDescription(desc)
            box.setClickable(true)
            box.setFocusable(true)
            val iv = tintedIcon(ctx, iconRes, fg)
            val iconSz = Math.round(sizeDp * 0.5F)
            iv.setLayoutParams(LinearLayout.LayoutParams(dp(ctx, iconSz), dp(ctx, iconSz)))
            box.addView(iv)
            box.setOnClickListener({ v -> if (onClick != null) onClick.run() })
            return box
        }
    }
}
