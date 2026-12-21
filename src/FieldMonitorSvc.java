package net.stellafield.lumintap;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.nfc.NfcAdapter;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.VibrationEffect;
import android.os.Vibrator;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

/**
 * Low-power passive RF field watcher using AOSP 17's `NfcOemExtension.registerCallback`.
 *
 * Uses a direct inline Executor (`Runnable::run`) so synchronous OEM callbacks never
 * deadlock against the main UI Looper. Actual apply/revert executes on `LuminTapWorker`,
 * debounced by Rust `NativeCore.fieldOnEvent(...)` with configurable timeout & haptics.
 */
public class FieldMonitorSvc extends Service {
    private static final String CHANNEL_ID = "lumintap_monitor";
    private static final int NOTIF_ID = 1002;
    private static final long FALLBACK_COOLDOWN_MS = 3500L;

    static volatile boolean running = false;
    static volatile boolean starting = false;

    private HandlerThread workerThread;
    private Handler workerHandler;
    private Object oemExt;
    private Object callbackProxy;
    private Method unregisterMethod;
    private long lastTriggerMs = 0L;
    private boolean lastFieldActive = false;

    private final Runnable revertTask = () -> {
        AccessBackend backend = new AccessBackend(this);
        if (backend.stopAutomatic()) {
            StopReceiver.sendRefresh(this);
        }
    };

