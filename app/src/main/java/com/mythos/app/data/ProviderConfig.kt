package com.mythos.app.data

import com.mythos.app.data.model.ProviderCategory
import com.mythos.app.data.model.WebProvider

data class LanguageOption(
    val code: String,
    val displayName: String
)

/**
 * Default web providers and supported language definitions.
 *
 * How routing works:
 * - Each provider defines a [WebProvider.searchUrlTemplate] containing `{query}`.
 * - When the user taps "Watch", [ProviderRouter] URL-encodes the media title and
 *   substitutes `{query}` with the encoded title.
 * - Providers are matched by category ([ProviderCategory.ANIME] for Animation/Anime
 *   titles, [ProviderCategory.MOVIES_TV] otherwise, with [ProviderCategory.ALL] as
 *   a universal fallback), then by the user's selected language, and finally sorted
 *   by [WebProvider.priority] (lower number = higher priority).
 * - Users can add, edit, reorder, or delete any provider in Settings -> Manage Web Providers.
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

    val DEFAULT_PROVIDERS = listOf(
        WebProvider(
            id = "provider_witanime",
            name = "WitAnime",
            searchUrlTemplate = "https://witanime.site/?s={query}",
            supportedLanguages = listOf("ar", "ja", "en"),
            category = ProviderCategory.ANIME,
            priority = 1
        ),
        WebProvider(
            id = "provider_anime4up",
            name = "Anime4Up",
            searchUrlTemplate = "https://animee4up.com/?s={query}",
            supportedLanguages = listOf("ar", "ja", "en"),
            category = ProviderCategory.ANIME,
            priority = 2
        ),
        WebProvider(
            id = "provider_crunchyroll",
            name = "Crunchyroll",
            searchUrlTemplate = "https://www.crunchyroll.com/search?q={query}",
            supportedLanguages = listOf("ja", "en", "ar", "fr", "es"),
            category = ProviderCategory.ANIME,
            priority = 3
        ),
        WebProvider(
            id = "provider_cinesu",
            name = "CineSu",
            searchUrlTemplate = "https://cine.su/search?q={query}",
            supportedLanguages = listOf("en", "es", "fr"),
            category = ProviderCategory.MOVIES_TV,
            priority = 1
        ),
        WebProvider(
            id = "provider_akwam",
            name = "Akwam",
            searchUrlTemplate = "https://akwam.ss/search?q={query}",
            supportedLanguages = listOf("ar", "en"),
            category = ProviderCategory.MOVIES_TV,
            priority = 2
        ),
        WebProvider(
            id = "provider_egydead",
            name = "EgyDead",
            searchUrlTemplate = "https://tv11.egydead.live/h2/?s={query}",
            supportedLanguages = listOf("ar", "en"),
            category = ProviderCategory.MOVIES_TV,
            priority = 3
        ),
        WebProvider(
            id = "provider_faselhd",
            name = "FaselHD",
            searchUrlTemplate = "https://faselhd.cc/?s={query}",
            supportedLanguages = listOf("ar", "en"),
            category = ProviderCategory.MOVIES_TV,
            priority = 4
        ),
        WebProvider(
            id = "provider_fsharetv",
            name = "FshareTV",
            searchUrlTemplate = "https://fsharetv.cc/search?q={query}",
            supportedLanguages = listOf("en"),
            category = ProviderCategory.MOVIES_TV,
            priority = 5
        ),
        WebProvider(
            id = "provider_tubi",
            name = "Tubi",
            searchUrlTemplate = "https://tubitv.com/search/{query}",
            supportedLanguages = listOf("en", "es"),
            category = ProviderCategory.MOVIES_TV,
            priority = 6
        ),
        WebProvider(
            id = "provider_justwatch",
            name = "JustWatch (Universal)",
            searchUrlTemplate = "https://www.justwatch.com/us/search?q={query}",
            supportedLanguages = listOf("all"),
            category = ProviderCategory.ALL,
            priority = 10
        )
    )

    fun languageName(code: String): String {
        return SUPPORTED_LANGUAGES.firstOrNull { it.code.equals(code, ignoreCase = true) }?.displayName
            ?: code.uppercase()
    }
}
