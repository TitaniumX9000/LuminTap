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

    private val queue = mutableListOf<NdefRecord>()
    private val transfer by lazy { NdefTransfer(this) }
    private lateinit var mime: EditText
    private lateinit var secret: EditText
    private lateinit var tools: View
    private val queueMode = 7

    private fun message(): NdefMessage {
        if (format.selectedItemPosition == queueMode) {
            require(queue.isNotEmpty()) { getString(R.string.studio_record_limit) }
            return NdefMessage(queue.toTypedArray())
        }
        return NdefMessage(current())
    }

    private fun useRecords(records: List<NdefRecord>) {
        require(records.size in 1..32 && NdefMessage(records.toTypedArray()).byteArrayLength <= 4094) {
            getString(R.string.studio_record_limit)
        }
        queue.clear()
        queue.addAll(records)
        format.setSelection(queueMode)
        update()
    }

    private fun describe(record: NdefRecord): String {
        val type = record.type.decodeToString()
        val payload = record.payload
        val title = when {
            record.tnf == NdefRecord.TNF_WELL_KNOWN && type == "T" && payload.isNotEmpty() -> {
                val from = 1 + (payload[0].toInt() and 63)
                if (from > payload.size) "Text" else String(payload, from, payload.size - from,
                    if (payload[0] < 0) Charsets.UTF_16 else Charsets.UTF_8)
            }
            record.tnf == NdefRecord.TNF_WELL_KNOWN && type == "U" -> runCatching { record.toUri()?.toString() }.getOrNull() ?: "URI"
            else -> type.ifEmpty { "TNF " + record.tnf }
        }
        return title.take(100) + " · " + payload.size + " B"
    }

    private fun manageRecords() {
        if (queue.isEmpty()) return show(getString(R.string.studio_queue_help))
        Theme.dialog(this).setTitle(R.string.studio_list)
            .setItems(queue.map(::describe).toTypedArray()) { _, i ->
                Theme.dialog(this).setMessage(describe(queue[i])).setNegativeButton(R.string.btn_cancel, null)
                    .setPositiveButton(R.string.btn_delete) { _, _ ->
                        queue.removeAt(i)
                        if (queue.isEmpty() && format.selectedItemPosition == queueMode) format.setSelection(0)
                        update()
                    }.show()
            }.show()
    }

    private fun openTools() {
        val actions = linkedMapOf<Int, () -> Unit>()
        val kind = format.selectedItemPosition
        if (kind != queueMode) actions[R.string.studio_append] = { useRecords(queue + current()) }
        if (queue.isNotEmpty()) actions[R.string.studio_list] = ::manageRecords
        if (kind == 0 || kind == 1) actions[R.string.studio_qr_show] = {
            val value = if (kind == 0) body.text.toString() else text(url)
            current()
            val n = QrCodec.SIZE
            val image = ImageView(this)
            image.adjustViewBounds = true
            image.setImageBitmap(android.graphics.Bitmap.createBitmap(QrCodec.render(value), n, n,
                android.graphics.Bitmap.Config.ARGB_8888))
            Theme.dialog(this).setView(image).setPositiveButton(android.R.string.ok, null).show()
        }
        actions[R.string.studio_qr_read] = {
            startActivityForResult(android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(android.content.Intent.CATEGORY_OPENABLE).setType("image/*"), 814)
        }
        actions[R.string.studio_read] = {
            transfer.begin(null) { useRecords(it.records.toList()) }
        }
        actions[R.string.studio_write] = {
            val target = message()
            require(target.byteArrayLength <= 4094)
            Theme.dialog(this).setTitle("NDEF · " + target.byteArrayLength + " B")
                .setMessage(getString(R.string.studio_overwrite) + "\n\n" + target.records.joinToString("\n", transform = ::describe))
                .setNegativeButton(R.string.btn_cancel, null)
                .setPositiveButton(R.string.studio_write) { _, _ -> transfer.begin(target) {} }.show()
        }
        Theme.dialog(this).setTitle(R.string.studio_records)
            .setItems(actions.keys.map { getString(it) }.toTypedArray()) { _, i ->
                try { actions.values.elementAt(i).invoke() }
                catch (e: Exception) { show(e.message ?: getString(R.string.studio_invalid)) }
            }.show()
    }

    override fun onPause() {
        transfer.close()
        super.onPause()
    }

    override fun onActivityResult(request: Int, result: Int, data: android.content.Intent?) {
        super.onActivityResult(request, result, data)
        if (request != 814 || result != RESULT_OK) return
        val uri = data?.data ?: return
        if (uri.scheme != "content") return
        Thread {
            val qr = runCatching {
                val src = android.graphics.ImageDecoder.createSource(contentResolver, uri)
                val bitmap = android.graphics.ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
                    decoder.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
                    val edge = maxOf(info.size.width, info.size.height)
                    decoder.setTargetSampleSize((edge - 1) / 1440 + 1)
                }
                val w = bitmap.width
                val h = bitmap.height
                val pixels = IntArray(w * h)
                bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
                bitmap.recycle()
                QrCodec.read(pixels, w, h)
            }
            runOnUiThread {
                if (isFinishing || isDestroyed || live) return@runOnUiThread
                qr.onSuccess { value ->
                    val web = value.startsWith("https://", true) || value.startsWith("http://", true)
                    format.setSelection(if (web) 1 else 0)
                    (if (web) url else body).setText(value)
                    update()
                }.onFailure { show(getString(R.string.studio_qr_fail)) }
            }
        }.start()
    }

    override fun kind(): String {
        return HceProfiles.NDEF
    }

    override fun defaultName(): String {
        return formats[format.getSelectedItemPosition()]
    }

    override fun build() {
        formats = arrayOf(getString(R.string.ndef_text), "URL", getString(R.string.ndef_contact),
            "Email", getString(R.string.ndef_phone), "MIME · HEX", getString(R.string.studio_wifi), getString(R.string.studio_queue))
        format = Theme.dropdown(this, formats)
        runCatching {
            val saved = draft.getString("records", "").orEmpty()
            if (saved.isNotEmpty()) queue.addAll(NdefMessage(ToolboxProtocols.hex(saved)).records)
        }
        format.setSelection(draft.getInt("format", 0).coerceIn(0, queueMode))
        root.addView(format, space())
        body = entry(getString(R.string.ndef_text), "body", CardStore(this).getNdefText(), true)
        url = entry("https://", "url", "", false)
        person = entry(getString(R.string.ndef_name), "person", "", false)
        phone = entry(getString(R.string.ndef_phone), "phone", "", false)
        mail = entry("Email", "mail", "", false)
        mime = entry("MIME / SSID", "type", "", false)
        secret = entry(getString(R.string.studio_secret), "secret", "", false)
        secret.inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        secret.isSaveEnabled = false
        preview = Theme.text(this, "", 15f, t.onPrimaryCont, true)
        preview.setBackground(Theme.rounded(this, t.primaryCont, 20f))
        val p = Theme.dp(this, 18f)
        preview.setPadding(p, p, p, p)
        root.addView(preview, space())
        tools = button(R.string.studio_records, R.drawable.ic_code, this::openTools)
        root.addView(tools, space())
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
        for (field in arrayOf(body, url, person, phone, mail, mime, secret)) {
            val visible = when (field) {
                body -> kind == 0 || kind == 5
                url -> kind == 1
                person -> kind == 2
                phone -> kind == 2 || kind == 4
                mail -> kind == 2 || kind == 3
                mime -> kind == 5 || kind == 6
                else -> kind == 6
            }
            (field.parent as View).visibility = if (visible) View.VISIBLE else View.GONE
        }
        try {
            val value = message()
            require(value.byteArrayLength <= 4094) { getString(R.string.studio_record_limit) }
            preview.setTextColor(t.onPrimaryCont)
            preview.text = formats[kind] + " · " + (value.byteArrayLength + 2) + " / 4096 B\n\n" +
                value.records.joinToString("\n", transform = ::describe) +
                if (kind == queueMode) "\n\n" + getString(R.string.studio_queue_help) else ""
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

    private fun current(): NdefRecord {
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
            3 -> {
                require(android.util.Patterns.EMAIL_ADDRESS.matcher(text(mail)).matches()) { "Email" }
                record = NdefRecord.createUri("mailto:" + text(mail))
            }
            4 -> {
                require(android.util.Patterns.PHONE.matcher(text(phone)).matches()) { getString(R.string.ndef_phone) }
                record = NdefRecord.createUri("tel:" + android.telephony.PhoneNumberUtils.stripSeparators(text(phone)))
            }
            5 -> {
                require(text(mime).matches(Regex("[a-zA-Z0-9.+_-]+/[a-zA-Z0-9.+_-]+")) && text(mime).length <= 255) { "MIME" }
                record = NdefRecord.createMime(text(mime), ToolboxProtocols.hex(text(body)))
            }
            6 -> {
                val payload = try { Studio.wifi(mime.text.toString(), secret.text.toString()) }
                    catch (_: IllegalArgumentException) { throw IllegalArgumentException(getString(R.string.studio_wifi_error)) }
                record = NdefRecord.createMime("application/vnd.wfa.wsc", payload)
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
        return record
    }

    private fun encode(): ByteArray {
        val message = message().toByteArray()
        if (message.size > 4094) throw IllegalArgumentException("NDEF > 4096 B")
        return ToolboxProtocols.join(
            byteArrayOf(((message.size shr 8)).toByte(), message.size.toByte()),
            message,
        )
    }

    override fun lock(locked: Boolean) {
        for (field in arrayOf(format, body, url, person, phone, mail, mime, secret, tools)) field.setEnabled(!locked)
    }

    override fun persist(editor: SharedPreferences.Editor) {
        encode()
        val i = format.getSelectedItemPosition()
        editor.clear().putInt("format", i)
        if (i == queueMode) editor.putString("records", ToolboxProtocols.hex(message().toByteArray()))
        if (i == 3) editor.putString("mail", text(mail))
        if (i == 4) editor.putString("phone", text(phone))
        if (i == 5 || i == 6) editor.putString("type", mime.text.toString())
        if (i == 6) editor.putString("secret", secret.text.toString())
        if (i == 0 || i == 5) editor.putString("body", body.getText().toString())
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
