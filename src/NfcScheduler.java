package net.stellafield.lumintap;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.nfc.NfcAdapter;
import android.os.Build;
import android.provider.Settings;
import java.lang.reflect.Method;
import java.time.ZonedDateTime;
import java.util.Locale;

/** One alarm for the next change in the union of daily NFC-off windows. */
final class NfcScheduler {
    static final String ACTION_TICK = "net.stellafield.lumintap.SCHEDULE_TICK";
    private static final int REQ_CODE = 5100;

    static boolean canScheduleExactAlarms(Context ctx) {
        if (Build.VERSION.SDK_INT < 31) return true;
        AlarmManager am = ctx.getSystemService(AlarmManager.class);
        return am != null && am.canScheduleExactAlarms();
    }

    static boolean openExactAlarmSettings(Context ctx) {
        if (Build.VERSION.SDK_INT >= 31) {
            Intent i = new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                    Uri.fromParts("package", ctx.getPackageName(), null))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (i.resolveActivity(ctx.getPackageManager()) != null) {
                try {
                    ctx.startActivity(i);
                    return true;
                } catch (Throwable ignored) {}
            }
        }
        try {
            ctx.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", ctx.getPackageName(), null))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    static String formatMin(int totalMin) {
        int m = ((totalMin % 1440) + 1440) % 1440;
        return String.format(Locale.ROOT, "%02d:%02d", m / 60, m % 60);
    }

    static synchronized void reschedule(Context ctx) {
        CardStore store = new CardStore(ctx);
        AlarmManager am = ctx.getSystemService(AlarmManager.class);
        if (am == null) return;
        cancel(ctx);
        if (!store.isScheduleEnabled()) return;
        NfcPlan plan = store.schedule();
        ZonedDateTime now = ZonedDateTime.now();
        ZonedDateTime next = plan.next(now);
        if (next == null) return;
        setNfcEnabled(ctx, !plan.offAt(now));
        long trigger = next.toInstant().toEpochMilli();
        PendingIntent pi = pendingIntent(ctx);
        try {
            if (canScheduleExactAlarms(ctx)) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi);
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi);
            }
        } catch (SecurityException ignored) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi);
        }
    }

    static void cancel(Context ctx) {
        AlarmManager am = ctx.getSystemService(AlarmManager.class);
        if (am != null) {
            am.cancel(pendingIntent(ctx));
        }
    }

    static boolean setNfcEnabled(Context ctx, boolean enable) {
        if (ctx.checkSelfPermission(AccessBackend.PERM_WRITE_SECURE) != PackageManager.PERMISSION_GRANTED) {
            return false;
        }
        NfcAdapter adapter = NfcAdapter.getDefaultAdapter(ctx);
        if (adapter == null) return false;
        if (adapter.isEnabled() == enable) return true;

        if (!enable) {
            // Safely clear any active emulated access card before turning radio off
            AccessBackend backend = new AccessBackend(ctx);
            if (backend.isActiveLocally()) {
                backend.stopAndRestore();
            }
        }
        try {
            if (enable) {
                Method m = NfcAdapter.class.getMethod("enable");
                Object res = m.invoke(adapter);
                StopReceiver.sendRefresh(ctx);
                return Boolean.TRUE.equals(res);
            } else {
                try {
                    Method m = NfcAdapter.class.getMethod("disable", boolean.class);
                    Object res = m.invoke(adapter, Boolean.TRUE);
                    StopReceiver.sendRefresh(ctx);
                    return Boolean.TRUE.equals(res);
                } catch (NoSuchMethodException e) {
                    Method m = NfcAdapter.class.getMethod("disable");
                    Object res = m.invoke(adapter);
                    StopReceiver.sendRefresh(ctx);
                    return Boolean.TRUE.equals(res);
                }
            }
        } catch (Throwable t) {
            android.util.Log.w("LuminTap", "setNfcEnabled(" + enable + ") failed", t);
            return false;
        }
    }

    private static PendingIntent pendingIntent(Context ctx) {
        Intent i = new Intent(ctx, NfcScheduleReceiver.class)
                .setAction(ACTION_TICK);
        return PendingIntent.getBroadcast(
                ctx, REQ_CODE, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
