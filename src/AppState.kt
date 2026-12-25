package net.stellafield.lumintap

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper

// One package-scoped invalidation per burst. Readers always consult the stores.
internal object AppState {
    const val ACTION = "net.stellafield.lumintap.STATE_CHANGED"
    const val SESSION = 1
    const val WALLET = 2
    const val SETTINGS = 4
    const val PLAN = 8
    const val ALL = SESSION or WALLET or SETTINGS or PLAN
    private val main = Handler(Looper.getMainLooper())
    private var pending = 0

    fun changes(intent: Intent) = intent.getIntExtra("changes", ALL)

    @Synchronized fun publish(context: Context, changes: Int = ALL) {
        val queued = pending != 0
        pending = pending or changes
        if (queued) return
        val app = context.applicationContext
        main.post {
            val mask = synchronized(this) { pending.also { pending = 0 } }
            app.sendBroadcast(Intent(ACTION).setPackage(app.packageName).putExtra("changes", mask))
        }
    }
}
