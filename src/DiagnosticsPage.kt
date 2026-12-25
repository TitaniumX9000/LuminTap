package net.stellafield.lumintap

import android.content.pm.PackageManager
import android.os.Build
import android.widget.LinearLayout

internal fun PanelHost.diagnostics() {
    fun label(ok: Boolean) = getString(if (ok) R.string.diag_yes else R.string.diag_no)
    val status = createGroupCard()
    val adapter = android.nfc.NfcAdapter.getDefaultAdapter(this)
    val nfc = if (adapter?.isEnabled == false) getString(R.string.ui_off) else "NFC · " + label(adapter != null)
    val hce = packageManager.hasSystemFeature(PackageManager.FEATURE_NFC_HOST_CARD_EMULATION)
    val restricted = getSystemService(android.app.ActivityManager::class.java)?.isBackgroundRestricted
    val info = listOf(
        nfc + "\nHCE · " + label(hce),
        "UID · " + backend.checkCapability().name,
        getString(R.string.diag_rf) + " · " + (if (FieldMonitorSvc.running) label(true) else getString(R.string.diag_idle)),
        getString(R.string.feature_exact) + " · " + label(NfcScheduler.canScheduleExactAlarms(this)),
        getString(if (restricted == true) R.string.diag_restricted else R.string.diag_normal)
    )
    addInfoRow(status, R.drawable.ic_nfc, Build.MODEL + " · Android " + Build.VERSION.RELEASE,
        info.joinToString("\n") + "\n\n" + getString(R.string.diag_limits), false)

    fun action(group: LinearLayout, id: Int, divider: Boolean = true, block: () -> Unit) {
        val icon = when(id) {
            R.string.peer_card -> R.drawable.ic_cat_card
            R.string.peer_verify -> R.drawable.ic_check
            R.string.peer_uid -> R.drawable.ic_cat_key
            R.string.peer_ndef -> R.drawable.ic_code
            R.string.peer_reset -> R.drawable.ic_restore
            R.string.diag_view -> R.drawable.ic_eye
            else -> R.drawable.ic_delete
        }
        addNavRow(group, icon, getString(id), null, null, 0, 0, divider, Runnable(block))
    }
    mark(status,R.string.diagnostics)
    val tests = createGroupCard()
    addInfoRow(tests, R.drawable.ic_info, getString(R.string.peer), getString(R.string.peer_help), true)
    fun start(mode: PeerCheck.Mode) {
        val check = peer ?: PeerCheck(this).also { peer = it }
        check.start(mode)
    }
    if (hce) action(tests, R.string.peer_card) { start(PeerCheck.Mode.CARD) }
    action(tests, R.string.peer_verify, false) { start(PeerCheck.Mode.APDU) }
    val compare = createGroupCard()
    addInfoRow(compare, R.drawable.ic_info, "NFC-A", getString(R.string.peer_compare), true)
    action(compare, R.string.peer_uid) { start(PeerCheck.Mode.UID) }
    action(compare, R.string.peer_ndef) { start(PeerCheck.Mode.NDEF) }
    action(compare, R.string.peer_reset, false) { peer?.stop(); peer = null; toast(getString(R.string.peer_reset)) }

    val logs = createGroupCard()
    addSwitchRow(logs, R.drawable.ic_code, getString(R.string.diag_log), getString(R.string.diag_log_help),
        Diagnostics.enabled(this), true, { _, _, checked -> Diagnostics.enable(this, checked) })
    action(logs, R.string.diag_view) {
        val report = Diagnostics.report(this, backend)
        Theme.dialog(this).setTitle(R.string.diagnostics).setMessage(report)
            .setNeutralButton(R.string.diag_issue) { _, _ -> copy("LuminTap",report); openProject("issues/new") }
            .setPositiveButton(R.string.diag_copy) { _, _ -> copy("LuminTap", report) }
            .setNegativeButton(android.R.string.cancel, null).show()
    }
    action(logs, R.string.diag_clear, false) { Diagnostics.clear(this); toast(getString(R.string.diag_clear)) }
}
