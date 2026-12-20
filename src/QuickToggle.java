package net.stellafield.lumintap;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

/** Invisible trampoline invoked when tapping a card in Android's QuickAccessWallet sheet. */
public class QuickToggle extends Activity {
    static final String ACTION_STOP = "net.stellafield.lumintap.ACTION_STOP";
    static final String ACTION_TOGGLE = "net.stellafield.lumintap.ACTION_TOGGLE";
    static final String EXTRA_CARD_ID = "card_id";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Intent intent = getIntent();
        String action = intent == null ? "" : intent.getAction();
        AccessBackend backend = new AccessBackend(this);
        CardStore store = new CardStore(this);
        Context app = getApplicationContext();

        if (ACTION_STOP.equals(action)) {
            new Thread(() -> {
                AccessBackend.Result res = backend.stopAndRestore();
                StopReceiver.sendRefresh(app);
                runOnUiThread(() -> {
                    Toast.makeText(app, res.message, Toast.LENGTH_SHORT).show();
                    Quick.refresh(app);
                    finish();
                });
            }, "LuminTapQuick").start();
            return;
        }
        String id = intent == null ? null : intent.getStringExtra(EXTRA_CARD_ID);
        AccessIdentity target = store.findById(id);
        AccessIdentity active = backend.getActiveIdentity();
        if (target == null) {
            startActivity(new Intent(this, Home.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP));
            finish();
            return;
        }
        boolean stopCurrent = active != null && active.sameHardware(target);
        new Thread(() -> {
            AccessBackend.Result res = stopCurrent ? backend.stopAndRestore() : backend.apply(target);
            String msg = stopCurrent
                    ? (res.ok ? app.getString(R.string.ui_named_stop,target.name) : res.message)
                    : (res.ok ? app.getString(R.string.ui_active,target.name) : res.message);
            StopReceiver.sendRefresh(app);
            runOnUiThread(() -> {
                Toast.makeText(app, msg, Toast.LENGTH_SHORT).show();
                Quick.refresh(app);
                finish();
            });
        }, "LuminTapQuick").start();
    }
}
