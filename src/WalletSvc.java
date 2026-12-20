package net.stellafield.lumintap;

import android.app.PendingIntent;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Icon;
import android.service.quickaccesswallet.GetWalletCardsCallback;
import android.service.quickaccesswallet.GetWalletCardsRequest;
import android.service.quickaccesswallet.GetWalletCardsResponse;
import android.service.quickaccesswallet.QuickAccessWalletService;
import android.service.quickaccesswallet.SelectWalletCardRequest;
import android.service.quickaccesswallet.WalletCard;
import java.util.ArrayList;
import java.util.List;

/** Expressive MD3 System Wallet sheet integration (QuickAccessWalletService). */
public class WalletSvc extends QuickAccessWalletService {
    private static final String ACTION_STOP = "__stop__";
    private static final String ACTION_HOME = "__home__";

    @Override
    public void onWalletCardsRequested(GetWalletCardsRequest req, GetWalletCardsCallback callback) {
        int max = Math.max(1, req.getMaxCards());
        int w = req.getCardWidthPx() > 0 ? Math.min(req.getCardWidthPx(), 960) : 720;
        int h = req.getCardHeightPx() > 0 ? Math.min(req.getCardHeightPx(), 600) : 450;

        AccessBackend backend = new AccessBackend(this);
        CardStore store = new CardStore(this);
        boolean hideUid = store.isUidHidden();
        AccessIdentity active = backend.getActiveIdentity();
        List<AccessIdentity> saved = store.list();

        List<WalletCard> out = new ArrayList<>();
        if (active != null && out.size() < max) {
            out.add(buildCard(ACTION_STOP, getString(R.string.badge_active) + " · " + getString(R.string.btn_stop_emu),
                    active.name, active.uidDisplay(hideUid) + "  ·  " + active.chipLabel(),
                    w, h, active.styleId, active.patternId, true));
        }
        for (AccessIdentity c : saved) {
            if (out.size() >= max) break;
            if (active != null && active.sameHardware(c)) continue;
            String badge = c.id.equals(store.getAutoCardId())
                    ? getString(R.string.badge_auto)
                    : getString(R.string.badge_tap_emu);
            out.add(buildCard(c.id, badge, c.name,
                    c.uidDisplay(hideUid) + "  ·  " + c.chipLabel(),
                    w, h, c.styleId, c.patternId, false));
        }
        if (out.isEmpty()) {
            out.add(buildCard(ACTION_HOME, "TAPLAB", getString(R.string.empty_title),
                    getString(R.string.wallet_long), w, h, 0, 0, false));
        }
        callback.onSuccess(new GetWalletCardsResponse(out, 0));
    }

    @Override public void onWalletCardSelected(SelectWalletCardRequest req) {}
    @Override public void onWalletDismissed() {}

    private WalletCard buildCard(String cardId, String badge, String title, String subtitle,
                                 int w, int h, int styleId, int patternId, boolean active) {
        Bitmap bmp = drawCard(badge, title, subtitle, w, h, styleId, patternId, active);
        Intent intent = ACTION_HOME.equals(cardId)
                ? new Intent(this, Home.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP)
                : new Intent(this, QuickToggle.class)
                        .setAction(ACTION_STOP.equals(cardId) ? QuickToggle.ACTION_STOP : QuickToggle.ACTION_TOGGLE)
                        .putExtra(QuickToggle.EXTRA_CARD_ID, cardId)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(
                this, cardId.hashCode(), intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new WalletCard.Builder(cardId, Icon.createWithBitmap(bmp), title, pi).build();
    }

    private static Bitmap drawCard(String badge, String title, String subtitle,
                                   int w, int h, int styleId, int patternId, boolean active) {
        int cStart = NativeCore.safeThemeStart(styleId);
        int cEnd = NativeCore.safeThemeEnd(styleId);
        int cAccent = NativeCore.safeThemeAccent(styleId);

        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float r = Math.min(w, h) * 0.095f;
        RectF bounds = new RectF(0, 0, w, h);
        p.setShader(new LinearGradient(0, 0, w, h, cStart, cEnd, Shader.TileMode.CLAMP));
        c.drawRoundRect(bounds, r, r, p);
        p.setShader(null);

        p.setShader(new LinearGradient(0, 0, w * 0.65f, h * 0.65f, 0x22FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        c.drawRoundRect(bounds, r, r, p);
        p.setShader(null);

        c.save();
        Path clip = new Path();
        clip.addRoundRect(bounds, r, r, Path.Direction.CW);
        c.clipPath(clip);

        int pat = Math.abs(patternId) % 4;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        if (pat == 0) {
            p.setStrokeWidth(Math.max(4f, h * 0.015f));
            p.setColor(Theme.withAlpha(cAccent, active ? 130 : 75));
            float cx = w * 0.85f, cy = h * 0.48f;
            for (int i = 1; i <= 3; i++) {
                float rad = h * (0.06f + i * 0.085f);
                c.drawArc(new RectF(cx - rad, cy - rad, cx + rad, cy + rad), 132f, 96f, false, p);
            }
            p.setStyle(Paint.Style.FILL);
            p.setColor(Theme.withAlpha(cAccent, active ? 255 : 190));
            c.drawCircle(w * 0.80f, cy, h * 0.022f, p);
        } else if (pat == 2) {
            float step = h * 0.14f;
            p.setStrokeWidth(Math.max(2f, h * 0.005f));
            p.setColor(Theme.withAlpha(cAccent, active ? 52 : 34));
            for (float x = step; x < w; x += step) c.drawLine(x, 0, x, h, p);
            for (float y = step; y < h; y += step) c.drawLine(0, y, w, y, p);
        } else if (pat == 3) {
            float step = h * 0.12f;
            p.setStrokeWidth(Math.max(2f, h * 0.006f));
            p.setColor(Theme.withAlpha(cAccent, active ? 58 : 38));
            for (float x = -h; x < w + h; x += step) c.drawLine(x, h, x + h * 0.85f, 0, p);
        }
        c.restore();

        if (active) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(4f, h * 0.012f));
            p.setColor(Theme.withAlpha(cAccent, 200));
            float ins = h * 0.008f;
            c.drawRoundRect(new RectF(ins, ins, w - ins, h - ins), r, r, p);
        }
        p.setStyle(Paint.Style.FILL);

        p.setColor(cAccent);
        p.setTextSize(h * 0.072f);
        p.setTypeface(Theme.font(true));
        c.drawText(badge, w * 0.075f, h * 0.21f, p);

        p.setColor(0xFFFFFFFF);
        p.setTextSize(h * 0.155f);
        p.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        String shownTitle = title.length() > 14 ? title.substring(0, 13) + "…" : title;
        c.drawText(shownTitle, w * 0.075f, h * 0.56f, p);

        p.setColor(0xD8FFFFFF);
        p.setTextSize(h * 0.064f);
        p.setTypeface(Theme.mono());
        c.drawText(subtitle, w * 0.075f, h * 0.82f, p);
        return bmp;
    }
}
