package net.stellafield.lumintap

import android.content.Intent
import android.os.Build
import android.widget.EditText
import android.widget.LinearLayout

internal fun PanelHost.renderMain() {
    val g3 = createGroupCard()
    addAutoSwitch(g3, true, Runnable { openScreen(R.string.set_auto_toggle) })
    addScheduleSwitch(g3, true, Runnable { openScreen(R.string.set_sec_schedule) })
    addSwitchRow(
        g3,
        R.drawable.ic_nfc,
        getString(R.string.set_auto_scan),
        getString(R.string.set_auto_scan_sub),
        store.isAutoScanOnLaunch(),
        false,
        { sw, subTv, checked -> store.setAutoScanOnLaunch(checked) },
    )
    addSectionHeader(getString(R.string.settings_preferences))
    val gSched = createGroupCard()
    addSwitchRow(
        gSched,
        R.drawable.ic_eye_off,
        getString(R.string.set_hide_uid),
        getString(R.string.set_hide_uid_sub),
        store.isUidHidden(),
        true,
        { sw, subTv, checked ->
            store.setUidHidden(checked)
            AppState.publish(this)
        },
    )
    addSwitchRow(
        gSched,
        R.drawable.ic_vibrate,
        getString(R.string.set_auto_haptic),
        getString(R.string.set_auto_haptic_sub),
        store.isAutoHaptic(),
        true,
        { _, _, checked ->
            store.setAutoHaptic(checked)
            FieldEvents.refresh(this)
            if (checked) TapFeedback.pulse(this)
        },
    )
    addNavRow(gSched, R.drawable.ic_palette, getString(R.string.theme_mode), themeName(),
        null, 0, 0, true, Runnable { chooseTheme() })
    addNavRow(gSched, R.drawable.ic_globe, getString(R.string.language), languageName(),
        null, 0, 0, false, Runnable { chooseLanguage() })
    addSectionHeader(getString(R.string.settings_manage))
    val menu = createGroupCard()
    addNavRow(menu, R.drawable.ic_route, getString(R.string.automation),
        getString(R.string.automate_sub), null, 0, 0, true, Runnable { openScreen(R.string.automation) })
    addPermissionSummary(menu)
    addNavRow(menu, R.drawable.ic_monitor, getString(R.string.diagnostics), getString(R.string.diag_sub),
        null, 0, 0, true, Runnable { openScreen(R.string.diagnostics) })
    addNavRow(
        menu,
        R.drawable.ic_tile,
        getString(R.string.set_sec_quick),
        null,
        null,
        0,
        0,
        true,
        Runnable { openScreen(R.string.set_sec_quick) },
    )
    addNavRow(
        menu,
        R.drawable.ic_archive,
        getString(R.string.set_sec_tools),
        null,
        null,
        0,
        0,
        true,
        Runnable { openScreen(R.string.set_sec_tools) },
    )
    addNavRow(
        menu,
        R.drawable.ic_info,
        getString(R.string.set_sec_about),
        null,
        version(),
        t.surfaceHigh,
        t.onSurface,
        false,
        Runnable { openScreen(R.string.set_sec_about) },
    )
}

internal fun PanelHost.renderQuick() {
    val g2 = createGroupCard()
    val walletHeld = isWalletRoleHeld()
    addNavRow(
        g2,
        R.drawable.ic_wallet,
        getString(R.string.set_wallet_role),
        getString(R.string.set_wallet_role_sub),
        getString((if (walletHeld) R.string.badge_set else R.string.badge_unset)),
        (if (walletHeld) t.primaryCont else t.surfaceHigh),
        (if (walletHeld) t.onPrimaryCont else t.onSurfaceVar),
        true,
        this::requestWalletRole,
    )
    addNavRow(
        g2,
        R.drawable.ic_tile,
        getString(R.string.set_qs_tile),
        getString(R.string.set_qs_tile_sub),
        null,
        0,
        0,
        false,
        this::addQsTile,
    )
}

internal fun PanelHost.renderStudio() {
    fun tool(group: LinearLayout, icon: Int, title: Int, detail: Int, last: Boolean, action: () -> Unit) {
        addNavRow(group, icon, getString(title), getString(detail), null, 0, 0, !last, Runnable(action))
    }
    addSectionHeader(getString(R.string.studio_cards), 8f)
    val cards = createGroupCard()
    tool(cards, R.drawable.ic_code, R.string.apdu_hce, R.string.studio_apdu, false) {
        startActivity(Intent(this, ApduActivity::class.java))
    }
    tool(cards, R.drawable.ic_nfc, R.string.ndef_title, R.string.studio_ndef, false) {
        startActivity(Intent(this, NdefActivity::class.java))
    }
    tool(cards, R.drawable.ic_lock, R.string.studio_private, R.string.studio_private_help, true) {
        startActivity(Intent(this, DiyToolboxActivity::class.java))
    }
    addSectionHeader(getString(R.string.studio_reader))
    val readers = createGroupCard()
    tool(readers, R.drawable.ic_nfc, R.string.physical_reader, R.string.studio_reader_help, false) {
        startActivity(Intent(this, ReaderToolboxActivity::class.java))
    }
    tool(readers, R.drawable.ic_code, R.string.studio_bytes, R.string.studio_bytes_help, false) {
        val input = EditText(this).apply { hint = "6F 05 84 03 41 42 43"; typeface = Theme.mono() }
        Theme.dialog(this).setTitle(R.string.studio_bytes).setView(input)
            .setNegativeButton(R.string.btn_cancel, null).setPositiveButton(R.string.studio_decode) { _, _ ->
                runCatching {
                    val data = ToolboxProtocols.hex(input.text.toString())
                    require(data.isNotEmpty())
                    val result = Studio.inspect(data)
                    Theme.dialog(this).setTitle("HEX · " + data.size + " B")
                        .setMessage(result).setPositiveButton(android.R.string.ok, null).show()
                }.onFailure { toast(getString(R.string.studio_invalid)) }
            }.show()
    }
    tool(readers, R.drawable.ic_info, R.string.diagnostics, R.string.diag_sub, true) {
        openScreen(R.string.diagnostics)
    }
}

