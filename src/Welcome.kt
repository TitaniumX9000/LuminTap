package net.stellafield.lumintap

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.nfc.NfcAdapter
import android.os.*
import android.provider.Settings
import android.view.*
import android.view.animation.OvershootInterpolator
import android.widget.*

class Welcome : LocalActivity() {
    private lateinit var t: Theme
    private lateinit var backend: AccessBackend
    private lateinit var layout: LinearLayout
    private var page = 0
    private var replay = false
    private var snapshot = ""
    private val stateRx =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                refreshIfChanged()
            }
        }
    private val widthAll = ViewGroup.LayoutParams.MATCH_PARENT
    private val natural = ViewGroup.LayoutParams.WRAP_CONTENT
    private fun dp(n: Int) = Theme.dp(this,n)
    private fun lp(top: Int = 0) = LinearLayout.LayoutParams(widthAll,natural).apply { topMargin = dp(top) }
    private fun label(id: Int, size: Float, color: Int = t.onSurface, bold: Boolean = false) =
        Theme.text(this, getString(id), size, color, bold)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        t = Theme.of(this)
        backend = AccessBackend(this)
        Theme.applyEdgeToEdge(this,t)
        replay = intent.getBooleanExtra("replay",false)
        page = savedInstanceState?.getInt("page") ?: 0
        layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(t.bg)
            setOnApplyWindowInsetsListener { v, insets ->
                val s = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                val side = maxOf(dp(22), (resources.displayMetrics.widthPixels - dp(540)) / 2)
                v.setPadding(s.left + side,s.top + dp(8),s.right + side,s.bottom + dp(16))
                insets
            }
        }
        setContentView(layout)
        showPage(false)
    }

    private fun notificationOk() = getSystemService(NotificationManager::class.java)?.areNotificationsEnabled() == true
    private fun state() = listOf(backend.checkCapability(), backend.hasWriteSecureSettings(),
        notificationOk(), NfcScheduler.canScheduleExactAlarms(this)).joinToString()

    private fun refreshIfChanged() {
        if (state() != snapshot) showPage(false)
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter(AppState.ACTION)
        if (Build.VERSION.SDK_INT >= 33)
            registerReceiver(stateRx, filter, Context.RECEIVER_NOT_EXPORTED)
        else registerReceiver(stateRx, filter)
    }

    override fun onStop() {
        unregisterReceiver(stateRx)
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        refreshIfChanged()
    }

    override fun onSaveInstanceState(out: Bundle) {
        out.putInt("page",page)
        super.onSaveInstanceState(out)
    }

    @Deprecated("Legacy navigation for API 30")
    override fun onBackPressed() {
        if (page > 0) {
            page--
            showPage(true)
        } else complete()
    }

    private fun complete(action: String = "") {
        getSharedPreferences("ui",0).edit().putBoolean("welcome_done",true).apply()
        if (replay && action.isNotEmpty()) {
            startActivity(Intent(this, Home::class.java).setAction(action)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        } else if (!replay) setResult(RESULT_OK,Intent().setAction(action))
        finish()
    }

    private fun showPage(animate: Boolean) {
        snapshot = state()
        layout.removeAllViews()
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        layout.addView(header,lp())
        if (page > 0) header.addView(Theme.iconCircleButton(this,R.drawable.ic_back,t.surfaceHigh,
            t.onSurface,44,getString(android.R.string.cancel),Runnable { page--; showPage(true) }))
        else header.addView(Theme.text(this,"LuminTap",19f,t.onSurface,true))
        header.addView(Space(this),LinearLayout.LayoutParams(0,1,1f))
        if (page != 3) header.addView(Theme.pillButton(this,getString(R.string.guide_skip),0,
            t.surfaceLow,t.primary,Theme.withAlpha(t.primary,28),Runnable { complete() }))

        val scroll = ScrollView(this).apply { isFillViewport = true; isVerticalScrollBarEnabled = false }
        layout.addView(scroll,LinearLayout.LayoutParams(widthAll,0,1f))
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL }
        scroll.addView(body)
        val tall = page == 0 || page == 3
        val art = WelcomeArt(this,page)
        val height = (resources.configuration.screenHeightDp * if (tall) .34f else .19f)
            .toInt().coerceIn(86,if (tall) 240 else 158)
        body.addView(art,LinearLayout.LayoutParams(widthAll,dp(height)).apply { topMargin=dp(8) })
        val heading = label(intArrayOf(R.string.welcome,R.string.guide_device,R.string.guide_auth,R.string.guide_done)[page],
            if (tall) 40f else 32f, t.onSurface,true).apply {
                typeface = Typeface.create("sans-serif",Typeface.BOLD)
                letterSpacing = -.04f
                setLineSpacing(0f,.96f)
                isAccessibilityHeading = true
            }
        body.addView(heading,lp(16))
        val sub = label(intArrayOf(R.string.guide_intro,R.string.guide_device_hint,R.string.guide_auth_hint,
            R.string.guide_end)[page],16f,t.onSurfaceVar)
        sub.setLineSpacing(dp(3).toFloat(),1f)
        body.addView(sub,lp(9))
        body.addView(Space(this),lp(16))

        fun item(icon: Int, title: Int, desc: String, done: Boolean, first: Boolean, last: Boolean, click: (() -> Unit)? = null) {
            val row = LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16),dp(13),dp(16),dp(13))
                val top = if (first) 26 else 5
                val bottom = if (last) 26 else 5
                background = Expressive.shape(this@Welcome,t.surface,top,top,bottom,bottom)
                if (click != null) {
                    setOnClickListener { click() }
                    Expressive.press(this)
                }
            }
            fun iconView(res: Int) = Theme.tintedIcon(this, res, t.primary)
            row.addView(iconView(icon),LinearLayout.LayoutParams(dp(23),dp(23)))
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            col.addView(label(title,16f,t.onSurface,true))
            col.addView(Theme.text(this,desc,13f,t.onSurfaceVar,false))
            row.addView(col,LinearLayout.LayoutParams(0,natural,1f).apply { marginStart=dp(14);marginEnd=dp(6) })
            if (done || click != null) row.addView(iconView(if (done) R.drawable.ic_check else R.drawable.ic_chevron),
                LinearLayout.LayoutParams(dp(20),dp(20)))
            body.addView(row,lp(3))
        }
        if (page == 1) {
            val nfc = NfcAdapter.getDefaultAdapter(this)
            val hce = packageManager.hasSystemFeature(PackageManager.FEATURE_NFC_HOST_CARD_EMULATION)
            val uid = backend.getEmulateArity() > 0
            item(R.drawable.ic_nfc,R.string.guide_reader,when {
                nfc == null -> getString(R.string.diag_no)
                nfc.isEnabled -> getString(R.string.diag_yes)
                else -> getString(R.string.hero_nfc_off_title)
            },nfc?.isEnabled == true,true,false) { NfcPages.open(this) }
            item(R.drawable.ic_code,R.string.guide_hce,getString(if (hce) R.string.diag_yes else R.string.diag_no),hce,false,false)
            val ready = backend.checkCapability() == AccessBackend.Capability.READY
            val reason = when {
                ready -> R.string.uid_ready
                !uid -> R.string.uid_missing
                !backend.hasWriteSecureSettings() -> R.string.uid_pending
                else -> R.string.uid_off
            }
            item(R.drawable.ic_cat_card,R.string.guide_uid,getString(reason),ready,false,true,
                if (uid && !backend.hasWriteSecureSettings()) ({ page = 2; showPage(true) }) else null)
            body.addView(Theme.text(this, Build.MODEL + " · Android " + Build.VERSION.RELEASE,12f,t.primary,true),lp(12))
        }
        if (page == 2) {
            body.addView(AccessOptions.panel(this,backend,false,true) { showPage(false) },lp(3))
            item(R.drawable.ic_bell,R.string.set_notif,getString(R.string.guide_notify_sub),notificationOk(),false,false) {
                if (Build.VERSION.SDK_INT >= 33 && !notificationOk())
                    requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),30)
                else startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,packageName))
            }
            item(R.drawable.ic_restore,R.string.feature_exact,getString(R.string.guide_alarm_sub),
                NfcScheduler.canScheduleExactAlarms(this),false,true) { NfcScheduler.openExactAlarmSettings(this) }
        }
        if (page == 3) {
            item(R.drawable.ic_nfc,R.string.guide_scan,getString(R.string.guide_reader),false,true,false) { complete(SCAN) }
            item(R.drawable.ic_code,R.string.studio,getString(R.string.studio_label),false,false,true) { complete(STUDIO) }
        }
        val dots = LinearLayout(this).apply { gravity = Gravity.CENTER }
        repeat(4) { i ->
            dots.addView(View(this).apply { background = Theme.rounded(this@Welcome,
                if (i == page) t.primary else t.outlineVar,8f) },
                LinearLayout.LayoutParams(dp(if (i == page) 30 else 8),dp(8)).apply { marginEnd=dp(6) })
        }
        layout.addView(dots,LinearLayout.LayoutParams(widthAll,dp(40)))
        val next = intArrayOf(R.string.guide_start,R.string.guide_next,R.string.guide_next,R.string.guide_wallet)[page]
        layout.addView(Theme.pillButton(this,getString(next),if (page == 3) R.drawable.ic_wallet else R.drawable.ic_chevron,
            t.primary,t.onPrimary,0x33ffffff,Runnable {
                if (page == 3) complete() else { page++; showPage(true) }
            }),LinearLayout.LayoutParams(widthAll,dp(58)))
        if (animate) {
            art.scaleX=.72f;art.scaleY=.72f;art.rotation=-15f
            art.animate().scaleX(1f).scaleY(1f).rotation(0f).setDuration(430).setInterpolator(OvershootInterpolator(1.15f)).start()
            body.alpha=0f;body.translationY=dp(10).toFloat()
            body.animate().alpha(1f).translationY(0f).setDuration(210).start()
        }
    }

    companion object {
        const val SCAN = "guide.scan"
        const val STUDIO = "guide.studio"
        fun needed(ctx: Context) = !ctx.getSharedPreferences("ui",0).getBoolean("welcome_done",false)
    }
}
