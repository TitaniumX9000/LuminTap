package net.stellafield.lumintap

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.text.InputType
import android.widget.*
import java.util.Base64
import org.json.JSONObject

internal class WalletVault(private val a: Activity) {
    private class Oversize : Exception()
    private class Busy : Exception()
    companion object {
        private val working = java.util.concurrent.atomic.AtomicBoolean()
        fun busy() = working.get()
    }
    private val cards = "lumintap_cards"
    private val index = "hce_cards"
    private val limit = 16 * 1024 * 1024
    private fun prefs(name: String) = a.getSharedPreferences(name,0)
    private fun notify(id: Int) = Toast.makeText(a,id,Toast.LENGTH_LONG).show()

    fun pick(save: Boolean) {
        val intent = Intent(if (save) Intent.ACTION_CREATE_DOCUMENT else Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE).setType(if (save) "application/json" else "*/*")
        if (save) intent.putExtra(Intent.EXTRA_TITLE,"LuminTap-encrypted.json")
        a.startActivityForResult(intent, if (save) 4201 else 4202)
    }

    fun password(uri: Uri, save: Boolean) {
        val fields = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            val pad = Theme.dp(a,22)
            setPadding(pad,0,pad,0)
        }
        fun field(id: Int) = EditText(a).apply {
            setHint(id)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            isSaveEnabled = false
            importantForAutofill = android.view.View.IMPORTANT_FOR_AUTOFILL_NO
            fields.addView(this)
        }
        val first = field(R.string.vault_password)
        val second = if (save) field(R.string.vault_repeat) else null
        val dialog = Theme.dialog(a).setTitle(if (save) R.string.vault_save else R.string.vault_load)
            .setMessage(R.string.vault_note).setView(fields)
            .setNegativeButton(android.R.string.cancel,null).setPositiveButton(android.R.string.ok,null).show()
        dialog.window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        dialog.getButton(-1).setOnClickListener {
            if (first.length() < 10 || second != null && !android.text.TextUtils.equals(first.text,second.text)) {
                first.error = a.getString(R.string.vault_invalid)
                return@setOnClickListener
            }
            val key = CharArray(first.length()) { first.text[it] }
            first.text.clear()
            second?.text?.clear()
            dialog.dismiss()
            work(key) {
                try {
                    if (save) {
                        val clear = snapshot().toString().toByteArray()
                        if (clear.size > limit * 3 / 4 - 256) throw Oversize()
                        val data = VaultCipher.transform(clear,key,true)
                        val json = JSONObject().put("format",VaultCipher.HEADER)
                            .put("data",Base64.getEncoder().encodeToString(data)).toString()
                        requireNotNull(a.contentResolver.openOutputStream(uri,"wt")).bufferedWriter().use { it.write(json) }
                        complete()
                    } else {
                        val outer = requireNotNull(a.contentResolver.openInputStream(uri)).bufferedReader().use {
                            val buffer = CharArray(8192)
                            val text = StringBuilder()
                            while (true) {
                                val n = it.read(buffer)
                                if (n < 0) break
                                if (text.length+n > limit) throw Oversize()
                                text.append(buffer,0,n)
                            }
                            JSONObject(text.toString())
                        }
                        require(outer.getString("format") == VaultCipher.HEADER)
                        val encrypted = Base64.getDecoder().decode(outer.getString("data"))
                        val json = JSONObject(String(VaultCipher.transform(encrypted,key,false),Charsets.UTF_8))
                        review(json)
                    }
                } finally { key.fill('\u0000') }
            }
        }
    }

    private fun work(key: CharArray? = null, block: () -> Unit) {
        if (!working.compareAndSet(false,true)) { key?.fill(0.toChar()); notify(R.string.vault_in_use); return }
        val progress = Theme.dialog(a).setMessage(R.string.vault_busy).setCancelable(false).show()
        Thread {
            try { block() } catch (e: Exception) {
                val message = when(e) {
                    is Oversize -> R.string.vault_limit
                    is Busy -> R.string.vault_stop
                    else -> R.string.vault_fail
                }
                a.runOnUiThread { notify(message) }
            } finally {
                working.set(false)
                a.runOnUiThread { if (!a.isDestroyed && progress.isShowing) progress.dismiss() }
            }
        }.start()
    }

    private fun complete() = a.runOnUiThread {
        notify(R.string.vault_done)
        if (!a.isFinishing && !a.isDestroyed) a.recreate()
    }

    private fun snapshot(): JSONObject {
        val profiles = HceProfiles.list(a,null)
        val result = JSONObject()
        for (p in profiles) result.put("card_"+p.id,JSONObject(prefs("card_"+p.id).all))
        return result.put(index,JSONObject(prefs(index).all)).put(cards,JSONObject(prefs(cards).all))
    }

    private fun review(json: JSONObject) {
        val wallet = json.getJSONObject(cards)
        val profiles = json.getJSONObject(index)
        require(profiles.get("migrated") == true)
        val ids = profiles.keys().asSequence().filter { it != "migrated" }.toList()
        require(json.length() == ids.size + 2)
        for (id in ids) {
            require(id.matches(Regex("(APDU|NDEF)_([a-fA-F0-9-]{36}|legacy)")) && profiles.get(id) is String)
            val profile = json.getJSONObject("card_"+id)
            for (k in profile.keys()) {
                val v = profile.get(k)
                require(when (k) {
                    "auth" -> v is Int && v in 0..2
                    "format" -> v is Int && v in 0..7
                    else -> v is String
                })
            }
        }
        for (k in wallet.keys()) {
            val v = wallet.get(k)
            require(when (k) {
                "auto_revert_sec","sched_on_min","sched_off_min" -> v is Int
                "auto_enabled","auto_haptic","hide_uid","auto_scan_on_launch","launch_nfc_prompted","sched_enabled","sched_prompted" -> v is Boolean
                else -> v is String
            })
        }
        val raw = wallet.optString("index","")
        val entries = CardStore.parseTsv(raw)
        val count = entries.size
        require(entries.map { it.id }.toSet().size == count)
        require(entries.all { it.id.isNotBlank() && AccessIdentity.validate(it.uidHex(),it.atqaHex(),it.sak).isEmpty() })
        require(count == raw.lineSequence().count { it.isNotEmpty() })
        wallet.put("auto_enabled",false).put("sched_enabled",false).remove("launch_nfc_prompted")
        wallet.remove("sched_prompted")
        // Compare by stable ID without displaying any card contents.
        fun signatures(root: JSONObject): Map<String,List<Any?>> {
            val bag = root.getJSONObject(cards)
            val result = mutableMapOf<String,List<Any?>>()
            fun add(id: String, payload: Any) {
                result[id] = listOf(payload,bag.opt("art_"+id),bag.opt("face_"+id),bag.opt("diy_toolbox_profile_"+id))
            }
            for (line in bag.optString("index","").lineSequence()) {
                val id = CardStore.parseTsv(line).firstOrNull()?.id ?: continue
                add(id,line)
            }
            val names = root.getJSONObject(index)
            for (id in names.keys()) if (id != "migrated") {
                val profile = root.getJSONObject("card_"+id)
                add(id,names.getString(id) to profile.keys().asSequence().associateWith { profile.get(it) })
            }
            return result
        }
        val old = signatures(snapshot())
        val next = signatures(json)
        val delta = a.getString(R.string.vault_delta,(next.keys-old.keys).size,
            next.keys.count { it in old && old[it] != next[it] },(old.keys-next.keys).size)
        a.runOnUiThread {
            if (a.isDestroyed || a.isFinishing) return@runOnUiThread
            Theme.dialog(a).setTitle(R.string.vault_load)
                .setMessage(delta + "\n\n" + a.getString(R.string.vault_confirm,count,ids.size) + "\n\n" + a.getString(R.string.vault_caution))
                .setNegativeButton(android.R.string.cancel,null)
                .setPositiveButton(android.R.string.ok) { _,_ -> work { restore(json) } }.show()
        }
    }

    private fun restore(json: JSONObject) {
        val store = CardStore(a)
        if (AccessBackend(a).getActiveIdentity() != null || store.isAutoEnabled() || store.isScheduleEnabled() ||
            Card.active || Card.diyToolboxActive || WalletHce.active(a) || ApduService.session != null) throw Busy()
        val before = snapshot()
        val names = (before.keys().asSequence() + json.keys().asSequence()).toSet()
        fun write(data: JSONObject) {
            for (name in names) {
                val editor = prefs(name).edit().clear()
                val obj = data.optJSONObject(name) ?: JSONObject()
                for (k in obj.keys()) when (val value = obj.get(k)) {
                    is Boolean -> editor.putBoolean(k,value)
                    is Int -> editor.putInt(k,value)
                    is String -> editor.putString(k,value)
                    else -> error("Invalid field")
                }
                check(editor.commit())
            }
        }
        try { write(json) } catch (failure: Exception) { write(before); throw failure }
        Automation.revoke(a)
        NfcScheduler.reschedule(a)
        CardWidget.refresh(a)
        AppState.publish(a)
        complete()
    }
}
