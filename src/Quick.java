package net.stellafield.lumintap;

import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.nfc.NfcAdapter;
import android.nfc.cardemulation.CardEmulation;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.widget.Toast;
import java.util.Collections;
import java.util.List;

/**
 * Quick Settings tile supporting one-tap toggle:
 * - While emulating: immediately stops emulation and restores default NFC
 *   routing so mobile payment apps (Google Wallet, Alipay, etc.) take over.
 * - While idle: immediately activates the auto-wake card (or first saved card);
 *   opens Home when no card is saved or permission/NFC is unavailable.
 */
public class Quick extends TileService {
    @Override
    public void onStartListening() {
        super.onStartListening();
        updateTile();
    }

    private void updateTile() {
        Tile tile = getQsTile();
        if (tile == null) return;
        AccessIdentity active = new AccessBackend(this).getActiveIdentity();
        if (active != null) {
            tile.setState(Tile.STATE_ACTIVE);
            tile.setLabel(active.name);
            if (Build.VERSION.SDK_INT >= 29) tile.setSubtitle(getString(R.string.tile_active_sub));
        } else {
            tile.setState(Tile.STATE_INACTIVE);
            tile.setLabel("LuminTap");
            if (Build.VERSION.SDK_INT >= 29) tile.setSubtitle(getString(R.string.tile_idle_sub));
        }
        tile.updateTile();
    }

    static void refresh(Context ctx) {
        try {
            requestListeningState(ctx.getApplicationContext(), new ComponentName(ctx, Quick.class));
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onClick() {
        Context app = getApplicationContext();
        AccessBackend backend = new AccessBackend(app);
        CardStore store = new CardStore(app);
        AccessIdentity active = backend.getActiveIdentity();

        if (active != null || Card.diyToolboxActive) {
            new Thread(() -> {
                stopDiyToolboxAid(app);
                AccessBackend.Result res = backend.stopAndRestore();
                StopReceiver.sendRefresh(app);
                new Handler(Looper.getMainLooper()).post(() -> {
                    Toast.makeText(app, res.message, Toast.LENGTH_SHORT).show();
                    updateTile();
                });
            }, "LuminTapTileStop").start();
            return;
        }

        AccessIdentity target = store.findById(store.getAutoCardId());
        if (target == null) {
            List<AccessIdentity> all = store.list();
            if (!all.isEmpty()) target = all.get(0);
        }
        if (target == null || backend.checkCapability() != AccessBackend.Capability.READY) {
            openHome();
            return;
        }

        final AccessIdentity chosen = target;
        new Thread(() -> {
            AccessBackend.Result res = backend.apply(chosen);
            CardStore.DiyToolboxProfile tp = store.getDiyToolboxProfile(chosen.id);
            if (res.ok && tp != null) {
                startDiyToolboxAid(app, tp);
            }
            StopReceiver.sendRefresh(app);
            new Handler(Looper.getMainLooper()).post(() -> {
                Toast.makeText(app, res.message, Toast.LENGTH_SHORT).show();
                updateTile();
            });
        }, "LuminTapTileStart").start();
    }

    private void openHome() {
        Intent i = new Intent(this, Home.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE));
        } else {
            startActivityAndCollapse(i);
        }
    }

    private static void startDiyToolboxAid(Context ctx, CardStore.DiyToolboxProfile tp) {
        try {
            NfcAdapter nfc = NfcAdapter.getDefaultAdapter(ctx);
            if (nfc == null) return;
            CardEmulation ce = CardEmulation.getInstance(nfc);
            ComponentName svc = new ComponentName(ctx, Card.class);
            if (NativeCore.isLoaded()) {
                NativeCore.configureDiyToolbox(tp.effectiveSectorKeys(), tp.payloads);
            }
            ce.registerAidsForService(svc, "other", Collections.singletonList(Card.DIY_TOOLBOX_AID));
            Card.diyToolboxActive = true;
        } catch (Throwable ignored) {}
    }

    private static void stopDiyToolboxAid(Context ctx) {
        try {
            Card.diyToolboxActive = false;
            NfcAdapter nfc = NfcAdapter.getDefaultAdapter(ctx);
            if (nfc == null) return;
            CardEmulation ce = CardEmulation.getInstance(nfc);
            ce.removeAidsForService(new ComponentName(ctx, Card.class), "other");
        } catch (Throwable ignored) {}
    }
}
