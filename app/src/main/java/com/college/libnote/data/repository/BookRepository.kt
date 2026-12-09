package com.college.libnote.data.repository

import com.college.libnote.BuildConfig
import com.college.libnote.data.local.LibnoteDao
import com.college.libnote.data.local.SavedBookEntity
import com.college.libnote.data.mapper.toBook
import com.college.libnote.data.mapper.toCachedEntity
import com.college.libnote.data.mapper.toDomain
import com.college.libnote.data.remote.GoogleBooksApi
import com.college.libnote.domain.model.Book
import com.college.libnote.domain.model.ReadingStatus
import com.college.libnote.domain.model.SavedBook
import com.college.libnote.util.ContentFilter
import com.college.libnote.util.NetworkMonitor
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.concurrent.TimeUnit

sealed interface SearchResult {
    data class Success(
        val books: List<Book>,
        val isFromCache: Boolean,
        val lastUpdatedMillis: Long,
        val isStale: Boolean
    ) : SearchResult
    data object Empty : SearchResult
    data object NoCacheOffline : SearchResult
    data class Error(val message: String) : SearchResult
}

data class BookDetailBundle(
    val book: Book?,
    val note: String,
    val status: ReadingStatus?,
    val otherBooksByAuthor: List<Book>
)


class BookRepository(
    private val api: GoogleBooksApi,
    private val dao: LibnoteDao,
    private val networkMonitor: NetworkMonitor
) {
    companion object {
        val CACHE_TTL_MILLIS = TimeUnit.DAYS.toMillis(7)
    }
    fun observeBookAnnotations(bookId: String) = dao.observeAnnotationsForBook(bookId)

    suspend fun togglePageBookmark(bookId: String, pageIndex: Int, totalPages: Int, currentlyBookmarked: Boolean) {
        if (currentlyBookmarked) {
            dao.removePageBookmark(bookId, pageIndex)
        } else {
            dao.insertAnnotation(
                com.college.libnote.data.local.BookAnnotationEntity(
                    bookId = bookId,
                    pageIndex = pageIndex,
                    totalPagesSnapshot = totalPages,
                    quoteText = "",
                    comment = "Закладка на стр. ${pageIndex + 1}",
                    isBookmark = true,
                    createdAtMillis = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun addTextHighlightNote(
        bookId: String,
        pageIndex: Int,
        totalPages: Int,
        quoteText: String,
        comment: String
    ) {
        dao.insertAnnotation(
            com.college.libnote.data.local.BookAnnotationEntity(
                bookId = bookId,
                pageIndex = pageIndex,
                totalPagesSnapshot = totalPages,
                quoteText = quoteText.trim(),
                comment = comment.trim(),
                isBookmark = false,
                createdAtMillis = System.currentTimeMillis()
            )
        )
    }

    suspend fun deleteAnnotation(annotationId: Long) = dao.deleteAnnotationById(annotationId)


    suspend fun searchBooks(rawQuery: String): SearchResult {
        val normalizedTag = rawQuery.trim().lowercase()
        if (normalizedTag.isEmpty()) return SearchResult.Empty

        ContentFilter.filterSearchResults(rawQuery, emptyList()).onFailure { err ->
            return SearchResult.Error(err.message ?: "Доступ к материалам ограничен законодательством РФ.")
        }

        val now = System.currentTimeMillis()
        val cached = dao.getCachedSearch(normalizedTag)
            .filter { ContentFilter.isBookAllowedLocal(it.toDomain()) }
        val cachedTimestamp = cached.maxOfOrNull { it.cachedAtMillis } ?: 0L
        val isCacheStale = (now - cachedTimestamp) > CACHE_TTL_MILLIS

        if (!networkMonitor.isOnline()) {
            return if (cached.isNotEmpty()) {
                SearchResult.Success(
                    books = cached.map { it.toDomain() },
                    isFromCache = true,
                    lastUpdatedMillis = cachedTimestamp,
                    isStale = isCacheStale
                )
            } else {
                SearchResult.NoCacheOffline
            }
        }

        return try {
            val response = api.searchVolumes(
                query = rawQuery.trim(),
                apiKey = BuildConfig.GOOGLE_BOOKS_API_KEY
            )
            val allowedDtos = ContentFilter.filterSearchResults(rawQuery, response.items)
                .getOrElse { err ->
                    return SearchResult.Error(err.message ?: "Доступ к материалам ограничен законодательством РФ.")
                }
            val books = allowedDtos.map { it.toDomain() }

            if (books.isEmpty()) {
                SearchResult.Empty
            } else {
                dao.clearCacheForQuery(normalizedTag)
                dao.upsertCachedBooks(books.map { it.toCachedEntity(normalizedTag, now) })
                SearchResult.Success(
                    books = books,
                    isFromCache = false,
                    lastUpdatedMillis = now,
                    isStale = false
                )
            }
        } catch (e: Exception) {
            if (cached.isNotEmpty()) {
                SearchResult.Success(
                    books = cached.map { it.toDomain() },
                    isFromCache = true,
                    lastUpdatedMillis = cachedTimestamp,
                    isStale = isCacheStale
                )
            } else {
                SearchResult.Error(e.localizedMessage ?: "Ошибка сети или Google Books API")
            }
        }
    }

    suspend fun getBookDetails(bookId: String): BookDetailBundle {
        val saved = dao.getSavedBookById(bookId)
        val initialNote = saved?.userNote ?: ""
        val initialStatus = ReadingStatus.fromCode(saved?.readingStatus)

        var resolvedBook: Book? = null

        if (networkMonitor.isOnline()) {
            try {
                val dto = api.getVolumeById(bookId, BuildConfig.GOOGLE_BOOKS_API_KEY)
                val allowed = ContentFilter.filterSearchResults(dto.volumeInfo.title.orEmpty(), listOf(dto)).getOrNull()
                if (allowed.isNullOrEmpty()) {
                    return BookDetailBundle(null, "", null, emptyList())
                }
                resolvedBook = dto.toDomain()
                dao.upsertCachedBooks(listOf(resolvedBook.toCachedEntity("detail_$bookId", System.currentTimeMillis())))
            } catch (_: Exception) { }
        }

        if (resolvedBook == null) {
            if (saved != null) {
                val b = saved.toBook()
                resolvedBook = if (ContentFilter.isBookAllowedLocal(b)) b else null
            } else {
                val cached = dao.getCachedBookById(bookId)?.toDomain()
                resolvedBook = if (cached != null && ContentFilter.isBookAllowedLocal(cached)) cached else null
            }
        }

        val otherBooks = if (resolvedBook != null && resolvedBook.authorsList.isNotEmpty() && networkMonitor.isOnline()) {
            fetchOtherBooksByAuthor(resolvedBook.authorsList.first(), excludeBookId = resolvedBook.id)
        } else {
            emptyList()
        }

        return BookDetailBundle(
            book = resolvedBook,
            note = initialNote,
            status = initialStatus,
            otherBooksByAuthor = otherBooks
        )
    }

    private suspend fun fetchOtherBooksByAuthor(authorName: String, excludeBookId: String): List<Book> {
        return try {
            val authorQuery = "inauthor:\"$authorName\""
            val response = api.searchVolumes(
                query = authorQuery,
                maxResults = 10,
                apiKey = BuildConfig.GOOGLE_BOOKS_API_KEY
            )
            val allowed = ContentFilter.filterSearchResults(authorName, response.items).getOrNull() ?: return emptyList()
            allowed.map { it.toDomain() }
                .filter { it.id != excludeBookId }
                .distinctBy { it.title.lowercase() }
                .take(6)
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun observeSavedBooks(): Flow<List<SavedBook>> =
        dao.observeSavedBooks().map { list ->
            list.map { it.toDomain() }.filter { ContentFilter.isBookAllowedLocal(it.book) }
        }

    suspend fun saveBookWithNoteAndStatus(book: Book, note: String, status: ReadingStatus?) {
        if (!ContentFilter.isBookAllowedLocal(book)) return
        val now = System.currentTimeMillis()
        dao.upsertSavedBook(
            SavedBookEntity(
                bookId = book.id,
                title = book.title,
                authors = book.authors,
                publisher = book.publisher,
                publishedYear = book.publishedYear,
                pageCount = book.pageCount,
                isbn = book.isbn,
                averageRating = book.averageRating,
                description = book.description,
                categoriesSerialized = book.categories.joinToString("|"),
                thumbnailUrl = book.thumbnailUrl,
                isPublicDomain = book.isPublicDomain,
                viewability = book.viewability,
                webReaderLink = book.webReaderLink,
                buyLink = book.buyLink,
                infoLink = book.infoLink,
                userNote = note.trim(),
                readingStatus = status?.name,
                savedAtMillis = now,
                metadataUpdatedAtMillis = now
            )
        )
    }

    suspend fun deleteSavedBook(bookId: String) = dao.deleteSavedBook(bookId)

    suspend fun refreshSavedBooksMetadata(): Result<Int> {
        if (!networkMonitor.isOnline()) {
            return Result.failure(IllegalStateException("Нет подключения к интернету"))
        }
        return try {
            val savedList = dao.getAllSavedBooksOnce()
            var updatedCount = 0
            val now = System.currentTimeMillis()
            for (item in savedList) {
                val dto = api.getVolumeById(item.bookId, BuildConfig.GOOGLE_BOOKS_API_KEY)
                val allowed = ContentFilter.filterSearchResults(dto.volumeInfo.title.orEmpty(), listOf(dto)).getOrNull()
                if (allowed.isNullOrEmpty()) {
                    dao.deleteSavedBook(item.bookId)
                    continue
                }
                val fresh = dto.toDomain()
                dao.updateSavedBookMetadata(
                    bookId = item.bookId,
                    title = fresh.title,
                    authors = fresh.authors,
                    publisher = fresh.publisher,
                    publishedYear = fresh.publishedYear,
                    pageCount = fresh.pageCount,
                    isbn = fresh.isbn,
                    averageRating = fresh.averageRating,
                    description = fresh.description,
                    categoriesSerialized = fresh.categories.joinToString("|"),
                    thumbnailUrl = fresh.thumbnailUrl,
                    isPublicDomain = fresh.isPublicDomain,
                    viewability = fresh.viewability,
                    webReaderLink = fresh.webReaderLink,
                    buyLink = fresh.buyLink,
                    infoLink = fresh.infoLink,
                    updatedAt = now
                )
                updatedCount++
            }
            Result.success(updatedCount)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
