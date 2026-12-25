package net.stellafield.lumintap

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Binder
import android.os.Bundle
import android.os.IBinder
import android.os.Parcel

object ShizukuGrant {
    const val SHIZUKU_PKG: String = "moe.shizuku.privileged.api"
    const val REQ_CODE_SECURE_SETTINGS: Int = 6001
    private const val REQ_REVOKE = 6002
    private const val DESC_SERVICE: String = "moe.shizuku.server.IShizukuService"
    private const val DESC_APPLICATION: String = "moe.shizuku.server.IShizukuApplication"
    private const val DESC_REMOTE_PROCESS: String = "moe.shizuku.server.IRemoteProcess"
    private val TX_NEW_PROCESS: Int = IBinder.FIRST_CALL_TRANSACTION + 7
    private val TX_REQUEST_PERMISSION: Int = IBinder.FIRST_CALL_TRANSACTION + 14
    private val TX_CHECK_SELF_PERMISSION: Int = IBinder.FIRST_CALL_TRANSACTION + 15
    private val TX_ATTACH_APPLICATION: Int = IBinder.FIRST_CALL_TRANSACTION + 17
    private val TX_APP_BIND: Int = IBinder.FIRST_CALL_TRANSACTION + 1
    private val TX_APP_PERM_RESULT: Int = IBinder.FIRST_CALL_TRANSACTION + 2
    private val TX_PROC_WAIT_FOR: Int = IBinder.FIRST_CALL_TRANSACTION + 3
    private val TX_PROC_DESTROY: Int = IBinder.FIRST_CALL_TRANSACTION + 5
    private const val KEY_ATTACH_PKG: String = "shizuku:attach-package-name"
    private const val KEY_ATTACH_API: String = "shizuku:attach-api-version"
    private const val KEY_REPLY_GRANTED: String = "shizuku:attach-reply-permission-granted"
    private const val KEY_PERM_ALLOWED: String = "shizuku:request-permission-reply-allowed"
    private const val API_VERSION: Int = 13

    fun interface GrantCallback {
        fun onResult(ok: Boolean, detail: String)
    }

    @Volatile private var serverBinder: IBinder? = null
    @Volatile private var attached: Boolean = false
    @Volatile private var permissionGranted: Boolean = false
    @Volatile private lateinit var appCtx: Context
    private val APP_STUB: Binder =
        object : Binder() {
            protected override fun onTransact(
                code: Int,
                data: Parcel,
                reply: Parcel?,
                flags: Int,
            ): Boolean {
                try {
                    if (code == TX_APP_BIND) {
                        data.enforceInterface(DESC_APPLICATION)
                        if (data.readInt() != 0) {
                            val bundle = Bundle.CREATOR.createFromParcel(data)
                            permissionGranted = bundle.getBoolean(KEY_REPLY_GRANTED, false)
                        }
                        attached = true
                        android.util.Log.i(
                            "LuminTap",
                            "Shizuku bindApplication ok, granted=" + permissionGranted,
                        )
                        val c: Context? = appCtx
                        if (c != null) AppState.publish(c, AppState.SETTINGS)
                        return true
                    }
                    if (code == TX_APP_PERM_RESULT) {
                        data.enforceInterface(DESC_APPLICATION)
                        val reqCode = data.readInt()
                        var allowed = false
                        if (data.readInt() != 0) {
                            val bundle = Bundle.CREATOR.createFromParcel(data)
                            allowed = bundle.getBoolean(KEY_PERM_ALLOWED, false)
                        }
                        permissionGranted = allowed
                        android.util.Log.i(
                            "LuminTap",
                            "Shizuku permResult req=" + reqCode + " allowed=" + allowed,
                        )
                        val c: Context? = appCtx
                        if (c != null) {
                            if (allowed && (reqCode == REQ_CODE_SECURE_SETTINGS || reqCode == REQ_REVOKE)) {
                                changeSecureSettings(
                                    c, reqCode == REQ_REVOKE,
                                    { ok, msg -> AppState.publish(c, AppState.SETTINGS) },
                                )
                            } else {
                                AppState.publish(c, AppState.SETTINGS)
                            }
                        }
                        return true
                    }
                    if (code == INTERFACE_TRANSACTION) {
                        reply?.writeString(DESC_APPLICATION)
                        return true
                    }
                    return super.onTransact(code, data, reply, flags)
                } catch (t: Throwable) {
                    return false
                }
            }
        }
    private val DEATH_RECIPIENT: IBinder.DeathRecipient =
        IBinder.DeathRecipient {
            serverBinder = null
            attached = false
            permissionGranted = false
            val c: Context? = appCtx
            if (c != null) AppState.publish(c, AppState.SETTINGS)
        }

    @Synchronized
    fun onBinderReceived(ctx: Context, binder: IBinder?) {
        if (binder == null || !binder.pingBinder()) return
        appCtx = ctx.applicationContext
        if (serverBinder?.pingBinder() == true && attached) {
            return
        }
        serverBinder = binder
        attached = false
        try {
            binder.linkToDeath(DEATH_RECIPIENT, 0)
        } catch (ignored: Throwable) {}
        android.util.Log.i("LuminTap", "Shizuku binder received, attaching")
        attachApplication()
        val c: Context? = appCtx
        if (c != null) AppState.publish(c, AppState.SETTINGS)
    }

    fun getBinder(): IBinder {
        return requireNotNull(serverBinder)
    }

