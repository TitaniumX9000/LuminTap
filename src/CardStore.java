package net.stellafield.lumintap;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Local-only SharedPreferences card wallet and preferences store.
 *
 * Fully backward-compatible with LuminTap 0.7's 7-column TSV index so upgrading
 * preserves every saved card without data loss. LuminTap 1.0 appends optional
 * `styleId` and `iconId` columns, plus JSON backup/restore via Rust `NativeCore`.
 */
final class CardStore {
    private static final String PREF = "lumintap_cards";
    private static final String KEY_INDEX = "index";
    private static final String KEY_AUTO_ID = "auto_card_id";
    private static final String KEY_AUTO_ENABLED = "auto_enabled";
    private static final String KEY_AUTO_REVERT_SEC = "auto_revert_sec";
    private static final String KEY_AUTO_HAPTIC = "auto_haptic";
    private static final String KEY_HIDE_UID = "hide_uid";
    private static final String KEY_AUTO_SCAN_ON_LAUNCH = "auto_scan_on_launch";
    private static final String KEY_LAUNCH_NFC_PROMPTED = "launch_nfc_prompted";
    private static final String KEY_NDEF_TEXT = "ndef_text";
    private static final String KEY_TOY_KEY = "toy_key";
    private static final String KEY_TOY_SECTOR = "toy_sector";
    private static final String KEY_TOY_PAYLOAD = "toy_payload";
    private static final String KEY_TOY_READER_KEY = "toy_reader_key";
    private static final String KEY_SCHED_ENABLED = "sched_enabled";
    private static final String KEY_SCHED_OFF_MIN = "sched_off_min";
    private static final String KEY_SCHED_ON_MIN = "sched_on_min";
    private static final String KEY_SCHED_PROMPTED = "sched_prompted";
    private static final String SEP = "\t";

    private final SharedPreferences prefs;

