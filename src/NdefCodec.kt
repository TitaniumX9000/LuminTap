package net.stellafield.lumintap

import android.content.Context
import android.content.SharedPreferences
import android.nfc.NdefMessage
import android.nfc.NdefRecord
import java.nio.charset.StandardCharsets

internal object NdefCodec {
    fun saved(ctx: Context, data: SharedPreferences): ApduLab.Responder {
        fun field(k: String) = data.getString(k,"").orEmpty()
        val format = data.getInt("format",0)
        val msg = if (format == 7) NdefMessage(ToolboxProtocols.hex(field("records")))
            else NdefMessage(current(ctx,format,field("body"),field("url"),field("person"),
                field("phone"),field("mail"),field("type"),field("secret")))
        return responder(encode(msg))
    }

    private fun escaped(field: String): String {
        return field.trim()
            .replace("\\", "\\\\")
            .replace("\r", "")
            .replace("\n", "\\n")
            .replace(",", "\\,")
            .replace(";", "\\;")
    }

    fun current(ctx: Context, format: Int, body: String, url: String, person: String, phone: String, mail: String, mime: String, secret: String): NdefRecord {
        var record: NdefRecord
        when (format) {
            1 -> {
                val uri = android.net.Uri.parse(url.trim()).normalizeScheme()
                if (
                    !(("http" == uri.getScheme()) || ("https" == uri.getScheme())) ||
                        android.text.TextUtils.isEmpty(uri.getHost()) ||
                        url.trim().matches(Regex(".*\\s.*"))
                )
                    throw IllegalArgumentException(ctx.getString(R.string.ndef_url_error))
                record = NdefRecord.createUri(uri)
            }
            2 -> {
                if (person.trim().isEmpty())
                    throw IllegalArgumentException(ctx.getString(R.string.ndef_name))
                val card =
                    "BEGIN:VCARD\r\nVERSION:3.0\r\nFN:" +
                        escaped(person) +
                        "\r\nN:" +
                        escaped(person) +
                        ";;;;\r\n" +
                        ((if (phone.trim().isEmpty()) ""
                        else "TEL;TYPE=CELL:" + escaped(phone) + "\r\n")) +
                        ((if (mail.trim().isEmpty()) "" else "EMAIL:" + escaped(mail) + "\r\n")) +
                        "END:VCARD\r\n"
                record =
                    NdefRecord.createMime("text/vcard", card.toByteArray(StandardCharsets.UTF_8))
            }
            3 -> {
                require(android.util.Patterns.EMAIL_ADDRESS.matcher(mail.trim()).matches()) { "Email" }
                record = NdefRecord.createUri("mailto:" + mail.trim())
            }
            4 -> {
                require(android.util.Patterns.PHONE.matcher(phone.trim()).matches()) { ctx.getString(R.string.ndef_phone) }
                record = NdefRecord.createUri("tel:" + android.telephony.PhoneNumberUtils.stripSeparators(phone.trim()))
            }
            5 -> {
                require(mime.trim().matches(Regex("[a-zA-Z0-9.+_-]+/[a-zA-Z0-9.+_-]+")) && mime.trim().length <= 255) { "MIME" }
                record = NdefRecord.createMime(mime.trim(), ToolboxProtocols.hex(body.trim()))
            }
            6 -> {
                val payload = try { Studio.wifi(mime, secret) }
                    catch (_: IllegalArgumentException) { throw IllegalArgumentException(ctx.getString(R.string.studio_wifi_error)) }
                record = NdefRecord.createMime("application/vnd.wfa.wsc", payload)
            }
            else -> {
                if (body.trim().isEmpty())
                    throw IllegalArgumentException(ctx.getString(R.string.ndef_text))
                record =
                    NdefRecord.createTextRecord(
                        java.util.Locale.getDefault().getLanguage(),
                        body,
                    )
            }
        }
        return record
    }

    fun encode(data: NdefMessage): ByteArray {
        val message = data.toByteArray()
        if (message.size > 4094) throw IllegalArgumentException("NDEF > 4096 B")
        return ToolboxProtocols.join(
            byteArrayOf(((message.size shr 8)).toByte(), message.size.toByte()),
            message,
        )
    }

    fun responder(bytes: ByteArray): ApduLab.Responder {
        val file = Type4(bytes)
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
