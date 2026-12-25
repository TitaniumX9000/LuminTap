package net.stellafield.lumintap

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.nfc.NfcAdapter
import android.os.Build
import android.provider.Settings
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method

class AccessBackend {
    enum class Capability {
        READY,
        NO_NFC,
        NFC_OFF,
        NO_API,
        NO_PERMISSION,
        API_BLOCKED,
    }

    enum class TagLaunchState {
        ALLOWED,
        UNLISTED,
        DENIED,
        UNKNOWN,
        UNSUPPORTED,
    }

    class Result {
        val ok: Boolean
        val code: Int
        val message: String

        constructor(ok: Boolean, code: Int, message: String) {
            this.ok = ok
            this.code = code
            this.message = message
        }
    }

    private val ctx: Context
    private val adapter: NfcAdapter?
    private val prefs: SharedPreferences
    private val getOemExt: Method?
    private val emulateMethod: Method?
    private val emulateArity: Int
    private val derpStateMethod: Method?
    private val initError: String?

    constructor(context: Context) {
        this.ctx = context.getApplicationContext()
        this.adapter = NfcAdapter.getDefaultAdapter(this.ctx)
        this.prefs = this.ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        var oem: Method? = null
        var emu: Method? = null
        var state: Method? = null
        var arity = 0
        var err: String? = null
        try {
            oem = NfcAdapter::class.java.getMethod("getNfcOemExtension")
            val oemCls = Class.forName("android.nfc.NfcOemExtension")
            val candidates =
                arrayOf(
                    arrayOf(
                        Boolean::class.javaPrimitiveType!!,
                        Byte::class.javaPrimitiveType!!,
                        Byte::class.javaPrimitiveType!!,
                        Byte::class.javaPrimitiveType!!,
                        ByteArray::class.java,
                        Byte::class.javaPrimitiveType!!,
                        ByteArray::class.java,
                    ),
                    arrayOf(
                        Boolean::class.javaPrimitiveType!!,
                        Byte::class.javaPrimitiveType!!,
                        Byte::class.javaPrimitiveType!!,
                        Byte::class.javaPrimitiveType!!,
                        ByteArray::class.java,
                        Byte::class.javaPrimitiveType!!,
                    ),
                    arrayOf(
                        Boolean::class.javaPrimitiveType!!,
                        Byte::class.javaPrimitiveType!!,
                        Byte::class.javaPrimitiveType!!,
                        Byte::class.javaPrimitiveType!!,
                        ByteArray::class.java,
                    ),
                )
            for (sig in candidates) {
                try {
                    emu = oemCls.getMethod("emulateNfcTechnologyATag", *sig)
                    arity = sig.size
                    break
                } catch (ignored: NoSuchMethodException) {}
            }
            if (emu == null) {
                err = "NoSuchMethodException"
            }
            try {
                state = oemCls.getMethod("getNfcATagEmulationState")
            } catch (ignored: NoSuchMethodException) {
                state = null
            }
        } catch (t: Throwable) {
            err = t.javaClass.simpleName
        }
        this.getOemExt = oem
        this.emulateMethod = emu
        this.emulateArity = arity
        this.derpStateMethod = state
        this.initError = err
        // vermeer releases its UID on client death. Never replay a previous
        // process's card or extend a timed session after a cold start.
        if (Build.DEVICE.equals("vermeer", true) && !checkedSession) synchronized(LOCK) {
            if (!checkedSession) {
                checkedSession = true
                if (isActiveLocally()) {
                    if (temporaryUntil() != 0L) Automation.cancel(ctx)
                    prefs.edit().clear().apply()
                    Notifier.clear(ctx)
                    CardWidget.refresh(ctx)
                    Quick.refresh(ctx)
                }
            }
        }
    }

    private fun invokeEmulate(
        ext: Any?,
        enable: Boolean,
        sdd: Byte,
        platform: Byte,
        selInfo: Byte,
        uid: ByteArray,
    ): Any? {
        if (emulateArity == 5) {
            return requireNotNull(emulateMethod).invoke(ext, enable, sdd, platform, selInfo, uid)
        }
        if (emulateArity == 6) {
            return requireNotNull(emulateMethod)
                .invoke(ext, enable, sdd, platform, selInfo, uid, 0.toByte())
        }
        return requireNotNull(emulateMethod)
            .invoke(ext, enable, sdd, platform, selInfo, uid, 0.toByte(), null)
    }

    fun hasDerpFestStateApi(): Boolean {
        return derpStateMethod != null
    }

