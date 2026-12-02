/**
 * Bug Tracker App - Assignment Activity Unit 3
 *
 * File: IssueDao.kt
 * Purpose: Defines the Room DAO with reactive Flow queries and suspend CRUD operations for issues.
 * Author: Osama Anwar Mohsen
 */

package com.osama.bugtracker.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/**
 * Result of merging a network outcome into the current Room record.
 */
enum class MergeResult {
    APPLIED,
    CHANGED_LOCALLY,
    DELETED_LOCALLY,
    NOT_FOUND
}

/**
 * Compares a local record with the exact user-authored content sent in a request.
 */
private fun contentMatches(
    current: IssueEntity,
    title: String,
    description: String,
    priority: String,
    status: String,
    updatedAt: Long
): Boolean = current.title == title &&
    current.description == description &&
    current.priority.name == priority &&
    current.status.name == status &&
    current.updatedAt == updatedAt

/**
 * Data access operations for the [IssueEntity] table.
 *
 * All write operations are suspending and must be called off the main thread. Reactive queries
 * return [Flow] so the UI can observe local changes in a lifecycle-safe way.
 */
@Dao
interface IssueDao {

    /**
     * Observes all visible issues, excluding those pending deletion, ordered by last update.
     */
    @Query("SELECT * FROM issues WHERE syncState != 'PENDING_DELETE' ORDER BY updatedAt DESC")
    fun observeIssues(): Flow<List<IssueEntity>>

    /**
     * Observes a single issue by its local id, returned as a single-element list.
     */
    @Query("SELECT * FROM issues WHERE id = :issueId")
    fun observeIssue(issueId: Long): Flow<List<IssueEntity>>

    /**
     * Gets an issue by its local id.
     */
    @Query("SELECT * FROM issues WHERE id = :issueId")
    suspend fun getIssue(issueId: Long): IssueEntity?

    /**
     * Gets an issue by its remote id.
     */
    @Query("SELECT * FROM issues WHERE remoteId = :remoteId")
    suspend fun getIssueByRemoteId(remoteId: String): IssueEntity?

    /**
     * Gets an issue by its stable client issue id.
     */
    @Query("SELECT * FROM issues WHERE clientIssueId = :clientIssueId")
    suspend fun getIssueByClientIssueId(clientIssueId: String): IssueEntity?

    /**
     * Gets all issues that are not yet synced with the remote backend.
     */
    @Query("SELECT * FROM issues WHERE syncState != 'SYNCED'")
    suspend fun getAllPendingIssues(): List<IssueEntity>

    /**
     * Gets all issues that have been synced with the remote backend.
     */
    @Query("SELECT * FROM issues WHERE syncState = 'SYNCED'")
    suspend fun getAllSyncedIssues(): List<IssueEntity>

    /**
     * Gets pending issues that are eligible for a retry attempt.
     */
    @Query("SELECT * FROM issues WHERE syncState != 'SYNCED' AND syncAttempts < :maxAttempts")
    suspend fun getPendingAndRetryEligible(maxAttempts: Int): List<IssueEntity>

    /**
     * Observes the number of issues that are pending and still below the retry limit.
     */
    @Query(
        "SELECT COUNT(*) FROM issues WHERE syncState IN " +
            "('PENDING_CREATE','PENDING_UPDATE','PENDING_DELETE')"
    )
    fun observePendingCount(): Flow<Int>

    /**
     * Observes the number of pending issues that exhausted their automatic attempts.
     */
    @Query(
        "SELECT COUNT(*) FROM issues WHERE syncState IN " +
            "('PENDING_CREATE','PENDING_UPDATE','PENDING_DELETE') " +
            "AND syncAttempts >= :maxAttempts"
    )
    fun observeFailedCount(maxAttempts: Int): Flow<Int>

    /**
     * Gets pending issues that exhausted their automatic attempts, including failed deletions.
     */
    @Query(
        "SELECT * FROM issues WHERE syncState IN " +
            "('PENDING_CREATE','PENDING_UPDATE','PENDING_DELETE') " +
            "AND syncAttempts >= :maxAttempts"
    )
    suspend fun getFailedIssues(maxAttempts: Int): List<IssueEntity>

