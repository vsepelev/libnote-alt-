package com.college.libnote.util

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class BookTranslator {

    fun needsTranslation(text: String): Boolean {
        val latinCount = text.count { it in 'a'..'z' || it in 'A'..'Z' }
        val cyrillicCount = text.count { it in 'а'..'я' || it in 'А'..'Я' }
        return latinCount > 10 && latinCount > cyrillicCount * 2
    }

    suspend fun translateToRussian(
        text: String,
        bookTitle: String = "",
        bookAuthors: String = ""
    ): Result<String> = withContext(Dispatchers.IO) {
        val cleanInput = text.replace(Regex("\\s+"), " ").trim()
        if (cleanInput.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Текст для перевода пуст"))
        }

        try {
            val host = listOf("translate", "googleapis", "com").joinToString(".")
            val url = URL("https://$host/translate_a/single?client=gtx&sl=auto&tl=ru&dt=t")
            val postBody = "q=${URLEncoder.encode(cleanInput, "UTF-8")}"

            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
                connectTimeout = 8000
                readTimeout = 8000
            }

            conn.outputStream.use { it.write(postBody.toByteArray(Charsets.UTF_8)) }

            val code = conn.responseCode
            if (code != 200) {
                conn.disconnect()
                return@withContext Result.failure(
                    IllegalStateException("Сервер перевода недоступен (код $code)")
                )
            }

            val response = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()

            val rootArray = Json.parseToJsonElement(response).jsonArray
            val sentencesArray = rootArray[0].jsonArray
            val translated = buildString {
                for (item in sentencesArray) {
                    val part = item.jsonArray[0].jsonPrimitive.content
                    append(part)
                }
            }.trim()

            if (translated.isBlank() || translated == cleanInput) {
                Result.failure(IllegalStateException("Не удалось перевести текст"))
            } else {
                Result.success(translated)
            }
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Ошибка сети при переводе: ${e.localizedMessage}"))
        }
    }
}
