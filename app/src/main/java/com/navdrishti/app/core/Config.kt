package com.navdrishti.app.core

/**
 * App-wide feature switches.
 */
object Config {
    /**
     * LITE mode: run detector-only guidance and DO NOT load the Gemma VLM.
     *
     * Set true for RAM-tight devices (e.g. the 8 GB Exynos Galaxy S23 FE) where
     * the ~3 GB multimodal model OOM-crashes during vision inference. In this
     * mode the app guides around obstacles (person/vehicle/pole etc. with
     * direction + closeness) using the tiny EfficientDet model — no sign-reading
     * and weaker pothole detection (those need the VLM).
     *
     * Set false on a capable phone (Snapdragon 8 GB+/12 GB) to get the full
     * VLM experience.
     */
    const val LITE_MODE = true
}
