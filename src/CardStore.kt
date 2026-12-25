package net.stellafield.lumintap

import android.content.Context
import android.content.SharedPreferences
import java.util.ArrayList
import java.util.Arrays
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

class CardStore {
    private val app: Context
    private val prefs: SharedPreferences

    constructor(context: Context) {
        app = context.getApplicationContext()
        this.prefs = app.getSharedPreferences(PREF, Context.MODE_PRIVATE)
    }

    fun list(): MutableList<AccessIdentity> {
        return parseTsv(prefs.getString(KEY_INDEX, ""))
    }

    fun findById(id: String?): AccessIdentity? {
        if (id == null || id.isEmpty()) return null
        for (c in list()) {
            if ((id == c.id)) return c
        }
        return null
    }

    fun save(
        name: String,
        uid: ByteArray,
        atqa: ByteArray,
        sak: Int,
        note: String,
        styleId: Int,
        iconId: Int,
    ): AccessIdentity {
        return save(name, uid, atqa, sak, note, styleId, iconId, 0)
    }

    fun save(
        name: String,
        uid: ByteArray,
        atqa: ByteArray,
        sak: Int,
        note: String,
        styleId: Int,
        iconId: Int,
        patternId: Int,
    ): AccessIdentity {
        val all = list()
        val candidate =
            AccessIdentity(
                UUID.randomUUID().toString().substring(0, 8),
                name,
                uid,
                atqa,
                sak,
                note,
                System.currentTimeMillis(),
                styleId,
                iconId,
                patternId,
            )
        for (existing in all) {
            if (existing.sameHardware(candidate)) {
                return existing
            }
        }
        all.add(0, candidate)
        persist(all)
        return candidate
    }

    fun update(updated: AccessIdentity): AccessIdentity {
        val all = list()
        for (i in 0 until all.size) {
            if ((all.get(i).id == updated.id)) {
                all.set(i, updated)
                persist(all)
                return updated
            }
        }
        all.add(0, updated)
        persist(all)
        return updated
    }

    fun rename(id: String, newName: String) {
        val all = list()
        for (i in 0 until all.size) {
            val c = all.get(i)
            if ((c.id == id)) {
                all.set(
                    i,
                    AccessIdentity(
                        c.id,
                        newName,
                        c.uid,
                        c.atqa,
                        c.sak,
                        c.note,
                        c.createdAt,
                        c.styleId,
                        c.iconId,
                    ),
                )
                persist(all)
                return
            }
        }
    }

    fun delete(id: String?) {
        val all = list()
        all.removeIf({ c -> (c.id == id) })
        if (id != null && (id == getAutoCardId())) {
            setAutoCardId("")
        }
        if (id != null) {
            prefs.edit().remove(DIY_TOOLBOX_PROFILE_PREFIX + id).remove("art_"+id).apply()
            saveRules(rules().filterNot { it.id == id })
            Automation.revokeCard(app, id)
        }
        persist(all)
    }

    class DiyToolboxProfile {
        val perSectorKeys: Boolean
        val selectedSector: Int
        val sharedKey: String
        val sectorKeys: Array<String>
        val payloads: Array<String>

        constructor(
            perSectorKeys: Boolean,
            selectedSector: Int,
            sharedKey: String?,
            sectorKeys: Array<String>?,
            payloads: Array<String>?,
        ) {
            this.perSectorKeys = perSectorKeys
            this.selectedSector =
                Math.max(0, Math.min(DIY_TOOLBOX_SECTOR_COUNT - 1, selectedSector))
            this.sharedKey = (if (sharedKey == null) DEFAULT_DIY_TOOLBOX_KEY else sharedKey)
            this.sectorKeys = normalizeValues(sectorKeys, this.sharedKey)
            this.payloads = normalizeValues(payloads, "")
        }

        fun effectiveSectorKeys(): Array<String> {
            if (perSectorKeys) return sectorKeys.clone()
            val keys = Array(SECTOR_COUNT) { "" }
            Arrays.fill(keys, sharedKey)
            return keys
        }

