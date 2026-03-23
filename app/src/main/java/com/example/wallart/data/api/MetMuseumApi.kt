package com.example.wallart.data.api

import com.example.wallart.data.model.MetObjectDetail
import com.example.wallart.data.model.MetObjectsResponse
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

interface MetMuseumApi {

    /**
     * Returns a list of object IDs matching the query.
     * Typical use: departmentIds=11 (European Paintings) with isPublicDomain=true.
     */
    @GET("objects")
    suspend fun getObjects(
        @Query("hasImages") hasImages: Boolean = true,
        @Query("isPublicDomain") isPublicDomain: Boolean = true,
        @Query("departmentIds") departmentIds: String = "11",
    ): MetObjectsResponse

    /** Returns full metadata (including image URLs) for a single object. */
    @GET("objects/{objectID}")
    suspend fun getObject(
        @Path("objectID") objectId: Int,
    ): MetObjectDetail
}
