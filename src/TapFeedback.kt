package net.stellafield.lumintap

import android.content.Context
import android.os.Build
import android.os.VibrationAttributes
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator

internal object TapFeedback {
    private var last = -2000L

    @Synchronized fun pulse(context: Context) {
        val now = SystemClock.elapsedRealtime()
        if (now - last < 1500 || !CardStore(context).isAutoHaptic()) return
        val vibrator = context.getSystemService(Vibrator::class.java) ?: return
        if (!vibrator.hasVibrator()) return
        last = now
        runCatching {
            val effect = VibrationEffect.createOneShot(45, VibrationEffect.DEFAULT_AMPLITUDE)
            if (Build.VERSION.SDK_INT >= 33) {
                val usage = VibrationAttributes.createForUsage(VibrationAttributes.USAGE_HARDWARE_FEEDBACK)
                vibrator.vibrate(effect, usage)
            } else vibrator.vibrate(effect)
        }.onFailure { Diagnostics.log(context, Diagnostics.Event.HAPTIC_FAILED) }
    }

    class Session {
        private var sent = false
        fun response(context: Context, result: ByteArray): ByteArray {
            if (!sent && result.size >= 2 && result[result.size - 2] == 0x90.toByte() && result.last() == 0.toByte()) {
                sent = true
                pulse(context)
            }
            return result
        }
        fun reset() { sent = false }
    }
}