    /**
     * Resets retry metadata for failed issues so an explicit manual retry can run.
     */
    @Query(
        "UPDATE issues SET syncAttempts = 0, lastSyncError = NULL " +
            "WHERE syncState IN ('PENDING_CREATE','PENDING_UPDATE','PENDING_DELETE') " +
            "AND syncAttempts >= :maxAttempts"
    )
    suspend fun resetFailedAttempts(maxAttempts: Int)

    /**
     * Inserts an issue without replacing an existing row with the same clientIssueId.
     */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIssue(issue: IssueEntity): Long

    /**
     * Inserts an issue, or returns the existing record when the stable client id is already used.
     *
     * The unique index on clientIssueId and this transaction handle concurrent duplicate drafts.
     */
    @androidx.room.Transaction
    suspend fun insertOrGet(issue: IssueEntity): IssueEntity {
        getIssueByClientIssueId(issue.clientIssueId)?.let { return it }
        val id = insertIssue(issue)
        if (id != -1L) return issue.copy(id = id)
        return getIssueByClientIssueId(issue.clientIssueId)
            ?: throw IllegalStateException("Unable to persist or retrieve issue draft")
    }

    /**
     * Updates an existing issue.
     */
    @Update
    suspend fun updateIssue(issue: IssueEntity): Int

    /**
     * Deletes an issue by its local id.
     */
    @Query("DELETE FROM issues WHERE id = :issueId")
    suspend fun deleteIssueById(issueId: Long): Int

    /**
     * Marks an uncertain create attempt without touching user-authored content.
     */
    @Query(
        "UPDATE issues SET remoteCreateMayHaveSucceeded = 1, syncAttempts = :attempts, " +
            "lastSyncError = NULL WHERE id = :issueId"
    )
    suspend fun markCreateAttempt(issueId: Long, attempts: Int)

    /**
     * Merges sync metadata only. Never restores stale user-authored fields or sync state.
     *
     * A null [marker] leaves remoteCreateMayHaveSucceeded unchanged.
     */
    @Query(
        "UPDATE issues SET syncAttempts = :attempts, lastSyncError = :error, " +
            "remoteCreateMayHaveSucceeded = COALESCE(:marker, remoteCreateMayHaveSucceeded) " +
            "WHERE id = :issueId"
    )
    suspend fun updateSyncMetadata(
        issueId: Long,
        attempts: Int,
        error: String?,
        marker: Boolean?
    )

    /**
     * Records a failed deletion without touching title, description, priority, status or timestamps.
     */
    @Query(
        "UPDATE issues SET syncAttempts = :attempts, lastSyncError = :error, " +
            "syncState = 'PENDING_DELETE' WHERE id = :issueId"
    )
    suspend fun recordDeleteFailure(issueId: Long, attempts: Int, error: String?)

    /**
     * Moves a pending update to PENDING_CREATE for recreation, unless the user deleted it.
     */
    @Query(
        "UPDATE issues SET syncState = 'PENDING_CREATE', syncAttempts = 0, " +
            "lastSyncError = NULL, remoteCreateMayHaveSucceeded = 1 " +
            "WHERE id = :issueId AND syncState != 'PENDING_DELETE'"
    )
    suspend fun markForRecreation(issueId: Long): Int

    /**
     * Applies a confirmed POST result to the current record atomically.
     *
     * The content sent in the request is compared with the current record inside the transaction,
     * so a user edit during the HTTP call is never overwritten.
     */
    @Transaction
    suspend fun applyCreateSuccess(
        issueId: Long,
        sentTitle: String,
        sentDescription: String,
        sentPriority: String,
        sentStatus: String,
        sentUpdatedAt: Long,
        remoteId: String
    ): MergeResult {
        val current = getIssue(issueId) ?: return MergeResult.NOT_FOUND
        val unchanged = contentMatches(
            current, sentTitle, sentDescription, sentPriority, sentStatus, sentUpdatedAt
        )
        if (current.syncState == SyncState.PENDING_DELETE) {
            updateIssue(
                current.copy(
                    remoteId = remoteId,
                    syncAttempts = 0,
                    lastSyncError = null,
                    remoteCreateMayHaveSucceeded = false
                )
            )
            return MergeResult.DELETED_LOCALLY
        }
        val state = if (unchanged && current.syncState == SyncState.PENDING_CREATE) {
            SyncState.SYNCED
        } else {
            SyncState.PENDING_UPDATE
        }
        updateIssue(
            current.copy(
                remoteId = remoteId,
                syncState = state,
                syncAttempts = 0,
                lastSyncError = null,
                remoteCreateMayHaveSucceeded = false
            )
        )
        return if (state == SyncState.SYNCED) MergeResult.APPLIED else MergeResult.CHANGED_LOCALLY
    }

