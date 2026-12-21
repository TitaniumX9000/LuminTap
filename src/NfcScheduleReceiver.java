package net.stellafield.lumintap;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Handles scheduled NFC on/off ticks, device reboot, and clock/timezone changes. */
public class NfcScheduleReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        Context app = context.getApplicationContext();
        CardStore store = new CardStore(app);
        if (!store.isScheduleEnabled()) return;

        // A delayed alarm may belong to an older plan or a previous time zone.
        if (NfcScheduler.ACTION_TICK.equals(action)
                || Intent.ACTION_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)
                || android.app.AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED.equals(action)
                || Intent.ACTION_TIME_CHANGED.equals(action)
                || Intent.ACTION_TIMEZONE_CHANGED.equals(action)) {
            PendingResult pr = goAsync();
            new Thread(() -> {
                try {
                    NfcScheduler.reschedule(app);
                } finally {
                    pr.finish();
                }
            }, "LuminTapSched").start();
        }
    }
}
