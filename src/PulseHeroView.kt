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

    private val bloom = android.graphics.Path().also { Expressive.bloom(it,10,.06f) }
    private val emblem by lazy { requireNotNull(context.getDrawable(R.drawable.ic_brand)) }

    override fun onDraw(canvas: Canvas) {
        val radius = minOf(width,height) * .495f
        if (radius <= 0f) return
        canvas.translate(width/2f, height/2f)
        canvas.save()
        canvas.rotate(phase * 72f)
        canvas.scale(radius,radius)
        paint.color = if (mode == Mode.IDLE) 0xff201b38.toInt() else accentColor
        canvas.drawPath(bloom,paint)
        canvas.restore()
        val side = (radius * (.71f + .035f * kotlin.math.sin(phase * 2 * Math.PI))).toInt()
        emblem.setBounds(-side,-side,side,side)
        emblem.draw(canvas)
    }
}
