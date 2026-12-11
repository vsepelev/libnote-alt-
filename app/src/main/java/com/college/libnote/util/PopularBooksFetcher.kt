package com.college.libnote.util

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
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
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val fallbackTopBooks = listOf(
        SourcedBookTitle("Мастер и Маргарита", "Читай-город"),
        SourcedBookTitle("1984", "LiveLib"),
        SourcedBookTitle("Преступление и наказание", "Читай-город"),
        SourcedBookTitle("Атомные привычки", "LiveLib"),
        SourcedBookTitle("Три товарища", "Читай-город"),
        SourcedBookTitle("Цветы для Элджернона", "LiveLib"),
        SourcedBookTitle("Дюна", "Читай-город"),
        SourcedBookTitle("Граф Монте-Кристо", "LiveLib"),
        SourcedBookTitle("Маленький принц", "Читай-город"),
        SourcedBookTitle("Портрет Дориана Грея", "LiveLib"),
        SourcedBookTitle("Sapiens. Краткая история человечества", "Читай-город"),
        SourcedBookTitle("Задача трёх тел", "LiveLib")
    )

    private val fallbackUpcomingBooks = listOf(
        SourcedBookTitle("Ветра зимы", "Ожидаемые новинки LiveLib"),
        SourcedBookTitle("Двери из камня", "Предзаказ Читай-город"),
        SourcedBookTitle("Проект «Аве Мария»", "Ожидаемые новинки LiveLib"),
        SourcedBookTitle("Тёмный лес", "Предзаказ Читай-город"),
        SourcedBookTitle("Вечная жизнь Смерти", "Ожидаемые новинки LiveLib"),
        SourcedBookTitle("Основание", "Предзаказ Читай-город"),
        SourcedBookTitle("Гиперион", "Ожидаемые новинки LiveLib"),
        SourcedBookTitle("Нейромант", "Предзаказ Читай-город")
    )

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

        // Загружаем все источники параллельно
        val results = coroutineScope {
            targets.map { (sourceName, url) ->
                async {
                    val html = fetchHtml(url)
                    sourceName to (if (html != null) extractTitlesFromHtml(html) else emptyList())
                }
            }.map { it.await() }
        }

        for ((sourceName, parsed) in results) {
            for (title in parsed) {
                if (seen.add(title.lowercase())) {
                    collected.add(SourcedBookTitle(title, sourceName))
                }
            }
        }

        if (collected.isEmpty()) {
            val filteredFallback = when (sourceFilter) {
                "CHITAI" -> fallbackTopBooks.filter { it.sourceName == "Читай-город" }
                "LIVELIB" -> fallbackTopBooks.filter { it.sourceName == "LiveLib" }
                else -> fallbackTopBooks
            }
            return@withContext filteredFallback.take(12)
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

        val results = coroutineScope {
            urls.map { (sourceName, url) ->
                async {
                    val html = fetchHtml(url)
                    sourceName to (if (html != null) extractTitlesFromHtml(html) else emptyList())
                }
            }.map { it.await() }
        }

        for ((sourceName, parsed) in results) {
            for (title in parsed) {
                if (seen.add(title.lowercase())) {
                    collected.add(SourcedBookTitle(title, sourceName))
                }
            }
        }

        if (collected.isEmpty()) {
            return@withContext fallbackUpcomingBooks
        }

        collected.take(12)
    }

    private fun extractTitlesFromHtml(html: String): List<String> {
        val titles = linkedSetOf<String>()
        val patterns = listOf(
            Regex("""data-chg-product-name="([^"]{3,90})""""),
            Regex("""class="[^"]*(?:product-title|brow-book-name|book-title|product-card__title)[^"]*"[^>]*>([^<]{3,90})<"""),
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
