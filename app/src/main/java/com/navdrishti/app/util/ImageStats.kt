package com.navdrishti.app.util

import android.graphics.Bitmap

/** Cheap image statistics used to drive the low-light torch decision. */
object ImageStats {

    /**
     * Average perceived brightness (0..255). Computed on a 16x16 downscale so
     * it costs almost nothing even when called every guidance cycle.
     */
    fun averageLuminance(bitmap: Bitmap): Double {
        val small = Bitmap.createScaledBitmap(bitmap, SAMPLE, SAMPLE, false)
        var sum = 0.0
        for (y in 0 until SAMPLE) {
            for (x in 0 until SAMPLE) {
                val p = small.getPixel(x, y)
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                sum += 0.299 * r + 0.587 * g + 0.114 * b
            }
        }
        if (small != bitmap) small.recycle()
        return sum / (SAMPLE * SAMPLE)
    }

    private const val SAMPLE = 16
}
