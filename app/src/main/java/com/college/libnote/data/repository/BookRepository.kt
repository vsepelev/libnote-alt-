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
import com.college.libnote.util.GenreUtils
import com.college.libnote.util.NetworkMonitor
import com.college.libnote.util.PopularBooksFetcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Year
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.*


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

data class PopularBookItem(
    val book: Book,
    val sourceBadge: String,
    val popularityScore: Int = 0
)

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

    private val googleApiSemaphore = kotlinx.coroutines.sync.Semaphore(3)

    private suspend fun <T> rateLimitedGoogleCall(block: suspend () -> T): T {
        googleApiSemaphore.acquire()
        return try {
            block()
        } finally {
            kotlinx.coroutines.delay(150L)
            googleApiSemaphore.release()
        }
    }

    private suspend fun <T> safeGoogleCall(block: suspend () -> T): T {
        return try {
            rateLimitedGoogleCall(block)
        } catch (e: retrofit2.HttpException) {
            if (e.code() == 429) {
                kotlinx.coroutines.delay(1200L)
                rateLimitedGoogleCall(block)
            } else {
                throw e
            }
        }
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

        if (!ContentFilter.isQueryAllowedLocal(cleanQuery)) {
            return SearchResult.Error("Доступ к материалам ограничен законодательством РФ.")
        }

        val apiQuery = if (authorOnly) "inauthor:\"$cleanQuery\"" else cleanQuery
        val normalizedTag = if (authorOnly) "author_${cleanQuery.lowercase()}" else cleanQuery.lowercase()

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
            val response = safeGoogleCall {
                api.searchVolumes(
                    query = apiQuery,
                    maxResults = 25,
                    apiKey = BuildConfig.GOOGLE_BOOKS_API_KEY
                )
            }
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
            val fallbackBooks = searchOpenLibraryFallback(cleanQuery, limit = 20)
            if (fallbackBooks.isNotEmpty()) {
                dao.clearCacheForQuery(normalizedTag)
                dao.upsertCachedBooks(fallbackBooks.map { it.toCachedEntity(normalizedTag, now) })
                val ranked = rankBooksByShelfSimilarity(fallbackBooks).map { it.first }
                SearchResult.Success(
                    books = ranked,
                    isFromCache = false,
                    lastUpdatedMillis = now,
                    isStale = false
                )
            } else if (cached.isNotEmpty()) {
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

    suspend fun getCachedPopularBooks(
        periodCode: String,
        sourceCode: String,
        categoriesRu: Set<String>
    ): List<PopularBookItem> {
        val catPart = if (categoriesRu.isEmpty()) "all" else categoriesRu.sorted().joinToString("_")
        val cacheKey = "pop_${periodCode}_${sourceCode}_$catPart"
        return dao.getCachedSearch(cacheKey)
            .map { it.toDomain() }
            .filter { ContentFilter.isBookAllowedLocal(it) }
            .mapIndexed { idx, b ->
                PopularBookItem(
                    book = b,
                    sourceBadge = if (sourceCode == "ALL") "Топ" else sourceCode,
                    popularityScore = (98 - idx * 2).coerceAtLeast(50)
                )
            }
    }

    suspend fun getCachedUpcomingBooks(): List<PopularBookItem> {
        return dao.getCachedSearch("upcoming_future_books")
            .map { it.toDomain() }
            .filter { ContentFilter.isBookAllowedLocal(it) }
            .map { PopularBookItem(it, "Ожидается выход") }
    }


    suspend fun getPopularBooks(
        periodCode: String,
        sourceCode: String = "ALL",
        categoriesRu: Set<String> = emptySet()
    ): List<PopularBookItem> {
        val catsKey = if (categoriesRu.isEmpty()) "all" else categoriesRu.sorted().joinToString("_")
        val cacheKey = "pop_${periodCode}_${sourceCode}_$catsKey"
        val currentYear = Year.now().value

        if (!networkMonitor.isOnline()) {
            val cached = dao.getCachedSearch(cacheKey)
            return cached.map { it.toDomain() }
                .filter { ContentFilter.isBookAllowedLocal(it) }
                .mapIndexed { idx, b -> PopularBookItem(b, "Из кэша", (90 - idx * 3).coerceAtLeast(40)) }
        }

        return try {
            val bookScores = mutableMapOf<String, MutableList<Pair<String, Int>>>()
            val bookObjects = mutableMapOf<String, Book>()

            fun registerCandidate(book: Book, sourceLabel: String, baseRankScore: Int) {
                val key = book.title.trim().lowercase()
                if (key.isBlank() || !ContentFilter.isBookAllowedLocal(book)) return

                val matchedGenresCount = if (categoriesRu.isEmpty()) {
                    1
                } else {
                    book.categories.count { raw ->
                        val ru = GenreUtils.translateGenreToRu(raw)
                        categoriesRu.any { sel -> ru.equals(sel, ignoreCase = true) || raw.equals(sel, ignoreCase = true) }
                    }
                }
                if (categoriesRu.isNotEmpty() && matchedGenresCount == 0) return

                val ratingPoints = ((book.averageRating ?: 3.8) * 4.0).toInt().coerceIn(0, 20)
                val genreBonus = if (categoriesRu.size > 1) matchedGenresCount * 8 else 0
                val yearInt = book.publishedYear.trim().take(4).toIntOrNull() ?: 0
                val freshnessBonus = if (yearInt >= currentYear - 1) 5 else 0

                val totalEntryScore = baseRankScore + ratingPoints + genreBonus + freshnessBonus
                bookObjects.putIfAbsent(key, book)
                bookScores.getOrPut(key) { mutableListOf() }.add(sourceLabel to totalEntryScore)
            }

            // 1. Параллельно загружаем книги из топов Читай-город / LiveLib
            if (sourceCode != "GOOGLE") {
                val realTopTitles = PopularBooksFetcher.fetchTopBookTitles(periodCode, sourceCode)
                val topMatches = coroutineScope {
                    realTopTitles.take(12).mapIndexed { index, entry ->
                        async {
                            try {
                                val res = safeGoogleCall { api.searchVolumes(
                                    query = "\"${entry.title}\"",
                                    maxResults = 3,
                                    apiKey = BuildConfig.GOOGLE_BOOKS_API_KEY
                                ) }
                                val allowed = ContentFilter.filterSearchResults(entry.title, res.items).getOrNull().orEmpty()
                                val bestMatch = allowed.map { it.toDomain() }
                                    .sortedByDescending { (if (it.thumbnailUrl != null) 2 else 0) + (if (it.averageRating != null) 1 else 0) }
                                    .firstOrNull()
                                Triple(index, entry, bestMatch)
                            } catch (_: Exception) {
                                Triple(index, entry, null)
                            }
                        }
                    }.awaitAll()
                }

                for ((index, entry, bestMatch) in topMatches) {
                    if (bestMatch != null) {
                        val rankPoints = (45 - index * 2.5).toInt().coerceAtLeast(18)
                        registerCandidate(bestMatch, "Топ ${entry.sourceName}", rankPoints)
                    }
                }
            }

            // 2. Параллельный поиск по выбранным категориям в Google Books API
            if (sourceCode == "ALL" || sourceCode == "GOOGLE" || bookObjects.size < 10) {
                val baseQuery = when (periodCode) {
                    "WEEK" -> "новинки книг бестселлеры $currentYear"
                    "MONTH" -> "бестселлеры $currentYear"
                    "YEAR" -> "лучшие книги ${currentYear - 1} $currentYear"
                    else -> "мировая классика бестселлеры"
                }
                val orderParam = if (periodCode == "WEEK" || periodCode == "MONTH") "newest" else "relevance"
                val queriesToRun = if (categoriesRu.isEmpty()) {
                    listOf(baseQuery)
                } else {
                    categoriesRu.map { cat -> "$cat $baseQuery" }
                }

                val categoryResults = coroutineScope {
                    queriesToRun.map { q ->
                        async {
                            try {
                                val response = safeGoogleCall { api.searchVolumes(
                                    query = q,
                                    maxResults = 15,
                                    orderBy = orderParam,
                                    apiKey = BuildConfig.GOOGLE_BOOKS_API_KEY
                                ) }
                                val allowedDtos = ContentFilter.filterSearchResults(q, response.items).getOrNull().orEmpty()
                                allowedDtos.map { it.toDomain() }
                                    .filter { book ->
                                        val year = book.publishedYear.trim().take(4).toIntOrNull() ?: 0
                                        when (periodCode) {
                                            "WEEK", "MONTH" -> year >= currentYear - 2 || year == 0
                                            "YEAR" -> year >= currentYear - 3 || year == 0
                                            else -> true
                                        }
                                    }
                            } catch (_: Exception) {
                                emptyList()
                            }
                        }
                    }.awaitAll()
                }

                for (books in categoryResults) {
                    books.forEachIndexed { idx, book ->
                        val rankPoints = (35 - idx * 1.5).toInt().coerceAtLeast(12)
                        registerCandidate(book, "Google Books", rankPoints)
                    }
                }
            }

            if (bookObjects.isEmpty()) {
                val fallbackQuery = if (categoriesRu.isEmpty()) {
                    "bestsellers $currentYear"
                } else {
                    "${categoriesRu.first()} $currentYear"
                }
                searchOpenLibraryFallback(fallbackQuery, limit = 20).forEachIndexed { idx, book ->
                    registerCandidate(book, "Open Library", (40 - idx).coerceAtLeast(15))
                }
            }

            val finalRanked = bookObjects.map { (key, book) ->
                val entries = bookScores[key].orEmpty()
                val maxSingleScore = entries.maxOfOrNull { it.second } ?: 30
                val distinctSources = entries.map { it.first }.distinct()
                val crossSourceBonus = if (distinctSources.size > 1) (distinctSources.size - 1) * 15 else 0
                val coverBonus = if (book.thumbnailUrl != null) 5 else 0

                val finalScore = (maxSingleScore + crossSourceBonus + coverBonus).coerceIn(25, 99)
                val badge = if (distinctSources.size > 1) {
                    distinctSources.joinToString(" + ")
                } else {
                    distinctSources.firstOrNull() ?: "Рейтинг"
                }
                PopularBookItem(book = book, sourceBadge = badge, popularityScore = finalScore)
            }
                .sortedByDescending { it.popularityScore }
                .take(25)

            if (finalRanked.isNotEmpty()) {
                val now = System.currentTimeMillis()
                dao.clearCacheForQuery(cacheKey)
                dao.upsertCachedBooks(finalRanked.map { it.book.toCachedEntity(cacheKey, now) })
            }
            finalRanked
        } catch (_: Exception) {
            dao.getCachedSearch(cacheKey)
                .map { it.toDomain() }
                .filter { ContentFilter.isBookAllowedLocal(it) }
                .mapIndexed { idx, b -> PopularBookItem(b, "Из кэша", (85 - idx * 3).coerceAtLeast(40)) }
        }

    }

    suspend fun getUpcomingBooks(): List<PopularBookItem> {
        val cacheKey = "upcoming_future_books"
        val nextYear = Year.now().value + 1

        if (!networkMonitor.isOnline()) {
            return dao.getCachedSearch(cacheKey)
                .map { it.toDomain() }
                .filter { ContentFilter.isBookAllowedLocal(it) }
                .map { PopularBookItem(it, "Ожидается выход") }
        }

        return try {
            val resultItems = mutableListOf<PopularBookItem>()
            val seenTitles = mutableSetOf<String>()

            val upcomingTitles = PopularBooksFetcher.fetchUpcomingBookTitles()
            val upcomingMatches = coroutineScope {
                upcomingTitles.take(8).map { entry ->
                    async {
                        try {
                            val res = safeGoogleCall { api.searchVolumes(
                                query = "\"${entry.title}\"",
                                maxResults = 3,
                                apiKey = BuildConfig.GOOGLE_BOOKS_API_KEY
                            ) }
                            val allowed = ContentFilter.filterSearchResults(entry.title, res.items).getOrNull().orEmpty()
                            entry.sourceName to allowed.map { it.toDomain() }.firstOrNull()
                        } catch (_: Exception) {
                            entry.sourceName to null
                        }
                    }
                }.awaitAll()
            }

            for ((sourceName, best) in upcomingMatches) {
                if (best != null && seenTitles.add(best.title.trim().lowercase())) {
                    resultItems.add(PopularBookItem(best, sourceName))
                }
            }

            val queries = listOf("книги $nextYear предзаказ новинки", "forthcoming books $nextYear")
            val apiFutureLists = coroutineScope {
                queries.map { q ->
                    async {
                        try {
                            val response = safeGoogleCall { api.searchVolumes(
                                query = q,
                                maxResults = 15,
                                orderBy = "newest",
                                apiKey = BuildConfig.GOOGLE_BOOKS_API_KEY
                            ) }
                            val allowed = ContentFilter.filterSearchResults(q, response.items).getOrNull().orEmpty()
                            allowed.map { it.toDomain() }
                                .sortedByDescending { it.publishedYear.trim().take(4).toIntOrNull() ?: 0 }
                        } catch (_: Exception) {
                            emptyList()
                        }
                    }
                }.awaitAll()
            }

            for (futureBooks in apiFutureLists) {
                for (book in futureBooks) {
                    if (resultItems.size >= 20) break
                    if (seenTitles.add(book.title.trim().lowercase())) {
                        val yearInt = book.publishedYear.trim().take(4).toIntOrNull() ?: 0
                        val label = if (yearInt >= nextYear) "Выход в $yearInt г." else "Скоро в продаже"
                        resultItems.add(PopularBookItem(book, label))
                    }
                }
            }

            if (resultItems.isEmpty()) {
                searchOpenLibraryFallback("new books $nextYear", limit = 20).forEach { book ->
                    if (seenTitles.add(book.title.trim().lowercase())) {
                        resultItems.add(PopularBookItem(book, "Open Library"))
                    }
                }
            }

            if (resultItems.isNotEmpty()) {
                val now = System.currentTimeMillis()
                dao.clearCacheForQuery(cacheKey)
                dao.upsertCachedBooks(resultItems.map { it.book.toCachedEntity(cacheKey, now) })
            }
            resultItems
        } catch (_: Exception) {
            dao.getCachedSearch(cacheKey)
                .map { it.toDomain() }
                .filter { ContentFilter.isBookAllowedLocal(it) }
                .map { PopularBookItem(it, "Ожидается выход") }
        }
    }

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
            .filter { (key, score) -> key !in dislikedAuthors && score > 0 }
            .sortedByDescending { (_, score) -> score }
            .take(3)
            .mapNotNull { (key, _) -> authorDisplayNames[key] }

        val topGenres = genreScores.entries
            .filter { (_, score) -> score > 0 }
            .sortedByDescending { (_, score) -> score }
            .take(3)
            .mapNotNull { (key, _) -> genreDisplayNames[key] }

        if (!networkMonitor.isOnline()) return emptyList()

        val candidates = coroutineScope {
            val authorJobs = topAuthors.map { author ->
                async {
                    try {
                        val response = safeGoogleCall { api.searchVolumes(
                            query = "inauthor:\"$author\"",
                            maxResults = 10,
                            apiKey = BuildConfig.GOOGLE_BOOKS_API_KEY
                        ) }
                        val allowed = ContentFilter.filterSearchResults(author, response.items).getOrNull().orEmpty()
                        allowed.map { it.toDomain() to 10 }
                    } catch (_: Exception) {
                        emptyList()
                    }
                }
            }
            val genreJobs = topGenres.map { genre ->
                async {
                    try {
                        val response = safeGoogleCall { api.searchVolumes(
                            query = "subject:\"$genre\"",
                            maxResults = 10,
                            apiKey = BuildConfig.GOOGLE_BOOKS_API_KEY
                        ) }
                        val allowed = ContentFilter.filterSearchResults(genre, response.items).getOrNull().orEmpty()
                        allowed.map { it.toDomain() to 5 }
                    } catch (_: Exception) {
                        emptyList()
                    }
                }
            }
            (authorJobs + genreJobs).awaitAll().flatten()
        }

        if (candidates.isEmpty()) {
            val seedQuery = topAuthors.firstOrNull() ?: topGenres.firstOrNull() ?: "bestsellers"
            return searchOpenLibraryFallback(seedQuery, limit = 15)
                .filter { book ->
                    book.id !in ratedBookIds &&
                            book.title.trim().lowercase() !in ratedTitlesLower &&
                            ContentFilter.isBookAllowedLocal(book)
                }
                .take(15)
        }

        return candidates
            .filter { (book, _) ->
                val isAlreadyRated = book.id in ratedBookIds || book.title.trim().lowercase() in ratedTitlesLower
                val hasDislikedAuthor = book.authorsList.any { it.trim().lowercase() in dislikedAuthors }
                !isAlreadyRated && !hasDislikedAuthor && ContentFilter.isBookAllowedLocal(book)
            }
            .groupBy { (book, _) -> book.id }
            .map { (_, pairs) ->
                val book = pairs.first().first
                val totalScore = pairs.sumOf { (_, score) -> score }
                book to totalScore
            }
            .sortedByDescending { (_, totalScore) -> totalScore }
            .map { (book, _) -> book }
            .distinctBy { it.title.trim().lowercase() }
            .take(15)
    }

    suspend fun getBookDetails(bookId: String): BookDetailBundle {
        val saved = dao.getSavedBookById(bookId)
        val initialNote = saved?.userNote ?: ""
        val initialStatus = ReadingStatus.fromCode(saved?.readingStatus)
        val initialRating = saved?.userRating

        var resolvedBook: Book? = null

        if (!bookId.startsWith("ol_") && networkMonitor.isOnline()) {
            try {
                val dto = safeGoogleCall { api.getVolumeById(bookId, BuildConfig.GOOGLE_BOOKS_API_KEY) }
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

        if (resolvedBook == null && bookId.startsWith("ol_") && networkMonitor.isOnline()) {
            resolvedBook = fetchOpenLibraryWorkDetails(bookId)
            if (resolvedBook != null) {
                dao.upsertCachedBooks(listOf(resolvedBook.toCachedEntity("detail_$bookId", System.currentTimeMillis())))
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
            val response = safeGoogleCall { api.searchVolumes(
                query = authorQuery,
                maxResults = 10,
                apiKey = BuildConfig.GOOGLE_BOOKS_API_KEY
            ) }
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
                val dto = safeGoogleCall { api.getVolumeById(item.bookId, BuildConfig.GOOGLE_BOOKS_API_KEY) }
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
    suspend fun searchMoviesByBook(rawBookQuery: String): Pair<List<com.college.libnote.domain.model.MovieAdaptation>, String?> {
        val cleanQuery = rawBookQuery.trim()
        if (cleanQuery.isEmpty()) return emptyList<com.college.libnote.domain.model.MovieAdaptation>() to null

        ContentFilter.filterSearchResults(cleanQuery, emptyList()).getOrThrow()

        var resolvedTitle: String? = null
        var resolvedAuthor: String? = null
        try {
            val response = safeGoogleCall { api.searchVolumes(
                query = cleanQuery,
                maxResults = 3,
                apiKey = BuildConfig.GOOGLE_BOOKS_API_KEY
            ) }
            val allowed = ContentFilter.filterSearchResults(cleanQuery, response.items).getOrNull().orEmpty()
            val topBook = allowed.map { it.toDomain() }.firstOrNull()
            if (topBook != null) {
                resolvedTitle = topBook.title
                resolvedAuthor = topBook.authorsList.firstOrNull()
            }
        } catch (_: Exception) { }

        val adaptations = com.college.libnote.util.MovieAdaptationFetcher.findAdaptationsByBook(
            userQuery = cleanQuery,
            matchedBookTitle = resolvedTitle,
            matchedBookAuthor = resolvedAuthor
        )
        return adaptations to (resolvedTitle ?: cleanQuery)
    }

    private suspend fun fetchOpenLibraryWorkDetails(bookId: String): Book? {
        return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val workKey = "/works/${bookId.removePrefix("ol_")}"
                val host = listOf("openlibrary", "org").joinToString(".")
                val coversHost = listOf("covers", "openlibrary", "org").joinToString(".")
                val req = okhttp3.Request.Builder()
                    .url("https://$host$workKey.json")
                    .header("User-Agent", "LibnoteApp/1.0")
                    .build()
                val body = com.college.libnote.util.NetworkClientProvider.clientWithTimeouts(6, 10)
                    .newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) resp.body?.string() else null
                    } ?: return@withContext null

                val obj = Json.parseToJsonElement(body).jsonObject
                val title = obj["title"]?.jsonPrimitive?.content ?: return@withContext null
                val descEl = obj["description"]
                val description = when {
                    descEl is JsonPrimitive -> descEl.contentOrNull.orEmpty()
                    descEl is JsonObject -> descEl["value"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    else -> ""
                }
                val coverId = obj["covers"]?.jsonArray?.firstOrNull()?.jsonPrimitive?.longOrNull
                val thumb = coverId?.let { "https://$coversHost/b/id/$it-L.jpg" }
                val subjects = obj["subjects"]?.jsonArray?.take(5)
                    ?.mapNotNull { it.jsonPrimitive.contentOrNull } ?: emptyList()

                Book(
                    id = bookId,
                    title = title,
                    authors = "Open Library",
                    authorsList = emptyList(),
                    publisher = "Open Library",
                    publishedYear = "",
                    pageCount = null,
                    isbn = null,
                    averageRating = null,
                    categories = subjects,
                    description = description,
                    thumbnailUrl = thumb,
                    isPublicDomain = true,
                    viewability = "PARTIAL",
                    webReaderLink = "https://$host$workKey",
                    buyLink = null,
                    infoLink = "https://$host$workKey"
                ).takeIf { ContentFilter.isBookAllowedLocal(it) }
            } catch (_: Exception) {
                null
            }
        }
    }

    private suspend fun searchOpenLibraryFallback(query: String, limit: Int = 15): List<Book> {
        return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val encoded = java.net.URLEncoder.encode(query, "UTF-8")
                val host = listOf("openlibrary", "org").joinToString(".")
                val coversHost = listOf("covers", "openlibrary", "org").joinToString(".")
                val url = "https://$host/search.json?q=$encoded&limit=$limit"
                val req = okhttp3.Request.Builder()
                    .url(url)
                    .header("User-Agent", "LibnoteApp/1.0")
                    .build()
                val body = com.college.libnote.util.NetworkClientProvider.clientWithTimeouts(6, 10)
                    .newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) resp.body?.string() else null
                    } ?: return@withContext emptyList()

                val root = Json.parseToJsonElement(body).jsonObject
                val docs = root["docs"]?.jsonArray ?: return@withContext emptyList()

                docs.mapNotNull { el ->
                    val obj = el.jsonObject
                    val key = obj["key"]?.jsonPrimitive?.content ?: return@mapNotNull null
                    val title = obj["title"]?.jsonPrimitive?.content ?: return@mapNotNull null
                    val authorsList = obj["author_name"]?.jsonArray
                        ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                        ?: emptyList()
                    val year = obj["first_publish_year"]?.jsonPrimitive?.intOrNull?.toString() ?: ""
                    val coverId = obj["cover_i"]?.jsonPrimitive?.longOrNull
                    val thumb = coverId?.let { "https://$coversHost/b/id/$it-M.jpg" }
                    val subjects = obj["subject"]?.jsonArray
                        ?.take(4)
                        ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                        ?: emptyList()
                    val rating = obj["ratings_average"]?.jsonPrimitive?.doubleOrNull
                    val pages = obj["number_of_pages_median"]?.jsonPrimitive?.intOrNull

                    Book(
                        id = "ol_${key.removePrefix("/works/")}",
                        title = title,
                        authors = if (authorsList.isEmpty()) "Автор не указан" else authorsList.joinToString(", "),
                        authorsList = authorsList,
                        publisher = "Open Library",
                        publishedYear = year,
                        pageCount = pages,
                        isbn = null,
                        averageRating = rating,
                        categories = subjects,
                        description = "",
                        thumbnailUrl = thumb,
                        isPublicDomain = true,
                        viewability = "PARTIAL",
                        webReaderLink = "https://$host$key",
                        buyLink = null,
                        infoLink = "https://$host$key"
                    )
                }.filter { ContentFilter.isBookAllowedLocal(it) }
            } catch (_: Exception) {
                emptyList()
            }
        }
    }



}
