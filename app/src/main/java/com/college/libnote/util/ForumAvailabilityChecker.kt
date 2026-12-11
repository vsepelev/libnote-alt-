package com.college.libnote.util

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class ForumDiscussionResult(
    val isChecking: Boolean = false,
    val hasDiscussions: Boolean = false,
    val sourceName: String = "",
    val directDiscussionUrl: String? = null
)

object ForumAvailabilityChecker {

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun checkBookDiscussions(title: String, authors: String): ForumDiscussionResult =
        withContext(Dispatchers.IO) {
            val cleanTitle = title.substringBefore(":").substringBefore("(").trim()
            val cleanAuthor = authors.split(",").firstOrNull()?.takeIf { it != "Автор не указан" }?.trim().orEmpty()
            val query = listOf(cleanTitle, cleanAuthor).filter { it.isNotBlank() }.joinToString(" ")
            val encodedQuery = URLEncoder.encode(query, "UTF-8")

            val keywords = cleanTitle.lowercase()
                .replace("[^а-яa-z0-9\\s]".toRegex(), " ")
                .split("\\s+".toRegex())
                .filter { it.length >= 4 }

            // 1. Проверяем наличие страницы отзывов на Отзовике
            val otzovikHost = listOf("otzovik", "com").joinToString(".")
            val otzovikSearchUrl = "https://$otzovikHost/?search_text=$encodedQuery"
            val otzovikHtml = fetchHtml(otzovikSearchUrl)

            if (otzovikHtml != null) {
                val notFound = otzovikHtml.contains("ничего не найдено", ignoreCase = true) ||
                        otzovikHtml.contains("По вашему запросу ничего", ignoreCase = true)

                if (!notFound) {
                    val reviewLinkRegex = Regex("""href="(/reviews/[^"?#]+|https?://otzovik\.com/reviews/[^"?#]+)"""")
                    val matchedLink = reviewLinkRegex.findAll(otzovikHtml).firstOrNull { match ->
                        val start = (match.range.first - 200).coerceAtLeast(0)
                        val end = (match.range.last + 300).coerceAtMost(otzovikHtml.length)
                        val snippet = otzovikHtml.substring(start, end).lowercase()
                        keywords.isEmpty() || keywords.any { kw -> snippet.contains(kw) }
                    }?.groupValues?.getOrNull(1)

                    if (matchedLink != null) {
                        val fullUrl = if (matchedLink.startsWith("http")) matchedLink else "https://$otzovikHost$matchedLink"
                        return@withContext ForumDiscussionResult(
                            isChecking = false,
                            hasDiscussions = true,
                            sourceName = "Отзовик",
                            directDiscussionUrl = fullUrl
                        )
                    }
                }
            }

            // 2. Если на Отзовике нет — проверяем наличие обсуждений и рецензий на LiveLib
            val livelibHost = listOf("www", "livelib", "ru").joinToString(".")
            val encodedTitleOnly = URLEncoder.encode(cleanTitle, "UTF-8")
            val livelibSearchUrl = "https://$livelibHost/find/$encodedTitleOnly"
            val livelibHtml = fetchHtml(livelibSearchUrl)

            if (livelibHtml != null) {
                val bookLinkRegex = Regex("""href="(/book/\d+[^"?#]*)"""")
                val matchedBookPath = bookLinkRegex.findAll(livelibHtml).firstOrNull { match ->
                    val start = (match.range.first - 200).coerceAtLeast(0)
                    val end = (match.range.last + 350).coerceAtMost(livelibHtml.length)
                    val snippet = livelibHtml.substring(start, end).lowercase()
                    keywords.isEmpty() || keywords.any { kw -> snippet.contains(kw) }
                }?.groupValues?.getOrNull(1)

                if (matchedBookPath != null) {
                    val cleanBookPath = matchedBookPath.substringBefore("/reviews").removeSuffix("/")
                    return@withContext ForumDiscussionResult(
                        isChecking = false,
                        hasDiscussions = true,
                        sourceName = "LiveLib",
                        directDiscussionUrl = "https://$livelibHost$cleanBookPath/reviews"
                    )
                }
            }

            ForumDiscussionResult(
                isChecking = false,
                hasDiscussions = false,
                sourceName = "",
                directDiscussionUrl = null
            )
        }

    private fun fetchHtml(url: String): String? {
        return try {
            val request = Request.Builder()
                .url(url)
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
                )
                .header("Accept-Language", "ru-RU,ru;q=0.9")
                .build()

            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) response.body?.string() else null
            }
        } catch (_: Exception) {
            null
        }
    }
}
