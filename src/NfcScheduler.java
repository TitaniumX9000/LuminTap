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
import java.util.Calendar;
import java.util.Locale;

/**
 * Automatic daily NFC on/off scheduler (e.g. night quiet window 23:00 → 07:00).
 *
 * Schedule math is computed in Rust (`NativeCore.schedInOffWindow` /
 * `schedNextTransition`). System NFC toggling uses `@SystemApi` `NfcAdapter.enable()`
 * / `disable(true)` via reflection (requires `WRITE_SECURE_SETTINGS`). Exact timing
 * uses `AlarmManager.setExactAndAllowWhileIdle` when `SCHEDULE_EXACT_ALARM` is granted.
 */
final class NfcScheduler {
    static final String ACTION_TICK = "net.stellafield.lumintap.SCHEDULE_TICK";
    private static final String EXTRA_TARGET_ON = "target_on";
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

    static int currentMinuteOfDay() {
        Calendar cal = Calendar.getInstance();
        return cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE);
    }

    static boolean isInOffWindow(int nowMin, int offMin, int onMin) {
        if (NativeCore.isLoaded()) {
            return NativeCore.schedInOffWindow(nowMin, offMin, onMin);
        }
        if (offMin == onMin) return false;
        return offMin < onMin ? (nowMin >= offMin && nowMin < onMin) : (nowMin >= offMin || nowMin < onMin);
    }

    /** Returns `[targetOn (0/1), deltaMinutes]`. */
    static int[] nextTransition(int nowMin, int offMin, int onMin) {
        if (NativeCore.isLoaded()) {
            int packed = NativeCore.schedNextTransition(nowMin, offMin, onMin);
            return new int[]{(packed >> 16) & 1, packed & 0xFFFF};
        }
        if (offMin == onMin) return new int[]{1, 0};
        int dOff = ((offMin - nowMin) % 1440 + 1440) % 1440;
        int dOn = ((onMin - nowMin) % 1440 + 1440) % 1440;
        if (dOff == 0) dOff = 1440;
        if (dOn == 0) dOn = 1440;
        return dOff < dOn ? new int[]{0, dOff} : new int[]{1, dOn};
    }

    static void reschedule(Context ctx, boolean applyNow) {
        CardStore store = new CardStore(ctx);
        AlarmManager am = ctx.getSystemService(AlarmManager.class);
        if (am == null) return;

        cancel(ctx);
        if (!store.isScheduleEnabled()) return;

        int offMin = store.getScheduleOffMin();
        int onMin = store.getScheduleOnMin();
        if (offMin == onMin) return;

        int nowMin = currentMinuteOfDay();
        if (applyNow) {
            boolean shouldBeOff = isInOffWindow(nowMin, offMin, onMin);
            setNfcEnabled(ctx, !shouldBeOff);
        }

        int[] next = nextTransition(nowMin, offMin, onMin);
        boolean targetOn = next[0] == 1;
        int deltaMin = next[1];
        if (deltaMin <= 0) return;

        Calendar trigger = Calendar.getInstance();
        trigger.set(Calendar.SECOND, 0);
        trigger.set(Calendar.MILLISECOND, 0);
        trigger.add(Calendar.MINUTE, deltaMin);

        PendingIntent pi = pendingIntent(ctx, targetOn);
        try {
            if (canScheduleExactAlarms(ctx)) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger.getTimeInMillis(), pi);
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger.getTimeInMillis(), pi);
            }
        } catch (SecurityException ignored) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger.getTimeInMillis(), pi);
        }
    }

    static void cancel(Context ctx) {
        AlarmManager am = ctx.getSystemService(AlarmManager.class);
        if (am != null) {
            am.cancel(pendingIntent(ctx, true));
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

    private static PendingIntent pendingIntent(Context ctx, boolean targetOn) {
        Intent i = new Intent(ctx, NfcScheduleReceiver.class)
                .setAction(ACTION_TICK)
                .putExtra(EXTRA_TARGET_ON, targetOn);
        return PendingIntent.getBroadcast(
                ctx, REQ_CODE, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
