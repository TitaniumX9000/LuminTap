package net.stellafield.lumintap

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.nfc.NdefMessage
import android.nfc.NdefRecord
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.cardemulation.CardEmulation
import android.nfc.tech.MifareClassic
import android.nfc.tech.Ndef
import android.nfc.tech.NfcA
import android.os.Build
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.Arrays
import java.util.Collections
import java.util.LinkedHashSet
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class Home : PanelHost() {
    private lateinit var pages: LuminPages
    var nfc: NfcAdapter? = null
    var ce: CardEmulation? = null
    var service: ComponentName? = null
    lateinit var frame: FrameLayout
    lateinit var scroll: ScrollView
    lateinit var root: LinearLayout
    lateinit var heroCard: LinearLayout
    lateinit var heroActions: LinearLayout
    lateinit var bannerBox: LinearLayout
    lateinit var scannedBox: LinearLayout
    lateinit var walletList: LinearLayout
    lateinit var heroPulse: PulseHeroView
    lateinit var statusPill: TextView
    lateinit var heroTitle: TextView
    lateinit var heroSub: TextView
    lateinit var heroMeta: TextView
    lateinit var sectionCount: TextView
    lateinit var snackbarText: TextView
    lateinit var snackbar: LinearLayout
    lateinit var eyeIcon: ImageView
    private var scanning = false
    private var readerHeld = false
    var ready: Boolean = false
    var hceActive: Boolean = false
    var foregroundResumed: Boolean = false
    @Volatile var nfcBusy: Boolean = false
    var generation: Int = 0
    var lastScanned: AccessIdentity? = null
    var lastScanHint: String? = ""
    val nfcExec: ExecutorService = Executors.newSingleThreadExecutor()
    val hideSnack: Runnable = Runnable {
        if (this::snackbar.isInitialized) {
            snackbar
                .animate()
                .alpha(0f)
                .translationY(Theme.dp(this, 24f).toFloat())
                .setDuration(180)
                .withEndAction(Runnable { snackbar.visibility = View.GONE })
                .start()
        }
    }
    val stateRx: BroadcastReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                if (i.action == NfcAdapter.ACTION_ADAPTER_STATE_CHANGED &&
                    i.getIntExtra(NfcAdapter.EXTRA_ADAPTER_STATE, -1) !in listOf(NfcAdapter.STATE_OFF, NfcAdapter.STATE_ON)) return
                val mask = AppState.changes(i)
                if (mask and (AppState.WALLET or AppState.SESSION or AppState.SETTINGS) != 0) refreshUi()
                if (mask and (AppState.SETTINGS or AppState.PLAN) != 0) refreshSettings()
            }
        }

    protected override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Card.setCustomPayload(Type4.encodeTextFile("en", store.getNdefText()))
        nfc = NfcAdapter.getDefaultAdapter(this)
        if (nfc != null) {
            try {
                ce = CardEmulation.getInstance(nfc)
            } catch (ignored: Exception) {
                ce = null
            }
            service = ComponentName(this, Card::class.java)
        }
        ready = Type4.test()
        buildLayout()
        val welcome = intent.action == Intent.ACTION_MAIN && Welcome.needed(this)
        if (welcome && b == null) startActivityForResult(Intent(this, Welcome::class.java), 903)
        val filter = IntentFilter(AppState.ACTION).apply {
            addAction(NfcAdapter.ACTION_ADAPTER_STATE_CHANGED)
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        if (Build.VERSION.SDK_INT >= 33)
            registerReceiver(stateRx, filter, Context.RECEIVER_NOT_EXPORTED)
        else registerReceiver(stateRx, filter)
        if (b != null) pages.open(b.getInt("tab"),false)
        handleIncomingIntent(getIntent())
        if (pages.current == 0 && !welcome && store.isAutoScanOnLaunch() && !backend.isActiveLocally() && !hceActive && !WalletHce.active(this)) {
            startReader()
        }
    }

    private fun buildLayout() {
        frame = FrameLayout(this)
        frame.setBackgroundColor(t.bg)
        scroll = ScrollView(this)
        scroll.setVerticalScrollBarEnabled(false)
        scroll.setClipToPadding(false)
        root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(
            Theme.dp(this, 20f),
            Theme.dp(this, 48f),
            Theme.dp(this, 20f),
            Theme.dp(this, 96f),
        )
        scroll.addView(root)
        frame.addView(
            scroll,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        frame.setOnApplyWindowInsetsListener({ v, insets ->
            val top = insets.getSystemWindowInsetTop()
            val bot = insets.getSystemWindowInsetBottom()
            root.setPadding(
                Theme.dp(this, 20f),
                top + Theme.dp(this, 14f),
                Theme.dp(this, 20f),
                bot + Theme.dp(this, 100f),
            )
            val snLp = snackbar.getLayoutParams() as FrameLayout.LayoutParams
            snLp.bottomMargin = bot + Theme.dp(this, 86f)
            snackbar.setLayoutParams(snLp)
            insets
        })
        val top = LinearLayout(this)
        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL
        val tLp =
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        tLp.bottomMargin = Theme.dp(this, 18f)
        root.addView(top, tLp)
        val brandCol = LinearLayout(this)
        brandCol.orientation = LinearLayout.VERTICAL
        brandCol.setLayoutParams(
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        top.addView(brandCol)
        val titleRow = LinearLayout(this)
        titleRow.orientation = LinearLayout.HORIZONTAL
        titleRow.gravity = Gravity.CENTER_VERTICAL
        val title = Theme.text(this, "LuminTap", 29f, t.onSurface, true)
        title.letterSpacing = -.045f
        title.setSingleLine(true)
        title.ellipsize = TextUtils.TruncateAt.END
        title.setAutoSizeTextTypeUniformWithConfiguration(16, 29, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
        titleRow.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        statusPill = Theme.text(this, getString(R.string.status_idle), 11.5F, t.onSurfaceVar, true)
        statusPill.setPadding(
            Theme.dp(this, 11f),
            Theme.dp(this, 5f),
            Theme.dp(this, 11f),
            Theme.dp(this, 5f),
        )
        statusPill.setOnClickListener({ v -> showStatusDetail() })
        val spLp =
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        spLp.leftMargin = Theme.dp(this, 8f)
        titleRow.addView(statusPill, spLp)
        brandCol.addView(titleRow)
        heroCard = LinearLayout(this)
        heroCard.orientation = LinearLayout.VERTICAL
        heroCard.setPadding(
            Theme.dp(this, 22f),
            Theme.dp(this, 20f),
            Theme.dp(this, 20f),
            Theme.dp(this, 20f),
        )
        heroCard.setElevation(Theme.dp(this, 1f).toFloat())
        val hLp =
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        hLp.bottomMargin = Theme.dp(this, 16f)
        root.addView(heroCard, hLp)
        val heroTop = LinearLayout(this)
        heroTop.orientation = LinearLayout.HORIZONTAL
        heroTop.gravity = Gravity.CENTER_VERTICAL
        heroCard.addView(heroTop)
        val heroTextCol = LinearLayout(this)
        heroTextCol.orientation = LinearLayout.VERTICAL
        heroTextCol.setLayoutParams(
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        heroTop.addView(heroTextCol)
        heroTitle = Theme.text(this, getString(R.string.hero_ready_title), 30f, t.onSurface, true)
        heroTextCol.addView(heroTitle)
        heroSub = Theme.text(this, getString(R.string.hero_ready_sub), 13.5F, t.onSurfaceVar, false)
        heroSub.setPadding(0, Theme.dp(this, 4f), Theme.dp(this, 8f), Theme.dp(this, 2f))
        heroTextCol.addView(heroSub)
        heroMeta = Theme.text(this, "", 11.5F, t.onSurfaceVar, true)
        heroMeta.setTypeface(Theme.mono())
        heroMeta.setMaxLines(2)
        heroMeta.setEllipsize(TextUtils.TruncateAt.END)
        heroMeta.setPadding(0, Theme.dp(this, 4f), Theme.dp(this, 8f), 0)
        heroMeta.visibility = View.GONE
        heroTextCol.addView(heroMeta)
        heroPulse = PulseHeroView(this)
        heroTop.addView(
            heroPulse,
            LinearLayout.LayoutParams(Theme.dp(this, 86f), Theme.dp(this, 86f)),
        )
        heroActions = LinearLayout(this)
        heroActions.orientation = LinearLayout.HORIZONTAL
        heroActions.gravity = Gravity.CENTER_VERTICAL
        val haLp =
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        haLp.topMargin = Theme.dp(this, 16f)
        heroCard.addView(heroActions, haLp)
        bannerBox = LinearLayout(this)
        bannerBox.orientation = LinearLayout.VERTICAL
        bannerBox.visibility = View.GONE
        val bnLp =
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        bnLp.bottomMargin = Theme.dp(this, 14f)
        root.addView(bannerBox, bnLp)
        scannedBox = LinearLayout(this)
        scannedBox.orientation = LinearLayout.VERTICAL
        scannedBox.visibility = View.GONE
        val scLp =
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        scLp.bottomMargin = Theme.dp(this, 18f)
        root.addView(scannedBox, scLp)
        val secRow = LinearLayout(this)
        secRow.orientation = LinearLayout.HORIZONTAL
        secRow.gravity = Gravity.CENTER_VERTICAL
        secRow.setPadding(
            Theme.dp(this, 4f),
            Theme.dp(this, 6f),
            Theme.dp(this, 4f),
            Theme.dp(this, 10f),
        )
        root.addView(secRow)
        val secTitle =
            Theme.text(this, getString(R.string.section_my_cards), 21f, t.onSurface, true)
        secRow.addView(
            secTitle,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        sectionCount = Theme.text(this, "", 12f, t.onSurfaceVar, true)
        val scCountLp =
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        scCountLp.rightMargin = Theme.dp(this, 8f)
        secRow.addView(sectionCount, scCountLp)
        secRow.addView(
            Theme.iconCircleButton(
                this,
                R.drawable.ic_add,
                t.primaryCont,
                t.onPrimaryCont,
                40,
                getString(R.string.btn_add_manual),
                this::addWalletCard,
            )
        )
        val eyeBtn = LinearLayout(this)
        eyeBtn.gravity = Gravity.CENTER
        eyeBtn.setBackground(
            Theme.rippleRounded(this, t.surface, Theme.withAlpha(t.primary, 34), 100f)
        )
        eyeBtn.setContentDescription("Toggle UID mask")
        eyeBtn.setClickable(true)
        eyeBtn.setOnClickListener {
            val next = !store.isUidHidden()
            store.setUidHidden(next)
            updateEyeIcon()
            refreshUi()
            showSnack(
                getString(if (next) R.string.toast_uid_hidden else R.string.toast_uid_shown)
            )
        }
        eyeIcon = Theme.tintedIcon(this, R.drawable.ic_eye, t.onSurfaceVar)
        eyeBtn.addView(eyeIcon, LinearLayout.LayoutParams(Theme.dp(this, 20f), Theme.dp(this, 20f)))
        val ebLp = LinearLayout.LayoutParams(Theme.dp(this, 40f), Theme.dp(this, 40f))
        ebLp.leftMargin = Theme.dp(this, 6f)
        secRow.addView(eyeBtn, ebLp)
        updateEyeIcon()
        walletList = LinearLayout(this)
        walletList.orientation = LinearLayout.VERTICAL
        root.addView(walletList)
        snackbar = LinearLayout(this)
        snackbar.orientation = LinearLayout.HORIZONTAL
        snackbar.gravity = Gravity.CENTER_VERTICAL
        snackbar.setBackground(Theme.rounded(this, t.snackBg, 16f))
        snackbar.setPadding(
            Theme.dp(this, 18f),
            Theme.dp(this, 13f),
            Theme.dp(this, 18f),
            Theme.dp(this, 13f),
        )
        snackbar.setElevation(Theme.dp(this, 8f).toFloat())
        val snLp =
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM,
            )
        snLp.setMargins(Theme.dp(this, 16f), 0, Theme.dp(this, 16f), Theme.dp(this, 24f))
        snackbar.visibility = View.GONE
        snackbarText = Theme.text(this, "", 13.5F, t.snackFg, true)
        snackbar.addView(snackbarText)
        frame.addView(snackbar, snLp)
        setContentView(frame)
        pages = LuminPages(this, frame, ::createPanel) { wallet ->
            if (wallet) {
                enableFgDispatch()
            } else {
                disableFgDispatch()
                val changed = scanning || hceActive
                releaseReader()
                if (hceActive) stopType4Hce()
                if (changed) refreshUi()
            }
        }
    }

    private fun updateEyeIcon() {
        if (this::eyeIcon.isInitialized) {
            eyeIcon.setImageResource(
                (if (store.isUidHidden()) R.drawable.ic_eye_off else R.drawable.ic_eye)
            )
        }
    }

    private fun showSnack(msg: String) {
        if (!this::snackbar.isInitialized) return
        snackbar.removeCallbacks(hideSnack)
        snackbarText.setText(msg)
        snackbar.visibility = View.VISIBLE
        snackbar.setAlpha(0f)
        snackbar.setTranslationY(Theme.dp(this, 24f).toFloat())
        snackbar.animate().alpha(1f).translationY(0f).setDuration(190).start()
        snackbar.postDelayed(hideSnack, 2600)
    }

    private fun copyToClipboard(label: String, text: String, toastMsg: String) {
        val cm: ClipboardManager? = getSystemService(ClipboardManager::class.java)
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText(label, text))
            showSnack(toastMsg)
        }
    }

    protected override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action != Welcome.STUDIO) pages.open(0,false)
        if (intent.action == Welcome.SCAN || intent.action == Welcome.STUDIO) pendingGuide = intent.action
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        if ((ACTION_START_TYPE4 == intent.getAction())) {
            Card.setCustomPayload(Type4.encodeTextFile("en", store.getNdefText()))
            startType4Hce()
            return
        }
        if (
            intent.action !in
                setOf(
                    NfcAdapter.ACTION_TECH_DISCOVERED,
                    NfcAdapter.ACTION_TAG_DISCOVERED,
                    NfcAdapter.ACTION_NDEF_DISCOVERED,
                )
        )
            return
        val tag: Tag? = intent.getParcelableExtra(NfcAdapter.EXTRA_TAG)
        if (tag != null) processTag(tag)
    }

    private var pendingGuide: String? = null

    private fun openGuideTarget() {
        val target = pendingGuide ?: return
        pendingGuide = null
        if (target == Welcome.STUDIO)
            pages.open(1)
        else if (target == Welcome.SCAN && !backend.isActiveLocally() && !hceActive) {
            if (nfc?.isEnabled == true) startReader() else NfcPages.open(this)
        }
    }

    private fun processTag(tag: Tag) {
        val techSet: MutableSet<String> = LinkedHashSet()
        for (n in tag.getTechList()) techSet.add(n.substring(n.lastIndexOf('.') + 1))
        val uid: ByteArray? = tag.getId()
        val nfcA: NfcA? = NfcA.get(tag)
        val atqa: ByteArray? = (if (nfcA != null) nfcA.getAtqa() else null)
        val sak = (if (nfcA != null) ((nfcA.getSak().toInt() and 65535)) else -1)
        val ndef: Ndef? = Ndef.get(tag)
        val text: String? = decodeNdef((if (ndef == null) null else ndef.getCachedNdefMessage()))
        if (text != null) {
            val msg = NdefMessage(NdefRecord.createTextRecord("en", text)).toByteArray()
            val bytes = ByteArray(msg.size + 2)
            bytes[0] = (msg.size ushr 8).toByte()
            bytes[1] = msg.size.toByte()
            System.arraycopy(msg, 0, bytes, 2, msg.size)
            Card.setCustomPayload(bytes)
        }
        if (
            uid != null &&
                atqa != null &&
                atqa.size == 2 &&
                sak >= 0 &&
                sak <= 255 &&
                (uid.size == 4 || uid.size == 7 || uid.size == 10)
        ) {
            val autoStyle = Math.abs(uid[0].toInt()) % 8
            val hint = buildScanHint(tag, uid)
            val scanned =
                AccessIdentity(
                    "scan",
                    "NFC-A Card",
                    uid,
                    atqa,
                    sak,
                    techSet.joinToString(" \u00b7 "),
                    System.currentTimeMillis(),
                    autoStyle,
                    0,
                    0,
                )
            lastScanHint = hint
            // A held card can be rediscovered immediately if we release reader mode here.
            val explicitScan = scanning
            scanning = false
            if (explicitScan)
                TapFeedback.pulse(this)
            else if (foregroundResumed) holdResult()
            lastScanned = scanned
            renderScanned(scanned)
            refreshUi()
            showSnack(getString(R.string.scanned_header, scanned.chipLabel()))
        }
    }

    private fun buildScanHint(tag: Tag, uid: ByteArray?): String {
        val sb = StringBuilder()
        if (AccessIdentity.randomRid(uid)) {
            sb.append(getString(R.string.hint_random_rid_08))
        }
        val mc: MifareClassic? = MifareClassic.get(tag)
        if (mc != null) {
            var anyLocked = false
            var checked = false
            try {
                mc.connect()
                val sectorsToCheck = Math.min(4, mc.getSectorCount())
                for (s in 0 until sectorsToCheck) {
                    checked = true
                    val ok =
                        mc.authenticateSectorWithKeyA(s, MifareClassic.KEY_DEFAULT) ||
                            mc.authenticateSectorWithKeyB(s, MifareClassic.KEY_DEFAULT)
                    if (!ok) {
                        anyLocked = true
                        break
                    }
                }
            } catch (ignored: Throwable) {} finally {
                try {
                    mc.close()
                } catch (ignored: Throwable) {}
            }
            if (checked) {
                if (sb.length > 0) sb.append("\n\n")
                sb.append(
                    getString(
                        (if (anyLocked) R.string.hint_m1_encrypted
                        else R.string.hint_m1_default_key)
                    )
                )
            }
        }
        return sb.toString()
    }

    private fun renderScanned(id: AccessIdentity) {
        scannedBox.removeAllViews()
        scannedBox.visibility = View.VISIBLE
        scannedBox.setBackground(
            Theme.roundedStroke(this, t.surfaceHigh, Theme.withAlpha(t.primary, 90), 1.2F, 24f)
        )
        scannedBox.setPadding(
            Theme.dp(this, 18f),
            Theme.dp(this, 16f),
            Theme.dp(this, 18f),
            Theme.dp(this, 16f),
        )
        val hdr = LinearLayout(this)
        hdr.orientation = LinearLayout.HORIZONTAL
        hdr.gravity = Gravity.CENTER_VERTICAL
        scannedBox.addView(hdr)
        val badge =
            Theme.text(
                this,
                getString(R.string.scanned_header, id.chipLabel()),
                12f,
                t.primary,
                true,
            )
        hdr.addView(badge, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val dismiss = Theme.text(this, getString(R.string.btn_close), 12f, t.onSurfaceVar, true)
        dismiss.setPadding(Theme.dp(this, 8f), Theme.dp(this, 2f), 0, Theme.dp(this, 2f))
        dismiss.setOnClickListener({ v ->
            scannedBox.visibility = View.GONE
            lastScanned = null
            stopReader()
        })
        hdr.addView(dismiss)
        val spec = Theme.text(this, id.summaryLine(), 14.5F, t.onSurface, true)
        spec.setTypeface(Theme.mono())
        spec.setPadding(0, Theme.dp(this, 8f), 0, Theme.dp(this, 2f))
        scannedBox.addView(spec)
        if (!id.note.isEmpty()) {
            scannedBox.addView(Theme.text(this, id.note, 12f, t.onSurfaceVar, false))
        }
        if (!lastScanHint.isNullOrEmpty()) {
            val hintTv = Theme.text(this, lastScanHint, 12f, t.onWarnCont, false)
            hintTv.setBackground(Theme.rounded(this, t.warnCont, 14f))
            hintTv.setPadding(
                Theme.dp(this, 12f),
                Theme.dp(this, 10f),
                Theme.dp(this, 12f),
                Theme.dp(this, 10f),
            )
            hintTv.setLineSpacing(Theme.dp(this, 2f).toFloat(), 1f)
            val hlp =
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
            hlp.topMargin = Theme.dp(this, 10f)
            scannedBox.addView(hintTv, hlp)
        }
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        val rLp =
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        rLp.topMargin = Theme.dp(this, 14f)
        scannedBox.addView(row, rLp)
        val save =
            Theme.pillButton(
                this,
                getString(R.string.btn_save_card),
                R.drawable.ic_check,
                t.primary,
                t.onPrimary,
                872415231,
                Runnable { startActivityForResult(DiyToolboxActivity.fromScan(this, id), 801) },
            )
        val sLp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        sLp.rightMargin = Theme.dp(this, 8f)
        row.addView(save, sLp)
        val emu =
            Theme.pillButton(
                this,
                getString(R.string.btn_emulate_now),
                R.drawable.ic_nfc,
                t.primaryCont,
                t.onPrimaryCont,
                Theme.withAlpha(t.primary, 38),
                Runnable { applyAccessCard(id) },
            )
        row.addView(emu, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    }

    protected override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        super.onActivityResult(request, result, data)
        if (request == 903 && result == RESULT_OK) pendingGuide = data?.action
        if (request == 801 && result == RESULT_OK) {
            lastScanned = null
            stopReader()
            scannedBox.visibility = View.GONE
            refreshUi()
        }
    }

    private fun onHeroAction() {
        if (backend.isActiveLocally()) {
            stopAccessEmulation()
        } else if (Card.diyToolboxActive) {
            Card.diyToolboxActive = false
            if (ce != null && service != null) {
                try {
                    ce?.removeAidsForService(service, "other")
                } catch (ignored: Throwable) {}
            }
            refreshUi()
        } else if (hceActive) {
            stopType4Hce()
            refreshUi()
        } else if (scanning) {
            stopReader()
            refreshUi()
        } else {
            startReader()
        }
    }

    private fun scheduledResume(now: java.time.ZonedDateTime): java.time.ZonedDateTime? =
        store.schedule().resumeAt(now, store.isScheduleEnabled(), NfcScheduler.overrideActive(this))

    private fun showStatusDetail() {
        if (nfc?.isEnabled == false && scheduledResume(java.time.ZonedDateTime.now()) != null) {
            openScreen(R.string.set_sec_schedule)
            return
        }
        if (WalletHce.active(this)) {
            val live = HceProfiles.list(this,null).filter { WalletHce.active(this,it.id) }
            val rows = live.map { it.name + "  ·  " + it.type + "\n" + WalletHce.aid(it.id) }
            Theme.dialog(this).setTitle(R.string.routes_title)
                .setItems(rows.toTypedArray()) { _,i ->
                    val p = live[i]
                    Theme.dialog(this).setTitle(p.name).setMessage(WalletHce.aid(p.id))
                        .setNegativeButton(android.R.string.cancel,null)
                        .setPositiveButton(R.string.btn_stop_emu) { _,_ -> WalletHce.disable(this,p.id) }.show()
                }
                .setNegativeButton(android.R.string.cancel,null)
                .setPositiveButton(R.string.routes_stop) { _,_ -> WalletHce.stopAll(this) }.show()
            return
        }
        val cap = backend.checkCapability()
        val engine = "Kotlin · Android JCA"
        if (cap == AccessBackend.Capability.READY) {
            showSnack(backend.apiFlavorLabel() + " \u00b7 " + engine)
        } else if (cap == AccessBackend.Capability.NO_PERMISSION) {
            showSnack(getString(R.string.hero_no_perm_sub))
        } else if (cap == AccessBackend.Capability.NFC_OFF) {
            showSnack(getString(R.string.hero_nfc_off_title))
        } else {
            showSnack(getString(R.string.hero_readonly_hint))
        }
    }

    private fun showRadioOff() {
        val now = java.time.ZonedDateTime.now()
        val end = scheduledResume(now)
        val scheduled = end != null
        val bg = if (scheduled) t.primaryCont else t.warnCont
        val fg = if (scheduled) t.onPrimaryCont else t.onWarnCont
        statusPill.setText(if (scheduled) R.string.off_window else R.string.status_nfc_off)
        statusPill.setTextColor(fg)
        statusPill.background = Theme.rounded(this, bg, 100f)
        heroCard.background = Expressive.light(this, bg)
        heroTitle.setText(if (scheduled) R.string.off_paused else R.string.hero_nfc_off_title)
        heroTitle.setTextColor(fg)
        heroSub.text = if (end == null) getString(R.string.hero_nfc_off_sub) else {
            val flags = android.text.format.DateUtils.FORMAT_SHOW_TIME or
                (if (now.toLocalDate() == end.toLocalDate()) 0 else android.text.format.DateUtils.FORMAT_SHOW_WEEKDAY)
            val time = android.text.format.DateUtils.formatDateTime(this, end.toInstant().toEpochMilli(), flags)
            getString(R.string.off_resume, time)
        }
        heroSub.setTextColor(fg)
        heroMeta.visibility = View.GONE
        heroPulse.setState(if (scheduled) PulseHeroView.Mode.IDLE else PulseHeroView.Mode.WARNING, fg)
        heroActions.addView(Theme.pillButton(this,
            getString(if (scheduled) R.string.off_override else R.string.btn_open_nfc),
            if (scheduled) R.drawable.ic_nfc else R.drawable.ic_settings, fg, bg, 587202559,
            Runnable {
                if (!scheduled) NfcPages.open(this)
                else if (NfcScheduler.temporaryOn(this)) Diagnostics.log(this, Diagnostics.Event.RADIO_OVERRIDE)
                else if (!backend.hasWriteSecureSettings()) AccessGuide.open(this, R.string.set_write_secure)
                else { refreshUi(); NfcPages.open(this) }
            }))
    }

    private fun refreshUi() {
        val cap = backend.checkCapability()
        val active: AccessIdentity? = backend.getActiveIdentity()
        val hideUid = store.isUidHidden()
        heroSub.visibility = View.VISIBLE
        heroActions.removeAllViews()
        heroMeta.setOnClickListener(null)
        heroMeta.setClickable(false)
        bannerBox.removeAllViews()
        bannerBox.visibility = View.GONE
        if (active != null) {
            val cStart = CardPalette[active.styleId].start
            val cAccent = CardPalette[active.styleId].accent
            statusPill.setText(getString(R.string.status_emulating))
            statusPill.setTextColor(Theme.blend(cStart, Color.BLACK, 0.4F))
            statusPill.setBackground(Theme.rounded(this, cAccent, 100f))
            heroCard.setBackground(Theme.rounded(this, Theme.blend(cStart, -16116718, 0.25F), 28f))
            heroTitle.setText(active.name)
            heroTitle.setTextColor(Color.WHITE)
            heroSub.setText(getString(R.string.hero_emu_sub))
            heroSub.setTextColor(-570425345)
            heroMeta.visibility = View.VISIBLE
            heroMeta.setText(active.uidDisplay(hideUid) + " \u00b7 " + active.chipLabel())
            heroMeta.setTextColor(cAccent)
            heroPulse.setState(PulseHeroView.Mode.EMULATING, cAccent)
            heroActions.addView(
                Theme.pillButton(
                    this,
                    getString(R.string.btn_stop_emu),
                    R.drawable.ic_stop,
                    cAccent,
                    Theme.blend(cStart, Color.BLACK, 0.45F),
                    855638016,
                    this::stopAccessEmulation,
                )
            )
        } else if (Card.diyToolboxActive) {
            statusPill.setText(getString(R.string.status_diy_toolbox))
            statusPill.setTextColor(t.onTertiaryCont)
            statusPill.setBackground(Theme.rounded(this, t.tertiaryCont, 100f))
            heroCard.setBackground(Theme.rounded(this, t.tertiaryCont, 28f))
            heroTitle.setText(getString(R.string.hero_diy_toolbox_title))
            heroTitle.setTextColor(t.onTertiaryCont)
            heroSub.setText("AID " + Card.DIY_TOOLBOX_AID)
            heroSub.setTextColor(Theme.withAlpha(t.onTertiaryCont, 210))
            heroMeta.visibility = View.GONE
            heroPulse.setState(PulseHeroView.Mode.EMULATING, t.onTertiaryCont)
            heroActions.addView(
                Theme.pillButton(
                    this,
                    getString(R.string.diy_toolbox_btn_hce_stop),
                    R.drawable.ic_stop,
                    t.onTertiaryCont,
                    t.tertiaryCont,
                    855638016,
                    this::onHeroAction,
                )
            )
        } else if (hceActive) {
            statusPill.setText(getString(R.string.status_type4))
            statusPill.setTextColor(t.onPrimaryCont)
            statusPill.setBackground(Theme.rounded(this, t.primaryCont, 100f))
            heroCard.setBackground(Theme.rounded(this, t.surfaceHigh, 28f))
            heroTitle.setText(getString(R.string.hero_type4_title))
            heroTitle.setTextColor(t.onSurface)
            heroSub.setText("APDU " + Card.commands + "  \u00b7  Reads " + Card.reads)
            heroSub.setTextColor(t.onSurfaceVar)
            heroMeta.visibility = View.VISIBLE
            heroMeta.setText("AID " + Type4.AID + " \u00b7 " + store.getNdefText())
            heroMeta.setTextColor(t.primary)
            heroPulse.setState(PulseHeroView.Mode.EMULATING, t.primary)
            heroActions.addView(
                Theme.pillButton(
                    this,
                    getString(R.string.btn_exit_test),
                    R.drawable.ic_stop,
                    t.primary,
                    t.onPrimary,
                    872415231,
                    this::onHeroAction,
                )
            )
        } else if (cap == AccessBackend.Capability.NFC_OFF) {
            showRadioOff()
        } else {
            statusPill.setText(
                when {
                    scanning -> getString(R.string.status_reading)
                    WalletHce.active(this) -> "HCE · " + WalletHce.count(this)
                    else -> getString(R.string.status_idle)
                }
            )
            statusPill.setTextColor((if (scanning) t.onPrimaryCont else t.onSurfaceVar))
            statusPill.setBackground(
                Theme.rounded(this, (if (scanning) t.primaryCont else t.surfaceHigh), 100f)
            )
            heroCard.setBackground(
                Expressive.light(this,if (scanning) t.tertiaryCont else t.primaryCont)
            )
            heroTitle.setText(
                getString(
                    (if (scanning) R.string.hero_scanning_title else R.string.hero_ready_title)
                )
            )
            heroTitle.setTextColor(if (scanning) t.onTertiaryCont else t.onPrimaryCont)
            heroSub.visibility = View.GONE
            heroSub.setTextColor((if (scanning) t.onPrimaryCont else t.onSurfaceVar))
            if (cap != AccessBackend.Capability.READY) {
                heroMeta.visibility = View.VISIBLE
                val permission = cap == AccessBackend.Capability.NO_PERMISSION
                heroMeta.setText(
                    getString(
                        (if (permission) R.string.uid_permission_hint
                        else R.string.hero_readonly_hint)
                    )
                )
                heroMeta.setTextColor((if (permission) t.primary else t.onSurfaceVar))
                if (permission)
                    heroMeta.setOnClickListener({ v ->
                        AccessGuide.open(this,R.string.set_write_secure)
                    })
            } else if (FieldMonitorSvc.running) {
                heroMeta.visibility = View.VISIBLE
                heroMeta.setText(getString(R.string.hero_auto_hint, store.getAutoRevertSeconds()))
                heroMeta.setTextColor((if (scanning) t.onPrimaryCont else t.primary))
            } else {
                heroMeta.visibility = View.GONE
            }
            heroPulse.setState(
                (if (scanning) PulseHeroView.Mode.SCANNING else PulseHeroView.Mode.IDLE),
                t.primary,
            )
            val primaryBtn =
                Theme.pillButton(
                    this,
                    getString((if (scanning) R.string.btn_stop_read else R.string.btn_start_read)),
                    (if (scanning) R.drawable.ic_stop else R.drawable.ic_nfc),
                    (if (scanning) t.surfaceLow else t.primary),
                    (if (scanning) t.onSurface else t.onPrimary),
                    (if (scanning) Theme.withAlpha(t.onSurface, 31) else 872415231),
                    this::onHeroAction,
                )
            val pLp =
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
            pLp.width = 0
            pLp.weight = 1f
            pLp.rightMargin = Theme.dp(this, 8f)
            heroActions.addView(primaryBtn, pLp)
            if (!scanning) {
                heroActions.addView(
                    Theme.pillButton(
                        this,
                        "APDU",
                        R.drawable.ic_code,
                        t.surfaceLow,
                        t.onSurface,
                        Theme.withAlpha(t.primary, 34),
                        Runnable { startActivity(Intent(this, ReaderToolboxActivity::class.java)) },
                    )
                )
            }
        }
        if (backend.checkTagLaunchState() == AccessBackend.TagLaunchState.DENIED) {
            bannerBox.visibility = View.VISIBLE
            bannerBox.setBackground(Theme.rounded(this, t.tertiaryCont, 20f))
            bannerBox.setPadding(
                Theme.dp(this, 16f),
                Theme.dp(this, 12f),
                Theme.dp(this, 14f),
                Theme.dp(this, 12f),
            )
            val bRow = LinearLayout(this)
            bRow.orientation = LinearLayout.HORIZONTAL
            bRow.gravity = Gravity.CENTER_VERTICAL
            bannerBox.addView(bRow)
            val bText = LinearLayout(this)
            bText.orientation = LinearLayout.VERTICAL
            bText.addView(
                Theme.text(
                    this,
                    getString(R.string.banner_launch_nfc_title),
                    13.5F,
                    t.onTertiaryCont,
                    true,
                )
            )
            bText.addView(
                Theme.text(
                    this,
                    getString(R.string.banner_launch_nfc_sub),
                    11.5F,
                    Theme.withAlpha(t.onTertiaryCont, 200),
                    false,
                )
            )
            bRow.addView(
                bText,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
            )
            val go = Theme.text(this, getString(R.string.btn_enable), 13f, t.tertiaryCont, true)
            go.setBackground(Theme.rippleRounded(this, t.onTertiaryCont, 587202559, 100f))
            go.setPadding(
                Theme.dp(this, 14f),
                Theme.dp(this, 7f),
                Theme.dp(this, 14f),
                Theme.dp(this, 7f),
            )
            go.setOnClickListener({ v -> AccessBackend.openLaunchViaNfcSettings(this) })
            bRow.addView(go)
        }
        renderWallet()
    }

    private fun addWalletCard() {
        Theme.dialog(this)
            .setTitle(R.string.btn_add_manual)
            .setItems(
                arrayOf(
                    getString(R.string.add_uid),
                    getString(R.string.apdu_hce),
                    getString(R.string.ndef_title),
                ),
                choose@{ dialog, which ->
                    if (which != 0) {
                        startActivity(
                            Intent(
                                this,
                                (if (which == 1) ApduActivity::class.java
                                else NdefActivity::class.java),
                            )
                        )
                        return@choose
                    }
                    startActivity(
                        Intent(this, DiyToolboxActivity::class.java).putExtra("new_card", true)
                    )
                },
            )
            .show()
    }

    private fun cardMenu(order: WalletOrder,face: CardFace,more: Boolean) {
        val uid = face.identity
        val id = face.id
        val options = mutableListOf(R.string.edit_data,R.string.detail_customize)
        if (more) {
            options.add(if (order.pinned(id)) R.string.unpin_card else R.string.top_card)
            options.add(if (uid == null) R.string.profile_copy else R.string.uid_copy)
            options.add(R.string.btn_delete)
        }
        Theme.dialog(this).setTitle(face.name)
            .setItems(options.map { getString(it) }.toTypedArray()) { _,i ->
                when (options[i]) {
                    R.string.edit_data -> if (uid == null) HceProfiles.Entry(id,face.name).open(this,false)
                        else startActivity(Intent(this,DiyToolboxActivity::class.java)
                            .putExtra(DiyToolboxActivity.EXTRA_CARD_ID,id))
                    R.string.detail_customize -> startActivity(Intent(this,FaceEditor::class.java).putExtra("face",id))
                    R.string.top_card,R.string.unpin_card -> { order.pin(id); renderWallet() }
                    R.string.uid_copy -> uid?.let { copyToClipboard("LuminTap UID",it.uidFormatted(),
                        getString(R.string.toast_uid_copied,it.uidFormatted())) }
                    R.string.profile_copy -> { HceProfiles.duplicate(this,id,face.name,face.protocol); renderWallet() }
                    R.string.btn_delete -> Theme.dialog(this).setTitle(R.string.btn_delete)
                        .setMessage(getString(R.string.detail_delete_confirm_msg,face.name))
                        .setNegativeButton(android.R.string.cancel,null)
                        .setPositiveButton(R.string.btn_delete) { _,_ ->
                            if (uid == null) HceProfiles.delete(this,id)
                            else if (backend.getActiveIdentity()?.sameHardware(uid) == true) {
                                showSnack(getString(R.string.peer_busy))
                                return@setPositiveButton
                            } else store.delete(id)
                            CardWidget.refresh(this)
                            refreshUi()
                        }.show()
                }
            }.show()
    }

    private fun renderWallet() {
        walletList.removeAllViews()
        val order = WalletOrder(this)
        val cards = order.cards
        val active: AccessIdentity? = backend.getActiveIdentity()
        val autoId = store.currentCardId()
        val hideUid = store.isUidHidden()
        val total = cards.size
        sectionCount.setText((if (total == 0) "" else getString(R.string.card_count_fmt, total)))
        sectionCount.setPadding(0, 0, Theme.dp(this, 12f), 0)
        if (total == 0) {
            val empty = LinearLayout(this)
            empty.orientation = LinearLayout.VERTICAL
            empty.gravity = Gravity.CENTER_HORIZONTAL
            empty.setBackground(Theme.roundedStroke(this, t.surfaceLow, t.outlineVar, 1f, 24f))
            empty.setPadding(
                Theme.dp(this, 24f),
                Theme.dp(this, 30f),
                Theme.dp(this, 24f),
                Theme.dp(this, 28f),
            )
            val iv = Theme.tintedIcon(this, R.drawable.ic_cat_card, Theme.withAlpha(t.primary, 180))
            empty.addView(iv, LinearLayout.LayoutParams(Theme.dp(this, 36f), Theme.dp(this, 36f)))
            val et = Theme.text(this, getString(R.string.empty_title), 16f, t.onSurface, true)
            et.setPadding(0, Theme.dp(this, 10f), 0, Theme.dp(this, 4f))
            empty.addView(et)
            walletList.addView(empty)
            return
        }
        for (face in cards) {
            val c = face.identity
            val isCurrent = if (c == null) WalletHce.active(this,face.id)
                else active?.sameHardware(c) == true
            val vcv = VirtualCardView(this,face,isCurrent,c?.id == autoId && c != null,hideUid,
                c != null && store.hasDiyToolboxProfile(c.id),
                Runnable { cardMenu(order,face,false) },null,
                c?.let { Runnable { copyToClipboard("LuminTap UID",it.uidFormatted(),
                    getString(R.string.toast_uid_copied,it.uidFormatted())) } },
                Runnable {
                    if (c == null) {
                        if (readerHeld) stopReader()
                        WalletHce.toggle(this,face.id)
                    } else if (isCurrent) stopAccessEmulation() else applyAccessCard(c)
                })
            order.bind(vcv,face,{ cardMenu(order,face,true) },::renderWallet)
            val lp =
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
            lp.bottomMargin = Theme.dp(this, 14f)
            walletList.addView(vcv, lp)
        }
    }

    private fun enableFgDispatch() {
        if (pages.current != 0 || !foregroundResumed || nfc?.isEnabled != true || readerHeld || hceActive) return
        if (
            lastScanned != null &&
                scannedBox.visibility == View.VISIBLE &&
                !backend.isActiveLocally() &&
                !Card.diyToolboxActive &&
                !scanning
        )
            holdResult()
        else claimForegroundTags()
    }

    private fun disableFgDispatch() {
        releaseForegroundTags()
    }

    private fun holdResult() {
        if (WalletHce.active(this) || readerHeld || hceActive || Card.diyToolboxActive || backend.isActiveLocally()) return
        val adapter = nfc ?: return
        disableFgDispatch()
        readerHeld =
            runCatching {
                    adapter.enableReaderMode(
                        this,
                        {},
                        scanFlags or NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK,
                        null,
                    )
                }
                .isSuccess
        if (!readerHeld) claimForegroundTags()
    }

    private val scanFlags =
        NfcAdapter.FLAG_READER_NFC_A or
            NfcAdapter.FLAG_READER_NFC_B or
            NfcAdapter.FLAG_READER_NFC_F or
            NfcAdapter.FLAG_READER_NFC_V or
            NfcAdapter.FLAG_READER_NO_PLATFORM_SOUNDS

    private fun releaseReader() {
        generation++
        scanning = false
        if (readerHeld) runCatching { nfc?.disableReaderMode(this) }
        readerHeld = false
    }

    private fun stopReader() {
        releaseReader()
        if (foregroundResumed && !hceActive) claimForegroundTags()
    }

    private fun stopType4Hce() {
        if (!hceActive) return
        hceActive = false
        Card.active = false
        if (ce != null && service != null) {
            try {
                ce?.removeAidsForService(service, "other")
            } catch (ignored: Throwable) {}
        }
    }

    private fun startReader() {
        stopType4Hce()
        disableFgDispatch()
        releaseReader()
        if (nfc?.isEnabled != true) {
            enableFgDispatch()
            refreshUi()
            return
        }
        val current = generation
        scanning = true
        readerHeld = true
        try {
            nfc?.enableReaderMode(
                this,
                { tag ->
                    runOnUiThread(
                        Runnable task@{
                            if (!scanning || generation != current) return@task
                            processTag(tag)
                        }
                    )
                },
                scanFlags,
                null,
            )
        } catch (error: RuntimeException) {
            stopReader()
            android.util.Log.w("LuminTap", "Cannot start NFC scan", error)
        }
        refreshUi()
    }

    private fun applyAccessCard(id: AccessIdentity) {
        if (nfcBusy || AccessGuide.blocked(this,backend)) return
        nfcBusy = true
        stopReader()
        stopType4Hce()
        lastScanned = null
        scannedBox.visibility = View.GONE
        showSnack(getString(R.string.toast_starting, id.name))
        nfcExec.execute(
            Runnable {
                val res = backend.apply(id)
                val tp: CardStore.DiyToolboxProfile? = store.getDiyToolboxProfile(id.id)
                if (res.ok && tp != null && ce != null && service != null) {
                    DiyProtocol.configure(tp.effectiveSectorKeys(), tp.payloads)
                    try {
                        ce?.registerAidsForService(
                            service,
                            "other",
                            Collections.singletonList(Card.DIY_TOOLBOX_AID),
                        )
                        Card.diyToolboxActive = true
                    } catch (ignored: Throwable) {}
                } else if (res.ok && Card.diyToolboxActive && ce != null && service != null) {
                    Card.diyToolboxActive = false
                    try {
                        ce?.removeAidsForService(service, "other")
                    } catch (ignored: Throwable) {}
                }
                runOnUiThread(
                    Runnable task@{
                        nfcBusy = false
                        if (isFinishing() || isDestroyed()) return@task
                        showSnack(res.message)
                        refreshUi()
                    }
                )
            }
        )
    }

    private fun stopAccessEmulation() {
        if (nfcBusy) return
        nfcBusy = true
        stopReader()
        stopType4Hce()
        showSnack(getString(R.string.toast_restoring))
        nfcExec.execute(
            Runnable {
                Card.diyToolboxActive = false
                if (ce != null && service != null) {
                    try {
                        ce?.removeAidsForService(service, "other")
                    } catch (ignored: Throwable) {}
                }
                val res = backend.stopAndRestore()
                runOnUiThread(
                    Runnable task@{
                        nfcBusy = false
                        if (isFinishing() || isDestroyed()) return@task
                        showSnack(res.message)
                        refreshUi()
                    }
                )
            }
        )
    }

    private fun startType4Hce() {
        if (WalletHce.active(this)) { showSnack(getString(R.string.peer_busy)); return }
        if (ce == null) {
            showSnack(getString(R.string.toast_type4_fail))
            return
        }
        if (!ready || nfc?.isEnabled != true || nfcBusy) return
        stopReader()
        val register: Runnable = Runnable task@{
            hceActive =
                ce?.registerAidsForService(
                    service,
                    "other",
                    Collections.singletonList(Type4.AID),
                ) == true
            if (!hceActive) {
                showSnack(getString(R.string.toast_type4_fail))
                refreshUi()
                return@task
            }
            Card.active = true
            showSnack(getString(R.string.toast_type4_on))
            refreshUi()
        }
        if (backend.isActiveLocally()) {
            nfcBusy = true
            nfcExec.execute(
                Runnable {
                    backend.stopAndRestore()
                    runOnUiThread(
                        Runnable {
                            nfcBusy = false
                            if (!isFinishing() && !isDestroyed()) register.run()
                        }
                    )
                }
            )
        } else {
            register.run()
        }
    }

    protected override fun onResume() {
        super.onResume()
        WalletHce.sync(this)
        foregroundResumed = true
        if (backend.isActiveLocally()) FieldEvents.refresh(this)
        if (backend.temporaryUntil() in 1L..android.os.SystemClock.elapsedRealtime())
            backend.expireTemporary(false)
        if (
            store.isAutoEnabled() &&
                !FieldMonitorSvc.running &&
                !FieldMonitorSvc.starting &&
                store.findById(store.currentCardId()) != null &&
                backend.checkCapability() == AccessBackend.Capability.READY
        ) {
            FieldMonitorSvc.start(this)
        }
        updateEyeIcon()
        refreshUi()
        refreshSettings()
        enableFgDispatch()
        openGuideTarget()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("tab",pages.current)
        super.onSaveInstanceState(outState)
    }

    @Deprecated("Back on Android 11–12")
    override fun onBackPressed() {
        if (pages.current != 0) pages.open(0) else super.onBackPressed()
    }

    protected override fun onPause() {
        pages.settle()
        foregroundResumed = false
        disableFgDispatch()
        stopReader()
        if (hceActive) stopType4Hce()
        super.onPause()
    }

    protected override fun onDestroy() {
        try {
            unregisterReceiver(stateRx)
        } catch (ignored: Throwable) {}
        nfcExec.shutdown()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START_TYPE4: String = "net.stellafield.lumintap.START_TYPE4"

        fun decodeNdef(m: NdefMessage?): String? {
            if (m == null || m.getRecords().size != 1) return null
            val r = m.getRecords()[0]
            val p = r.getPayload()
            if (
                r.getTnf().toInt() != 1 ||
                    !Arrays.equals(r.getType(), NdefRecord.RTD_TEXT) ||
                    p.size < 2
            )
                return null

            val start = 1 + ((p[0].toInt() and 63))
            if (start >= p.size) return null
            return String(
                p,
                start,
                p.size - start,
                (if (((p[0].toInt() and 128)) == 0) java.nio.charset.StandardCharsets.UTF_8
                else java.nio.charset.StandardCharsets.UTF_16),
            )
        }
    }
}
