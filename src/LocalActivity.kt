package net.stellafield.lumintap

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import java.util.Locale

abstract class LocalActivity : Activity() {
    private var applied = ""

    private fun language(ctx: Context): String =
        if (Build.VERSION.SDK_INT >= 33)
            ctx.getSystemService(LocaleManager::class.java)?.applicationLocales?.takeUnless { it.isEmpty }?.get(0)?.language.orEmpty()
        else ctx.getSharedPreferences("ui", 0).getString("language", "").orEmpty()

    private var appliedTheme = 0
    private fun themeChoice(ctx: Context) =
        ctx.getSharedPreferences("ui",0).getInt("theme_mode",0).coerceIn(0,2)

    override fun attachBaseContext(base: Context) {
        applied = language(base)
        appliedTheme = themeChoice(base)
        val customLanguage = Build.VERSION.SDK_INT < 33 && applied.isNotEmpty()
        if (!customLanguage && appliedTheme == 0) {
            super.attachBaseContext(base)
            return
        }
        // Only override the night bits. Leave system locale, orientation and font scale live.
        val config = Configuration()
        if (customLanguage) config.setLocale(Locale.forLanguageTag(applied))
        if (appliedTheme != 0) config.uiMode = if (appliedTheme == 1)
            Configuration.UI_MODE_NIGHT_NO else Configuration.UI_MODE_NIGHT_YES
        super.attachBaseContext(base.createConfigurationContext(config))
    }

    override fun onResume() {
        super.onResume()
        if (appliedTheme != themeChoice(this) ||
            (Build.VERSION.SDK_INT < 33 && applied != language(this))) recreate()
    }

    private fun themes() = arrayOf(getString(R.string.theme_system),
        getString(R.string.theme_light),getString(R.string.theme_dark))

    protected fun themeName(): String {
        val systemDark = applicationContext.resources.configuration.uiMode and
            Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        // Android's expanded dark theme can override even an explicit light theme.
        val inverted = appliedTheme == 1 && systemDark && runCatching {
            android.provider.Settings.Secure.getInt(contentResolver,
                "accessibility_force_invert_color_enabled",0) == 1
        }.getOrDefault(false)
        return if (inverted) getString(R.string.theme_inverted) else themes()[appliedTheme]
    }

    protected fun chooseTheme() {
        Theme.dialog(this).setTitle(R.string.theme_mode)
            .setSingleChoiceItems(themes(),appliedTheme) { dialog,i ->
                dialog.dismiss()
                if (i != appliedTheme) {
                    getSharedPreferences("ui",0).edit().putInt("theme_mode",i).apply()
                    recreate()
                }
            }.show()
    }

    private fun choices() = arrayOf(getString(R.string.language_default), "English", "中文")
    private val codes = listOf("", "en", "zh")
    protected fun languageName() = choices()[codes.indexOf(language(this)).coerceAtLeast(0)]

    protected fun chooseLanguage() {
        Theme.dialog(this).setTitle(R.string.language)
            .setSingleChoiceItems(choices(), codes.indexOf(language(this))) { dialog, i ->
                dialog.dismiss()
                if (Build.VERSION.SDK_INT >= 33) {
                    getSystemService(LocaleManager::class.java)?.applicationLocales =
                        LocaleList.forLanguageTags(codes[i])
                } else if (applied != codes[i]) {
                    getSharedPreferences("ui", 0).edit().putString("language", codes[i]).apply()
                    recreate()
                }
            }.show()
    }
}