    fun apiFlavorLabel(): String {
        if (getOemExt == null || emulateMethod == null) return ctx.getString(R.string.ui_no_api)
        return (if (hasDerpFestStateApi()) ctx.getString(R.string.ui_ext)
        else ctx.getString(R.string.ui_base))
    }

    fun hasWriteSecureSettings(): Boolean {
        return ctx.checkSelfPermission(PERM_WRITE_SECURE) == PackageManager.PERMISSION_GRANTED
    }

    fun getInitError(): String {
        return initError.orEmpty()
    }

    fun getEmulateArity(): Int {
        return emulateArity
    }

    fun buildCompatibilityReport(): String {
        var appVer = "unknown"
        try {
            appVer =
                ctx.getPackageManager().getPackageInfo(ctx.packageName, 0).versionName.orEmpty()
        } catch (ignored: Throwable) {}
        return "LuminTap Compatibility Report\nApp: " +
            appVer +
            " (Kotlin" +
            ")\nDevice: " +
            Build.DEVICE +
            " (" +
            Build.MODEL +
            ")\nAndroid: " +
            Build.VERSION.RELEASE +
            " (API " +
            Build.VERSION.SDK_INT +
            ")\nCapability: " +
            checkCapability().name +
            "\nOEM API: " +
            apiFlavorLabel() +
            " (arity=" +
            emulateArity +
            ")\nDerpFest State API: " +
            hasDerpFestStateApi() +
            "\nWRITE_SECURE_SETTINGS: " +
            hasWriteSecureSettings() +
            "\nLaunch via NFC: " +
            checkTagLaunchState().name +
            "\nExact Alarm: " +
            NfcScheduler.canScheduleExactAlarms(ctx) +
            "\nShizuku: installed=" +
            ShizukuGrant.isInstalled(ctx) +
            ", running=" +
            ShizukuGrant.isRunning(ctx) +
            ", shizukuAuthorized=" +
            ShizukuGrant.isPermissionGranted(ctx)
    }

    fun checkCapability(): Capability {
        if (adapter == null) return Capability.NO_NFC
        if (!adapter.isEnabled()) return Capability.NFC_OFF
        if (getOemExt == null || emulateMethod == null) {
            return (if (initError != null && initError.contains("NoSuchMethod")) Capability.NO_API
            else Capability.API_BLOCKED)
        }
        if (!hasWriteSecureSettings()) return Capability.NO_PERMISSION
        return Capability.READY
    }

    private fun currentUser(): Int {
        return android.os.UserHandle::class
            .java
            .getMethod("getIdentifier")
            .invoke(android.os.Process.myUserHandle()) as Int
    }

    private fun listedPreference(): TagLaunchState? {
        if (!hasWriteSecureSettings()) return null
        try {
            val data =
                NfcAdapter::class
                    .java
                    .getMethod("getTagIntentAppPreferenceForUser", Int::class.javaPrimitiveType!!)
                    .invoke(adapter, currentUser())
            if (!(data is Map<*, *>)) return null
            val value: Any? = (data as Map<*, *>).get(ctx.packageName)
            if (value == null) return TagLaunchState.UNLISTED
            return (if ((true == value)) TagLaunchState.ALLOWED else TagLaunchState.DENIED)
        } catch (unavailable: Exception) {
            return null
        }
    }

    fun registerTagLaunch(): Boolean {
        if (checkTagLaunchState() != TagLaunchState.UNLISTED) return false
        try {
            NfcAdapter::class
                .java
                .getMethod(
                    "setTagIntentAppPreferenceForUser",
                    Int::class.javaPrimitiveType!!,
                    String::class.java,
                    Boolean::class.javaPrimitiveType!!,
                )
                .invoke(adapter, currentUser(), ctx.packageName, true)
            return listedPreference() == TagLaunchState.ALLOWED
        } catch (unavailable: Exception) {
            return false
        }
    }

    fun checkTagLaunchState(): TagLaunchState {
        if (adapter == null) return TagLaunchState.UNSUPPORTED
        val listed: TagLaunchState? = listedPreference()
        if (listed != null) return listed
        try {
            val supported = NfcAdapter::class.java.getMethod("isTagIntentAppPreferenceSupported")
            if (!(true == supported.invoke(adapter))) {
                return TagLaunchState.UNSUPPORTED
            }
            val allowed = NfcAdapter::class.java.getMethod("isTagIntentAllowed")
            return (if ((true == allowed.invoke(adapter))) TagLaunchState.ALLOWED
            else TagLaunchState.DENIED)
        } catch (ignored: Throwable) {
            val probe = Intent(ACTION_CHANGE_TAG_INTENT_PREFERENCE)
            if (probe.resolveActivity(ctx.getPackageManager()) != null) {
                return TagLaunchState.UNKNOWN
            }
            return TagLaunchState.UNSUPPORTED
        }
    }

