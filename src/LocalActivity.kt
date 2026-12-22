package net.stellafield.lumintap

import android.app.Activity
import android.app.AlertDialog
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

    override fun attachBaseContext(base: Context) {
        applied = language(base)
        super.attachBaseContext(if (Build.VERSION.SDK_INT >= 33 || applied.isEmpty()) base
            else base.createConfigurationContext(Configuration().apply {
                setLocale(Locale.forLanguageTag(applied))
            }))
    }

    override fun onResume() {
        super.onResume()
        if (Build.VERSION.SDK_INT < 33 && applied != language(this)) recreate()
    }

    private fun choices() = arrayOf(getString(R.string.language_default), "English", "中文")
    private val codes = listOf("", "en", "zh")
    protected fun languageName() = choices()[codes.indexOf(language(this)).coerceAtLeast(0)]

    protected fun chooseLanguage() {
        AlertDialog.Builder(this).setTitle(R.string.language)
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
