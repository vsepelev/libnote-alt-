package com.college.libnote.util

import com.college.libnote.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

data class ExternalRatingItem(
    val sourceName: String,
    val ratingValue: Double?,
    val maxScale: Int = 5,
    val votesCount: Int? = null
)

data class BookRatingsBundle(
    val isLoading: Boolean = false,
    val items: List<ExternalRatingItem> = emptyList()
)

object BookRatingsFetcher {

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun fetchAllRatings(
        title: String,
        authors: String,
        googleRating: Double?,
        isbn: String? = null
    ): BookRatingsBundle = withContext(Dispatchers.IO) {
        val cleanAuthor = authors.split(",").firstOrNull()?.takeIf { it != "Автор не указан" } ?: ""

        val deferredAll = listOf(
            async { fetchGoogleRatingWithFallback(title, cleanAuthor, googleRating) },
            async { fetchOpenLibraryRating(title, isbn) },
            async { fetchLiveLibRating(title, cleanAuthor) },
            async { fetchLitresRating(title, cleanAuthor) }
        )

        val items = deferredAll.awaitAll()
        BookRatingsBundle(
            isLoading = false,
            items = items
        )
    }

    private fun fetchGoogleRatingWithFallback(
        title: String,
        author: String,
        initialRating: Double?
    ): ExternalRatingItem {
        if (initialRating != null && initialRating in 0.5..5.0) {
            return ExternalRatingItem("Google Books", initialRating, 5)
        }
        return try {
            val query = listOf(title, author).filter { it.isNotBlank() }.joinToString(" ")
            val encoded = URLEncoder.encode(query, "UTF-8")
            val gbHost = listOf("www", "googleapis", "com").joinToString(".")
            val url = "https://$gbHost/books/v1/volumes?q=$encoded&maxResults=5&key=${BuildConfig.GOOGLE_BOOKS_API_KEY}"

            val body = executeGet(url) ?: return ExternalRatingItem("Google Books", null)
            val items = JSONObject(body).optJSONArray("items") ?: return ExternalRatingItem("Google Books", null)

            for (i in 0 until items.length()) {
                val volInfo = items.optJSONObject(i)?.optJSONObject("volumeInfo") ?: continue
                if (volInfo.has("averageRating") && !volInfo.isNull("averageRating")) {
                    val avg = volInfo.optDouble("averageRating", 0.0)
                    val count = volInfo.optInt("ratingsCount", 0)
                    if (avg in 0.5..5.0) {
                        val rounded = String.format(Locale.US, "%.1f", avg).toDouble()
                        return ExternalRatingItem("Google Books", rounded, 5, if (count > 0) count else null)
                    }
                }
            }
            ExternalRatingItem("Google Books", null)
        } catch (_: Exception) {
            ExternalRatingItem("Google Books", null)
        }
    }

    private fun fetchOpenLibraryRating(title: String, isbn: String?): ExternalRatingItem {
        val olHost = listOf("openlibrary", "org").joinToString(".")
        return try {
            // 1. Пробуем найти произведение напрямую по ISBN (связывает русские издания с основной карточкой)
            val cleanIsbn = isbn?.replace("[^0-9Xx]".toRegex(), "")?.takeIf { it.length == 10 || it.length == 13 }
            if (cleanIsbn != null) {
                val isbnBody = executeGet("https://$olHost/isbn/$cleanIsbn.json")
                if (isbnBody != null) {
                    val works = JSONObject(isbnBody).optJSONArray("works")
                    val workKey = works?.optJSONObject(0)?.optString("key")?.takeIf { it.startsWith("/works/") }
                    if (workKey != null) {
                        val byWork = fetchOpenLibraryWorkRatings(olHost, workKey)
                        if (byWork != null) return byWork
                    }
                }
            }

            // 2. Поиск только по названию (без кириллического имени автора, которое ломает поиск)
            val encodedTitle = URLEncoder.encode(title.trim(), "UTF-8")
            val searchUrl = "https://$olHost/search.json?title=$encodedTitle&limit=5&fields=key,ratings_average,ratings_count"
            val body = executeGet(searchUrl) ?: return ExternalRatingItem("Open Library", null)
            val docs = JSONObject(body).optJSONArray("docs") ?: return ExternalRatingItem("Open Library", null)

            for (i in 0 until docs.length()) {
                val doc = docs.optJSONObject(i) ?: continue
                if (doc.has("ratings_average") && !doc.isNull("ratings_average")) {
                    val avg = doc.optDouble("ratings_average", 0.0)
                    val count = doc.optInt("ratings_count", 0)
                    if (avg in 0.5..5.0) {
                        val rounded = String.format(Locale.US, "%.1f", avg).toDouble()
                        return ExternalRatingItem("Open Library", rounded, 5, if (count > 0) count else null)
                    }
                }
                val workKey = doc.optString("key").takeIf { it.startsWith("/works/") }
                if (workKey != null) {
                    val byWork = fetchOpenLibraryWorkRatings(olHost, workKey)
                    if (byWork != null) return byWork
                }
            }
            ExternalRatingItem("Open Library", null)
        } catch (_: Exception) {
            ExternalRatingItem("Open Library", null)
        }
    }

