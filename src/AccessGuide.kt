package net.stellafield.lumintap

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.animation.ValueAnimator

internal object AccessGuide {
    const val TARGET = "access_target"

    fun uidTarget(backend: AccessBackend): Int = when (backend.checkCapability()) {
        AccessBackend.Capability.READY -> 0
        AccessBackend.Capability.NFC_OFF -> R.string.set_sys_nfc
        AccessBackend.Capability.NO_PERMISSION -> R.string.set_write_secure
        else -> R.string.diagnostics
    }

    fun intent(c: Context, target: Int) = Intent(c,SettingsActivity::class.java)
        .putExtra(SettingsActivity.EXTRA_SCREEN,
            if (target == R.string.diagnostics) target else R.string.permissions_title)
        .putExtra(TARGET,target)

    fun open(a: Activity,target: Int) = a.startActivity(intent(a,target))

    fun blocked(a: Activity,backend: AccessBackend): Boolean {
        val target = uidTarget(backend)
        if (target != 0) open(a,target)
        return target != 0
    }

    fun nfc(a: Activity) = open(a,if (android.nfc.NfcAdapter.getDefaultAdapter(a) == null)
        R.string.diagnostics else R.string.set_sys_nfc)

    fun highlight(v: View,t: Theme) {
        v.post {
            if (!v.isAttachedToWindow) return@post
            val ctx = v.context
            v.requestRectangleOnScreen(Rect(0,0,v.width,minOf(v.height,Theme.dp(ctx,210))),true)
            // Inherit the group's clipping, including square inner seams.
            val wash = ColorDrawable(t.primary)
            wash.setBounds(0, 0, v.width, v.height)
            wash.alpha = 44
            v.overlay.add(wash)
            if (!ValueAnimator.areAnimatorsEnabled()) {
                v.postDelayed({ v.overlay.remove(wash) },1400)
                return@post
            }
            ValueAnimator.ofInt(0,44,5,44,0).apply {
                duration = 1550
                addUpdateListener { wash.alpha = it.animatedValue as Int }
                addListener(object: android.animation.AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: android.animation.Animator) {
                        v.overlay.remove(wash)
                    }
                })
                start()
            }
        }
    }
}
