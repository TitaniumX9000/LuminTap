package net.stellafield.lumintap

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.SystemClock
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import android.nfc.NfcAdapter
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast

// Only restore NFC if this widget requested the original OFF -> ON transition.
// HCE routes can outlive the launcher process, so retain ownership across restarts.
internal object WidgetRadio {
    private const val KEY = "radio_boot"
    private fun prefs(c: Context) = c.getSharedPreferences("widget_ui", 0)
    private fun boot(c: Context) = Settings.Global.getInt(c.contentResolver, Settings.Global.BOOT_COUNT, -1)

    fun forget(c: Context) {
        if (prefs(c).contains(KEY)) prefs(c).edit().remove(KEY).apply()
    }

    // Worker only. STATE_ON is a wake-up hint, not a controller-ready guarantee.
    fun awaitReady(c: Context, uid: Boolean, cancelled: AtomicBoolean): Boolean {
        val adapter = NfcAdapter.getDefaultAdapter(c) ?: return false
        if (adapter.isEnabled) return true
        val deadline = SystemClock.elapsedRealtime() + 4500
        val signal = CountDownLatch(1)
        val listener = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.getIntExtra(NfcAdapter.EXTRA_ADAPTER_STATE, -1) == NfcAdapter.STATE_ON)
                    signal.countDown()
            }
        }
        val registered = runCatching {
            c.registerReceiver(listener, IntentFilter(NfcAdapter.ACTION_ADAPTER_STATE_CHANGED))
        }.isSuccess
        try {
            if (cancelled.get() || !enable(c)) return false
            while (!cancelled.get() && SystemClock.elapsedRealtime() < deadline) {
                if (adapter.isEnabled) {
                    // Some ROMs still configure screen state just after STATE_ON.
                    // Only the vendor UID write needs this settling interval.
                    if (uid) SystemClock.sleep(80)
                    if (adapter.isEnabled) return true
                }
                // Fall back to polling on ROMs that delay or omit the broadcast.
                if (registered && signal.count > 0) signal.await(120, TimeUnit.MILLISECONDS)
                else SystemClock.sleep(40)
            }
            return false
        } finally {
            if (registered) c.unregisterReceiver(listener)
        }
    }

    private fun enable(c: Context): Boolean {
        val adapter = NfcAdapter.getDefaultAdapter(c) ?: return false
        if (adapter.isEnabled) return true
        forget(c)
        if (!NfcScheduler.setNfcEnabled(c, true)) return false
        prefs(c).edit().putInt(KEY, boot(c)).apply()
        return true
    }

    fun releaseIfIdle(context: Context) {
        val c = context.applicationContext
        if (!prefs(c).contains(KEY)) return
        // Never query WalletHce while holding the UID backend lock or vice versa.
        Handler(Looper.getMainLooper()).post {
            if (!prefs(c).contains(KEY) || CardWidget.busy || AccessBackend(c).isActiveLocally() ||
                WalletHce.active(c) || ApduService.session != null || Card.active || Card.diyToolboxActive) return@post
            val sameBoot = prefs(c).getInt(KEY, -2) == boot(c)
            forget(c)
            if (sameBoot && NfcAdapter.getDefaultAdapter(c)?.isEnabled == true &&
                !NfcScheduler.setNfcEnabled(c, false, stopSession = false)) {
                Toast.makeText(c, R.string.widget_restore_failed, Toast.LENGTH_LONG).show()
            }
        }
    }
}
