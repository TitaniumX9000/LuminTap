package net.stellafield.taplab;

import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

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
            tile.setLabel("TapLab");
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
        Intent i = new Intent(this, Home.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE));
        } else {
            startActivityAndCollapse(i);
        }
    }
}
