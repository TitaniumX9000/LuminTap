package net.stellafield.lumintap

import android.app.Activity
import android.content.Intent
import android.view.View
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.nio.charset.StandardCharsets

abstract class TraceActivity : LocalActivity() {
    val traceLog: ApduTrace = ApduTrace()
    private var export: String? = null
    private var viewer: TextView? = null

    fun record(text: String) {
        traceLog.add(text)
        viewer?.setText(traceLog.text())
    }

    fun traceButton(): View {
        val t = Theme.of(this)
        return Theme.pillButton(
            this,
            getString(R.string.trace_title),
            R.drawable.ic_code,
            t.surfaceHigh,
            t.onSurface,
            570425344,
            Runnable {
                val scroll = ScrollView(this)
                val content =
                    Theme.text(
                        this,
                        (if (traceLog.empty()) getString(R.string.trace_empty)
                        else traceLog.text()),
                        12f,
                        t.onSurface,
                        false,
                    )
                content.setTypeface(Theme.mono())
                content.setTextIsSelectable(true)
                val p = Theme.dp(this, 20f)
                content.setPadding(p, p, p, p)
                viewer = content
                scroll.addView(content)
                val dialog =
                    Theme.dialog(this)
                        .setTitle(R.string.trace_title)
                        .setView(scroll)
                        .setNegativeButton(android.R.string.cancel, null)
                        .setNeutralButton(
                            R.string.trace_clear,
                            { d, w ->
                                traceLog.clear()
                                clearSummary()
                            },
                        )
                        .setPositiveButton(
                            R.string.trace_export,
                            confirm@{ d, w ->
                                if (traceLog.empty()) return@confirm
                                val snapshot = traceLog.text()
                                Theme.dialog(this).setTitle(R.string.trace_export).setItems(
                                    arrayOf(getString(R.string.trace_safe), getString(R.string.trace_full))
                                ) { _, index ->
                                    export = if (index == 0) Studio.sanitized(snapshot) else snapshot
                                    startActivityForResult(
                                        Intent(Intent.ACTION_CREATE_DOCUMENT)
                                            .addCategory(Intent.CATEGORY_OPENABLE)
                                            .setType("text/plain")
                                            .putExtra(Intent.EXTRA_TITLE, "LuminTap-APDU.txt"),
                                        810,
                                    )
                                }.show()
                            },
                        )
                        .show()
                dialog.setOnDismissListener({ d -> viewer = null })
            },
        )
    }

    abstract fun clearSummary()

    protected override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        super.onActivityResult(request, result, data)
        if (request != 810) return
        val snapshot: String? = export
        export = null
        if (result != RESULT_OK || data == null || data.getData() == null) return
        Thread(
                Runnable {
                    try {
                        if (snapshot == null) throw java.io.IOException()
                        getContentResolver()
                            .openOutputStream(requireNotNull(data.data), "wt")
                            .use { out ->
                                if (out == null) throw java.io.IOException()
                                out.write(snapshot.toByteArray(StandardCharsets.UTF_8))
                            }
                        runOnUiThread(
                            Runnable {
                                Toast.makeText(this, R.string.dump_done, Toast.LENGTH_SHORT).show()
                            }
                        )
                    } catch (e: Exception) {
                        runOnUiThread(
                            Runnable {
                                Toast.makeText(this, R.string.dump_failed, Toast.LENGTH_LONG).show()
                            }
                        )
                    }
                },
                "ExportAPDU",
            )
            .start()
    }
}
