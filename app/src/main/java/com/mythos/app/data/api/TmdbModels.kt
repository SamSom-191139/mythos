package com.mythos.app.data.api

import com.mythos.app.data.model.MediaItem
import com.mythos.app.data.model.MediaType
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class TmdbPagedResponse(
    val page: Int = 1,
    val results: List<TmdbMediaDto> = emptyList(),
    @SerialName("total_pages") val totalPages: Int = 1,
    @SerialName("total_results") val totalResults: Int = 0
)

@Serializable
data class TmdbMediaDto(
    val id: Int,
    val title: String? = null,
    val name: String? = null,
    val overview: String = "",
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    @SerialName("vote_average") val voteAverage: Double = 0.0,
    @SerialName("media_type") val mediaType: String? = null,
    @SerialName("genre_ids") val genreIds: List<Int> = emptyList(),
    @SerialName("original_language") val originalLanguage: String = "en"
) {
    fun toMediaItem(fallbackType: MediaType = MediaType.MOVIE): MediaItem? {
        if (mediaType == "person") return null
        val resolvedTitle = title?.takeIf { it.isNotBlank() }
            ?: name?.takeIf { it.isNotBlank() }
            ?: return null
        val resolvedType = when (mediaType) {
            "tv" -> MediaType.TV
            "movie" -> MediaType.MOVIE
            else -> if (name != null && title == null) MediaType.TV else fallbackType
        }
        val dateStr = releaseDate?.takeIf { it.isNotBlank() } ?: firstAirDate.orEmpty()
        val year = if (dateStr.length >= 4) dateStr.substring(0, 4) else ""
        return MediaItem(
            id = id,
            title = resolvedTitle,
            overview = overview,
            posterPath = posterPath,
            backdropPath = backdropPath,
            releaseYear = year,
            rating = voteAverage,
            mediaType = resolvedType,
            genreIds = genreIds,
            originalLanguage = originalLanguage
        )
    }
}