    fun isActiveLocally(): Boolean {
        return prefs.getBoolean(KEY_ACTIVE, false)
    }

    fun getActiveIdentity(): AccessIdentity? {
        if (!isActiveLocally()) return null
        try {
            val uid = prefs.getString(KEY_ACTIVE_UID, "")
            val atqa = prefs.getString(KEY_ACTIVE_ATQA, "")
            val sak = prefs.getInt(KEY_ACTIVE_SAK, -1)
            if (uid.isNullOrEmpty() || atqa.isNullOrEmpty() || sak < 0) return null
            return AccessIdentity(
                prefs.getString(KEY_ACTIVE_ID, ""),
                prefs.getString(KEY_ACTIVE_NAME, ""),
                AccessIdentity.parseHex(uid),
                AccessIdentity.parseHex(atqa),
                sak,
                "",
                0L,
                prefs.getInt(KEY_ACTIVE_STYLE, 0),
                prefs.getInt(KEY_ACTIVE_ICON, 0),
                prefs.getInt(KEY_ACTIVE_PATTERN, 0),
            )
        } catch (e: Exception) {
            return null
        }
    }

    private fun saveActive(id: AccessIdentity?) {
        saveActive(id, false)
    }

    private fun saveActive(id: AccessIdentity?, automatic: Boolean) {
        val wasWarm = session() == UidSession.PREACTIVATED
        if (prefs.contains("temporary_until")) Automation.cancel(ctx)
        if (id == null) {
            prefs.edit().clear().apply()
            ctx.stopService(android.content.Intent(ctx, UidSessionService::class.java))
            Notifier.clear(ctx)
            WidgetRadio.releaseIfIdle(ctx)
        } else {
            prefs
                .edit()
                .remove("temporary_until")
                .remove("temporary_retry")
                .putBoolean(KEY_ACTIVE, true)
                .putBoolean(KEY_AUTO_OWNER, automatic)
                .remove(KEY_WARM)
                .putString(KEY_ACTIVE_ID, id.id)
                .putString(KEY_ACTIVE_NAME, id.name)
                .putString(KEY_ACTIVE_UID, id.uidHex())
                .putString(KEY_ACTIVE_ATQA, id.atqaHex())
                .putInt(KEY_ACTIVE_SAK, id.sak)
                .putInt(KEY_ACTIVE_STYLE, id.styleId)
                .putInt(KEY_ACTIVE_ICON, id.iconId)
                .putInt(KEY_ACTIVE_PATTERN, id.patternId)
                .apply()
            Notifier.showActive(ctx, id)
        }
        Quick.refresh(ctx)
        CardWidget.refresh(ctx)
        FieldEvents.refresh(ctx)
        if (wasWarm) FieldMonitorSvc.refreshNotification(ctx)
    }

    internal fun updateAppearance(card: AccessIdentity) = synchronized(LOCK) {
        if (getActiveIdentity()?.sameHardware(card) == true) {
            prefs.edit().putString(KEY_ACTIVE_NAME, card.name)
                .putInt(KEY_ACTIVE_STYLE, card.styleId).putInt(KEY_ACTIVE_ICON, card.iconId)
                .putInt(KEY_ACTIVE_PATTERN, card.patternId).apply()
            Notifier.showActive(ctx, card)
        }
    }

    fun apply(identity: AccessIdentity): Result {
        return apply(identity, false)
    }

    fun temporary(card: AccessIdentity, seconds: Int): Result = synchronized(LOCK) {
        if (seconds !in Automation.durations || !NfcScheduler.canScheduleExactAlarms(ctx))
            return Result(false, -1, ctx.getString(R.string.timer_alarm))
        if (isActiveLocally() || ApduService.session != null || Card.diyToolboxActive)
            return Result(false, -1, ctx.getString(R.string.peer_busy))
        val end = android.os.SystemClock.elapsedRealtime() + seconds * 1000L
        if (!Automation.arm(ctx, end)) return Result(false, -1, ctx.getString(R.string.timer_alarm))
        val result = apply(card)
        if (result.ok) {
            prefs.edit().putLong("temporary_until", end).apply()
            Diagnostics.log(ctx, Diagnostics.Event.TEMP_START)
            AppState.publish(ctx, AppState.SESSION)
        } else Automation.cancel(ctx)
        result
    }

    fun stopTemporary() = synchronized(LOCK) {
        if (temporaryUntil() != 0L) expireTemporary(true)
    }

