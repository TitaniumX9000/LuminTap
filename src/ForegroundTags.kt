package net.stellafield.lumintap

import android.app.Activity
import android.app.PendingIntent
import android.content.Intent
import android.nfc.NfcAdapter
import android.os.Build

// A wildcard dispatch keeps NDEF links and unmatched technologies in the foreground
// without disabling card emulation. The dedicated reader owns reader mode instead.
internal fun Activity.claimForegroundTags() {
    val adapter = NfcAdapter.getDefaultAdapter(this) ?: return
    val target = Intent(this, javaClass).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
    val flags = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
    val receiver = PendingIntent.getActivity(this, 0, target, flags)
    runCatching { adapter.enableForegroundDispatch(this, receiver, null, null) }
        .onFailure { android.util.Log.w("LuminTap", "NFC foreground dispatch unavailable", it) }
}

internal fun Activity.releaseForegroundTags() {
    runCatching { NfcAdapter.getDefaultAdapter(this)?.disableForegroundDispatch(this) }
}
