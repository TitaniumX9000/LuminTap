package net.stellafield.lumintap

import android.app.Activity
import android.app.StatusBarManager
import android.app.role.RoleManager
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast

class SettingsActivity : PanelHost() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        installDetail(savedInstanceState)
    }

    companion object { const val EXTRA_SCREEN = "settings_screen" }
}

// The root tabs share a window. Detail screens still own their activity lifecycle.
abstract class PanelHost : LocalActivity() {
    private var screen: Int = 0
    internal lateinit var t: Theme
    internal lateinit var backend: AccessBackend
    internal lateinit var store: CardStore
    internal lateinit var content: LinearLayout
    private val stateRx: BroadcastReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                val changes = AppState.changes(i)
                if (changes == AppState.SESSION && screen != R.string.automation &&
                    screen != R.string.diagnostics && screen != R.string.set_auto_toggle) return
                if (this@PanelHost::content.isInitialized) render()
            }
        }

    protected override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        t = Theme.of(this)
        Theme.applyEdgeToEdge(this, t)
        backend = AccessBackend(this)
        store = CardStore(this)
    }

    private var detail = false
    protected fun installDetail(savedInstanceState: Bundle?) {
        detail = true
        if (savedInstanceState == null) focusTarget = intent.getIntExtra(AccessGuide.TARGET,0)
        setContentView(createPanel(intent.getIntExtra(SettingsActivity.EXTRA_SCREEN, R.string.settings_title)))
        val filter = IntentFilter(AppState.ACTION)
        if (Build.VERSION.SDK_INT >= 33)
            registerReceiver(stateRx, filter, Context.RECEIVER_NOT_EXPORTED)
        else registerReceiver(stateRx, filter)
    }

    protected fun createPanel(title: Int): View {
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
            Theme.dp(this, 12f),
        )
        page.addView(
            bar,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )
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
        if (!detail) back.visibility = View.GONE
        bar.addView(Theme.text(this, getString(title), 29f, t.onSurface, true))
        val scroll = ScrollView(this)
        scroll.setVerticalScrollBarEnabled(false)
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(
            Theme.dp(this, 18f),
            Theme.dp(this, 4f),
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
                Theme.dp(this, 4f),
                Theme.dp(this, 18f),
                insets.getSystemWindowInsetBottom() + Theme.dp(this, if (!detail) 96 else 36),
            )
            insets
        })
        val body = LinearLayout(this)
        body.orientation = LinearLayout.VERTICAL
        root.addView(body)
        if (!detail && title == R.string.studio) {
            // Studio has no live state. Build once without changing the Settings render target.
            val previous = if (this::content.isInitialized) content else null
            content = body
            renderStudio()
            if (previous != null) content = previous
        } else {
            content = body
            screen = title
            if (!detail) render()
        }
        return page
    }

    protected fun refreshSettings() {
        if (screen == R.string.settings_title) render()
    }

    protected override fun onResume() {
        super.onResume()
        if (detail && this::content.isInitialized) render()
    }

    protected override fun onDestroy() {
        if (detail) try {
            unregisterReceiver(stateRx)
        } catch (ignored: Throwable) {}
        super.onDestroy()
    }

    internal fun render() {
        content.removeAllViews()
        if (screen == R.string.studio) renderStudio()
        else if (screen == R.string.automation) automationPage()
        else if (screen == R.string.diagnostics) diagnostics()
        else if (screen == R.string.permissions_title) renderPermissions()
        else if (screen == R.string.set_sec_about) renderAbout()
        else if (screen == R.string.set_sec_tools) renderTools()
        else if (screen == R.string.set_sec_quick) renderQuick()
        else if (screen == R.string.set_auto_toggle) renderAuto()
        else if (screen == R.string.set_sec_schedule) renderSchedule() else renderMain()
    }

    internal fun openScreen(title: Int) {
        startActivity(Intent(this, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_SCREEN, title))
    }

    internal fun notificationsAllowed(): Boolean {
        return getSystemService(android.app.NotificationManager::class.java)
            .areNotificationsEnabled()
    }

    internal fun version(): String {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName.orEmpty()
        } catch (ignored: PackageManager.NameNotFoundException) {
            return "\u2014"
        }
    }

    internal var peer: PeerCheck? = null

    override fun onPause() {
        peer?.stop()
        super.onPause()
    }

    internal var focusTarget = 0

    private var checkingUpdate: Boolean = false

    internal fun checkUpdate(installed: String) {
        if (checkingUpdate) return
        checkingUpdate = true
        toast(getString(R.string.update_wait))
        Thread(
                Runnable {
                    var tag: String? = null
                    var problem = ""
                    var http: java.net.HttpURLConnection? = null
                    try {
                        http =
                            java.net
                                .URL(
                                    "https://api.github.com/repos/TitaniumX9000/LuminTap/releases/latest"
                                )
                                .openConnection() as java.net.HttpURLConnection
                        http.setRequestProperty("User-Agent", "LuminTap/" + installed)
                        http.setRequestProperty("Accept", "application/vnd.github+json")
                        http.setConnectTimeout(8000)
                        http.setReadTimeout(8000)
                        val status = http.getResponseCode()
                        problem = "API \u00b7 HTTP " + status
                        if (status == 200) {
                            android.util
                                .JsonReader(
                                    java.io.InputStreamReader(
                                        http.getInputStream(),
                                        java.nio.charset.StandardCharsets.UTF_8,
                                    )
                                )
                                .use { reader ->
                                    reader.beginObject()
                                    while (reader.hasNext()) {
                                        if (("tag_name" == reader.nextName())) {
                                            val candidate = reader.nextString()
                                            try {
                                                ReleaseVersion.compareVersions(candidate, installed)
                                                tag = candidate
                                            } catch (bad: IllegalArgumentException) {
                                                problem = "Version \u00b7 " + candidate
                                            }
                                            break
                                        }
                                        reader.skipValue()
                                    }
                                }
                        }
                    } catch (failure: Exception) {
                        problem = "API \u00b7 " + failure.javaClass.simpleName
                        tag = null
                    } finally {
                        if (http != null) http.disconnect()
                    }
                    if (tag == null) {
                        var redirect: java.net.HttpURLConnection? = null
                        try {
                            val base = "https://github.com/TitaniumX9000/LuminTap/releases/"
                            redirect =
                                java.net.URL(base + "latest").openConnection()
                                    as java.net.HttpURLConnection
                            redirect.setInstanceFollowRedirects(false)
                            redirect.setConnectTimeout(8000)
                            redirect.setReadTimeout(8000)
                            val code = redirect.getResponseCode()
                            problem += "\nGitHub \u00b7 HTTP " + code
                            val location: String? = redirect.getHeaderField("Location")
                            if (
                                code >= 300 &&
                                    code < 400 &&
                                    location != null &&
                                    location.startsWith(base + "tag/")
                            ) {
                                val candidate = location.substring((base + "tag/").length)
                                try {
                                    ReleaseVersion.compareVersions(candidate, installed)
                                    tag = candidate
                                } catch (bad: IllegalArgumentException) {
                                    problem += "\nVersion \u00b7 " + candidate
                                }
                            }
                        } catch (failure: Exception) {
                            problem += "\nGitHub \u00b7 " + failure.javaClass.simpleName
                            tag = null
                        } finally {
                            if (redirect != null) redirect.disconnect()
                        }
                    }
                    val latest: String? = tag
                    val diagnostic = problem
                    runOnUiThread(
                        Runnable task@{
                            checkingUpdate = false
                            if (isFinishing() || isDestroyed()) return@task
                            val title =
                                (if (latest == null) R.string.update_failed
                                else
                                    (if (ReleaseVersion.compareVersions(latest, installed) > 0)
                                        R.string.update_found
                                    else R.string.update_current))
                            val result =
                                Theme.dialog(this)
                                    .setTitle(title)
                                    .setMessage(
                                        (if (latest == null)
                                            getString(
                                                (if (diagnostic.contains("UnknownHostException"))
                                                    R.string.update_dns
                                                else R.string.update_retry)
                                            )
                                        else getString(R.string.update_versions, installed, latest))
                                    )
                                    .setNegativeButton(android.R.string.cancel, null)
                                    .setPositiveButton(
                                        R.string.release_page,
                                        { d, w ->
                                            openProject(
                                                (if (latest == null) "releases"
                                                else "releases/tag/" + latest.trim())
                                            )
                                        },
                                    )
                            if (latest == null)
                                result.setNeutralButton(
                                    R.string.btn_go_settings,
                                    { d, w ->
                                        val details =
                                            Intent(
                                                android.provider.Settings
                                                    .ACTION_APPLICATION_DETAILS_SETTINGS,
                                                android.net.Uri.parse("package:" + getPackageName()),
                                            )
                                        try {
                                            startActivity(details)
                                        } catch (e: android.content.ActivityNotFoundException) {
                                            toast(getString(R.string.toast_no_settings_page))
                                        }
                                    },
                                )
                            result.show()
                        }
                    )
                },
                "GitHubRelease",
            )
            .start()
    }

    internal fun openProject(page: String) {
        val url = "https://github.com/TitaniumX9000/LuminTap/" + page
        try {
            startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)))
        } catch (e: Exception) {
            copy("GitHub", url)
            toast(getString(R.string.link_copied))
        }
    }

    internal fun showImportDialog(contents: String = "") {
        val input = EditText(this)
        input.setText(contents)
        input.setHint(getString(R.string.toast_import_hint))
        input.setMinLines(4)
        input.setTextSize(13f)
        input.setTypeface(Theme.mono())
        input.setPadding(
            Theme.dp(this, 18f),
            Theme.dp(this, 14f),
            Theme.dp(this, 18f),
            Theme.dp(this, 14f),
        )
        Theme.dialog(this)
            .setTitle(getString(R.string.toast_import_title))
            .setNeutralButton(R.string.backup_open) { _, _ ->
                startActivityForResult(
                    Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("*/*")
                        .putExtra(
                            Intent.EXTRA_MIME_TYPES,
                            arrayOf("application/json", "text/plain", "application/octet-stream"),
                        ),
                    OPEN_BACKUP,
                )
            }
            .setView(input)
            .setPositiveButton(
                getString(R.string.btn_save),
                { d, w ->
                    val n = store.importJson(input.getText().toString())
                    if (n < 0) toast(getString(R.string.toast_import_err))
                    else {
                        toast(getString(R.string.toast_import_ok, n))
                        AppState.publish(this)
                        render()
                    }
                },
            )
            .setNegativeButton(getString(R.string.btn_cancel), null)
            .show()
    }

    internal fun isWalletRoleHeld(): Boolean {
        if (Build.VERSION.SDK_INT >= 35) {
            val rm: RoleManager? = getSystemService(RoleManager::class.java)
            return rm != null &&
                rm.isRoleAvailable(RoleManager.ROLE_WALLET) &&
                rm.isRoleHeld(RoleManager.ROLE_WALLET)
        }
        return false
    }

    internal fun requestWalletRole() {
        if (Build.VERSION.SDK_INT >= 35) {
            val rm: RoleManager? = getSystemService(RoleManager::class.java)
            if (
                rm != null &&
                    rm.isRoleAvailable(RoleManager.ROLE_WALLET) &&
                    !rm.isRoleHeld(RoleManager.ROLE_WALLET)
            ) {
                try {
                    startActivityForResult(
                        rm.createRequestRoleIntent(RoleManager.ROLE_WALLET),
                        4001,
                    )
                    return
                } catch (ignored: Exception) {}
            }
        }
        try {
            startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
        } catch (ignored: Exception) {
            NfcPages.open(this)
        }
    }

    internal fun addQsTile() {
        if (Build.VERSION.SDK_INT >= 33) {
            getSystemService(StatusBarManager::class.java)
                .requestAddTileService(
                    ComponentName(this, Quick::class.java),
                    "LuminTap",
                    Icon.createWithResource(this, R.drawable.ic_tile),
                    getMainExecutor(),
                    { r ->
                        toast(
                            getString(
                                (if (r == 1 || r == 2) R.string.toast_tile_ready
                                else R.string.toast_tile_manual)
                            )
                        )
                    },
                )
        } else {
            toast(getString(R.string.toast_tile_manual))
        }
    }

    protected override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        if (req == 4201 || req == 4202) {
            if (res == RESULT_OK) data?.data?.let { WalletVault(this).password(it,req == 4201) }
            return
        }
        if (req == OPEN_BACKUP || req == SAVE_BACKUP) {
            if (res != RESULT_OK) return
            val uri = data?.data ?: return
            val snapshot = if (req == SAVE_BACKUP) store.exportJson() else null
            Thread {
                    val result = runCatching {
                        if (snapshot != null) {
                            requireNotNull(contentResolver.openOutputStream(uri, "wt"))
                                .bufferedWriter()
                                .use { it.write(snapshot) }
                            null
                        } else {
                            requireNotNull(contentResolver.openInputStream(uri))
                                .bufferedReader()
                                .use { reader ->
                                    val chars = CharArray(8192)
                                    val text = StringBuilder()
                                    while (true) {
                                        val n = reader.read(chars)
                                        if (n < 0) break
                                        require(text.length + n <= 1048576)
                                        text.append(chars, 0, n)
                                    }
                                    text.toString().removePrefix("\uFEFF")
                                }
                        }
                    }
                    runOnUiThread {
                        if (!isFinishing && !isDestroyed)
                            result.fold(
                                onSuccess = { text ->
                                    if (text == null) toast(getString(R.string.dump_done))
                                    else showImportDialog(text)
                                },
                                onFailure = {
                                    toast(
                                        getString(
                                            if (snapshot == null) R.string.backup_read_error
                                            else R.string.dump_failed
                                        )
                                    )
                                },
                            )
                    }
                }
                .start()
            return
        }
        if (req == 4001) {
            toast(
                getString(
                    (if (isWalletRoleHeld()) R.string.toast_wallet_set
                    else R.string.toast_wallet_unchanged)
                )
            )
            render()
        }
    }

    internal fun copy(label: String, text: String) {
        val cm: ClipboardManager? = getSystemService(ClipboardManager::class.java)
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    internal fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    companion object {

        fun offerTagLaunch(
            activity: android.app.Activity,
            backend: AccessBackend,
            refresh: Runnable,
        ) {
            Theme.dialog(activity)
                .setTitle(R.string.dialog_launch_nfc_title)
                .setMessage(R.string.launch_register_info)
                .setNegativeButton(R.string.btn_not_now, null)
                .setPositiveButton(
                    R.string.launch_register,
                    { dialog, which ->
                        val ok = backend.registerTagLaunch()
                        android.widget.Toast.makeText(
                                activity,
                                (if (ok) R.string.launch_registered
                                else R.string.set_launch_nfc_sub),
                                android.widget.Toast.LENGTH_LONG,
                            )
                            .show()
                        refresh.run()
                    },
                )
                .show()
        }
    }
}

internal const val SAVE_BACKUP = 4101
private const val OPEN_BACKUP = 4102
