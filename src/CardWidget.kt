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
        val index = cards.indexOfFirst { it.id == store.getAutoCardId() }.coerceAtLeast(0)
        store.setAutoCardId(cards[Math.floorMod(index + delta, cards.size)].id)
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
            val active = card != null && AccessBackend(ctx).getActiveIdentity()?.sameHardware(card) == true
            val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            val click = if (card == null) Intent(ctx, Home::class.java)
                else Intent(ctx, QuickToggle::class.java).setAction(QuickToggle.ACTION_TOGGLE)
                    .putExtra(QuickToggle.EXTRA_CARD_ID, card.id)
            fun arrow(action: String) = PendingIntent.getBroadcast(ctx, 701,
                Intent(ctx, CardWidget::class.java).setAction(action), flags)
            return RemoteViews(ctx.packageName, R.layout.card_widget).apply {
                setTextViewText(R.id.widget_name, card?.name ?: ctx.getString(R.string.app_name))
                setTextViewText(R.id.widget_caption, ctx.getString(when {
                    active -> R.string.btn_stop_emu
                    card == null -> R.string.pin_empty
                    selected == null -> R.string.btn_emulate_now
                    else -> R.string.auto_default
                }))
                setInt(R.id.widget_center, "setBackgroundResource",
                    if (active) R.drawable.widget_active else R.drawable.widget_pill)
                setOnClickPendingIntent(R.id.widget_center, PendingIntent.getActivity(ctx, 702, click, flags))
                setOnClickPendingIntent(R.id.widget_prev, arrow(PREV))
                setOnClickPendingIntent(R.id.widget_next, arrow(NEXT))
            }
        }
    }
}
