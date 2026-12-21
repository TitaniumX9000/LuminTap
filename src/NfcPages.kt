package net.stellafield.lumintap

import android.app.Activity
import android.content.Intent
import android.provider.Settings

object NfcPages {
    fun open(host: Activity) {
        for (page in
            arrayOf(
                Settings.ACTION_NFC_SETTINGS,
                Settings.Panel.ACTION_NFC,
                Settings.ACTION_WIRELESS_SETTINGS,
                Settings.ACTION_SETTINGS,
            )) {
            try {
                host.startActivity(Intent(page))
                return
            } catch (ignored: Exception) {}
        }
        android.widget.Toast.makeText(host, R.string.ui_no_page, android.widget.Toast.LENGTH_SHORT)
            .show()
    }
}