    fun temporaryUntil() = prefs.getLong("temporary_until", 0L)

    fun expireTemporary(force: Boolean) = synchronized(LOCK) {
        val end = temporaryUntil()
        if (end == 0L) return@synchronized
        if (!force && end > android.os.SystemClock.elapsedRealtime() &&
            Automation.arm(ctx, end)) return@synchronized
        if (stopAndRestore().ok) Diagnostics.log(ctx, Diagnostics.Event.TEMP_END)
        else if (isActiveLocally() && temporaryUntil() == end && !prefs.getBoolean("temporary_retry", false)) {
            // Keep the deadline visible and allow a retry after a transient OEM error.
            prefs.edit().putBoolean("temporary_retry", true).apply()
            Automation.arm(ctx, android.os.SystemClock.elapsedRealtime() + 30000L)
        }
        AppState.publish(ctx, AppState.SESSION)
    }

    internal fun session() = UidSession.from(isActiveLocally(), prefs.getBoolean(KEY_AUTO_OWNER, false),
        temporaryUntil() != 0L, prefs.getBoolean(KEY_WARM, false))

    fun isAutomatic() = session().automatic

    fun stopAutomatic(expiring: Boolean = false): Boolean = synchronized(LOCK) {
        session().mayStop(expiring) && stopAndRestore().ok
    }

    internal fun reconcilePlan(card: AccessIdentity?): Boolean = synchronized(LOCK) {
        val active = getActiveIdentity()
        val same = card != null && active?.id == card.id && active.sameHardware(card)
        when (session().plan(card != null, same)) {
            UidSession.Change.KEEP -> return@synchronized true
            UidSession.Change.STOP -> return@synchronized stopAutomatic() || !isAutomatic()
            UidSession.Change.SWITCH -> if (!stopAutomatic()) return@synchronized false
            UidSession.Change.PROMOTE -> Unit
            UidSession.Change.START -> Unit
        }
        if (!isActiveLocally() && !startAutomatic(requireNotNull(card))) return@synchronized false
        prefs.edit().putBoolean(KEY_WARM, true).apply()
        true
    }

    private fun apply(identity: AccessIdentity, automatic: Boolean): Result =
        applyIdentity(identity, automatic).also {
            Diagnostics.log(ctx, if (it.ok) Diagnostics.Event.UID_STARTED else Diagnostics.Event.UID_FAILED)
        }

    private fun applyIdentity(identity: AccessIdentity, automatic: Boolean): Result {
        synchronized(LOCK) {
            val cap = checkCapability()
            if (cap == Capability.NO_NFC) return Result(false, -1, msg(-1))
            if (cap == Capability.NFC_OFF)
                return Result(false, STATUS_NFC_NOT_ENABLED, msg(STATUS_NFC_NOT_ENABLED))
            if (cap == Capability.NO_PERMISSION) return Result(false, -2, msg(-2))
            if (cap != Capability.READY) return Result(false, -3, msg(-3))
            try {
                val ext: Any? = requireNotNull(getOemExt).invoke(adapter)
                if (ext == null) return Result(false, -4, msg(-4))
                val ret =
                    invokeEmulate(
                        ext,
                        true,
                        identity.bitFrameSdd(),
                        identity.platformConfig(),
                        identity.selInfo(),
                        identity.uid,
                    )
                val code = (if ((ret is Int)) ret as Int else STATUS_FAILED_INTERNAL)
                if (code == STATUS_OK) {
                    saveActive(identity, automatic)
                    if (!automatic) try {
                        ctx.startForegroundService(android.content.Intent(ctx, UidSessionService::class.java))
                    } catch (e: RuntimeException) {
                        stopAndRestore()
                        throw e
                    }
                    return Result(true, code, ctx.getString(R.string.ui_active, identity.name))
                }
                return Result(
                    false,
                    code,
                    (if (code == STATUS_NFC_NOT_ENABLED) msg(1)
                    else ctx.getString(R.string.ui_fail, code)),
                )
            } catch (e: InvocationTargetException) {
                val cause = (e.cause ?: e)
                return Result(
                    false,
                    -5,
                    ctx.getString(R.string.ui_call, cause.javaClass.simpleName),
                )
            } catch (t: Throwable) {
                return Result(false, -6, ctx.getString(R.string.ui_call, t.javaClass.simpleName))
            }
        }
    }

    fun startAutomatic(identity: AccessIdentity): Boolean {
        synchronized(LOCK) {
            return !isActiveLocally() && apply(identity, true).ok
        }
    }

