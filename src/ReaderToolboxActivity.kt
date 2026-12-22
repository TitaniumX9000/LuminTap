package net.stellafield.lumintap

import android.nfc.NdefMessage
import android.nfc.NdefRecord
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.IsoDep
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import java.nio.charset.StandardCharsets
import java.util.Arrays

class ReaderToolboxActivity : TraceActivity() {
    private var nfc: NfcAdapter? = null
    private lateinit var mode: Spinner
    private lateinit var isoAlgorithm: Spinner
    private lateinit var aid: EditText
    private lateinit var script: EditText
    private lateinit var key: EditText
    private lateinit var keyNo: EditText
    private lateinit var sunUrl: EditText
    private lateinit var macOffset: EditText
    private lateinit var log: TextView
    // Keep the adapter in reader mode between requests. A tag must never replay a write.
    private val pending = java.util.concurrent.atomic.AtomicReference<((Tag) -> Unit)?>(null)
    @Volatile private var generation = 0
    @Volatile private var channel: IsoDep? = null
    private var listening = false
    @Volatile private var busy: Boolean = false

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        nfc = NfcAdapter.getDefaultAdapter(this)
        val scroll = ScrollView(this)
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        val gap = Theme.dp(this, 20f)
        root.setOnApplyWindowInsetsListener({ v, insets ->
            root.setPadding(
                gap,
                gap + insets.getSystemWindowInsetTop(),
                gap,
                gap + insets.getSystemWindowInsetBottom(),
            )
            insets
        })
        scroll.addView(root)
        val t = Theme.of(this)
        Theme.applyEdgeToEdge(this, t)
        scroll.setBackgroundColor(t.bg)
        val bar = LinearLayout(this)
        bar.setGravity(android.view.Gravity.CENTER_VERTICAL)
        bar.addView(
            Theme.iconCircleButton(
                this,
                R.drawable.ic_back,
                t.surface,
                t.onSurface,
                42,
                getString(R.string.apdu_back),
                this::finish,
            )
        )
        bar.addView(
            Theme.text(this, "  " + getString(R.string.physical_reader), 21f, t.onSurface, true)
        )
        root.addView(bar, spacing())
        mode =
            Theme.dropdown(
                this,
                arrayOf(
                    "ISO 7816-4 \u00b7 APDU",
                    "NTAG 424 DNA \u00b7 SUN verify",
                    "NTAG 424 DNA \u00b7 SUN write",
                    "DESFire EV2/EV3 \u00b7 AES",
                ),
            )
        isoAlgorithm = Theme.dropdown(this, arrayOf("Raw APDU", "AES-CMAC-8", "HMAC-SHA256-8"))
        root.addView(mode, spacing())
        root.addView(isoAlgorithm, spacing())
        aid = field(root, getString(R.string.apdu_aid), "")
        script = field(root, getString(R.string.apdu_commands), "")
        script.setMinLines(3)
        val assertions = Theme.text(this, getString(R.string.studio_verify), 13f, t.onSurfaceVar, false)
        root.addView(assertions, spacing())
        script.setHint("00 A4 04 00 07 F0 4C 55 4D 49 4E 01 00\n80 CA 00 00 00")
        val sample =
            Theme.pillButton(
                this,
                getString(R.string.apdu_example),
                R.drawable.ic_code,
                t.primaryCont,
                t.onPrimaryCont,
                570425344,
                Runnable {
                    aid.setText(ApduLab.SAMPLE_AID)
                    script.setText(
                        (if (isoAlgorithm.getSelectedItemPosition() == 0) ApduLab.READ
                        else ApduLab.SAMPLE_AUTH)
                    )
                },
            )
        root.addView(sample, spacing())
        key = field(root, "AES-128 key hex (or HMAC key hex for ISO)", "")
        key.setInputType((InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD))
        keyNo = field(root, "Key number", "0")
        sunUrl = field(root, "SUN URL base for writing", "https://example.com/scan")
        macOffset =
            field(root, "SUN CMAC input offset in NDEF file (verify; blank = MAC offset)", "")
        key.setSaveEnabled(false)
        isoAlgorithm.setOnItemSelectedListener(
            object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(p: android.widget.AdapterView<*>) {}

                override fun onItemSelected(
                    p: android.widget.AdapterView<*>,
                    v: View,
                    i: Int,
                    id: Long,
                ) {
                    visible(key, mode.getSelectedItemPosition() != 0 || i != 0)
                }
            }
        )
        mode.setOnItemSelectedListener(
            object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(p: android.widget.AdapterView<*>) {}

                override fun onItemSelected(
                    p: android.widget.AdapterView<*>,
                    v: View,
                    i: Int,
                    id: Long,
                ) {
                    isoAlgorithm.setVisibility((if (i == 0) View.VISIBLE else View.GONE))
                    visible(aid, i == 0 || i == 3)
                    visible(script, i == 0)
                    assertions.visibility = script.visibility
                    sample.setVisibility((if (i == 0) View.VISIBLE else View.GONE))
                    visible(key, i != 0 || isoAlgorithm.getSelectedItemPosition() != 0)
                    visible(keyNo, i == 2 || i == 3)
                    visible(sunUrl, i == 2)
                    visible(macOffset, i == 1)
                }
            }
        )
        root.addView(
            Theme.pillButton(
                this,
                getString(R.string.reader_start),
                R.drawable.ic_nfc,
                t.primary,
                t.onPrimary,
                872415231,
                this::arm,
            ),
            spacing(),
        )
        root.addView(
            Theme.pillButton(
                this,
                getString(R.string.reader_stop),
                R.drawable.ic_stop,
                t.surfaceHigh,
                t.onSurface,
                570425344,
                this::disarm,
            ),
            spacing(),
        )
        log = Theme.text(this, "", 13f, t.onSurfaceVar, false)
        log.setTextIsSelectable(true)
        log.setTypeface(Theme.mono())
        root.addView(traceButton(), spacing())
        root.addView(log)
        setContentView(scroll)
    }

    private fun field(root: LinearLayout, label: String, value: String): EditText {
        val t = Theme.of(this)
        val text = Theme.text(this, label, 12f, t.primary, true)
        root.addView(text)
        val input = EditText(this)
        input.setTag(text)
        input.setText(value)
        input.setTypeface(Theme.mono())
        input.setTextSize(14f)
        input.setTextColor(t.onSurface)
        input.setBackground(Theme.rounded(this, t.surface, 16f))
        val pad = Theme.dp(this, 14f)
        input.setPadding(pad, pad, pad, pad)
        root.addView(input, spacing())
        return input
    }

    private fun visible(field: EditText, show: Boolean) {
        field.setVisibility((if (show) View.VISIBLE else View.GONE))
        (field.getTag() as View).setVisibility(field.getVisibility())
    }

    private fun spacing(): LinearLayout.LayoutParams {
        val lp = LinearLayout.LayoutParams(-1, -2)
        lp.setMargins(0, Theme.dp(this, 6f), 0, Theme.dp(this, 14f))
        return lp
    }

    override fun clearSummary() {
        log.setText("")
    }

    private fun arm() {
        if (nfc?.isEnabled != true) {
            log.setText("NFC is unavailable or disabled")
            return
        }
        if (pending.get() != null || busy || !listen()) return
        val selected = mode.getSelectedItemPosition()
        val algorithm = ApduLab.algorithmAt(isoAlgorithm.getSelectedItemPosition())
        val aidText = aid.getText().toString()
        val scriptText = script.getText().toString()
        val keyText = key.getText().toString()
        val keyNumber = keyNo.getText().toString()
        val urlText = sunUrl.getText().toString()
        val inputOffset = macOffset.getText().toString()
        if (selected == 0) {
            try {
                ApduLab.validate(aidText, scriptText, keyText, algorithm)
            } catch (e: IllegalArgumentException) {
                log.setText(e.message)
                Toast.makeText(this, e.message, Toast.LENGTH_LONG).show()
                return
            }
        }
        val token = ++generation
        pending.set { tag ->
            if (token == generation)
                onTag(
                    token,
                    tag,
                    selected,
                    algorithm,
                    aidText,
                    scriptText,
                    keyText,
                    keyNumber,
                    urlText,
                    inputOffset,
                )
        }
        log.text = "Waiting for an ISO-DEP card…"
    }

    private fun listen(): Boolean {
        if (listening) return true
        val adapter = nfc ?: return false
        val flags =
            NfcAdapter.FLAG_READER_NFC_A or
                NfcAdapter.FLAG_READER_NFC_B or
                NfcAdapter.FLAG_READER_NFC_F or
                NfcAdapter.FLAG_READER_NFC_V or
                NfcAdapter.FLAG_READER_NFC_BARCODE or
                NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK or
                NfcAdapter.FLAG_READER_NO_PLATFORM_SOUNDS
        return try {
            adapter.enableReaderMode(
                this,
                { tag -> pending.getAndSet(null)?.invoke(tag) },
                flags,
                null,
            )
            listening = true
            true
        } catch (e: RuntimeException) {
            log.text = e.message
            false
        }
    }

    private fun disarm() {
        generation++
        pending.set(null)
        channel?.let { iso -> Thread { runCatching { iso.close() } }.start() }
        log.append("\nReader stopped")
    }

    override fun onResume() {
        super.onResume()
        listen()
    }

    override fun onPause() {
        if (busy || pending.get() != null) disarm()
        if (listening) runCatching { nfc?.disableReaderMode(this) }
        listening = false
        super.onPause()
    }

    @Synchronized
    private fun onTag(
        token: Int,
        tag: Tag,
        selected: Int,
        algorithm: Int,
        aidText: String,
        scriptText: String,
        keyText: String,
        keyNumber: String,
        urlText: String,
        inputOffset: String,
    ) {
        if (generation != token || busy) return
        busy = true
        log.post {
            if (generation == token) {
                TapFeedback.pulse(this)
            }
        }
        val trace = StringBuilder()
        val iso: IsoDep? = IsoDep.get(tag)
        if (iso == null) {
            runOnUiThread(
                Runnable {
                    if (generation == token) log.setText("This tag does not support ISO-DEP")
                }
            )
            busy = false
            return
        }
        try {
            channel = iso
            if (token != generation) return
            iso.connect()
            if (token != generation) return
            iso.setTimeout(5000)
            trace.append("UID: ").append(ToolboxProtocols.hex(tag.getId())).append('\n')
            when (selected) {
                0 -> {
                    ApduLab.run(
                        exchange@{ command ->
                            if (generation != token) throw java.io.IOException("Stopped")
                            if (command.size > iso.getMaxTransceiveLength())
                                throw java.io.IOException("APDU exceeds device limit")
                            return@exchange iso.transceive(command)
                        },
                        aidText,
                        scriptText,
                        keyText,
                        algorithm,
                        trace,
                    )
                }
                1 -> {
                    verifySun(iso, keyText, inputOffset, trace)
                }
                2 -> {
                    writeSun(iso, keyText, keyNumber, urlText, trace)
                }
                3 -> {
                    authenticateDesfire(iso, aidText, keyText, keyNumber, trace)
                }
                else -> {
                    throw IllegalArgumentException("Unknown protocol")
                }
            }
        } catch (ex: Exception) {
            trace
                .append("ERROR: ")
                .append((if (ex.message == null) ex.javaClass.simpleName else ex.message))
        } finally {
            try {
                iso.close()
            } catch (ignored: Exception) {}
            channel = null
            busy = false
            runOnUiThread(
                Runnable task@{
                    if (generation != token) return@task
                    traceLog.clear()
                    record(trace.toString())
                    log.setText(trace.toString())
                }
            )
        }
    }

    private fun authenticateDesfire(
        iso: IsoDep,
        aidText: String,
        keyText: String,
        keyNumber: String,
        trace: StringBuilder,
    ) {
        val selectedAid = ToolboxProtocols.hex(aidText)
        if (selectedAid.size != 0) {
            if (selectedAid.size != 3)
                throw IllegalArgumentException("DESFire native AID must be 3 bytes (little-endian)")
            ToolboxProtocols.status(
                ToolboxProtocols.send(
                    iso,
                    ToolboxProtocols.apdu(144, 90, 0, 0, selectedAid),
                    trace,
                ),
                145,
                0,
            )
        }
        val session =
            ToolboxProtocols.authenticateEv2First(
                iso,
                Integer.parseInt(keyNumber.trim()),
                ToolboxProtocols.hex(keyText),
                trace,
            )
        trace
            .append("EV2 mutual authentication OK; TI=")
            .append(ToolboxProtocols.hex(session.ti))
            .append('\n')
    }

    private fun verifySun(iso: IsoDep, keyText: String, inputOffset: String, trace: StringBuilder) {
        val file = readNdefFile(iso, trace)
        val message = NdefMessage(Arrays.copyOfRange(file, 2, file.size))
        val records = message.getRecords()
        if (records.size == 0 || records[0].toUri() == null)
            throw IllegalArgumentException("NDEF has no URI record")
        val url = records[0].toUri().toString()
        trace.append("SUN URL: ").append(url).append('\n')
        val uid = query(url, "uid")
        val counter = query(url, "ctr")
        val mac = query(url, "cmac")
        val uidBytes = ToolboxProtocols.hex(uid)
        val counterBytes = ToolboxProtocols.hex(counter)
        val macBytes = ToolboxProtocols.hex(mac)
        if (counterBytes.size != 3) throw IllegalArgumentException("SUN counter must be 3 bytes")
        val leCounter = byteArrayOf(counterBytes[2], counterBytes[1], counterBytes[0])
        val macAt = indexOf(file, mac.toByteArray(StandardCharsets.US_ASCII))
        if (macAt < 0) throw IllegalArgumentException("CMAC not found in NDEF file")
        val start =
            (if (inputOffset.trim().isEmpty()) macAt else Integer.parseInt(inputOffset.trim()))
        if (start < 0 || start > macAt) throw IllegalArgumentException("Invalid CMAC input offset")
        val valid =
            ToolboxProtocols.verifySunPlain(
                ToolboxProtocols.hex(keyText),
                uidBytes,
                leCounter,
                Arrays.copyOfRange(file, start, macAt),
                macBytes,
            )
        trace.append((if (valid) "SUN CMAC VALID" else "SUN CMAC INVALID")).append('\n')
    }

    private fun writeSun(
        iso: IsoDep,
        keyText: String,
        keyNumber: String,
        urlText: String,
        trace: StringBuilder,
    ) {
        if (!urlText.startsWith("https://"))
            throw IllegalArgumentException("SUN URL must start with https://")
        val keyBytes = ToolboxProtocols.hex(keyText)
        val authKey = Integer.parseInt(keyNumber.trim())
        if (authKey < 0 || authKey > 4)
            throw IllegalArgumentException("NTAG key number must be 0\u20134")
        val sep = (if (urlText.contains("?")) "&" else "?")
        val url = urlText + sep + "uid=11111111111111&ctr=222222&cmac=3333333333333333"
        val ndef = NdefMessage(arrayOf(NdefRecord.createUri(url))).toByteArray()
        val file =
            ToolboxProtocols.join(
                byteArrayOf(((ndef.size ushr 8)).toByte(), ndef.size.toByte()),
                ndef,
            )
        val uidAt = indexOf(file, "11111111111111".toByteArray(StandardCharsets.US_ASCII))
        val ctrAt = indexOf(file, "222222".toByteArray(StandardCharsets.US_ASCII))
        val macAt = indexOf(file, "3333333333333333".toByteArray(StandardCharsets.US_ASCII))
        if (file.size > 256 || uidAt < 0 || ctrAt < 0 || macAt < 0)
            throw IllegalArgumentException(
                "SUN NDEF template exceeds tag capacity or lacks mirrors"
            )
        ToolboxProtocols.status(
            ToolboxProtocols.send(iso, ToolboxProtocols.apdu(0, 164, 4, 0, NDEF_AID), trace),
            144,
            0,
        )
        ToolboxProtocols.requireNtag424(iso, trace)
        val session = ToolboxProtocols.authenticateEv2First(iso, authKey, keyBytes, trace)
        ToolboxProtocols.writeNdef(iso, session, file, trace)
        ToolboxProtocols.enablePlainSun(iso, session, uidAt, ctrAt, macAt, macAt, authKey, trace)
        trace.append(
            "SUN NDEF and SDM configuration written. Re-tap in verify mode with the same key.\n"
        )
    }

    companion object {
        private val NDEF_AID: ByteArray = ToolboxProtocols.hex("D2760000850101")

        private fun readNdefFile(iso: IsoDep, trace: StringBuilder): ByteArray {
            ToolboxProtocols.status(
                ToolboxProtocols.send(iso, ToolboxProtocols.apdu(0, 164, 4, 0, NDEF_AID), trace),
                144,
                0,
            )
            ToolboxProtocols.status(
                ToolboxProtocols.send(
                    iso,
                    ToolboxProtocols.apdu(0, 164, 0, 12, ToolboxProtocols.hex("E104")),
                    trace,
                ),
                144,
                0,
            )
            val first = ToolboxProtocols.send(iso, ToolboxProtocols.hex("00B0000002"), trace)
            ToolboxProtocols.status(first, 144, 0)
            val length = (((((first[0].toInt() and 255)) shl 8)) or ((first[1].toInt() and 255)))
            if (length < 1 || length > 254)
                throw IllegalArgumentException("Invalid NTAG NDEF length: " + length)
            val result = ByteArray(length + 2)
            result[0] = first[0]
            result[1] = first[1]
            var offset = 2
            while (offset < result.size) {
                val take = Math.min(128, result.size - offset)
                val response =
                    ToolboxProtocols.send(
                        iso,
                        byteArrayOf(
                            0,
                            176.toByte(),
                            ((offset ushr 8)).toByte(),
                            offset.toByte(),
                            take.toByte(),
                        ),
                        trace,
                    )
                ToolboxProtocols.status(response, 144, 0)
                if (response.size != take + 2) throw IllegalArgumentException("Short NDEF read")
                System.arraycopy(response, 0, result, offset, take)
                offset += take
            }
            return result
        }

        private fun query(url: String, key: String): String {
            for (part in url.substring(url.indexOf('?') + 1).split(Regex("&")).toTypedArray()) {
                val prefix = key + "="
                if (part.startsWith(prefix)) return part.substring(prefix.length)
            }
            throw IllegalArgumentException("SUN URL lacks " + key + " parameter")
        }

        private fun indexOf(haystack: ByteArray, needle: ByteArray): Int {
            outer@ for (i in 0..haystack.size - needle.size) {
                for (j in 0 until needle.size) if (haystack[i + j] != needle[j]) continue@outer
                return i
            }
            return -1
        }
    }
}
