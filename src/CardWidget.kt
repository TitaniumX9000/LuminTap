package net.stellafield.lumintap

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

class CardWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        refresh(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == TOGGLE) {
            if (context.getSystemService(android.app.KeyguardManager::class.java).isDeviceLocked) return
            val card = selected(context,faces(context)) ?: return
            if (card.id != intent.data?.schemeSpecificPart || intent.getBooleanExtra("active",false) != running(context,card)) return refresh(context)
            val uid = card.identity
            if (uid == null) return WalletHce.toggle(context,card.id)
            if (ApduService.session != null || Card.diyToolboxActive) return
            val pending = goAsync()
            Thread {
                try {
                    val backend = AccessBackend(context)
                    val result = if (backend.getActiveIdentity()?.sameHardware(uid) == true)
                        backend.stopAndRestore() else backend.apply(uid)
                    android.os.Handler(context.mainLooper).post {
                        if (!result.ok) android.widget.Toast.makeText(context,result.message,android.widget.Toast.LENGTH_LONG).show()
                        refresh(context)
                        AppState.publish(context)
                        Quick.refresh(context)
                    }
                } finally { pending.finish() }
            }.start()
            return
        }
        val delta = when (intent.action) {
            PREV -> -1
            NEXT -> 1
            else -> return super.onReceive(context, intent)
        }
        val store = CardStore(context)
        val cards = faces(context)
        if (cards.isEmpty()) return refresh(context)
        val index = cards.indexOf(selected(context,cards))
        if (cards.size == 1 && index == 0) return
        val next = if (index < 0 && delta < 0) cards.lastIndex else Math.floorMod(index + delta,cards.size)
        val ui = context.getSharedPreferences("widget_ui",0)
        val side = if (delta > 0) "right" else "left"
        ui.edit().putString("direction",side).putInt(side,1-ui.getInt(side,0)).apply()
        val target = cards[next]
        ui.edit().putString("profile",if (target.identity == null) target.id else null).apply()
        if (target.identity != null) store.setAutoCardId(target.id) else refresh(context)
        AppState.publish(context)
        Quick.refresh(context)
    }

    companion object {
        private const val TOGGLE = "net.stellafield.lumintap.WIDGET_TOGGLE"

        private fun faces(c: Context) = WalletOrder(c).cards

        private fun selected(c: Context, cards: List<CardFace>): CardFace? {
            val profile = c.getSharedPreferences("widget_ui",0).getString("profile",null)
            val uid = CardStore(c).getAutoCardId()
            return cards.find { it.id == profile } ?: cards.find { it.id == uid }
                ?: cards.firstOrNull { it.identity != null } ?: cards.firstOrNull()
        }

        private const val PREV = "net.stellafield.lumintap.PREV"
        private const val NEXT = "net.stellafield.lumintap.NEXT"

        fun refresh(ctx: Context) {
            runCatching {
                val manager = AppWidgetManager.getInstance(ctx)
                val ids = manager.getAppWidgetIds(ComponentName(ctx, CardWidget::class.java))
                if (ids.isNotEmpty()) manager.updateAppWidget(ids, views(ctx))
            }.onFailure { android.util.Log.w("LuminTap", "Widget refresh failed", it) }
        }

        private fun running(ctx: Context,card: CardFace) = card.let { face ->
                face.identity?.let { AccessBackend(ctx).getActiveIdentity()?.sameHardware(it) == true }
                    ?: WalletHce.active(ctx,face.id)
            }

        internal fun views(ctx: Context): RemoteViews {
            val card = selected(ctx,faces(ctx))
            val active = card != null && running(ctx,card)
            val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            fun arrow(action: String) = PendingIntent.getBroadcast(ctx, 701,
                Intent(ctx, CardWidget::class.java).setAction(action), flags)
            return RemoteViews(ctx.packageName, R.layout.card_widget).apply {
                val ui = ctx.getSharedPreferences("widget_ui",0)
                val right = ui.getString("direction","right") == "right"
                val child = ui.getInt(if (right) "right" else "left",0)
                val slot = (if (right) 2 else 0) + child
                val names = intArrayOf(R.id.name_left0,R.id.name_left1,R.id.name_right0,R.id.name_right1)
                val captions = intArrayOf(R.id.caption_left0,R.id.caption_left1,R.id.caption_right0,R.id.caption_right1)
                val images = intArrayOf(R.id.art_left0,R.id.art_left1,R.id.art_right0,R.id.art_right1)
                setTextViewText(names[slot],card?.name ?: ctx.getString(R.string.app_name))
                setTextViewText(captions[slot],ctx.getString(when {
                    card == null -> R.string.pin_empty
                    active -> R.string.widget_live
                    card.locked -> R.string.widget_key
                    else -> R.string.widget_idle
                }))
                val bitmap = card?.let { CardArt.widget(ctx,it) }
                setImageViewBitmap(R.id.widget_underlay,bitmap)
                setImageViewBitmap(images[slot],bitmap)
                if (card == null) {
                    setTextColor(names[slot],ctx.getColor(R.color.widget_ink))
                    setTextColor(captions[slot],ctx.getColor(R.color.widget_ink))
                } else {
                    setTextColor(names[slot],-1)
                    setTextColor(captions[slot],-1)
                }
                setViewVisibility(if (right) R.id.flip_left else R.id.flip_right,android.view.View.GONE)
                val current = if (right) R.id.flip_right else R.id.flip_left
                setViewVisibility(current,android.view.View.VISIBLE)
                setDisplayedChild(current,child)
                val toggle = Intent(ctx,CardWidget::class.java).setAction(TOGGLE).putExtra("active",active)
                    .setData(android.net.Uri.fromParts("card",card?.id ?: "none",null))
                setOnClickPendingIntent(R.id.widget_toggle,PendingIntent.getBroadcast(ctx,if (active) 703 else 702,toggle,flags))
                setOnClickPendingIntent(R.id.widget_prev,arrow(PREV))
                setOnClickPendingIntent(R.id.widget_next,arrow(NEXT))
            }
        }
    }
}
