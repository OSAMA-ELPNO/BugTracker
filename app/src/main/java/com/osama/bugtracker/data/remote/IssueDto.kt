/**
 * Bug Tracker App - Assignment Activity Unit 3
 *
 * File: IssueDto.kt
 * Purpose: Safely parses remote issue records from the shared public API into application data.
 * Author: Osama Anwar Mohsen
 */

package com.osama.bugtracker.data.remote

import com.osama.bugtracker.data.local.IssuePriority
import com.osama.bugtracker.data.local.IssueStatus
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

/**
 * A remote issue record as returned by the public API.
 *
 * The shared API contains arbitrary objects with different data shapes, so all fields are
 * nullable and parsed defensively. Missing or malformed fields never throw.
 */
data class RemoteIssue(
    val id: String,
    val name: String?,
    val data: JsonElement?
)

/**
 * Parses a [JsonElement] remote record into a [RemoteIssue], handling missing or malformed data.
 */
object RemoteIssueParser {

    /**
     * Converts a [JsonElement] remote object into a [RemoteIssue].
     * Objects that are not JSON objects are treated as empty records.
     */
    fun parse(element: JsonElement): RemoteIssue {
        val obj = element as? JsonObject ?: JsonObject(emptyMap())
        return RemoteIssue(
            id = obj.string("id") ?: "",
            name = obj.string("name"),
            data = obj["data"]
        )
    }

    /**
     * Returns the workspace value from the remote record's data, or null if absent or not a string.
     */
    fun workspace(data: JsonElement?): String? = data.stringField("workspace")

    /**
     * Returns the clientIssueId value from the remote record's data, or null if absent or not a string.
     */
    fun clientIssueId(data: JsonElement?): String? = data.stringField("clientIssueId")

    /**
     * Returns the description value from the remote record's data, or null if absent.
     */
    fun description(data: JsonElement?): String? = data.stringField("description")

    /**
     * Returns the priority value from the remote record's data, or null if absent or invalid.
     */
    fun priority(data: JsonElement?): IssuePriority? {
        return data.stringField("priority")?.let {
            try {
                IssuePriority.valueOf(it)
            } catch (_: IllegalArgumentException) {
                null
            }
        }
    }

    /**
     * Returns the status value from the remote record's data, or null if absent or invalid.
     */
    fun status(data: JsonElement?): IssueStatus? {
        return data.stringField("status")?.let {
            try {
                IssueStatus.valueOf(it)
            } catch (_: IllegalArgumentException) {
                null
            }
        }
    }

    /**
     * Returns the createdAt epoch milliseconds from the remote record, or null if absent or invalid.
     */
    fun createdAt(data: JsonElement?): Long? = data.longField("createdAt")

    /**
     * Returns the updatedAt epoch milliseconds from the remote record, or null if absent or invalid.
     */
    fun updatedAt(data: JsonElement?): Long? = data.longField("updatedAt")

    private fun JsonObject.string(key: String): String? =
        (this[key] as? JsonPrimitive)?.content

    private fun JsonElement?.stringField(key: String): String? =
        (this as? JsonObject)?.string(key)

    private fun JsonElement?.longField(key: String): Long? =
        ((this as? JsonObject)?.get(key) as? JsonPrimitive)?.content?.toLongOrNull()
}

/**
 * Builds the JSON body expected by the remote create/update endpoints.
 */
fun remoteIssueToJson(
    workspace: String,
    clientIssueId: String,
    title: String?,
    description: String?,
    priority: IssuePriority,
    status: IssueStatus,
    createdAt: Long,
    updatedAt: Long
): JsonElement {
    return buildJsonObject {
        put("name", JsonPrimitive(title ?: ""))
        put("data", buildJsonObject {
            put("workspace", JsonPrimitive(workspace))
            put("clientIssueId", JsonPrimitive(clientIssueId))
            put("description", JsonPrimitive(description ?: ""))
            put("priority", JsonPrimitive(priority.name))
            put("status", JsonPrimitive(status.name))
            put("createdAt", JsonPrimitive(createdAt))
            put("updatedAt", JsonPrimitive(updatedAt))
        })
    }
}
