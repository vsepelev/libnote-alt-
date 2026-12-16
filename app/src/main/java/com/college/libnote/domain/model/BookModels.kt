package com.college.libnote.domain.model

enum class ReadingStatus(val label: String) {
    PLANNED("Буду читать"),
    READING("Читаю"),
    COMPLETED("Прочитано"),
    DROPPED("Брошено");

    companion object {
        fun fromCode(code: String?): ReadingStatus? =
            if (code.isNullOrBlank()) null else entries.find { it.name == code }
    }
}

@androidx.compose.runtime.Immutable
data class Book(
    val id: String,
    val title: String,
    val authors: String,
    val authorsList: List<String> = emptyList(),
    val publisher: String? = null,
    val publishedYear: String,
    val pageCount: Int? = null,
    val isbn: String? = null,
    val averageRating: Double? = null,
    val description: String,
    val categories: List<String>,
    val thumbnailUrl: String?,
    val isPublicDomain: Boolean = false,
    val viewability: String = "NO_PAGES",
    val webReaderLink: String? = null,
    val buyLink: String? = null,
    val infoLink: String? = null
)

data class SavedBook(
    val book: Book,
    val userNote: String,
    val readingStatus: ReadingStatus? = null,
    val userRating: Int? = null,
    val savedAtMillis: Long,
    val metadataUpdatedAtMillis: Long
)

data class MovieAdaptation(
    val id: String,
    val title: String,
    val originalTitle: String? = null,
    val releaseYear: String,
    val director: String,
    val type: String,
    val rating: String? = null,
    val description: String,
    val posterUrl: String?,
    val externalUrl: String? = null,
    val basedOnBookTitle: String? = null
)

sealed interface MovieSearchUiState {
    data object Idle : MovieSearchUiState
    data object Loading : MovieSearchUiState
    data class Success(
        val movies: List<MovieAdaptation>,
        val resolvedBookTitle: String?
    ) : MovieSearchUiState
    data object Empty : MovieSearchUiState
    data object Offline : MovieSearchUiState
    data class Error(val message: String) : MovieSearchUiState
}
