package net.stellafield.lumintap

import net.stellafield.lumintap.Diagnostics.Event

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.nfc.NfcAdapter
import android.os.Build
import android.provider.Settings
import java.time.ZonedDateTime
import java.util.Locale

object NfcScheduler {
    const val ACTION_TICK: String = "net.stellafield.lumintap.SCHEDULE_TICK"
    private const val REQ_CODE: Int = 5100

    fun canScheduleExactAlarms(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT < 31) return true
        val am: AlarmManager? = ctx.getSystemService(AlarmManager::class.java)
        return am != null && am.canScheduleExactAlarms()
    }

    fun openExactAlarmSettings(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 31) {
            val i =
                Intent(
                        Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                        Uri.fromParts("package", ctx.packageName, null),
                    )
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (i.resolveActivity(ctx.getPackageManager()) != null) {
                try {
                    ctx.startActivity(i)
                    return true
                } catch (ignored: Throwable) {}
            }
        }
        try {
            ctx.startActivity(
                Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", ctx.packageName, null),
                    )
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return true
        } catch (ignored: Throwable) {
            return false
        }
    }

    fun formatMin(totalMin: Int): String {
        val m = ((totalMin % 1440) + 1440) % 1440
        return String.format(Locale.ROOT, "%02d:%02d", m / 60, m % 60)
    }

    private fun override(ctx: Context) = ctx.getSharedPreferences("radio_override", 0)

    fun overrideActive(ctx: Context): Boolean =
        override(ctx).getLong("until", 0) > System.currentTimeMillis()

    @Synchronized fun temporaryOn(ctx: Context): Boolean {
        val store = CardStore(ctx)
        val plan = store.schedule()
        val now = ZonedDateTime.now()
        if (!store.isScheduleEnabled() || !plan.offAt(now)) return false
        val end = plan.next(now) ?: return false
        if (!setNfcEnabled(ctx, true)) return false
        WidgetRadio.forget(ctx)
        override(ctx).edit().putLong("until", end.toInstant().toEpochMilli()).apply()
        return true
    }

    @Synchronized fun reschedule(ctx: Context, reset: Boolean = true) {
        if (reset) override(ctx).edit().clear().apply()
        val store = CardStore(ctx)
        val am: AlarmManager? = ctx.getSystemService(AlarmManager::class.java)
        if (am == null) return
        cancel(ctx)
        if (!store.isScheduleEnabled()) return
        val plan = store.schedule()
        val now = ZonedDateTime.now()
        val next: ZonedDateTime? = plan.next(now)
        if (next == null) return
        val enable = !plan.offAt(now) || overrideActive(ctx)
        WidgetRadio.forget(ctx)
        val ok = setNfcEnabled(ctx, enable)
        // The schedule can change while the adapter is already off.
        if (!enable || !ok) AppState.publish(ctx, AppState.SETTINGS)
        Diagnostics.log(ctx, if (!ok) Event.REQUEST_FAILED else if (enable) Event.REQUEST_ON else Event.REQUEST_OFF)
        val trigger = next.toInstant().toEpochMilli()
        val pi = pendingIntent(ctx)
        try {
            if (canScheduleExactAlarms(ctx)) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi)
                Diagnostics.log(ctx, Event.EXACT)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi)
                Diagnostics.log(ctx, Event.INEXACT)
            }
        } catch (ignored: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi)
            Diagnostics.log(ctx, Event.INEXACT)
        }
    }

    fun cancel(ctx: Context) {
        val am: AlarmManager? = ctx.getSystemService(AlarmManager::class.java)
        if (am != null) {
            am.cancel(pendingIntent(ctx))
        }
    }

    fun setNfcEnabled(ctx: Context, enable: Boolean, stopSession: Boolean = true): Boolean {
        if (
            ctx.checkSelfPermission(AccessBackend.PERM_WRITE_SECURE) !=
                PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        val adapter: NfcAdapter? = NfcAdapter.getDefaultAdapter(ctx)
        if (adapter == null) return false
        if (adapter.isEnabled() == enable) return true
        if (!enable) {
            val backend = AccessBackend(ctx)
            if (backend.isActiveLocally()) {
                if (!stopSession) return false
                backend.stopAndRestore()
            }
        }
        try {
            if (enable) {
                val m = NfcAdapter::class.java.getMethod("enable")
                val res = m.invoke(adapter)
                AppState.publish(ctx)
                return (true == res)
            } else {
                try {
                    val m =
                        NfcAdapter::class
                            .java
                            .getMethod("disable", Boolean::class.javaPrimitiveType!!)
                    val res = m.invoke(adapter, true)
                    AppState.publish(ctx)
                    return (true == res)
                } catch (e: NoSuchMethodException) {
                    val m = NfcAdapter::class.java.getMethod("disable")
                    val res = m.invoke(adapter)
                    AppState.publish(ctx)
                    return (true == res)
                }
            }
        } catch (t: Throwable) {
            android.util.Log.w("LuminTap", "setNfcEnabled(" + enable + ") failed", t)
            return false
        }
    }

    private fun pendingIntent(ctx: Context): PendingIntent {
        val i = Intent(ctx, NfcScheduleReceiver::class.java).setAction(ACTION_TICK)
        return PendingIntent.getBroadcast(
            ctx,
            REQ_CODE,
            i,
            (PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE),
        )
    }
}
