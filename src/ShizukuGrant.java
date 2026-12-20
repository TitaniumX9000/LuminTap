package net.stellafield.taplab;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.IBinder;

/**
 * Lightweight, zero-dependency Shizuku detector & launcher.
 *
 * Uses Android's standard ContentProvider binder lookup (`moe.shizuku.privileged.api.shizuku`)
 * without bundling external AARs or Gradle dependencies.
 */
final class ShizukuGrant {
    static final String SHIZUKU_PKG = "moe.shizuku.privileged.api";
    private static final String SHIZUKU_PROVIDER = "content://moe.shizuku.privileged.api.shizuku";

    static boolean isInstalled(Context ctx) {
        try {
            ctx.getPackageManager().getPackageInfo(SHIZUKU_PKG, 0);
            return true;
        } catch (PackageManager.NameNotFoundException ignored) {
            return false;
        }
    }

    static boolean isRunning(Context ctx) {
        if (!isInstalled(ctx)) return false;
        try {
            Bundle res = ctx.getContentResolver().call(
                    Uri.parse(SHIZUKU_PROVIDER), "getBinder", null, null);
            if (res == null) return false;
            IBinder binder = res.getBinder("binder");
            return binder != null && binder.pingBinder();
        } catch (Throwable ignored) {
            return false;
        }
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
