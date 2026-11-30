/**
 * Bug Tracker App - Assignment Activity Unit 3
 *
 * File: IssueRepository.kt
 * Purpose: Single source of truth for issue data; implements offline-first local CRUD and remote synchronization.
 * Author: Osama Anwar Mohsen
 */

package com.osama.bugtracker.data.repository

import com.osama.bugtracker.data.local.AppDatabase
import com.osama.bugtracker.data.local.IssueDao
import com.osama.bugtracker.data.local.IssueEntity
import com.osama.bugtracker.data.local.IssuePriority
import com.osama.bugtracker.data.local.IssueStatus
import com.osama.bugtracker.data.local.SyncState
import com.osama.bugtracker.data.remote.ApiConfig
import com.osama.bugtracker.data.remote.IssueApi
import com.osama.bugtracker.data.remote.RemoteIssue
import com.osama.bugtracker.data.remote.RemoteIssueParser
import com.osama.bugtracker.data.remote.remoteIssueToJson
import com.osama.bugtracker.data.remote.RetrofitProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import retrofit2.HttpException
import java.util.UUID
import android.content.Context

/**
 * Result of a synchronization run.
 */
sealed class SyncResult {
    object Success : SyncResult()
    data class Failed(val message: String) : SyncResult()
}

/**
 * Broad category of a synchronization failure, used to decide whether automatic retry is useful.
 */
enum class ErrorCategory {
    TRANSIENT,
    PERMANENT,
    UNCERTAIN,
    LOOKUP_INCOMPLETE
}

/**
 * Outcome of a remote pull request.
 */
enum class PullOutcome {
    SUCCESS,
    TRANSIENT_FAILURE,
    PERMANENT_FAILURE,
    INVALID_RESPONSE
}

/**
 * Structured outcome of one synchronization pass.
 *
 * Result.success() from WorkManager only means the worker finished; the real per-issue outcome
 * remains available through Room and the repository flows.
 */
data class SyncReport(
    val succeeded: Int = 0,
    val transientFailures: Int = 0,
    val permanentFailures: Int = 0,
    val skippedExhausted: Int = 0,
    val retryableRemaining: Boolean = false,
    val pullOutcome: PullOutcome = PullOutcome.SUCCESS
) {
    val pullRetryable: Boolean
        get() = pullOutcome == PullOutcome.TRANSIENT_FAILURE
}

/**
 * Single source of truth for issue data.
 *
 * Room is the primary data source. All issue changes are written to Room before remote
 * synchronization is attempted, so basic issue management works without internet.
 */
