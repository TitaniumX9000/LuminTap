package net.stellafield.lumintap;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.nfc.NfcAdapter;
import android.os.Build;
import android.provider.Settings;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/**
 * Hardware NFC-A identity emulation backend calling AOSP Android 17's
 * `NfcOemExtension.emulateNfcTechnologyATag(...)` via reflection.
 *
 * Uses `NativeCore` (Rust) for device-specific NCI baseline restore policy
 * and status messaging. Also probes Android 15+/16+/17 "Launch via NFC"
 * (`isTagIntentAllowed`) status safely across SDK levels.
 */
final class AccessBackend {
    static final String PERM_WRITE_SECURE = "android.permission.WRITE_SECURE_SETTINGS";
    static final String ACTION_CHANGE_TAG_INTENT_PREFERENCE = "android.nfc.action.CHANGE_TAG_INTENT_PREFERENCE";
    static final String ADB_GRANT_CMD = "adb shell pm grant net.stellafield.lumintap android.permission.WRITE_SECURE_SETTINGS";

    static final int STATUS_OK = 0;
    static final int STATUS_NFC_NOT_ENABLED = 1;
    static final int STATUS_FAILED_INTERNAL = 2;

    private static final Object LOCK = new Object();
    private static final String PREF = "lumintap_backend";
    private static final String KEY_ACTIVE = "active";
    private static final String KEY_AUTO_OWNER = "auto_owner";
    private static final String KEY_ACTIVE_ID = "active_id";
    private static final String KEY_ACTIVE_NAME = "active_name";
    private static final String KEY_ACTIVE_UID = "active_uid";
    private static final String KEY_ACTIVE_ATQA = "active_atqa";
    private static final String KEY_ACTIVE_SAK = "active_sak";
    private static final String KEY_ACTIVE_STYLE = "active_style";
    private static final String KEY_ACTIVE_ICON = "active_icon";
    private static final String KEY_ACTIVE_PATTERN = "active_pattern";

    enum Capability {
        READY, NO_NFC, NFC_OFF, NO_API, NO_PERMISSION, API_BLOCKED
    }

    enum TagLaunchState {
        ALLOWED, UNLISTED, DENIED, UNKNOWN, UNSUPPORTED
    }

    static final class Result {
        final boolean ok;
        final int code;
        final String message;

        Result(boolean ok, int code, String message) {
            this.ok = ok;
            this.code = code;
            this.message = message;
        }
    }

    private final Context ctx;
    private final NfcAdapter adapter;
    private final SharedPreferences prefs;
    private final Method getOemExt;
    private final Method emulateMethod;
    private final int emulateArity;
    private final Method derpStateMethod;
    private final String initError;

    AccessBackend(Context context) {
        this.ctx = context.getApplicationContext();
        this.adapter = NfcAdapter.getDefaultAdapter(this.ctx);
        this.prefs = this.ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);

