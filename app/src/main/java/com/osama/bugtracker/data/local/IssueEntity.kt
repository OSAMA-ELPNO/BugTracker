/**
 * Bug Tracker App - Assignment Activity Unit 3
 *
 * File: IssueEntity.kt
 * Purpose: Defines the Room entity for the issues table and the IssuePriority, IssueStatus, and SyncState enums.
 * Author: Osama Anwar Mohsen
 */

package com.osama.bugtracker.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Priority of an issue.
 */
enum class IssuePriority {
    LOW,
    MEDIUM,
    HIGH,
    CRITICAL
}

/**
 * Status of an issue.
 */
enum class IssueStatus {
    OPEN,
    IN_PROGRESS,
    RESOLVED,
    CLOSED
}

/**
 * Synchronization state of an issue relative to the remote backend.
 */
enum class SyncState {
    SYNCED,
    PENDING_CREATE,
    PENDING_UPDATE,
    PENDING_DELETE
}

/**
 * Represents a row in the [issues] table.
 *
 * The [clientIssueId] is a stable UUID generated once per issue and never regenerated during
 * updates, retries, or recovery. The [remoteId] stores the remote server object id once the
 * record has been created or recovered remotely. [syncState] tracks offline-first sync metadata.
 */
@Entity(
    tableName = "issues",
    indices = [Index(value = ["clientIssueId"], unique = true)]
)
data class IssueEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val clientIssueId: String,
    val remoteId: String? = null,
    val title: String,
    val description: String,
    val priority: IssuePriority,
    val status: IssueStatus,
    val createdAt: Long,
    val updatedAt: Long,
    val syncState: SyncState,
    val syncAttempts: Int = 0,
    val lastSyncError: String? = null,
    val remoteCreateMayHaveSucceeded: Boolean = false
)
