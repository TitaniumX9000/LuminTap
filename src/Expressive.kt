package net.stellafield.lumintap

import android.content.Context
import android.graphics.*
import android.view.*
import android.view.animation.OvershootInterpolator
import kotlin.math.*

internal object Expressive {
    fun shape(ctx: Context, color: Int, a: Int, b: Int, c: Int, d: Int) =
        Theme.rounded(ctx, color, 0f).apply {
            cornerRadii = intArrayOf(a,a,b,b,c,c,d,d).map { Theme.dp(ctx,it).toFloat() }.toFloatArray()
        }

    fun light(ctx: Context, color: Int): android.graphics.drawable.GradientDrawable {
        val t = Theme.of(ctx)
        return shape(ctx,color,38,38,14,38).apply {
            orientation = android.graphics.drawable.GradientDrawable.Orientation.TL_BR
            colors = intArrayOf(Theme.blend(t.surface,color,0.40f),Theme.blend(t.surface,color,0.82f),
                Theme.blend(t.surface,t.tertiaryCont,0.48f))
        }
    }

    fun press(view: View) {
        view.stateListAnimator = android.animation.StateListAnimator().apply {
            fun scale(target: Float) = android.animation.ObjectAnimator.ofPropertyValuesHolder(view,
                android.animation.PropertyValuesHolder.ofFloat("scaleX", target),
                android.animation.PropertyValuesHolder.ofFloat("scaleY", target)).apply {
                duration = if (target < 1f) 85 else 250
                if (target == 1f) interpolator = OvershootInterpolator(1.35f)
            }
            addState(intArrayOf(android.R.attr.state_pressed), scale(.95f))
            addState(intArrayOf(), scale(1f))
        }
    }

    fun bloom(path: Path, petals: Int, depth: Float) {
        path.rewind()
        for (i in 0..240) {
            val angle = i * PI / 120
            val radius = (1 - depth + depth * cos(angle * petals))
            val x = (radius * cos(angle)).toFloat()
            val y = (radius * sin(angle)).toFloat()
            if (i == 0) path.moveTo(x,y) else path.lineTo(x,y)
        }
        path.close()
    }
}

// One artwork shared by the welcome pages. Each step uses a distinct silhouette.
internal class WelcomeArt(ctx: Context, private val step: Int) : View(ctx) {
    private val t = Theme.of(ctx)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shape = Path().also { Expressive.bloom(it, intArrayOf(10,6,4,12)[step], .065f) }
    private val emblem = context.getDrawable(intArrayOf(R.drawable.ic_brand, R.drawable.ic_cat_card,
        R.drawable.ic_shield, R.drawable.ic_check)[step])!!.mutate()
    private val spark = context.getDrawable(R.drawable.ic_spark)!!.mutate()

    override fun onDraw(c: Canvas) {
        val unit = minOf(width / 320f, height / 212f)
        c.translate(width / 2f, height / 2f)
        c.scale(unit, unit)
        fill.color = t.tertiaryCont
        c.save()
        c.rotate(-22f)
        c.drawRoundRect(-145f,-46f,145f,46f,46f,46f,fill)
        c.restore()
        c.save()
        c.rotate(-12f + step * 15f)
        c.scale(96f,96f)
        fill.color = if (step == 0) Theme.blend(t.surface,t.tertiaryCont,0.68f) else t.primary
        c.drawPath(shape,fill)
        c.restore()
        val size = if (step == 0) 67 else 42
        if (step != 0) emblem.setTint(t.onPrimary)
        emblem.setBounds(-size,-size,size,size)
        emblem.draw(c)
        fun star(x: Int,y: Int,r: Int,color: Int) {
            spark.setTint(color)
            spark.setBounds(x-r,y-r,x+r,y+r)
            spark.draw(c)
        }
        star(-116,-45,19,t.primary)
        star(117,50,24,t.onTertiaryCont)
        star(138,28,8,t.primary)
        star(-140,-25,7,t.onTertiaryCont)
    }
}
