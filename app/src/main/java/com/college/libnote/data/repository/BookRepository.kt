package com.college.libnote.data.repository

import com.college.libnote.BuildConfig
import com.college.libnote.data.local.BookAnnotationEntity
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
    val userRating: Int?,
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
                BookAnnotationEntity(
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
            BookAnnotationEntity(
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

    suspend fun searchBooks(rawQuery: String, authorOnly: Boolean = false): SearchResult {
        val cleanQuery = rawQuery.trim()
        if (cleanQuery.isEmpty()) return SearchResult.Empty

        val apiQuery = if (authorOnly) "inauthor:\"$cleanQuery\"" else cleanQuery
        val normalizedTag = if (authorOnly) "author_${cleanQuery.lowercase()}" else cleanQuery.lowercase()

        ContentFilter.filterSearchResults(cleanQuery, emptyList()).onFailure { err ->
            return SearchResult.Error(err.message ?: "Доступ к материалам ограничен законодательством РФ.")
        }

        val now = System.currentTimeMillis()
        val cached = dao.getCachedSearch(normalizedTag)
            .filter { ContentFilter.isBookAllowedLocal(it.toDomain()) }
        val cachedTimestamp = cached.maxOfOrNull { it.cachedAtMillis } ?: 0L
        val isCacheStale = (now - cachedTimestamp) > CACHE_TTL_MILLIS

        if (!networkMonitor.isOnline()) {
            return if (cached.isNotEmpty()) {
                val ranked = rankBooksByShelfSimilarity(cached.map { it.toDomain() }).map { it.first }
                SearchResult.Success(
                    books = ranked,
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
                query = apiQuery,
                maxResults = 25,
                apiKey = BuildConfig.GOOGLE_BOOKS_API_KEY
            )
            val allowedDtos = ContentFilter.filterSearchResults(cleanQuery, response.items)
                .getOrElse { err ->
                    return SearchResult.Error(err.message ?: "Доступ к материалам ограничен законодательством РФ.")
                }
            val rawBooks = allowedDtos.map { it.toDomain() }

            if (rawBooks.isEmpty()) {
                SearchResult.Empty
            } else {
                dao.clearCacheForQuery(normalizedTag)
                dao.upsertCachedBooks(rawBooks.map { it.toCachedEntity(normalizedTag, now) })
                val rankedBooks = rankBooksByShelfSimilarity(rawBooks).map { it.first }
                SearchResult.Success(
                    books = rankedBooks,
                    isFromCache = false,
                    lastUpdatedMillis = now,
                    isStale = false
                )
            }
        } catch (e: Exception) {
            if (cached.isNotEmpty()) {
                val ranked = rankBooksByShelfSimilarity(cached.map { it.toDomain() }).map { it.first }
                SearchResult.Success(
                    books = ranked,
                    isFromCache = true,
                    lastUpdatedMillis = cachedTimestamp,
                    isStale = isCacheStale
                )
            } else {
                SearchResult.Error(e.localizedMessage ?: "Ошибка сети или Google Books API")
            }
        }
    }

    /**
     * Сортирует любой список книг так, чтобы первыми сверху шли книги,
     * похожие по тематике (жанрам) и авторам на сохранённые книги на полке.
     * Возвращает пару (Book, isSimilarToShelf).
     */
    suspend fun rankBooksByShelfSimilarity(books: List<Book>): List<Pair<Book, Boolean>> {
        val savedEntities = dao.getAllSavedBooksOnce()
        if (savedEntities.isEmpty()) return books.map { it to false }

        val likedGenres = mutableMapOf<String, Int>()
        val likedAuthors = mutableMapOf<String, Int>()
        val dislikedAuthors = mutableSetOf<String>()

        for (entity in savedEntities) {
            val rating = entity.userRating
            if (rating != null && rating in 1..2) {
                entity.authors.split(",").map { it.trim().lowercase() }.forEach { dislikedAuthors.add(it) }
                continue
            }
            // Вес: оценка 5 -> +3, оценка 4 -> +2, просто на полке без оценки -> +1
            val weight = when (rating) {
                5 -> 3
                4 -> 2
                3 -> 0
                else -> 1
            }
            if (weight > 0) {
                entity.categoriesSerialized.split("|")
                    .map { it.trim().lowercase() }
                    .filter { it.isNotBlank() }
                    .forEach { genre -> likedGenres[genre] = (likedGenres[genre] ?: 0) + weight }

                entity.authors.split(",")
                    .map { it.trim().lowercase() }
                    .filter { it.isNotBlank() && it != "автор не указан" }
                    .forEach { author -> likedAuthors[author] = (likedAuthors[author] ?: 0) + weight }
            }
        }

        return books.map { book ->
            var score = 0
            val bookGenresLower = book.categories.map { it.trim().lowercase() }
            val bookAuthorsLower = book.authorsList.map { it.trim().lowercase() }

            if (bookAuthorsLower.any { it in dislikedAuthors }) {
                score -= 10
            }
            for (g in bookGenresLower) {
                score += (likedGenres[g] ?: 0) * 2
            }
            for (a in bookAuthorsLower) {
                score += (likedAuthors[a] ?: 0) * 3
            }
            Triple(book, score, score > 0)
        }
            .sortedByDescending { it.second }
            .map { it.first to it.third }
    }

    suspend fun getRecommendedBooks(): List<Book> {
        val ratedEntities = dao.getRatedBooksOnce()
        if (ratedEntities.isEmpty()) return emptyList()

        val ratedBookIds = ratedEntities.map { it.bookId }.toSet()
        val ratedTitlesLower = ratedEntities.map { it.title.trim().lowercase() }.toSet()

        val likedBooks = ratedEntities.filter { (it.userRating ?: 0) >= 4 }
        if (likedBooks.isEmpty()) return emptyList()

        val dislikedBooks = ratedEntities.filter { (it.userRating ?: 0) in 1..2 }

        val authorScores = mutableMapOf<String, Int>()
        val authorDisplayNames = mutableMapOf<String, String>()
        for (entity in likedBooks) {
            val weight = if (entity.userRating == 5) 2 else 1
            val authors = entity.authors.split(",")
                .map { it.trim() }
                .filter { it.isNotBlank() && it != "Автор не указан" }
            for (author in authors) {
                val key = author.lowercase()
                authorScores[key] = (authorScores[key] ?: 0) + weight
                authorDisplayNames.putIfAbsent(key, author)
            }
        }

        val dislikedAuthors = dislikedBooks.flatMap { entity ->
            entity.authors.split(",")
                .map { it.trim().lowercase() }
                .filter { it.isNotBlank() && it != "автор не указан" }
        }.toSet()

        val genreScores = mutableMapOf<String, Int>()
        val genreDisplayNames = mutableMapOf<String, String>()
        for (entity in likedBooks) {
            val weight = if (entity.userRating == 5) 2 else 1
            val genres = entity.categoriesSerialized.split("|").map { it.trim() }.filter { it.isNotBlank() }
            for (genre in genres) {
                val key = genre.lowercase()
                genreScores[key] = (genreScores[key] ?: 0) + weight
                genreDisplayNames.putIfAbsent(key, genre)
            }
        }
        for (entity in dislikedBooks) {
            val genres = entity.categoriesSerialized.split("|").map { it.trim() }.filter { it.isNotBlank() }
            for (genre in genres) {
                val key = genre.lowercase()
                genreScores[key] = (genreScores[key] ?: 0) - 2
            }
        }

        val topAuthors = authorScores.entries
            .filter { it.key !in dislikedAuthors && it.value > 0 }
            .sortedByDescending { it.value }
            .take(3)
            .mapNotNull { authorDisplayNames[it.key] }

        val topGenres = genreScores.entries
            .filter { it.value > 0 }
            .sortedByDescending { it.value }
            .take(3)
            .mapNotNull { genreDisplayNames[it.key] }

        if (!networkMonitor.isOnline()) return emptyList()

        val candidates = mutableListOf<Pair<Book, Int>>()

        for (author in topAuthors) {
            try {
                val response = api.searchVolumes(
                    query = "inauthor:\"$author\"",
                    maxResults = 10,
                    apiKey = BuildConfig.GOOGLE_BOOKS_API_KEY
                )
                val allowed = ContentFilter.filterSearchResults(author, response.items).getOrNull().orEmpty()
                for (dto in allowed) {
                    val book = dto.toDomain()
                    candidates.add(book to 10)
                }
            } catch (_: Exception) { }
        }

        for (genre in topGenres) {
            try {
                val response = api.searchVolumes(
                    query = "subject:\"$genre\"",
                    maxResults = 10,
                    apiKey = BuildConfig.GOOGLE_BOOKS_API_KEY
                )
                val allowed = ContentFilter.filterSearchResults(genre, response.items).getOrNull().orEmpty()
                for (dto in allowed) {
                    val book = dto.toDomain()
                    candidates.add(book to 5)
                }
            } catch (_: Exception) { }
        }

        return candidates
            .filter { (book, _) ->
                val isAlreadyRated = book.id in ratedBookIds || book.title.trim().lowercase() in ratedTitlesLower
                val hasDislikedAuthor = book.authorsList.any { it.trim().lowercase() in dislikedAuthors }
                !isAlreadyRated && !hasDislikedAuthor && ContentFilter.isBookAllowedLocal(book)
            }
            .groupBy { it.first.id }
            .map { (_, pairs) ->
                val book = pairs.first().first
                val totalScore = pairs.sumOf { it.second }
                book to totalScore
            }
            .sortedByDescending { it.second }
            .map { it.first }
            .distinctBy { it.title.trim().lowercase() }
            .take(15)
    }
    suspend fun getBookDetails(bookId: String): BookDetailBundle {
        val saved = dao.getSavedBookById(bookId)
        val initialNote = saved?.userNote ?: ""
        val initialStatus = ReadingStatus.fromCode(saved?.readingStatus)
        val initialRating = saved?.userRating

        var resolvedBook: Book? = null

        if (networkMonitor.isOnline()) {
            try {
                val dto = api.getVolumeById(bookId, BuildConfig.GOOGLE_BOOKS_API_KEY)
                val allowed = ContentFilter.filterSearchResults(dto.volumeInfo.title.orEmpty(), listOf(dto)).getOrNull()
                if (allowed.isNullOrEmpty()) {
                    return BookDetailBundle(null, "", null, null, emptyList())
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
            userRating = initialRating,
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

    suspend fun saveBookWithNoteAndStatus(
        book: Book,
        note: String,
        status: ReadingStatus?,
        rating: Int? = null
    ) {
        if (!ContentFilter.isBookAllowedLocal(book)) return
        val existing = dao.getSavedBookById(book.id)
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
                userRating = rating ?: existing?.userRating,
                savedAtMillis = existing?.savedAtMillis ?: now,
                metadataUpdatedAtMillis = now
            )
        )
    }

    suspend fun rateBook(book: Book, rating: Int?) {
        if (!ContentFilter.isBookAllowedLocal(book)) return
        val validRating = rating?.coerceIn(1, 5)
        val existing = dao.getSavedBookById(book.id)
        val now = System.currentTimeMillis()

        if (existing != null) {
            dao.updateBookRating(book.id, validRating)
        } else {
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
                    userNote = "",
                    readingStatus = null,
                    userRating = validRating,
                    savedAtMillis = now,
                    metadataUpdatedAtMillis = now
                )
            )
        }
    }

    suspend fun deleteSavedBook(bookId: String) = dao.deleteSavedBook(bookId)

    suspend fun refreshSavedBooksMetadata(): kotlin.Result<Int> {
        if (!networkMonitor.isOnline()) {
            return kotlin.Result.failure(IllegalStateException("Нет подключения к интернету"))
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
            kotlin.Result.success(updatedCount)
        } catch (e: Exception) {
            kotlin.Result.failure(e)
        }
    }
}
