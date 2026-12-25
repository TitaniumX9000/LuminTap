package net.stellafield.lumintap

import android.content.Context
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

    fun enable(c: Context): Boolean {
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
