package net.stellafield.lumintap

import net.stellafield.lumintap.Diagnostics.Event

import android.app.Notification
import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.IntentFilter
import android.nfc.NfcAdapter
import java.time.ZonedDateTime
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
    private val backend by lazy { AccessBackend(this) }
    private var workerThread: HandlerThread? = null
    private var workerHandler: Handler? = null
    private var lastTriggerMs: Long = 0L
    private var lastFieldActive: Boolean = false
    private val alarms by lazy { getSystemService(AlarmManager::class.java)!! }
    private val boundary by lazy {
        PendingIntent.getBroadcast(this, 73,
            Intent(this, NfcScheduleReceiver::class.java).setAction(PLAN_TICK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }
    private val update = Runnable { reconcile() }
    private val changes = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == NfcAdapter.ACTION_ADAPTER_STATE_CHANGED &&
                intent.getIntExtra(NfcAdapter.EXTRA_ADAPTER_STATE, -1) !in
                    listOf(NfcAdapter.STATE_ON, NfcAdapter.STATE_OFF)) return
            refreshPlan()
        }
    }

    // Serialize window transitions, RF events and the short Auto-Wake timeout.
    private fun reconcile() {
        val handler = workerHandler ?: return
        if (instance !== this) return
        handler.removeCallbacks(update)
        alarms.cancel(boundary)
        val store = CardStore(this)
        val now = ZonedDateTime.now()
        val rules = store.rules()
        val next = CardRule.nextChange(rules, now)
        if (next != null && instance === this) {
            val at = next.toInstant().toEpochMilli()
            // The handler also covers adjacent short windows under idle alarm quotas.
            handler.postDelayed(update, (at - System.currentTimeMillis()).coerceAtLeast(1))
            try {
                if (NfcScheduler.canScheduleExactAlarms(this))
                    alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, boundary)
                else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, boundary)
            } catch (_: SecurityException) {
                alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, boundary)
            }
        }
        val rule = rules.firstOrNull { it.warm && it.window.contains(now) && store.isAutoEnabled() }
        val card = rule?.takeIf { NfcAdapter.getDefaultAdapter(this)?.isEnabled == true &&
            ApduService.session == null && !Card.diyToolboxActive }?.let { store.findById(it.id) }
        val before = backend.session()
        if (!backend.reconcilePlan(card) && backend.isAutomatic()) handler.postDelayed(update, 5000)
        if (backend.session() == UidSession.PREACTIVATED) handler.removeCallbacks(revertTask)
        else if (before == UidSession.PREACTIVATED) lastTriggerMs = 0
        refreshNotification(this)
        AppState.publish(this)
    }
    private val revertTask = Runnable { restore(true) }
    private fun restore(expiring: Boolean) {
        if (backend.stopAutomatic(expiring)) {
            Diagnostics.log(this, Event.AUTO_RESTORED)
            AppState.publish(this, AppState.SESSION)
        }
    }

    private fun ensureWorker() {
        if (workerThread?.isAlive != true) {
            val thread = HandlerThread("LuminTapWorker", android.os.Process.THREAD_PRIORITY_FOREGROUND)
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
            workerHandler?.post { if (backend.session() == UidSession.AUTO_WAKE) restore(true) }
            val registered = FieldEvents.monitor(this) { active ->
                workerHandler?.post { handleRfField(active) }
            }
            Diagnostics.log(this, if (registered) Event.CALLBACK_READY else Event.CALLBACK_FAILED)
            if (registered) {
                running = true
                instance = this
                registerReceiver(changes, IntentFilter(NfcAdapter.ACTION_ADAPTER_STATE_CHANGED).apply {
                    addAction(Intent.ACTION_TIME_CHANGED)
                    addAction(Intent.ACTION_TIMEZONE_CHANGED)
                })
                refreshPlan()
                starting = false
                AppState.publish(this)
            } else {
                starting = false
                CardStore(this).setAutoEnabled(false)
                AppState.publish(this)
                stopSelf()
                return START_NOT_STICKY
            }
        } else {
            starting = false
        }
        return START_STICKY
    }

    override fun onDestroy() {
        if (instance === this) {
            instance = null
            unregisterReceiver(changes)
            alarms.cancel(boundary)
        }
        running = false
        starting = false
        FieldEvents.monitor(this, null)
        AppState.publish(this)
        if (workerHandler != null) {
            workerHandler?.removeCallbacksAndMessages(null)
            workerHandler?.post { if (instance == null) restore(false) }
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
        if (backend.session() == UidSession.PREACTIVATED) {
            TapFeedback.pulse(this)
            return
        }
        val store = CardStore(this)
        val card: AccessIdentity? = store.findById(store.currentCardId())
        if (card == null) return
        if (!store.isAutoEnabled()) return
        val started = backend.startAutomatic(card)
        Diagnostics.log(this, Event.FIELD)
        if (started) {
            Diagnostics.log(this, Event.AUTO_STARTED)
            TapFeedback.pulse(this)
            AppState.publish(this, AppState.SESSION)
        }
        if (!backend.isAutomatic()) return
        val wh: Handler? = workerHandler
        if (wh != null) {
            wh.removeCallbacks(revertTask)
            wh.postDelayed(revertTask, store.getAutoRevertSeconds() * 1000L)
        }
    }

    companion object {
        internal const val PLAN_TICK = "net.stellafield.lumintap.UID_PLAN_TICK"
        @Volatile private var instance: FieldMonitorSvc? = null
        internal fun refreshPlan() {
            instance?.let { it.workerHandler?.post(it.update) }
        }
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
                (if (AccessBackend(ctx).session() == UidSession.PREACTIVATED && def != null)
                    ctx.getString(R.string.uid_warm_ready, def.name)
                else if (store.rules().isNotEmpty()) ctx.getString(R.string.notif_card_plan, store.getAutoRevertSeconds())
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