    /**
     * Applies a confirmed PUT result to the current record atomically.
     */
    @Transaction
    suspend fun applyUpdateSuccess(
        issueId: Long,
        sentTitle: String,
        sentDescription: String,
        sentPriority: String,
        sentStatus: String,
        sentUpdatedAt: Long
    ): MergeResult {
        val current = getIssue(issueId) ?: return MergeResult.NOT_FOUND
        if (current.syncState == SyncState.PENDING_DELETE) return MergeResult.DELETED_LOCALLY
        val unchanged = contentMatches(
            current, sentTitle, sentDescription, sentPriority, sentStatus, sentUpdatedAt
        )
        if (unchanged && current.syncState == SyncState.PENDING_UPDATE) {
            updateIssue(current.copy(syncState = SyncState.SYNCED, syncAttempts = 0, lastSyncError = null))
            return MergeResult.APPLIED
        }
        // Newer content or a different pending state: keep it and schedule another upload.
        updateIssue(current.copy(syncAttempts = 0, lastSyncError = null))
        return MergeResult.CHANGED_LOCALLY
    }

    /**
     * Applies a recovered remote object to the latest local record atomically.
     *
     * The remote content is compared with the current record, not with a stale snapshot.
     */
    @Transaction
    suspend fun applyRecoveredRemote(
        issueId: Long,
        remoteId: String,
        remoteTitle: String,
        remoteDescription: String,
        remotePriority: String,
        remoteStatus: String
    ): MergeResult {
        val current = getIssue(issueId) ?: return MergeResult.NOT_FOUND
        // Empty remote fields mean "not provided"; they must not force a false mismatch.
        val matches = (remoteTitle.isEmpty() || current.title == remoteTitle) &&
            (remoteDescription.isEmpty() || current.description == remoteDescription) &&
            (remotePriority.isEmpty() || current.priority.name == remotePriority) &&
            (remoteStatus.isEmpty() || current.status.name == remoteStatus)
        val state = when {
            current.syncState == SyncState.PENDING_DELETE -> SyncState.PENDING_DELETE
            matches -> SyncState.SYNCED
            else -> SyncState.PENDING_UPDATE
        }
        updateIssue(
            current.copy(
                remoteId = remoteId,
                syncState = state,
                syncAttempts = 0,
                lastSyncError = null,
                remoteCreateMayHaveSucceeded = false
            )
        )
        return when {
            state == SyncState.PENDING_DELETE -> MergeResult.DELETED_LOCALLY
            matches -> MergeResult.APPLIED
            else -> MergeResult.CHANGED_LOCALLY
        }
    }

    /**
     * Applies a remote update only when the record is still synced and unedited since the snapshot.
     */
    @Transaction
    suspend fun applyRemoteUpdateIfSynced(
        issueId: Long,
        observedUpdatedAt: Long,
        remoteTitle: String,
        remoteDescription: String,
        remotePriority: String,
        remoteStatus: String,
        remoteUpdatedAt: Long
    ): Boolean {
        val current = getIssue(issueId) ?: return false
        if (current.syncState != SyncState.SYNCED) return false
        if (current.updatedAt != observedUpdatedAt) return false
        if (remoteUpdatedAt <= current.updatedAt) return false
        updateIssue(
            current.copy(
                title = remoteTitle,
                description = remoteDescription,
                priority = IssuePriority.valueOf(remotePriority),
                status = IssueStatus.valueOf(remoteStatus),
                updatedAt = remoteUpdatedAt
            )
        )
        return true
    }

    /**
     * Deletes a locally synced issue only if it is still synced with the expected remote id.
     */
    @Query(
        "DELETE FROM issues WHERE id = :issueId AND syncState = 'SYNCED' " +
            "AND remoteId = :remoteId"
    )
    suspend fun deleteSyncedIfUnchanged(issueId: Long, remoteId: String): Int
}
