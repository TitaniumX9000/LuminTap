package net.stellafield.lumintap;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/** Silent ongoing notification while an NFC-A identity is actively emulated. */
final class Notifier {
    private static final String CHANNEL_ID = "lumintap_active";
    private static final int NOTIF_ID = 1001;

    private static NotificationManager manager(Context ctx) {
        NotificationManager nm = ctx.getSystemService(NotificationManager.class);
        if (nm != null && Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID, ctx.getString(R.string.ui_chan), NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            ch.enableVibration(false);
            ch.setSound(null, null);
            nm.createNotificationChannel(ch);
        }
        return nm;
    }

    static void showActive(Context ctx, AccessIdentity card) {
        try {
            NotificationManager nm = manager(ctx);
            if (nm == null) return;
            CardStore store = new CardStore(ctx);
            String uidText = card.uidDisplay(store.isUidHidden());
            PendingIntent openPi = PendingIntent.getActivity(
                    ctx, 10,
                    new Intent(ctx, Home.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP),
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            PendingIntent stopPi = PendingIntent.getBroadcast(
                    ctx, 11,
                    new Intent(ctx, StopReceiver.class).setAction(StopReceiver.ACTION_STOP),
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Notification.Builder b = Build.VERSION.SDK_INT >= 26
                    ? new Notification.Builder(ctx, CHANNEL_ID)
                    : new Notification.Builder(ctx);
            b.setSmallIcon(R.drawable.ic_tile)
                    .setContentTitle(ctx.getString(R.string.notif_active_title, card.name))
                    .setContentText(uidText + "  ·  " + card.chipLabel())
                    .setColor(NativeCore.safeThemeStart(card.styleId))
                    .setOngoing(true)
                    .setOnlyAlertOnce(true)
                    .setContentIntent(openPi)
                    .addAction(new Notification.Action.Builder(null, ctx.getString(R.string.notif_active_stop), stopPi).build());
            nm.notify(NOTIF_ID, b.build());
        } catch (Throwable ignored) {
        }
    }

    static void clear(Context ctx) {
        try {
            NotificationManager nm = ctx.getSystemService(NotificationManager.class);
            if (nm != null) nm.cancel(NOTIF_ID);
        } catch (Throwable ignored) {
        }
    }
}
