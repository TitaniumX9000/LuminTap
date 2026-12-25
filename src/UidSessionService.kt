package net.stellafield.lumintap

import android.app.Service
import android.content.Intent

// The OEM session is tied to our process. Auto-Wake already owns its own FGS.
class UidSessionService : Service() {
    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val backend = AccessBackend(this)
        val card = backend.getActiveIdentity()
        if (card == null || backend.isAutomatic()) {
            stopSelf(startId)
        } else {
            startForeground(Notifier.NOTIF_ID, Notifier.notification(this, card))
        }
        return START_NOT_STICKY
    }
}
