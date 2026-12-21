package net.stellafield.lumintap

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.ShapeDrawable
import android.graphics.drawable.shapes.RoundRectShape
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

class VirtualCardView : FrameLayout {
    private val card: AccessIdentity
    private val active: Boolean
    private val autoCard: Boolean
    private val hideUid: Boolean
    private val isCipher: Boolean
    private val cStart: Int
    private val cEnd: Int
    private val cAccent: Int
    private val bgPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sheenPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val patPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val borderPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bounds: RectF = RectF()
    private val arcBounds: RectF = RectF()
    private val clipPath: Path = Path()
    private val radius: Float
    private var lastW: Int = 0
    private var lastH: Int = 0

    constructor(
        ctx: Context,
        card: AccessIdentity,
        active: Boolean,
        autoCard: Boolean,
        hideUid: Boolean,
        onCardTap: Runnable?,
        onMoreTap: Runnable?,
        onUidTap: Runnable?,
    ) : this(ctx, card, active, autoCard, hideUid, false, onCardTap, onMoreTap, onUidTap, null)

    constructor(
        ctx: Context,
        card: AccessIdentity,
        active: Boolean,
        autoCard: Boolean,
        hideUid: Boolean,
        onCardTap: Runnable,
        onMoreTap: Runnable,
        onUidTap: Runnable,
        onQuickToggle: Runnable,
    ) : this(
        ctx,
        card,
        active,
        autoCard,
        hideUid,
        false,
        onCardTap,
        onMoreTap,
        onUidTap,
        onQuickToggle,
    )

