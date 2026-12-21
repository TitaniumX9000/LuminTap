package net.stellafield.lumintap

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.view.animation.LinearInterpolator

class PulseHeroView : View {
    enum class Mode {
        IDLE,
        SCANNING,
        EMULATING,
        WARNING,
    }

    private val paint: Paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val arcRect: RectF = RectF()
    private var mode: Mode = Mode.IDLE
    private var accentColor: Int = -16749984
    private var phase: Float = 0f
    private var animator: ValueAnimator? = null

    constructor(ctx: Context) : super(ctx) {
        paint.setStrokeCap(Paint.Cap.ROUND)
    }

    fun setState(newMode: Mode, accent: Int) {
        this.mode = newMode
        this.accentColor = accent
        if (newMode == Mode.SCANNING || newMode == Mode.EMULATING) {
            startAnim()
        } else {
            stopAnim()
        }
        invalidate()
    }

    private fun startAnim() {
        if (animator?.isRunning == true) return
        val animation = ValueAnimator.ofFloat(0f, 1f)
        animator = animation
        animation.setDuration((if (mode == Mode.SCANNING) 1800L else 2600L))
        animation.setRepeatCount(ValueAnimator.INFINITE)
        animation.setInterpolator(LinearInterpolator())
        animation.addUpdateListener({ a ->
            phase = a.animatedValue as Float
            invalidate()
        })
        animation.start()
    }

    private fun stopAnim() {
        if (animator != null) {
            animator?.cancel()
            animator = null
        }
        phase = 0f
    }

    protected override fun onDetachedFromWindow() {
        stopAnim()
        super.onDetachedFromWindow()
    }

    protected override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = getWidth()
        val h = getHeight()
        if (w <= 0 || h <= 0) return
        val cx = w * 0.5F
        val cy = h * 0.5F
        val maxR = Math.min(w, h) * 0.46F
        if (mode == Mode.SCANNING || mode == Mode.EMULATING) {
            paint.setStyle(Paint.Style.STROKE)
            paint.setStrokeWidth(
                Theme.dp(getContext(), (if (mode == Mode.SCANNING) 2.2F else 1.8F)).toFloat()
            )
            for (i in 0 until 3) {
                val p = (phase + i / 3f) % 1f
                val r = maxR * (0.34F + p * 0.66F)
                val alpha = Math.round((1f - p) * ((if (mode == Mode.SCANNING) 175 else 150)))
                paint.setColor(Theme.withAlpha(accentColor, alpha))
                canvas.drawCircle(cx, cy, r, paint)
            }
        } else {
            paint.setStyle(Paint.Style.STROKE)
            paint.setStrokeWidth(Theme.dp(getContext(), 1.4F).toFloat())
            paint.setColor(Theme.withAlpha(accentColor, 32))
            canvas.drawCircle(cx, cy, maxR * 0.92F, paint)
            paint.setColor(Theme.withAlpha(accentColor, 54))
            canvas.drawCircle(cx, cy, maxR * 0.68F, paint)
        }
        paint.setStyle(Paint.Style.FILL)
        paint.setColor(Theme.withAlpha(accentColor, (if (mode == Mode.IDLE) 28 else 42)))
        canvas.drawCircle(cx, cy, maxR * 0.46F, paint)
        val gShift = -maxR * 0.14F
        val gx = cx + gShift
        paint.setColor(accentColor)
        canvas.drawCircle(gx, cy, maxR * 0.068F, paint)
        paint.setStyle(Paint.Style.STROKE)
        paint.setStrokeWidth(Theme.dp(getContext(), 2.3F).toFloat())
        for (i in 1..3) {
            val rad = maxR * (0.06F + i * 0.115F)
            arcRect.set(gx - rad, cy - rad, gx + rad, cy + rad)
            val a = (if ((mode == Mode.IDLE || mode == Mode.WARNING)) (255 - (i - 1) * 45) else 255)
            paint.setColor(Theme.withAlpha(accentColor, a))
            canvas.drawArc(arcRect, -42f, 84f, false, paint)
        }
    }
}
