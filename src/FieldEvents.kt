package net.stellafield.lumintap

import android.content.Context
import android.content.pm.PackageManager
import android.nfc.NfcAdapter
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import java.util.concurrent.Executor
import java.util.function.Consumer

internal object FieldEvents {
    private var oemExt: Any? = null
    private var callbackProxy: Any? = null
    private var unregisterMethod: Method? = null
    @Volatile private var monitor: ((Boolean) -> Unit)? = null
    @Volatile private var manual = false
    private var registered = false
    private val raised = java.util.concurrent.atomic.AtomicBoolean()

    @Synchronized fun monitor(ctx: Context, listener: ((Boolean) -> Unit)?): Boolean {
        monitor = listener
        val ok = sync(ctx.applicationContext)
        if (!ok) monitor = null
        return ok
    }

    @Synchronized fun refresh(ctx: Context) {
        val app = ctx.applicationContext
        val backend = AccessBackend(app)
        manual = backend.isActiveLocally() && !backend.isAutomatic() && CardStore(app).isAutoHaptic()
        if (!sync(app)) Diagnostics.log(app, Diagnostics.Event.CALLBACK_FAILED)
    }

    private fun sync(app: Context): Boolean {
        if (manual || monitor != null) {
            if (!registered) registered = registerOemCallback(app)
            return registered
        }
        if (registered) unregisterOemCallback()
        registered = false
        raised.set(false)
        return true
    }

    private fun dispatch(app: Context, active: Boolean) {
        val rising = !raised.getAndSet(active) && active
        if (rising && manual) TapFeedback.pulse(app)
        monitor?.invoke(active)
    }

    private fun registerOemCallback(ctx: Context): Boolean {
        val nfc: NfcAdapter? = NfcAdapter.getDefaultAdapter(ctx)
        if (nfc == null) return false
        if (
            ctx.checkSelfPermission(AccessBackend.PERM_WRITE_SECURE) !=
                PackageManager.PERMISSION_GRANTED
        )
            return false
        try {
            val getExt = NfcAdapter::class.java.getMethod("getNfcOemExtension")
            val oemCls = Class.forName("android.nfc.NfcOemExtension")
            val cbCls = Class.forName("android.nfc.NfcOemExtension\$Callback")
            val reg = oemCls.getMethod("registerCallback", Executor::class.java, cbCls)
            unregisterMethod = oemCls.getMethod("unregisterCallback", cbCls)
            oemExt = getExt.invoke(nfc)
            if (oemExt == null) return false
            callbackProxy =
                Proxy.newProxyInstance(
                    cbCls.getClassLoader(),
                    arrayOf(cbCls),
                    callback@{ proxy, method, args ->
                        val name = method.getName()
                        if (("hashCode" == name)) return@callback System.identityHashCode(proxy)
                        if (("equals" == name))
                            return@callback args != null && args.size == 1 && proxy === args[0]
                        if (("toString" == name)) return@callback "LuminTapOemCallback"
                        if (("onRfFieldDetected" == name) && args != null && args.size == 1) {
                            val active = (true == args[0])
                            dispatch(ctx, active)
                            return@callback null
                        }
                        if (("onEnableRequested" == name) || ("onDisableRequested" == name)) {
                            acceptBoolean(args, true)
                            return@callback null
                        }
                        if (
                            ("onApplyRouting" == name) ||
                                ("onNdefRead" == name) ||
                                ("onTagDispatch" == name) ||
                                ("onRoutingChanged" == name) ||
                                ("onNdefMessage" == name)
                        ) {
                            acceptBoolean(args, false)
                            return@callback null
                        }
                        if (("onGetOemAppSearchIntent" == name) && args != null && args.size >= 2) {
                            acceptNull(args[args.size - 1])
                            return@callback null
                        }
                        return@callback null
                    },
                )
            reg.invoke(oemExt, Executor { it.run() }, callbackProxy)
            return true
        } catch (t: Throwable) {
            android.util.Log.w("LuminTap", "registerOemCallback failed", t)
            return false
        }
    }

    private fun unregisterOemCallback() {
        try {
            if (oemExt != null && unregisterMethod != null && callbackProxy != null) {
                unregisterMethod?.invoke(oemExt, callbackProxy)
            }
        } catch (ignored: Throwable) {}
        oemExt = null
        callbackProxy = null
    }

    private fun acceptBoolean(args: Array<Any>?, `val`: Boolean) {
        if (args == null) return
        for (a in args) {
            if (a is Consumer<*>) {
                (a as Consumer<Boolean>).accept(`val`)
                return
            }
        }
    }

    private fun acceptNull(arg: Any) {
        if (arg is Consumer<*>) {
            (arg as Consumer<Any?>).accept(null)
        }
    }
}
