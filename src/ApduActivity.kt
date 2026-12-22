package net.stellafield.lumintap

import android.content.SharedPreferences
import android.text.InputType
import android.view.View
import android.widget.*

class ApduActivity : HceEditor() {
    private lateinit var aid: EditText
    private lateinit var select: EditText
    private lateinit var rules: EditText
    private lateinit var key: EditText
    private lateinit var script: EditText
    private lateinit var auth: Spinner
    private lateinit var ruleEditor: View
    private lateinit var localTest: View

    override fun kind(): String {
        return HceProfiles.APDU
    }

    override fun defaultName(): String {
        return text(aid)
    }

    override fun build() {
        aid =
            field(
                "AID \u00b7 5\u201316 B",
                draft.getString("aid", ApduLab.SAMPLE_AID).orEmpty(),
                false,
            )
        select =
            field(
                getString(R.string.apdu_select),
                draft.getString("select", "9000").orEmpty(),
                false,
            )
        rules =
            field(
                getString(R.string.apdu_rules),
                draft.getString("rules", ApduLab.SAMPLE_RULE).orEmpty(),
                true,
            )
        ruleEditor = button(R.string.rule_editor, R.drawable.ic_code, this::editRules)
        root.addView(ruleEditor, space())
        root.addView(Theme.text(this, getString(R.string.apdu_auth), 13f, t.primary, true))
        auth =
            Theme.dropdown(
                this,
                arrayOf(getString(R.string.apdu_none), "AES-CMAC-8", "HMAC-SHA256-8"),
            )
        auth.setSelection(draft.getInt("auth", 0))
        root.addView(auth, space())
        val keyPanel = LinearLayout(this)
        keyPanel.orientation = LinearLayout.VERTICAL
        root.addView(keyPanel)
        keyPanel.addView(Theme.text(this, getString(R.string.apdu_key), 13f, t.primary, true))
        key = input("", false)
        key.setInputType((InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD))
        key.setSaveEnabled(false)
        keyPanel.addView(key, space())
        script =
            field(
                getString(R.string.apdu_test_input),
                draft
                    .getString(
                        "script",
                        (if (auth.getSelectedItemPosition() == 0) ApduLab.READ
                        else ApduLab.SAMPLE_AUTH),
                    )
                    .orEmpty(),
                true,
            )
        auth.setOnItemSelectedListener(
            object : AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: AdapterView<*>) {}

                override fun onItemSelected(parent: AdapterView<*>, view: View, i: Int, id: Long) {
                    keyPanel.setVisibility((if (i == 0) View.GONE else View.VISIBLE))
                    val old = text(script)
                    if ((old == ApduLab.READ) || (old == ApduLab.SAMPLE_AUTH))
                        script.setText((if (i == 0) ApduLab.READ else ApduLab.SAMPLE_AUTH))
                }
            }
        )
        localTest =
            button(
                R.string.apdu_test,
                R.drawable.ic_code,
                Runnable {
                    val trace = StringBuilder()
                    val states: MutableList<String> = java.util.ArrayList()
                    try {
                        val local = profile()
                        ApduLab.run(
                            exchange@{ cmd ->
                                val response = local.reply(cmd)
                                states.add(local.summary())
                                return@exchange response
                            },
                            local.aid,
                            text(script),
                            text(key),
                            algorithm(),
                            trace,
                        )
                    } catch (e: Exception) {
                        trace.append(e.message)
                    }
                    traceLog.clear()
                    record(trace.toString())
                    if (!states.isEmpty()) record(states.joinToString(" \u2192 "))
                    show(getString(R.string.apdu_test) + "\n" + trace)
                    scroll.smoothScrollTo(0, 0)
                },
            )
        root.addView(Theme.text(this, getString(R.string.studio_verify), 13f, t.onSurfaceVar, false))
        root.addView(localTest, space())
        root.addView(button(R.string.studio_template, R.drawable.ic_code, this::template), space())
        root.addView(Theme.text(this, getString(R.string.apdu_scope), 12f, t.onSurfaceVar, false))
    }

    private fun template() {
        if (live) return
        val data = input("", true)
        data.hint = "JSON"
        Theme.dialog(this).setTitle(R.string.studio_template)
            .setMessage(R.string.studio_warning).setView(data)
            .setNeutralButton(R.string.studio_export) { _, _ ->
                val json = org.json.JSONObject().put("type", "LuminTap.APDU.1")
                    .put("aid", text(aid)).put("select", text(select)).put("rules", text(rules))
                    .put("script", text(script)).put("auth", auth.selectedItemPosition).toString()
                if (json.length > 65536) return@setNeutralButton show(getString(R.string.studio_invalid))
                val clip = android.content.ClipData.newPlainText("APDU", json)
                clip.description.extras = android.os.PersistableBundle().apply {
                    putBoolean("android.content.extra.IS_SENSITIVE", true)
                }
                getSystemService(android.content.ClipboardManager::class.java)?.setPrimaryClip(clip)
            }
            .setNegativeButton(R.string.btn_cancel, null)
            .setPositiveButton(R.string.studio_apply) { _, _ ->
                runCatching {
                    require(data.length() <= 65536)
                    val json = org.json.JSONObject(text(data))
                    require(json.getString("type") == "LuminTap.APDU.1")
                    val method = json.getInt("auth")
                    require(method in 0..2)
                    val app = json.getString("aid")
                    val result = json.getString("select")
                    val routes = json.getString("rules")
                    val commands = json.getString("script")
                    val algorithm = ApduLab.algorithmAt(method)
                    ApduLab.Session.validateProfile(app, result, routes, algorithm)
                    ApduLab.validate(app, commands, "00".repeat(16), algorithm)
                    key.setText("")
                    aid.setText(app)
                    select.setText(result)
                    rules.setText(routes)
                    auth.setSelection(method)
                    script.setText(commands)
                }.onFailure { show(getString(R.string.studio_invalid)) }
            }.show()
    }

    private fun algorithm(): Int {
        return ApduLab.algorithmAt(auth.getSelectedItemPosition())
    }

    private fun profile(): ApduLab.Session {
        return ApduLab.Session(text(aid), text(select), text(rules), algorithm(), text(key))
    }

    override fun responder(): ApduLab.Responder? {
        if (algorithm() != ApduLab.RAW && text(key).isEmpty()) {
            key.requestFocus()
            key.setError(getString(R.string.apdu_key))
            show(getString(R.string.apdu_key))
            return null
        }
        return profile()
    }

    override fun lock(locked: Boolean) {
        for (v in arrayOf(aid, select, rules, key, auth, ruleEditor, localTest)) v.setEnabled(
            !locked
        )
    }

    override fun persist(editor: SharedPreferences.Editor) {
        val session =
            ApduLab.Session.validateProfile(text(aid), text(select), text(rules), algorithm())
        editor
            .putString("aid", session.aid)
            .putString("select", text(select))
            .putString("rules", text(rules))
            .putString("script", text(script))
            .putInt("auth", auth.getSelectedItemPosition())
    }

    private fun editRules() {
        val lines: java.util.ArrayList<String> = java.util.ArrayList()
        for (line in text(rules).split(Regex("\\R")).toTypedArray()) if (!line.trim().isEmpty())
            lines.add(line.trim())
        val labels: java.util.ArrayList<String> = java.util.ArrayList(lines)
        labels.add(0, getString(R.string.rule_add))
        Theme.dialog(this)
            .setTitle(R.string.rule_editor)
            .setItems(labels.toTypedArray(), { dialog, which -> editRule(lines, which - 1) })
            .show()
    }

    private fun ruleField(panel: LinearLayout, title: String, value: String): EditText {
        panel.addView(Theme.text(this, title, 12f, t.primary, true))
        val edit = input(value, false)
        panel.addView(edit, space())
        return edit
    }

    private fun editRule(lines: java.util.ArrayList<String>, index: Int) {
        val line = (if (index < 0) "start |  => 9000" else lines.get(index))
        if (line.startsWith("#")) return
        val bar = line.indexOf('|')
        val route = (if (bar < 0) "*" else line.substring(0, bar).trim())
        val states =
            route.replaceFirst(Regex("^\\?"), "").split(Regex("->"), limit = 2).toTypedArray()
        val pair = line.substring(bar + 1).split(Regex("=>"), limit = 2).toTypedArray()
        val view = ScrollView(this)
        val panel = LinearLayout(this)
        panel.orientation = LinearLayout.VERTICAL
        val pad = Theme.dp(this, 20f)
        panel.setPadding(pad, pad, pad, pad)
        view.addView(panel)
        val from = ruleField(panel, getString(R.string.rule_from), states[0].trim())
        val to =
            ruleField(
                panel,
                getString(R.string.rule_to),
                (if (states.size == 2) states[1].trim() else ""),
            )
        val cmd = ruleField(panel, "C-APDU", pair[0].trim())
        val result =
            ruleField(panel, "R-APDU \u00b7 SW1 SW2", (if (pair.size == 2) pair[1].trim() else ""))
        val allow = CheckBox(this)
        allow.setText(R.string.rule_public)
        allow.setTextColor(t.onSurface)
        allow.setChecked(route.startsWith("?"))
        allow.setVisibility((if (algorithm() == ApduLab.RAW) View.GONE else View.VISIBLE))
        panel.addView(allow)
        val builder =
            Theme.dialog(this)
                .setTitle(R.string.rule_editor)
                .setView(view)
                .setNegativeButton(R.string.btn_cancel, null)
                .setPositiveButton(R.string.btn_save, null)
        if (index >= 0)
            builder.setNeutralButton(
                R.string.btn_delete,
                { d, w ->
                    lines.removeAt(index)
                    rules.setText(lines.joinToString("\n"))
                },
            )
        val dialog = builder.show()
        dialog
            .getButton(-1)
            .setOnClickListener({ v ->
                try {
                    val path =
                        ((if (allow.isChecked()) "?" else "")) +
                            text(from) +
                            ((if (text(to).isEmpty()) "" else " -> " + text(to)))
                    ApduLab.Rule(path, text(result))
                    val updated =
                        path +
                            " | " +
                            ToolboxProtocols.hex(ApduLab.command(text(cmd))) +
                            " => " +
                            ToolboxProtocols.hex(ApduLab.response(text(result)))
                    if (index < 0) lines.add(updated) else lines.set(index, updated)
                    rules.setText(lines.joinToString("\n"))
                    dialog.dismiss()
                } catch (error: IllegalArgumentException) {
                    cmd.setError(error.message)
                }
            })
    }
}
