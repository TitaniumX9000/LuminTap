package net.stellafield.lumintap

import android.app.AlarmManager
import android.app.KeyguardManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock

internal object Automation {
    const val EXPIRE = "net.stellafield.lumintap.EXPIRE"
    const val RUN = "net.stellafield.lumintap.RUN"
    fun vFlow(component: String, token: String) =
        "am broadcast --user current -n $component -a $RUN --es token $token"

    val durations = listOf(30, 60, 300)
    private fun prefs(c: Context) = c.getSharedPreferences("automation", 0)

    // Bind each opaque token to one saved card and duration. Never trust caller extras for either.
    @Synchronized fun issue(c: Context, id: String, seconds: Int): String {
        require(seconds in durations && CardStore(c).findById(id) != null)
        val token = java.util.UUID.randomUUID().toString()
        prefs(c).edit().putString(token, "$seconds:$id").apply()
        return token
    }

    fun count(c: Context) = prefs(c).all.size
    @Synchronized fun revoke(c: Context) = prefs(c).edit().clear().apply()
    @Synchronized fun revokeCard(c: Context, id: String) {
        val edit = prefs(c).edit()
        for ((key, value) in prefs(c).all)
            if ((value as? String)?.substringAfter(':') == id) edit.remove(key)
        edit.apply()
    }

    @Synchronized fun run(c: Context, token: String) {
        if (c.getSystemService(KeyguardManager::class.java)?.isDeviceLocked != false) return
        val action = prefs(c).getString(token, null) ?: return
        val card = CardStore(c).findById(action.substringAfter(':')) ?: return
        val duration = action.substringBefore(':').toIntOrNull() ?: return
        Diagnostics.log(c, Diagnostics.Event.EXTERNAL_ACTION)
        AccessBackend(c).temporary(card, duration)
    }

    private fun alarm(c: Context) = PendingIntent.getBroadcast(c, 5190,
        Intent(c, NfcScheduleReceiver::class.java).setAction(EXPIRE), PendingIntent.FLAG_IMMUTABLE)

    private val handler by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }
    private var pending: Runnable? = null

    fun arm(c: Context, deadline: Long): Boolean = runCatching {
        val am = requireNotNull(c.getSystemService(AlarmManager::class.java))
        am.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, deadline, alarm(c))
        // Also cover rapid successive starts while Android throttles idle alarms.
        pending?.let { handler.removeCallbacks(it) }
        val task = Runnable {
            val backend = AccessBackend(c)
            if (backend.temporaryUntil() == deadline) backend.expireTemporary(false)
        }
        pending = task
        handler.postDelayed(task, (deadline - SystemClock.elapsedRealtime()).coerceAtLeast(1))
        true
    }.getOrDefault(false)

    fun cancel(c: Context) {
        pending?.let { handler.removeCallbacks(it) }
        pending = null
        runCatching { c.getSystemService(AlarmManager::class.java)?.cancel(alarm(c)) }
    }
}

class AutomationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Automation.RUN) return
        val token = runCatching { intent.getStringExtra("token") }.getOrNull() ?: return
        if (token.length != 36 || !context.getSharedPreferences("automation", 0).contains(token)) return
        val result = goAsync()
        Thread {
            try { Automation.run(context.applicationContext, token) }
            finally { result.finish() }
        }.start()
    }
}
