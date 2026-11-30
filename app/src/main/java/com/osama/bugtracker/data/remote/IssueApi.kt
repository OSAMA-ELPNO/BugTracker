/**
 * Bug Tracker App - Assignment Activity Unit 3
 *
 * File: IssueApi.kt
 * Purpose: Declares the Retrofit service endpoints for remote issue CRUD operations.
 * Author: Osama Anwar Mohsen
 */

package com.osama.bugtracker.data.remote

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import kotlinx.serialization.json.JsonElement

/**
 * Remote API service for issue objects on the public educational REST API.
 *
 * All endpoints return [Response] so the caller can inspect the HTTP status code and body safely.
 */
interface IssueApi {

    /** Creates a remote object. */
    @POST("objects")
    suspend fun createObject(@Body body: JsonElement): Response<JsonElement>

    /** Retrieves a remote object by id. */
    @GET("objects/{id}")
    suspend fun getObject(@Path("id") id: String): Response<JsonElement>

    /** Updates a remote object by id. */
    @PUT("objects/{id}")
    suspend fun updateObject(@Path("id") id: String, @Body body: JsonElement): Response<JsonElement>

    /** Deletes a remote object by id. */
    @DELETE("objects/{id}")
    suspend fun deleteObject(@Path("id") id: String): Response<JsonElement>

    /** Lists remote objects. Results are filtered client-side by workspace. */
    @GET("objects")
    suspend fun listObjects(): Response<JsonElement>
}
