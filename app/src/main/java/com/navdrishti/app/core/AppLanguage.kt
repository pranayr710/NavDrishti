package com.navdrishti.app.core

import java.util.Locale

/**
 * Output languages supported by the assistant. The VLM is instructed to answer
 * in [promptName]; the TTS engine speaks using [locale].
 */
enum class AppLanguage(
    val displayName: String,
    val promptName: String,
    val locale: Locale
) {
    ENGLISH("English", "English", Locale.ENGLISH),
    HINDI("हिंदी", "Hindi", Locale("hi", "IN")),
    KANNADA("ಕನ್ನಡ", "Kannada", Locale("kn", "IN"));

    fun next(): AppLanguage = entries[(ordinal + 1) % entries.size]
}