class IssueRepository private constructor(
    private val dao: IssueDao,
    private val api: IssueApi,
    private val requestSync: () -> Unit
) {

    /** Serializes synchronization runs inside this process. */
    private val syncMutex = Mutex()

    private val _pullOutcome = MutableStateFlow(PullOutcome.SUCCESS)

    /** Observes the most recent remote pull outcome for accurate UI status. */
    fun observePullOutcome(): StateFlow<PullOutcome> = _pullOutcome.asStateFlow()

    fun observeIssues(): Flow<List<IssueEntity>> = dao.observeIssues()

    fun observeIssue(issueId: Long): Flow<List<IssueEntity>> = dao.observeIssue(issueId)

    /** Observes the number of locally pending issues. */
    fun observePendingCount(): Flow<Int> = dao.observePendingCount()

    /** Observes the number of pending issues that exhausted their automatic attempts. */
    fun observeFailedCount(): Flow<Int> = dao.observeFailedCount(MAX_ATTEMPTS_PER_ISSUE)

    suspend fun getIssue(issueId: Long): IssueEntity? = dao.getIssue(issueId)

    /** Returns true when at least one issue is still eligible for automatic retry. */
    suspend fun hasEligiblePending(): Boolean =
        dao.getPendingAndRetryEligible(MAX_ATTEMPTS_PER_ISSUE).isNotEmpty()

    suspend fun failedIssues(): List<IssueEntity> =
        dao.getFailedIssues(MAX_ATTEMPTS_PER_ISSUE)

    /**
     * Creates a new issue locally and schedules synchronization.
     *
     * The issue is persisted to Room with PENDING_CREATE state and a stable clientIssueId before
     * any network call. Returns the persisted issue immediately.
     */
    suspend fun createIssue(
        title: String,
        description: String,
        priority: IssuePriority,
        status: IssueStatus
    ): IssueEntity = createIssue(title, description, priority, status, UUID.randomUUID().toString())

    /**
     * Creates an issue with a caller-supplied stable client id, used to preserve a draft UUID
     * across form recreation and repeated save attempts.
     */
    suspend fun createIssue(
        title: String,
        description: String,
        priority: IssuePriority,
        status: IssueStatus,
        clientIssueId: String
    ): IssueEntity {
        val now = System.currentTimeMillis()
        val entity = IssueEntity(
            clientIssueId = clientIssueId,
            title = title.trim(),
            description = description,
            priority = priority,
            status = status,
            createdAt = now,
            updatedAt = now,
            syncState = SyncState.PENDING_CREATE,
            syncAttempts = 0,
            lastSyncError = null,
            remoteCreateMayHaveSucceeded = false
        )
        val created = dao.insertOrGet(entity)

        // Request synchronization only when the resolved record still needs it.
        if (created.syncState != SyncState.SYNCED) {
            requestSync()
        }

        return created
    }

    /**
     * Updates an existing issue locally and schedules synchronization.
     *
     * clientIssueId and remoteId are preserved. When the issue was SYNCED it becomes PENDING_UPDATE;
     * when it was PENDING_CREATE it stays PENDING_CREATE. Retry metadata is reset for the new edit.
     */
    suspend fun updateIssue(
        issueId: Long,
        title: String,
        description: String,
        priority: IssuePriority,
        status: IssueStatus
    ) {
        val existing = dao.getIssue(issueId) ?: return
        val now = System.currentTimeMillis()
        val newSyncState = if (existing.syncState == SyncState.SYNCED) {
            SyncState.PENDING_UPDATE
        } else {
            existing.syncState
        }
        val updated = existing.copy(
            title = title.trim(),
            description = description,
            priority = priority,
            status = status,
            updatedAt = now,
            syncState = newSyncState,
            syncAttempts = 0,
            lastSyncError = null
        )
        dao.updateIssue(updated)

        requestSync()
    }

    /**
     * Changes the status of an issue locally and schedules synchronization.
     *
     * PENDING_CREATE is preserved when the issue has not yet been synchronized; otherwise the issue
     * becomes PENDING_UPDATE.
     */
    suspend fun changeStatus(issueId: Long, status: IssueStatus) {
        val existing = dao.getIssue(issueId) ?: return
        val now = System.currentTimeMillis()
        val newSyncState = if (existing.syncState == SyncState.PENDING_CREATE) {
            SyncState.PENDING_CREATE
        } else {
            SyncState.PENDING_UPDATE
        }
        val updated = existing.copy(
            status = status,
            updatedAt = now,
            syncState = newSyncState,
            syncAttempts = 0,
            lastSyncError = null
        )
        dao.updateIssue(updated)

        requestSync()
    }

    /**
     * Deletes an issue.
     *
     * If the issue was never sent to the server (remoteId null and no uncertain create), it is
     * hard-deleted locally. Otherwise it is marked PENDING_DELETE and resolved during sync.
     */
    suspend fun deleteIssue(issueId: Long) {
        val existing = dao.getIssue(issueId) ?: return

        if (existing.remoteId == null && !existing.remoteCreateMayHaveSucceeded) {
            dao.deleteIssueById(issueId)
        } else {
            val updated = existing.copy(
                syncState = SyncState.PENDING_DELETE,
                updatedAt = System.currentTimeMillis(),
                syncAttempts = 0,
                lastSyncError = null
            )
            dao.updateIssue(updated)
        }

        requestSync()
    }

    /**
     * Synchronizes pending local changes with the remote backend, then pulls remote changes.
     *
     * Push and pull are clearly separated. Each issue is processed independently so one failure
     * does not block the others.
     */
    suspend fun sync(forcePull: Boolean = true): SyncResult {
        val report = syncOnce(forcePull)
        return if (report.pullOutcome == PullOutcome.SUCCESS &&
            report.transientFailures == 0 && report.permanentFailures == 0
        ) {
            SyncResult.Success
        } else {
            SyncResult.Failed("Synchronization reported incomplete issues.")
        }
    }

    /**
     * Performs one synchronization pass and returns a structured report.
     *
     * A per-process [Mutex] prevents overlapping workers from processing the same issue. Room is
     * re-queried after acquiring it, so stale snapshots are never processed.
     */
    suspend fun syncOnce(forcePull: Boolean = false): SyncReport = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            val errors = mutableListOf<String>()
            val categories = mutableListOf<ErrorCategory>()
            val (succeeded, exhausted) = pushPendingChanges(errors, categories)
            val pullOutcome = if (forcePull) {
                pullRemoteChanges(errors)
            } else {
                PullOutcome.SUCCESS
            }
            _pullOutcome.value = pullOutcome
            val retryableRemaining = dao
                .getPendingAndRetryEligible(MAX_ATTEMPTS_PER_ISSUE)
                .isNotEmpty()

            SyncReport(
                succeeded = succeeded,
                transientFailures = categories.count {
                    it == ErrorCategory.TRANSIENT || it == ErrorCategory.UNCERTAIN ||
                        it == ErrorCategory.LOOKUP_INCOMPLETE
                },
                permanentFailures = categories.count { it == ErrorCategory.PERMANENT },
                skippedExhausted = exhausted,
                retryableRemaining = retryableRemaining,
                pullOutcome = pullOutcome
            )
        }
    }

    /**
     * Resets failed issues so an explicit manual retry can attempt them again.
     *
     * Ticket data, clientIssueId and remoteId are preserved.
     */
    suspend fun retryFailed() {
        dao.resetFailedAttempts(MAX_ATTEMPTS_PER_ISSUE)
    }

    // ------------------------------------------------------------------
    // Push pending changes
    // ------------------------------------------------------------------

    private suspend fun pushPendingChanges(
        errors: MutableList<String>,
        categories: MutableList<ErrorCategory>
    ): Pair<Int, Int> {
        var succeeded = 0
        val pending = dao.getAllPendingIssues()
        val exhausted = pending.count { it.syncAttempts >= MAX_ATTEMPTS_PER_ISSUE }
        val eligible = pending.filter { it.syncAttempts < MAX_ATTEMPTS_PER_ISSUE }

        // Creates, then updates, then deletes. Each issue is isolated.
        for (state in listOf(
            SyncState.PENDING_CREATE,
            SyncState.PENDING_UPDATE,
            SyncState.PENDING_DELETE
        )) {
            for (issue in eligible.filter { it.syncState == state }) {
                val category = try {
                    when (state) {
                        SyncState.PENDING_CREATE -> processCreate(issue, errors)
                        SyncState.PENDING_UPDATE -> processUpdate(issue, errors)
                        SyncState.PENDING_DELETE -> processDelete(issue, errors)
                        else -> null
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    recordUnexpectedFailure(issue, errors)
                    ErrorCategory.TRANSIENT
                }
                if (category == null) {
                    succeeded++
                } else {
                    categories.add(category)
                }
            }
        }
        return Pair(succeeded, exhausted)
    }

    /**
     * Persists an unexpected failure without losing the issue or its stable identifiers.
     */
    private suspend fun recordUnexpectedFailure(
        issue: IssueEntity,
        errors: MutableList<String>
    ) {
        val current = dao.getIssue(issue.id) ?: return
        val attempts = (current.syncAttempts + 1).coerceAtMost(MAX_ATTEMPTS_PER_ISSUE)
        dao.updateIssue(
            current.copy(
                syncAttempts = attempts,
                lastSyncError = "Unexpected synchronization error."
            )
        )
        errors.add("Unexpected synchronization error for '${issue.title}'.")
    }

    private suspend fun processCreate(
        issue: IssueEntity,
        errors: MutableList<String>
    ): ErrorCategory? {
        // Uncertain outcome from a previous POST: try to recover before sending another POST.
        if (issue.remoteCreateMayHaveSucceeded) {
            val recovered = recoverRemoteIdByClientIssueId(issue.clientIssueId)
            if (recovered.found) {
                val matches = recovered.foundRemote?.let { remoteContentMatches(it, issue) } == true
                dao.updateIssue(
                    issue.copy(
                        remoteId = recovered.remoteId,
                        syncState = if (matches) SyncState.SYNCED else SyncState.PENDING_UPDATE,
                        syncAttempts = 0,
                        lastSyncError = null,
                        remoteCreateMayHaveSucceeded = false
                    )
                )
                return null
            }
            if (!recovered.lookupComplete) {
                // Bounded, recorded failure: no blind POST when state cannot be confirmed.
                val attempts = (issue.syncAttempts + 1).coerceAtMost(MAX_ATTEMPTS_PER_ISSUE)
                dao.updateIssue(
                    issue.copy(
                        syncAttempts = attempts,
                        lastSyncError = "Remote state could not be confirmed."
                    )
                )
                errors.add("Unable to confirm remote state for issue '${issue.title}'. Keeping pending.")
                return ErrorCategory.LOOKUP_INCOMPLETE
            }
            // Complete lookup succeeded and no match exists: safe to retry POST.
        }

        // Normal first attempt (or retry after a complete lookup found no match).
        val nextAttempts = issue.syncAttempts + 1
        val marking = issue.copy(
            remoteCreateMayHaveSucceeded = true,
            syncAttempts = nextAttempts,
            lastSyncError = null
        )
        dao.updateIssue(marking)

        val result = sendCreate(marking)
        return when (result) {
            is CreateResult.Success -> {
                dao.updateIssue(
                    marking.copy(
                        remoteId = result.remoteId,
                        syncState = SyncState.SYNCED,
                        syncAttempts = 0,
                        lastSyncError = null,
                        remoteCreateMayHaveSucceeded = false
                    )
                )
                null
            }
            is CreateResult.Uncertain -> {
                // Keep the uncertain marker so a future sync can recover via lookup.
                dao.updateIssue(
                    marking.copy(
                        syncAttempts = nextAttempts,
                        lastSyncError = result.error
                    )
                )
                errors.add(result.error ?: "Sync failed for '${issue.title}'.")
                ErrorCategory.UNCERTAIN
            }
            is CreateResult.Failure -> {
                val attempts = if (result.category == ErrorCategory.PERMANENT) {
                    MAX_ATTEMPTS_PER_ISSUE
                } else {
                    nextAttempts
                }
                dao.updateIssue(
                    marking.copy(
                        syncAttempts = attempts,
                        lastSyncError = result.error
                    )
                )
                errors.add(result.error ?: "Sync failed for '${issue.title}'.")
                result.category
            }
        }
    }

    private suspend fun processUpdate(
        issue: IssueEntity,
        errors: MutableList<String>
    ): ErrorCategory? {
        val remoteId = issue.remoteId
        if (remoteId == null) {
            // A pending update without a confirmed remote record must never report success.
            val recovered = recoverRemoteIdByClientIssueId(issue.clientIssueId)
            if (recovered.found) {
                val matches = recovered.foundRemote?.let { remoteContentMatches(it, issue) } == true
                dao.updateIssue(
                    issue.copy(
                        remoteId = recovered.remoteId,
                        syncState = if (matches) SyncState.SYNCED else SyncState.PENDING_UPDATE,
                        syncAttempts = 0,
                        lastSyncError = null,
                        remoteCreateMayHaveSucceeded = false
                    )
                )
                return null
            }
            if (recovered.lookupComplete) {
                // No remote record: recreate using the same stable clientIssueId.
                dao.updateIssue(
                    issue.copy(
                        syncState = SyncState.PENDING_CREATE,
                        syncAttempts = 0,
                        lastSyncError = null,
                        remoteCreateMayHaveSucceeded = true
                    )
                )
                return ErrorCategory.TRANSIENT
            }
            val attempts = (issue.syncAttempts + 1).coerceAtMost(MAX_ATTEMPTS_PER_ISSUE)
            dao.updateIssue(
                issue.copy(
                    syncState = SyncState.PENDING_UPDATE,
                    syncAttempts = attempts,
                    lastSyncError = "Remote state could not be confirmed."
                )
            )
            errors.add("Unable to confirm remote state for '${issue.title}'. Keeping pending.")
            return ErrorCategory.LOOKUP_INCOMPLETE
        }
        val nextAttempts = issue.syncAttempts + 1
        val marking = issue.copy(syncAttempts = nextAttempts, lastSyncError = null)
        dao.updateIssue(marking)

        val result = sendUpdate(remoteId, marking)
        return when (result) {
            is UpdateResult.Success -> {
                dao.updateIssue(
                    marking.copy(
                        syncState = SyncState.SYNCED,
                        syncAttempts = 0,
                        lastSyncError = null
                    )
                )
                null
            }
            is UpdateResult.Missing -> {
                recoverOrRecreateAfterMissing(marking, errors)
            }
            is UpdateResult.Failure -> {
                val attempts = if (result.category == ErrorCategory.PERMANENT) {
                    MAX_ATTEMPTS_PER_ISSUE
                } else {
                    nextAttempts
                }
                dao.updateIssue(
                    marking.copy(
                        syncState = SyncState.PENDING_UPDATE,
                        syncAttempts = attempts,
                        lastSyncError = result.error
                    )
                )
                errors.add(result.error ?: "Sync failed for '${issue.title}'.")
                result.category
            }
        }
    }

    /**
     * Recovers an issue whose remote record disappeared between the last sync and a PUT.
     *
     * The local clientIssueId is never regenerated. A matching remote object is preferred;
     * recreation via POST happens only after a complete lookup found no match.
     */
    private suspend fun recoverOrRecreateAfterMissing(
        issue: IssueEntity,
        errors: MutableList<String>
    ): ErrorCategory? {
        val recovered = recoverRemoteIdByClientIssueId(issue.clientIssueId)
        if (recovered.found) {
            val matches = recovered.foundRemote?.let { remoteContentMatches(it, issue) } == true
            dao.updateIssue(
                issue.copy(
                    remoteId = recovered.remoteId,
                    syncState = if (matches) SyncState.SYNCED else SyncState.PENDING_UPDATE,
                    syncAttempts = 0,
                    lastSyncError = null,
                    remoteCreateMayHaveSucceeded = false
                )
            )
            return null
        }
        if (!recovered.lookupComplete) {
            // The public list may be incomplete: no blind recreate.
            dao.updateIssue(
                issue.copy(
                    syncState = SyncState.PENDING_UPDATE,
                    syncAttempts = MAX_ATTEMPTS_PER_ISSUE,
                    lastSyncError = "Remote record missing and lookup incomplete."
                )
            )
            errors.add("Remote record missing for '${issue.title}' and lookup could not be completed.")
            return ErrorCategory.LOOKUP_INCOMPLETE
        }

        // Complete lookup found no matching record: recreate using the same clientIssueId.
        val creation = sendCreate(issue.copy(remoteCreateMayHaveSucceeded = true))
        return when (creation) {
            is CreateResult.Success -> {
                dao.updateIssue(
                    issue.copy(
                        remoteId = creation.remoteId,
                        syncState = SyncState.SYNCED,
                        syncAttempts = 0,
                        lastSyncError = null,
                        remoteCreateMayHaveSucceeded = false
                    )
                )
                null
            }
            is CreateResult.Uncertain -> {
                dao.updateIssue(
                    issue.copy(
                        syncState = SyncState.PENDING_UPDATE,
                        syncAttempts = issue.syncAttempts + 1,
                        lastSyncError = creation.error,
                        remoteCreateMayHaveSucceeded = true
                    )
                )
                errors.add(creation.error ?: "Recreation outcome is uncertain for '${issue.title}'.")
                ErrorCategory.UNCERTAIN
            }
            is CreateResult.Failure -> {
                val attempts = if (creation.category == ErrorCategory.PERMANENT) {
                    MAX_ATTEMPTS_PER_ISSUE
                } else {
                    issue.syncAttempts + 1
                }
                dao.updateIssue(
                    issue.copy(
                        syncState = SyncState.PENDING_UPDATE,
                        syncAttempts = attempts,
                        lastSyncError = creation.error,
                        remoteCreateMayHaveSucceeded = true
                    )
                )
                errors.add(creation.error ?: "Recreation failed for '${issue.title}'.")
                creation.category
            }
        }
    }

    private suspend fun processDelete(
        issue: IssueEntity,
        errors: MutableList<String>
    ): ErrorCategory? {
        val remoteId = issue.remoteId

        if (remoteId != null) {
            val result = sendDelete(remoteId)
            if (result.isSuccess || result.isAlreadyGone) {
                dao.deleteIssueById(issue.id)
                return null
            }
            recordDeleteFailure(issue, result.error, result.category, errors)
            return result.category
        }

        if (issue.remoteCreateMayHaveSucceeded) {
            val recovered = recoverRemoteIdByClientIssueId(issue.clientIssueId)
            if (recovered.found && recovered.remoteId != null) {
                val result = sendDelete(recovered.remoteId)
                if (result.isSuccess || result.isAlreadyGone) {
                    dao.deleteIssueById(issue.id)
                    return null
                }
                recordDeleteFailure(issue, result.error, result.category, errors)
                return result.category
            }
            if (recovered.lookupComplete) {
                // Complete lookup confirms no remote record: safe to hard-delete locally.
                dao.deleteIssueById(issue.id)
                return null
            }
            recordDeleteFailure(
                issue,
                "Remote record could not be confirmed.",
                ErrorCategory.LOOKUP_INCOMPLETE,
                errors
            )
            return ErrorCategory.LOOKUP_INCOMPLETE
        }

        // No remote creation attempted and no remote id: hard-delete locally.
        dao.deleteIssueById(issue.id)
        return null
    }

    /**
     * Persists a failed deletion attempt. Exhausted issues stop being retried automatically.
     */
    private suspend fun recordDeleteFailure(
        issue: IssueEntity,
        error: String?,
        category: ErrorCategory,
        errors: MutableList<String>
    ) {
        val attempts = if (category == ErrorCategory.PERMANENT ||
            issue.syncAttempts + 1 >= MAX_ATTEMPTS_PER_ISSUE
        ) {
            MAX_ATTEMPTS_PER_ISSUE
        } else {
            issue.syncAttempts + 1
        }
        dao.updateIssue(
            issue.copy(
                syncState = SyncState.PENDING_DELETE,
                syncAttempts = attempts,
                lastSyncError = error
            )
        )
        errors.add(error ?: "Unable to delete remote record for '${issue.title}'.")
    }

    // ------------------------------------------------------------------
    // Remote helpers
    // ------------------------------------------------------------------

    private suspend fun sendCreate(issue: IssueEntity): CreateResult {
        val body = remoteIssueToJson(
            workspace = ApiConfig.WORKSPACE_KEY,
            clientIssueId = issue.clientIssueId,
            title = issue.title,
            description = issue.description,
            priority = issue.priority,
            status = issue.status,
            createdAt = issue.createdAt,
            updatedAt = issue.updatedAt
        )
        return try {
            val response = api.createObject(body)
            if (response.isSuccessful) {
                val remoteId = RemoteIssueParser.parse(
                    response.body() ?: return CreateResult.Failure(
                        "Empty response", ErrorCategory.TRANSIENT
                    )
                ).id
                if (remoteId.isNotEmpty()) {
                    CreateResult.Success(remoteId)
                } else {
                    CreateResult.Uncertain("Remote created the record but returned no id.")
                }
            } else {
                CreateResult.Failure(mapHttpError(response), httpCategory(response.code()))
            }
        } catch (e: HttpException) {
            CreateResult.Failure(mapHttpError(e.response()), httpCategory(e.code()))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Network or timeout failure: outcome is uncertain, keep the marker.
            CreateResult.Uncertain(e.message ?: "Network failure while creating issue.")
        }
    }

    private suspend fun sendUpdate(remoteId: String, issue: IssueEntity): UpdateResult {
        val body = remoteIssueToJson(
            workspace = ApiConfig.WORKSPACE_KEY,
            clientIssueId = issue.clientIssueId,
            title = issue.title,
            description = issue.description,
            priority = issue.priority,
            status = issue.status,
            createdAt = issue.createdAt,
            updatedAt = issue.updatedAt
        )
        return try {
            val response = api.updateObject(remoteId, body)
            if (response.isSuccessful) {
                UpdateResult.Success
            } else if (response.code() == 404 || response.code() == 410) {
                UpdateResult.Missing
            } else {
                UpdateResult.Failure(mapHttpError(response), httpCategory(response.code()))
            }
        } catch (e: HttpException) {
            when (e.code()) {
                404, 410 -> UpdateResult.Missing
                else -> UpdateResult.Failure(mapHttpError(e.response()), httpCategory(e.code()))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            UpdateResult.Failure(
                e.message ?: "Network failure while updating issue.",
                ErrorCategory.TRANSIENT
            )
        }
    }

    private suspend fun sendDelete(remoteId: String): DeleteResult {
        return try {
            val response = api.deleteObject(remoteId)
            when {
                response.isSuccessful -> DeleteResult.Success
                response.code() == 404 || response.code() == 410 -> DeleteResult.AlreadyGone
                else -> DeleteResult.Failure(mapHttpError(response), httpCategory(response.code()))
            }
        } catch (e: HttpException) {
            when (e.code()) {
                404, 410 -> DeleteResult.AlreadyGone
                else -> DeleteResult.Failure(mapHttpError(e.response()), httpCategory(e.code()))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            DeleteResult.Failure(
                e.message ?: "Network failure while deleting issue.",
                ErrorCategory.TRANSIENT
            )
        }
    }

    /**
     * Searches the remote workspace for an object matching [clientIssueId].
     *
     * Returns whether a match was found, the recovered remote id, and whether the lookup was
     * complete. The public GET /objects endpoint is documented and observed to return the whole
     * collection as a single JSON array without pagination parameters; a successful array response
     * is therefore treated as a complete lookup. Any other outcome stays incomplete and no blind
     * POST is issued.
     */
    private suspend fun recoverRemoteIdByClientIssueId(clientIssueId: String): Recovery {
        return try {
            val response = api.listObjects()
            val body = response.body()
            val list = body as? kotlinx.serialization.json.JsonArray ?: return Recovery(
                found = false,
                remoteId = null,
                lookupComplete = false
            )
            var foundRemote: RemoteIssue? = null
            val complete = response.isSuccessful
            for (element in list) {
                val remote = RemoteIssueParser.parse(element)
                val data = remote.data
                if (data != null && remote.id.isNotEmpty() &&
                    RemoteIssueParser.workspace(data) == ApiConfig.WORKSPACE_KEY &&
                    RemoteIssueParser.clientIssueId(data) == clientIssueId) {
                    foundRemote = remote
                    break
                }
            }
            Recovery(
                found = foundRemote != null,
                remoteId = foundRemote?.id,
                lookupComplete = complete,
                foundRemote = foundRemote
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Recovery(found = false, remoteId = null, lookupComplete = false)
        }
    }

    /**
     * Compares the recovered remote content with the latest local issue.
     *
     * A recovered object may hold older content, so a mismatch keeps the issue pending for an
     * update with the latest local values.
     */
    private fun remoteContentMatches(remote: RemoteIssue, local: IssueEntity): Boolean {
        val data = remote.data ?: return false
        return (remote.name.orEmpty()) == local.title &&
            (RemoteIssueParser.description(data).orEmpty()) == local.description &&
            RemoteIssueParser.priority(data) == local.priority &&
            RemoteIssueParser.status(data) == local.status
    }

    // ------------------------------------------------------------------
    // Pull remote changes
    // ------------------------------------------------------------------

    private suspend fun pullRemoteChanges(errors: MutableList<String>): PullOutcome {
        val response = try {
            api.listObjects()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            errors.add("Unable to retrieve remote issues.")
            return PullOutcome.TRANSIENT_FAILURE
        }

        if (!response.isSuccessful) {
            errors.add("Unable to retrieve remote issues.")
            return if (httpCategory(response.code()) == ErrorCategory.TRANSIENT) {
                PullOutcome.TRANSIENT_FAILURE
            } else {
                PullOutcome.PERMANENT_FAILURE
            }
        }

        // Only a successful response with a complete JSON array can drive destructive decisions.
        val list = response.body() as? kotlinx.serialization.json.JsonArray
            ?: return PullOutcome.INVALID_RESPONSE

        val remoteIds = mutableSetOf<String>()
        for (element in list) {
            val remote = RemoteIssueParser.parse(element)
            if (remote.id.isNotEmpty()) remoteIds.add(remote.id)

            val data = remote.data ?: continue
            if (RemoteIssueParser.workspace(data) != ApiConfig.WORKSPACE_KEY) continue

            val clientIssueId = RemoteIssueParser.clientIssueId(data) ?: continue
            val local = dao.getIssueByClientIssueId(clientIssueId)

            when {
                local == null -> {
                    dao.insertIssue(
                        IssueEntity(
                            clientIssueId = clientIssueId,
                            remoteId = remote.id,
                            title = remote.name ?: "",
                            description = RemoteIssueParser.description(data) ?: "",
                            priority = RemoteIssueParser.priority(data) ?: IssuePriority.MEDIUM,
                            status = RemoteIssueParser.status(data) ?: IssueStatus.OPEN,
                            createdAt = RemoteIssueParser.createdAt(data) ?: System.currentTimeMillis(),
                            updatedAt = RemoteIssueParser.updatedAt(data) ?: System.currentTimeMillis(),
                            syncState = SyncState.SYNCED
                        )
                    )
                }
                local.syncState == SyncState.SYNCED -> {
                    val remoteUpdatedAt = RemoteIssueParser.updatedAt(data) ?: local.updatedAt
                    if (remoteUpdatedAt > local.updatedAt) {
                        dao.updateIssue(
                            local.copy(
                                title = remote.name ?: local.title,
                                description = RemoteIssueParser.description(data) ?: local.description,
                                priority = RemoteIssueParser.priority(data) ?: local.priority,
                                status = RemoteIssueParser.status(data) ?: local.status,
                                updatedAt = remoteUpdatedAt
                            )
                        )
                    }
                }
                else -> {
                    // Pending local records always win.
                }
            }
        }

        // Remote deletion reconciliation: only against the verified complete collection, and only
        // for locally synced records. Pending records keep their own recovery workflow.
        for (local in dao.getAllSyncedIssues()) {
            val remoteId = local.remoteId ?: continue
            if (remoteId !in remoteIds) {
                dao.deleteIssueById(local.id)
            }
        }

        return PullOutcome.SUCCESS
    }

    // ------------------------------------------------------------------
    // Result types
    // ------------------------------------------------------------------

    private sealed class CreateResult {
        abstract val error: String?
        abstract val category: ErrorCategory
        abstract val isSuccess: Boolean
        data class Success(val remoteId: String) : CreateResult() {
            override val error: String? = null
            override val category: ErrorCategory = ErrorCategory.TRANSIENT
            override val isSuccess: Boolean = true
        }
        data class Uncertain(override val error: String?) : CreateResult() {
            override val category: ErrorCategory = ErrorCategory.UNCERTAIN
            override val isSuccess: Boolean = false
        }
        data class Failure(override val error: String?, override val category: ErrorCategory) : CreateResult() {
            override val isSuccess: Boolean = false
        }
    }

    private sealed class UpdateResult {
        abstract val error: String?
        abstract val category: ErrorCategory
        abstract val isSuccess: Boolean
        object Success : UpdateResult() {
            override val error: String? = null
            override val category: ErrorCategory = ErrorCategory.TRANSIENT
            override val isSuccess: Boolean = true
        }
        object Missing : UpdateResult() {
            override val error: String? = null
            override val category: ErrorCategory = ErrorCategory.PERMANENT
            override val isSuccess: Boolean = false
        }
        data class Failure(override val error: String?, override val category: ErrorCategory) : UpdateResult() {
            override val isSuccess: Boolean = false
        }
    }

    private sealed class DeleteResult {
        abstract val error: String?
        abstract val category: ErrorCategory
        abstract val isSuccess: Boolean
        abstract val isAlreadyGone: Boolean
        object Success : DeleteResult() {
            override val error: String? = null
            override val category: ErrorCategory = ErrorCategory.TRANSIENT
            override val isSuccess: Boolean = true
            override val isAlreadyGone: Boolean = false
        }
        object AlreadyGone : DeleteResult() {
            override val error: String? = null
            override val category: ErrorCategory = ErrorCategory.TRANSIENT
            override val isSuccess: Boolean = true
            override val isAlreadyGone: Boolean = true
        }
        data class Failure(override val error: String?, override val category: ErrorCategory) : DeleteResult() {
            override val isSuccess: Boolean = false
            override val isAlreadyGone: Boolean = false
        }
    }

    private data class Recovery(
        val found: Boolean,
        val remoteId: String?,
        val lookupComplete: Boolean,
        val foundRemote: RemoteIssue? = null
    )

    /**
     * Classifies an HTTP status into a retry category.
     *
     * Timeout, rate-limit and server errors are transient. Other 4xx responses are permanent.
     */
    private fun httpCategory(code: Int?): ErrorCategory {
        return when (code) {
            408, 429 -> ErrorCategory.TRANSIENT
            in 500..599 -> ErrorCategory.TRANSIENT
            in 400..499 -> ErrorCategory.PERMANENT
            else -> ErrorCategory.TRANSIENT
        }
    }

    private fun mapHttpError(response: retrofit2.Response<*>?): String {
        if (response == null) return "Network failure."
        return when {
            response.code() == 408 || response.code() == 504 -> "Request timed out."
            response.code() == 429 -> "Too many requests. Please try again later."
            response.code() in 500..599 -> "Remote server error."
            else -> "Remote request failed (${response.code()})."
        }
    }

    companion object {
        /** Maximum automatic attempts allowed for a single issue. */
        const val MAX_ATTEMPTS_PER_ISSUE = 5

        @Volatile
        private var INSTANCE: IssueRepository? = null

        fun getInstance(
            context: Context,
            requestSync: () -> Unit
        ): IssueRepository {
            return INSTANCE ?: synchronized(this) {
                val database = AppDatabase.getDatabase(context)
                val instance = IssueRepository(
                    dao = database.issueDao(),
                    api = RetrofitProvider.getApi(),
                    requestSync = requestSync
                )
                INSTANCE = instance
                instance
            }
        }
    }
}
