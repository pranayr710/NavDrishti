package com.navdrishti.app.core

/**
 * Single source of truth for the UI. The whole pipeline is one tap →
 * capture → infer → speak, so a flat sealed state keeps the screen simple
 * and TalkBack announcements predictable.
 */
sealed interface ScanState {
    /** Model still loading into memory. Taps are disabled. */
    data class Warming(val message: String) : ScanState

    /** Model failed to load (e.g. missing file). Pipeline unavailable. */
    data class ModelError(val message: String) : ScanState

    /** Ready and waiting for the user to tap Scan. */
    data object Ready : ScanState

    /** A scan is running. [stage] is announced for non-visual feedback. */
    data class Working(val stage: String) : ScanState

    /** A scan finished. [sentence] is the spoken guidance. */
    data class Result(val sentence: String) : ScanState

    /** A recoverable failure during a scan. */
    data class ScanError(val message: String) : ScanState
}
