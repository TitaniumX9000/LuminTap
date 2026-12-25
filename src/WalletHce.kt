package net.stellafield.lumintap

import android.app.Activity
import android.app.KeyguardManager
import android.content.ComponentName
import android.content.Context
import android.nfc.NfcAdapter
import android.nfc.cardemulation.CardEmulation
import android.widget.EditText
import android.widget.Toast

// Main-thread owner. Only opt-in IDs survive process death. Never persist authentication keys.
internal object WalletHce {
    private val routes = linkedMapOf<String, ApduLab.Responder>()
    private var loaded = false
    private val mux = AidRouter()
    private fun prefs(c: Context) = c.getSharedPreferences("wallet_routes",0)

    private fun build(c: Context,id: String,key: String): ApduLab.Responder {
        val d = HceProfiles.data(c,id)
        if (id.startsWith("NDEF_")) return NdefCodec.saved(c,d)
        val auth = d.getInt("auth",0)
        require(auth in 0..2)
        return ApduLab.Session(d.getString("aid","").orEmpty(),d.getString("select","9000").orEmpty(),
            d.getString("rules","").orEmpty(),ApduLab.algorithmAt(auth),key)
    }

    // Only proprietary AIDs and the standard NFC Forum Type 4 application.
    fun allowed(aid: String) = aid == Type4.AID ||
        (aid.startsWith("F") && aid != PeerProtocol.AID)

    @Synchronized fun active(c: Context,id: String? = null): Boolean {
        if (!loaded) {
            loaded = true
            for (saved in prefs(c).getStringSet("enabled",emptySet()).orEmpty()) {
                runCatching {
                    if (HceProfiles.name(c,saved).isBlank()) return@runCatching
                    val r = build(c,saved,"")
                    if (allowed(r.aid()) && routes.values.none { it.aid() == r.aid() }) routes[saved] = r
                }
            }
        }
        return if (id == null) routes.isNotEmpty() else routes.containsKey(id)
    }

    fun reset() = mux.reset()

    fun reply(c: Context, command: ByteArray): ByteArray {
        active(c)
        return mux.reply(routes.values,command)
    }

    fun count(c: Context): Int {
        active(c)
        return routes.size
    }

    fun sync(c: Context): Boolean {
        active(c)
        if (ApduService.session != null) return false
        return runCatching {
            val ce = CardEmulation.getInstance(NfcAdapter.getDefaultAdapter(c) ?: return false)
            val component = ComponentName(c,ApduService::class.java)
            val category = CardEmulation.CATEGORY_OTHER
            val aids = routes.values.map { it.aid() }
            val old = ce.getAidsForService(component,category).orEmpty()
            when {
                old.toSet() == aids.toSet() -> true
                aids.isEmpty() -> ce.removeAidsForService(component,category)
                else -> ce.registerAidsForService(component,category,aids)
            }
        }.getOrDefault(false)
    }

    private fun save(c: Context) {
        val persistent = routes.keys.filter { HceProfiles.data(c,it).getInt("auth",0) == 0 }
        prefs(c).edit().putStringSet("enabled",persistent.toSet()).apply()
        if (routes.isEmpty()) WidgetRadio.releaseIfIdle(c)
        CardWidget.refresh(c)
        AppState.publish(c, AppState.WALLET)
    }

    @Synchronized fun disable(c: Context,id: String?) {
        if (id == null || !active(c,id)) return
        reset()
        routes.remove(id)?.reset()
        save(c)
        if (!sync(c) && ApduService.session == null) notify(c,R.string.route_failed)
    }

    fun aid(id: String) = routes[id]?.aid().orEmpty()

    @Synchronized fun stopAll(c: Context) {
        reset()
        routes.clear()
        save(c)
        if (!sync(c) && ApduService.session == null) notify(c,R.string.route_failed)
    }

    private fun notify(c: Context,msg: Int) = Toast.makeText(c,msg,Toast.LENGTH_LONG).show()

    fun toggle(c: Context,id: String) {
        if (active(c,id)) return disable(c,id)
        if (c.getSystemService(KeyguardManager::class.java).isDeviceLocked) return
        if (ApduService.session != null || Card.active) return notify(c,R.string.peer_busy)
        if (NfcAdapter.getDefaultAdapter(c)?.isEnabled != true) {
            if (c is Activity) AccessGuide.nfc(c) else notify(c,R.string.route_failed)
            return
        }
        fun enable(key: String) = synchronized(this) {
            if (WalletVault.busy()) return notify(c,R.string.vault_in_use)
            if (HceProfiles.list(c,null).none { it.id == id }) return
            val r = runCatching { build(c,id,key) }.getOrNull() ?: return notify(c,R.string.studio_invalid)
            if (!allowed(r.aid())) return notify(c,R.string.route_reserved)
            if (routes.values.any { it.aid() == r.aid() }) return notify(c,R.string.route_duplicate)
            routes[id] = r
            if (!sync(c)) {
                routes.remove(id)
                sync(c)
                return notify(c,R.string.route_failed)
            }
            save(c)
        }
        if (HceProfiles.data(c,id).getInt("auth",0) == 0) return enable("")
        if (c !is Activity) return notify(c,R.string.route_key)
        val input = EditText(c).apply {
            inputType = 129
            isSaveEnabled = false
            importantForAutofill = android.view.View.IMPORTANT_FOR_AUTOFILL_NO
        }
        Theme.dialog(c).setTitle(R.string.apdu_key).setMessage(R.string.route_key).setView(input)
            .setPositiveButton(android.R.string.ok) { _,_ -> enable(input.text.toString().trim()); input.text.clear() }
            .setNegativeButton(android.R.string.cancel,null).show()
    }
}
