package net.stellafield.lumintap

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.text.InputFilter
import android.text.InputType
import android.view.*
import android.widget.*

class PairActivity : LocalActivity() {
    private var job: LocalPairing? = null
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val revoke = intent.getBooleanExtra(AccessOptions.REVOKE,false)
        val t = Theme.of(this)
        Theme.applyEdgeToEdge(this,t)
        fun dp(n: Int) = Theme.dp(this,n)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(t.bg)
            setOnApplyWindowInsetsListener { v, insets ->
                val safe = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
                v.setPadding(dp(20)+safe.left,dp(14)+safe.top,dp(20)+safe.right,dp(24)+safe.bottom)
                insets
            }
        }
        val scroll = ScrollView(this).apply { isFillViewport = true; addView(content) }
        setContentView(scroll)
        fun add(v: View, gap: Int = 10) {
            content.addView(v,LinearLayout.LayoutParams(-1,-2).apply { topMargin = dp(gap) })
        }
        fun hint(id: Int) = add(Theme.text(this,getString(id),15f,t.onSurfaceVar,false))
        fun field(id: Int, code: Boolean = false): EditText {
            val box = EditText(this)
            val label = Theme.text(this,getString(id),14f,t.primary,true)
            box.id = View.generateViewId()
            label.labelFor = box.id
            add(label,16)
            box.inputType = InputType.TYPE_CLASS_NUMBER or (if (code) InputType.TYPE_NUMBER_VARIATION_PASSWORD else 0)
            box.filters = arrayOf(InputFilter.LengthFilter(if (code) 6 else 5))
            box.isSaveEnabled = false
            box.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            box.background = Theme.rounded(this,t.surface,16f)
            box.setPadding(dp(16),dp(12),dp(16),dp(12))
            box.setTextColor(t.onSurface)
            box.typeface = Theme.mono()
            box.setSingleLine()
            add(box,5)
            return box
        }
        val back = Theme.iconCircleButton(this,R.drawable.ic_back,t.surfaceHigh,t.onSurface,46,
            getString(android.R.string.cancel),this::finish)
        content.addView(back)
        add(Theme.text(this,getString(R.string.pair_title),30f,t.onSurface,true))
        hint(R.string.pair_intro)
        add(Theme.pillButton(this,getString(R.string.pair_settings),R.drawable.ic_settings,t.primaryCont,
            t.onPrimaryCont,0x22ffffff,Runnable {
                runCatching {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT))
                }.onFailure { Toast.makeText(this,R.string.ui_no_page,Toast.LENGTH_LONG).show() }
            }))
        hint(R.string.pair_step)
        val connection = field(R.string.pair_connect_port)
        val pairing = field(R.string.pair_pair_port)
        val code = field(R.string.pair_code,true)
        hint(R.string.pair_detail)
        val status = Theme.text(this,"",15f,t.primary,true)
        status.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        add(status)
        val action = Theme.pillButton(this,getString(if (revoke) R.string.access_pair_revoke else R.string.pair_action),R.drawable.ic_shield,
            t.primary,t.onPrimary,0x22ffffff,null)
        add(action)
        action.setOnClickListener {
            if (job != null) return@setOnClickListener
            val port = connection.text.toString().toIntOrNull() ?: 0
            val pairPort = pairing.text.toString().toIntOrNull() ?: 0
            if (port !in 1024..65535 || pairPort !in 1024..65535 || port == pairPort || code.length() != 6) {
                status.setText(R.string.pair_invalid)
                return@setOnClickListener
            }
            val digits = code.text.toString().toByteArray()
            code.text.clear()
            val current = LocalPairing(applicationContext,revoke)
            job = current
            action.isEnabled = false
            status.setText(R.string.grant_busy)
            Thread {
                val ok = runCatching { current.run(port,pairPort,digits) }.getOrDefault(false)
                runOnUiThread {
                    if (isDestroyed || isFinishing) return@runOnUiThread
                    job = null
                    action.isEnabled = !ok
                    if (ok) action.visibility = View.GONE
                    status.setText(when {
                        ok -> if (revoke) R.string.access_pair_done else R.string.pair_finish
                        current.paired -> if (revoke) R.string.access_pair_fail else R.string.pair_connected
                        else -> R.string.pair_failed
                    })
                    scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
                }
            }.start()
        }
    }

    override fun onDestroy() {
        job?.cancel()
        super.onDestroy()
    }
}
