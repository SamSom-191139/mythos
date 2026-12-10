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

@Serializable
data class TmdbTvDetailsDto(
    val id: Int,
    @SerialName("number_of_seasons") val numberOfSeasons: Int = 1
)

@Serializable
data class TmdbSeasonResponse(
    @SerialName("season_number") val seasonNumber: Int = 1,
    val episodes: List<TmdbEpisodeDto> = emptyList()
)

@Serializable
data class TmdbEpisodeDto(
    val id: Int,
    val name: String = "",
    val overview: String = "",
    @SerialName("episode_number") val episodeNumber: Int = 1,
    @SerialName("season_number") val seasonNumber: Int = 1,
    @SerialName("still_path") val stillPath: String? = null,
    val runtime: Int? = null
) {
    val stillUrl: String?
        get() = stillPath?.let { "https://image.tmdb.org/t/p/w300$it" }
}
