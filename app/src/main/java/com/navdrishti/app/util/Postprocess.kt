package com.navdrishti.app.util

/**
 * Trims raw model output down to one concise spoken line. The model is already
 * instructed to be brief, but we enforce it so TTS stays fast and useful.
 */
object Postprocess {

    private const val MAX_CHARS = 220

    fun toSpokenLine(raw: String): String {
        var text = raw.trim()
            // Strip any leaked markdown/list/role artifacts.
            .replace(Regex("^[*\\-•>#\\s]+"), "")
            .replace(Regex("\\*\\*|__|`"), "")
            .replace(Regex("^(assistant|model|navdrishti)\\s*[:\\-]\\s*", RegexOption.IGNORE_CASE), "")
            .trim()

        if (text.isEmpty()) return Prompts.FALLBACK

        // Keep up to the first two sentence terminators (covers Devanagari danda ।).
        val match = Regex("^.*?[.!?।]\\s*(?:.*?[.!?।])?").find(text)
        if (match != null && match.value.isNotBlank()) {
            text = match.value.trim()
        }

        if (text.length > MAX_CHARS) {
            text = text.take(MAX_CHARS).substringBeforeLast(' ').trimEnd(',', ';', ':') + "…"
        }
        return text
    }
}
