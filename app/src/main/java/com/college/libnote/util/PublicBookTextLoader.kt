package com.college.libnote.util

import androidx.core.text.HtmlCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object PublicBookTextLoader {

    suspend fun fetchFullText(title: String, authors: String): Result<String> = withContext(Dispatchers.IO) {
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
        }

        for (q in queries) {
            val wikiRes = fetchFromRussianWikisource(q)
            if (wikiRes.isSuccess) return@withContext wikiRes
        }

        for (q in queries) {
            val gutRes = fetchFromGutendex(q)
            if (gutRes.isSuccess) return@withContext gutRes
        }

        Result.failure(
            IllegalStateException(
                "Полный текст этой книги недоступен в открытых библиотеках (издание защищено авторским правом или отсутствует в оцифрованном виде)."
            )
        )
    }

    private fun fetchFromRussianWikisource(query: String): Result<String> {
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val host = listOf("ru", "wikisource", "org").joinToString(".")
            val searchUrl = URL("https://$host/w/api.php?action=query&list=search&srsearch=$encoded&format=json&srlimit=5")

            val conn = (searchUrl.openConnection() as HttpURLConnection).apply {
                setRequestProperty("User-Agent", "LibnoteCollegeApp/1.0")
                connectTimeout = 8000
                readTimeout = 8000
            }
            if (conn.responseCode != 200) {
                conn.disconnect()
                return Result.failure(IllegalStateException("Викитека недоступна"))
            }
            val searchBody = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()

            val searchResults = Json.parseToJsonElement(searchBody).jsonObject["query"]?.jsonObject
                ?.get("search")?.jsonArray ?: return Result.failure(IllegalStateException("Не найдено"))

            // Перебираем до 3 найденных страниц, чтобы пропустить короткие оглавления и взять полный текст
            for (item in searchResults.take(3)) {
                val pageTitle = item.jsonObject["title"]?.jsonPrimitive?.content ?: continue
                val encodedPage = URLEncoder.encode(pageTitle, "UTF-8")
                val parseUrl = URL("https://$host/w/api.php?action=parse&page=$encodedPage&prop=text&format=json")
                val parseConn = (parseUrl.openConnection() as HttpURLConnection).apply {
                    setRequestProperty("User-Agent", "LibnoteCollegeApp/1.0")
                    connectTimeout = 8000
                    readTimeout = 10000
                }
                if (parseConn.responseCode != 200) {
                    parseConn.disconnect()
                    continue
                }
                val parseBody = parseConn.inputStream.bufferedReader().use { it.readText() }
                parseConn.disconnect()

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
            val searchUrl = URL("https://$host/books/?search=$encoded")

            val conn = (searchUrl.openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 8000
            }
            if (conn.responseCode != 200) {
                conn.disconnect()
                return Result.failure(IllegalStateException("Архив недоступен"))
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()

            val firstBook = Json.parseToJsonElement(body).jsonObject["results"]?.jsonArray
                ?.firstOrNull()?.jsonObject ?: return Result.failure(IllegalStateException("Не найдено"))

            val formats = firstBook["formats"]?.jsonObject
                ?: return Result.failure(IllegalStateException("Форматы не найдены"))

            val txtUrlStr = formats.entries.firstOrNull { (mime, _) ->
                mime.startsWith("text/plain")
            }?.value?.jsonPrimitive?.content
                ?: return Result.failure(IllegalStateException("Нет текстового формата"))

            val textConn = (URL(txtUrlStr.replace("http://", "https://")).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 8000
                readTimeout = 10000
            }
            if (textConn.responseCode != 200) {
                textConn.disconnect()
                return Result.failure(IllegalStateException("Ошибка загрузки текста"))
            }
            val rawText = textConn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            textConn.disconnect()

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
