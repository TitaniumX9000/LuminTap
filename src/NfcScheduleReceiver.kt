package net.stellafield.lumintap

import net.stellafield.lumintap.Diagnostics.Event

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class NfcScheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent == null) return
        val action = intent.getAction()
        val app = context.getApplicationContext()
        if (action == FieldMonitorSvc.PLAN_TICK) {
            FieldMonitorSvc.refreshPlan()
            return
        }
        if (action == android.app.AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED)
            FieldMonitorSvc.refreshPlan()
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) WalletHce.sync(app)
        if (action == Automation.EXPIRE || action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED ||
            action == android.app.AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED) {
            AccessBackend(app).expireTemporary(action == Intent.ACTION_BOOT_COMPLETED)
        }
        val store = CardStore(app)
        if (!store.isScheduleEnabled()) return
        if (
            (NfcScheduler.ACTION_TICK == action) ||
                (Intent.ACTION_BOOT_COMPLETED == action) ||
                (Intent.ACTION_MY_PACKAGE_REPLACED == action) ||
                (android.app.AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED ==
                    action) ||
                (Intent.ACTION_TIME_CHANGED == action) ||
                (Intent.ACTION_TIMEZONE_CHANGED == action)
        ) {
            if (action == NfcScheduler.ACTION_TICK) Diagnostics.log(app, Event.ALARM_TICK)
            val pr = goAsync()
            Thread(
                    Runnable {
                        try {
                            NfcScheduler.reschedule(app, action == Intent.ACTION_TIME_CHANGED ||
                                action == Intent.ACTION_TIMEZONE_CHANGED || action == Intent.ACTION_BOOT_COMPLETED)
                        } finally {
                            pr.finish()
                        }
                    },
                    "LuminTapSched",
                )
                .start()
        }
    }
}
