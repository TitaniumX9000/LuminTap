package net.stellafield.lumintap

import android.content.ComponentName
import android.content.Intent
import android.content.SharedPreferences
import android.nfc.NfcAdapter
import android.nfc.cardemulation.CardEmulation
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*
import java.util.Collections

abstract class HceEditor : TraceActivity() {
    lateinit var t: Theme
    lateinit var root: LinearLayout
    lateinit var scroll: ScrollView
    lateinit var draft: SharedPreferences
    var id: String? = null
    var live: Boolean = false
    private lateinit var type: String
    private lateinit var actions: LinearLayout
    private lateinit var log: TextView
    private var owner: ApduLab.Responder? = null
    private var router: CardEmulation? = null
    private lateinit var component: ComponentName
    private var autoStart: Boolean = false

    abstract fun build()

    abstract fun kind(): String

    abstract fun persist(editor: SharedPreferences.Editor)

    abstract fun responder(): ApduLab.Responder?

    abstract fun defaultName(): String

    abstract fun lock(locked: Boolean)

    protected override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        t = Theme.of(this)
        Theme.applyEdgeToEdge(this, t)
        type = kind()
        id = getIntent().getStringExtra(HceProfiles.ID)
        if (id == null) id = HceProfiles.fresh(type)
        autoStart = state == null && getIntent().getBooleanExtra(HceProfiles.START, false)
        draft = HceProfiles.data(this, id)
        component = ComponentName(this, ApduService::class.java)
        scroll = ScrollView(this)
        scroll.setBackgroundColor(t.bg)
        root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        val pad = Theme.dp(this, 18f)
        root.setOnApplyWindowInsetsListener({ v, insets ->
            root.setPadding(
                pad,
                pad + insets.getSystemWindowInsetTop(),
                pad,
                pad + insets.getSystemWindowInsetBottom(),
            )
            insets
        })
        scroll.addView(root)
        val bar = LinearLayout(this)
        bar.gravity = Gravity.CENTER_VERTICAL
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
        val name = HceProfiles.name(this, id)
        val title =
            Theme.text(
                this,
                "  " +
                    ((if (name.isEmpty())
                        getString(
                            (if ((type == HceProfiles.APDU)) R.string.apdu_hce
                            else R.string.ndef_title)
                        )
                    else name)),
                21f,
                t.onSurface,
                true,
            )
        title.setSingleLine(true)
        title.setEllipsize(android.text.TextUtils.TruncateAt.END)
        bar.addView(title, LinearLayout.LayoutParams(0, -2, 1f))
        bar.addView(
            Theme.iconCircleButton(
                this,
                R.drawable.ic_wallet,
                t.surface,
                t.onSurface,
                42,
                getString(R.string.profile_switch),
                this::choose,
            )
        )
        bar.addView(
            Theme.iconCircleButton(
                this,
                R.drawable.ic_more,
                t.surface,
                t.onSurface,
                42,
                getString(R.string.profile_options),
                this::options,
            )
        )
        root.addView(bar, space())
        actions = LinearLayout(this)
        root.addView(actions, space())
        log = Theme.text(this, "", 12f, t.onSurface, false)
        log.setTypeface(Theme.mono())
        log.setTextIsSelectable(true)
        log.setMaxLines(6)
        root.addView(log, space())
        build()
        root.addView(button(R.string.trace_replay,R.drawable.ic_play,Runnable {
            if (live) return@Runnable show(getString(R.string.peer_busy))
            val input = EditText(this).apply {
                typeface = Theme.mono()
                maxLines = 8
                isSaveEnabled = false
                setText(traceLog.text())
            }
            Theme.dialog(this).setTitle(R.string.trace_replay).setMessage(R.string.trace_hint)
                .setView(input).setNegativeButton(android.R.string.cancel,null)
                .setPositiveButton(R.string.trace_replay) { _,_ ->
                    runCatching {
                        val result = ApduTrace.replay(input.text.toString(),responder() ?: return@setPositiveButton)
                        Theme.dialog(this).setTitle(R.string.trace_replay).setMessage(result)
                            .setPositiveButton(android.R.string.ok,null).show()
                    }.onFailure { show(getString(R.string.studio_invalid)) }
                }.show()
        }),space())
        root.addView(
            button(R.string.profile_save, R.drawable.ic_wallet, Runnable { save(false) }),
            space(),
        )
        render()
        setContentView(scroll)
    }

    private fun choose() {
        val cards = HceProfiles.list(this, type)
        val labels = Array(cards.size + 1) { "" }
        labels[0] = getString(R.string.profile_new)
        for (i in 0 until cards.size) labels[i + 1] = cards.get(i).name
        Theme.dialog(this)
            .setTitle(R.string.profile_switch)
            .setItems(
                labels,
                { d, which ->
                    if (which == 0) startActivity(Intent(this, this.javaClass))
                    else cards.get(which - 1).open(this, false)
                    finish()
                },
            )
            .show()
    }

    private fun options() {
        val labels =
            arrayOf(
                getString(R.string.profile_save),
                getString(R.string.profile_copy),
                getString(R.string.btn_delete),
            )
        val saved = !HceProfiles.name(this, id).isEmpty()
        Theme.dialog(this)
            .setItems(
                (if (saved) labels else arrayOf(labels[0])),
                { d, i ->
                    if (i != 2) save(i == 1)
                    else
                        Theme.dialog(this)
                            .setTitle(R.string.detail_delete_confirm_title)
                            .setMessage(
                                getString(
                                    R.string.detail_delete_confirm_msg,
                                    HceProfiles.name(this, id),
                                )
                            )
                            .setNegativeButton(R.string.btn_cancel, null)
                            .setPositiveButton(
                                R.string.btn_delete,
                                { dialog, w ->
                                    HceProfiles.delete(this, id)
                                    finish()
                                },
                            )
                            .show()
                },
            )
            .show()
    }

    private fun save(copy: Boolean) {
        val name = input("", false)
        val old = HceProfiles.name(this, id)
        name.setText((if (old.isEmpty()) defaultName() else old + ((if (copy) " 2" else ""))))
        name.setHint(R.string.profile_name)
        name.selectAll()
        val dialog =
            Theme.dialog(this)
                .setTitle(R.string.profile_save)
                .setView(name)
                .setNegativeButton(R.string.btn_cancel, null)
                .setPositiveButton(R.string.btn_save, null)
                .show()
        dialog
            .getButton(-1)
            .setOnClickListener(
                handle@{ v ->
                    val label = text(name)
                    if (label.isEmpty()) {
                        name.setError(getString(R.string.profile_name))
                        return@handle
                    }
                    val target: String? = (if (copy) HceProfiles.fresh(type) else id)
                    for (e in HceProfiles.list(this, type)) {
                        if (!(target == e.id) && label.equals(e.name, ignoreCase = true)) {
                            name.setError(getString(R.string.profile_duplicate))
                            return@handle
                        }
                    }
                    try {
                        val edit = HceProfiles.data(this, target).edit()
                        persist(edit)
                        WalletHce.disable(this,target)
                        edit.apply()
                        HceProfiles.save(this, target, label)
                        dialog.dismiss()
                        Toast.makeText(
                                this,
                                getString(R.string.toast_saved, label),
                                Toast.LENGTH_SHORT,
                            )
                            .show()
                        finish()
                    } catch (e: RuntimeException) {
                        dialog.dismiss()
                        show(e.message ?: getString(R.string.toast_type4_fail))
                        scroll.smoothScrollTo(0, 0)
                    }
                }
            )
    }

    fun button(label: Int, icon: Int, action: Runnable): View {
        return Theme.pillButton(
            this,
            getString(label),
            icon,
            t.primaryCont,
            t.onPrimaryCont,
            570425344,
            action,
        )
    }

    fun space(): LinearLayout.LayoutParams {
        val lp = LinearLayout.LayoutParams(-1, -2)
        lp.setMargins(0, Theme.dp(this, 5f), 0, Theme.dp(this, 12f))
        return lp
    }

    fun field(label: String, value: String, multi: Boolean): EditText {
        root.addView(Theme.text(this, label, 13f, t.primary, true))
        val edit = input(value, multi)
        root.addView(edit, space())
        return edit
    }

    fun input(value: String, multi: Boolean): EditText {
        val edit = EditText(this)
        edit.setTextColor(t.onSurface)
        edit.setTextSize(14f)
        edit.setTypeface(Theme.mono())
        edit.setSingleLine(!multi)
        edit.setMinLines((if (multi) 3 else 1))
        edit.setBackground(Theme.rounded(this, t.surface, 16f))
        val pad = Theme.dp(this, 12f)
        edit.setPadding(pad, pad, pad, pad)
        edit.setText(value)
        return edit
    }

    fun show(s: String) {
        log.setVisibility((if (s.isEmpty()) View.GONE else View.VISIBLE))
        log.setText(s)
    }

    override fun clearSummary() {
        show("")
    }

    private fun render() {
        actions.removeAllViews()
        lock(live)
        actions.addView(
            Theme.pillButton(
                this,
                getString((if (live) R.string.btn_stop_emu else R.string.apdu_start)),
                (if (live) R.drawable.ic_stop else R.drawable.ic_nfc),
                (if (live) t.errorCont else t.primary),
                (if (live) t.onErrorCont else t.onPrimary),
                570425344,
                Runnable { if (live) stop() else start() },
            ),
            LinearLayout.LayoutParams(0, -2, 1f),
        )
        val lp = LinearLayout.LayoutParams(0, -2, 1f)
        lp.leftMargin = Theme.dp(this, 8f)
        actions.addView(traceButton(), lp)
        if (log.length() == 0) show("")
    }

    protected override fun onResume() {
        super.onResume()
        claimForegroundTags()
        if (autoStart) {
            autoStart = false
            start()
        }
    }

    private fun start() {
        try {
            val session: ApduLab.Responder? = responder()
            if (session == null) return
            val adapter: NfcAdapter? = NfcAdapter.getDefaultAdapter(this)
            if (adapter == null || !adapter.isEnabled()) {
                AccessGuide.nfc(this)
                return
            }
            check(ApduService.session == null) { getString(R.string.peer_busy) }
            router = CardEmulation.getInstance(adapter)
            if (
                !requireNotNull(router)
                    .registerAidsForService(
                        component,
                        CardEmulation.CATEGORY_OTHER,
                        Collections.singletonList(session.aid()),
                    )
            ) {
                router = null
                show(getString(R.string.toast_type4_fail))
                return
            }
            if (WalletHce.allowed(session.aid())) runCatching { router?.setPreferredService(this, component) }
            owner = session
            traceLog.clear()
            ApduService.attach(session) { c, r ->
                    val line =
                        "\u2192 " +
                            ToolboxProtocols.hex(c) +
                            "\n\u2190 " +
                            ToolboxProtocols.hex(r) +
                            "\n"
                    record(line + session.summary())
                    show(line + session.summary())
                }
            live = true
            render()
            show(getString(R.string.apdu_wait, session.aid()))
        } catch (e: RuntimeException) {
            stop()
            show(e.message ?: getString(R.string.toast_type4_fail))
        }
    }

    private fun stop() {
        if (live) show(getString(R.string.apdu_stopped))
        if (router != null) {
            if (ApduService.session === owner) {
                runCatching { router?.unsetPreferredService(this) }
                owner?.let { ApduService.detach(it) }
                if (!WalletHce.sync(this)) show(getString(R.string.route_failed))
            }
            owner = null
            router = null
        }
        live = false
        render()
    }

    protected override fun onPause() {
        if (live) stop()
        releaseForegroundTags()
        super.onPause()
    }

    companion object {
        fun text(field: EditText): String {
            return field.text.toString().trim()
        }
    }
}
