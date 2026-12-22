package net.stellafield.lumintap

import android.app.Activity
import android.content.*
import android.os.Build
import android.widget.Toast
import java.util.concurrent.TimeUnit

internal object AccessOptions {
    fun grant(ctx: Context): String =
        "pm grant --user " + (android.os.Process.myUid() / 100000) + " " +
            ctx.packageName + " " + AccessBackend.PERM_WRITE_SECURE

    fun show(host: Activity, update: () -> Unit) = with(host) {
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
            } else ShizukuGrant.grantWriteSecureSettings(this) { ok, reason ->
                result(when {
                    ok -> R.string.grant_ok
                    reason == "Requested Shizuku permission" -> R.string.toast_shizuku_requested
                    else -> R.string.grant_bad
                })
            }
        }
        if (Build.VERSION.SDK_INT >= 31) options[R.string.grant_local] = {
            startActivity(Intent(this,PairActivity::class.java))
        }
        options[R.string.grant_wire] = {
            val text = "adb shell " + grant(this)
            getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("ADB", text))
            notify(R.string.toast_adb_copied)
        }
        options[R.string.grant_su] = {
            val command = grant(this)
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
                                    AccessBackend(applicationContext).hasWriteSecureSettings()
                            } finally {
                                if (p.isAlive) p.destroy()
                                p.inputStream.close()
                            }
                        }.getOrDefault(false)
                        result(if (ok) R.string.grant_ok else R.string.grant_bad)
                    }.start()
                }.show()
            Unit
        }
        Theme.dialog(this).setTitle(R.string.grant_explain)
            .setItems(options.keys.map { getString(it) }.toTypedArray()) { _, i -> options.values.elementAt(i)() }
            .setNegativeButton(R.string.btn_cancel,null).show()
        Unit
    }
}
