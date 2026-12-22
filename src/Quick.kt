package net.stellafield.lumintap

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.nfc.NfcAdapter
import android.nfc.cardemulation.CardEmulation
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import java.util.Collections

class Quick : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        updateTile()
    }

    private fun updateTile() {
        val tile: Tile? = getQsTile()
        if (tile == null) return
        val active: AccessIdentity? = AccessBackend(this).getActiveIdentity()
        if (active != null) {
            tile.setState(Tile.STATE_ACTIVE)
            tile.setLabel(active.name)
            if (Build.VERSION.SDK_INT >= 29) tile.setSubtitle(getString(R.string.tile_active_sub))
        } else {
            tile.setState(Tile.STATE_INACTIVE)
            tile.setLabel("LuminTap")
            if (Build.VERSION.SDK_INT >= 29) tile.setSubtitle(getString(R.string.tile_idle_sub))
        }
        tile.updateTile()
    }

    override fun onClick() {
        val app = getApplicationContext()
        val backend = AccessBackend(app)
        val store = CardStore(app)
        val active: AccessIdentity? = backend.getActiveIdentity()
        if (active != null || Card.diyToolboxActive) {
            Thread(
                    Runnable {
                        stopDiyToolboxAid(app)
                        val res = backend.stopAndRestore()
                        StopReceiver.sendRefresh(app)
                        Handler(Looper.getMainLooper())
                            .post(
                                Runnable {
                                    Toast.makeText(app, res.message, Toast.LENGTH_SHORT).show()
                                    updateTile()
                                }
                            )
                    },
                    "LuminTapTileStop",
                )
                .start()
            return
        }
        var target: AccessIdentity? = store.findById(store.currentCardId())
        if (target == null) {
            val all = store.list()
            if (!all.isEmpty()) target = all.get(0)
        }
        val missing = AccessGuide.uidTarget(backend)
        if (target == null || missing != 0) {
            openHome(if (target == null) 0 else missing)
            return
        }
        val chosen = target
        Thread(
                Runnable {
                    val res = backend.apply(chosen)
                    val tp: CardStore.DiyToolboxProfile? = store.getDiyToolboxProfile(chosen.id)
                    if (res.ok && tp != null) {
                        startDiyToolboxAid(app, tp)
                    }
                    StopReceiver.sendRefresh(app)
                    Handler(Looper.getMainLooper())
                        .post(
                            Runnable {
                                Toast.makeText(app, res.message, Toast.LENGTH_SHORT).show()
                                updateTile()
                            }
                        )
                },
                "LuminTapTileStart",
            )
            .start()
    }

    private fun openHome(target: Int = 0) {
        val i =
            (if (target == 0) Intent(this, Home::class.java) else AccessGuide.intent(this,target))
                .addFlags((Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(
                PendingIntent.getActivity(this, target, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            )
        } else {
            startActivityAndCollapse(i)
        }
    }

    companion object {
        fun refresh(ctx: Context) {
            try {
                requestListeningState(
                    ctx.getApplicationContext(),
                    ComponentName(ctx, Quick::class.java),
                )
            } catch (ignored: Throwable) {}
        }

        private fun startDiyToolboxAid(ctx: Context, tp: CardStore.DiyToolboxProfile) {
            try {
                val nfc: NfcAdapter? = NfcAdapter.getDefaultAdapter(ctx)
                if (nfc == null) return
                val ce = CardEmulation.getInstance(nfc)
                val svc = ComponentName(ctx, Card::class.java)
                DiyProtocol.configure(tp.effectiveSectorKeys(), tp.payloads)
                ce.registerAidsForService(
                    svc,
                    "other",
                    Collections.singletonList(Card.DIY_TOOLBOX_AID),
                )
                Card.diyToolboxActive = true
            } catch (ignored: Throwable) {}
        }

        private fun stopDiyToolboxAid(ctx: Context) {
            try {
                Card.diyToolboxActive = false
                val nfc: NfcAdapter? = NfcAdapter.getDefaultAdapter(ctx)
                if (nfc == null) return
                val ce = CardEmulation.getInstance(nfc)
                ce.removeAidsForService(ComponentName(ctx, Card::class.java), "other")
            } catch (ignored: Throwable) {}
        }
    }
}
