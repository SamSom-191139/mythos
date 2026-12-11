package com.mythos.app.data

data class LanguageOption(
    val code: String,
    val displayName: String
)

/**
 * Supported language definitions for discovery and settings.
 */
object ProviderConfig {

    val SUPPORTED_LANGUAGES = listOf(
        LanguageOption("all", "All"),
        LanguageOption("ar", "Arabic"),
        LanguageOption("en", "English"),
        LanguageOption("fr", "French"),
        LanguageOption("hi", "Hindi"),
        LanguageOption("es", "Spanish"),
        LanguageOption("ja", "Japanese"),
        LanguageOption("ko", "Korean")
    )
}