    private fun fetchOpenLibraryWorkRatings(olHost: String, workKey: String): ExternalRatingItem? {
        return try {
            val ratingsBody = executeGet("https://$olHost$workKey/ratings.json") ?: return null
            val summary = JSONObject(ratingsBody).optJSONObject("summary") ?: return null
            val avg = summary.optDouble("average", 0.0)
            val count = summary.optInt("count", 0)
            if (avg in 0.5..5.0 && count > 0) {
                val rounded = String.format(Locale.US, "%.1f", avg).toDouble()
                ExternalRatingItem("Open Library", rounded, 5, count)
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchLiveLibRating(title: String, author: String): ExternalRatingItem {
        return try {
            val query = listOf(title, author).filter { it.isNotBlank() }.joinToString(" ")
            val encoded = URLEncoder.encode(query, "UTF-8")
            val llHost = listOf("www", "livelib", "ru").joinToString(".")
            val searchUrl = "https://$llHost/find/$encoded"

            val html = executeGet(searchUrl) ?: return ExternalRatingItem("LiveLib", null)
            var rating = extractRatingNumber(html)

            if (rating == null) {
                val bookPath = Regex("""href="(/book/\d+[^"?#]*)"""").find(html)?.groupValues?.getOrNull(1)
                if (bookPath != null) {
                    val bookHtml = executeGet("https://$llHost$bookPath")
                    if (bookHtml != null) {
                        rating = extractRatingNumber(bookHtml)
                    }
                }
            }

            ExternalRatingItem("LiveLib", rating, 5)
        } catch (_: Exception) {
            ExternalRatingItem("LiveLib", null)
        }
    }

    private fun fetchLitresRating(title: String, author: String): ExternalRatingItem {
        return try {
            val query = listOf(title, author).filter { it.isNotBlank() }.joinToString(" ")
            val encoded = URLEncoder.encode(query, "UTF-8")
            val litresHost = listOf("www", "litres", "ru").joinToString(".")
            val searchUrl = "https://$litresHost/search/?q=$encoded"

            val html = executeGet(searchUrl) ?: return ExternalRatingItem("Литрес", null)
            var rating = extractRatingNumber(html)

            if (rating == null) {
                val bookPath = Regex("""href="(/book/[^"?#]+)"""").find(html)?.groupValues?.getOrNull(1)
                if (bookPath != null) {
                    val bookHtml = executeGet("https://$litresHost$bookPath")
                    if (bookHtml != null) {
                        rating = extractRatingNumber(bookHtml)
                    }
                }
            }

            ExternalRatingItem("Литрес", rating, 5)
        } catch (_: Exception) {
            ExternalRatingItem("Литрес", null)
        }
    }

    private fun extractRatingNumber(html: String): Double? {
        val patterns = listOf(
            Regex(""""ratingValue"\s*:\s*"?([1-5][.,]\d{1,2})"?"""),
            Regex("""itemprop="ratingValue"[^>]*content="([1-5][.,]\d{1,2})""""),
            Regex(""""rating"\s*:\s*"?([1-5][.,]\d{1,2})"?"""),
            Regex("""rating-value[^>]*>\s*([1-5][.,]\d{1,2})\s*<""")
        )
        for (regex in patterns) {
            val found = regex.findAll(html)
                .mapNotNull { it.groupValues.getOrNull(1)?.replace(",", ".")?.toDoubleOrNull() }
                .firstOrNull { it in 1.0..5.0 }
            if (found != null) {
                return String.format(Locale.US, "%.1f", found).toDouble()
            }
        }
        return null
    }

    private fun executeGet(url: String): String? {
        return try {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "LibnoteAndroidApp/1.0 (https://openlibrary.org)")
                .header("Accept-Language", "ru-RU,ru;q=0.9,en;q=0.8")
                .build()

            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) response.body?.string() else null
            }
        } catch (_: Exception) {
            null
        }
    }
}
