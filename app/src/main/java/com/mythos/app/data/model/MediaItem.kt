package com.mythos.app.data.model

import kotlinx.serialization.Serializable

@Serializable
enum class MediaType {
    MOVIE,
    TV
}

@Serializable
data class MediaItem(
    val id: Int,
    val title: String,
    val overview: String,
    val posterPath: String? = null,
    val backdropPath: String? = null,
    val releaseYear: String = "",
    val rating: Double = 0.0,
    val mediaType: MediaType = MediaType.MOVIE,
    val genreIds: List<Int> = emptyList(),
    val originalLanguage: String = "en"
) {
    val posterUrl: String?
        get() = posterPath?.let { "https://image.tmdb.org/t/p/w500$it" }

    val backdropUrl: String?
        get() = backdropPath?.let { "https://image.tmdb.org/t/p/w780$it" } ?: posterUrl

    val isAnime: Boolean
        get() = genreIds.contains(16)

    val formattedRating: String
        get() = if (rating > 0.0) String.format("%.1f", rating) else "N/A"

    val genreNames: List<String>
        get() = genreIds.mapNotNull { GENRE_MAP[it] }.distinct()

    companion object {
        private val GENRE_MAP = mapOf(
            12 to "Adventure",
            14 to "Fantasy",
            16 to "Animation",
            18 to "Drama",
            27 to "Horror",
            28 to "Action",
            35 to "Comedy",
            36 to "History",
            37 to "Western",
            53 to "Thriller",
            80 to "Crime",
            99 to "Documentary",
            878 to "Sci-Fi",
            9648 to "Mystery",
            10402 to "Music",
            10749 to "Romance",
            10751 to "Family",
            10752 to "War",
            10759 to "Action & Adventure",
            10762 to "Kids",
            10763 to "News",
            10764 to "Reality",
            10765 to "Sci-Fi & Fantasy",
            10766 to "Soap",
            10767 to "Talk",
            10768 to "War & Politics",
            10770 to "TV Movie"
        )
    }
}
