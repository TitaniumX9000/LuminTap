package net.stellafield.lumintap

import android.content.Context
import android.nfc.NfcAdapter
import android.os.Build
import android.os.PowerManager

// Only enumerated events may reach persistent storage.
internal object Diagnostics {
    enum class Event {
        HAPTIC_FAILED, TEMP_START, TEMP_END, EXTERNAL_ACTION, RADIO_OVERRIDE,
        UID_STARTED, UID_FAILED, UID_STOP, RESTORE_FAILED, TAG_LOST, WRONG_TECH, WRONG_REPLY,
        CALLBACK_READY, CALLBACK_FAILED, FIELD, AUTO_STARTED, AUTO_RESTORED,
        ALARM_TICK, REQUEST_ON, REQUEST_OFF, REQUEST_FAILED, EXACT, INEXACT,
        HCE_READY, HCE_STOP, HCE_READ, HCE_FAIL, PEER_OK, PEER_FAIL,
        UID_READ, UID_MATCH, UID_DIFFERENT, NDEF_READ, NDEF_MATCH, NDEF_DIFFERENT
    }

    private fun prefs(c: Context) = c.getSharedPreferences("diagnostics", 0)
    fun enabled(c: Context) = prefs(c).getBoolean("enabled", false)
    fun entries(c: Context) = prefs(c).getString("events", "").orEmpty()

    @Synchronized fun enable(c: Context, value: Boolean) {
        prefs(c).edit().putBoolean("enabled", value).apply()
    }

    @Synchronized fun clear(c: Context) {
        prefs(c).edit().remove("events").apply()
    }

    @Synchronized fun log(c: Context, event: Event) {
        if (!enabled(c)) return
        val time = java.text.SimpleDateFormat("MM-dd HH:mm:ss", java.util.Locale.ROOT).format(java.util.Date())
        val lines = (time + " " + event.name + "\n" + entries(c)).lineSequence().take(48)
        prefs(c).edit().putString("events", lines.joinToString("\n").trimEnd()).apply()
    }

    fun report(c: Context, backend: AccessBackend): String =
        backend.buildCompatibilityReport() +
            "\nBuild: " + Build.ID +
            "\nManufacturer: " + Build.MANUFACTURER + " / " + Build.HARDWARE +
            "\nSecurity patch: " + Build.VERSION.SECURITY_PATCH +
            "\nNFC features: " + c.packageManager.systemAvailableFeatures.mapNotNull { it.name }
                .filter { it.startsWith("android.hardware.nfc") || it.startsWith("android.hardware.se.") }.sorted().joinToString() +
            "\nAID prefix: " + runCatching { android.nfc.cardemulation.CardEmulation.getInstance(NfcAdapter.getDefaultAdapter(c)).supportsAidPrefixRegistration() }.getOrNull() +
            "\nNFC enabled: " + (NfcAdapter.getDefaultAdapter(c)?.isEnabled == true) +
            "\nHCE feature: " + c.packageManager.hasSystemFeature("android.hardware.nfc.hce") +
            "\nRF monitor running: " + FieldMonitorSvc.running +
            "\nBattery exempt: " + c.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(c.packageName) +
            "\nBackground restricted: " + c.getSystemService(android.app.ActivityManager::class.java)?.isBackgroundRestricted +
            "\nExternal readback: not inferred\n" + entries(c)
}
