package net.stellafield.lumintap;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.IBinder;
import moe.shizuku.api.BinderContainer;

/**
 * Receives the live Shizuku server IBinder from `shizuku_server`.
 *
 * Protected by `android.permission.INTERACT_ACROSS_USERS_FULL` so only
 * privileged shell/root (Shizuku) or the app itself can call it.
 */
public class LuminTapShizukuProvider extends ContentProvider {
    private static final String METHOD_SEND_BINDER = "sendBinder";
    private static final String METHOD_GET_BINDER = "getBinder";
    private static final String EXTRA_BINDER = "moe.shizuku.privileged.api.intent.extra.BINDER";

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        if (METHOD_SEND_BINDER.equals(method)) {
            if (extras == null) return new Bundle();
            extras.setClassLoader(BinderContainer.class.getClassLoader());
            BinderContainer container = extras.getParcelable(EXTRA_BINDER);
            if (container != null && container.binder != null) {
                ShizukuGrant.onBinderReceived(getContext(), container.binder);
            }
            return new Bundle();
        }
        if (METHOD_GET_BINDER.equals(method)) {
            IBinder binder = ShizukuGrant.getBinder();
            if (binder == null || !binder.pingBinder()) return null;
            Bundle reply = new Bundle();
            reply.putParcelable(EXTRA_BINDER, new BinderContainer(binder));
            return reply;
        }
        return null;
    }

    @Override public Cursor query(Uri u, String[] p, String s, String[] sa, String so) { return null; }
    @Override public String getType(Uri u) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] sa) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] sa) { return 0; }
}
