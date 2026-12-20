package net.stellafield.lumintap;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Binder;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Parcel;

/**
 * Zero-dependency official Shizuku Binder client (`IShizukuService` v13).
 *
 * Receives the server IBinder via `LuminTapShizukuProvider.call("sendBinder")`,
 * attaches `IShizukuApplication`, requests permission into Shizuku's Authorized
 * Applications list, and executes `pm grant WRITE_SECURE_SETTINGS` directly
 * without any PC or external AAR dependency.
 */
final class ShizukuGrant {
    static final String SHIZUKU_PKG = "moe.shizuku.privileged.api";
    static final int REQ_CODE_SECURE_SETTINGS = 6001;

    private static final String DESC_SERVICE = "moe.shizuku.server.IShizukuService";
    private static final String DESC_APPLICATION = "moe.shizuku.server.IShizukuApplication";
    private static final String DESC_REMOTE_PROCESS = "moe.shizuku.server.IRemoteProcess";

    // Verified transaction codes from RikkaApps/Shizuku-API AIDLs.
    // AIDL explicit `= N` compiles to IBinder.FIRST_CALL_TRANSACTION (1) + N.
    private static final int TX_NEW_PROCESS = IBinder.FIRST_CALL_TRANSACTION + 7;            // 8
    private static final int TX_REQUEST_PERMISSION = IBinder.FIRST_CALL_TRANSACTION + 14;    // 15
    private static final int TX_CHECK_SELF_PERMISSION = IBinder.FIRST_CALL_TRANSACTION + 15; // 16
    private static final int TX_ATTACH_APPLICATION = IBinder.FIRST_CALL_TRANSACTION + 17;    // 18

    // IShizukuApplication explicit `= N` transactions (FIRST_CALL_TRANSACTION + N)
    private static final int TX_APP_BIND = IBinder.FIRST_CALL_TRANSACTION + 1;               // 2
    private static final int TX_APP_PERM_RESULT = IBinder.FIRST_CALL_TRANSACTION + 2;        // 3

    // IRemoteProcess implicit 0-based transactions (FIRST_CALL_TRANSACTION + index)
    private static final int TX_PROC_WAIT_FOR = IBinder.FIRST_CALL_TRANSACTION + 3;          // 4
    private static final int TX_PROC_DESTROY = IBinder.FIRST_CALL_TRANSACTION + 5;           // 6

    // ShizukuApiConstants bundle keys
    private static final String KEY_ATTACH_PKG = "shizuku:attach-package-name";
    private static final String KEY_ATTACH_API = "shizuku:attach-api-version";
    private static final String KEY_REPLY_GRANTED = "shizuku:attach-reply-permission-granted";
    private static final String KEY_PERM_ALLOWED = "shizuku:request-permission-reply-allowed";
    private static final int API_VERSION = 13;

    interface GrantCallback {
        void onResult(boolean ok, String detail);
    }

    private static volatile IBinder serverBinder;
    private static volatile boolean attached;
    private static volatile boolean permissionGranted;
    private static volatile Context appCtx;

