package net.stellafield.lumintap

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.nfc.NfcAdapter
import android.nfc.cardemulation.CardEmulation
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import java.util.Collections

class DiyToolboxActivity : CardEditorActivity() {
    private var nfc: NfcAdapter? = null
    private var ce: CardEmulation? = null
    private var service: ComponentName? = null
    private var linkedCard: AccessIdentity? = null
    private var source: AccessIdentity? = null
    private lateinit var atqaIn: EditText
    private lateinit var sakIn: EditText
    private var identityUnlocked: Boolean = false
    private val toolbox
        get() = source == null && !intent.getBooleanExtra("new_card", false)

    private var profileEdited: Boolean = false
    private lateinit var sharedKeyIn: EditText
    private lateinit var readerKeyIn: EditText
    private lateinit var walletUidIn: EditText
    private lateinit var sectorKeys: Array<String>
    private lateinit var payloads: Array<String>
    private var selectedSector: Int = 0
    private lateinit var sectorSummary: TextView
    private lateinit var cipherTv: TextView
    private lateinit var traceTv: TextView
    private lateinit var hceStatusTv: TextView
    private lateinit var hceBtnBox: LinearLayout
    private lateinit var sharedKeyRow: LinearLayout
    private lateinit var preset: Spinner
    private lateinit var keyModeSpinner: Spinner

