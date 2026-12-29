package net.stellafield.lumintap

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import android.os.Handler
import android.widget.Toast

class MiniWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        CardWidget.refreshMini(context, manager)
    }
}

class CardWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        refresh(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        val mini = intent.action == MINI
        if (mini || intent.action == TOGGLE) {
            if (context.getSystemService(android.app.KeyguardManager::class.java).isDeviceLocked) return
            val card = target(context, mini) ?: run {
                if (mini) Toast.makeText(context, R.string.mini_empty, Toast.LENGTH_SHORT).show()
                return refresh(context)
            }
            if (card.id != intent.data?.schemeSpecificPart || intent.getBooleanExtra("active",false) != running(context,card)) return refresh(context)
            val stop = intent.getBooleanExtra("active", false)
            if (!stop && card.locked) return WalletHce.toggle(context, card.id)
            if (ApduService.session != null || Card.diyToolboxActive || busy) return
            val app = context.applicationContext
            val main = Handler(app.mainLooper)
            val pending = goAsync()
            busy = true
            val completed = java.util.concurrent.atomic.AtomicBoolean()
            val finishGuard = Runnable {
                if (completed.compareAndSet(false, true)) {
                    busy = false
                    pending.finish()
                }
            }
            main.postDelayed(finishGuard, 7500)
            fun finish(error: String? = null) {
                if (!completed.compareAndSet(false, true)) return
                main.removeCallbacks(finishGuard)
                busy = false
                if (error != null) Toast.makeText(app, error, Toast.LENGTH_LONG).show()
                pending.finish()
                refresh(app)
                AppState.publish(app, AppState.SESSION)
                Quick.refresh(app)
                WidgetRadio.releaseIfIdle(app)
            }
            fun proceed() {
                if (completed.get()) return WidgetRadio.releaseIfIdle(app)
                if (app.getSystemService(android.app.KeyguardManager::class.java).isDeviceLocked ||
                    ApduService.session != null || Card.diyToolboxActive) return finish()
                // A different card may have been selected while the radio was starting.
                val current = target(app, mini)
                if (current?.id != card.id || running(app, current) != stop) return finish()
                val uid = current.identity
                if (uid == null) {
                    WalletHce.toggle(app, current.id)
                    return finish()
                }
                Thread {
                    val backend = AccessBackend(app)
                    val result = if (stop) backend.stopAndRestore() else backend.apply(uid)
                    main.post { finish(if (result.ok) null else result.message) }
                }.start()
            }
            if (stop) proceed() else Thread {
                val ready = runCatching {
                    WidgetRadio.awaitReady(app, card.identity != null, completed)
                }.getOrDefault(false)
                main.post {
                    if (completed.get()) WidgetRadio.releaseIfIdle(app)
                    else if (ready) proceed()
                    else finish(app.getString(R.string.widget_radio_failed))
                }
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
        if (target.identity != null) store.setAutoCardId(target.id, true) else refresh(context, true)
        AppState.publish(context)
        Quick.refresh(context)
    }

    companion object {
        internal var busy = false
            private set
        private const val MINI = "net.stellafield.lumintap.MINI_TOGGLE"
        private fun target(c: Context, mini: Boolean): CardFace? {
            if (!mini) return selected(c, faces(c))
            val store = CardStore(c)
            return store.findById(store.getAutoCardId())?.let { CardFace.uid(it) }
        }

        internal fun refreshMini(ctx: Context, manager: AppWidgetManager) {
            val ids = manager.getAppWidgetIds(ComponentName(ctx, MiniWidget::class.java))
            if (ids.isEmpty()) return
            val card = target(ctx, true)
            val active = card != null && running(ctx, card)
            val anim = android.animation.ValueAnimator.areAnimatorsEnabled()
            val idleInk = if (card == null) ctx.getColor(R.color.widget_ink) else -1
            val views = RemoteViews(ctx.packageName, R.layout.mini_widget).apply {
                setImageViewBitmap(R.id.mini_art, card?.let { CardArt.widget(ctx, it) })
                setViewVisibility(R.id.mini_bloom, if (active && anim) android.view.View.VISIBLE else android.view.View.GONE)
                setViewVisibility(R.id.mini_bloom_static, if (active && !anim) android.view.View.VISIBLE else android.view.View.GONE)
                setImageViewResource(R.id.mini_icon, when {
                    card == null -> R.drawable.ic_cat_card
                    active -> R.drawable.live_check
                    else -> R.drawable.mini_badge
                })
                setTextViewText(R.id.mini_name, card?.name ?: ctx.getString(R.string.mini_widget))
                setTextColor(R.id.mini_name, idleInk)
                setContentDescription(R.id.mini_toggle, if (card == null) ctx.getString(R.string.mini_empty)
                    else card.name + " · " + ctx.getString(if (active) R.string.widget_live else R.string.widget_idle))
                setOnClickPendingIntent(R.id.mini_toggle, toggleIntent(ctx, card, active, MINI))
            }
            manager.updateAppWidget(ids, views)
        }

        private fun toggleIntent(ctx: Context, card: CardFace?, active: Boolean, action: String): PendingIntent {
            val intent = Intent(ctx, CardWidget::class.java).setAction(action).putExtra("active", active)
                .setData(android.net.Uri.fromParts("card", card?.id ?: "none", null))
            return PendingIntent.getBroadcast(ctx, if (active) 703 else 702, intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }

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

        fun refresh(ctx: Context, animate: Boolean = false) {
            runCatching {
                val manager = AppWidgetManager.getInstance(ctx)
                refreshMini(ctx, manager)
                val ids = manager.getAppWidgetIds(ComponentName(ctx, CardWidget::class.java))
                if (ids.isNotEmpty()) manager.updateAppWidget(ids, views(ctx, animate))
            }.onFailure { android.util.Log.w("LuminTap", "Widget refresh failed", it) }
        }

        private fun running(ctx: Context,card: CardFace) = card.let { face ->
                face.identity?.let { AccessBackend(ctx).getActiveIdentity()?.sameHardware(it) == true }
                    ?: WalletHce.active(ctx,face.id)
            }

        internal fun views(ctx: Context, animate: Boolean = false): RemoteViews {
            val card = selected(ctx,faces(ctx))
            val active = card != null && running(ctx,card)
            val anim = android.animation.ValueAnimator.areAnimatorsEnabled()
            val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            fun arrow(action: String) = PendingIntent.getBroadcast(ctx, 701,
                Intent(ctx, CardWidget::class.java).setAction(action), flags)
            val onBloom = 0xFF073E38.toInt()
            val ink = if (card == null) ctx.getColor(R.color.widget_ink) else -1
            val density = ctx.resources.displayMetrics.density
            val padH = (8 * density).toInt()
            val padV = (1 * density).toInt()
            return RemoteViews(ctx.packageName, R.layout.card_widget).apply {
                setViewVisibility(R.id.live_ring, if (active) android.view.View.VISIBLE else android.view.View.GONE)
                setViewVisibility(R.id.card_badge_idle, if (!active && card != null) android.view.View.VISIBLE else android.view.View.GONE)
                setViewVisibility(R.id.card_badge_bloom, if (active && anim) android.view.View.VISIBLE else android.view.View.GONE)
                setViewVisibility(R.id.card_badge_bloom_static, if (active && !anim) android.view.View.VISIBLE else android.view.View.GONE)
                setImageViewResource(R.id.card_badge_icon, when {
                    card == null -> R.drawable.ic_cat_card
                    active -> R.drawable.mini_check
                    else -> R.drawable.mini_badge
                })
                setInt(R.id.card_badge_icon, "setColorFilter", if (active) onBloom else ink)
                val ui = ctx.getSharedPreferences("widget_ui",0)
                val right = ui.getString("direction","right") == "right"
                val child = ui.getInt(if (right) "right" else "left",0)
                val names = intArrayOf(R.id.name_left0,R.id.name_left1,R.id.name_right0,R.id.name_right1)
                val captions = intArrayOf(R.id.caption_left0,R.id.caption_left1,R.id.caption_right0,R.id.caption_right1)
                val images = intArrayOf(R.id.art_left0,R.id.art_left1,R.id.art_right0,R.id.art_right1)
                val scrims = intArrayOf(R.id.scrim_left0,R.id.scrim_left1,R.id.scrim_right0,R.id.scrim_right1)
                val chevs = intArrayOf(R.id.chev_left0,R.id.chev_left1,R.id.chev_right0,R.id.chev_right1)
                val caption = ctx.getString(when {
                    card == null -> R.string.pin_empty
                    active -> R.string.widget_live
                    card.locked -> R.string.widget_key
                    else -> R.string.widget_idle
                })
                val bitmap = card?.let { CardArt.widget(ctx,it) }
                setImageViewBitmap(R.id.widget_underlay,bitmap)
                // A launcher may re-inflate the widget on any update. Populate both
                // slots so a static refresh never has to replay the slide animation.
                val first = if (right) 2 else 0
                for (slot in first..first + 1) {
                    setTextViewText(names[slot],card?.name ?: ctx.getString(R.string.app_name))
                    setTextViewText(captions[slot],caption)
                    setImageViewBitmap(images[slot],bitmap)
                    setViewVisibility(scrims[slot], if (card != null) android.view.View.VISIBLE else android.view.View.GONE)
                    setViewVisibility(chevs[slot], if (card != null) android.view.View.VISIBLE else android.view.View.GONE)
                    setTextColor(names[slot],ink)
                    setInt(captions[slot], "setBackgroundResource", if (active) R.drawable.live_chip else 0)
                    setViewPadding(
                        captions[slot],
                        if (active) padH else 0,
                        if (active) padV else 0,
                        if (active) padH else 0,
                        if (active) padV else 0,
                    )
                    setTextColor(captions[slot], when {
                        active -> onBloom
                        card == null -> ink
                        else -> 0xD9FFFFFF.toInt()
                    })
                }
                setViewVisibility(if (right) R.id.flip_left else R.id.flip_right,android.view.View.GONE)
                val current = if (right) R.id.flip_right else R.id.flip_left
                setViewVisibility(current,android.view.View.VISIBLE)
                if (animate) setDisplayedChild(current,child)
                setOnClickPendingIntent(R.id.widget_toggle, toggleIntent(ctx, card, active, TOGGLE))
                setOnClickPendingIntent(R.id.widget_next,arrow(NEXT))
            }
        }
    }
}
