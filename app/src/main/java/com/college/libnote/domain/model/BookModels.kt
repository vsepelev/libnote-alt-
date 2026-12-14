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

