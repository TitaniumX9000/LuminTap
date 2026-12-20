package net.stellafield.lumintap;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.ShapeDrawable;
import android.graphics.drawable.shapes.RoundRectShape;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Tactile, physical-card-inspired Material Design 3 virtual access card.
 *
 * Supports 8 MD3 gradient themes (Rust `palette.rs`), 8 category icons,
 * and 4 custom surface finishes:
 *   0 = Waves, 1 = Minimal, 2 = Grid, 3 = Diagonal Lines.
 */
final class VirtualCardView extends FrameLayout {
    private final AccessIdentity card;
    private final boolean active;
    private final boolean autoCard;
    private final boolean hideUid;
    private final boolean isCipher;
    private final int cStart, cEnd, cAccent;

    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint patPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bounds = new RectF();
    private final RectF arcBounds = new RectF();
    private final Path clipPath = new Path();
    private final float radius;
    private int lastW = 0, lastH = 0;

    VirtualCardView(Context ctx, AccessIdentity card, boolean active, boolean autoCard,
                    boolean hideUid, Runnable onCardTap, Runnable onMoreTap, Runnable onUidTap) {
        this(ctx, card, active, autoCard, hideUid, false, onCardTap, onMoreTap, onUidTap, null);
    }

    VirtualCardView(Context ctx, AccessIdentity card, boolean active, boolean autoCard,
                    boolean hideUid, Runnable onCardTap, Runnable onMoreTap,
                    Runnable onUidTap, Runnable onQuickToggle) {
        this(ctx, card, active, autoCard, hideUid, false, onCardTap, onMoreTap, onUidTap, onQuickToggle);
    }

