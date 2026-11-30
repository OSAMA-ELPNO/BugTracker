/**
 * Bug Tracker App - Assignment Activity Unit 3
 *
 * File: ApiConfig.kt
 * Purpose: Holds remote backend configuration constants such as the base URL, workspace key, and timeouts.
 * Author: Osama Anwar Mohsen
 */

package com.osama.bugtracker.data.remote

/**
 * Configuration for the public educational REST API used for issue synchronization.
 */
object ApiConfig {

    /** Base URL of the remote backend (HTTPS only). */
    const val BASE_URL = "https://api.restful-api.dev/"

    /**
     * Application-level workspace filtering identifier used to scope issue records.
     *
     * This is NOT authentication, authorization, or protection from other API users.
     * Workspace records are not private.
     */
    const val WORKSPACE_KEY = "bugtracker-unit3-osama-anwar-mohsen"

    /** Connection timeout in milliseconds. */
    const val CONNECT_TIMEOUT_MS = 20_000

    /** Read timeout in milliseconds. */
    const val READ_TIMEOUT_MS = 30_000

    /** Write timeout in milliseconds. */
    const val WRITE_TIMEOUT_MS = 20_000
}
