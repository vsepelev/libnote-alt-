package com.college.libnote.util

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

data class SourcedBookTitle(
    val title: String,
    val sourceName: String // "Читай-город" или "LiveLib"
)

object PopularBooksFetcher {

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun fetchTopBookTitles(
        periodCode: String,
        sourceFilter: String = "ALL" // "ALL", "CHITAI", "LIVELIB"
    ): List<SourcedBookTitle> = withContext(Dispatchers.IO) {
        val chitaiHost = listOf("www", "chitai-gorod", "ru").joinToString(".")
        val livelibHost = listOf("www", "livelib", "ru").joinToString(".")

        val chitaiUrl = when (periodCode) {
            "WEEK" -> "https://$chitaiHost/collections/bestsellery-nedeli"
            "MONTH" -> "https://$chitaiHost/collections/bestsellery"
            "YEAR" -> "https://$chitaiHost/collections/bestsellery"
            else -> "https://$chitaiHost/collections/glavnye-knigi"
        }

        val livelibUrl = when (periodCode) {
            "WEEK" -> "https://$livelibHost/books/top/week"
            "MONTH" -> "https://$livelibHost/books/top/month"
            "YEAR" -> "https://$livelibHost/books/top/year"
            else -> "https://$livelibHost/books/top"
        }

        val targets = mutableListOf<Pair<String, String>>()
        if (sourceFilter == "ALL" || sourceFilter == "CHITAI") {
            targets.add("Читай-город" to chitaiUrl)
        }
        if (sourceFilter == "ALL" || sourceFilter == "LIVELIB") {
            targets.add("LiveLib" to livelibUrl)
        }

        val collected = mutableListOf<SourcedBookTitle>()
        val seen = mutableSetOf<String>()

        for ((sourceName, url) in targets) {
            val html = fetchHtml(url) ?: continue
            val parsed = extractTitlesFromHtml(html)
            for (title in parsed) {
                if (seen.add(title.lowercase())) {
                    collected.add(SourcedBookTitle(title, sourceName))
                }
            }
        }

        collected.take(12)
    }

    /**
     * Загружает названия ожидаемых книг (предзаказы / скоро в продаже) для раздела «Новинки».
     */
    suspend fun fetchUpcomingBookTitles(): List<SourcedBookTitle> = withContext(Dispatchers.IO) {
        val chitaiHost = listOf("www", "chitai-gorod", "ru").joinToString(".")
        val livelibHost = listOf("www", "livelib", "ru").joinToString(".")

        val urls = listOf(
            "Предзаказ Читай-город" to "https://$chitaiHost/collections/predzakaz",
            "Ожидаемые новинки LiveLib" to "https://$livelibHost/books/novelties"
        )

        val collected = mutableListOf<SourcedBookTitle>()
        val seen = mutableSetOf<String>()

        for ((sourceName, url) in urls) {
            val html = fetchHtml(url) ?: continue
            for (title in extractTitlesFromHtml(html)) {
                if (seen.add(title.lowercase())) {
                    collected.add(SourcedBookTitle(title, sourceName))
                }
            }
        }
        collected.take(12)
    }

    private fun extractTitlesFromHtml(html: String): List<String> {
        val titles = linkedSetOf<String>()
        val patterns = listOf(
            Regex("""data-chg-product-name="([^"]{3,90})""""),
            Regex("""class="[^"]*(?:product-title|brow-book-name|book-title)[^"]*"[^>]*>([^<]{3,90})<"""),
            Regex("""itemprop="name"[^>]*content="([^"]{3,90})"""")
        )

        val stopWords = setOf(
            "читать далее", "подробнее", "купить", "в корзину", "все книги",
            "бестселлеры", "новинки", "главная", "каталог", "livelib", "читай-город", "предзаказ"
        )

        for (regex in patterns) {
            for (match in regex.findAll(html)) {
                val raw = match.groupValues.getOrNull(1)
                    ?.replace("&quot;", "\"")
                    ?.replace("&laquo;", "«")
                    ?.replace("&raquo;", "»")
                    ?.replace("&nbsp;", " ")
                    ?.replace("\\s+".toRegex(), " ")
                    ?.trim()
                    ?: continue

                val lower = raw.lowercase()
                if (raw.length in 3..85 && stopWords.none { lower.contains(it) }) {
                    titles.add(raw)
                }
            }
            if (titles.size >= 12) break
        }
        return titles.toList()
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