    private static final Binder APP_STUB = new Binder() {
        @Override
        protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) {
            try {
                if (code == TX_APP_BIND) {
                    data.enforceInterface(DESC_APPLICATION);
                    if (data.readInt() != 0) {
                        Bundle bundle = Bundle.CREATOR.createFromParcel(data);
                        permissionGranted = bundle.getBoolean(KEY_REPLY_GRANTED, false);
                    }
                    attached = true;
                    android.util.Log.i("LuminTap", "Shizuku bindApplication ok, granted=" + permissionGranted);
                    Context c = appCtx;
                    if (c != null) StopReceiver.sendRefresh(c);
                    return true;
                }
                if (code == TX_APP_PERM_RESULT) {
                    data.enforceInterface(DESC_APPLICATION);
                    int reqCode = data.readInt();
                    boolean allowed = false;
                    if (data.readInt() != 0) {
                        Bundle bundle = Bundle.CREATOR.createFromParcel(data);
                        allowed = bundle.getBoolean(KEY_PERM_ALLOWED, false);
                    }
                    permissionGranted = allowed;
                    android.util.Log.i("LuminTap", "Shizuku permResult req=" + reqCode + " allowed=" + allowed);
                    Context c = appCtx;
                    if (c != null) {
                        if (allowed && reqCode == REQ_CODE_SECURE_SETTINGS) {
                            grantWriteSecureSettings(c, (ok, msg) -> StopReceiver.sendRefresh(c));
                        } else {
                            StopReceiver.sendRefresh(c);
                        }
                    }
                    return true;
                }
                if (code == INTERFACE_TRANSACTION) {
                    reply.writeString(DESC_APPLICATION);
                    return true;
                }
                return super.onTransact(code, data, reply, flags);
            } catch (Throwable t) {
                return false;
            }
        }
    };

    private static final IBinder.DeathRecipient DEATH_RECIPIENT = () -> {
        serverBinder = null;
        attached = false;
        permissionGranted = false;
        Context c = appCtx;
        if (c != null) StopReceiver.sendRefresh(c);
    };

    static synchronized void onBinderReceived(Context ctx, IBinder binder) {
        if (binder == null || !binder.pingBinder()) return;
        if (ctx != null) appCtx = ctx.getApplicationContext();
        if (serverBinder != null && serverBinder.pingBinder() && attached) {
            return;
        }
        serverBinder = binder;
        attached = false;
        try {
            binder.linkToDeath(DEATH_RECIPIENT, 0);
        } catch (Throwable ignored) {}
        android.util.Log.i("LuminTap", "Shizuku binder received, attaching");
        attachApplication();
        Context c = appCtx;
        if (c != null) StopReceiver.sendRefresh(c);
    }

    static IBinder getBinder() {
        return serverBinder;
    }

    static boolean isInstalled(Context ctx) {
        try {
            ctx.getPackageManager().getPackageInfo(SHIZUKU_PKG, 0);
            return true;
        } catch (PackageManager.NameNotFoundException ignored) {
            return false;
        }
    }

    static boolean isRunning(Context ctx) {
        if (ctx != null) appCtx = ctx.getApplicationContext();
        IBinder b = serverBinder;
        return b != null && b.pingBinder();
    }

    static boolean isPermissionGranted(Context ctx) {
        if (!isRunning(ctx)) return false;
        if (permissionGranted) return true;
        IBinder b = serverBinder;
        if (b == null) return false;
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESC_SERVICE);
            if (!b.transact(TX_CHECK_SELF_PERMISSION, data, reply, 0)) return false;
            reply.readException();
            boolean granted = reply.readInt() != 0;
            permissionGranted = granted;
            return granted;
        } catch (Throwable ignored) {
            return false;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    private static void attachApplication() {
        IBinder b = serverBinder;
        Context c = appCtx;
        if (b == null || c == null || !b.pingBinder()) return;
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESC_SERVICE);
            data.writeStrongBinder(APP_STUB);
            Bundle args = new Bundle();
            args.putString(KEY_ATTACH_PKG, c.getPackageName());
            args.putInt(KEY_ATTACH_API, API_VERSION);
            data.writeInt(1);
            args.writeToParcel(data, 0);
            b.transact(TX_ATTACH_APPLICATION, data, reply, 0);
            reply.readException();
            attached = true;
        } catch (Throwable t) {
            android.util.Log.w("LuminTap", "Shizuku attachApplication failed", t);
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    static boolean requestPermission(Context ctx, int requestCode) {
        if (!isRunning(ctx)) return false;
        if (!attached) attachApplication();
        IBinder b = serverBinder;
        if (b == null) return false;
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESC_SERVICE);
            data.writeInt(requestCode);
            b.transact(TX_REQUEST_PERMISSION, data, reply, 0);
            reply.readException();
            return true;
        } catch (Throwable t) {
            android.util.Log.w("LuminTap", "Shizuku requestPermission failed", t);
            return false;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    /** Executes `pm grant net.stellafield.lumintap android.permission.WRITE_SECURE_SETTINGS` via Shizuku. */
    static void grantWriteSecureSettings(Context ctx, GrantCallback cb) {
        Context app = ctx.getApplicationContext();
        appCtx = app;
        new Thread(() -> {
            if (!isRunning(app)) {
                if (cb != null) cb.onResult(false, "Shizuku not running");
                return;
            }
            if (!isPermissionGranted(app)) {
                requestPermission(app, REQ_CODE_SECURE_SETTINGS);
                if (cb != null) cb.onResult(false, "Requested Shizuku permission");
                return;
            }
            IBinder b = serverBinder;
            if (b == null) {
                if (cb != null) cb.onResult(false, "No binder");
                return;
            }
            Parcel data = Parcel.obtain();
            Parcel reply = Parcel.obtain();
            IBinder procBinder = null;
            try {
                data.writeInterfaceToken(DESC_SERVICE);
                data.writeStringArray(new String[]{
                    "pm", "grant", app.getPackageName(), AccessBackend.PERM_WRITE_SECURE
                });
                data.writeStringArray(null);
                data.writeString(null);
                b.transact(TX_NEW_PROCESS, data, reply, 0);
                reply.readException();
                procBinder = reply.readStrongBinder();
            } catch (Throwable t) {
                android.util.Log.w("LuminTap", "Shizuku newProcess failed", t);
                if (cb != null) cb.onResult(false, t.getClass().getSimpleName());
                return;
            } finally {
                reply.recycle();
                data.recycle();
            }

            if (procBinder == null) {
                if (cb != null) cb.onResult(false, "Process binder null");
                return;
            }

            int exitCode = -1;
            Parcel pd = Parcel.obtain();
            Parcel pr = Parcel.obtain();
            try {
                pd.writeInterfaceToken(DESC_REMOTE_PROCESS);
                procBinder.transact(TX_PROC_WAIT_FOR, pd, pr, 0);
                pr.readException();
                exitCode = pr.readInt();
            } catch (Throwable t) {
                android.util.Log.w("LuminTap", "Shizuku waitFor failed", t);
            } finally {
                pr.recycle();
                pd.recycle();
                Parcel dd = Parcel.obtain();
                Parcel dr = Parcel.obtain();
                try {
                    dd.writeInterfaceToken(DESC_REMOTE_PROCESS);
                    procBinder.transact(TX_PROC_DESTROY, dd, dr, 0);
                } catch (Throwable ignored) {
                } finally {
                    dr.recycle();
                    dd.recycle();
                }
            }

            boolean ok = exitCode == 0 || app.checkSelfPermission(AccessBackend.PERM_WRITE_SECURE)
                    == PackageManager.PERMISSION_GRANTED;
            android.util.Log.i("LuminTap", "Shizuku pm grant result ok=" + ok + " exit=" + exitCode);
            StopReceiver.sendRefresh(app);
            if (cb != null) cb.onResult(ok, "exit=" + exitCode);
        }, "LuminTapShizukuGrant").start();
    }

    static boolean openShizuku(Context ctx) {
        try {
            Intent launch = ctx.getPackageManager().getLaunchIntentForPackage(SHIZUKU_PKG);
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(launch);
                return true;
            }
        } catch (Throwable ignored) {}
        return false;
    }
}
