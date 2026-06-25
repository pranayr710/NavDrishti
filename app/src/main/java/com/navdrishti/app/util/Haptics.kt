package com.navdrishti.app.util

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * Thin haptics helper. Non-visual confirmation is core to the blind UX:
 * one buzz when a scan starts, a double buzz when speech is about to begin.
 */
class Haptics(context: Context) {

    private val vibrator: Vibrator? = run {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val mgr = context.getSystemService(VibratorManager::class.java)
            mgr?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    /** Short single buzz — "capture started / working". */
    fun tick() = vibrate(longArrayOf(0, 60))

    /** Double buzz — "answer ready, speaking now". */
    fun doubleTick() = vibrate(longArrayOf(0, 50, 80, 50))

    /** Longer buzz — "something went wrong". */
    fun error() = vibrate(longArrayOf(0, 200))

    private fun vibrate(pattern: LongArray) {
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            v.vibrate(VibrationEffect.createWaveform(pattern, -1))
        } else {
            @Suppress("DEPRECATION")
            v.vibrate(pattern, -1)
        }
    }
}
