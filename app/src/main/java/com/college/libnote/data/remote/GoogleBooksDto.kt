package com.college.libnote.data.remote

import kotlinx.serialization.Serializable

@Serializable
data class VolumesResponseDto(
    val totalItems: Int = 0,
    val items: List<VolumeItemDto> = emptyList()
)

@Serializable
data class VolumeItemDto(
    val id: String,
    val volumeInfo: VolumeInfoDto = VolumeInfoDto(),
    val saleInfo: SaleInfoDto? = null,
    val accessInfo: AccessInfoDto? = null
)

@Serializable
data class VolumeInfoDto(
    val title: String? = null,
    val authors: List<String>? = null,
    val publisher: String? = null,
    val publishedDate: String? = null,
    val description: String? = null,
    val industryIdentifiers: List<IndustryIdentifierDto>? = null,
    val pageCount: Int? = null,
    val categories: List<String>? = null,
    val averageRating: Double? = null,
    val imageLinks: ImageLinksDto? = null,
    val infoLink: String? = null,
    val previewLink: String? = null,
    val maturityRating: String? = null
)

@Serializable
data class IndustryIdentifierDto(
    val type: String? = null,
    val identifier: String? = null
)

@Serializable
data class SaleInfoDto(
    val saleability: String? = null,
    val buyLink: String? = null
)

@Serializable
data class AccessInfoDto(
    val viewability: String? = null,
    val publicDomain: Boolean = false,
    val webReaderLink: String? = null
)

@Serializable
data class ImageLinksDto(
    val smallThumbnail: String? = null,
    val thumbnail: String? = null
)

