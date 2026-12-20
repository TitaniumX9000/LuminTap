package net.stellafield.lumintap;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;
import android.view.animation.LinearInterpolator;

/**
 * Animated contactless NFC wave badge rendered inside the Hero status card.
 *
 * Calm concentric arcs when Standby; expanding radar waves when Scanning;
 * warm breathing aura when actively Emulating an NFC-A card.
 */
final class PulseHeroView extends View {
    enum Mode { IDLE, SCANNING, EMULATING, WARNING }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF arcRect = new RectF();
    private Mode mode = Mode.IDLE;
    private int accentColor = 0xFF006A60;
    private float phase = 0f;
    private ValueAnimator animator;

    PulseHeroView(Context ctx) {
        super(ctx);
        paint.setStrokeCap(Paint.Cap.ROUND);
    }

    void setState(Mode newMode, int accent) {
        this.mode = newMode;
        this.accentColor = accent;
        if (newMode == Mode.SCANNING || newMode == Mode.EMULATING) {
            startAnim();
        } else {
            stopAnim();
        }
        invalidate();
    }

    private void startAnim() {
        if (animator != null && animator.isRunning()) return;
        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(mode == Mode.SCANNING ? 1800L : 2600L);
        animator.setRepeatCount(ValueAnimator.INFINITE);
        animator.setInterpolator(new LinearInterpolator());
        animator.addUpdateListener(a -> {
            phase = (float) a.getAnimatedValue();
            invalidate();
        });
        animator.start();
    }

    private void stopAnim() {
        if (animator != null) {
            animator.cancel();
            animator = null;
        }
        phase = 0f;
    }

    @Override
    protected void onDetachedFromWindow() {
        stopAnim();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;

        float cx = w * 0.50f;
        float cy = h * 0.50f;
        float maxR = Math.min(w, h) * 0.46f;

        if (mode == Mode.SCANNING || mode == Mode.EMULATING) {
            // Expanding concentric ripple rings
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Theme.dp(getContext(), mode == Mode.SCANNING ? 2.2f : 1.8f));
            for (int i = 0; i < 3; i++) {
                float p = (phase + i / 3f) % 1f;
                float r = maxR * (0.34f + p * 0.66f);
                int alpha = Math.round((1f - p) * (mode == Mode.SCANNING ? 175 : 150));
                paint.setColor(Theme.withAlpha(accentColor, alpha));
                canvas.drawCircle(cx, cy, r, paint);
            }
        } else {
            // Static architectural rings in calm Standby / Warning
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Theme.dp(getContext(), 1.4f));
            paint.setColor(Theme.withAlpha(accentColor, 32));
            canvas.drawCircle(cx, cy, maxR * 0.92f, paint);
            paint.setColor(Theme.withAlpha(accentColor, 54));
            canvas.drawCircle(cx, cy, maxR * 0.68f, paint);
        }

        // Solid inner emblem circle
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Theme.withAlpha(accentColor, mode == Mode.IDLE ? 28 : 42));
        canvas.drawCircle(cx, cy, maxR * 0.46f, paint);

        // Crisp contactless glyph inside emblem
        float gShift = -maxR * 0.14f;
        float gx = cx + gShift;
        paint.setColor(accentColor);
        canvas.drawCircle(gx, cy, maxR * 0.068f, paint);

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Theme.dp(getContext(), 2.3f));
        for (int i = 1; i <= 3; i++) {
            float rad = maxR * (0.06f + i * 0.115f);
            arcRect.set(gx - rad, cy - rad, gx + rad, cy + rad);
            int a = (mode == Mode.IDLE || mode == Mode.WARNING)
                    ? (255 - (i - 1) * 45)
                    : 255;
            paint.setColor(Theme.withAlpha(accentColor, a));
            canvas.drawArc(arcRect, -42f, 84f, false, paint);
        }
    }
}