    constructor(
        ctx: Context,
        card: AccessIdentity,
        active: Boolean,
        autoCard: Boolean,
        hideUid: Boolean,
        isCipher: Boolean,
        onCardTap: Runnable?,
        onMoreTap: Runnable?,
        onUidTap: Runnable?,
        onQuickToggle: Runnable?,
    ) : super(ctx) {
        this.card = card
        this.active = active
        this.autoCard = autoCard
        this.hideUid = hideUid
        this.isCipher = isCipher
        this.cStart = NativeCore.safeThemeStart(card.styleId)
        this.cEnd = NativeCore.safeThemeEnd(card.styleId)
        this.cAccent = NativeCore.safeThemeAccent(card.styleId)
        this.radius = Theme.dp(ctx, 24f).toFloat()
        setWillNotDraw(false)
        setElevation(Theme.dp(ctx, (if (active) 6 else 2)).toFloat())
        setClickable(onCardTap != null)
        setFocusable(onCardTap != null)
        val radii = floatArrayOf(radius, radius, radius, radius, radius, radius, radius, radius)
        val mask = ShapeDrawable(RoundRectShape(radii, null, null))
        setForeground(
            RippleDrawable(ColorStateList.valueOf(Theme.withAlpha(cAccent, 56)), null, mask)
        )
        patPaint.setStyle(Paint.Style.STROKE)
        patPaint.setStrokeCap(Paint.Cap.ROUND)
        borderPaint.setStyle(Paint.Style.STROKE)
        borderPaint.setStrokeWidth(Theme.dp(ctx, (if (active) 2.2F else 1f)).toFloat())
        borderPaint.setColor((if (active) Theme.withAlpha(cAccent, 235) else 654311423))
        val content = LinearLayout(ctx)
        content.orientation = LinearLayout.VERTICAL
        content.setPadding(
            Theme.dp(ctx, 20f),
            Theme.dp(ctx, 18f),
            Theme.dp(ctx, 14f),
            Theme.dp(ctx, 16f),
        )
        addView(content, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        val top = LinearLayout(ctx)
        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL
        content.addView(
            top,
            LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT),
        )
        val iconWrap = FrameLayout(ctx)
        iconWrap.setBackground(Theme.rounded(ctx, 654311423, 14f))
        val iwLp = LinearLayout.LayoutParams(Theme.dp(ctx, 40f), Theme.dp(ctx, 40f))
        iwLp.rightMargin = Theme.dp(ctx, 12f)
        iconWrap.setLayoutParams(iwLp)
        val catIv = ImageView(ctx)
        catIv.setImageResource(Theme.iconFor(card.iconId))
        catIv.setColorFilter(cAccent)
        iconWrap.addView(
            catIv,
            FrameLayout.LayoutParams(Theme.dp(ctx, 21f), Theme.dp(ctx, 21f), Gravity.CENTER),
        )
        top.addView(iconWrap)
        val nameCol = LinearLayout(ctx)
        nameCol.orientation = LinearLayout.VERTICAL
        nameCol.setLayoutParams(LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        top.addView(nameCol)
        val nameTv = Theme.text(ctx, card.name, 18f, Color.WHITE, true)
        nameTv.setSingleLine(true)
        nameTv.setEllipsize(TextUtils.TruncateAt.END)
        nameCol.addView(nameTv)
        val chipTv =
            Theme.text(
                ctx,
                ((if (isCipher) "UID + HCE \u00b7 " else "UID \u00b7 ")) + card.chipLabel(),
                11.5F,
                Theme.withAlpha(cAccent, 235),
                true,
            )
        chipTv.setSingleLine(true)
        chipTv.setEllipsize(TextUtils.TruncateAt.END)
        chipTv.setPadding(0, Theme.dp(ctx, 1f), 0, 0)
        nameCol.addView(chipTv)
        if (active && onQuickToggle == null) {
            val liveBadge =
                Theme.text(
                    ctx,
                    ctx.getString(R.string.badge_active),
                    11.5F,
                    Theme.blend(cEnd, Color.BLACK, 0.25F),
                    true,
                )
            liveBadge.setBackground(Theme.rounded(ctx, cAccent, 100f))
            liveBadge.setPadding(
                Theme.dp(ctx, 10f),
                Theme.dp(ctx, 5f),
                Theme.dp(ctx, 10f),
                Theme.dp(ctx, 5f),
            )
            val lbLp =
                LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
            lbLp.rightMargin = Theme.dp(ctx, 4f)
            liveBadge.setLayoutParams(lbLp)
            top.addView(liveBadge)
        }
        if (onQuickToggle != null) {
            val pill = LinearLayout(ctx)
            pill.orientation = LinearLayout.HORIZONTAL
            pill.gravity = Gravity.CENTER
            val pillBg = (if (active) cAccent else 738197503)
            val pillFg = (if (active) Theme.blend(cEnd, Color.BLACK, 0.35F) else Color.WHITE)
            pill.setBackground(Theme.rippleRounded(ctx, pillBg, 855638016, 100f))
            pill.setPadding(
                Theme.dp(ctx, 11f),
                Theme.dp(ctx, 6f),
                Theme.dp(ctx, 12f),
                Theme.dp(ctx, 6f),
            )
            val piv = ImageView(ctx)
            piv.setImageResource((if (active) R.drawable.ic_stop else R.drawable.ic_play))
            piv.setColorFilter(pillFg)
            val pilp = LinearLayout.LayoutParams(Theme.dp(ctx, 14f), Theme.dp(ctx, 14f))
            pilp.rightMargin = Theme.dp(ctx, 4f)
            pill.addView(piv, pilp)
            pill.addView(
                Theme.text(
                    ctx,
                    ctx.getString((if (active) R.string.btn_stop_emu else R.string.btn_start_emu)),
                    11.5F,
                    pillFg,
                    true,
                )
            )
            pill.setOnClickListener({ v -> onQuickToggle.run() })
            val qlp =
                LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
            qlp.rightMargin = Theme.dp(ctx, 2f)
            top.addView(pill, qlp)
        }
        if (onMoreTap != null) {
            top.addView(
                Theme.iconCircleButton(
                    ctx,
                    R.drawable.ic_more,
                    Color.TRANSPARENT,
                    -419430401,
                    34,
                    "More",
                    onMoreTap,
                )
            )
        }
        val bottom = LinearLayout(ctx)
        bottom.orientation = LinearLayout.HORIZONTAL
        bottom.gravity = Gravity.CENTER_VERTICAL
        val bLp = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        bLp.topMargin = Theme.dp(ctx, 22f)
        content.addView(bottom, bLp)
        val uidCol = LinearLayout(ctx)
        uidCol.orientation = LinearLayout.VERTICAL
        uidCol.setLayoutParams(LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        if (onUidTap != null) {
            uidCol.setClickable(true)
            uidCol.setOnClickListener({ v -> onUidTap.run() })
        }
        bottom.addView(uidCol)
        val uidLabel = Theme.text(ctx, "NFC-A UID", 9.5F, -1711276033, true)
        uidLabel.setLetterSpacing(0.08F)
        uidCol.addView(uidLabel)
        val uidTv = TextView(ctx)
        uidTv.setText(card.uidDisplay(hideUid))
        uidTv.setTextSize(15f)
        uidTv.setTextColor(-167772161)
        uidTv.setTypeface(Theme.mono())
        uidTv.setLetterSpacing(0.06F)
        uidTv.setPadding(0, Theme.dp(ctx, 1f), 0, 0)
        uidCol.addView(uidTv)
        if (isCipher) {
            val cipBadge =
                Theme.text(ctx, ctx.getString(R.string.badge_cipher), 10.5F, cAccent, true)
            cipBadge.setBackground(
                Theme.roundedStroke(
                    ctx,
                    Theme.withAlpha(cAccent, 38),
                    Theme.withAlpha(cAccent, 130),
                    0.8F,
                    10f,
                )
            )
            cipBadge.setPadding(
                Theme.dp(ctx, 8f),
                Theme.dp(ctx, 4f),
                Theme.dp(ctx, 8f),
                Theme.dp(ctx, 4f),
            )
            val cbLp =
                LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
            cbLp.rightMargin = Theme.dp(ctx, 6f)
            cipBadge.setLayoutParams(cbLp)
            bottom.addView(cipBadge)
        }
        if (autoCard) {
            val autoBadge =
                Theme.text(ctx, ctx.getString(R.string.badge_auto), 10.5F, cAccent, true)
            autoBadge.setBackground(
                Theme.roundedStroke(
                    ctx,
                    Theme.withAlpha(cAccent, 32),
                    Theme.withAlpha(cAccent, 115),
                    0.8F,
                    10f,
                )
            )
            autoBadge.setPadding(
                Theme.dp(ctx, 8f),
                Theme.dp(ctx, 4f),
                Theme.dp(ctx, 8f),
                Theme.dp(ctx, 4f),
            )
            val abLp =
                LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
            abLp.rightMargin = Theme.dp(ctx, 6f)
            autoBadge.setLayoutParams(abLp)
            bottom.addView(autoBadge)
        }
        val spec = TextView(ctx)
        spec.setText(card.atqaHex() + " / " + card.sakHex())
        spec.setTextSize(11f)
        spec.setTextColor(-520093697)
        spec.setTypeface(Theme.mono())
        spec.setBackground(Theme.rounded(ctx, 620756991, 10f))
        spec.setPadding(Theme.dp(ctx, 9f), Theme.dp(ctx, 4f), Theme.dp(ctx, 9f), Theme.dp(ctx, 4f))
        val sLp = LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
        sLp.rightMargin = Theme.dp(ctx, 6f)
        spec.setLayoutParams(sLp)
        bottom.addView(spec)
        if (onCardTap != null) {
            setOnClickListener({ v -> onCardTap.run() })
            setOnTouchListener(
                handle@{ v, e ->
                    if (e.getAction() == MotionEvent.ACTION_DOWN) {
                        v.animate().scaleX(0.985F).scaleY(0.985F).setDuration(90).start()
                    } else if (
                        e.getAction() == MotionEvent.ACTION_UP ||
                            e.getAction() == MotionEvent.ACTION_CANCEL
                    ) {
                        v.animate().scaleX(1f).scaleY(1f).setDuration(140).start()
                    }
                    return@handle false
                }
            )
        }
    }

    protected override fun onDraw(canvas: Canvas) {
        val w = getWidth()
        val h = getHeight()
        if (w <= 0 || h <= 0) return
        if (w != lastW || h != lastH) {
            lastW = w
            lastH = h
            bgPaint.setShader(
                LinearGradient(
                    0f,
                    0f,
                    w.toFloat(),
                    h.toFloat(),
                    cStart,
                    cEnd,
                    Shader.TileMode.CLAMP,
                )
            )
            sheenPaint.setShader(
                LinearGradient(
                    0f,
                    0f,
                    w * 0.65F,
                    h * 0.7F,
                    620756991,
                    16777215,
                    Shader.TileMode.CLAMP,
                )
            )
        }
        val inset = borderPaint.getStrokeWidth() * 0.5F
        bounds.set(inset, inset, w - inset, h - inset)
        canvas.drawRoundRect(bounds, radius, radius, bgPaint)
        canvas.drawRoundRect(bounds, radius, radius, sheenPaint)
        canvas.save()
        clipPath.reset()
        clipPath.addRoundRect(bounds, radius, radius, Path.Direction.CW)
        canvas.clipPath(clipPath)
        val pat = Math.abs(card.patternId) % 4
        if (pat == 0) {
            val cx = w * 0.9F
            val cy = h * 0.62F
            patPaint.setStrokeWidth(Theme.dp(getContext(), 2.6F).toFloat())
            patPaint.setColor(Theme.withAlpha(cAccent, (if (active) 76 else 42)))
            for (i in 1..4) {
                val rad = h * (0.14F + i * 0.16F)
                arcBounds.set(cx - rad, cy - rad, cx + rad, cy + rad)
                canvas.drawArc(arcBounds, 130f, 110f, false, patPaint)
            }
        } else if (pat == 2) {
            val step = Theme.dp(getContext(), 24f).toFloat()
            patPaint.setStrokeWidth(Theme.dp(getContext(), 1f).toFloat())
            patPaint.setColor(Theme.withAlpha(cAccent, (if (active) 44 else 26)))
            var x = step
            while (x < w) {
                canvas.drawLine(x, 0f, x, h.toFloat(), patPaint)
                x += step
            }
            var y = step
            while (y < h) {
                canvas.drawLine(0f, y, w.toFloat(), y, patPaint)
                y += step
            }
        } else if (pat == 3) {
            val step = Theme.dp(getContext(), 20f).toFloat()
            patPaint.setStrokeWidth(Theme.dp(getContext(), 1.3F).toFloat())
            patPaint.setColor(Theme.withAlpha(cAccent, (if (active) 48 else 28)))
            var x = -h.toFloat()
            while (x < w + h) {
                canvas.drawLine(x, h.toFloat(), x + h * 0.85F, 0f, patPaint)
                x += step
            }
        }
        if (active) {
            val orb = Paint(Paint.ANTI_ALIAS_FLAG)
            orb.setColor(Theme.withAlpha(cAccent, 32))
            canvas.drawCircle(w * 0.85F, h * 0.15F, h * 0.55F, orb)
        }
        canvas.restore()
        canvas.drawRoundRect(bounds, radius, radius, borderPaint)
        super.onDraw(canvas)
    }
}
