package com.college.libnote.util

import com.college.libnote.domain.model.MovieAdaptation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLDecoder
import java.util.concurrent.TimeUnit

object MovieAdaptationFetcher {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun findAdaptationsByBook(
        userQuery: String,
        matchedBookTitle: String?,
        matchedBookAuthor: String?
    ): List<MovieAdaptation> = withContext(Dispatchers.IO) {
        val cleanUser = sanitizeBookTitle(userQuery)
        val cleanMatched = matchedBookTitle?.let { sanitizeBookTitle(it) }

        val searchCandidates = linkedSetOf<String>().apply {
            if (!cleanMatched.isNullOrBlank()) add(cleanMatched)
            if (cleanUser.isNotBlank()) add(cleanUser)
            if (userQuery.trim().isNotBlank()) add(userQuery.trim())
        }

        val workQids = linkedSetOf<String>()
        for (candidate in searchCandidates) {
            workQids.addAll(searchWikidataWorkIds(candidate, matchedBookAuthor, "ru"))
            workQids.addAll(searchWikidataWorkIds(candidate, matchedBookAuthor, "en"))
            if (workQids.size >= 8) break
        }

        if (workQids.isEmpty()) {
            for (candidate in searchCandidates) {
                workQids.addAll(searchWikidataFullText(candidate))
                if (workQids.size >= 6) break
            }
        }

        val movies = mutableListOf<MovieAdaptation>()
        val seenIds = mutableSetOf<String>()

        if (workQids.isNotEmpty()) {
            val sparqlMovies: List<MovieAdaptation> =
                queryWikidataAdaptations(workQids.toList(), cleanMatched ?: cleanUser)
            for (m in sparqlMovies) {
                if (seenIds.add(m.id)) {
                    movies.add(enrichMovieDetails(m))
                }
            }
        }

        if (movies.isEmpty()) {
            val fallbackQuery = cleanMatched?.takeIf { it.isNotBlank() } ?: cleanUser
            val itunesMovies: List<MovieAdaptation> = searchItunesFallback(fallbackQuery)
            for (m in itunesMovies) {
                if (seenIds.add(m.id)) {
                    movies.add(m)
                }
            }
        }

        movies.sortedByDescending { it.releaseYear.take(4).toIntOrNull() ?: 0 }
    }

    private fun sanitizeBookTitle(raw: String): String {
        return raw
            .replace(Regex("\\(.*?\\)"), "")
            .replace(Regex("\\[.*?]"), "")
            .substringBefore(":")
            .substringBefore("—")
            .trim()
    }