    fun stopAndRestore(): Result = restoreIdentity().also {
        Diagnostics.log(ctx, if (it.ok) Diagnostics.Event.UID_STOP else Diagnostics.Event.RESTORE_FAILED)
    }

    private fun restoreIdentity(): Result {
        synchronized(LOCK) {
            if (adapter == null) return Result(false, -1, msg(-1))
            if (!adapter.isEnabled()) {
                saveActive(null)
                return Result(false, STATUS_NFC_NOT_ENABLED, ctx.getString(R.string.ui_off))
            }
            if (getOemExt == null || emulateMethod == null) {
                saveActive(null)
                return Result(false, -3, msg(-3))
            }
            if (!hasWriteSecureSettings()) {
                return Result(false, -2, ctx.getString(R.string.ui_need))
            }
            try {
                val ext: Any? = requireNotNull(getOemExt).invoke(adapter)
                if (ext == null) return Result(false, -4, msg(-4))
                // Only vermeer without the ROM state API needs its NXP baseline restored.
                if (!hasDerpFestStateApi() && Build.DEVICE.equals("vermeer", ignoreCase = true)) {
                    invokeEmulate(ext, true, 4, 0, 96, byteArrayOf(1, 2, 3, 4))
                }
                val ret =
                    invokeEmulate(ext, false, 0.toByte(), 0.toByte(), 0.toByte(), ByteArray(0))
                val code = (if ((ret is Int)) ret as Int else STATUS_FAILED_INTERNAL)
                if (code == STATUS_OK) {
                    saveActive(null)
                    return Result(true, code, ctx.getString(R.string.ui_stopped))
                }
                return Result(false, code, ctx.getString(R.string.ui_fail, code))
            } catch (e: InvocationTargetException) {
                val cause = (e.cause ?: e)
                return Result(
                    false,
                    -5,
                    ctx.getString(R.string.ui_call, cause.javaClass.simpleName),
                )
            } catch (t: Throwable) {
                return Result(false, -6, ctx.getString(R.string.ui_call, t.javaClass.simpleName))
            }
        }
    }

    private fun msg(code: Int): String {
        when (code) {
            1 -> {
                return ctx.getString(R.string.ui_off)
            }
            -1 -> {
                return ctx.getString(R.string.ui_missing)
            }
            -2 -> {
                return ctx.getString(R.string.ui_need)
            }
            -3,
            -4 -> {
                return ctx.getString(R.string.ui_no_api)
            }
            else -> {
                return ctx.getString(R.string.ui_fail, code)
            }
        }
    }

    companion object {
        const val PERM_WRITE_SECURE: String = "android.permission.WRITE_SECURE_SETTINGS"
        const val ACTION_CHANGE_TAG_INTENT_PREFERENCE: String =
            "android.nfc.action.CHANGE_TAG_INTENT_PREFERENCE"
        const val STATUS_OK: Int = 0
        const val STATUS_NFC_NOT_ENABLED: Int = 1
        const val STATUS_FAILED_INTERNAL: Int = 2
        @Volatile private var checkedSession = false
        private val LOCK: Any = Any()
        private const val PREF: String = "lumintap_backend"
        private const val KEY_ACTIVE: String = "active"
        private const val KEY_WARM = "preactivated"
        private const val KEY_AUTO_OWNER: String = "auto_owner"
        private const val KEY_ACTIVE_ID: String = "active_id"
        private const val KEY_ACTIVE_NAME: String = "active_name"
        private const val KEY_ACTIVE_UID: String = "active_uid"
        private const val KEY_ACTIVE_ATQA: String = "active_atqa"
        private const val KEY_ACTIVE_SAK: String = "active_sak"
        private const val KEY_ACTIVE_STYLE: String = "active_style"
        private const val KEY_ACTIVE_ICON: String = "active_icon"
        private const val KEY_ACTIVE_PATTERN: String = "active_pattern"

        fun canOpenLaunchViaNfcSettings(ctx: Context): Boolean {
            val i = Intent(ACTION_CHANGE_TAG_INTENT_PREFERENCE)
            return i.resolveActivity(ctx.getPackageManager()) != null
        }

        fun openLaunchViaNfcSettings(ctx: Context): Boolean {
            val candidates =
                arrayOf(
                    Intent(ACTION_CHANGE_TAG_INTENT_PREFERENCE),
                    Intent(Settings.ACTION_NFC_SETTINGS),
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", ctx.packageName, null),
                    ),
                )
            for (intent in candidates) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (intent.resolveActivity(ctx.getPackageManager()) != null) {
                    try {
                        ctx.startActivity(intent)
                        return true
                    } catch (ignored: Throwable) {}
                }
            }
            return false
        }
    }
}
