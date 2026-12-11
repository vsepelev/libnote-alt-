package com.college.libnote.util

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class StoreOffer(
    val storeName: String,
    val mapQueryName: String,
    val isAvailable: Boolean,
    val priceText: String?,
    val productUrl: String
)

data class StoreAvailabilityResult(
    val isChecking: Boolean = false,
    val offers: List<StoreOffer> = emptyList(),
    val statusText: String = ""
) {
    val availableOffers: List<StoreOffer>
        get() = offers.filter { it.isAvailable }

    val hasAnyAvailable: Boolean
        get() = availableOffers.isNotEmpty()
}

object StoreAvailabilityChecker {

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun checkAllStores(title: String, authors: String): StoreAvailabilityResult =
        withContext(Dispatchers.IO) {
            val cleanAuthor = authors.split(",").firstOrNull()?.takeIf { it != "Автор не указан" } ?: ""
            val query = listOf(title, cleanAuthor).filter { it.isNotBlank() }.joinToString(" ")
            val encoded = URLEncoder.encode(query, "UTF-8")
            val encodedTitleOnly = URLEncoder.encode(title.trim(), "UTF-8")

            // Значимые слова из названия книги (> 3 букв) для защиты от перехвата случайных баннеров
            val titleKeywords = title.lowercase()
                .replace("[^а-яa-z0-9\\s]".toRegex(), " ")
                .split("\\s+".toRegex())
                .filter { it.length >= 4 }

            val chitaiBase = "https://" + listOf("www", "chitai-gorod", "ru").joinToString(".")
            val mdkBase = "https://" + listOf("mdk-arbat", "ru").joinToString(".")
            val bookvoedBase = "https://" + listOf("www", "bookvoed", "ru").joinToString(".")

            val checks = listOf(
                async {
                    checkSingleStore(
                        storeName = "Читай-город",
                        mapQueryName = "Читай-город книжный магазин",
                        searchUrl = "$chitaiBase/search?phrase=$encoded",
                        baseUrl = chitaiBase,
                        productLinkRegex = Regex("""href="(/product/[^"?#]+)""""),
                        titleKeywords = titleKeywords
                    )
                },
                async {
                    checkSingleStore(
                        storeName = "Московский дом книги",
                        mapQueryName = "Московский дом книги",
                        searchUrl = "$mdkBase/catalog?q=$encodedTitleOnly",
                        baseUrl = mdkBase,
                        productLinkRegex = Regex("""href="(/book/[^"?#]+)""""),
                        titleKeywords = titleKeywords
                    )
                },
                async {
                    checkSingleStore(
                        storeName = "Буквоед",
                        mapQueryName = "Буквоед книжный магазин",
                        searchUrl = "$bookvoedBase/search?q=$encoded",
                        baseUrl = bookvoedBase,
                        productLinkRegex = Regex("""href="(/product/[^"?#]+|/book\?id=[^"&]+)""""),
                        titleKeywords = titleKeywords
                    )
                }
            )

            val results = checks.awaitAll()
            val availableCount = results.count { it.isAvailable }
            val summary = when {
                availableCount > 0 -> "В наличии в $availableCount из ${results.size} сетей"
                else -> "В розничных сетях не найдено — проверьте онлайн"
            }

            StoreAvailabilityResult(
                isChecking = false,
                offers = results,
                statusText = summary
            )
        }

    private fun checkSingleStore(
        storeName: String,
        mapQueryName: String,
        searchUrl: String,
        baseUrl: String,
        productLinkRegex: Regex,
        titleKeywords: List<String>
    ): StoreOffer {
        return try {
            val html = fetchHtml(searchUrl) ?: return StoreOffer(storeName, mapQueryName, false, null, searchUrl)

            val notFound = html.contains("ничего не найдено", ignoreCase = true) ||
                    html.contains("не нашлось", ignoreCase = true) ||
                    html.contains("товары не найдены", ignoreCase = true) ||
                    html.contains("К сожалению, по вашему запросу", ignoreCase = true)

            if (notFound) {
                return StoreOffer(storeName, mapQueryName, false, null, searchUrl)
            }

            // Перебираем найденные ссылки на книги и выбираем ту, рядом с которой в HTML есть слова из названия нашей книги
            val allMatches = productLinkRegex.findAll(html).toList()
            val matchedPath = allMatches.firstOrNull { match ->
                val start = (match.range.first - 250).coerceAtLeast(0)
                val end = (match.range.last + 450).coerceAtMost(html.length)
                val contextSnippet = html.substring(start, end).lowercase()
                titleKeywords.isEmpty() || titleKeywords.any { kw -> contextSnippet.contains(kw) }
            }?.groupValues?.getOrNull(1)

            if (matchedPath == null) {
                return StoreOffer(storeName, mapQueryName, false, null, searchUrl)
            }

            val directUrl = "$baseUrl$matchedPath"

            // Догружаем страницу самой найденной книги для точной цены и статуса наличия
            val productHtml = fetchHtml(directUrl)
            val targetHtml = productHtml ?: html

            val validPrice = extractPriceFromHtml(targetHtml)

            val outOfStock = targetHtml.contains("Нет в наличии", ignoreCase = true) &&
                    !targetHtml.contains("В наличии", ignoreCase = true) &&
                    !targetHtml.contains("В корзину", ignoreCase = true) &&
                    !targetHtml.contains("Купить", ignoreCase = true)

            StoreOffer(
                storeName = storeName,
                mapQueryName = mapQueryName,
                isAvailable = !outOfStock,
                priceText = validPrice?.let { "$it ₽" },
                productUrl = directUrl
            )
        } catch (_: Exception) {
            StoreOffer(storeName, mapQueryName, false, null, searchUrl)
        }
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

    private fun extractPriceFromHtml(html: String): Int? {
        val patterns = listOf(
            Regex("""itemprop="price"[^>]*content="(\d+)""""),
            Regex("""data-price="(\d+)""""),
            Regex(""""price"\s*:\s*"?(\d+)"?"""),
            Regex("""(\d[\d\s\u00A0]{1,6})(?:&nbsp;|\s)*(?:₽|&#8381;|руб\.?)""", RegexOption.IGNORE_CASE)
        )

        for (regex in patterns) {
            val found = regex.findAll(html)
                .mapNotNull { it.groupValues.getOrNull(1)?.replace("[\\s\\u00A0]+".toRegex(), "")?.toIntOrNull() }
                .firstOrNull { it in 60..50000 }
            if (found != null) return found
        }
        return null
    }
}
