package com.college.libnote.data.remote

import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

interface GoogleBooksApi {
    @GET("volumes")
    suspend fun searchVolumes(
        @Query("q") query: String,
        @Query("langRestrict") langRestrict: String = "ru",
        @Query("maxResults") maxResults: Int = 20,
        @Query("key") apiKey: String
    ): VolumesResponseDto

    @GET("volumes/{volumeId}")
    suspend fun getVolumeById(
        @Path("volumeId") volumeId: String,
        @Query("key") apiKey: String
    ): VolumeItemDto
}