    static void start(Context ctx) {
        starting = true;
        Intent i = new Intent(ctx, FieldMonitorSvc.class);
        if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i);
        else ctx.startService(i);
    }

    static void stop(Context ctx) {
        starting = false;
        ctx.stopService(new Intent(ctx, FieldMonitorSvc.class));
    }

    static void refreshNotification(Context ctx) {
        if (!running) return;
        try {
            NotificationManager nm = ctx.getSystemService(NotificationManager.class);
            if (nm != null) nm.notify(NOTIF_ID, buildNotificationStatic(ctx));
        } catch (Throwable ignored) {
        }
    }

    private void ensureWorker() {
        if (workerThread == null || !workerThread.isAlive()) {
            workerThread = new HandlerThread("LuminTapWorker");
            workerThread.start();
            workerHandler = new Handler(workerThread.getLooper());
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        startForeground(NOTIF_ID, buildNotificationStatic(this));
        ensureWorker();
        if (!running) {
            // A restarted service has lost its timer and may have missed field-off.
            if (NativeCore.isLoaded()) NativeCore.fieldOnEvent(false, System.currentTimeMillis());
            workerHandler.post(revertTask);
            if (registerOemCallback()) {
                running = true;
                starting = false;
                StopReceiver.sendRefresh(this);
            } else {
                starting = false;
                new CardStore(this).setAutoEnabled(false);
                StopReceiver.sendRefresh(this);
                stopSelf();
                return START_NOT_STICKY;
            }
        } else {
            starting = false;
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        running = false;
        starting = false;
        unregisterOemCallback();
        StopReceiver.sendRefresh(this);
        if (workerHandler != null) {
            workerHandler.removeCallbacksAndMessages(null);
            // quitSafely drains immediate work after any in-flight controller update.
            workerHandler.post(revertTask);
            workerHandler = null;
        }
        if (workerThread != null) {
            workerThread.quitSafely();
            workerThread = null;
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private static Notification buildNotificationStatic(Context ctx) {
        NotificationManager nm = ctx.getSystemService(NotificationManager.class);
        if (nm != null && Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID, ctx.getString(R.string.ui_field), NotificationManager.IMPORTANCE_MIN);
            ch.setShowBadge(false);
            ch.enableVibration(false);
            ch.setSound(null, null);
            nm.createNotificationChannel(ch);
        }
        PendingIntent openPi = PendingIntent.getActivity(
                ctx, 20,
                new Intent(ctx, Home.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        CardStore store = new CardStore(ctx);
        AccessIdentity def = store.findById(store.getAutoCardId());
        String text = def != null
                ? ctx.getString(R.string.notif_mon_ready, def.name, store.getAutoRevertSeconds())
                : ctx.getString(R.string.notif_mon_idle);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(ctx, CHANNEL_ID)
                : new Notification.Builder(ctx);
        return b.setSmallIcon(R.drawable.ic_tile)
                .setContentTitle(ctx.getString(R.string.notif_mon_title))
                .setContentText(text)
                .setOngoing(true)
                .setContentIntent(openPi)
                .build();
    }

    private boolean registerOemCallback() {
        NfcAdapter nfc = NfcAdapter.getDefaultAdapter(this);
        if (nfc == null) return false;
        if (checkSelfPermission(AccessBackend.PERM_WRITE_SECURE) != PackageManager.PERMISSION_GRANTED) return false;
        try {
            Method getExt = NfcAdapter.class.getMethod("getNfcOemExtension");
            Class<?> oemCls = Class.forName("android.nfc.NfcOemExtension");
            Class<?> cbCls = Class.forName("android.nfc.NfcOemExtension$Callback");
            Method reg = oemCls.getMethod("registerCallback", Executor.class, cbCls);
            unregisterMethod = oemCls.getMethod("unregisterCallback", cbCls);
            oemExt = getExt.invoke(nfc);
            if (oemExt == null) return false;

            callbackProxy = Proxy.newProxyInstance(
                    cbCls.getClassLoader(),
                    new Class<?>[]{cbCls},
                    (proxy, method, args) -> {
                        String name = method.getName();
                        if ("hashCode".equals(name)) return System.identityHashCode(proxy);
                        if ("equals".equals(name)) return args != null && args.length == 1 && proxy == args[0];
                        if ("toString".equals(name)) return "LuminTapOemCallback";
                        if ("onRfFieldDetected".equals(name) && args != null && args.length == 1) {
                            boolean active = Boolean.TRUE.equals(args[0]);
                            Handler wh = workerHandler;
                            if (wh != null) wh.post(() -> handleRfField(active));
                            return null;
                        }
                        if ("onEnableRequested".equals(name) || "onDisableRequested".equals(name)) {
                            acceptBoolean(args, true);
                            return null;
                        }
                        if ("onApplyRouting".equals(name)
                                || "onNdefRead".equals(name)
                                || "onTagDispatch".equals(name)
                                || "onRoutingChanged".equals(name)
                                || "onNdefMessage".equals(name)) {
                            acceptBoolean(args, false);
                            return null;
                        }
                        if ("onGetOemAppSearchIntent".equals(name) && args != null && args.length >= 2) {
                            acceptNull(args[args.length - 1]);
                            return null;
                        }
                        return null;
                    });
            // Direct executor avoids Binder/Looper deadlock during synchronous applyRouting.
            reg.invoke(oemExt, (Executor) Runnable::run, callbackProxy);
            return true;
        } catch (Throwable t) {
            android.util.Log.w("LuminTap", "registerOemCallback failed", t);
            return false;
        }
    }

    private void unregisterOemCallback() {
        try {
            if (oemExt != null && unregisterMethod != null && callbackProxy != null) {
                unregisterMethod.invoke(oemExt, callbackProxy);
            }
        } catch (Throwable ignored) {
        }
        oemExt = null;
        callbackProxy = null;
    }

    private void handleRfField(boolean active) {
        long now = System.currentTimeMillis();
        boolean trigger;
        if (NativeCore.isLoaded()) {
            trigger = NativeCore.fieldOnEvent(active, now);
        } else {
            boolean rising = active && !lastFieldActive;
            lastFieldActive = active;
            trigger = rising && (now - lastTriggerMs >= FALLBACK_COOLDOWN_MS);
            if (trigger) lastTriggerMs = now;
        }
        if (!trigger) return;

        CardStore store = new CardStore(this);
        AccessIdentity card = store.findById(store.getAutoCardId());
        if (card == null) return;

        AccessBackend backend = new AccessBackend(this);
        if (!store.isAutoEnabled()) return;
        if (backend.startAutomatic(card)) {
            if (store.isAutoHaptic()) tickHaptic();
            StopReceiver.sendRefresh(this);
        }
        if (!backend.isAutomatic()) return;
        Handler wh = workerHandler;
        if (wh != null) {
            wh.removeCallbacks(revertTask);
            wh.postDelayed(revertTask, store.getAutoRevertSeconds() * 1000L);
        }
    }

    private void tickHaptic() {
        try {
            Vibrator v = getSystemService(Vibrator.class);
            if (v != null && v.hasVibrator()) {
                v.vibrate(VibrationEffect.createOneShot(45, VibrationEffect.DEFAULT_AMPLITUDE));
            }
        } catch (Throwable ignored) {
        }
    }

    @SuppressWarnings("unchecked")
    private static void acceptBoolean(Object[] args, boolean val) {
        if (args == null) return;
        for (Object a : args) {
            if (a instanceof Consumer) {
                ((Consumer<Boolean>) a).accept(val);
                return;
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static void acceptNull(Object arg) {
        if (arg instanceof Consumer) {
            ((Consumer<Object>) arg).accept(null);
        }
    }
}
