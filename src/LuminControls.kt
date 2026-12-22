package net.stellafield.lumintap

import android.app.Activity
import android.content.*
import android.graphics.*
import android.view.*
import android.widget.*

internal class LuminSwitch(ctx: Context) : Switch(ctx) {
    private val t = Theme.of(ctx)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    init {
        thumbDrawable = null
        trackDrawable = null
        background = null
        minimumWidth = Theme.dp(ctx,54)
        minimumHeight = Theme.dp(ctx,48)
    }
    override fun onDraw(c: Canvas) {
        val d = resources.displayMetrics.density
        c.save()
        c.translate(width/2f,height/2f)
        c.scale(d,d)
        val on = isChecked
        val ink = if (on) t.primary else t.onSurfaceVar
        p.color = ink
        p.style = Paint.Style.FILL
        c.drawRoundRect(-26f,-16f,26f,16f,16f,16f,p)
        if (!on) {
            p.color = t.surfaceHigh
            c.drawRoundRect(-24f,-14f,24f,14f,14f,14f,p)
        }
        c.translate(if (on xor (layoutDirection == LAYOUT_DIRECTION_RTL)) 10f else -10f,0f)
        p.color = if (on) t.onPrimary else ink
        c.drawCircle(0f,0f,if (isPressed) 13f else 11f,p)
        p.color = if (on) ink else t.surface
        p.strokeWidth = 1.8f
        if (on) {
            c.drawLine(-5f,0f,-1f,4f,p)
            c.drawLine(-1f,4f,5f,-4f,p)
        } else {
            c.drawLine(-4f,-4f,4f,4f,p)
            c.drawLine(-4f,4f,4f,-4f,p)
        }
        c.restore()
    }
}

internal object LuminPages {
    fun attach(a: Activity, page: Int) {
        val t = Theme.of(a)
        fun dp(v: Int) = Theme.dp(a,v)
        fun open(i: Int) {
            if (i !in 0..2 || i == page) return
            if (i == 0) {
                a.startActivity(Intent(a,Home::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
                a.finish()
            } else {
                a.startActivity(Intent(a,SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_SCREEN,
                    if (i == 1) R.string.studio else R.string.settings_title))
                if (page != 0) a.finish()
            }
            a.overridePendingTransition(if (i > page) R.anim.slide_right else R.anim.slide_left,android.R.anim.fade_out)
        }
        val bar = LinearLayout(a).apply {
            gravity = Gravity.CENTER
            setPadding(dp(5),dp(5),dp(5),dp(5))
            background = Theme.rounded(a,t.surface,36f)
            elevation = dp(6).toFloat()
        }
        val icons = intArrayOf(R.drawable.ic_wallet,R.drawable.ic_spark,R.drawable.ic_settings)
        val labels = intArrayOf(R.string.nav_wallet,R.string.nav_studio,R.string.nav_settings)
        var start = 0f
        for (i in 0..2) {
            val selected = i == page
            val item = Theme.text(a,a.getString(labels[i]),14f,if (selected) t.primary else t.onSurfaceVar,selected)
            item.gravity = Gravity.CENTER
            item.setSingleLine()
            item.setAutoSizeTextTypeUniformWithConfiguration(11,14,1,android.util.TypedValue.COMPLEX_UNIT_SP)
            item.isSelected = selected
            item.setPadding(dp(11),0,dp(11),0)
            if (selected) {
                item.background = Theme.rounded(a,Theme.blend(t.surface,t.primary,0.16f),28f)
                val icon = a.getDrawable(icons[i])!!.mutate()
                icon.setTint(t.primary)
                icon.setBounds(0,0,dp(18),dp(18))
                item.setCompoundDrawablesRelative(icon,null,null,null)
                item.compoundDrawablePadding = dp(5)
            }
            item.setOnClickListener { open(i) }
            item.setOnTouchListener { v,e ->
                when(e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> start = e.rawX
                    MotionEvent.ACTION_UP -> if (kotlin.math.abs(e.rawX-start) > dp(36)) {
                        v.isPressed = false
                        open(page + if ((e.rawX < start) xor (bar.layoutDirection == View.LAYOUT_DIRECTION_RTL)) 1 else -1)
                        return@setOnTouchListener true
                    }
                }
                false
            }
            bar.addView(item,LinearLayout.LayoutParams(0,dp(48),if (selected) 1.36f else 1f))
        }
        val lp = FrameLayout.LayoutParams(minOf(dp(330),a.resources.displayMetrics.widthPixels-dp(24)),-2,Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
        lp.setMargins(dp(8),0,dp(8),dp(14))
        bar.setOnApplyWindowInsetsListener { _,insets ->
            lp.bottomMargin = dp(14) + insets.getInsets(WindowInsets.Type.systemBars()).bottom
            bar.requestLayout()
            insets
        }
        a.findViewById<FrameLayout>(android.R.id.content).addView(bar,lp)
    }
}
