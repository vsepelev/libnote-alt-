package com.college.libnote.util

import android.util.Base64
import com.college.libnote.data.remote.VolumeItemDto
import com.college.libnote.domain.model.Book
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

object ContentFilter {

    private const val SERVER_HOST = "127.0.0.1"
    private const val SERVER_PORT = 8000

    private val SHARED_SECRET = "Libnote_FSEM_2026_Secure_Key_#9821".toByteArray(Charsets.UTF_8)

    private val fallbackRoots = listOf(
        "книга единобожия", "китаб ат-таухид", "ат-тамими", "ат тамими",
        "майн кампф", "mein kampf", "моя борьба", "гитлер",
        "поваренная книга анархиста", "экстремизм", "терроризм", "суицид", "наркотик"
    )

    fun cleanText(text: String): String =
        text.lowercase()
            .replace('ё', 'е')
            .replace(Regex("[^a-zа-я0-9\\s-]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    suspend fun filterSearchResults(
        rawQuery: String,
        items: List<VolumeItemDto>
    ): Result<List<VolumeItemDto>> = withContext(Dispatchers.IO) {
        val cleanedQuery = cleanText(rawQuery)
        val preCleaned = items.filter { !it.volumeInfo.maturityRating.equals("MATURE", ignoreCase = true) }

        try {
            val plainPayload = buildJsonObject {
                put("query", cleanedQuery)
                putJsonArray("books") {
                    for (dto in preCleaned) {
                        addJsonObject {
                            put("id", dto.id)
                            put("title", cleanText(dto.volumeInfo.title.orEmpty()))
                            put("authors", cleanText(dto.volumeInfo.authors?.joinToString(" ").orEmpty()))
                            put("description", cleanText(dto.volumeInfo.description.orEmpty().take(350)))
                        }
                    }
                }
            }.toString()

            val encryptedEnvelope = encryptEnvelope(plainPayload)
            val url = URL("http://$SERVER_HOST:$SERVER_PORT/secure-filter")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                connectTimeout = 3500
                readTimeout = 3500
            }
            conn.outputStream.use { it.write(encryptedEnvelope.toByteArray(Charsets.UTF_8)) }

            if (conn.responseCode == 200) {
                val responseBody = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()

                val decryptedJson = Json.parseToJsonElement(decryptEnvelope(responseBody)).jsonObject
                val queryBlocked = decryptedJson["query_blocked"]?.jsonPrimitive?.booleanOrNull ?: false
                if (queryBlocked) {
                    val reason = decryptedJson["reason"]?.jsonPrimitive?.contentOrNull
                        ?: "Доступ к материалам ограничен законодательством РФ"
                    return@withContext Result.failure(SecurityException(reason))
                }

                val blockedIds = decryptedJson["blocked_ids"]?.jsonArray
                    ?.map { it.jsonPrimitive.content }
                    ?.toSet()
                    ?: emptySet()

                return@withContext Result.success(preCleaned.filter { it.id !in blockedIds })
            }
            conn.disconnect()
        } catch (_: Exception) {
            // Офлайн-резерв при выключенном сервере
        }

        if (fallbackRoots.any { root -> cleanedQuery.contains(root) }) {
            return@withContext Result.failure(
                SecurityException("Доступ к запрашиваемым материалам ограничен в соответствии с законодательством РФ.")
            )
        }

        val safeItems = preCleaned.filter { dto ->
            val combined = cleanText(
                "${dto.volumeInfo.title.orEmpty()} ${dto.volumeInfo.authors?.joinToString(" ").orEmpty()} ${dto.volumeInfo.description.orEmpty()}"
            )
            fallbackRoots.none { root -> combined.contains(root) }
        }
        Result.success(safeItems)
    }

    fun isBookAllowedLocal(book: Book): Boolean {
        val combined = cleanText("${book.title} ${book.authors} ${book.description}")
        return fallbackRoots.none { root -> combined.contains(root) }
    }

    private fun keystream(iv: ByteArray, length: Int): ByteArray {
        val out = ByteArrayOutputStream(length)
        var counter = 0
        while (out.size() < length) {
            val md = MessageDigest.getInstance("SHA-256")
            md.update(SHARED_SECRET)
            md.update(iv)
            md.update(ByteBuffer.allocate(4).putInt(counter).array())
            out.write(md.digest())
            counter++
        }
        return out.toByteArray().copyOf(length)
    }

    private fun hmacSha256Hex(iv: ByteArray, cipher: ByteArray): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(SHARED_SECRET, "HmacSHA256"))
        mac.update(iv)
        mac.update(cipher)
        return mac.doFinal().joinToString("") { "%02x".format(it) }
    }

    private fun encryptEnvelope(plainJson: String): String {
        val raw = plainJson.toByteArray(Charsets.UTF_8)
        val iv = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val stream = keystream(iv, raw.size)
        val cipher = ByteArray(raw.size) { i -> (raw[i].toInt() xor stream[i].toInt()).toByte() }
        val hmac = hmacSha256Hex(iv, cipher)

        return buildJsonObject {
            put("iv", Base64.encodeToString(iv, Base64.NO_WRAP))
            put("data", Base64.encodeToString(cipher, Base64.NO_WRAP))
            put("hmac", hmac)
        }.toString()
    }

    private fun decryptEnvelope(envelopeJson: String): String {
        val obj = Json.parseToJsonElement(envelopeJson).jsonObject
        val iv = Base64.decode(obj["iv"]!!.jsonPrimitive.content, Base64.NO_WRAP)
        val cipher = Base64.decode(obj["data"]!!.jsonPrimitive.content, Base64.NO_WRAP)
        val receivedHmac = obj["hmac"]!!.jsonPrimitive.content

        val expectedHmac = hmacSha256Hex(iv, cipher)
        if (!MessageDigest.isEqual(expectedHmac.toByteArray(), receivedHmac.toByteArray())) {
            throw SecurityException("Нарушена целостность ответа сервера (HMAC)")
        }

        val stream = keystream(iv, cipher.size)
        val plain = ByteArray(cipher.size) { i -> (cipher[i].toInt() xor stream[i].toInt()).toByte() }
        return String(plain, Charsets.UTF_8)
    }
}
