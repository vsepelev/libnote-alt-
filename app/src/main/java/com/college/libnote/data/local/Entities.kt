package com.college.libnote.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "cached_books")
data class CachedBookEntity(
    @PrimaryKey val id: String,
    val title: String,
    val authors: String,
    val publisher: String? = null,
    val publishedYear: String,
    val pageCount: Int? = null,
    val isbn: String? = null,
    val averageRating: Double? = null,
    val description: String,
    val categoriesSerialized: String,
    val thumbnailUrl: String?,
    val isPublicDomain: Boolean = false,
    val viewability: String = "NO_PAGES",
    val webReaderLink: String? = null,
    val buyLink: String? = null,
    val infoLink: String? = null,
    val searchQueryTag: String,
    val cachedAtMillis: Long
)

@Entity(tableName = "saved_books")
data class SavedBookEntity(
    @PrimaryKey val bookId: String,
    val title: String,
    val authors: String,
    val publisher: String? = null,
    val publishedYear: String,
    val pageCount: Int? = null,
    val isbn: String? = null,
    val averageRating: Double? = null,
    val description: String,
    val categoriesSerialized: String,
    val thumbnailUrl: String?,
    val isPublicDomain: Boolean = false,
    val viewability: String = "NO_PAGES",
    val webReaderLink: String? = null,
    val buyLink: String? = null,
    val infoLink: String? = null,
    val userNote: String,
    val readingStatus: String? = null,
    val savedAtMillis: Long,
    val metadataUpdatedAtMillis: Long
)

@Entity(tableName = "book_annotations")
data class BookAnnotationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: String,
    val pageIndex: Int,          // Номер страницы (начиная с 0)
    val totalPagesSnapshot: Int, // Сколько всего страниц было при сохранении
    val quoteText: String,       // Выбранный абзац / фрагмент текста (пусто для обычной закладки)
    val comment: String,         // Личная пометка пользователя
    val isBookmark: Boolean,     // true = закладка на страницу, false = текстовая пометка/цитата
    val createdAtMillis: Long
)
