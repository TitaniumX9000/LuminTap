package net.stellafield.lumintap

import net.stellafield.lumintap.Diagnostics.Event

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.nfc.NfcAdapter
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.VibrationEffect
import android.os.Vibrator
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import java.util.concurrent.Executor
import java.util.function.Consumer

class FieldMonitorSvc : Service() {
    private var workerThread: HandlerThread? = null
    private var workerHandler: Handler? = null
    private var oemExt: Any? = null
    private var callbackProxy: Any? = null
    private var unregisterMethod: Method? = null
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
            val registered = registerOemCallback()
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
        unregisterOemCallback()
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

    private fun registerOemCallback(): Boolean {
        val nfc: NfcAdapter? = NfcAdapter.getDefaultAdapter(this)
        if (nfc == null) return false
        if (
            checkSelfPermission(AccessBackend.PERM_WRITE_SECURE) !=
                PackageManager.PERMISSION_GRANTED
        )
            return false
        try {
            val getExt = NfcAdapter::class.java.getMethod("getNfcOemExtension")
            val oemCls = Class.forName("android.nfc.NfcOemExtension")
            val cbCls = Class.forName("android.nfc.NfcOemExtension\$Callback")
            val reg = oemCls.getMethod("registerCallback", Executor::class.java, cbCls)
            unregisterMethod = oemCls.getMethod("unregisterCallback", cbCls)
            oemExt = getExt.invoke(nfc)
            if (oemExt == null) return false
            callbackProxy =
                Proxy.newProxyInstance(
                    cbCls.getClassLoader(),
                    arrayOf(cbCls),
                    callback@{ proxy, method, args ->
                        val name = method.getName()
                        if (("hashCode" == name)) return@callback System.identityHashCode(proxy)
                        if (("equals" == name))
                            return@callback args != null && args.size == 1 && proxy === args[0]
                        if (("toString" == name)) return@callback "LuminTapOemCallback"
                        if (("onRfFieldDetected" == name) && args != null && args.size == 1) {
                            val active = (true == args[0])
                            val wh: Handler? = workerHandler
                            if (wh != null) wh.post(Runnable { handleRfField(active) })
                            return@callback null
                        }
                        if (("onEnableRequested" == name) || ("onDisableRequested" == name)) {
                            acceptBoolean(args, true)
                            return@callback null
                        }
                        if (
                            ("onApplyRouting" == name) ||
                                ("onNdefRead" == name) ||
                                ("onTagDispatch" == name) ||
                                ("onRoutingChanged" == name) ||
                                ("onNdefMessage" == name)
                        ) {
                            acceptBoolean(args, false)
                            return@callback null
                        }
                        if (("onGetOemAppSearchIntent" == name) && args != null && args.size >= 2) {
                            acceptNull(args[args.size - 1])
                            return@callback null
                        }
                        return@callback null
                    },
                )
            reg.invoke(oemExt, Executor { it.run() }, callbackProxy)
            return true
        } catch (t: Throwable) {
            android.util.Log.w("LuminTap", "registerOemCallback failed", t)
            return false
        }
    }

    private fun unregisterOemCallback() {
        try {
            if (oemExt != null && unregisterMethod != null && callbackProxy != null) {
                unregisterMethod?.invoke(oemExt, callbackProxy)
            }
        } catch (ignored: Throwable) {}
        oemExt = null
        callbackProxy = null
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
            if (store.isAutoHaptic()) tickHaptic()
            StopReceiver.sendRefresh(this)
        }
        if (!backend.isAutomatic()) return
        val wh: Handler? = workerHandler
        if (wh != null) {
            wh.removeCallbacks(revertTask)
            wh.postDelayed(revertTask, store.getAutoRevertSeconds() * 1000L)
        }
    }

    private fun tickHaptic() {
        try {
            val v: Vibrator? = getSystemService(Vibrator::class.java)
            if (v != null && v.hasVibrator()) {
                v.vibrate(VibrationEffect.createOneShot(45, VibrationEffect.DEFAULT_AMPLITUDE))
            }
        } catch (ignored: Throwable) {}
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

        private fun acceptBoolean(args: Array<Any>?, `val`: Boolean) {
            if (args == null) return
            for (a in args) {
                if (a is Consumer<*>) {
                    (a as Consumer<Boolean>).accept(`val`)
                    return
                }
            }
        }

        private fun acceptNull(arg: Any) {
            if (arg is Consumer<*>) {
                (arg as Consumer<Any?>).accept(null)
            }
        }
    }
}
