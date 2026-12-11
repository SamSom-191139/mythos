package com.mythos.app.data.model

import kotlinx.serialization.Serializable

@Serializable
enum class ProviderCategory(val label: String) {
    ALL("All"),
    MOVIES_TV("Movies & TV"),
    ANIME("Anime")
}
