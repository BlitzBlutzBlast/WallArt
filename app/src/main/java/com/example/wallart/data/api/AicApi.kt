package com.example.wallart.data.api

import com.example.wallart.data.model.AicResponse
import retrofit2.http.GET
import retrofit2.http.Query

interface AicApi {

    /**
     * Fetches a page of public-domain artworks from the Art Institute of Chicago.
     *
     * IIIF image URL pattern (once [AicArtworkDto.imageId] is known):
     *   https://www.artic.edu/iiif/2/{imageId}/full/1686,/0/default.jpg  (HD)
     *   https://www.artic.edu/iiif/2/{imageId}/full/3000,/0/default.jpg  (4K-ish)
     */
    @GET("artworks")
    suspend fun getArtworks(
        @Query("is_public_domain") isPublicDomain: Boolean = true,
        @Query("fields") fields: String = "id,title,artist_display,date_display,image_id",
        @Query("page") page: Int = 1,
        @Query("limit") limit: Int = 50,
    ): AicResponse
}
