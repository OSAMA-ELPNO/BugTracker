/**
 * Bug Tracker App - Assignment Activity Unit 3
 *
 * File: RetrofitProvider.kt
 * Purpose: Builds and provides the Retrofit instance with OkHttp, timeouts, and debug-only logging.
 * Author: Osama Anwar Mohsen
 */

package com.osama.bugtracker.data.remote

import com.osama.bugtracker.BuildConfig
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit

/**
 * Provides a singleton Retrofit-backed [IssueApi] instance.
 *
 * Uses HTTPS only, sensible connection/read timeouts, OkHttp, and HTTP logging in debug builds
 * only. kotlinx.serialization handles JSON conversion.
 */
object RetrofitProvider {

    private var api: IssueApi? = null

    /**
     * Returns the shared [IssueApi] instance, creating it lazily on first access.
     */
    fun getApi(): IssueApi {
        return api ?: synchronized(this) {
            val client = OkHttpClient.Builder()
                .connectTimeout(ApiConfig.CONNECT_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
                .readTimeout(ApiConfig.READ_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
                .writeTimeout(ApiConfig.WRITE_TIMEOUT_MS.toLong(), TimeUnit.MILLISECONDS)
                .apply {
                    if (BuildConfig.DEBUG) {
                        addInterceptor(
                            HttpLoggingInterceptor().setLevel(HttpLoggingInterceptor.Level.BASIC)
                        )
                    }
                }
                .build()

            val retrofit = Retrofit.Builder()
                .baseUrl(ApiConfig.BASE_URL)
                .client(client)
                .addConverterFactory(
                    Json { ignoreUnknownKeys = true }.asConverterFactory("application/json".toMediaType())
                )
                .build()

            val instance = retrofit.create(IssueApi::class.java)
            api = instance
            instance
        }
    }
}
