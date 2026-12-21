package net.stellafield.lumintap

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.widget.Toast

class StopReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (!(ACTION_STOP == (if (intent == null) "" else intent.getAction()))) return
        val app = context.getApplicationContext()
        val pr = goAsync()
        Thread(
                Runnable {
                    try {
                        val res = AccessBackend(app).stopAndRestore()
                        sendRefresh(app)
                        Handler(Looper.getMainLooper())
                            .post(
                                Runnable {
                                    Toast.makeText(
                                            app,
                                            (if (res.ok) app.getString(R.string.ui_stopped)
                                            else res.message),
                                            Toast.LENGTH_SHORT,
                                        )
                                        .show()
                                }
                            )
                    } finally {
                        pr.finish()
                    }
                },
                "LuminTapStop",
            )
            .start()
    }

    companion object {
        const val ACTION_STOP: String = "net.stellafield.lumintap.BROADCAST_STOP"

        fun sendRefresh(ctx: Context) {
            ctx.sendBroadcast(Intent(Home.ACTION_STATE_CHANGED).setPackage(ctx.packageName))
        }
    }
}
