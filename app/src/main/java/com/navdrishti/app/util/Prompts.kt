package com.navdrishti.app.util

import com.navdrishti.app.core.AppLanguage

/**
 * The prompt is the heart of NavDrishti. We keep it deliberately cautious:
 * the assistant describes hazards but never declares anything "safe to cross".
 *
 * It is now grounded with optional Tier-1 detector hints and tuned to prioritise
 * ground-level hazards (potholes, drains, steps) that matter most to a walker.
 */
object Prompts {

    /**
     * Builds the prompt for one scan.
     * @param hints compact object-detector signals (may be empty / imperfect).
     */
    fun forScan(language: AppLanguage, hints: String = ""): String {
        val hintBlock = if (hints.isBlank()) {
            ""
        } else {
            "\nAn on-device detector reported (may be incomplete or wrong — trust the image first): $hints.\n"
        }

        return """
            You are NavDrishti, a navigation aid for a blind pedestrian walking on an Indian street.
            Look carefully at this single photo taken from a phone held forward at chest height.
            $hintBlock
            Reply with ONE short spoken sentence (max 20 words) naming the single most important
            hazard for someone walking forward, and what to do. Mention direction (left / right / ahead).

            Prioritise in this order:
            1. Anything blocking the path or about to be walked into (vehicles, people, poles, animals).
            2. Ground hazards underfoot: potholes, open drains, manholes, steps, kerbs, broken or uneven tiles, wet/slippery ground.
            3. Readable sign or board text in ANY language or script — read it aloud and say what it means.

            Be concrete and brief. No lists, no markdown, no scene description.
            NEVER say it is safe to cross or safe to proceed.
            If the image is too dark or unclear, say exactly: "Unable to read the scene, please try again."

            Answer in ${language.promptName}.
        """.trimIndent()
    }

    /** Spoken when inference yields nothing usable. */
    const val FALLBACK = "Unable to read the scene, please try again."
}
