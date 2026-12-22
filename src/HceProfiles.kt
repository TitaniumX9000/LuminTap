package net.stellafield.lumintap

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import java.util.*

object HceProfiles {
    const val APDU: String = "APDU"
    const val NDEF: String = "NDEF"
    const val ID: String = "profile_id"
    const val START: String = "start_profile"
    private const val INDEX: String = "hce_cards"

    class Entry {
        val id: String
        val name: String
        val type: String

        constructor(id: String, name: String) {
            this.id = id
            this.name = name
            type = (if (id.startsWith(NDEF)) NDEF else APDU)
        }

        fun open(activity: Activity, start: Boolean) {
            activity.startActivity(
                Intent(
                        activity,
                        (if ((NDEF == type)) NdefActivity::class.java else ApduActivity::class.java),
                    )
                    .putExtra(ID, id)
                    .putExtra(START, start)
            )
        }
    }

    fun data(context: Context, id: String?): SharedPreferences {
        return context.getSharedPreferences("card_" + id, Context.MODE_PRIVATE)
    }

    private fun index(context: Context): SharedPreferences {
        val prefs = context.getSharedPreferences(INDEX, Context.MODE_PRIVATE)
        val legacy = context.getSharedPreferences("apdu_lab", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("migrated", false)) {
            val editor = prefs.edit()
            if (legacy.contains("aid")) {
                val id = "APDU_legacy"
                val copy = data(context, id).edit()
                for (key in arrayOf("aid", "select", "rules", "script")) copy.putString(
                    key,
                    legacy.getString(key, null),
                )
                copy.putInt("auth", legacy.getInt("auth", 0)).apply()
                editor.putString(id, legacy.getString("aid", APDU))
            }
            editor.putBoolean("migrated", true).apply()
        }
        return prefs
    }

    fun list(context: Context, filter: String?): MutableList<Entry> {
        val cards: MutableList<Entry> = ArrayList()
        for (item in index(context).getAll().entries) {
            if (!(item.value is String)) continue
            val card = Entry(item.key, item.value as String)
            if (filter == null || (card.type == filter)) cards.add(card)
        }
        cards.sortWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
        return cards
    }

    fun name(context: Context, id: String?): String {
        return index(context).getString(id, "").orEmpty()
    }

    fun fresh(type: String): String {
        return type + "_" + UUID.randomUUID()
    }

    fun save(context: Context, id: String?, name: String) {
        index(context).edit().putString(id, name).apply()
    }

    fun delete(context: Context, id: String?) {
        index(context).edit().remove(id).apply()
        context.getSharedPreferences("lumintap_cards",0).edit().remove("art_"+id).remove("face_"+id).apply()
        data(context, id).edit().clear().apply()
    }
}