    VirtualCardView(Context ctx, AccessIdentity card, boolean active, boolean autoCard,
                    boolean hideUid, boolean isCipher, Runnable onCardTap, Runnable onMoreTap,
                    Runnable onUidTap, Runnable onQuickToggle) {
        super(ctx);
        this.card = card;
        this.active = active;
        this.autoCard = autoCard;
        this.hideUid = hideUid;
        this.isCipher = isCipher;
        this.cStart = NativeCore.safeThemeStart(card.styleId);
        this.cEnd = NativeCore.safeThemeEnd(card.styleId);
        this.cAccent = NativeCore.safeThemeAccent(card.styleId);
        this.radius = Theme.dp(ctx, 24);

        setWillNotDraw(false);
        setElevation(Theme.dp(ctx, active ? 6 : 2));
        setClickable(onCardTap != null);
        setFocusable(onCardTap != null);

        float[] radii = new float[]{radius, radius, radius, radius, radius, radius, radius, radius};
        ShapeDrawable mask = new ShapeDrawable(new RoundRectShape(radii, null, null));
        setForeground(new RippleDrawable(ColorStateList.valueOf(Theme.withAlpha(cAccent, 0x38)), null, mask));

        patPaint.setStyle(Paint.Style.STROKE);
        patPaint.setStrokeCap(Paint.Cap.ROUND);
        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(Theme.dp(ctx, active ? 2.2f : 1.0f));
        borderPaint.setColor(active ? Theme.withAlpha(cAccent, 235) : 0x26FFFFFF);

        LinearLayout content = new LinearLayout(ctx);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Theme.dp(ctx, 20), Theme.dp(ctx, 18), Theme.dp(ctx, 14), Theme.dp(ctx, 16));
        addView(content, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        // Top row: category badge + name/chip + quick toggle or live badge + optional more button
        LinearLayout top = new LinearLayout(ctx);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        content.addView(top, new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        FrameLayout iconWrap = new FrameLayout(ctx);
        iconWrap.setBackground(Theme.rounded(ctx, 0x26FFFFFF, 14));
        LinearLayout.LayoutParams iwLp = new LinearLayout.LayoutParams(Theme.dp(ctx, 40), Theme.dp(ctx, 40));
        iwLp.rightMargin = Theme.dp(ctx, 12);
        iconWrap.setLayoutParams(iwLp);
        ImageView catIv = new ImageView(ctx);
        catIv.setImageResource(Theme.iconFor(card.iconId));
        catIv.setColorFilter(cAccent);
        iconWrap.addView(catIv, new FrameLayout.LayoutParams(Theme.dp(ctx, 21), Theme.dp(ctx, 21), Gravity.CENTER));
        top.addView(iconWrap);

        LinearLayout nameCol = new LinearLayout(ctx);
        nameCol.setOrientation(LinearLayout.VERTICAL);
        nameCol.setLayoutParams(new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        top.addView(nameCol);

        TextView nameTv = Theme.text(ctx, card.name, 18, Color.WHITE, true);
        nameTv.setSingleLine(true);
        nameTv.setEllipsize(TextUtils.TruncateAt.END);
        nameCol.addView(nameTv);

        TextView chipTv = Theme.text(ctx, card.chipLabel(), 11.5f, Theme.withAlpha(cAccent, 235), true);
        chipTv.setSingleLine(true);
        chipTv.setEllipsize(TextUtils.TruncateAt.END);
        chipTv.setPadding(0, Theme.dp(ctx, 1), 0, 0);
        nameCol.addView(chipTv);

        if (active && onQuickToggle == null) {
            TextView liveBadge = Theme.text(ctx, ctx.getString(R.string.badge_active), 11.5f,
                    Theme.blend(cEnd, Color.BLACK, 0.25f), true);
            liveBadge.setBackground(Theme.rounded(ctx, cAccent, 100));
            liveBadge.setPadding(Theme.dp(ctx, 10), Theme.dp(ctx, 5), Theme.dp(ctx, 10), Theme.dp(ctx, 5));
            LinearLayout.LayoutParams lbLp = new LinearLayout.LayoutParams(
                    LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            lbLp.rightMargin = Theme.dp(ctx, 4);
            liveBadge.setLayoutParams(lbLp);
            top.addView(liveBadge);
        }

        if (onQuickToggle != null) {
            LinearLayout pill = new LinearLayout(ctx);
            pill.setOrientation(LinearLayout.HORIZONTAL);
            pill.setGravity(Gravity.CENTER);
            int pillBg = active ? cAccent : 0x2BFFFFFF;
            int pillFg = active ? Theme.blend(cEnd, Color.BLACK, 0.35f) : Color.WHITE;
            pill.setBackground(Theme.rippleRounded(ctx, pillBg, 0x33000000, 100));
            pill.setPadding(Theme.dp(ctx, 11), Theme.dp(ctx, 6), Theme.dp(ctx, 12), Theme.dp(ctx, 6));
            ImageView piv = new ImageView(ctx);
            piv.setImageResource(active ? R.drawable.ic_stop : R.drawable.ic_play);
            piv.setColorFilter(pillFg);
            LinearLayout.LayoutParams pilp = new LinearLayout.LayoutParams(Theme.dp(ctx, 14), Theme.dp(ctx, 14));
            pilp.rightMargin = Theme.dp(ctx, 4);
            pill.addView(piv, pilp);
            pill.addView(Theme.text(ctx,
                    ctx.getString(active ? R.string.btn_stop_emu : R.string.btn_start_emu),
                    11.5f, pillFg, true));
            pill.setOnClickListener(v -> onQuickToggle.run());
            LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(
                    LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            qlp.rightMargin = Theme.dp(ctx, 2);
            top.addView(pill, qlp);
        }

        if (onMoreTap != null) {
            top.addView(Theme.iconCircleButton(
                    ctx, R.drawable.ic_more, Color.TRANSPARENT, 0xE6FFFFFF, 34, "More", onMoreTap));
        }

        // Bottom row: Mono-spaced UID + Auto badge + ATQA/SAK spec chip
        LinearLayout bottom = new LinearLayout(ctx);
        bottom.setOrientation(LinearLayout.HORIZONTAL);
        bottom.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        bLp.topMargin = Theme.dp(ctx, 22);
        content.addView(bottom, bLp);

        LinearLayout uidCol = new LinearLayout(ctx);
        uidCol.setOrientation(LinearLayout.VERTICAL);
        uidCol.setLayoutParams(new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        if (onUidTap != null) {
            uidCol.setClickable(true);
            uidCol.setOnClickListener(v -> onUidTap.run());
        }
        bottom.addView(uidCol);

        TextView uidLabel = Theme.text(ctx, "NFC-A UID", 9.5f, 0x99FFFFFF, true);
        uidLabel.setLetterSpacing(0.08f);
        uidCol.addView(uidLabel);

        TextView uidTv = new TextView(ctx);
        uidTv.setText(card.uidDisplay(hideUid));
        uidTv.setTextSize(15);
        uidTv.setTextColor(0xF5FFFFFF);
        uidTv.setTypeface(Theme.mono());
        uidTv.setLetterSpacing(0.06f);
        uidTv.setPadding(0, Theme.dp(ctx, 1), 0, 0);
        uidCol.addView(uidTv);

        if (isCipher) {
            TextView cipBadge = Theme.text(ctx, ctx.getString(R.string.badge_cipher), 10.5f, cAccent, true);
            cipBadge.setBackground(Theme.roundedStroke(ctx, Theme.withAlpha(cAccent, 38),
                    Theme.withAlpha(cAccent, 130), 0.8f, 10));
            cipBadge.setPadding(Theme.dp(ctx, 8), Theme.dp(ctx, 4), Theme.dp(ctx, 8), Theme.dp(ctx, 4));
            LinearLayout.LayoutParams cbLp = new LinearLayout.LayoutParams(
                    LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            cbLp.rightMargin = Theme.dp(ctx, 6);
            cipBadge.setLayoutParams(cbLp);
            bottom.addView(cipBadge);
        }

        if (autoCard) {
            TextView autoBadge = Theme.text(ctx, ctx.getString(R.string.badge_auto), 10.5f, cAccent, true);
            autoBadge.setBackground(Theme.roundedStroke(ctx, Theme.withAlpha(cAccent, 32),
                    Theme.withAlpha(cAccent, 115), 0.8f, 10));
            autoBadge.setPadding(Theme.dp(ctx, 8), Theme.dp(ctx, 4), Theme.dp(ctx, 8), Theme.dp(ctx, 4));
            LinearLayout.LayoutParams abLp = new LinearLayout.LayoutParams(
                    LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            abLp.rightMargin = Theme.dp(ctx, 6);
            autoBadge.setLayoutParams(abLp);
            bottom.addView(autoBadge);
        }

        TextView spec = new TextView(ctx);
        spec.setText(card.atqaHex() + " / " + card.sakHex());
        spec.setTextSize(11);
        spec.setTextColor(0xE0FFFFFF);
        spec.setTypeface(Theme.mono());
        spec.setBackground(Theme.rounded(ctx, 0x24FFFFFF, 10));
        spec.setPadding(Theme.dp(ctx, 9), Theme.dp(ctx, 4), Theme.dp(ctx, 9), Theme.dp(ctx, 4));
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        sLp.rightMargin = Theme.dp(ctx, 6);
        spec.setLayoutParams(sLp);
        bottom.addView(spec);

        if (onCardTap != null) {
            setOnClickListener(v -> onCardTap.run());
            setOnTouchListener((v, e) -> {
                if (e.getAction() == MotionEvent.ACTION_DOWN) {
                    v.animate().scaleX(0.985f).scaleY(0.985f).setDuration(90).start();
                } else if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL) {
                    v.animate().scaleX(1f).scaleY(1f).setDuration(140).start();
                }
                return false;
            });
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        if (w != lastW || h != lastH) {
            lastW = w;
            lastH = h;
            bgPaint.setShader(new LinearGradient(0, 0, w, h, cStart, cEnd, Shader.TileMode.CLAMP));
            sheenPaint.setShader(new LinearGradient(0, 0, w * 0.65f, h * 0.7f, 0x24FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        }

        float inset = borderPaint.getStrokeWidth() * 0.5f;
        bounds.set(inset, inset, w - inset, h - inset);
        canvas.drawRoundRect(bounds, radius, radius, bgPaint);
        canvas.drawRoundRect(bounds, radius, radius, sheenPaint);

        canvas.save();
        clipPath.reset();
        clipPath.addRoundRect(bounds, radius, radius, Path.Direction.CW);
        canvas.clipPath(clipPath);

        int pat = Math.abs(card.patternId) % 4;
        if (pat == 0) {
            // Contactless concentric wave arcs
            float cx = w * 0.90f;
            float cy = h * 0.62f;
            patPaint.setStrokeWidth(Theme.dp(getContext(), 2.6f));
            patPaint.setColor(Theme.withAlpha(cAccent, active ? 76 : 42));
            for (int i = 1; i <= 4; i++) {
                float rad = h * (0.14f + i * 0.16f);
                arcBounds.set(cx - rad, cy - rad, cx + rad, cy + rad);
                canvas.drawArc(arcBounds, 130f, 110f, false, patPaint);
            }
        } else if (pat == 2) {
            // Architectural subtle dot/line grid
            float step = Theme.dp(getContext(), 24);
            patPaint.setStrokeWidth(Theme.dp(getContext(), 1.0f));
            patPaint.setColor(Theme.withAlpha(cAccent, active ? 44 : 26));
            for (float x = step; x < w; x += step) {
                canvas.drawLine(x, 0, x, h, patPaint);
            }
            for (float y = step; y < h; y += step) {
                canvas.drawLine(0, y, w, y, patPaint);
            }
        } else if (pat == 3) {
            // Precision diagonal pinstripe lines
            float step = Theme.dp(getContext(), 20);
            patPaint.setStrokeWidth(Theme.dp(getContext(), 1.3f));
            patPaint.setColor(Theme.withAlpha(cAccent, active ? 48 : 28));
            for (float x = -h; x < w + h; x += step) {
                canvas.drawLine(x, h, x + h * 0.85f, 0, patPaint);
            }
        }
        // pat == 1 is ultra-clean Minimal (gradient + sheen only)

        if (active) {
            Paint orb = new Paint(Paint.ANTI_ALIAS_FLAG);
            orb.setColor(Theme.withAlpha(cAccent, 32));
            canvas.drawCircle(w * 0.85f, h * 0.15f, h * 0.55f, orb);
        }
        canvas.restore();

        canvas.drawRoundRect(bounds, radius, radius, borderPaint);
        super.onDraw(canvas);
    }
}
