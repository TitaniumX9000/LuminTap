package net.stellafield.lumintap;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

public class StopReceiver extends BroadcastReceiver {
    static final String ACTION_STOP = "net.stellafield.lumintap.BROADCAST_STOP";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (!ACTION_STOP.equals(intent == null ? "" : intent.getAction())) return;
        Context app = context.getApplicationContext();
        PendingResult pr = goAsync();
        new Thread(() -> {
            try {
                AccessBackend.Result res = new AccessBackend(app).stopAndRestore();
                sendRefresh(app);
                new Handler(Looper.getMainLooper()).post(() ->
                        Toast.makeText(app, res.ok ? app.getString(R.string.ui_stopped) : res.message, Toast.LENGTH_SHORT).show());
            } finally {
                pr.finish();
            }
        }, "LuminTapStop").start();
    }

    static void sendRefresh(Context ctx) {
        ctx.sendBroadcast(new Intent(Home.ACTION_STATE_CHANGED).setPackage(ctx.getPackageName()));
    }
}
