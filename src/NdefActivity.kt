package net.stellafield.lumintap

import android.content.SharedPreferences
import android.nfc.NdefMessage
import android.nfc.NdefRecord
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.*
import java.nio.charset.StandardCharsets

class NdefActivity : HceEditor() {
    private lateinit var format: Spinner
    private lateinit var body: EditText
    private lateinit var url: EditText
    private lateinit var person: EditText
    private lateinit var phone: EditText
    private lateinit var mail: EditText
    private lateinit var preview: TextView
    private lateinit var formats: Array<String>

    override fun kind(): String {
        return HceProfiles.NDEF
    }

    override fun defaultName(): String {
        return formats[format.getSelectedItemPosition()]
    }

    override fun build() {
        formats = arrayOf(getString(R.string.ndef_text), "URL", getString(R.string.ndef_contact))
        format = Theme.dropdown(this, formats)
        format.setSelection(draft.getInt("format", 0))
        root.addView(format, space())
        body = entry(getString(R.string.ndef_text), "body", CardStore(this).getNdefText(), true)
        url = entry("https://", "url", "", false)
        person = entry(getString(R.string.ndef_name), "person", "", false)
        phone = entry(getString(R.string.ndef_phone), "phone", "", false)
        mail = entry("Email", "mail", "", false)
        preview = Theme.text(this, "", 15f, t.onPrimaryCont, true)
        preview.setBackground(Theme.rounded(this, t.primaryCont, 20f))
        val p = Theme.dp(this, 18f)
        preview.setPadding(p, p, p, p)
        root.addView(preview, space())
        format.setOnItemSelectedListener(
            object : AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(p: AdapterView<*>) {}

                override fun onItemSelected(p: AdapterView<*>, v: View, i: Int, id: Long) {
                    update()
                }
            }
        )
        root.addView(
            Theme.text(this, getString(R.string.ndef_note), 13f, t.onSurfaceVar, false),
            space(),
        )
        update()
    }

    private fun entry(label: String, key: String, fallback: String, multi: Boolean): EditText {
        val group = LinearLayout(this)
        group.orientation = LinearLayout.VERTICAL
        group.addView(Theme.text(this, label, 13f, t.primary, true))
        val edit = input(draft.getString(key, fallback) ?: fallback, multi)
        group.addView(edit, space())
        root.addView(group)
        edit.addTextChangedListener(
            object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence, a: Int, b: Int, c: Int) {}

                override fun onTextChanged(s: CharSequence, a: Int, b: Int, c: Int) {}

                override fun afterTextChanged(s: Editable) {
                    if (this@NdefActivity::preview.isInitialized) update()
                }
            }
        )
        return edit
    }

    private fun update() {
        val kind = format.getSelectedItemPosition()
        for (field in arrayOf(body, url, person, phone, mail)) {
            val target = (if (field == body) 0 else (if (field == url) 1 else 2))
            (field.getParent() as View).setVisibility(
                (if (kind == target) View.VISIBLE else View.GONE)
            )
        }
        try {
            val file = encode()
            preview.setTextColor(t.onPrimaryCont)
            preview.setText(
                formats[kind] +
                    "  \u00b7  " +
                    file.size +
                    " / 4096 B\n\n" +
                    ((if (kind == 0) body.getText().toString()
                    else
                        (if (kind == 1) text(url)
                        else text(person) + "\n" + text(phone) + "\n" + text(mail))))
            )
        } catch (e: IllegalArgumentException) {
            preview.setTextColor(t.error)
            preview.setText(e.message)
        }
    }

    private fun escaped(field: EditText): String {
        return text(field)
            .replace("\\", "\\\\")
            .replace("\r", "")
            .replace("\n", "\\n")
            .replace(",", "\\,")
            .replace(";", "\\;")
    }

    private fun encode(): ByteArray {
        var record: NdefRecord
        when (format.getSelectedItemPosition()) {
            1 -> {
                val uri = android.net.Uri.parse(text(url)).normalizeScheme()
                if (
                    !(("http" == uri.getScheme()) || ("https" == uri.getScheme())) ||
                        android.text.TextUtils.isEmpty(uri.getHost()) ||
                        text(url).matches(Regex(".*\\s.*"))
                )
                    throw IllegalArgumentException(getString(R.string.ndef_url_error))
                record = NdefRecord.createUri(uri)
            }
            2 -> {
                if (text(person).isEmpty())
                    throw IllegalArgumentException(getString(R.string.ndef_name))
                val card =
                    "BEGIN:VCARD\r\nVERSION:3.0\r\nFN:" +
                        escaped(person) +
                        "\r\nN:" +
                        escaped(person) +
                        ";;;;\r\n" +
                        ((if (text(phone).isEmpty()) ""
                        else "TEL;TYPE=CELL:" + escaped(phone) + "\r\n")) +
                        ((if (text(mail).isEmpty()) "" else "EMAIL:" + escaped(mail) + "\r\n")) +
                        "END:VCARD\r\n"
                record =
                    NdefRecord.createMime("text/vcard", card.toByteArray(StandardCharsets.UTF_8))
            }
            else -> {
                if (text(body).isEmpty())
                    throw IllegalArgumentException(getString(R.string.ndef_text))
                record =
                    NdefRecord.createTextRecord(
                        java.util.Locale.getDefault().getLanguage(),
                        body.getText().toString(),
                    )
            }
        }
        val message = NdefMessage(record).toByteArray()
        if (message.size > 4094) throw IllegalArgumentException("NDEF > 4096 B")
        return ToolboxProtocols.join(
            byteArrayOf(((message.size shr 8)).toByte(), message.size.toByte()),
            message,
        )
    }

    override fun lock(locked: Boolean) {
        for (field in arrayOf(format, body, url, person, phone, mail)) field.setEnabled(!locked)
    }

    override fun persist(editor: SharedPreferences.Editor) {
        encode()
        val i = format.getSelectedItemPosition()
        editor.clear().putInt("format", i)
        if (i == 0) editor.putString("body", body.getText().toString())
        if (i == 1) editor.putString("url", text(url))
        if (i == 2)
            editor
                .putString("person", text(person))
                .putString("phone", text(phone))
                .putString("mail", text(mail))
    }

    override fun responder(): ApduLab.Responder {
        val file = Type4(encode())
        return object : ApduLab.Responder {
            override fun aid(): String {
                return Type4.AID
            }

            override fun reply(c: ByteArray?): ByteArray {
                return file.exchange(c)
            }

            override fun reset() {
                file.clear()
            }

            override fun summary(): String {
                return "NDEF \u00b7 " + ((if (file.read) "\u2713" else "\u2026"))
            }
        }
    }
}
