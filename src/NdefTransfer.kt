package net.stellafield.lumintap

import android.app.AlertDialog
import android.nfc.NdefMessage
import android.nfc.NfcAdapter
import android.nfc.tech.Ndef
import java.util.concurrent.atomic.AtomicBoolean

internal class NdefTransfer(private val host: NdefActivity) {
    @Volatile private var window: AlertDialog? = null
    private val adapter = NfcAdapter.getDefaultAdapter(host)

    fun close() {
        val old = window ?: return
        window = null
        runCatching { adapter?.disableReaderMode(host) }
        old.dismiss()
    }

    fun begin(write: NdefMessage?, onRead: (NdefMessage) -> Unit) {
        if (adapter?.isEnabled != true) return NfcPages.open(host)
        if (host.live || ApduService.session != null || AccessBackend(host).isActiveLocally()) {
            host.show(host.getString(R.string.peer_busy))
            return
        }
        val dialog = Theme.dialog(host).setTitle(if (write == null) R.string.studio_read else R.string.studio_write)
            .setMessage(R.string.studio_hold).setNegativeButton(R.string.btn_cancel, null).show()
        window = dialog
        dialog.setOnDismissListener { if (window === dialog) close() }
        dialog.setOnCancelListener { if (window === dialog) close() }
        val used = AtomicBoolean()
        val flags = NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or
            NfcAdapter.FLAG_READER_NFC_F or NfcAdapter.FLAG_READER_NFC_V or NfcAdapter.FLAG_READER_NO_PLATFORM_SOUNDS
        try {
            adapter.enableReaderMode(host, { tag ->
                if (window !== dialog || !used.compareAndSet(false, true)) return@enableReaderMode
                val result = runCatching {
                    requireNotNull(Ndef.get(tag)).use { channel ->
                        channel.connect()
                        if (write != null) {
                            require(channel.isWritable && write.byteArrayLength <= channel.maxSize)
                            check(window === dialog)
                            channel.writeNdefMessage(write)
                        }
                        val actual = requireNotNull(channel.ndefMessage)
                        require(actual.byteArrayLength <= 4094 && actual.records.size <= 32)
                        if (write != null) check(write.toByteArray().contentEquals(actual.toByteArray()))
                        actual
                    }
                }
                host.runOnUiThread {
                    if (window !== dialog) return@runOnUiThread
                    dialog.setCanceledOnTouchOutside(true)
                    dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setText(android.R.string.ok)
                    result.onSuccess {
                        TapFeedback.pulse(host)
                        if (write == null) onRead(it)
                        dialog.setMessage(if (write == null) "NDEF · " + it.records.size + " · " +
                            it.byteArrayLength + " B" else host.getString(R.string.studio_written))
                    }.onFailure {
                        dialog.setMessage(host.getString(if (write == null) R.string.studio_read_fail
                            else R.string.studio_write_fail))
                    }
                }
            }, flags, null)
        } catch (_: Exception) {
            close()
            host.show(host.getString(R.string.peer_fail))
        }
    }
}