        Method oem = null, emu = null, state = null;
        int arity = 0;
        String err = null;
        try {
            oem = NfcAdapter.class.getMethod("getNfcOemExtension");
            Class<?> oemCls = Class.forName("android.nfc.NfcOemExtension");
            // Multi-signature compatibility across AOSP 15/16/17 & custom ROM forks
            Class<?>[][] candidates = new Class<?>[][]{
                {boolean.class, byte.class, byte.class, byte.class, byte[].class, byte.class, byte[].class},
                {boolean.class, byte.class, byte.class, byte.class, byte[].class, byte.class},
                {boolean.class, byte.class, byte.class, byte.class, byte[].class},
            };
            for (Class<?>[] sig : candidates) {
                try {
                    emu = oemCls.getMethod("emulateNfcTechnologyATag", sig);
                    arity = sig.length;
                    break;
                } catch (NoSuchMethodException ignored) {
                }
            }
            if (emu == null) {
                err = "NoSuchMethodException";
            }
            try {
                state = oemCls.getMethod("getNfcATagEmulationState");
            } catch (NoSuchMethodException ignored) {
                state = null;
            }
        } catch (Throwable t) {
            err = t.getClass().getSimpleName();
        }
        this.getOemExt = oem;
        this.emulateMethod = emu;
        this.emulateArity = arity;
        this.derpStateMethod = state;
        this.initError = err;
    }

    private Object invokeEmulate(Object ext, boolean enable, byte sdd, byte platform, byte selInfo, byte[] uid)
            throws InvocationTargetException, IllegalAccessException {
        if (emulateArity == 5) {
            return emulateMethod.invoke(ext, enable, sdd, platform, selInfo, uid);
        }
        if (emulateArity == 6) {
            return emulateMethod.invoke(ext, enable, sdd, platform, selInfo, uid, (byte) 0);
        }
        return emulateMethod.invoke(ext, enable, sdd, platform, selInfo, uid, (byte) 0, null);
    }

    boolean hasDerpFestStateApi() {
        return derpStateMethod != null;
    }

    String apiFlavorLabel() {
        if (getOemExt == null || emulateMethod == null) return ctx.getString(R.string.ui_no_api);
        return hasDerpFestStateApi() ? ctx.getString(R.string.ui_ext) : ctx.getString(R.string.ui_base);
    }

    boolean hasWriteSecureSettings() {
        return ctx.checkSelfPermission(PERM_WRITE_SECURE) == PackageManager.PERMISSION_GRANTED;
    }

    String getInitError() {
        return initError;
    }

    int getEmulateArity() {
        return emulateArity;
    }

    String buildCompatibilityReport() {
        String appVer = "1.3.2";
        try {
            appVer = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0).versionName;
        } catch (Throwable ignored) {}
        return "LuminTap Compatibility Report\n"
                + "App: " + appVer + " (Rust core " + NativeCore.safeVersion()
                + ", loaded=" + NativeCore.isLoaded() + ")\n"
                + "Device: " + Build.DEVICE + " (" + Build.MODEL + ")\n"
                + "Android: " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")\n"
                + "Capability: " + checkCapability().name() + "\n"
                + "OEM API: " + apiFlavorLabel() + " (arity=" + emulateArity + ")\n"
                + "DerpFest State API: " + hasDerpFestStateApi() + "\n"
                + "WRITE_SECURE_SETTINGS: " + hasWriteSecureSettings() + "\n"
                + "Launch via NFC: " + checkTagLaunchState().name() + "\n"
                + "Exact Alarm: " + NfcScheduler.canScheduleExactAlarms(ctx) + "\n"
                + "Shizuku: installed=" + ShizukuGrant.isInstalled(ctx)
                + ", running=" + ShizukuGrant.isRunning(ctx)
                + ", shizukuAuthorized=" + ShizukuGrant.isPermissionGranted(ctx);
    }

    Capability checkCapability() {
        if (adapter == null) return Capability.NO_NFC;
        if (!adapter.isEnabled()) return Capability.NFC_OFF;
        if (getOemExt == null || emulateMethod == null) {
            return initError != null && initError.contains("NoSuchMethod") ? Capability.NO_API : Capability.API_BLOCKED;
        }
        if (!hasWriteSecureSettings()) return Capability.NO_PERMISSION;
        return Capability.READY;
    }

    /** Detects Android 15+/16+/17 "Launch via NFC" app preference status safely via reflection. */
    private int currentUser() throws ReflectiveOperationException {
        return (int) android.os.UserHandle.class.getMethod("getIdentifier")
                .invoke(android.os.Process.myUserHandle());
    }

    private TagLaunchState listedPreference() {
        if (!hasWriteSecureSettings()) return null;
        try {
            Object data = NfcAdapter.class.getMethod("getTagIntentAppPreferenceForUser", int.class)
                    .invoke(adapter, currentUser());
            if (!(data instanceof java.util.Map)) return null;
            Object value = ((java.util.Map<?, ?>) data).get(ctx.getPackageName());
            if (value == null) return TagLaunchState.UNLISTED;
            return Boolean.TRUE.equals(value) ? TagLaunchState.ALLOWED : TagLaunchState.DENIED;
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            return null;
        }
    }

    // Called only from an explicit confirmation. Never overwrite an existing user choice.
    boolean registerTagLaunch() {
        if (checkTagLaunchState() != TagLaunchState.UNLISTED) return false;
        try {
            NfcAdapter.class.getMethod("setTagIntentAppPreferenceForUser",
                    int.class, String.class, boolean.class)
                    .invoke(adapter, currentUser(), ctx.getPackageName(), true);
            return listedPreference() == TagLaunchState.ALLOWED;
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            return false;
        }
    }

    TagLaunchState checkTagLaunchState() {
        if (adapter == null) return TagLaunchState.UNSUPPORTED;
        TagLaunchState listed = listedPreference();
        if (listed != null) return listed;
        try {
            Method supported = NfcAdapter.class.getMethod("isTagIntentAppPreferenceSupported");
            if (!Boolean.TRUE.equals(supported.invoke(adapter))) {
                return TagLaunchState.UNSUPPORTED;
            }
            Method allowed = NfcAdapter.class.getMethod("isTagIntentAllowed");
            return Boolean.TRUE.equals(allowed.invoke(adapter)) ? TagLaunchState.ALLOWED : TagLaunchState.DENIED;
        } catch (Throwable ignored) {
            // Check whether Settings still exposes ChangeNfcTagAppsActivity
            Intent probe = new Intent(ACTION_CHANGE_TAG_INTENT_PREFERENCE);
            if (probe.resolveActivity(ctx.getPackageManager()) != null) {
                return TagLaunchState.UNKNOWN;
            }
            return TagLaunchState.UNSUPPORTED;
        }
    }

    static boolean canOpenLaunchViaNfcSettings(Context ctx) {
        Intent i = new Intent(ACTION_CHANGE_TAG_INTENT_PREFERENCE);
        return i.resolveActivity(ctx.getPackageManager()) != null;
    }

    static boolean openLaunchViaNfcSettings(Context ctx) {
        Intent[] candidates = new Intent[]{
            new Intent(ACTION_CHANGE_TAG_INTENT_PREFERENCE),
            new Intent(Settings.ACTION_NFC_SETTINGS),
            new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", ctx.getPackageName(), null))
        };
        for (Intent intent : candidates) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (intent.resolveActivity(ctx.getPackageManager()) != null) {
                try {
                    ctx.startActivity(intent);
                    return true;
                } catch (Throwable ignored) {
                }
            }
        }
        return false;
    }

    boolean isActiveLocally() {
        return prefs.getBoolean(KEY_ACTIVE, false);
    }

    AccessIdentity getActiveIdentity() {
        if (!isActiveLocally()) return null;
        try {
            String uid = prefs.getString(KEY_ACTIVE_UID, "");
            String atqa = prefs.getString(KEY_ACTIVE_ATQA, "");
            int sak = prefs.getInt(KEY_ACTIVE_SAK, -1);
            if (uid.isEmpty() || atqa.isEmpty() || sak < 0) return null;
            return new AccessIdentity(
                    prefs.getString(KEY_ACTIVE_ID, ""),
                    prefs.getString(KEY_ACTIVE_NAME, ""),
                    AccessIdentity.parseHex(uid),
                    AccessIdentity.parseHex(atqa),
                    sak, "", 0L,
                    prefs.getInt(KEY_ACTIVE_STYLE, 0),
                    prefs.getInt(KEY_ACTIVE_ICON, 0),
                    prefs.getInt(KEY_ACTIVE_PATTERN, 0));
        } catch (Exception e) {
            return null;
        }
    }

    private void saveActive(AccessIdentity id) {
        saveActive(id, false);
    }

    private void saveActive(AccessIdentity id, boolean automatic) {
        if (id == null) {
            prefs.edit().clear().apply();
            Notifier.clear(ctx);
        } else {
            prefs.edit()
                    .putBoolean(KEY_ACTIVE, true)
                    .putBoolean(KEY_AUTO_OWNER, automatic)
                    .putString(KEY_ACTIVE_ID, id.id)
                    .putString(KEY_ACTIVE_NAME, id.name)
                    .putString(KEY_ACTIVE_UID, id.uidHex())
                    .putString(KEY_ACTIVE_ATQA, id.atqaHex())
                    .putInt(KEY_ACTIVE_SAK, id.sak)
                    .putInt(KEY_ACTIVE_STYLE, id.styleId)
                    .putInt(KEY_ACTIVE_ICON, id.iconId)
                    .putInt(KEY_ACTIVE_PATTERN, id.patternId)
                    .apply();
            Notifier.showActive(ctx, id);
        }
        Quick.refresh(ctx);
    }

    Result apply(AccessIdentity identity) {
        return apply(identity, false);
    }

    boolean isAutomatic() {
        return isActiveLocally() && prefs.getBoolean(KEY_AUTO_OWNER, false);
    }

    boolean stopAutomatic() {
        synchronized (LOCK) {
            return isAutomatic() && stopAndRestore().ok;
        }
    }

    // Check ownership and program the controller in the same critical section.
    // Even a manual activation of the same card must supersede a pending timeout.
    private Result apply(AccessIdentity identity, boolean automatic) {
        synchronized (LOCK) {
            Capability cap = checkCapability();
            if (cap == Capability.NO_NFC) return new Result(false, -1, msg(-1));
            if (cap == Capability.NFC_OFF) return new Result(false, STATUS_NFC_NOT_ENABLED, msg(STATUS_NFC_NOT_ENABLED));
            if (cap == Capability.NO_PERMISSION) return new Result(false, -2, msg(-2));
            if (cap != Capability.READY) return new Result(false, -3, msg(-3));
            try {
                Object ext = getOemExt.invoke(adapter);
                if (ext == null) return new Result(false, -4, msg(-4));
                Object ret = invokeEmulate(ext, true,
                        identity.bitFrameSdd(), identity.platformConfig(), identity.selInfo(), identity.uid);
                int code = (ret instanceof Integer) ? (Integer) ret : STATUS_FAILED_INTERNAL;
                if (code == STATUS_OK) {
                    saveActive(identity, automatic);
                    return new Result(true, code, ctx.getString(R.string.ui_active,identity.name));
                }
                return new Result(false, code, code == STATUS_NFC_NOT_ENABLED ? msg(1) : ctx.getString(R.string.ui_fail,code));
            } catch (InvocationTargetException e) {
                Throwable cause = e.getCause() != null ? e.getCause() : e;
                return new Result(false, -5, ctx.getString(R.string.ui_call,cause.getClass().getSimpleName()));
            } catch (Throwable t) {
                return new Result(false, -6, ctx.getString(R.string.ui_call,t.getClass().getSimpleName()));
            }
        }
    }

    boolean startAutomatic(AccessIdentity identity) {
        synchronized (LOCK) {
            return !isActiveLocally() && apply(identity, true).ok;
        }
    }

    Result stopAndRestore() {
        synchronized (LOCK) {
            if (adapter == null) return new Result(false, -1, msg(-1));
            if (!adapter.isEnabled()) {
                saveActive(null);
                return new Result(false, STATUS_NFC_NOT_ENABLED, ctx.getString(R.string.ui_off));
            }
            if (getOemExt == null || emulateMethod == null) {
                saveActive(null);
                return new Result(false, -3, msg(-3));
            }
            if (!hasWriteSecureSettings()) {
                return new Result(false, -2, ctx.getString(R.string.ui_need));
            }
            try {
                Object ext = getOemExt.invoke(adapter);
                if (ext == null) return new Result(false, -4, msg(-4));
                // Rust policy decides whether device needs baseline restore (vermeer stock only).
                boolean preApply = NativeCore.isLoaded()
                        ? NativeCore.shouldPreApplyBaseline(Build.DEVICE, hasDerpFestStateApi())
                        : (!hasDerpFestStateApi() && "vermeer".equalsIgnoreCase(Build.DEVICE));
                if (preApply) {
                    byte[] bp = NativeCore.isLoaded()
                            ? NativeCore.baselineParams(Build.DEVICE, hasDerpFestStateApi())
                            : new byte[]{0x04, 0x00, 0x60, 0x01, 0x02, 0x03, 0x04};
                    if (bp != null && bp.length == 7) {
                        invokeEmulate(ext, true,
                                bp[0], bp[1], bp[2],
                                new byte[]{bp[3], bp[4], bp[5], bp[6]});
                    }
                }
                Object ret = invokeEmulate(ext, false,
                        (byte) 0, (byte) 0, (byte) 0, new byte[0]);
                int code = (ret instanceof Integer) ? (Integer) ret : STATUS_FAILED_INTERNAL;
                if (code == STATUS_OK) {
                    saveActive(null);
                    return new Result(true, code, ctx.getString(R.string.ui_stopped));
                }
                return new Result(false, code, ctx.getString(R.string.ui_fail,code));
            } catch (InvocationTargetException e) {
                Throwable cause = e.getCause() != null ? e.getCause() : e;
                return new Result(false, -5, ctx.getString(R.string.ui_call,cause.getClass().getSimpleName()));
            } catch (Throwable t) {
                return new Result(false, -6, ctx.getString(R.string.ui_call,t.getClass().getSimpleName()));
            }
        }
    }

    private String msg(int code) {
        switch (code) {
            case 1: return ctx.getString(R.string.ui_off);
            case -1: return ctx.getString(R.string.ui_missing);
            case -2: return ctx.getString(R.string.ui_need);
            case -3: case -4: return ctx.getString(R.string.ui_no_api);
            default: return ctx.getString(R.string.ui_fail,code);
        }
    }
}
