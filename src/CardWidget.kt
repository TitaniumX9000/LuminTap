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
        val delta = when (intent.action) {
            PREV -> -1
            NEXT -> 1
            else -> return super.onReceive(context, intent)
        }
        val store = CardStore(context)
        val cards = store.list()
        if (cards.isEmpty()) return refresh(context)
        val index = cards.indexOfFirst { it.id == store.getAutoCardId() }
        if (cards.size == 1 && index == 0) return
        val next = if (index < 0 && delta < 0) cards.lastIndex else Math.floorMod(index + delta,cards.size)
        val ui = context.getSharedPreferences("widget_ui",0)
        val side = if (delta > 0) "right" else "left"
        ui.edit().putString("direction",side).putInt(side,1-ui.getInt(side,0)).apply()
        store.setAutoCardId(cards[next].id)
        StopReceiver.sendRefresh(context)
        Quick.refresh(context)
    }

    companion object {
        private const val PREV = "net.stellafield.lumintap.PREV"
        private const val NEXT = "net.stellafield.lumintap.NEXT"

        fun refresh(ctx: Context) {
            runCatching {
                val manager = AppWidgetManager.getInstance(ctx)
                val ids = manager.getAppWidgetIds(ComponentName(ctx, CardWidget::class.java))
                if (ids.isNotEmpty()) manager.updateAppWidget(ids, views(ctx))
            }.onFailure { android.util.Log.w("LuminTap", "Widget refresh failed", it) }
        }

        internal fun views(ctx: Context): RemoteViews {
            val store = CardStore(ctx)
            val cards = store.list()
            val selected = cards.firstOrNull { it.id == store.getAutoCardId() }
            val card = selected ?: cards.firstOrNull()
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
                    selected == null -> R.string.widget_default_next
                    else -> R.string.auto_default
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
                setOnClickPendingIntent(R.id.widget_prev,arrow(PREV))
                setOnClickPendingIntent(R.id.widget_next,arrow(NEXT))
            }
        }
    }
}
