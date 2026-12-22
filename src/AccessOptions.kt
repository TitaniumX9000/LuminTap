package net.stellafield.lumintap

import android.app.Activity
import android.content.*
import android.os.Build
import android.widget.*
import android.view.View
import android.view.Gravity
import java.util.concurrent.TimeUnit

internal object AccessOptions {
    const val REVOKE = "revoke_secure_settings"

    fun command(ctx: Context, revoke: Boolean) = arrayOf("pm", if (revoke) "revoke" else "grant",
        "--user", (android.os.Process.myUid() / 100000).toString(), ctx.packageName, AccessBackend.PERM_WRITE_SECURE)

    fun safeToRevoke(ctx: Context): Boolean {
        val store = CardStore(ctx)
        return !AccessBackend(ctx).isActiveLocally() && !store.isAutoEnabled() && !store.isScheduleEnabled()
    }

    fun panel(host: Activity, backend: AccessBackend, expanded: Boolean, guide: Boolean,
              update: () -> Unit): LinearLayout = with(host) {
        val revoke = backend.hasWriteSecureSettings()
        val t = Theme.of(this)
        fun dp(n: Int) = Theme.dp(this,n)
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            if (guide) background = Expressive.shape(host,t.surface,26,26,5,5)
        }
        val head = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16),dp(14),dp(14),dp(14))
            background = Theme.rippleRounded(host,0,Theme.withAlpha(t.primary,36),24f)
        }
        val icon = ImageView(this).apply {
            setImageResource(R.drawable.ic_shield)
            setColorFilter(t.primary)
        }
        head.addView(icon,dp(24),dp(24))
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        column.addView(Theme.text(this,getString(R.string.set_write_secure),16f,t.onSurface,true))
        val summary = when {
            revoke -> R.string.access_manage
            backend.getEmulateArity() <= 0 -> R.string.grant_schedule
            guide -> R.string.guide_uid_sub
            else -> R.string.grant_help
        }
        column.addView(Theme.text(this,getString(summary),13f,if (revoke) t.onSurfaceVar else t.primary,!revoke))
        head.addView(column,LinearLayout.LayoutParams(0,-2,1f).apply { setMargins(dp(14),0,dp(6),0) })
        val arrow = ImageView(this).apply { setImageResource(R.drawable.ic_chevron); setColorFilter(t.primary) }
        head.addView(arrow,dp(22),dp(22))
        container.addView(head)
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16),0,dp(16),dp(14))
        }
        container.addView(list)
        fun expand(value: Boolean) {
            list.visibility = if (value) View.VISIBLE else View.GONE
            arrow.rotation = if (value) 270f else 90f
            head.stateDescription = getString(if (value) R.string.access_collapse else R.string.access_expand)
        }
        expand(expanded)
        head.isFocusable = true
        head.setOnClickListener { expand(list.visibility != View.VISIBLE) }
        fun notify(id: Int) = Toast.makeText(this, id, Toast.LENGTH_LONG).show()
        fun result(id: Int) = runOnUiThread {
            if (!isDestroyed && !isFinishing) {
                notify(id)
                update()
            }
        }
        val options = linkedMapOf<Int, () -> Unit>()
        if (ShizukuGrant.isInstalled(this)) options[R.string.grant_shizuku] = {
            if (!ShizukuGrant.isRunning(this)) {
                notify(R.string.set_shizuku_stopped)
                ShizukuGrant.openShizuku(this)
            } else ShizukuGrant.changeSecureSettings(this,revoke) { ok, reason ->
                result(when {
                    ok -> if (revoke) R.string.access_revoked else R.string.grant_ok
                    reason == "Requested Shizuku permission" -> R.string.toast_shizuku_requested
                    else -> R.string.grant_bad
                })
            }
        }
        if (Build.VERSION.SDK_INT >= 31) options[R.string.grant_local] = {
            startActivity(Intent(this,PairActivity::class.java).putExtra(REVOKE,revoke))
        }
        options[R.string.grant_wire] = {
            val text = "adb shell " + command(this,revoke).joinToString(" ")
            getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("ADB", text))
            notify(R.string.access_copied)
        }
        options[R.string.grant_su] = {
            val command = command(this,revoke).joinToString(" ")
            Theme.dialog(this).setTitle(R.string.grant_su)
                .setMessage(getString(R.string.grant_su_note) + "\n\n" + command)
                .setNegativeButton(R.string.btn_cancel,null)
                .setPositiveButton(android.R.string.ok) { _, _ ->
                    notify(R.string.grant_busy)
                    Thread {
                        val ok = runCatching {
                            val p = ProcessBuilder("su","-c",command).redirectErrorStream(true).start()
                            try {
                                p.outputStream.close()
                                p.waitFor(45,TimeUnit.SECONDS) && p.exitValue() == 0 &&
                                    (AccessBackend(applicationContext).hasWriteSecureSettings() != revoke)
                            } finally {
                                if (p.isAlive) p.destroy()
                                p.inputStream.close()
                            }
                        }.getOrDefault(false)
                        result(if (!ok) R.string.grant_bad else if (revoke) R.string.access_revoked else R.string.grant_ok)
                    }.start()
                }.show()
            Unit
        }
        list.addView(Theme.text(this,getString(if (revoke) R.string.access_revoke_hint else R.string.grant_explain),
            13f,t.onSurfaceVar,false))
        for ((id,action) in options) {
            val symbol = when (id) {
                R.string.grant_shizuku -> R.drawable.ic_bolt
                R.string.grant_wire -> R.drawable.ic_copy
                R.string.grant_local -> R.drawable.ic_tile
                else -> R.drawable.ic_lock
            }
            val btn = Theme.pillButton(this,getString(id),symbol,t.primaryCont,t.onPrimaryCont,
                Theme.withAlpha(t.primary,30),Runnable {
                    when {
                        revoke != backend.hasWriteSecureSettings() -> update()
                        !revoke -> action()
                        !safeToRevoke(host) -> notify(R.string.access_stop)
                        else -> Theme.dialog(host).setTitle(R.string.access_revoke)
                            .setMessage(R.string.access_warn)
                            .setNegativeButton(android.R.string.cancel,null)
                            .setPositiveButton(R.string.access_revoke) { _,_ -> action() }.show()
                    }
                })
            list.addView(btn,LinearLayout.LayoutParams(-1,-2).apply { topMargin = dp(7) })
        }
        container
    }
}
