package com.college.libnote.util

import android.util.LruCache
import androidx.core.text.HtmlCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okhttp3.Request
import java.net.URLEncoder

object PublicBookTextLoader {

    private val client by lazy {
        NetworkClientProvider.clientWithTimeouts(connectSec = 5, readSec = 7)
    }

    private val textMemoryCache = LruCache<String, String>(12)

    suspend fun fetchFullText(title: String, authors: String): Result<String> = withContext(Dispatchers.IO) {
        val cacheKey = "${title.trim().lowercase()}|${authors.trim().lowercase()}"
        textMemoryCache.get(cacheKey)?.let { cached ->
            return@withContext Result.success(cached)
        }

        val baseTitle = title
            .substringBefore("(")
            .substringBefore(":")
            .substringBefore("/")
            .substringBefore(".")
            .trim()
        val firstAuthor = authors.substringBefore(",").trim()

        val queries = buildList {
            if (firstAuthor.isNotBlank() && firstAuthor != "Автор не указан") {
                add("$baseTitle $firstAuthor")
            }
            add(baseTitle)
        }.distinct()

        // Параллельно ищем в русской Викитеке по всем вариантам запроса
        val wikiResults = coroutineScope {
            queries.map { q ->
                async(Dispatchers.IO) { fetchFromRussianWikisource(q) }
            }.awaitAll()
        }
        wikiResults.firstOrNull { it.isSuccess }?.let { success ->
            textMemoryCache.put(cacheKey, success.getOrThrow())
            return@withContext success
        }

        // Параллельно ищем в Project Gutenberg (Gutendex)
        val gutResults = coroutineScope {
            queries.map { q ->
                async(Dispatchers.IO) { fetchFromGutendex(q) }
            }.awaitAll()
        }
        gutResults.firstOrNull { it.isSuccess }?.let { success ->
            textMemoryCache.put(cacheKey, success.getOrThrow())
            return@withContext success
        }

        Result.failure(
            IllegalStateException(
                "Полный текст этой книги недоступен в открытых библиотеках (издание защищено авторским правом или отсутствует в оцифрованном виде)."
            )
        )
    }

    private fun executeGet(url: String, userAgent: String? = null): String? {
        return try {
            val reqBuilder = Request.Builder().url(url)
            if (userAgent != null) {
                reqBuilder.header("User-Agent", userAgent)
            }
            client.newCall(reqBuilder.build()).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string() else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchFromRussianWikisource(query: String): Result<String> {
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val host = listOf("ru", "wikisource", "org").joinToString(".")
            val searchUrl = "https://$host/w/api.php?action=query&list=search&srsearch=$encoded&format=json&srlimit=3"

            val searchBody = executeGet(searchUrl, "LibnoteCollegeApp/1.0")
                ?: return Result.failure(IllegalStateException("Викитека недоступна"))

            val searchResults = Json.parseToJsonElement(searchBody).jsonObject["query"]?.jsonObject
                ?.get("search")?.jsonArray ?: return Result.failure(IllegalStateException("Не найдено"))

            for (item in searchResults.take(2)) {
                val pageTitle = item.jsonObject["title"]?.jsonPrimitive?.content ?: continue
                val encodedPage = URLEncoder.encode(pageTitle, "UTF-8")
                val parseUrl = "https://$host/w/api.php?action=parse&page=$encodedPage&prop=text&format=json"
                val parseBody = executeGet(parseUrl, "LibnoteCollegeApp/1.0") ?: continue

                val htmlContent = Json.parseToJsonElement(parseBody).jsonObject["parse"]?.jsonObject
                    ?.get("text")?.jsonObject?.get("*")?.jsonPrimitive?.content ?: continue

                val plainText = HtmlCompat.fromHtml(htmlContent, HtmlCompat.FROM_HTML_MODE_LEGACY)
                    .toString()
                    .replace(Regex("\n{3,}"), "\n\n")
                    .trim()

                if (plainText.length >= 600) {
                    return Result.success(plainText)
                }
            }
            Result.failure(IllegalStateException("Полный текст не найден"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun fetchFromGutendex(query: String): Result<String> {
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val host = listOf("gutendex", "com").joinToString(".")
            val body = executeGet("https://$host/books/?search=$encoded")
                ?: return Result.failure(IllegalStateException("Архив недоступен"))

            val firstBook = Json.parseToJsonElement(body).jsonObject["results"]?.jsonArray
                ?.firstOrNull()?.jsonObject ?: return Result.failure(IllegalStateException("Не найдено"))

            val formats = firstBook["formats"]?.jsonObject
                ?: return Result.failure(IllegalStateException("Форматы не найдены"))

            val txtUrlStr = formats.entries.firstOrNull { (mime, _) ->
                mime.startsWith("text/plain")
            }?.value?.jsonPrimitive?.content
                ?: return Result.failure(IllegalStateException("Нет текстового формата"))

            val rawText = executeGet(txtUrlStr.replace("http://", "https://"))
                ?: return Result.failure(IllegalStateException("Ошибка загрузки текста"))

            val startMarker = "*** START OF"
            val startIdx = rawText.indexOf(startMarker)
            val cleanedText = if (startIdx != -1) {
                val afterLine = rawText.indexOf('\n', startIdx)
                if (afterLine != -1) rawText.substring(afterLine + 1).trim() else rawText
            } else {
                rawText.trim()
            }

            if (cleanedText.length < 300) {
                Result.failure(IllegalStateException("Текст слишком короткий"))
            } else {
                Result.success(cleanedText)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