    protected override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val editId: String? =
            (if (getIntent() == null) null else getIntent().getStringExtra(EXTRA_CARD_ID))
        if (editId != null && !editId.isEmpty()) {
            linkedCard = store.findById(editId)
            if (linkedCard == null) {
                finish()
                return
            }
            source = linkedCard
        } else if (getIntent().hasExtra("scan_uid")) {
            val scan: Intent = getIntent()
            source =
                AccessIdentity(
                    "scan",
                    scan.getStringExtra("scan_name"),
                    scan.getByteArrayExtra("scan_uid"),
                    scan.getByteArrayExtra("scan_atqa"),
                    scan.getIntExtra("scan_sak", 0),
                    scan.getStringExtra("scan_note"),
                    System.currentTimeMillis(),
                    scan.getIntExtra("scan_style", 0),
                    0,
                    0,
                )
            for (existing in store.list()) {
                if (existing.sameHardware(source)) {
                    source = existing
                    linkedCard = existing
                    break
                }
            }
        }
        val linkedProfile = linkedCard?.let { store.getDiyToolboxProfile(it.id) }
        val config: CardStore.DiyToolboxProfile =
            (if (linkedProfile != null) linkedProfile
            else
                (if (toolbox) store.getDiyToolboxConfig()
                else CardStore.DiyToolboxProfile(false, 1, null, null, null)))
        nfc = NfcAdapter.getDefaultAdapter(this)
        if (nfc != null) {
            ce = CardEmulation.getInstance(nfc)
            service = ComponentName(this, Card::class.java)
        }
        val page = LinearLayout(this)
        page.orientation = LinearLayout.VERTICAL
        page.setBackgroundColor(t.bg)
        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setBackgroundColor(t.bg)
        bar.setPadding(
            Theme.dp(this, 18f),
            Theme.dp(this, 44f),
            Theme.dp(this, 18f),
            Theme.dp(this, 10f),
        )
        page.addView(bar)
        val back =
            Theme.iconCircleButton(
                this,
                R.drawable.ic_back,
                t.surface,
                t.onSurface,
                42,
                "Back",
                this::finish,
            )
        val bkLp = LinearLayout.LayoutParams(Theme.dp(this, 42f), Theme.dp(this, 42f))
        bkLp.rightMargin = Theme.dp(this, 12f)
        bar.addView(back, bkLp)
        bar.addView(
            Theme.text(
                this,
                getString(
                    when {
                        toolbox -> R.string.diy_toolbox_title
                        linkedCard != null -> R.string.card_detail_title
                        source != null -> R.string.editor_save_title
                        else -> R.string.editor_new_title
                    }
                ),
                22f,
                t.onSurface,
                true,
            ),
            LinearLayout.LayoutParams(0, -2, 1f),
        )
        if (!toolbox)
            bar.addView(
                Theme.iconCircleButton(
                    this,
                    R.drawable.ic_check,
                    t.primary,
                    t.onPrimary,
                    42,
                    getString(R.string.btn_save_card),
                    this::saveToWallet,
                )
            )
        val scroll = ScrollView(this)
        scroll.setVerticalScrollBarEnabled(false)
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(
            Theme.dp(this, 18f),
            Theme.dp(this, 6f),
            Theme.dp(this, 18f),
            Theme.dp(this, 40f),
        )
        scroll.addView(root)
        page.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        page.setOnApplyWindowInsetsListener({ v, insets ->
            bar.setPadding(
                Theme.dp(this, 18f),
                insets.getSystemWindowInsetTop() + Theme.dp(this, 10f),
                Theme.dp(this, 18f),
                Theme.dp(this, 10f),
            )
            root.setPadding(
                Theme.dp(this, 18f),
                Theme.dp(this, 6f),
                Theme.dp(this, 18f),
                insets.getSystemWindowInsetBottom() + Theme.dp(this, 36f),
            )
            insets
        })
        sectorKeys = config.sectorKeys.clone()
        payloads = config.payloads.clone()
        selectedSector = config.selectedSector
        if (toolbox) {
            root.addView(
                Theme.pillButton(
                    this,
                    getString(R.string.apdu_hce),
                    R.drawable.ic_code,
                    t.primary,
                    t.onPrimary,
                    872415231,
                    Runnable { startActivity(Intent(this, ApduActivity::class.java)) },
                ),
                mb(10),
            )
            root.addView(
                Theme.pillButton(
                    this,
                    getString(R.string.ndef_title),
                    R.drawable.ic_nfc,
                    t.primaryCont,
                    t.onPrimaryCont,
                    570425344,
                    Runnable { startActivity(Intent(this, NdefActivity::class.java)) },
                ),
                mb(10),
            )
            val physicalReader =
                Theme.pillButton(
                    this,
                    getString(R.string.physical_reader),
                    R.drawable.ic_nfc,
                    t.primaryCont,
                    t.onPrimaryCont,
                    570425344,
                    Runnable { startActivity(Intent(this, ReaderToolboxActivity::class.java)) },
                )
            root.addView(physicalReader, mb(12))
        }
        val initial =
            source
                ?: AccessIdentity(
                    "",
                    if (toolbox) "DIY Toolbox Card" else "",
                    byteArrayOf(4, 84, 65, 80),
                    byteArrayOf(4, 0),
                    40,
                    "",
                    System.currentTimeMillis(),
                    6,
                    6,
                    2,
                )
        val editor = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        buildEditor(editor, initial, linkedCard != null)
        if (!toolbox) root.addView(editor)
        val tools = LinearLayout(this)
        tools.orientation = LinearLayout.VERTICAL
        tools.visibility = View.GONE
        root.addView(
            Theme.pillButton(
                this,
                getString(R.string.dump_tools),
                R.drawable.ic_chevron,
                t.surfaceHigh,
                t.onSurface,
                570425344,
                Runnable {
                    val expand = tools.getVisibility() != View.VISIBLE
                    tools.setVisibility((if (expand) View.VISIBLE else View.GONE))
                    if (expand && traceTv.length() == 0) runTrace(readerKeyIn.getText().toString())
                },
            ),
            mb(10),
        )
        root.addView(tools, mb(12))
        tools.addView(
            Theme.text(this, getString(R.string.dump_note), 13f, t.onSurfaceVar, false),
            mb(12),
        )
        tools.addView(
            Theme.pillButton(
                this,
                getString(R.string.dump_import),
                R.drawable.ic_download,
                t.surfaceHigh,
                t.onSurface,
                570425344,
                Runnable {
                    Theme.dialog(this)
                        .setItems(
                            arrayOf("Binary \u00b7 1 KiB", "Hex \u00b7 TXT / MCT"),
                            { d, which ->
                                startActivityForResult(
                                    Intent(Intent.ACTION_OPEN_DOCUMENT)
                                        .addCategory(Intent.CATEGORY_OPENABLE)
                                        .setType("*/*"),
                                    (if (which == 0) 71 else 72),
                                )
                            },
                        )
                        .show()
                },
            ),
            mb(16),
        )
        val cfgCard = groupCard()
        cfgCard.setPadding(
            Theme.dp(this, 18f),
            Theme.dp(this, 16f),
            Theme.dp(this, 18f),
            Theme.dp(this, 16f),
        )
        tools.addView(cfgCard, mb(12))
        cfgCard.addView(fieldLabel(getString(R.string.diy_toolbox_key_mode)))
        keyModeSpinner =
            Theme.dropdown(this, getResources().getStringArray(R.array.diy_toolbox_key_modes))
        keyModeSpinner.setSelection((if (config.perSectorKeys) 1 else 0))
        cfgCard.addView(keyModeSpinner, mb(12))
        sharedKeyRow = LinearLayout(this)
        sharedKeyRow.orientation = LinearLayout.VERTICAL
        sharedKeyRow.addView(fieldLabel(getString(R.string.diy_toolbox_shared_key)))
        sharedKeyIn = inputField(config.sharedKey, false)
        addKey(sharedKeyRow, sharedKeyIn, 12)
        cfgCard.addView(sharedKeyRow)
        sectorSummary = Theme.text(this, "", 14f, t.onSurface, true)
        cfgCard.addView(sectorSummary, mb(10))
        cfgCard.addView(
            Theme.pillButton(
                this,
                getString(R.string.sector_editor),
                R.drawable.ic_code,
                t.primaryCont,
                t.onPrimaryCont,
                570425344,
                Runnable { editBlocks(null) },
            ),
            mb(16),
        )
        cfgCard.addView(
            Theme.pillButton(
                this,
                getString(R.string.dump_export),
                R.drawable.ic_download,
                t.surfaceHigh,
                t.onSurface,
                570425344,
                this::chooseExport,
            ),
            mb(14),
        )
        cfgCard.addView(fieldLabel(getString(R.string.diy_toolbox_ciphertext)))
        cipherTv = Theme.text(this, "\u2014", 12f, t.primary, true)
        cipherTv.setTypeface(Theme.mono())
        cipherTv.setBackground(Theme.rounded(this, t.surface, 12f))
        cipherTv.setPadding(
            Theme.dp(this, 12f),
            Theme.dp(this, 10f),
            Theme.dp(this, 12f),
            Theme.dp(this, 10f),
        )
        cfgCard.addView(cipherTv, mb(14))
        hceStatusTv =
            Theme.text(
                this,
                getString(R.string.diy_toolbox_aid_label, Card.DIY_TOOLBOX_AID),
                11.5F,
                t.onSurfaceVar,
                false,
            )
        hceStatusTv.setTypeface(Theme.mono())
        cfgCard.addView(hceStatusTv, mb(8))
        hceBtnBox = LinearLayout(this)
        hceBtnBox.orientation = LinearLayout.HORIZONTAL
        cfgCard.addView(hceBtnBox)
        if (toolbox) root.addView(editor)
        val walletCard = groupCard()
        walletCard.setPadding(
            Theme.dp(this, 18f),
            Theme.dp(this, 16f),
            Theme.dp(this, 18f),
            Theme.dp(this, 16f),
        )
        root.addView(walletCard)
        walletCard.addView(fieldLabel(getString(R.string.diy_toolbox_wallet_uid)))
        walletUidIn = inputField(source?.uidFormatted() ?: "04 54 41 50", true)
        walletCard.addView(walletUidIn, mb(12))
        walletCard.addView(fieldLabel(getString(R.string.diy_toolbox_wallet_proto)))
        setupIdentity(walletCard)
        val watch =
            object : TextWatcher {
                override fun beforeTextChanged(
                    s: CharSequence,
                    start: Int,
                    count: Int,
                    after: Int,
                ) {}

