package com.example.wallart.data.model

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

// ─── Art Institute of Chicago ────────────────────────────────────────────────

@JsonClass(generateAdapter = false)
data class AicResponse(
    @Json(name = "data") val data: List<AicArtworkDto>,
    @Json(name = "pagination") val pagination: AicPagination,
)

@JsonClass(generateAdapter = false)
data class AicArtworkDto(
    @Json(name = "id") val id: Int,
    @Json(name = "title") val title: String?,
    @Json(name = "artist_display") val artistDisplay: String?,
    @Json(name = "date_display") val dateDisplay: String?,
    @Json(name = "image_id") val imageId: String?,
)

@JsonClass(generateAdapter = false)
data class AicPagination(
    @Json(name = "total") val total: Int,
    @Json(name = "total_pages") val totalPages: Int,
    @Json(name = "current_page") val currentPage: Int,
)

// ─── Metropolitan Museum of Art ───────────────────────────────────────────────

@JsonClass(generateAdapter = false)
data class MetObjectsResponse(
    @Json(name = "total") val total: Int,
    @Json(name = "objectIDs") val objectIDs: List<Int>?,
)

@JsonClass(generateAdapter = false)
data class MetObjectDetail(
    @Json(name = "objectID") val objectID: Int,
    @Json(name = "title") val title: String?,
    @Json(name = "artistDisplayName") val artistDisplayName: String?,
    @Json(name = "objectDate") val objectDate: String?,
    @Json(name = "primaryImage") val primaryImage: String?,
    @Json(name = "primaryImageSmall") val primaryImageSmall: String?,
)
