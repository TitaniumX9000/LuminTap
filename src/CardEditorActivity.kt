package net.stellafield.lumintap

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Color
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

abstract class CardEditorActivity : Activity() {
    protected lateinit var t: Theme
    protected lateinit var store: CardStore
    private lateinit var backend: AccessBackend
    protected lateinit var card: AccessIdentity
    private val nfcExec: ExecutorService = Executors.newSingleThreadExecutor()
    @Volatile private var nfcBusy: Boolean = false
    private lateinit var previewBox: FrameLayout
    private lateinit var actionBox: LinearLayout
    private lateinit var paramsText: TextView
    protected lateinit var nameIn: EditText
    protected lateinit var noteIn: EditText

    protected override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        t = Theme.of(this)
        Theme.applyEdgeToEdge(this, t)
        store = CardStore(this)
        backend = AccessBackend(this)
    }

    protected fun buildEditor(root: LinearLayout, initial: AccessIdentity, saved: Boolean) {
        card = initial
        previewBox = FrameLayout(this)
        val pvLp =
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        pvLp.bottomMargin = Theme.dp(this, 14f)
        root.addView(previewBox, pvLp)
        actionBox = LinearLayout(this)
        actionBox.orientation = LinearLayout.HORIZONTAL
        val abLp =
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        abLp.bottomMargin = Theme.dp(this, 18f)
        if (saved) root.addView(actionBox, abLp)
        root.addView(sectionHeader(getString(R.string.detail_customize)))
        val customCard = groupCard()
        customCard.setPadding(
            Theme.dp(this, 18f),
            Theme.dp(this, 16f),
            Theme.dp(this, 18f),
            Theme.dp(this, 18f),
        )
        root.addView(customCard)
        customCard.addView(fieldLabel(getString(R.string.detail_name)))
        nameIn = textField(getString(R.string.editor_name_hint), card.name)
        customCard.addView(nameIn, mb(14))
        customCard.addView(fieldLabel(getString(R.string.detail_theme)))
        val colorScroll = HorizontalScrollView(this)
        colorScroll.setHorizontalScrollBarEnabled(false)
        val colorRow = LinearLayout(this)
        colorRow.orientation = LinearLayout.HORIZONTAL
        colorRow.setPadding(0, Theme.dp(this, 4f), 0, Theme.dp(this, 14f))
        colorScroll.addView(colorRow)
        customCard.addView(colorScroll)
        customCard.addView(fieldLabel(getString(R.string.detail_pattern)))
        val patRow = LinearLayout(this)
        patRow.orientation = LinearLayout.HORIZONTAL
        patRow.setPadding(0, Theme.dp(this, 4f), 0, Theme.dp(this, 14f))
        customCard.addView(patRow)
        customCard.addView(fieldLabel(getString(R.string.detail_icon)))
        val iconScroll = HorizontalScrollView(this)
        iconScroll.setHorizontalScrollBarEnabled(false)
        val iconRow = LinearLayout(this)
        iconRow.orientation = LinearLayout.HORIZONTAL
        iconRow.setPadding(0, Theme.dp(this, 4f), 0, Theme.dp(this, 14f))
        iconScroll.addView(iconRow)
        customCard.addView(iconScroll)
        customCard.addView(fieldLabel(getString(R.string.detail_note)))
        noteIn = textField(getString(R.string.detail_note_hint), card.note)
        customCard.addView(noteIn)
        fun renderSelectors() {
            colorRow.removeAllViews()
            for (i in 0 until 8) {
                val idx = i
                val sel = card.styleId == i
                val sw = FrameLayout(this)
                val cStart = NativeCore.safeThemeStart(i)
                sw.setBackground(
                    (if (sel) Theme.roundedStroke(this, cStart, t.onSurface, 2.5F, 100f)
                    else Theme.rounded(this, cStart, 100f))
                )
                if (sel) {
                    val ck = ImageView(this)
                    ck.setImageResource(R.drawable.ic_check)
                    ck.setColorFilter(Color.WHITE)
                    sw.addView(
                        ck,
                        FrameLayout.LayoutParams(
                            Theme.dp(this, 20f),
                            Theme.dp(this, 20f),
                            Gravity.CENTER,
                        ),
                    )
                }
                val lp = LinearLayout.LayoutParams(Theme.dp(this, 38f), Theme.dp(this, 38f))
                lp.rightMargin = Theme.dp(this, 10f)
                sw.setOnClickListener({ v ->
                    updateDraft(
                        card.name,
                        card.uid,
                        card.atqa,
                        card.sak,
                        card.note,
                        idx,
                        card.iconId,
                        card.patternId,
                    )
                    renderSelectors()
                })
                colorRow.addView(sw, lp)
            }
            patRow.removeAllViews()
            for (i in 0 until 4) {
                val idx = i
                val sel = card.patternId == i
                val p =
                    Theme.text(
                        this,
                        Theme.patternName(this, i),
                        12.5F,
                        (if (sel) t.onPrimaryCont else t.onSurfaceVar),
                        sel,
                    )
                p.gravity = Gravity.CENTER
                p.setBackground(
                    Theme.rippleRounded(
                        this,
                        (if (sel) t.primaryCont else t.surface),
                        Theme.withAlpha(t.primary, 38),
                        14f,
                    )
                )
                p.setPadding(
                    Theme.dp(this, 6f),
                    Theme.dp(this, 10f),
                    Theme.dp(this, 6f),
                    Theme.dp(this, 10f),
                )
                val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                if (i < 3) lp.rightMargin = Theme.dp(this, 8f)
                p.setOnClickListener({ v ->
                    updateDraft(
                        card.name,
                        card.uid,
                        card.atqa,
                        card.sak,
                        card.note,
                        card.styleId,
                        card.iconId,
                        idx,
                    )
                    renderSelectors()
                })
                patRow.addView(p, lp)
            }
            iconRow.removeAllViews()
            for (i in 0 until Theme.ICON_RES.size) {
                val idx = i
                val sel = card.iconId == i
                val chip = LinearLayout(this)
                chip.orientation = LinearLayout.VERTICAL
                chip.gravity = Gravity.CENTER
                chip.setMinimumWidth(Theme.dp(this, 66f))
                chip.setBackground(
                    Theme.rippleRounded(
                        this,
                        (if (sel) t.primaryCont else t.surface),
                        Theme.withAlpha(t.primary, 38),
                        16f,
                    )
                )
                chip.setPadding(
                    Theme.dp(this, 10f),
                    Theme.dp(this, 9f),
                    Theme.dp(this, 10f),
                    Theme.dp(this, 9f),
                )
                val iv = ImageView(this)
                iv.setImageResource(Theme.ICON_RES[i])
                iv.setColorFilter((if (sel) t.onPrimaryCont else t.onSurfaceVar))
                chip.addView(
                    iv,
                    LinearLayout.LayoutParams(Theme.dp(this, 20f), Theme.dp(this, 20f)),
                )
                val lbl =
                    Theme.text(
                        this,
                        Theme.iconName(this, i),
                        11f,
                        (if (sel) t.onPrimaryCont else t.onSurfaceVar),
                        sel,
                    )
                lbl.setSingleLine(true)
                lbl.gravity = Gravity.CENTER
                lbl.setPadding(0, Theme.dp(this, 3f), 0, 0)
                chip.addView(
                    lbl,
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ),
                )
                val lp =
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    )
                lp.rightMargin = Theme.dp(this, 8f)
                chip.setOnClickListener({ v ->
                    updateDraft(
                        card.name,
                        card.uid,
                        card.atqa,
                        card.sak,
                        card.note,
                        card.styleId,
                        idx,
                        card.patternId,
                    )
                    renderSelectors()
                })
                iconRow.addView(chip, lp)
            }
        }
        val tw =
            object : TextWatcher {
                override fun beforeTextChanged(
                    s: CharSequence,
                    start: Int,
                    count: Int,
                    after: Int,
                ) {}

                override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) {}

                override fun afterTextChanged(s: Editable) {
                    val nm = nameIn.text.toString().trim()
                    val nt = noteIn.text.toString().trim()
                    if (!nm.isEmpty()) {
                        updateDraft(
                            nm,
                            card.uid,
                            card.atqa,
                            card.sak,
                            nt,
                            card.styleId,
                            card.iconId,
                            card.patternId,
                        )
                    }
                }
            }
        nameIn.addTextChangedListener(tw)
        noteIn.addTextChangedListener(tw)
        root.addView(sectionHeader(getString(R.string.detail_params)))
        val paramCard = groupCard()
        root.addView(paramCard)
        paramsText = Theme.text(this, "", 12.5F, t.onSurface, false)
        paramsText.setTypeface(Theme.mono())
        paramsText.setPadding(
            Theme.dp(this, 18f),
            Theme.dp(this, 16f),
            Theme.dp(this, 18f),
            Theme.dp(this, 12f),
        )
        paramsText.setOnClickListener({ v ->
            copy("LuminTap UID", card.uidFormatted())
            toast(getString(R.string.toast_uid_copied, card.uidFormatted()))
        })
        paramCard.addView(paramsText)
        renderSelectors()
        refreshPreviewAndActions()
        if (!saved) return
        paramCard.addView(divider())
        val autoRow = LinearLayout(this)
        autoRow.orientation = LinearLayout.HORIZONTAL
        autoRow.gravity = Gravity.CENTER_VERTICAL
        autoRow.setPadding(
            Theme.dp(this, 16f),
            Theme.dp(this, 12f),
            Theme.dp(this, 14f),
            Theme.dp(this, 12f),
        )
        val aiv = ImageView(this)
        aiv.setImageResource(R.drawable.ic_bolt)
        aiv.setColorFilter(t.primary)
        val ailp = LinearLayout.LayoutParams(Theme.dp(this, 22f), Theme.dp(this, 22f))
        ailp.rightMargin = Theme.dp(this, 14f)
        autoRow.addView(aiv, ailp)
        val acol = LinearLayout(this)
        acol.orientation = LinearLayout.VERTICAL
        acol.addView(Theme.text(this, getString(R.string.detail_auto_wake), 15f, t.onSurface, true))
        acol.addView(
            Theme.text(this, getString(R.string.detail_auto_wake_sub), 11.5F, t.onSurfaceVar, false)
        )
        autoRow.addView(acol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val autoSw = Switch(this)
        autoSw.setChecked((card.id == store.getAutoCardId()))
        autoSw.setOnCheckedChangeListener({ btn, checked ->
            store.setAutoCardId((if (checked) card.id else ""))
            FieldMonitorSvc.refreshNotification(this)
            refreshPreviewAndActions()
            StopReceiver.sendRefresh(this)
            toast(
                (if (checked) getString(R.string.toast_auto_set, card.name)
                else getString(R.string.toast_auto_clear))
            )
        })
        autoRow.addView(autoSw)
        autoRow.setOnClickListener({ v -> autoSw.toggle() })
        paramCard.addView(autoRow)
        paramCard.addView(divider())
        paramCard.addView(
            actionRow(
                R.drawable.ic_delete,
                getString(R.string.detail_delete_card),
                t.error,
                Runnable {
                    Theme.dialog(this)
                        .setTitle(getString(R.string.detail_delete_confirm_title))
                        .setMessage(getString(R.string.detail_delete_confirm_msg, card.name))
                        .setPositiveButton(
                            getString(R.string.btn_delete),
                            { d, w ->
                                val activeNow = isCurrentActive()
                                if (activeNow)
                                    nfcExec.execute(Runnable { backend.stopAndRestore() })
                                store.delete(card.id)
                                FieldMonitorSvc.refreshNotification(this)
                                StopReceiver.sendRefresh(this)
                                toast(getString(R.string.toast_deleted, card.name))
                                finish()
                            },
                        )
                        .setNegativeButton(getString(R.string.btn_cancel), null)
                        .show()
                },
            )
        )
    }

    private fun isCurrentActive(): Boolean {
        val active: AccessIdentity? = backend.getActiveIdentity()
        return active != null && active.sameHardware(store.findById(card.id) ?: card)
    }

    protected fun updateDraft(
        name: String,
        uid: ByteArray,
        atqa: ByteArray,
        sak: Int,
        note: String,
        styleId: Int,
        iconId: Int,
        patternId: Int,
    ) {
        card =
            AccessIdentity(
                card.id,
                name,
                uid,
                atqa,
                sak,
                note,
                card.createdAt,
                styleId,
                iconId,
                patternId,
            )
        refreshPreviewAndActions()
    }

    protected fun onCardSaved(saved: AccessIdentity) {
        card = saved
        if (isCurrentActive()) {
            getSharedPreferences("lumintap_backend", MODE_PRIVATE)
                .edit()
                .putString("active_name", card.name)
                .putInt("active_style", card.styleId)
                .putInt("active_icon", card.iconId)
                .putInt("active_pattern", card.patternId)
                .apply()
            Notifier.showActive(this, card)
        }
        Quick.refresh(this)
        FieldMonitorSvc.refreshNotification(this)
        StopReceiver.sendRefresh(this)
        refreshPreviewAndActions()
    }

    private fun refreshPreviewAndActions() {
        val isActive = isCurrentActive()
        val isAuto = card.id.isNotEmpty() && card.id == store.getAutoCardId()
        val isCipher = store.hasDiyToolboxProfile(card.id)
        val hideUid = store.isUidHidden()
        previewBox.removeAllViews()
        previewBox.addView(
            VirtualCardView(this, card, isActive, isAuto, hideUid, isCipher, null, null, null, null)
        )
        actionBox.removeAllViews()
        val mainBtn =
            Theme.pillButton(
                this,
                getString((if (isActive) R.string.btn_stop_emu else R.string.btn_start_emu)),
                (if (isActive) R.drawable.ic_stop else R.drawable.ic_nfc),
                (if (isActive) t.errorCont else t.primary),
                (if (isActive) t.onErrorCont else t.onPrimary),
                872415231,
                this::toggleEmulation,
            )
        actionBox.addView(
            mainBtn,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Theme.dp(this, 52f)),
        )
        paramsText.setText(
            "UID       " +
                card.uidDisplay(hideUid) +
                "\nATQA      " +
                card.atqaHex() +
                "   (SDD " +
                String.format("%02X", (card.bitFrameSdd().toInt() and 255)) +
                " \u00b7 PLAT " +
                String.format("%02X", (card.platformConfig().toInt() and 255)) +
                ")\nSAK       " +
                card.sakHex() +
                "   (" +
                card.chipLabel() +
                ")\nTYPE      " +
                ((if (card.isLegacyTypeA()) "Legacy Type-A" else "ISO-DEP / Type 4 capable"))
        )
    }

    private fun toggleEmulation() {
        if (nfcBusy) return
        nfcBusy = true
        val card = store.findById(this.card.id) ?: return
        val stop = isCurrentActive()
        toast(
            (if (stop) getString(R.string.toast_restoring)
            else getString(R.string.toast_starting, card.name))
        )
        nfcExec.execute(
            Runnable {
                val nfc: android.nfc.NfcAdapter? = android.nfc.NfcAdapter.getDefaultAdapter(this)
                val ce: android.nfc.cardemulation.CardEmulation? =
                    (if (nfc != null) android.nfc.cardemulation.CardEmulation.getInstance(nfc)
                    else null)
                val svc = android.content.ComponentName(this, Card::class.java)
                var res: AccessBackend.Result
                if (stop) {
                    Card.diyToolboxActive = false
                    if (ce != null)
                        try {
                            ce.removeAidsForService(svc, "other")
                        } catch (ignored: Throwable) {}
                    res = backend.stopAndRestore()
                } else {
                    res = backend.apply(card)
                    val tp: CardStore.DiyToolboxProfile? = store.getDiyToolboxProfile(card.id)
                    if (res.ok && tp != null && ce != null) {
                        if (NativeCore.isLoaded()) {
                            NativeCore.configureDiyToolbox(tp.effectiveSectorKeys(), tp.payloads)
                        }
                        try {
                            ce.registerAidsForService(
                                svc,
                                "other",
                                java.util.Collections.singletonList(Card.DIY_TOOLBOX_AID),
                            )
                            Card.diyToolboxActive = true
                        } catch (ignored: Throwable) {}
                    }
                }
                StopReceiver.sendRefresh(this)
                runOnUiThread(
                    Runnable task@{
                        nfcBusy = false
                        if (isFinishing() || isDestroyed()) return@task
                        toast(res.message)
                        refreshPreviewAndActions()
                    }
                )
            }
        )
    }

    private fun sectionHeader(s: String): TextView {
        val tv = Theme.text(this, s, 12.5F, t.primary, true)
        tv.setPadding(Theme.dp(this, 8f), Theme.dp(this, 8f), 0, Theme.dp(this, 8f))
        return tv
    }

    protected fun groupCard(): LinearLayout {
        val ll = LinearLayout(this)
        ll.orientation = LinearLayout.VERTICAL
        ll.setBackground(
            Theme.roundedStroke(this, t.surfaceLow, Theme.withAlpha(t.outlineVar, 100), 0.7F, 22f)
        )
        val lp =
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        lp.bottomMargin = Theme.dp(this, 12f)
        ll.setLayoutParams(lp)
        return ll
    }

    private fun divider(): View {
        val d = View(this)
        d.setBackgroundColor(Theme.withAlpha(t.outlineVar, 120))
        val lp =
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                Math.max(1, Theme.dp(this, 0.7F)),
            )
        lp.leftMargin = Theme.dp(this, 52f)
        d.setLayoutParams(lp)
        return d
    }

    private fun actionRow(iconRes: Int, label: String, color: Int, onClick: Runnable): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setBackground(
            Theme.rippleRounded(this, Color.TRANSPARENT, Theme.withAlpha(color, 26), 18f)
        )
        row.setPadding(
            Theme.dp(this, 16f),
            Theme.dp(this, 14f),
            Theme.dp(this, 16f),
            Theme.dp(this, 14f),
        )
        val iv = ImageView(this)
        iv.setImageResource(iconRes)
        iv.setColorFilter(color)
        val ilp = LinearLayout.LayoutParams(Theme.dp(this, 21f), Theme.dp(this, 21f))
        ilp.rightMargin = Theme.dp(this, 14f)
        row.addView(iv, ilp)
        row.addView(Theme.text(this, label, 15f, color, true))
        row.setOnClickListener({ v -> onClick.run() })
        return row
    }

    protected fun fieldLabel(s: String): TextView {
        val tv = Theme.text(this, s, 11.5F, t.onSurfaceVar, true)
        tv.setPadding(Theme.dp(this, 2f), 0, 0, Theme.dp(this, 5f))
        return tv
    }

    private fun textField(hint: String, value: String): EditText {
        val et = EditText(this)
        et.setHint(hint)
        et.setHintTextColor(Theme.withAlpha(t.onSurfaceVar, 140))
        et.setText(value)
        et.setTextColor(t.onSurface)
        et.setTextSize(15f)
        et.setInputType(InputType.TYPE_CLASS_TEXT)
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

    protected fun mb(dp: Int): LinearLayout.LayoutParams {
        val lp =
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        lp.bottomMargin = Theme.dp(this, dp.toFloat())
        return lp
    }

    private fun copy(label: String, text: String) {
        val cm: ClipboardManager? = getSystemService(ClipboardManager::class.java)
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    private fun toast(s: String) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
    }

    override fun onResume() {
        super.onResume()
        claimForegroundTags()
    }

    override fun onPause() {
        releaseForegroundTags()
        super.onPause()
    }

    protected override fun onDestroy() {
        nfcExec.shutdown()
        super.onDestroy()
    }
}
