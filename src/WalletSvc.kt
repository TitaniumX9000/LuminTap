package net.stellafield.lumintap

import android.app.PendingIntent
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Icon
import android.service.quickaccesswallet.GetWalletCardsCallback
import android.service.quickaccesswallet.GetWalletCardsRequest
import android.service.quickaccesswallet.GetWalletCardsResponse
import android.service.quickaccesswallet.QuickAccessWalletService
import android.service.quickaccesswallet.SelectWalletCardRequest
import android.service.quickaccesswallet.WalletCard
import java.util.ArrayList

class WalletSvc : QuickAccessWalletService() {
    override fun onWalletCardsRequested(
        req: GetWalletCardsRequest,
        callback: GetWalletCardsCallback,
    ) {
        val max = Math.max(1, req.getMaxCards())
        val w = (if (req.getCardWidthPx() > 0) Math.min(req.getCardWidthPx(), 960) else 720)
        val h = (if (req.getCardHeightPx() > 0) Math.min(req.getCardHeightPx(), 600) else 450)
        val backend = AccessBackend(this)
        val store = CardStore(this)
        val hideUid = store.isUidHidden()
        val active: AccessIdentity? = backend.getActiveIdentity()
        val saved = store.list()
        val out: MutableList<WalletCard> = ArrayList()
        if (active != null && out.size < max) {
            out.add(
                buildCard(
                    ACTION_STOP,
                    getString(R.string.badge_active) +
                        " \u00b7 " +
                        getString(R.string.btn_stop_emu),
                    active.name,
                    active.uidDisplay(hideUid) + "  \u00b7  " + active.chipLabel(),
                    w,
                    h,
                    active.styleId,
                    active.patternId,
                    true,
                )
            )
        }
        for (c in saved) {
            if (out.size >= max) break
            if (active != null && active.sameHardware(c)) continue
            val badge =
                (if ((c.id == store.getAutoCardId())) getString(R.string.badge_auto)
                else getString(R.string.badge_tap_emu))
            out.add(
                buildCard(
                    c.id,
                    badge,
                    c.name,
                    c.uidDisplay(hideUid) + "  \u00b7  " + c.chipLabel(),
                    w,
                    h,
                    c.styleId,
                    c.patternId,
                    false,
                )
            )
        }
        if (out.isEmpty()) {
            out.add(
                buildCard(
                    ACTION_HOME,
                    "TAPLAB",
                    getString(R.string.empty_title),
                    getString(R.string.wallet_long),
                    w,
                    h,
                    0,
                    0,
                    false,
                )
            )
        }
        callback.onSuccess(GetWalletCardsResponse(out, 0))
    }

    override fun onWalletCardSelected(req: SelectWalletCardRequest) {}

    override fun onWalletDismissed() {}

