package net.stellafield.lumintap

import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.cardemulation.CardEmulation
import android.nfc.tech.IsoDep
import android.nfc.tech.Ndef
import android.nfc.tech.NfcA
import android.os.SystemClock
import java.util.concurrent.atomic.AtomicBoolean
import net.stellafield.lumintap.Diagnostics.Event
import net.stellafield.lumintap.ToolboxProtocols.hex

internal object PeerProtocol {
    const val AID = "F04C554D494E18"
    fun card() = ApduLab.Session(AID, "9000", ApduLab.SAMPLE_RULE, ApduLab.RAW, "")
    fun verify(send: (ByteArray) -> ByteArray): Boolean =
        send(hex("00A4040007" + AID + "00")).contentEquals(hex("9000")) &&
            send(hex(ApduLab.READ)).contentEquals(hex("4C756D696E5461709000"))
}

// One foreground session at a time. Reference data never goes to disk.
internal class PeerCheck(private val host: Activity) {
    private val adapter = NfcAdapter.getDefaultAdapter(host)
    private var dialog: AlertDialog? = null
    private var cleanup: (() -> Unit)? = null
    private class WrongReply : Exception()
    private var reference: ByteArray? = null
    private var identity: Triple<ByteArray, ByteArray, Short>? = null
    enum class Mode { CARD, APDU, UID, NDEF }

    fun stop() {
        val old = dialog
        dialog = null
        cleanup?.invoke()
        cleanup = null
        old?.dismiss()
    }

    fun start(mode: Mode) {
        stop()
        if (adapter?.isEnabled != true) {
            NfcPages.open(host)
            return
        }
        if (ApduService.session != null || AccessBackend(host).isActiveLocally()) {
            android.widget.Toast.makeText(host, R.string.peer_busy, 1).show()
            return
        }
        val window = AlertDialog.Builder(host).setTitle(R.string.peer)
            .setMessage(if (mode == Mode.CARD) R.string.peer_card_help else R.string.peer_wait)
            .setNegativeButton(android.R.string.cancel, null).show()
        dialog = window
        window.setOnDismissListener { if (dialog === window) stop() }
        try {
            if (mode == Mode.CARD) {
                val router = CardEmulation.getInstance(adapter)
                val component = ComponentName(host, ApduService::class.java)
                val category = CardEmulation.CATEGORY_OTHER
                val session = PeerProtocol.card()
                val previous = router.getAidsForService(component, category).orEmpty()
                check(router.registerAidsForService(component, category, listOf(PeerProtocol.AID)))
                cleanup = {
                    if (ApduService.session === session) {
                        ApduService.listener = null
                        ApduService.session = null
                        runCatching { router.unsetPreferredService(host) }
                        val restored = runCatching {
                            if (previous.isEmpty()) router.removeAidsForService(component, category)
                            else router.registerAidsForService(component, category, previous)
                        }.getOrDefault(false)
                        Diagnostics.log(host, if (restored) Event.HCE_STOP else Event.HCE_FAIL)
                    }
                }
                ApduService.session = session
                ApduService.listener = ApduService.Listener { command, response ->
                    if (hex(command) == ApduLab.READ && hex(response) == "4C756D696E5461709000")
                        host.runOnUiThread {
                            if (dialog === window) {
                                Diagnostics.log(host, Event.HCE_READ)
                                window.setMessage(host.getString(R.string.peer_replied))
                            }
                        }
                }
                router.setPreferredService(host, component)
                Diagnostics.log(host, Event.HCE_READY)
                return
            }
            val once = AtomicBoolean()
            val flags = NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NO_PLATFORM_SOUNDS or
                (if (mode == Mode.NDEF) 0 else NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK)
            adapter.enableReaderMode(host, { tag ->
                if (once.compareAndSet(false, true)) {
                    val result = runCatching { read(tag, mode) }
                    host.runOnUiThread {
                        if (dialog === window) {
                            result.onSuccess { it(window) }.onFailure { fail(window, it) }
                        }
                    }
                }
            }, flags, null)
            cleanup = { runCatching { adapter.disableReaderMode(host) } }
        } catch (_: Exception) {
            cleanup?.invoke()
            cleanup = null
            fail(window)
        }
    }

    private fun fail(window: AlertDialog, error: Throwable? = null) {
        val event = when (error) {
            is android.nfc.TagLostException -> Event.TAG_LOST
            is IllegalArgumentException -> Event.WRONG_TECH
            is WrongReply -> Event.WRONG_REPLY
            else -> Event.PEER_FAIL
        }
        Diagnostics.log(host, event)
        window.setMessage(host.getString(R.string.peer_fail))
    }

    private fun read(tag: Tag, mode: Mode): (AlertDialog) -> Unit {
        val start = SystemClock.elapsedRealtime()
        val a = requireNotNull(NfcA.get(tag))
        val uid = requireNotNull(tag.id)
        if (mode == Mode.UID) require(uid.isNotEmpty())
        val atqa = requireNotNull(a.atqa)
        val sak = a.sak
        val data = if (mode == Mode.NDEF)
            requireNotNull(Ndef.get(tag)?.cachedNdefMessage).toByteArray() else null
        if (mode == Mode.APDU) requireNotNull(IsoDep.get(tag)).use {
            it.connect()
            it.timeout = 2000
            if (!PeerProtocol.verify(it::transceive)) throw WrongReply()
        }
        val elapsed = SystemClock.elapsedRealtime() - start
        return { window ->
            val message = when {
                mode == Mode.APDU -> {
                    Diagnostics.log(host, Event.PEER_OK)
                    host.getString(R.string.peer_pass) + " · " + elapsed + " ms"
                }
                data != null -> {
                    val prev = reference
                    if (prev == null) reference = data
                    comparison(prev != null, data.contentEquals(prev), true) + " · " + data.size + " B"
                }
                else -> {
                    val prev = identity
                    if (prev == null) identity = Triple(uid, atqa, sak)
                    val match = prev != null && uid.contentEquals(prev.first) &&
                        atqa.contentEquals(prev.second) && sak == prev.third
                    val visible = if (CardStore(host).isUidHidden()) "••••" else hex(uid)
                    comparison(prev != null, match, false) +
                        "\nUID  " + visible + "\nATQA  " + hex(atqa) + "\nSAK  " + hex(byteArrayOf(sak.toByte()))
                }
            }
            window.setMessage(message)
            window.getButton(AlertDialog.BUTTON_NEGATIVE).setText(android.R.string.ok)
        }
    }

    private fun comparison(again: Boolean, same: Boolean, ndef: Boolean): String {
        val event = when {
            !again -> if (ndef) Event.NDEF_READ else Event.UID_READ
            same -> if (ndef) Event.NDEF_MATCH else Event.UID_MATCH
            else -> if (ndef) Event.NDEF_DIFFERENT else Event.UID_DIFFERENT
        }
        Diagnostics.log(host, event)
        return host.getString(when {
            !again -> R.string.peer_reference
            same -> R.string.peer_match
            else -> R.string.peer_difference
        })
    }
}
