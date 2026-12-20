package net.stellafield.lumintap;
import android.app.Activity;
import android.content.Intent;
import android.provider.Settings;
final class NfcPages {
    static void open(Activity host) {
        for (String page : new String[]{Settings.ACTION_NFC_SETTINGS, Settings.Panel.ACTION_NFC,
                Settings.ACTION_WIRELESS_SETTINGS, Settings.ACTION_SETTINGS}) {
            try { host.startActivity(new Intent(page)); return; }
            catch (android.content.ActivityNotFoundException | SecurityException ignored) {}
        }
        android.widget.Toast.makeText(host,R.string.ui_no_page,android.widget.Toast.LENGTH_SHORT).show();
    }
}