        companion object {
            const val SECTOR_COUNT: Int = 16

            fun defaults(): DiyToolboxProfile {
                val keys = Array(DIY_TOOLBOX_SECTOR_COUNT) { "" }
                Arrays.fill(keys, DEFAULT_DIY_TOOLBOX_KEY)
                val payloads = Array(DIY_TOOLBOX_SECTOR_COUNT) { "" }
                Arrays.fill(payloads, "")
                payloads[1] = "Hello Encrypted Card!"
                return DiyToolboxProfile(false, 1, DEFAULT_DIY_TOOLBOX_KEY, keys, payloads)
            }

            private fun normalizeValues(values: Array<String>?, fallback: String): Array<String> {
                return Array(DIY_TOOLBOX_SECTOR_COUNT) { values?.getOrNull(it) ?: fallback }
            }
        }
    }

    fun setDiyToolboxProfile(cardId: String?, profile: DiyToolboxProfile?) {
        if (cardId == null || cardId.isEmpty() || profile == null) return
        prefs
            .edit()
            .putString(DIY_TOOLBOX_PROFILE_PREFIX + cardId, encodeDiyToolboxProfile(profile))
            .apply()
    }

    fun getDiyToolboxProfile(cardId: String?): DiyToolboxProfile? {
        if (cardId == null || cardId.isEmpty()) return null
        val raw: String? = prefs.getString(DIY_TOOLBOX_PROFILE_PREFIX + cardId, null)
        if (raw == null || raw.isEmpty()) return null
        val p = raw.orEmpty().split(Regex(SEP)).toTypedArray()
        if (p.size != 3 + DIY_TOOLBOX_SECTOR_COUNT * 2) return null
        val keys = Array(DIY_TOOLBOX_SECTOR_COUNT) { "" }
        val payloads = Array(DIY_TOOLBOX_SECTOR_COUNT) { "" }
        for (i in 0 until DIY_TOOLBOX_SECTOR_COUNT) {
            keys[i] = unescape(p[3 + i * 2])
            payloads[i] = unescape(p[4 + i * 2])
        }
        return DiyToolboxProfile(
            ("1" == p[0]),
            parseIntSafe(p[1], 1),
            unescape(p[2]),
            keys,
            payloads,
        )
    }

    fun getDiyToolboxConfig(): DiyToolboxProfile {
        val raw: String? = prefs.getString(KEY_DIY_TOOLBOX_CONFIG, null)
        if (raw == null || raw.isEmpty()) return DiyToolboxProfile.defaults()
        val config: DiyToolboxProfile? = decodeDiyToolboxProfile(raw)
        if (config == null)
            throw IllegalStateException("Stored Studio configuration is invalid")
        return config
    }

    fun setDiyToolboxConfig(profile: DiyToolboxProfile?) {
        if (profile != null) {
            prefs.edit().putString(KEY_DIY_TOOLBOX_CONFIG, encodeDiyToolboxProfile(profile)).apply()
        }
    }

    fun hasDiyToolboxProfile(cardId: String?): Boolean {
        return cardId != null &&
            !cardId.isEmpty() &&
            prefs.contains(DIY_TOOLBOX_PROFILE_PREFIX + cardId)
    }

    fun getAutoCardId(): String {
        return prefs.getString(KEY_AUTO_ID, "").orEmpty()
    }

    fun setAutoCardId(id: String?, animateWidget: Boolean = false) {
        app.getSharedPreferences("widget_ui",0).edit().remove("profile").apply()
        val clear = id == null || id.isEmpty()
        val edit = prefs.edit().putString(KEY_AUTO_ID, (if (clear) "" else id))
        val stop = clear && isAutoEnabled()
        if (stop) edit.putBoolean(KEY_AUTO_ENABLED, false)
        edit.apply()
        if (stop) FieldMonitorSvc.stop(app)
        CardWidget.refresh(app, animateWidget)
        FieldMonitorSvc.refreshNotification(app)
    }

    fun isAutoEnabled(): Boolean {
        return prefs.getBoolean(KEY_AUTO_ENABLED, false)
    }