    CardStore(Context context) {
        this.prefs = context.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    List<AccessIdentity> list() {
        return parseTsv(prefs.getString(KEY_INDEX, ""));
    }

    static List<AccessIdentity> parseTsv(String raw) {
        List<AccessIdentity> out = new ArrayList<>();
        if (raw == null || raw.isEmpty()) return out;
        for (String line : raw.split("\n")) {
            if (line.isEmpty()) continue;
            String[] p = line.split(SEP, -1);
            if (p.length < 7) continue;
            try {
                int styleId = p.length >= 8 ? parseIntSafe(p[7], 0) : 0;
                int iconId = p.length >= 9 ? parseIntSafe(p[8], AccessIdentity.guessIconId(unescape(p[1])))
                        : AccessIdentity.guessIconId(unescape(p[1]));
                int patternId = p.length >= 10 ? parseIntSafe(p[9], 0) : 0;
                out.add(new AccessIdentity(
                        unescape(p[0]),
                        unescape(p[1]),
                        AccessIdentity.parseHex(p[2]),
                        AccessIdentity.parseHex(p[3]),
                        Integer.parseInt(p[4]),
                        unescape(p[5]),
                        Long.parseLong(p[6]),
                        styleId,
                        iconId,
                        patternId));
            } catch (Exception ignored) {
                // Skip malformed entry safely.
            }
        }
        return out;
    }

    AccessIdentity findById(String id) {
        if (id == null || id.isEmpty()) return null;
        for (AccessIdentity c : list()) {
            if (id.equals(c.id)) return c;
        }
        return null;
    }

    AccessIdentity save(String name, byte[] uid, byte[] atqa, int sak, String note, int styleId, int iconId) {
        return save(name, uid, atqa, sak, note, styleId, iconId, 0);
    }

    AccessIdentity save(String name, byte[] uid, byte[] atqa, int sak, String note, int styleId, int iconId, int patternId) {
        List<AccessIdentity> all = list();
        AccessIdentity candidate = new AccessIdentity(
                UUID.randomUUID().toString().substring(0, 8),
                name, uid, atqa, sak, note,
                System.currentTimeMillis(), styleId, iconId, patternId);
        for (AccessIdentity existing : all) {
            if (existing.sameHardware(candidate)) {
                return existing;
            }
        }
        all.add(0, candidate);
        persist(all);
        return candidate;
    }

    AccessIdentity update(AccessIdentity updated) {
        List<AccessIdentity> all = list();
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).id.equals(updated.id)) {
                all.set(i, updated);
                persist(all);
                return updated;
            }
        }
        all.add(0, updated);
        persist(all);
        return updated;
    }

    void rename(String id, String newName) {
        List<AccessIdentity> all = list();
        for (int i = 0; i < all.size(); i++) {
            AccessIdentity c = all.get(i);
            if (c.id.equals(id)) {
                all.set(i, new AccessIdentity(c.id, newName, c.uid, c.atqa, c.sak, c.note, c.createdAt, c.styleId, c.iconId));
                persist(all);
                return;
            }
        }
    }

    void delete(String id) {
        List<AccessIdentity> all = list();
        all.removeIf(c -> c.id.equals(id));
        if (id != null && id.equals(getAutoCardId())) {
            setAutoCardId("");
        }
        if (id != null) {
            prefs.edit().remove("toy_profile_" + id).apply();
        }
        persist(all);
    }

    static final class ToyProfile {
        final String key;
        final int sector;
        final String payload;

        ToyProfile(String key, int sector, String payload) {
            this.key = key == null || key.isEmpty() ? "lumintap-demo-key" : key;
            this.sector = Math.max(0, Math.min(15, sector));
            this.payload = payload == null ? "" : payload;
        }
    }

    void setToyProfile(String cardId, String key, int sector, String payload) {
        if (cardId == null || cardId.isEmpty()) return;
        String encoded = escape(key) + SEP + Math.max(0, Math.min(15, sector)) + SEP + escape(payload);
        prefs.edit().putString("toy_profile_" + cardId, encoded).apply();
    }

    ToyProfile getToyProfile(String cardId) {
        if (cardId == null || cardId.isEmpty()) return null;
        String raw = prefs.getString("toy_profile_" + cardId, null);
        if (raw == null || raw.isEmpty()) return null;
        String[] p = raw.split(SEP, -1);
        if (p.length < 3) return null;
        return new ToyProfile(unescape(p[0]), parseIntSafe(p[1], 1), unescape(p[2]));
    }

    boolean hasToyProfile(String cardId) {
        return cardId != null && !cardId.isEmpty() && prefs.contains("toy_profile_" + cardId);
    }

    // Settings & state
    String getAutoCardId() { return prefs.getString(KEY_AUTO_ID, ""); }
    void setAutoCardId(String id) { prefs.edit().putString(KEY_AUTO_ID, id == null ? "" : id).apply(); }

    boolean isAutoEnabled() { return prefs.getBoolean(KEY_AUTO_ENABLED, false); }
    void setAutoEnabled(boolean enabled) { prefs.edit().putBoolean(KEY_AUTO_ENABLED, enabled).apply(); }

    int getAutoRevertSeconds() {
        int raw = prefs.getInt(KEY_AUTO_REVERT_SEC, 15);
        return NativeCore.isLoaded() ? NativeCore.normalizeRevertSeconds(raw) : raw;
    }
    void setAutoRevertSeconds(int sec) {
        int norm = NativeCore.isLoaded() ? NativeCore.normalizeRevertSeconds(sec) : Math.max(10, Math.min(60, sec));
        prefs.edit().putInt(KEY_AUTO_REVERT_SEC, norm).apply();
    }

    boolean isAutoHaptic() { return prefs.getBoolean(KEY_AUTO_HAPTIC, true); }
    void setAutoHaptic(boolean enabled) { prefs.edit().putBoolean(KEY_AUTO_HAPTIC, enabled).apply(); }

    boolean isUidHidden() { return prefs.getBoolean(KEY_HIDE_UID, false); }
    void setUidHidden(boolean hidden) { prefs.edit().putBoolean(KEY_HIDE_UID, hidden).apply(); }

    /** Defaults strictly to FALSE: app starts in calm Standby, never auto-enters reader mode. */
    boolean isAutoScanOnLaunch() { return prefs.getBoolean(KEY_AUTO_SCAN_ON_LAUNCH, false); }
    void setAutoScanOnLaunch(boolean enabled) { prefs.edit().putBoolean(KEY_AUTO_SCAN_ON_LAUNCH, enabled).apply(); }

    boolean hasPromptedLaunchNfc() { return prefs.getBoolean(KEY_LAUNCH_NFC_PROMPTED, false); }
    void setPromptedLaunchNfc(boolean done) { prefs.edit().putBoolean(KEY_LAUNCH_NFC_PROMPTED, done).apply(); }

    String getNdefText() { return prefs.getString(KEY_NDEF_TEXT, "LuminTap 1.1"); }
    void setNdefText(String text) {
        String clean = (text == null || text.trim().isEmpty()) ? "LuminTap 1.1" : text.trim();
        prefs.edit().putString(KEY_NDEF_TEXT, clean).apply();
    }

    // Toy Encrypted Card Sandbox config
    String getToyKey() { return prefs.getString(KEY_TOY_KEY, "lumintap-demo-key"); }
    void setToyKey(String key) { prefs.edit().putString(KEY_TOY_KEY, key == null || key.isEmpty() ? "lumintap-demo-key" : key).apply(); }

    int getToySector() { return prefs.getInt(KEY_TOY_SECTOR, 1) & 0x0F; }
    void setToySector(int sector) { prefs.edit().putInt(KEY_TOY_SECTOR, Math.max(0, Math.min(15, sector))).apply(); }

    String getToyPayload() { return prefs.getString(KEY_TOY_PAYLOAD, "Hello Encrypted Card!"); }
    void setToyPayload(String payload) { prefs.edit().putString(KEY_TOY_PAYLOAD, payload == null ? "" : payload).apply(); }

    String getToyReaderKey() { return prefs.getString(KEY_TOY_READER_KEY, "lumintap-demo-key"); }
    void setToyReaderKey(String key) { prefs.edit().putString(KEY_TOY_READER_KEY, key == null ? "" : key).apply(); }

    // NFC Auto Schedule (defaults: off at 23:00, on at 07:00)
    boolean isScheduleEnabled() { return prefs.getBoolean(KEY_SCHED_ENABLED, false); }
    void setScheduleEnabled(boolean enabled) { prefs.edit().putBoolean(KEY_SCHED_ENABLED, enabled).apply(); }

    int getScheduleOffMin() { return prefs.getInt(KEY_SCHED_OFF_MIN, 23 * 60); }
    void setScheduleOffMin(int min) { prefs.edit().putInt(KEY_SCHED_OFF_MIN, ((min % 1440) + 1440) % 1440).apply(); }

    int getScheduleOnMin() { return prefs.getInt(KEY_SCHED_ON_MIN, 7 * 60); }
    void setScheduleOnMin(int min) { prefs.edit().putInt(KEY_SCHED_ON_MIN, ((min % 1440) + 1440) % 1440).apply(); }

    boolean hasPromptedSchedulePerm() { return prefs.getBoolean(KEY_SCHED_PROMPTED, false); }
    void setPromptedSchedulePerm(boolean done) { prefs.edit().putBoolean(KEY_SCHED_PROMPTED, done).apply(); }

    String exportJson() {
        String raw = prefs.getString(KEY_INDEX, "");
        String autoId = getAutoCardId();
        if (NativeCore.isLoaded()) {
            return NativeCore.exportJsonFromTsv(raw == null ? "" : raw, autoId);
        }
        return "{\"schema\":1,\"app\":\"LuminTap\",\"autoCardId\":\"" + autoId + "\",\"cards\":[]}";
    }

    /** Imports JSON backup via Rust `NativeCore`. Returns number of added/updated cards, or -1 on error. */
    int importJson(String json) {
        if (!NativeCore.isLoaded() || json == null || json.trim().isEmpty()) return -1;
        String res = NativeCore.importJsonToTsv(json);
        if (res == null || res.isEmpty() || !res.startsWith("AUTO:")) return -1;
        int nl = res.indexOf('\n');
        String autoId = nl >= 5 ? res.substring(5, nl) : "";
        String tsvBody = nl >= 0 && nl + 1 < res.length() ? res.substring(nl + 1) : "";
        List<AccessIdentity> incoming = parseTsv(tsvBody);
        List<AccessIdentity> current = list();
        int changed = 0;
        for (AccessIdentity card : incoming) {
            boolean dup = false;
            for (int i = 0; i < current.size(); i++) {
                if (current.get(i).sameHardware(card)) {
                    current.set(i, card);
                    dup = true;
                    break;
                }
            }
            if (!dup) current.add(card);
            changed++;
        }
        persist(current);
        if (!autoId.isEmpty() && findById(autoId) != null) {
            setAutoCardId(autoId);
        }
        return changed;
    }

    private void persist(List<AccessIdentity> all) {
        StringBuilder sb = new StringBuilder();
        for (AccessIdentity c : all) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(escape(c.id)).append(SEP)
                    .append(escape(c.name)).append(SEP)
                    .append(c.uidHex()).append(SEP)
                    .append(c.atqaHex()).append(SEP)
                    .append(c.sak).append(SEP)
                    .append(escape(c.note)).append(SEP)
                    .append(c.createdAt).append(SEP)
                    .append(c.styleId).append(SEP)
                    .append(c.iconId).append(SEP)
                    .append(c.patternId);
        }
        prefs.edit().putString(KEY_INDEX, sb.toString()).apply();
    }

    private static int parseIntSafe(String s, int def) {
        try { return Integer.parseInt(s); } catch (Exception ignored) { return def; }
    }

    private static String escape(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n");
    }

    private static String unescape(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '\\' && i + 1 < s.length()) {
                char next = s.charAt(++i);
                if (next == 't') sb.append('\t');
                else if (next == 'n') sb.append('\n');
                else sb.append(next);
            } else {
                sb.append(ch);
            }
        }
        return sb.toString();
    }
}