    fun isInstalled(ctx: Context): Boolean {
        try {
            ctx.getPackageManager().getPackageInfo(SHIZUKU_PKG, 0)
            return true
        } catch (ignored: PackageManager.NameNotFoundException) {
            return false
        }
    }

    fun isRunning(ctx: Context): Boolean {
        appCtx = ctx.applicationContext
        val b: IBinder? = serverBinder
        return b != null && b.pingBinder()
    }

    fun isPermissionGranted(ctx: Context): Boolean {
        if (!isRunning(ctx)) return false
        if (permissionGranted) return true
        val b: IBinder? = serverBinder
        if (b == null) return false
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(DESC_SERVICE)
            if (!b.transact(TX_CHECK_SELF_PERMISSION, data, reply, 0)) return false
            reply.readException()
            val granted = reply.readInt() != 0
            permissionGranted = granted
            return granted
        } catch (ignored: Throwable) {
            return false
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    private fun attachApplication() {
        val b: IBinder? = serverBinder
        val c: Context? = appCtx
        if (b == null || c == null || !b.pingBinder()) return
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(DESC_SERVICE)
            data.writeStrongBinder(APP_STUB)
            val args = Bundle()
            args.putString(KEY_ATTACH_PKG, c.packageName)
            args.putInt(KEY_ATTACH_API, API_VERSION)
            data.writeInt(1)
            args.writeToParcel(data, 0)
            b.transact(TX_ATTACH_APPLICATION, data, reply, 0)
            reply.readException()
            attached = true
        } catch (t: Throwable) {
            android.util.Log.w("LuminTap", "Shizuku attachApplication failed", t)
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    fun requestPermission(ctx: Context, requestCode: Int): Boolean {
        if (!isRunning(ctx)) return false
        if (!attached) attachApplication()
        val b: IBinder? = serverBinder
        if (b == null) return false
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(DESC_SERVICE)
            data.writeInt(requestCode)
            b.transact(TX_REQUEST_PERMISSION, data, reply, 0)
            reply.readException()
            return true
        } catch (t: Throwable) {
            android.util.Log.w("LuminTap", "Shizuku requestPermission failed", t)
            return false
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    fun changeSecureSettings(ctx: Context, revoke: Boolean, cb: GrantCallback?) {
        val app = ctx.getApplicationContext()
        appCtx = app
        Thread(
                Runnable task@{
                    if (!isRunning(app)) {
                        if (cb != null) cb.onResult(false, "Shizuku not running")
                        return@task
                    }
                    if (!isPermissionGranted(app)) {
                        requestPermission(app, if (revoke) REQ_REVOKE else REQ_CODE_SECURE_SETTINGS)
                        if (cb != null) cb.onResult(false, "Requested Shizuku permission")
                        return@task
                    }
                    val b: IBinder? = serverBinder
                    if (b == null) {
                        if (cb != null) cb.onResult(false, "No binder")
                        return@task
                    }
                    if (revoke && !AccessOptions.safeToRevoke(app)) { cb?.onResult(false,"Busy"); return@task }
                    val data = Parcel.obtain()
                    val reply = Parcel.obtain()
                    var procBinder: IBinder? = null
                    try {
                        data.writeInterfaceToken(DESC_SERVICE)
                        data.writeStringArray(
                            AccessOptions.command(app,revoke)
                        )
                        data.writeStringArray(null)
                        data.writeString(null)
                        b.transact(TX_NEW_PROCESS, data, reply, 0)
                        reply.readException()
                        procBinder = reply.readStrongBinder()
                    } catch (t: Throwable) {
                        android.util.Log.w("LuminTap", "Shizuku newProcess failed", t)
                        if (cb != null) cb.onResult(false, t.javaClass.simpleName)
                        return@task
                    } finally {
                        reply.recycle()
                        data.recycle()
                    }
                    if (procBinder == null) {
                        if (cb != null) cb.onResult(false, "Process binder null")
                        return@task
                    }
                    var exitCode = -1
                    val pd = Parcel.obtain()
                    val pr = Parcel.obtain()
                    try {
                        pd.writeInterfaceToken(DESC_REMOTE_PROCESS)
                        procBinder.transact(TX_PROC_WAIT_FOR, pd, pr, 0)
                        pr.readException()
                        exitCode = pr.readInt()
                    } catch (t: Throwable) {
                        android.util.Log.w("LuminTap", "Shizuku waitFor failed", t)
                    } finally {
                        pr.recycle()
                        pd.recycle()
                        val dd = Parcel.obtain()
                        val dr = Parcel.obtain()
                        try {
                            dd.writeInterfaceToken(DESC_REMOTE_PROCESS)
                            procBinder.transact(TX_PROC_DESTROY, dd, dr, 0)
                        } catch (ignored: Throwable) {} finally {
                            dr.recycle()
                            dd.recycle()
                        }
                    }
                    val ok =
                        exitCode == 0 && (AccessBackend(app).hasWriteSecureSettings() != revoke)
                    android.util.Log.i(
                        "LuminTap",
                        "Shizuku permission result ok=" + ok + " exit=" + exitCode,
                    )
                    AppState.publish(app, AppState.SETTINGS)
                    if (cb != null) cb.onResult(ok, "exit=" + exitCode)
                },
                "LuminTapShizukuGrant",
            )
            .start()
    }

    fun openShizuku(ctx: Context): Boolean {
        try {
            val launch: Intent? = ctx.getPackageManager().getLaunchIntentForPackage(SHIZUKU_PKG)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                ctx.startActivity(launch)
                return true
            }
        } catch (ignored: Throwable) {}
        return false
    }
}