internal fun PanelHost.renderTools() {
    val g5 = createGroupCard()
    for (save in listOf(true,false)) {
        addNavRow(g5, if (save) R.drawable.ic_shield else R.drawable.ic_restore,
            getString(if (save) R.string.vault_save else R.string.vault_load),null,null,0,0,true,
            Runnable { WalletVault(this).pick(save) })
    }
    addNavRow(
        g5,
        R.drawable.ic_upload,
        getString(R.string.set_export),
        getString(R.string.set_export_sub),
        null,
        0,
        0,
        true,
        Runnable {
            Theme.dialog(this)
                .setTitle(R.string.set_export)
                .setMessage(getString(R.string.backup_contents, store.list().size))
                .setPositiveButton(R.string.backup_file) { _, _ ->
                    startActivityForResult(
                        Intent(Intent.ACTION_CREATE_DOCUMENT)
                            .addCategory(Intent.CATEGORY_OPENABLE)
                            .setType("application/json")
                            .putExtra(Intent.EXTRA_TITLE, "LuminTap-cards.json"),
                        SAVE_BACKUP,
                    )
                }
                .setNeutralButton(android.R.string.copy) { _, _ ->
                    copy("LuminTap Backup JSON", store.exportJson())
                    toast(getString(R.string.toast_export_title))
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        },
    )
    addNavRow(
        g5,
        R.drawable.ic_download,
        getString(R.string.set_import),
        getString(R.string.set_import_sub),
        null,
        0,
        0,
        true,
        Runnable { showImportDialog() },
    )
    addNavRow(
        g5,
        R.drawable.ic_code,
        getString(R.string.ndef_title),
        null,
        null,
        0,
        0,
        true,
        Runnable { startActivity(Intent(this, NdefActivity::class.java)) },
    )
    addNavRow(
        g5,
        R.drawable.ic_restore,
        getString(R.string.set_force_restore),
        getString(R.string.set_force_restore_sub),
        null,
        0,
        0,
        false,
        Runnable {
            Thread(
                    Runnable {
                        val res = backend.stopAndRestore()
                        AppState.publish(this)
                        runOnUiThread(Runnable { toast(res.message) })
                    },
                    "LuminTapRestore",
                )
                .start()
        },
    )
}

internal fun PanelHost.renderAbout() {
    val g6 = createGroupCard()
    addNavRow(g6, R.drawable.ic_spark, getString(R.string.guide_replay), null, null, 0, 0, true,
        Runnable { startActivity(Intent(this, Welcome::class.java).putExtra("replay",true)) })
    val coreDesc = "Kotlin · Android JCA"
    val appVer = version()
    addInfoRow(g6, R.drawable.ic_info, "LuminTap " + appVer, coreDesc, true)
    addInfoRow(
        g6,
        R.drawable.ic_restore,
        getString(R.string.set_sec_schedule),
        getString(R.string.schedule_explain),
        true,
    )
    addInfoRow(
        g6,
        R.drawable.ic_shield,
        getString(R.string.set_about_api),
        backend.apiFlavorLabel() +
            " \u00b7 " +
            Build.DEVICE +
            " (Android " +
            Build.VERSION.RELEASE +
            ")",
        true,
    )
    val installed = appVer
    addNavRow(
        g6,
        R.drawable.ic_restore,
        getString(R.string.update_check),
        getString(R.string.update_network_hint),
        null,
        0,
        0,
        true,
        Runnable { checkUpdate(installed) },
    )
    addNavRow(
        g6,
        R.drawable.ic_download,
        getString(R.string.release_page),
        "GitHub Releases",
        null,
        0,
        0,
        true,
        Runnable { openProject("releases") },
    )
    addNavRow(
        g6,
        R.drawable.ic_code,
        getString(R.string.issue_page),
        "GitHub Issues",
        null,
        0,
        0,
        true,
        Runnable { openProject("issues") },
    )
    addInfoRow(
        g6,
        R.drawable.ic_code,
        getString(R.string.set_about_license),
        getString(R.string.set_about_license_sub),
        false,
    )
}
