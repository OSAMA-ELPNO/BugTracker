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
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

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
}
