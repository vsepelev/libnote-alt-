package com.college.libnote

import com.college.libnote.data.mapper.toDomain
import com.college.libnote.data.remote.VolumesResponseDto
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BookMapperTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun parsesValidJsonAndHandlesMissingOptionalFieldsSafely() {
        val sampleJson = """
            {
              "totalItems": 1,
              "items": [
                {
                  "id": "vol_123",
                  "volumeInfo": {
                    "title": "Алгоритмы и структуры данных",
                    "publishedDate": "2019-05-10"
                  }
                }
              ]
            }
        """.trimIndent()

        val dto = json.decodeFromString<VolumesResponseDto>(sampleJson)
        val book = dto.items.first().toDomain()

        assertEquals("vol_123", book.id)
        assertEquals("Алгоритмы и структуры данных", book.title)
        assertEquals("Автор не указан", book.authors)
        assertEquals("2019", book.publishedYear)
        assertEquals("Аннотация отсутствует в базе данных.", book.description)
        assertNull(book.thumbnailUrl)
    }
}

