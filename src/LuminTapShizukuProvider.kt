package net.stellafield.lumintap

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.os.IBinder
import moe.shizuku.api.BinderContainer

class LuminTapShizukuProvider : ContentProvider() {
    override fun onCreate(): Boolean {
        return true
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if ((METHOD_SEND_BINDER == method)) {
            if (extras == null) return Bundle()
            extras.setClassLoader(BinderContainer::class.java.getClassLoader())
            val container: BinderContainer? = extras.getParcelable(EXTRA_BINDER)
            if (container != null && container.binder != null) {
                ShizukuGrant.onBinderReceived(requireNotNull(context), container.binder)
            }
            return Bundle()
        }
        if ((METHOD_GET_BINDER == method)) {
            val binder: IBinder? = ShizukuGrant.getBinder()
            if (binder == null || !binder.pingBinder()) return null
            val reply = Bundle()
            reply.putParcelable(EXTRA_BINDER, BinderContainer(binder))
            return reply
        }
        return null
    }

    override fun query(
        u: Uri,
        p: Array<out String>?,
        s: String?,
        sa: Array<out String>?,
        so: String?,
    ): Cursor? {
        return null
    }

    override fun getType(u: Uri): String? {
        return null
    }

    override fun insert(u: Uri, v: ContentValues?): Uri? {
        return null
    }

    override fun delete(u: Uri, s: String?, sa: Array<out String>?): Int {
        return 0
    }

    override fun update(u: Uri, v: ContentValues?, s: String?, sa: Array<out String>?): Int {
        return 0
    }

    companion object {
        private const val METHOD_SEND_BINDER: String = "sendBinder"
        private const val METHOD_GET_BINDER: String = "getBinder"
        private const val EXTRA_BINDER: String = "moe.shizuku.privileged.api.intent.extra.BINDER"
    }
}