                override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) {}

                override fun afterTextChanged(s: Editable) {
                    if (!identityUnlocked) return
                    val uid =
                        runCatching { AccessIdentity.parseHexFallback(walletUidIn.text.toString()) }
                            .getOrNull() ?: return
                    val atqa =
                        runCatching { AccessIdentity.parseHexFallback(atqaIn.text.toString()) }
                            .getOrNull() ?: return
                    val sak = sakIn.text.toString().toIntOrNull(16) ?: return
                    if (uid.size in setOf(4, 7, 10) && atqa.size == 2 && sak in 0..255)
                        updateDraft(
                            card.name,
                            uid,
                            atqa,
                            sak,
                            card.note,
                            card.styleId,
                            card.iconId,
                            card.patternId,
                        )
                }
            }
        listOf(walletUidIn, atqaIn, sakIn).forEach { it.addTextChangedListener(watch) }
        val addWalletBtn =
            Theme.pillButton(
                this,
                getString(
                    (if (linkedCard != null) R.string.diy_toolbox_btn_update_wallet
                    else R.string.diy_toolbox_btn_add_wallet)
                ),
                R.drawable.ic_wallet,
                t.primary,
                t.onPrimary,
                872415231,
                this::saveToWallet,
            )
        walletCard.addView(
            addWalletBtn,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )
        val simCard = groupCard()
        simCard.setPadding(
            Theme.dp(this, 18f),
            Theme.dp(this, 16f),
            Theme.dp(this, 18f),
            Theme.dp(this, 16f),
        )
        tools.addView(simCard)
        simCard.addView(fieldLabel(getString(R.string.diy_toolbox_reader_key)))
        readerKeyIn = inputField(store.getDiyToolboxReaderKey(), false)
        addKey(simCard, readerKeyIn, 12)
        val btnRow = LinearLayout(this)
        btnRow.orientation = LinearLayout.HORIZONTAL
        val tapBtn =
            Theme.pillButton(
                this,
                getString(R.string.diy_toolbox_btn_tap),
                R.drawable.ic_nfc,
                t.primary,
                t.onPrimary,
                872415231,
                Runnable { runTrace(readerKeyIn.getText().toString()) },
            )
        val tLp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.15F)
        tLp.rightMargin = Theme.dp(this, 8f)
        btnRow.addView(tapBtn, tLp)
        val badBtn =
            Theme.pillButton(
                this,
                getString(R.string.diy_toolbox_btn_wrong_key),
                R.drawable.ic_lock,
                t.surfaceHigh,
                t.onSurface,
                Theme.withAlpha(t.error, 34),
                Runnable {
                    val wrong =
                        currentConfiguration().effectiveSectorKeys()[parsedSector()] + "-wrong"
                    readerKeyIn.setText(wrong)
                    runTrace(wrong)
                },
            )
        btnRow.addView(
            badBtn,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        simCard.addView(btnRow, mb(14))
        simCard.addView(fieldLabel(getString(R.string.diy_toolbox_trace_title)))
        traceTv = Theme.text(this, "", 11.5F, t.onSurface, false)
        traceTv.setTypeface(Theme.mono())
        traceTv.setBackground(Theme.rounded(this, (if (t.dark) -16118002 else -15525094), 14f))
        traceTv.setTextColor(-6425885)
        traceTv.setPadding(
            Theme.dp(this, 14f),
            Theme.dp(this, 12f),
            Theme.dp(this, 14f),
            Theme.dp(this, 12f),
        )
        traceTv.setLineSpacing(Theme.dp(this, 3f).toFloat(), 1f)
        simCard.addView(traceTv)
        val watcher =
            object : TextWatcher {
                override fun beforeTextChanged(
                    s: CharSequence,
                    start: Int,
                    count: Int,
                    after: Int,
                ) {}

                override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) {}

                override fun afterTextChanged(s: Editable) {
                    profileEdited = true
                    syncToRust()
                }
            }
        sharedKeyIn.addTextChangedListener(watcher)
        setContentView(page)
        updateKeyModeViews()
        keyModeSpinner.setOnItemSelectedListener(
            object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onItemSelected(
                    parent: android.widget.AdapterView<*>,
                    view: View,
                    position: Int,
                    id: Long,
                ) {
                    updateKeyModeViews()
                    syncToRust()
                }

                override fun onNothingSelected(parent: android.widget.AdapterView<*>) {}
            }
        )
        syncToRust()
        renderHceButton()
    }

    private fun parsedSector(): Int {
        return selectedSector
    }

    private fun updateKeyModeViews() {
        sharedKeyRow.setVisibility(
            (if (keyModeSpinner.getSelectedItemPosition() == 1) View.GONE else View.VISIBLE)
        )
    }

    private fun currentConfiguration(): CardStore.DiyToolboxProfile {
        return CardStore.DiyToolboxProfile(
            keyModeSpinner.getSelectedItemPosition() == 1,
            selectedSector,
            sharedKeyIn.getText().toString(),
            sectorKeys,
            payloads,
        )
    }

    private fun syncToRust() {
        sectorSummary.setText(
            getString(R.string.diy_toolbox_sector_title, selectedSector) +
                "  \u00b7  " +
                ((if (ToolboxFiles.binary(payloads[selectedSector])) "64 B"
                else
                    payloads[selectedSector]
                        .toByteArray(java.nio.charset.StandardCharsets.UTF_8)
                        .size
                        .toString() + " B"))
        )
        val config = currentConfiguration()
        if (toolbox) store.setDiyToolboxConfig(config)
        if (NativeCore.isLoaded()) {
            val ct =
                NativeCore.diyPreviewHex(
                    config.effectiveSectorKeys()[selectedSector],
                    config.payloads[selectedSector],
                    selectedSector,
                )
            cipherTv.setText((if (ct.isEmpty()) "\u2014" else spacedHex(ct)))
        } else {
            cipherTv.setText("Rust native core required")
        }
    }

    private fun runTrace(rKey: String) {
        syncToRust()
        if (toolbox) store.setDiyToolboxReaderKey(rKey)
        if (!NativeCore.isLoaded()) {
            traceTv.setText("liblumintap_core.so not loaded.")
            return
        }
        val config = currentConfiguration()
        val trace =
            NativeCore.diyToolboxVirtualTap(
                config.effectiveSectorKeys(),
                config.payloads,
                rKey,
                config.selectedSector,
                System.currentTimeMillis(),
            )
        traceTv.setText(trace)
    }

    private fun renderHceButton() {
        hceBtnBox.removeAllViews()
        val on = Card.diyToolboxActive
        val btn =
            Theme.pillButton(
                this,
                getString(
                    (if (on) R.string.diy_toolbox_btn_hce_stop
                    else R.string.diy_toolbox_btn_hce_start)
                ),
                (if (on) R.drawable.ic_stop else R.drawable.ic_lock),
                (if (on) t.errorCont else t.primaryCont),
                (if (on) t.onErrorCont else t.onPrimaryCont),
                637534208,
                Runnable {
                    if (Card.diyToolboxActive) stopDiyToolboxHce() else startDiyToolboxHce()
                },
            )
        hceBtnBox.addView(
            btn,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )
    }

    private fun startDiyToolboxHce() {
        if (nfc?.isEnabled != true || ce == null || service == null) {
            Toast.makeText(this, getString(R.string.hero_nfc_off_sub), Toast.LENGTH_SHORT).show()
            return
        }
        val config = currentConfiguration()
        if (!NativeCore.configureDiyToolbox(config.effectiveSectorKeys(), config.payloads)) {
            Toast.makeText(this, R.string.toast_type4_fail, Toast.LENGTH_SHORT).show()
            return
        }
        val ok =
            ce?.registerAidsForService(
                service,
                "other",
                Collections.singletonList(Card.DIY_TOOLBOX_AID),
            ) == true
        if (ok) {
            Card.diyToolboxActive = true
            StopReceiver.sendRefresh(this)
            Toast.makeText(this, getString(R.string.diy_toolbox_hce_started), Toast.LENGTH_SHORT)
                .show()
        } else {
            Toast.makeText(this, getString(R.string.toast_type4_fail), Toast.LENGTH_SHORT).show()
        }
        renderHceButton()
    }

    private fun stopDiyToolboxHce() {
        Card.diyToolboxActive = false
        if (ce != null && service != null) {
            try {
                ce?.removeAidsForService(service, "other")
            } catch (ignored: Throwable) {}
        }
        StopReceiver.sendRefresh(this)
        Toast.makeText(this, getString(R.string.diy_toolbox_hce_stopped), Toast.LENGTH_SHORT).show()
        renderHceButton()
    }

    private fun addKey(parent: LinearLayout, field: EditText, margin: Int) {
        val row = LinearLayout(this)
        row.addView(field, LinearLayout.LayoutParams(0, -2, 1f))
        val menu =
            Theme.pillButton(
                this,
                getString(R.string.key_template),
                0,
                t.primaryCont,
                t.onPrimaryCont,
                570425344,
                Runnable {
                    val keys =
                        arrayOf(
                            "FFFFFFFFFFFF",
                            "000000000000",
                            "A0A1A2A3A4A5",
                            "B0B1B2B3B4B5",
                            "FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFF",
                            "00000000000000000000000000000000",
                        )
                    Theme.dialog(this)
                        .setTitle(R.string.key_template)
                        .setItems(keys, { d, i -> field.setText(keys[i]) })
                        .show()
                },
            )
        val lp = LinearLayout.LayoutParams(-2, -2)
        lp.leftMargin = Theme.dp(this, 8f)
        row.addView(menu, lp)
        parent.addView(row, mb(margin))
    }

    private var pendingDump: ByteArray? = null

    private fun chooseExport() {
        for (i in 0 until payloads.size) {
            try {
                ToolboxFiles.sector(payloads[i])
            } catch (tooLong: IllegalArgumentException) {
                Toast.makeText(this, getString(R.string.dump_long, i), Toast.LENGTH_LONG).show()
                return
            }
        }
        Theme.dialog(this)
            .setTitle(R.string.dump_export)
            .setItems(
                arrayOf("Binary \u00b7 .bin", "Hex \u00b7 .txt", "MCT \u00b7 .mct"),
                { d, format ->
                    pendingDump = ToolboxFiles.export(payloads, format)
                    val ext = arrayOf(".bin", ".txt", ".mct")[format]
                    startActivityForResult(
                        Intent(Intent.ACTION_CREATE_DOCUMENT)
                            .addCategory(Intent.CATEGORY_OPENABLE)
                            .setType(
                                (if (format == 0) "application/octet-stream" else "text/plain")
                            )
                            .putExtra(Intent.EXTRA_TITLE, "Classic-1K" + ext),
                        73,
                    )
                },
            )
            .show()
    }

    protected override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        super.onActivityResult(request, result, data)
        if (request == 73) {
            val snapshot: ByteArray? = pendingDump
            pendingDump = null
            if (result != RESULT_OK || data == null || data.getData() == null) return
            Thread(
                    Runnable {
                        try {
                            if (snapshot == null) throw java.io.IOException()
                            getContentResolver()
                                .openOutputStream(requireNotNull(data.data), "wt")
                                .use { out ->
                                    if (out == null) throw java.io.IOException()
                                    out.write(snapshot)
                                }
                            runOnUiThread(
                                Runnable {
                                    Toast.makeText(this, R.string.dump_done, Toast.LENGTH_SHORT)
                                        .show()
                                }
                            )
                        } catch (e: Exception) {
                            runOnUiThread(
                                Runnable {
                                    Toast.makeText(this, R.string.dump_failed, Toast.LENGTH_LONG)
                                        .show()
                                }
                            )
                        }
                    },
                    "ExportDump",
                )
                .start()
            return
        }
        if (
            (request != 71 && request != 72) ||
                result != RESULT_OK ||
                data == null ||
                data.getData() == null
        )
            return
        Thread(
                Runnable {
                    try {
                        getContentResolver().openInputStream(requireNotNull(data.data)).use { `in`
                            ->
                            val bytes = ToolboxFiles.read(requireNotNull(`in`), request == 71)
                            runOnUiThread(
                                Runnable {
                                    if (!isFinishing() && !isDestroyed())
                                        editBlocks(ToolboxProtocols.hex(bytes))
                                }
                            )
                        }
                    } catch (e: Exception) {
                        runOnUiThread(
                            Runnable {
                                Toast.makeText(this, R.string.dump_error, Toast.LENGTH_LONG).show()
                            }
                        )
                    }
                }
            )
            .start()
    }

    private fun editBlocks(dump: String?) {
        SectorEditor(dump).open()
    }

    private inner class SectorEditor {
        val values: Array<String> = payloads.clone()
        val keys: Array<String> = sectorKeys.clone()
        val blocks = Array(4) { inputField("", true) }
        val text: EditText = inputField("", false)
        val key: EditText = inputField("", true)
        val hex: LinearLayout = LinearLayout(this@DiyToolboxActivity)
        val modes: LinearLayout = LinearLayout(this@DiyToolboxActivity)
        val hint: TextView = fieldLabel(getString(R.string.text_hint))
        val importing: Boolean
        var sector: Int = selectedSector
        var binary: Boolean = false
        lateinit var picker: Spinner
        lateinit var lastText: String

        constructor(dump: String?) {
            importing = dump != null
            if (importing) {
                sector = 0
                for (i in 0 until 16) values[i] =
                    ToolboxFiles.PREFIX + dump.substring(i * 128, i * 128 + 128)
            }
        }

        fun open() {
            val ctx = this@DiyToolboxActivity
            val scroll = ScrollView(ctx)
            val body = LinearLayout(ctx)
            body.orientation = LinearLayout.VERTICAL
            val pad = Theme.dp(ctx, 18f)
            body.setPadding(pad, pad, pad, pad)
            scroll.addView(body)
            if (importing) body.addView(fieldLabel(getString(R.string.import_preview)), mb(8))
            val names = Array(16) { "" }
            for (i in 0 until 16) names[i] = getString(R.string.diy_toolbox_sector_title, i)
            picker = Theme.dropdown(ctx, names)
            picker.setSelection(sector)
            body.addView(picker, mb(12))
            body.addView(modes, mb(12))
            if (keyModeSpinner.getSelectedItemPosition() == 1) {
                body.addView(fieldLabel(getString(R.string.diy_toolbox_sector_key)))
                addKey(body, key, 12)
            }
            text.setSingleLine(false)
            text.setMinLines(3)
            text.gravity = Gravity.TOP
            body.addView(text, mb(8))
            body.addView(hint)
            hex.orientation = LinearLayout.VERTICAL
            body.addView(hex)
            for (j in 0 until 4) {
                val f = blocks[j]
                f.setTextSize(13f)
                f.setSingleLine(false)
                f.setInputType(
                    ((InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) or
                        InputType.TYPE_TEXT_FLAG_MULTI_LINE)
                )
                hex.addView(
                    Theme.text(
                        ctx,
                        "B" + j + ((if (j == 3) " \u00b7 Key A / ACL / Key B" else "")),
                        12f,
                        t.onSurfaceVar,
                        true,
                    )
                )
                hex.addView(f, mb(10))
                if (j == 3) {
                    f.setBackground(Theme.rounded(ctx, t.tertiaryCont, 12f))
                    f.setTextColor(t.onTertiaryCont)
                    hex.addView(
                        Theme.pillButton(
                            ctx,
                            getString(R.string.key_template),
                            0,
                            t.tertiaryCont,
                            t.onTertiaryCont,
                            570425344,
                            Runnable { trailerMenu(f) },
                        )
                    )
                }
            }
            render(ToolboxFiles.binary(values[sector]))
            picker.setOnItemSelectedListener(
                object : android.widget.AdapterView.OnItemSelectedListener {
                    override fun onNothingSelected(parent: android.widget.AdapterView<*>) {}

                    override fun onItemSelected(
                        parent: android.widget.AdapterView<*>,
                        v: View,
                        i: Int,
                        id: Long,
                    ) {
                        if (i == sector) return
                        if (!capture()) {
                            picker.setSelection(sector)
                            return
                        }
                        sector = i
                        render(
                            binary &&
                                (ToolboxFiles.binary(values[i]) ||
                                    values[i]
                                        .toByteArray(java.nio.charset.StandardCharsets.UTF_8)
                                        .size <= 48)
                        )
                        scroll.scrollTo(0, 0)
                    }
                }
            )
            val dialog =
                Theme.dialog(ctx)
                    .setTitle(R.string.sector_editor)
                    .setView(scroll)
                    .setNegativeButton(R.string.btn_cancel, null)
                    .setPositiveButton(R.string.btn_save, null)
                    .show()
            dialog
                .getButton(-1)
                .setOnClickListener(
                    handle@{ v ->
                        if (!capture()) return@handle
                        payloads = values
                        sectorKeys = keys
                        selectedSector = sector
                        profileEdited = true
                        runTrace(readerKeyIn.getText().toString())
                        dialog.dismiss()
                    }
                )
        }

        fun capture(): Boolean {
            keys[sector] = key.getText().toString()
            if (binary) {
                val data = StringBuilder()
                for (f in blocks) {
                    val block = f.getText().toString()
                    if (!block.matches(Regex("[0-9A-Fa-f]{32}"))) {
                        f.requestFocus()
                        f.setError(getString(R.string.block_error))
                        return false
                    }
                    data.append(block)
                }
                if (!data.toString().equals(ToolboxFiles.sector(values[sector]), ignoreCase = true))
                    values[sector] = ToolboxFiles.PREFIX + data
            } else {
                val edited = text.getText().toString()
                try {
                    if (!(edited == lastText))
                        values[sector] = ToolboxFiles.fromText(values[sector], edited)
                } catch (e: IllegalArgumentException) {
                    text.setError(getString(R.string.sector_overflow))
                    return false
                }
            }
            return true
        }

        fun render(asHex: Boolean) {
            val ctx = this@DiyToolboxActivity
            val value = values[sector]
            if (asHex) {
                var data: String
                try {
                    data = ToolboxFiles.sector(value)
                } catch (e: IllegalArgumentException) {
                    text.setError(getString(R.string.sector_overflow))
                    return
                }
                for (j in 0 until 4) {
                    blocks[j].setError(null)
                    blocks[j].setText(data.substring(j * 32, j * 32 + 32))
                }
                (hex.getChildAt(0) as TextView).setText(
                    (if (sector == 0) "B0 " + getString(R.string.block_zero) else "B0")
                )
                blocks[0].setBackground(
                    Theme.rounded(ctx, (if (sector == 0) t.warnCont else t.surface), 12f)
                )
                blocks[0].setTextColor((if (sector == 0) t.onWarnCont else t.onSurface))
            } else {
                lastText = ToolboxFiles.display(value)
                text.setError(null)
                text.setText(lastText)
            }
            key.setText(keys[sector])
            binary = asHex
            hex.setVisibility((if (binary) View.VISIBLE else View.GONE))
            text.setVisibility((if (binary) View.GONE else View.VISIBLE))
            hint.setVisibility(
                (if (!binary && ToolboxFiles.binary(value)) View.VISIBLE else View.GONE)
            )
            modes.removeAllViews()
            modes.setBackground(Theme.rounded(ctx, t.surface, 24f))
            for (useHex in booleanArrayOf(false, true)) {
                val active = useHex == binary
                val tab =
                    Theme.pillButton(
                        ctx,
                        (if (useHex) "Hex" else "Text"),
                        0,
                        (if (active) t.primaryCont else 0),
                        (if (active) t.onPrimaryCont else t.onSurfaceVar),
                        570425344,
                        Runnable { if (binary != useHex && capture()) render(useHex) },
                    )
                tab.setSelected(active)
                modes.addView(tab, LinearLayout.LayoutParams(0, -2, 1f))
            }
        }

        fun trailerMenu(f: EditText) {
            val ctx = this@DiyToolboxActivity
            val templates = arrayOf("FFFFFFFFFFFF", "000000000000", "A0A1A2A3A4A5", "B0B1B2B3B4B5")
            Theme.dialog(ctx)
                .setItems(
                    arrayOf("Key A", "Key B", "Key A + B"),
                    { d, side ->
                        Theme.dialog(ctx)
                            .setItems(
                                templates,
                                choose@{ dialog, k ->
                                    val value = f.getText().toString()
                                    if (!value.matches(Regex("[0-9A-Fa-f]{32}"))) {
                                        f.setError(getString(R.string.block_error))
                                        return@choose
                                    }
                                    f.setText(
                                        ((if (side == 1) value.substring(0, 12)
                                        else templates[k])) +
                                            value.substring(12, 20) +
                                            ((if (side == 0) value.substring(20) else templates[k]))
                                    )
                                },
                            )
                            .show()
                    },
                )
                .show()
        }
    }

    private fun setupIdentity(group: LinearLayout) {
        val labels = java.util.Arrays.copyOf(PROTO_LABELS, PROTO_LABELS.size + 1)
        val custom = PROTO_LABELS.size
        labels[custom] = getString(R.string.identity_custom)
        atqaIn = inputField(source?.atqaHex() ?: PROTO_ATQA[0], true)
        sakIn = inputField(source?.sakHex() ?: "28", true)
        preset = Theme.dropdown(this, labels)
        preset.setSelection((if (source == null) 0 else custom))
        group.addView(preset, mb(12))
        group.addView(fieldLabel(getString(R.string.editor_atqa)))
        group.addView(atqaIn, mb(12))
        group.addView(fieldLabel(getString(R.string.editor_sak)))
        group.addView(sakIn, mb(12))
        setIdentityEditable(source == null)
        preset.setOnItemSelectedListener(
            object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: android.widget.AdapterView<*>) {}

                override fun onItemSelected(
                    parent: android.widget.AdapterView<*>,
                    view: View,
                    i: Int,
                    id: Long,
                ) {
                    if (!identityUnlocked || i == custom) return
                    atqaIn.setText(PROTO_ATQA[i])
                    sakIn.setText(String.format(java.util.Locale.ROOT, "%02X", PROTO_SAK[i]))
                }
            }
        )
        val manual =
            object : TextWatcher {
                override fun beforeTextChanged(
                    s: CharSequence,
                    start: Int,
                    count: Int,
                    after: Int,
                ) {}

                override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) {}

                override fun afterTextChanged(s: Editable) {
                    if (atqaIn.hasFocus() || sakIn.hasFocus()) preset.setSelection(custom)
                }
            }
        atqaIn.addTextChangedListener(manual)
        sakIn.addTextChangedListener(manual)
        if (source == null) return
        val locked =
            Theme.text(this, getString(R.string.identity_locked), 12f, t.onSurfaceVar, false)
        group.addView(locked, mb(8))
        val unlock =
            Theme.pillButton(
                this,
                getString(R.string.identity_edit),
                R.drawable.ic_edit,
                t.surfaceHigh,
                t.onSurface,
                570425344,
                null,
            )
        unlock.setOnClickListener({ v ->
            Theme.dialog(this)
                .setTitle(R.string.identity_edit)
                .setMessage(R.string.identity_warning)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(
                    R.string.identity_unlock,
                    { d, w ->
                        setIdentityEditable(true)
                        locked.visibility = View.GONE
                        unlock.visibility = View.GONE
                        walletUidIn.requestFocus()
                    },
                )
                .show()
        })
        group.addView(unlock, mb(12))
    }

    private fun setIdentityEditable(editable: Boolean) {
        identityUnlocked = editable
        walletUidIn.setEnabled(editable)
        atqaIn.setEnabled(editable)
        sakIn.setEnabled(editable)
        preset.setEnabled(editable)
    }

    private fun saveToWallet() {
        var name = nameIn.text.toString().trim()
        if (name.isEmpty()) name = source?.name ?: card.name
        val uidStr =
            (if (identityUnlocked) walletUidIn.text.toString().trim() else card.uidFormatted())
        val atqaStr = (if (identityUnlocked) atqaIn.text.toString().trim() else card.atqaHex())
        val sakHex = (if (identityUnlocked) sakIn.text.toString().trim() else card.sakHex())
        if (!sakHex.matches(Regex("[0-9a-fA-F]{2}"))) {
            sakIn.setError(getString(R.string.editor_sak))
            return
        }
        val sak = Integer.parseInt(sakHex, 16)
        if (!uidStr.matches(Regex("[0-9a-fA-F :]+"))) {
            walletUidIn.setError(getString(R.string.diy_toolbox_wallet_uid))
            return
        }
        if (!atqaStr.matches(Regex("[0-9a-fA-F]{4}"))) {
            atqaIn.setError(getString(R.string.editor_atqa))
            return
        }
        val err = NativeCore.safeValidate(uidStr, atqaStr, sak)
        if (!err.isEmpty()) {
            Toast.makeText(this, err, Toast.LENGTH_SHORT).show()
            return
        }
        val uid = AccessIdentity.parseHexFallback(uidStr)
        if (NativeCore.safeIsRandomRidPrefix(uid)) {
            Toast.makeText(this, getString(R.string.hint_random_rid_08), Toast.LENGTH_LONG).show()
        }
        val atqa = AccessIdentity.parseHexFallback(atqaStr)
        val config = currentConfiguration()
        val note = noteIn.text.toString().trim()
        for (other in store.list()) {
            if (other.id == linkedCard?.id) continue
            if (
                other.sak == sak &&
                    java.util.Arrays.equals(uid, other.uid) &&
                    java.util.Arrays.equals(atqa, other.atqa)
            ) {
                Toast.makeText(this, R.string.identity_duplicate, Toast.LENGTH_LONG).show()
                return
            }
        }
        val original = linkedCard
        val wasUpdate = original != null
        val saved =
            if (original != null) {
                store.update(
                    AccessIdentity(
                        original.id,
                        name,
                        uid,
                        atqa,
                        sak,
                        note,
                        original.createdAt,
                        card.styleId,
                        card.iconId,
                        card.patternId,
                    )
                )
            } else {
                store.save(name, uid, atqa, sak, note, card.styleId, card.iconId, card.patternId)
            }
        if (
            toolbox || profileEdited || config.perSectorKeys || store.hasDiyToolboxProfile(saved.id)
        )
            store.setDiyToolboxProfile(saved.id, config)
        onCardSaved(saved)
        syncToRust()
        StopReceiver.sendRefresh(this)
        Toast.makeText(
                this,
                getString(
                    (if (wasUpdate) R.string.diy_toolbox_wallet_updated
                    else R.string.diy_toolbox_wallet_added),
                    saved.name,
                ),
                Toast.LENGTH_SHORT,
            )
            .show()
        linkedCard = saved
        if (!toolbox) {
            setResult(RESULT_OK)
            finish()
        }
    }

    private fun inputField(value: String, mono: Boolean): EditText {
        val et = EditText(this)
        et.setText(value)
        et.setTextColor(t.onSurface)
        et.setTextSize(14.5F)
        et.setTypeface((if (mono) Theme.mono() else Theme.font(false)))
        et.setBackground(Theme.roundedStroke(this, t.surface, t.outlineVar, 1f, 14f))
        et.setPadding(
            Theme.dp(this, 14f),
            Theme.dp(this, 10f),
            Theme.dp(this, 14f),
            Theme.dp(this, 10f),
        )
        et.setSingleLine(true)
        return et
    }

    companion object {
        const val EXTRA_CARD_ID: String = "card_id"

        fun fromScan(context: Activity, card: AccessIdentity): Intent {
            return Intent(context, DiyToolboxActivity::class.java)
                .putExtra("scan_uid", card.uid)
                .putExtra("scan_atqa", card.atqa)
                .putExtra("scan_sak", card.sak)
                .putExtra("scan_note", card.note)
                .putExtra("scan_style", card.styleId)
                .putExtra("scan_name", card.name)
        }

        private val PROTO_LABELS: Array<String> =
            arrayOf(
                "Classic 1K + ISO-DEP (0400/28)",
                "DESFire / ISO-DEP (0344/20)",
                "CPU Dual (0004/28)",
                "Legacy NFC-A (0400/08)",
            )
        private val PROTO_ATQA: Array<String> = arrayOf("0400", "0344", "0004", "0400")
        private val PROTO_SAK: IntArray = intArrayOf(40, 32, 40, 8)

        private fun spacedHex(hex: String): String {
            val sb = StringBuilder()
            for (i in 0 until hex.length step 2) {
                if (i > 0) sb.append(' ')
                sb.append(hex, i, Math.min(i + 2, hex.length))
            }
            return sb.toString()
        }
    }
}
