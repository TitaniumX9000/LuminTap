package net.stellafield.lumintap

import android.animation.ValueAnimator
import android.app.Activity
import kotlin.math.abs
import kotlin.math.roundToInt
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

internal class LuminPages(
    private val a: Activity,
    wallet: View,
    private val create: (Int) -> View,
    private val onChange: (Boolean) -> Unit
) {
    private val t = Theme.of(a)
    private fun dp(v: Int) = Theme.dp(a,v)
    private val container = a.findViewById<FrameLayout>(android.R.id.content)
    private val panels = arrayOf<View?>(wallet,null,null)
    private val icons = intArrayOf(R.drawable.ic_wallet,R.drawable.ic_spark,R.drawable.ic_settings)
    private val labels = intArrayOf(R.string.nav_wallet,R.string.nav_studio,R.string.nav_settings)
    var current = 0
        private set

    private var position = 0f
    private var motion: ValueAnimator? = null
    private val slop = ViewConfiguration.get(a).scaledTouchSlop
    private val indicator = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Theme.blend(t.surface,t.primary,0.16f)
    }

    private val bar = object : LinearLayout(a) {
        private var startX = 0f
        private var startY = 0f
        private var origin = 0f
        private var dragging = false
        private var velocity: VelocityTracker? = null

        override fun dispatchDraw(canvas: Canvas) {
            val first = getChildAt(0)
            val x = first.left + (getChildAt(1).left - first.left) * position
            val radius = first.height / 2f
            canvas.drawRoundRect(x,first.top.toFloat(),x + first.width,first.bottom.toFloat(),
                radius,radius,indicator)
            super.dispatchDraw(canvas)
        }

        override fun dispatchTouchEvent(e: MotionEvent): Boolean {
            val rtl = layoutDirection == View.LAYOUT_DIRECTION_RTL
            val sign = if (rtl) -1f else 1f
            val stride = (width - paddingLeft - paddingRight) / 3f
            if (e.actionMasked == MotionEvent.ACTION_DOWN) {
                startX = e.x
                startY = e.y
                dragging = false
                velocity?.recycle()
                velocity = VelocityTracker.obtain()
            }
            velocity?.addMovement(e)
            when (e.actionMasked) {
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.x - startX
                    if (!dragging && abs(dx) > slop && abs(dx) > abs(e.y - startY)) {
                        dragging = true
                        motion?.cancel()
                        origin = position
                        // Cancel the original button press so release cannot also click it.
                        val cancel = MotionEvent.obtain(e)
                        cancel.action = MotionEvent.ACTION_CANCEL
                        super.dispatchTouchEvent(cancel)
                        cancel.recycle()
                    }
                    if (dragging) {
                        move((origin + sign * dx / stride).coerceIn(0f,2f))
                        return true
                    }
                }
                MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val tracker = velocity
                    tracker?.computeCurrentVelocity(1000)
                    val speed = (tracker?.xVelocity ?: 0f) * sign
                    tracker?.recycle()
                    velocity = null
                    if (dragging) {
                        dragging = false
                        val target = if (e.actionMasked == MotionEvent.ACTION_UP)
                            (position + (speed * 0.085f / stride).coerceIn(-0.48f,0.48f))
                                .roundToInt().coerceIn(0,2)
                        else current
                        open(target)
                        return true
                    }
                }
            }
            return super.dispatchTouchEvent(e)
        }
    }.apply {
            gravity = Gravity.CENTER
            setPadding(dp(5),dp(5),dp(5),dp(5))
            background = Theme.rounded(a,t.surface,36f)
            elevation = dp(6).toFloat()
        }

    init {
        for (i in 0..2) {
            val item = Theme.text(a,a.getString(labels[i]),14f,t.onSurfaceVar,true)
            item.gravity = Gravity.CENTER
            item.setSingleLine()
            item.setAutoSizeTextTypeUniformWithConfiguration(11,14,1,android.util.TypedValue.COMPLEX_UNIT_SP)
            item.setPadding(dp(5),0,dp(5),0)
            item.setOnClickListener { open(i) }
            bar.addView(item,LinearLayout.LayoutParams(0,dp(48),1f))
        }
        val lp = FrameLayout.LayoutParams(minOf(dp(330),a.resources.displayMetrics.widthPixels-dp(24)),-2,Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
        lp.setMargins(dp(8),0,dp(8),dp(14))
        bar.setOnApplyWindowInsetsListener { _,insets ->
            val bottom = dp(14) + insets.getInsets(WindowInsets.Type.systemBars()).bottom
            if (lp.bottomMargin != bottom) {
                lp.bottomMargin = bottom
                bar.requestLayout()
            }
            insets
        }
        container.addView(bar,lp)
        select(0,true)
    }

    private fun select(i: Int, selected: Boolean) {
        val v = bar.getChildAt(i) as TextView
        v.isSelected = selected
        v.setTextColor(if (selected) t.primary else t.onSurfaceVar)
        val label = a.getString(labels[i])
        if (!selected) {
            v.text = label
            return
        }
        val icon = a.getDrawable(icons[i])!!.mutate().apply {
            setTint(t.primary)
            setBounds(0,0,dp(16),dp(16))
        }
        // Measure the icon and label as one centered run.
        val span = object : android.text.style.ImageSpan(icon) {
            override fun draw(canvas: Canvas,text: CharSequence,start: Int,end: Int,
                x: Float,top: Int,y: Int,bottom: Int,paint: Paint) {
                val save = canvas.save()
                canvas.translate(x + dp(2), y + (paint.ascent() + paint.descent() - icon.bounds.height()) / 2f)
                icon.draw(canvas)
                canvas.restoreToCount(save)
            }
        }
        v.contentDescription = label
        v.text = android.text.SpannableString("\uFFFC\u2009" + label).apply {
            setSpan(span,0,1,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    private var back: Any? = null
    private fun updateBack() {
        if (android.os.Build.VERSION.SDK_INT < 33) return
        if (current == 0) {
            val callback = back as? android.window.OnBackInvokedCallback ?: return
            a.onBackInvokedDispatcher.unregisterOnBackInvokedCallback(callback)
            back = null
        } else if (back == null) {
            val callback = android.window.OnBackInvokedCallback { open(0) }
            a.onBackInvokedDispatcher.registerOnBackInvokedCallback(0,callback)
            back = callback
        }
    }

    private fun panel(i: Int): View = panels[i] ?: create(
        if (i == 1) R.string.studio else R.string.settings_title
    ).also {
        panels[i] = it
        container.addView(it,container.childCount-1,FrameLayout.LayoutParams(-1,-1))
        it.requestApplyInsets()
    }

    // One tab width moves one page. Only the two adjoining pages participate in drawing.
    private fun move(value: Float) {
        position = value
        val width = if (bar.layoutDirection == View.LAYOUT_DIRECTION_RTL) -container.width else container.width
        for (i in panels.indices) {
            val offset = i - value
            if (abs(offset) < 1f) {
                val view = panel(i)
                view.visibility = View.VISIBLE
                view.translationX = offset * width
                view.importantForAccessibility = if (i == current) View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
                    else View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            } else panels[i]?.visibility = View.INVISIBLE
        }
        bar.invalidate()
    }

    fun settle() {
        motion?.cancel()
        move(current.toFloat())
    }

    fun open(i: Int, animate: Boolean = true) {
        if (i !in panels.indices) return
        motion?.cancel()
        if (i != current) {
            select(current,false)
            current = i
            select(i,true)
            updateBack()
            onChange(i == 0)
        }
        val distance = abs(position - i)
        if (!animate || distance < 0.01f || !ValueAnimator.areAnimatorsEnabled()) return settle()
        motion = ValueAnimator.ofFloat(position,i.toFloat()).apply {
            duration = (100 + 135 * distance.coerceAtMost(1.3f)).toLong()
            interpolator = android.view.animation.DecelerateInterpolator(1.5f)
            addUpdateListener { move(it.animatedValue as Float) }
            start()
        }
    }
}