    private fun buildCard(
        cardId: String,
        badge: String,
        title: String,
        subtitle: String,
        w: Int,
        h: Int,
        styleId: Int,
        patternId: Int,
        active: Boolean,
    ): WalletCard {
        val bmp = drawCard(badge, title, subtitle, w, h, styleId, patternId, active)
        val intent =
            (if ((ACTION_HOME == cardId))
                Intent(this, Home::class.java)
                    .addFlags((Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
            else
                Intent(this, QuickToggle::class.java)
                    .setAction(
                        (if ((ACTION_STOP == cardId)) QuickToggle.ACTION_STOP
                        else QuickToggle.ACTION_TOGGLE)
                    )
                    .putExtra(QuickToggle.EXTRA_CARD_ID, cardId)
                    .addFlags((Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)))
        val pi =
            PendingIntent.getActivity(
                this,
                cardId.hashCode(),
                intent,
                (PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE),
            )
        return WalletCard.Builder(cardId, Icon.createWithBitmap(bmp), title, pi).build()
    }

    companion object {
        private const val ACTION_STOP: String = "__stop__"
        private const val ACTION_HOME: String = "__home__"

        private fun drawCard(
            badge: String,
            title: String,
            subtitle: String,
            w: Int,
            h: Int,
            styleId: Int,
            patternId: Int,
            active: Boolean,
        ): Bitmap {
            val cStart = NativeCore.safeThemeStart(styleId)
            val cEnd = NativeCore.safeThemeEnd(styleId)
            val cAccent = NativeCore.safeThemeAccent(styleId)
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            val r = Math.min(w, h) * 0.095F
            val bounds = RectF(0f, 0f, w.toFloat(), h.toFloat())
            p.setShader(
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
            c.drawRoundRect(bounds, r, r, p)
            p.setShader(null)
            p.setShader(
                LinearGradient(
                    0f,
                    0f,
                    w * 0.65F,
                    h * 0.65F,
                    587202559,
                    16777215,
                    Shader.TileMode.CLAMP,
                )
            )
            c.drawRoundRect(bounds, r, r, p)
            p.setShader(null)
            c.save()
            val clip = Path()
            clip.addRoundRect(bounds, r, r, Path.Direction.CW)
            c.clipPath(clip)
            val pat = Math.abs(patternId) % 4
            p.setStyle(Paint.Style.STROKE)
            p.setStrokeCap(Paint.Cap.ROUND)
            if (pat == 0) {
                p.setStrokeWidth(Math.max(4f, h * 0.015F))
                p.setColor(Theme.withAlpha(cAccent, (if (active) 130 else 75)))
                val cx = w * 0.85F
                val cy = h * 0.48F
                for (i in 1..3) {
                    val rad = h * (0.06F + i * 0.085F)
                    c.drawArc(RectF(cx - rad, cy - rad, cx + rad, cy + rad), 132f, 96f, false, p)
                }
                p.setStyle(Paint.Style.FILL)
                p.setColor(Theme.withAlpha(cAccent, (if (active) 255 else 190)))
                c.drawCircle(w * 0.8F, cy, h * 0.022F, p)
            } else if (pat == 2) {
                val step = h * 0.14F
                p.setStrokeWidth(Math.max(2f, h * 0.005F))
                p.setColor(Theme.withAlpha(cAccent, (if (active) 52 else 34)))
                var x = step
                while (x < w) {
                    c.drawLine(x, 0f, x, h.toFloat(), p)
                    x += step
                }
                var y = step
                while (y < h) {
                    c.drawLine(0f, y, w.toFloat(), y, p)
                    y += step
                }
            } else if (pat == 3) {
                val step = h * 0.12F
                p.setStrokeWidth(Math.max(2f, h * 0.006F))
                p.setColor(Theme.withAlpha(cAccent, (if (active) 58 else 38)))
                var x = -h.toFloat()
                while (x < w + h) {
                    c.drawLine(x, h.toFloat(), x + h * 0.85F, 0f, p)
                    x += step
                }
            }
            c.restore()
            if (active) {
                p.setStyle(Paint.Style.STROKE)
                p.setStrokeWidth(Math.max(4f, h * 0.012F))
                p.setColor(Theme.withAlpha(cAccent, 200))
                val ins = h * 0.008F
                c.drawRoundRect(RectF(ins, ins, w - ins, h - ins), r, r, p)
            }
            p.setStyle(Paint.Style.FILL)
            p.setColor(cAccent)
            p.setTextSize(h * 0.072F)
            p.setTypeface(Theme.font(true))
            c.drawText(badge, w * 0.075F, h * 0.21F, p)
            p.setColor(-1)
            p.setTextSize(h * 0.155F)
            p.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD))
            val shownTitle = (if (title.length > 14) title.substring(0, 13) + "\u2026" else title)
            c.drawText(shownTitle, w * 0.075F, h * 0.56F, p)
            p.setColor(-654311425)
            p.setTextSize(h * 0.064F)
            p.setTypeface(Theme.mono())
            c.drawText(subtitle, w * 0.075F, h * 0.82F, p)
            return bmp
        }
    }
}
