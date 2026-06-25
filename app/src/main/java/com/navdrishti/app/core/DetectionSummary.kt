package com.navdrishti.app.core

/** Horizontal position of a detected object relative to the walker. */
enum class Zone(val spoken: String) { LEFT("on your left"), AHEAD("ahead"), RIGHT("on your right") }

/** Rough closeness, inferred from how large the object appears in frame. */
enum class Proximity { FAR, CLOSE, VERY_CLOSE }

data class DetectedObject(
    val label: String,
    val zone: Zone,
    val proximity: Proximity,
    val score: Float
)

/**
 * Output of the fast Tier-1 object detector for one frame. Used three ways:
 *  - [hints]      → injected into the VLM prompt as grounding signals,
 *  - [fingerprint]→ to skip the slow VLM when the scene hasn't changed,
 *  - [quickAlert] → an immediate spoken warning for a close obstacle ahead.
 */
data class DetectionSummary(
    val objects: List<DetectedObject>,
    val fingerprint: String,
    val hints: String,
    val quickAlert: String?,
    val enabled: Boolean
) {
    companion object {
        /** Detector disabled or model missing — the app falls back to VLM-only. */
        val DISABLED = DetectionSummary(emptyList(), "disabled", "", null, false)

        /** Detector ran but saw nothing notable. */
        val CLEAR = DetectionSummary(emptyList(), "clear", "", null, true)
    }
}
