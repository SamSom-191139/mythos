package com.mythos.app.data.api

import kotlinx.serialization.Serializable

@Serializable
data class OmssSourceResponse(
    val sources: List<OmssSource> = emptyList(),
    val subtitles: List<OmssSubtitle> = emptyList()
)

@Serializable
data class OmssSource(
    val url: String,
    val type: String = "hls",
    val quality: String = "Auto",
    val provider: OmssProviderInfo? = null,
    val audioTracks: List<OmssAudioTrack> = emptyList()
)

@Serializable
data class OmssProviderInfo(
    val id: String = "",
    val name: String = ""
)

@Serializable
data class OmssAudioTrack(
    val label: String = "",
    val language: String = ""
)

@Serializable
data class OmssSubtitle(
    val url: String,
    val label: String = "",
    val language: String = ""
)
