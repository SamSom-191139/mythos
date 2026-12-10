package com.mythos.app.data

import com.mythos.app.data.model.MediaItem
import com.mythos.app.data.model.ProviderCategory
import com.mythos.app.data.model.WebProvider
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

data class RoutedStream(
    val provider: WebProvider,
    val url: String
)

object ProviderRouter {

    /**
     * Selects the highest-priority [WebProvider] matching [item]'s category and
     * [selectedLanguage], falling back to "all"-language or ALL-category providers.
     */
    fun route(
        providers: List<WebProvider>,
        item: MediaItem,
        selectedLanguage: String
    ): RoutedStream? {
        val ranked = rankProviders(providers, item.isAnime, selectedLanguage)
        val best = ranked.firstOrNull() ?: return null
        return RoutedStream(
            provider = best,
            url = buildSearchUrl(best, item.title)
        )
    }

    /**
     * Returns all providers ordered from best match to fallback for the given
     * content type ([isAnime]) and [selectedLanguage].
     */
    fun rankProviders(
        providers: List<WebProvider>,
        isAnime: Boolean,
        selectedLanguage: String
    ): List<WebProvider> {
        if (providers.isEmpty()) return emptyList()

        val targetCategory = if (isAnime) ProviderCategory.ANIME else ProviderCategory.MOVIES_TV
        val lang = selectedLanguage.lowercase()

        val categoryMatched = providers.filter {
            it.category == targetCategory || it.category == ProviderCategory.ALL
        }.ifEmpty { providers }

        val languageMatched = if (lang == "all") {
            categoryMatched
        } else {
            val exactLang = categoryMatched.filter { provider ->
                provider.supportedLanguages.any { it.equals(lang, ignoreCase = true) }
            }
            val universalLang = categoryMatched.filter { provider ->
                provider.supportedLanguages.any { it.equals("all", ignoreCase = true) }
            }
            (exactLang + universalLang).distinctBy { it.id }.ifEmpty { categoryMatched }
        }

        return languageMatched.sortedWith(
            compareBy<WebProvider>(
                { it.category != targetCategory },
                { provider ->
                    if (lang == "all") false
                    else provider.supportedLanguages.none { it.equals(lang, ignoreCase = true) }
                },
                { it.priority }
            )
        )
    }

    fun buildSearchUrl(provider: WebProvider, title: String): String {
        val encodedTitle = URLEncoder.encode(title.trim(), StandardCharsets.UTF_8.toString())
        return if (provider.searchUrlTemplate.contains("{query}")) {
            provider.searchUrlTemplate.replace("{query}", encodedTitle)
        } else {
            provider.searchUrlTemplate + encodedTitle
        }
    }
}
