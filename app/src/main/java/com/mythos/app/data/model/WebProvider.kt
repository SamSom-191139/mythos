package com.mythos.app.data.model

import kotlinx.serialization.Serializable

@Serializable
enum class ProviderCategory(val label: String) {
    ALL("All"),
    MOVIES_TV("Movies & TV"),
    ANIME("Anime")
}

@Serializable
data class WebProvider(
    val id: String,
    val name: String,
    val searchUrlTemplate: String,
    val supportedLanguages: List<String> = listOf("all"),
    val category: ProviderCategory = ProviderCategory.ALL,
    val priority: Int = 1
)
