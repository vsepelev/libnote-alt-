package com.college.libnote.util

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.FormBody
import okhttp3.Request

class BookTranslator {

    private val client by lazy {
        NetworkClientProvider.clientWithTimeouts(connectSec = 8, readSec = 8)
    }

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
            val formBody = FormBody.Builder(Charsets.UTF_8)
                .add("q", cleanInput)
                .build()

            val request = Request.Builder()
                .url("https://$host/translate_a/single?client=gtx&sl=auto&tl=ru&dt=t")
                .post(formBody)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
                .build()

            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("Сервер перевода недоступен (код ${resp.code})")
                    )
                }

                val response = resp.body?.string().orEmpty()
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
            }
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Ошибка сети при переводе: ${e.localizedMessage}"))
        }
    }
}