    private fun searchWikidataWorkIds(title: String, author: String?, lang: String): List<String> {
        return try {
            val url = HttpUrl.Builder()
                .scheme("https")
                .host("www.wikidata.org")
                .addPathSegment("w")
                .addPathSegment("api.php")
                .addQueryParameter("action", "wbsearchentities")
                .addQueryParameter("search", title)
                .addQueryParameter("language", lang)
                .addQueryParameter("uselang", "ru")
                .addQueryParameter("type", "item")
                .addQueryParameter("limit", "10")
                .addQueryParameter("format", "json")
                .build()

            val body = executeGet(url) ?: return emptyList()
            val root = json.parseToJsonElement(body).jsonObject
            val results = root["search"]?.jsonArray ?: return emptyList()

            val authorLower = author?.lowercase()?.trim().orEmpty()
            val prioritized = mutableListOf<String>()
            val secondary = mutableListOf<String>()

            for (item in results) {
                val obj = item.jsonObject
                val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: continue
                val desc = obj["description"]?.jsonPrimitive?.contentOrNull?.lowercase().orEmpty()

                val isLiteraryWork = desc.contains("роман") ||
                        desc.contains("повесть") ||
                        desc.contains("рассказ") ||
                        desc.contains("книга") ||
                        desc.contains("произведение") ||
                        desc.contains("пьеса") ||
                        desc.contains("сказка") ||
                        desc.contains("поэма") ||
                        desc.contains("комикс") ||
                        desc.contains("манга") ||
                        desc.contains("novel") ||
                        desc.contains("book") ||
                        desc.contains("story") ||
                        desc.contains("play") ||
                        desc.contains("novella")

                val matchesAuthor = authorLower.isNotBlank() &&
                        authorLower.split(" ").any { part -> part.length > 3 && desc.contains(part) }

                if (isLiteraryWork || matchesAuthor) {
                    prioritized.add(id)
                } else {
                    secondary.add(id)
                }
            }
            (prioritized + secondary).take(5)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun searchWikidataFullText(title: String): List<String> {
        return try {
            val url = HttpUrl.Builder()
                .scheme("https")
                .host("www.wikidata.org")
                .addPathSegment("w")
                .addPathSegment("api.php")
                .addQueryParameter("action", "query")
                .addQueryParameter("list", "search")
                .addQueryParameter("srsearch", title)
                .addQueryParameter("srlimit", "6")
                .addQueryParameter("format", "json")
                .build()

            val body = executeGet(url) ?: return emptyList()
            val items = json.parseToJsonElement(body)
                .jsonObject["query"]?.jsonObject["search"]?.jsonArray ?: return emptyList()
            items.mapNotNull { it.jsonObject["title"]?.jsonPrimitive?.contentOrNull }
                .filter { it.startsWith("Q") }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun queryWikidataAdaptations(workQids: List<String>, bookTitle: String): List<MovieAdaptation> {
        return try {
            val valuesClause = workQids.joinToString(" ") { "wd:$it" }
            val wikiHost = listOf("https:", "", "ru.wikipedia.org", "").joinToString("/")
            val sparql = """
                SELECT DISTINCT ?film ?filmLabel ?origTitle ?year ?directorLabel ?typeLabel ?image ?imdbId ?kpId ?ruWikiTitle ?enDesc WHERE {
                  VALUES ?work { $valuesClause }
                  ?film (wdt:P144|wdt:P941) ?work .
                  ?film wdt:P31/wdt:P279* ?rootType .
                  VALUES ?rootType { wd:Q11424 wd:Q5398426 wd:Q24856 wd:Q202866 wd:Q21191270 }
                  
                  OPTIONAL { ?film wdt:P1476 ?origTitle . }
                  OPTIONAL {
                    ?film wdt:P577 ?pubDate .
                    BIND(STR(YEAR(?pubDate)) AS ?year)
                  }
                  OPTIONAL { ?film wdt:P57 ?director . }
                  OPTIONAL { ?film wdt:P31 ?type . }
                  OPTIONAL { ?film wdt:P18 ?image . }
                  OPTIONAL { ?film wdt:P345 ?imdbId . }
                  OPTIONAL { ?film wdt:P2603 ?kpId . }
                  OPTIONAL {
                    ?ruArticle schema:about ?film ;
                               schema:isPartOf <$wikiHost> ;
                               schema:name ?ruWikiTitle .
                  }
                  OPTIONAL {
                    ?film schema:description ?enDesc .
                    FILTER(LANG(?enDesc) = "ru")
                  }
                  SERVICE wikibase:label { bd:serviceParam wikibase:language "ru,en". }
                }
                LIMIT 35
            """.trimIndent()

            val url = HttpUrl.Builder()
                .scheme("https")
                .host("query.wikidata.org")
                .addPathSegment("sparql")
                .addQueryParameter("format", "json")
                .addQueryParameter("query", sparql)
                .build()

            val body = executeGet(url) ?: return emptyList()
            val bindings = json.parseToJsonElement(body)
                .jsonObject["results"]?.jsonObject["bindings"]?.jsonArray ?: return emptyList()

            val grouped = linkedMapOf<String, MutableList<JsonObject>>()
            for (el in bindings) {
                val obj = el.jsonObject
                val filmUri = obj["film"]?.jsonObject?.get("value")?.jsonPrimitive?.contentOrNull ?: continue
                val qid = filmUri.substringAfterLast("/")
                grouped.getOrPut(qid) { mutableListOf() }.add(obj)
            }

            grouped.mapNotNull { (qid, rows) ->
                val first = rows.first()
                val title = first["filmLabel"]?.jsonObject?.get("value")?.jsonPrimitive?.contentOrNull
                    ?: return@mapNotNull null
                if (title == qid) return@mapNotNull null

                val origTitle = first["origTitle"]?.jsonObject?.get("value")?.jsonPrimitive?.contentOrNull
                val year = rows.mapNotNull { it["year"]?.jsonObject?.get("value")?.jsonPrimitive?.contentOrNull }
                    .minOrNull() ?: "Год не указан"

                val directors = rows.mapNotNull { it["directorLabel"]?.jsonObject?.get("value")?.jsonPrimitive?.contentOrNull }
                    .filter { !it.startsWith("Q") }
                    .distinct()
                    .joinToString(", ")
                    .ifBlank { "Режиссёр не указан" }

                val rawTypes = rows.mapNotNull { it["typeLabel"]?.jsonObject?.get("value")?.jsonPrimitive?.contentOrNull?.lowercase() }
                val typeLabel = when {
                    rawTypes.any { it.contains("мульт") || it.contains("анимац") || it.contains("anime") || it.contains("animated") } -> "Мультфильм"
                    rawTypes.any { it.contains("сериал") || it.contains("series") || it.contains("мини-сериал") } -> "Сериал"
                    rawTypes.any { it.contains("телефильм") || it.contains("television film") } -> "Телефильм"
                    else -> "Фильм"
                }

                val rawImage = first["image"]?.jsonObject?.get("value")?.jsonPrimitive?.contentOrNull
                val posterUrl = rawImage?.let { buildCommonsUrl(it) }

                val kpId = first["kpId"]?.jsonObject?.get("value")?.jsonPrimitive?.contentOrNull
                val imdbId = first["imdbId"]?.jsonObject?.get("value")?.jsonPrimitive?.contentOrNull
                val ruWikiTitle = first["ruWikiTitle"]?.jsonObject?.get("value")?.jsonPrimitive?.contentOrNull
                val shortDesc = first["enDesc"]?.jsonObject?.get("value")?.jsonPrimitive?.contentOrNull.orEmpty()

                val externalUrl = buildExternalUrl(kpId, imdbId, ruWikiTitle, qid)

                MovieAdaptation(
                    id = qid,
                    title = title,
                    originalTitle = origTitle?.takeIf { !it.equals(title, ignoreCase = true) },
                    releaseYear = year,
                    director = directors,
                    type = typeLabel,
                    rating = null,
                    description = if (!ruWikiTitle.isNullOrBlank()) "WIKI:$ruWikiTitle|$shortDesc" else shortDesc,
                    posterUrl = posterUrl,
                    externalUrl = externalUrl,
                    basedOnBookTitle = bookTitle
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun buildExternalUrl(kpId: String?, imdbId: String?, ruWikiTitle: String?, qid: String): String {
        return when {
            !kpId.isNullOrBlank() -> HttpUrl.Builder()
                .scheme("https").host("www.kinopoisk.ru")
                .addPathSegment("film").addPathSegment(kpId).addPathSegment("")
                .build().toString()
            !imdbId.isNullOrBlank() -> HttpUrl.Builder()
                .scheme("https").host("https://imdb.com")
                .addPathSegment("title").addPathSegment(imdbId).addPathSegment("")
                .build().toString()
            !ruWikiTitle.isNullOrBlank() -> HttpUrl.Builder()
                .scheme("https").host("ru.wikipedia.org")
                .addPathSegment("wiki").addPathSegment(ruWikiTitle.replace(" ", "_"))
                .build().toString()
            else -> HttpUrl.Builder()
                .scheme("https").host("www.wikidata.org")
                .addPathSegment("wiki").addPathSegment(qid)
                .build().toString()
        }
    }

    private fun enrichMovieDetails(movie: MovieAdaptation): MovieAdaptation {
        var finalDesc = movie.description
        var finalPoster = movie.posterUrl

        if (finalDesc.startsWith("WIKI:")) {
            val payload = finalDesc.removePrefix("WIKI:")
            val wikiTitle = payload.substringBefore("|")
            val fallbackDesc = payload.substringAfter("|", "")
            val wikiSummary = fetchRuWikipediaSummary(wikiTitle)
            finalDesc = wikiSummary?.first?.takeIf { it.isNotBlank() }
                ?: fallbackDesc.ifBlank { "Описание экранизации отсутствует." }
            if (finalPoster.isNullOrBlank()) {
                finalPoster = wikiSummary?.second
            }
        } else if (finalDesc.isBlank()) {
            finalDesc = "Описание экранизации отсутствует."
        }

        if (finalPoster.isNullOrBlank()) {
            val itunesMatch = searchItunesSingle(movie.originalTitle ?: movie.title)
            if (itunesMatch != null) {
                finalPoster = itunesMatch.posterUrl
                if (finalDesc == "Описание экранизации отсутствует." && itunesMatch.description.isNotBlank()) {
                    finalDesc = itunesMatch.description
                }
            }
        }

        return movie.copy(
            description = finalDesc,
            posterUrl = finalPoster
        )
    }

    private fun fetchRuWikipediaSummary(wikiTitle: String): Pair<String, String?>? {
        return try {
            val url = HttpUrl.Builder()
                .scheme("https")
                .host("ru.wikipedia.org")
                .addPathSegment("api")
                .addPathSegment("rest_v1")
                .addPathSegment("page")
                .addPathSegment("summary")
                .addPathSegment(wikiTitle.replace(" ", "_"))
                .build()

            val body = executeGet(url) ?: return null
            val obj = json.parseToJsonElement(body).jsonObject
            val extract = obj["extract"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val thumb = obj["thumbnail"]?.jsonObject?.get("source")?.jsonPrimitive?.contentOrNull
            extract to thumb
        } catch (_: Exception) {
            null
        }
    }

    private fun searchItunesSingle(title: String): MovieAdaptation? {
        return searchItunesFallback(title).firstOrNull()
    }

    private fun searchItunesFallback(query: String): List<MovieAdaptation> {
        return try {
            val url = HttpUrl.Builder()
                .scheme("https")
                .host("https://apple.com")
                .addPathSegment("search")
                .addQueryParameter("term", query)
                .addQueryParameter("media", "movie")
                .addQueryParameter("entity", "movie")
                .addQueryParameter("limit", "10")
                .build()

            val body = executeGet(url) ?: return emptyList()
            val results = json.parseToJsonElement(body).jsonObject["results"]?.jsonArray ?: return emptyList()

            results.mapNotNull { el ->
                val obj = el.jsonObject
                val trackId = obj["trackId"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val trackName = obj["trackName"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val artistName = obj["artistName"]?.jsonPrimitive?.contentOrNull ?: "Режиссёр не указан"
                val releaseDate = obj["releaseDate"]?.jsonPrimitive?.contentOrNull?.take(4) ?: "Год не указан"
                val artwork = obj["artworkUrl100"]?.jsonPrimitive?.contentOrNull
                    ?.replace("100x100bb", "400x600bb")
                val desc = obj["longDescription"]?.jsonPrimitive?.contentOrNull
                    ?: obj["shortDescription"]?.jsonPrimitive?.contentOrNull
                    ?: "Описание отсутствует."
                val viewUrl = obj["trackViewUrl"]?.jsonPrimitive?.contentOrNull
                MovieAdaptation(
                    id = "itunes_" + trackId,
                    title = trackName,
                    releaseYear = releaseDate,
                    director = artistName,
                    type = "Фильм",
                    rating = null,
                    description = desc,
                    posterUrl = artwork,
                    externalUrl = viewUrl,
                    basedOnBookTitle = query
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
    private fun buildCommonsUrl(rawUrl: String): String {
        val fileName = URLDecoder.decode(rawUrl.substringAfterLast("/"), "UTF-8")
        return HttpUrl.Builder()
            .scheme("https")
            .host("commons.wikimedia.org")
            .addPathSegment("wiki")
            .addPathSegment("Special:FilePath")
            .addPathSegment(fileName)
            .addQueryParameter("width", "400")
            .build()
            .toString()
    }
    private fun executeGet(url: HttpUrl): String? {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "LibnoteAndroidApp/1.0 (Android; WikidataClient)")
            .header("Accept", "application/json")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            return response.body?.string()
        }
    }
}