    fun setAutoEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_ENABLED, enabled).apply()
    }

    private fun normalizeRevert(sec: Int) =
        when {
            sec <= 10 -> 10
            sec <= 15 -> 15
            sec <= 30 -> 30
            else -> 60
        }

    fun getAutoRevertSeconds(): Int {
        val raw = prefs.getInt(KEY_AUTO_REVERT_SEC, 15)
        return normalizeRevert(raw)
    }

    fun setAutoRevertSeconds(sec: Int) {
        val norm = normalizeRevert(sec)
        prefs.edit().putInt(KEY_AUTO_REVERT_SEC, norm).apply()
    }

    fun isAutoHaptic(): Boolean {
        return prefs.getBoolean(KEY_AUTO_HAPTIC, true)
    }

    fun setAutoHaptic(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_HAPTIC, enabled).apply()
    }

    fun isUidHidden(): Boolean {
        return prefs.getBoolean(KEY_HIDE_UID, false)
    }

    fun setUidHidden(hidden: Boolean) {
        prefs.edit().putBoolean(KEY_HIDE_UID, hidden).apply()
    }

    fun isAutoScanOnLaunch(): Boolean {
        return prefs.getBoolean(KEY_AUTO_SCAN_ON_LAUNCH, false)
    }

    fun setAutoScanOnLaunch(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_SCAN_ON_LAUNCH, enabled).apply()
    }

    fun hasPromptedLaunchNfc(): Boolean {
        return prefs.getBoolean(KEY_LAUNCH_NFC_PROMPTED, false)
    }

    fun setPromptedLaunchNfc(done: Boolean) {
        prefs.edit().putBoolean(KEY_LAUNCH_NFC_PROMPTED, done).apply()
    }

    fun getNdefText(): String {
        return prefs.getString(KEY_NDEF_TEXT, "LuminTap 1.1").orEmpty()
    }

    fun setNdefText(text: String?) {
        val clean = (if ((text == null || text.trim().isEmpty())) "LuminTap 1.1" else text.trim())
        prefs.edit().putString(KEY_NDEF_TEXT, clean).apply()
    }

    fun getDiyToolboxReaderKey(): String {
        return prefs.getString(KEY_DIY_TOOLBOX_READER_KEY, "lumintap-demo-key").orEmpty()
    }

    fun setDiyToolboxReaderKey(key: String?) {
        prefs.edit().putString(KEY_DIY_TOOLBOX_READER_KEY, (key.orEmpty())).apply()
    }

    internal fun rules() = CardRule.decode(prefs.getString("card_rules", "").orEmpty())

    internal fun saveRules(rules: List<CardRule>) {
        prefs.edit().putString("card_rules", rules.joinToString("\n") { it.encode() }).apply()
        FieldMonitorSvc.refreshPlan()
        AppState.publish(app, AppState.PLAN)
        FieldMonitorSvc.refreshNotification(app)
    }

    fun currentCardId(): String {
        val rules = rules()
        if (rules.isEmpty()) return getAutoCardId()
        val cards = list()
        return CardRule.choose(rules, java.time.ZonedDateTime.now()) { id ->
            cards.any { it.id == id }
        } ?: getAutoCardId()
    }

    fun isScheduleEnabled(): Boolean {
        return prefs.getBoolean(KEY_SCHED_ENABLED, false)
    }

    fun setScheduleEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SCHED_ENABLED, enabled).apply()
    }

    fun schedule(): NfcPlan {
        return NfcPlan.decode(
            prefs.getString(KEY_WINDOWS, null),
            prefs.getInt(KEY_SCHED_OFF_MIN, 23 * 60),
            prefs.getInt(KEY_SCHED_ON_MIN, 7 * 60),
        )
    }

    fun saveSchedule(plan: NfcPlan) {
        val editor = prefs.edit().putString(KEY_WINDOWS, plan.encode())
        if (!plan.usable()) editor.putBoolean(KEY_SCHED_ENABLED, false)
        editor.apply()
    }

    fun hasPromptedSchedulePerm(): Boolean {
        return prefs.getBoolean(KEY_SCHED_PROMPTED, false)
    }

    fun setPromptedSchedulePerm(done: Boolean) {
        prefs.edit().putBoolean(KEY_SCHED_PROMPTED, done).apply()
    }

    fun exportJson(): String {
        val cards = JSONArray()
        for (c in list()) {
            cards.put(
                JSONObject().apply {
                    put("id", c.id)
                    put("name", c.name)
                    put("uid", c.uidHex())
                    put("atqa", c.atqaHex())
                    put("sak", c.sak)
                    put("note", c.note)
                    put("createdAt", c.createdAt)
                    put("styleId", c.styleId)
                    put("iconId", c.iconId)
                    put("patternId", c.patternId)
                }
            )
        }
        return JSONObject()
            .put("schema", 1)
            .put("app", "LuminTap")
            .put("autoCardId", getAutoCardId())
            .put("cards", cards)
            .toString()
    }

    fun importJson(json: String?): Int {
        if (json.isNullOrBlank()) return -1
        val root =
            try {
                JSONObject(json)
            } catch (_: org.json.JSONException) {
                return -1
            }
        val cards = root.optJSONArray("cards") ?: return -1
        val autoId = root.optString("autoCardId", "")
        val incoming = ArrayList<AccessIdentity>()
        for (i in 0 until cards.length()) {
            val c = cards.optJSONObject(i) ?: continue
            try {
                incoming.add(
                    AccessIdentity(
                        c.optString("id", "").ifBlank { UUID.randomUUID().toString().take(8) },
                        c.optString("name", ""),
                        AccessIdentity.parseHex(c.optString("uid", "")),
                        AccessIdentity.parseHex(c.optString("atqa", "")),
                        c.optInt("sak", -1),
                        c.optString("note", ""),
                        c.optLong("createdAt", 0L),
                        c.optInt("styleId", 0).coerceIn(0, 7),
                        c.optInt("iconId", 0).coerceIn(0, 7),
                        c.optInt("patternId", 0).coerceIn(0, 3),
                    )
                )
            } catch (_: IllegalArgumentException) {
                continue
            }
        }
        if (cards.length() > 0 && incoming.isEmpty()) return -1
        val current = list()
        // Local IDs link the identity to its DIY profile and Auto-Wake choice.
        // Preserve those links when merging a backup from a different installation.
        val used = current.mapTo(HashSet()) { it.id }
        val positions = current.indices.associateBy { current[it].hardwareKey() }.toMutableMap()
        var selected: String? = null
        for (card in incoming) {
            val key = card.hardwareKey()
            val index = positions[key]
            val id =
                if (index != null) current[index].id
                else {
                    var candidate = card.id
                    while (!used.add(candidate)) candidate = UUID.randomUUID().toString().take(8)
                    candidate
                }
            if (card.id == autoId) selected = id
            val merged =
                if (id == card.id) card
                else
                    AccessIdentity(
                        id,
                        card.name,
                        card.uid,
                        card.atqa,
                        card.sak,
                        card.note,
                        card.createdAt,
                        card.styleId,
                        card.iconId,
                        card.patternId,
                    )
            if (index != null) current[index] = merged
            else {
                positions[key] = current.size
                current.add(merged)
            }
        }
        persist(current)
        selected?.let { setAutoCardId(it) }
        return incoming.size
    }

    private fun AccessIdentity.hardwareKey() = uidHex() + ":" + atqaHex() + ":" + sak

    private fun persist(all: MutableList<AccessIdentity>) {
        val sb = StringBuilder()
        for (c in all) {
            if (sb.length > 0) sb.append('\n')
            sb.append(escape(c.id))
                .append(SEP)
                .append(escape(c.name))
                .append(SEP)
                .append(c.uidHex())
                .append(SEP)
                .append(c.atqaHex())
                .append(SEP)
                .append(c.sak)
                .append(SEP)
                .append(escape(c.note))
                .append(SEP)
                .append(c.createdAt)
                .append(SEP)
                .append(c.styleId)
                .append(SEP)
                .append(c.iconId)
                .append(SEP)
                .append(c.patternId)
        }
        prefs.edit().putString(KEY_INDEX, sb.toString()).apply()
        CardWidget.refresh(app)
    }

    companion object {
        private const val PREF: String = "lumintap_cards"
        private const val KEY_INDEX: String = "index"
        private const val KEY_AUTO_ID: String = "auto_card_id"
        private const val KEY_AUTO_ENABLED: String = "auto_enabled"
        private const val KEY_AUTO_REVERT_SEC: String = "auto_revert_sec"
        private const val KEY_AUTO_HAPTIC: String = "auto_haptic"
        private const val KEY_HIDE_UID: String = "hide_uid"
        private const val KEY_AUTO_SCAN_ON_LAUNCH: String = "auto_scan_on_launch"
        private const val KEY_LAUNCH_NFC_PROMPTED: String = "launch_nfc_prompted"
        private const val KEY_NDEF_TEXT: String = "ndef_text"
        private const val KEY_DIY_TOOLBOX_CONFIG: String = "diy_toolbox_config"
        private const val KEY_DIY_TOOLBOX_READER_KEY: String = "diy_toolbox_reader_key"
        private const val DIY_TOOLBOX_PROFILE_PREFIX: String = "diy_toolbox_profile_"
        private val DIY_TOOLBOX_SECTOR_COUNT: Int = DiyToolboxProfile.SECTOR_COUNT
        private const val DEFAULT_DIY_TOOLBOX_KEY: String = "lumintap-demo-key"
        private const val KEY_SCHED_ENABLED: String = "sched_enabled"
        private const val KEY_SCHED_OFF_MIN: String = "sched_off_min"
        private const val KEY_SCHED_ON_MIN: String = "sched_on_min"
        private const val KEY_SCHED_PROMPTED: String = "sched_prompted"
        private const val SEP: String = "\t"

        fun parseTsv(raw: String?): MutableList<AccessIdentity> {
            val out: MutableList<AccessIdentity> = ArrayList()
            if (raw == null || raw.isEmpty()) return out
            for (line in raw.split(Regex("\n")).toTypedArray()) {
                if (line.isEmpty()) continue
                val p = line.split(Regex(SEP)).toTypedArray()
                if (p.size < 7) continue
                try {
                    val styleId = (if (p.size >= 8) parseIntSafe(p[7], 0) else 0)
                    val iconId =
                        (if (p.size >= 9)
                            parseIntSafe(p[8], AccessIdentity.guessIconId(unescape(p[1])))
                        else AccessIdentity.guessIconId(unescape(p[1])))
                    val patternId = (if (p.size >= 10) parseIntSafe(p[9], 0) else 0)
                    out.add(
                        AccessIdentity(
                            unescape(p[0]),
                            unescape(p[1]),
                            AccessIdentity.parseHex(p[2]),
                            AccessIdentity.parseHex(p[3]),
                            Integer.parseInt(p[4]),
                            unescape(p[5]),
                            java.lang.Long.parseLong(p[6]),
                            styleId,
                            iconId,
                            patternId,
                        )
                    )
                } catch (ignored: Exception) {}
            }
            return out
        }

        private fun encodeDiyToolboxProfile(profile: DiyToolboxProfile): String {
            val encoded = StringBuilder()
            encoded
                .append((if (profile.perSectorKeys) "1" else "0"))
                .append(SEP)
                .append(profile.selectedSector)
                .append(SEP)
                .append(escape(profile.sharedKey))
            for (i in 0 until DIY_TOOLBOX_SECTOR_COUNT) {
                encoded
                    .append(SEP)
                    .append(escape(profile.sectorKeys[i]))
                    .append(SEP)
                    .append(escape(profile.payloads[i]))
            }
            return encoded.toString()
        }

        private fun decodeDiyToolboxProfile(raw: String?): DiyToolboxProfile? {
            val p = raw?.split(Regex(SEP))?.toTypedArray() ?: return null
            if (p.size != 3 + DIY_TOOLBOX_SECTOR_COUNT * 2) return null
            val keys = Array(DIY_TOOLBOX_SECTOR_COUNT) { "" }
            val payloads = Array(DIY_TOOLBOX_SECTOR_COUNT) { "" }
            for (i in 0 until DIY_TOOLBOX_SECTOR_COUNT) {
                keys[i] = unescape(p[3 + i * 2])
                payloads[i] = unescape(p[4 + i * 2])
            }
            return DiyToolboxProfile(
                ("1" == p[0]),
                parseIntSafe(p[1], 1),
                unescape(p[2]),
                keys,
                payloads,
            )
        }

        private const val KEY_WINDOWS: String = "schedule_windows"

        private fun parseIntSafe(s: String, def: Int): Int {
            try {
                return Integer.parseInt(s)
            } catch (ignored: Exception) {
                return def
            }
        }

        private fun escape(s: String?): String {
            if (s == null) return ""
            return s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n")
        }

        private fun unescape(s: String?): String {
            if (s == null) return ""
            val sb = StringBuilder()
            var i = 0
            while (i < s.length) {
                val ch = s[i]
                if (ch == '\\' && i + 1 < s.length) {
                    val next = s[++i]
                    if (next == 't') sb.append('\t')
                    else if (next == 'n') sb.append('\n') else sb.append(next)
                } else {
                    sb.append(ch)
                }
                i++
            }
            return sb.toString()
        }
    }
}
