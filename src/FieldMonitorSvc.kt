package net.stellafield.lumintap

import net.stellafield.lumintap.Diagnostics.Event

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder

class FieldMonitorSvc : Service() {
    private var workerThread: HandlerThread? = null
    private var workerHandler: Handler? = null
    private var lastTriggerMs: Long = 0L
    private var lastFieldActive: Boolean = false
    private val revertTask: Runnable = Runnable {
        val backend = AccessBackend(this)
        if (backend.stopAutomatic()) {
            Diagnostics.log(this, Event.AUTO_RESTORED)
            StopReceiver.sendRefresh(this)
        }
    }

    private fun ensureWorker() {
        if (workerThread?.isAlive != true) {
            val thread = HandlerThread("LuminTapWorker")
            workerThread = thread
            thread.start()
            workerHandler = Handler(thread.looper)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIF_ID, buildNotificationStatic(this))
        ensureWorker()
        if (!running) {
            lastFieldActive = false
            workerHandler?.post(revertTask)
            val registered = FieldEvents.monitor(this) { active ->
                workerHandler?.post { handleRfField(active) }
            }
            Diagnostics.log(this, if (registered) Event.CALLBACK_READY else Event.CALLBACK_FAILED)
            if (registered) {
                running = true
                starting = false
                StopReceiver.sendRefresh(this)
            } else {
                starting = false
                CardStore(this).setAutoEnabled(false)
                StopReceiver.sendRefresh(this)
                stopSelf()
                return START_NOT_STICKY
            }
        } else {
            starting = false
        }
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        starting = false
        FieldEvents.monitor(this, null)
        StopReceiver.sendRefresh(this)
        if (workerHandler != null) {
            workerHandler?.removeCallbacksAndMessages(null)
            workerHandler?.post(revertTask)
            workerHandler = null
        }
        if (workerThread != null) {
            workerThread?.quitSafely()
            workerThread = null
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent): IBinder? {
        return null
    }

    private fun handleRfField(active: Boolean) {
        val now = android.os.SystemClock.elapsedRealtime()
        val rising = active && !lastFieldActive
        lastFieldActive = active
        val trigger = rising && (lastTriggerMs == 0L || now - lastTriggerMs >= COOLDOWN_MS)
        if (trigger) lastTriggerMs = now
        if (!trigger || ApduService.session != null) return
        val store = CardStore(this)
        val card: AccessIdentity? = store.findById(store.currentCardId())
        if (card == null) return
        val backend = AccessBackend(this)
        if (!store.isAutoEnabled()) return
        Diagnostics.log(this, Event.FIELD)
        if (backend.startAutomatic(card)) {
            Diagnostics.log(this, Event.AUTO_STARTED)
            TapFeedback.pulse(this)
            StopReceiver.sendRefresh(this)
        }
        if (!backend.isAutomatic()) return
        val wh: Handler? = workerHandler
        if (wh != null) {
            wh.removeCallbacks(revertTask)
            wh.postDelayed(revertTask, store.getAutoRevertSeconds() * 1000L)
        }
    }

    companion object {
        private const val CHANNEL_ID: String = "lumintap_monitor"
        private const val NOTIF_ID: Int = 1002
        private const val COOLDOWN_MS: Long = 3500L
        @Volatile var running: Boolean = false
        @Volatile var starting: Boolean = false

        fun start(ctx: Context) {
            starting = true
            val i = Intent(ctx, FieldMonitorSvc::class.java)
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i)
        }

        fun stop(ctx: Context) {
            starting = false
            ctx.stopService(Intent(ctx, FieldMonitorSvc::class.java))
        }

        fun refreshNotification(ctx: Context) {
            if (!running) return
            try {
                val nm: NotificationManager? = ctx.getSystemService(NotificationManager::class.java)
                if (nm != null) nm.notify(NOTIF_ID, buildNotificationStatic(ctx))
            } catch (ignored: Throwable) {}
        }

        private fun buildNotificationStatic(ctx: Context): Notification {
            val nm: NotificationManager? = ctx.getSystemService(NotificationManager::class.java)
            if (nm != null && Build.VERSION.SDK_INT >= 26) {
                val ch =
                    NotificationChannel(
                        CHANNEL_ID,
                        ctx.getString(R.string.ui_field),
                        NotificationManager.IMPORTANCE_MIN,
                    )
                ch.setShowBadge(false)
                ch.enableVibration(false)
                ch.setSound(null, null)
                nm.createNotificationChannel(ch)
            }
            val openPi =
                PendingIntent.getActivity(
                    ctx,
                    20,
                    Intent(ctx, Home::class.java)
                        .addFlags(
                            (Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        ),
                    (PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE),
                )
            val store = CardStore(ctx)
            val def: AccessIdentity? = store.findById(store.currentCardId())
            val text =
                (if (store.rules().isNotEmpty()) ctx.getString(R.string.notif_card_plan, store.getAutoRevertSeconds())
                else if (def != null)
                    ctx.getString(R.string.notif_mon_ready, def.name, store.getAutoRevertSeconds())
                else ctx.getString(R.string.notif_mon_idle))
            val b =
                (if (Build.VERSION.SDK_INT >= 26) Notification.Builder(ctx, CHANNEL_ID)
                else Notification.Builder(ctx))
            return b.setSmallIcon(R.drawable.ic_tile)
                .setContentTitle(ctx.getString(R.string.notif_mon_title))
                .setContentText(text)
                .setOngoing(true)
                .setContentIntent(openPi)
                .build()
        }

    }
}
