package com.college.libnote.data.mapper

import androidx.core.text.HtmlCompat
import com.college.libnote.data.local.CachedBookEntity
import com.college.libnote.data.local.SavedBookEntity
import com.college.libnote.data.remote.VolumeItemDto
import com.college.libnote.domain.model.Book
import com.college.libnote.domain.model.ReadingStatus
import com.college.libnote.domain.model.SavedBook

fun VolumeItemDto.toDomain(): Book {
    val info = this.volumeInfo
    val rawThumb = info.imageLinks?.thumbnail ?: info.imageLinks?.smallThumbnail
    val secureThumb = rawThumb?.replace("http://", "https://")

    val cleanDescription = info.description?.let {
        HtmlCompat.fromHtml(it, HtmlCompat.FROM_HTML_MODE_LEGACY).toString().trim()
    }?.takeIf { it.isNotBlank() } ?: "Аннотация отсутствует в базе данных."

    val year = info.publishedDate?.take(4)?.takeIf { it.all(Char::isDigit) } ?: "Год не указан"
    val authorsList = info.authors?.filter { it.isNotBlank() } ?: emptyList()

    val isbn13 = info.industryIdentifiers
        ?.firstOrNull { it.type == "ISBN_13" }?.identifier
        ?: info.industryIdentifiers?.firstOrNull()?.identifier

    val booksHost = listOf("books", "google", "ru").joinToString(".")
    val embedReaderUrl = "https://$booksHost/books?id=$id&lpg=PP1&pg=PP1&output=embed"

    return Book(
        id = id,
        title = info.title?.takeIf { it.isNotBlank() } ?: "Без названия",
        authors = if (authorsList.isNotEmpty()) authorsList.joinToString(", ") else "Автор не указан",
        authorsList = authorsList,
        publisher = info.publisher?.takeIf { it.isNotBlank() },
        publishedYear = year,
        pageCount = info.pageCount?.takeIf { it > 0 },
        isbn = isbn13,
        averageRating = info.averageRating,
        description = cleanDescription,
        categories = info.categories?.flatMap { it.split("/") }
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.distinct()
            ?: emptyList(),
        thumbnailUrl = secureThumb,
        isPublicDomain = accessInfo?.publicDomain ?: false,
        viewability = accessInfo?.viewability ?: "NO_PAGES",
        webReaderLink = embedReaderUrl,
        buyLink = saleInfo?.buyLink?.replace("http://", "https://"),
        infoLink = (info.infoLink ?: info.previewLink)?.replace("http://", "https://")
    )
}

fun Book.toCachedEntity(queryTag: String, timestamp: Long): CachedBookEntity =
    CachedBookEntity(
        id = id,
        title = title,
        authors = authors,
        publisher = publisher,
        publishedYear = publishedYear,
        pageCount = pageCount,
        isbn = isbn,
        averageRating = averageRating,
        description = description,
        categoriesSerialized = categories.joinToString("|"),
        thumbnailUrl = thumbnailUrl,
        isPublicDomain = isPublicDomain,
        viewability = viewability,
        webReaderLink = webReaderLink,
        buyLink = buyLink,
        infoLink = infoLink,
        searchQueryTag = queryTag,
        cachedAtMillis = timestamp
    )

fun CachedBookEntity.toDomain(): Book =
    Book(
        id = id,
        title = title,
        authors = authors,
        authorsList = authors.split(",").map { it.trim() }.filter { it.isNotBlank() && it != "Автор не указан" },
        publisher = publisher,
        publishedYear = publishedYear,
        pageCount = pageCount,
        isbn = isbn,
        averageRating = averageRating,
        description = description,
        categories = categoriesSerialized.split("|").filter { it.isNotBlank() },
        thumbnailUrl = thumbnailUrl,
        isPublicDomain = isPublicDomain,
        viewability = viewability,
        webReaderLink = webReaderLink,
        buyLink = buyLink,
        infoLink = infoLink
    )

fun SavedBookEntity.toBook(): Book =
    Book(
        id = bookId,
        title = title,
        authors = authors,
        authorsList = authors.split(",").map { it.trim() }.filter { it.isNotBlank() && it != "Автор не указан" },
        publisher = publisher,
        publishedYear = publishedYear,
        pageCount = pageCount,
        isbn = isbn,
        averageRating = averageRating,
        description = description,
        categories = categoriesSerialized.split("|").filter { it.isNotBlank() },
        thumbnailUrl = thumbnailUrl,
        isPublicDomain = isPublicDomain,
        viewability = viewability,
        webReaderLink = webReaderLink,
        buyLink = buyLink,
        infoLink = infoLink
    )

fun SavedBookEntity.toDomain(): SavedBook =
    SavedBook(
        book = toBook(),
        userNote = userNote,
        readingStatus = ReadingStatus.fromCode(readingStatus),
        userRating = userRating,
        savedAtMillis = savedAtMillis,
        metadataUpdatedAtMillis = metadataUpdatedAtMillis
    )


