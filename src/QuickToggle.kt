package net.stellafield.lumintap

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Toast

class QuickToggle : LocalActivity() {
    protected override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val intent: Intent? = getIntent()
        val action = (if (intent == null) "" else intent.getAction())
        val profile = intent?.getStringExtra(HceProfiles.ID)
        if (profile != null) {
            if (HceProfiles.list(this,null).any { it.id == profile }) {
                if (!WalletHce.active(this,profile) && HceProfiles.data(this,profile).getInt("auth",0) != 0)
                    startActivity(Intent(this,Home::class.java))
                else WalletHce.toggle(this,profile)
            }
            finish()
            return
        }
        val backend = AccessBackend(this)
        val store = CardStore(this)
        val app = getApplicationContext()
        if ((ACTION_STOP == action)) {
            Thread(
                    Runnable {
                        val res = backend.stopAndRestore()
                        AppState.publish(app)
                        runOnUiThread(
                            Runnable {
                                Toast.makeText(app, res.message, Toast.LENGTH_SHORT).show()
                                Quick.refresh(app)
                                finish()
                            }
                        )
                    },
                    "LuminTapQuick",
                )
                .start()
            return
        }
        val id: String? = (if (intent == null) null else intent.getStringExtra(EXTRA_CARD_ID))
        val target: AccessIdentity? = store.findById(id)
        val active: AccessIdentity? = backend.getActiveIdentity()
        if (target == null) {
            startActivity(
                Intent(this, Home::class.java)
                    .addFlags((Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
            )
            finish()
            return
        }
        if (ApduService.session != null || Card.diyToolboxActive) {
            Toast.makeText(this, R.string.peer_busy, Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        val stopCurrent = active != null && active.sameHardware(target)
        if (!stopCurrent && AccessGuide.blocked(this,backend)) { finish(); return }
        Thread(
                Runnable {
                    val res = (if (stopCurrent) backend.stopAndRestore() else backend.apply(target))
                    val msg =
                        (if (stopCurrent)
                            ((if (res.ok) app.getString(R.string.ui_named_stop, target.name)
                            else res.message))
                        else
                            ((if (res.ok) app.getString(R.string.ui_active, target.name)
                            else res.message)))
                    AppState.publish(app)
                    runOnUiThread(
                        Runnable {
                            Toast.makeText(app, msg, Toast.LENGTH_SHORT).show()
                            Quick.refresh(app)
                            finish()
                        }
                    )
                },
                "LuminTapQuick",
            )
            .start()
    }

    companion object {
        const val ACTION_STOP: String = "net.stellafield.lumintap.ACTION_STOP"
        const val ACTION_TOGGLE: String = "net.stellafield.lumintap.ACTION_TOGGLE"
        const val EXTRA_CARD_ID: String = "card_id"
    }
}
