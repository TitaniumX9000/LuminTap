package net.stellafield.lumintap

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build

object Notifier {
    private const val CHANNEL_ID: String = "lumintap_active"
    private const val NOTIF_ID: Int = 1001

    private fun manager(ctx: Context): NotificationManager {
        val nm: NotificationManager? = ctx.getSystemService(NotificationManager::class.java)
        if (nm != null && Build.VERSION.SDK_INT >= 26) {
            val ch =
                NotificationChannel(
                    CHANNEL_ID,
                    ctx.getString(R.string.ui_chan),
                    NotificationManager.IMPORTANCE_LOW,
                )
            ch.setShowBadge(false)
            ch.enableVibration(false)
            ch.setSound(null, null)
            nm.createNotificationChannel(ch)
        }
        return requireNotNull(nm)
    }

    fun showActive(ctx: Context, card: AccessIdentity) {
        try {
            val nm: NotificationManager? = manager(ctx)
            if (nm == null) return
            val store = CardStore(ctx)
            val uidText = card.uidDisplay(store.isUidHidden())
            val openPi =
                PendingIntent.getActivity(
                    ctx,
                    10,
                    Intent(ctx, Home::class.java)
                        .addFlags(
                            (Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        ),
                    (PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE),
                )
            val stopPi =
                PendingIntent.getBroadcast(
                    ctx,
                    11,
                    Intent(ctx, StopReceiver::class.java).setAction(StopReceiver.ACTION_STOP),
                    (PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE),
                )
            val b =
                (if (Build.VERSION.SDK_INT >= 26) Notification.Builder(ctx, CHANNEL_ID)
                else Notification.Builder(ctx))
            b.setSmallIcon(R.drawable.ic_tile)
                .setContentTitle(ctx.getString(R.string.notif_active_title, card.name))
                .setContentText(uidText + "  \u00b7  " + card.chipLabel())
                .setColor(NativeCore.safeThemeStart(card.styleId))
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(openPi)
                .addAction(
                    Notification.Action.Builder(
                            null,
                            ctx.getString(R.string.notif_active_stop),
                            stopPi,
                        )
                        .build()
                )
            nm.notify(NOTIF_ID, b.build())
        } catch (ignored: Throwable) {}
    }

    fun clear(ctx: Context) {
        try {
            val nm: NotificationManager? = ctx.getSystemService(NotificationManager::class.java)
            if (nm != null) nm.cancel(NOTIF_ID)
        } catch (ignored: Throwable) {}
    }
}
