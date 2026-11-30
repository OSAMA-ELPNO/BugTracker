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
import com.osama.bugtracker.data.remote.RemoteIssueParser
import com.osama.bugtracker.data.remote.remoteIssueToJson
import com.osama.bugtracker.data.remote.RetrofitProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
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
 * Single source of truth for issue data.
 *
 * Room is the primary data source. All issue changes are written to Room before remote
 * synchronization is attempted, so basic issue management works without internet.
 */
class IssueRepository private constructor(
    private val dao: IssueDao,
    private val api: IssueApi,
    private val appScope: CoroutineScope
) {

    fun observeIssues(): Flow<List<IssueEntity>> = dao.observeIssues()

    fun observeIssue(issueId: Long): Flow<List<IssueEntity>> = dao.observeIssue(issueId)

    suspend fun getIssue(issueId: Long): IssueEntity? = dao.getIssue(issueId)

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
    ): IssueEntity {
        val now = System.currentTimeMillis()
        val entity = IssueEntity(
            clientIssueId = UUID.randomUUID().toString(),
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
        val id = dao.insertIssue(entity)
        val created = entity.copy(id = id)

        // Trigger synchronization without blocking the local write.
        appScope.launch {
            sync()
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
        priority: IssuePriority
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
            updatedAt = now,
            syncState = newSyncState,
            syncAttempts = 0,
            lastSyncError = null,
            remoteCreateMayHaveSucceeded = false
        )
        dao.updateIssue(updated)

        appScope.launch {
            sync()
        }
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
            lastSyncError = null,
            remoteCreateMayHaveSucceeded = false
        )
        dao.updateIssue(updated)

        appScope.launch {
            sync()
        }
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

        appScope.launch {
            sync()
        }
    }

    /**
     * Synchronizes pending local changes with the remote backend, then pulls remote changes.
     *
     * Push and pull are clearly separated. Each issue is processed independently so one failure
     * does not block the others.
     */
    suspend fun sync(): SyncResult {
        val pushErrors = mutableListOf<String>()
        withContext(Dispatchers.IO) {
            pushPendingChanges(pushErrors)
            pullRemoteChanges(pushErrors)
        }
        return if (pushErrors.isEmpty()) {
            SyncResult.Success
        } else {
            SyncResult.Failed(pushErrors.distinct().joinToString("; "))
        }
    }

    // ------------------------------------------------------------------
    // Push pending changes
    // ------------------------------------------------------------------

    private suspend fun pushPendingChanges(errors: MutableList<String>) {
        // A. Creates first.
        val creates = dao.getAllPendingIssues().filter { it.syncState == SyncState.PENDING_CREATE }
        for (issue in creates) {
            processCreate(issue, errors)
        }

        // B. Updates.
        val updates = dao.getAllPendingIssues().filter { it.syncState == SyncState.PENDING_UPDATE }
        for (issue in updates) {
            processUpdate(issue, errors)
        }

        // C. Deletes.
        val deletes = dao.getAllPendingIssues().filter { it.syncState == SyncState.PENDING_DELETE }
        for (issue in deletes) {
            processDelete(issue, errors)
        }
    }

    private suspend fun processCreate(issue: IssueEntity, errors: MutableList<String>) {
        // Uncertain outcome from a previous POST: try to recover before sending another POST.
        if (issue.remoteCreateMayHaveSucceeded) {
            val recovered = recoverRemoteIdByClientIssueId(issue.clientIssueId)
            if (recovered.found) {
                dao.updateIssue(
                    issue.copy(
                        remoteId = recovered.remoteId,
                        syncState = SyncState.SYNCED,
                        syncAttempts = 0,
                        lastSyncError = null,
                        remoteCreateMayHaveSucceeded = false
                    )
                )
                return
            }
            if (!recovered.lookupComplete) {
                // Lookup could not be completed reliably: do not blindly POST again.
                errors.add("Unable to confirm remote state for issue '${issue.title}'. Keeping pending.")
                return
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
        when (result) {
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
            }
            is CreateResult.Failure -> {
                dao.updateIssue(
                    marking.copy(
                        syncAttempts = nextAttempts,
                        lastSyncError = result.error
                    )
                )
                errors.add(result.error ?: "Sync failed for '${issue.title}'.")
            }
        }
    }

    private suspend fun processUpdate(issue: IssueEntity, errors: MutableList<String>) {
        val remoteId = issue.remoteId ?: return
        val nextAttempts = issue.syncAttempts + 1
        val marking = issue.copy(syncAttempts = nextAttempts, lastSyncError = null)
        dao.updateIssue(marking)

        val result = sendUpdate(remoteId, marking)
        when (result) {
            is UpdateResult.Success -> {
                dao.updateIssue(
                    marking.copy(
                        syncState = SyncState.SYNCED,
                        syncAttempts = 0,
                        lastSyncError = null
                    )
                )
            }
            is UpdateResult.Missing -> {
                recoverOrRecreateAfterMissing(marking, errors)
            }
            is UpdateResult.Failure -> {
                dao.updateIssue(
                    marking.copy(
                        syncState = SyncState.PENDING_UPDATE,
                        syncAttempts = nextAttempts,
                        lastSyncError = result.error
                    )
                )
                errors.add(result.error ?: "Sync failed for '${issue.title}'.")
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
    ) {
        val recovered = recoverRemoteIdByClientIssueId(issue.clientIssueId)
        if (recovered.found) {
            dao.updateIssue(
                issue.copy(
                    remoteId = recovered.remoteId,
                    syncState = SyncState.SYNCED,
                    syncAttempts = 0,
                    lastSyncError = null,
                    remoteCreateMayHaveSucceeded = false
                )
            )
            return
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
            return
        }

        // Complete lookup found no matching record: recreate using the same clientIssueId.
        val creation = sendCreate(issue.copy(remoteCreateMayHaveSucceeded = true))
        when (creation) {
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
            }
            is CreateResult.Failure -> {
                dao.updateIssue(
                    issue.copy(
                        syncState = SyncState.PENDING_UPDATE,
                        syncAttempts = issue.syncAttempts + 1,
                        lastSyncError = creation.error,
                        remoteCreateMayHaveSucceeded = true
                    )
                )
                errors.add(creation.error ?: "Recreation failed for '${issue.title}'.")
            }
        }
    }

    private suspend fun processDelete(issue: IssueEntity, errors: MutableList<String>) {
        val remoteId = issue.remoteId

        if (remoteId != null) {
            val result = sendDelete(remoteId)
            when {
                result.isSuccess || result.isAlreadyGone -> {
                    dao.deleteIssueById(issue.id)
                }
                else -> {
                    dao.updateIssue(
                        issue.copy(
                            syncAttempts = issue.syncAttempts + 1,
                            lastSyncError = result.error
                        )
                    )
                    errors.add(result.error ?: "Sync failed for '${issue.title}'.")
                }
            }
            return
        }

        if (issue.remoteCreateMayHaveSucceeded) {
            val recovered = recoverRemoteIdByClientIssueId(issue.clientIssueId)
            if (recovered.found) {
                val foundRemoteId = recovered.remoteId ?: ""
                val result = sendDelete(foundRemoteId)
                when {
                    result.isSuccess || result.isAlreadyGone -> {
                        dao.deleteIssueById(issue.id)
                    }
                    else -> {
                        errors.add(result.error ?: "Unable to delete remote record for '${issue.title}'.")
                    }
                }
            } else if (recovered.lookupComplete) {
                // Complete lookup confirms no remote record: safe to hard-delete locally.
                dao.deleteIssueById(issue.id)
            } else {
                errors.add("Unable to confirm remote state for issue '${issue.title}'. Keeping deletion pending.")
            }
            return
        }

        // No remote creation attempted and no remote id: hard-delete locally.
        dao.deleteIssueById(issue.id)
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
                val remoteId = RemoteIssueParser.parse(response.body() ?: return CreateResult.Failure("Empty response")).id
                if (remoteId.isNotEmpty()) {
                    CreateResult.Success(remoteId)
                } else {
                    CreateResult.Uncertain("Remote created the record but returned no id.")
                }
            } else {
                CreateResult.Failure(mapHttpError(response))
            }
        } catch (e: HttpException) {
            CreateResult.Failure(mapHttpError(e.response()))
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
                UpdateResult.Failure(mapHttpError(response))
            }
        } catch (e: HttpException) {
            when (e.code()) {
                404, 410 -> UpdateResult.Missing
                else -> UpdateResult.Failure(mapHttpError(e.response()))
            }
        } catch (e: Exception) {
            UpdateResult.Failure(e.message ?: "Network failure while updating issue.")
        }
    }

    private suspend fun sendDelete(remoteId: String): DeleteResult {
        return try {
            val response = api.deleteObject(remoteId)
            when {
                response.isSuccessful -> DeleteResult.Success
                response.code() == 404 || response.code() == 410 -> DeleteResult.AlreadyGone
                else -> DeleteResult.Failure(mapHttpError(response))
            }
        } catch (e: HttpException) {
            when (e.code()) {
                404, 410 -> DeleteResult.AlreadyGone
                else -> DeleteResult.Failure(mapHttpError(e.response()))
            }
        } catch (e: Exception) {
            DeleteResult.Failure(e.message ?: "Network failure while deleting issue.")
        }
    }

    /**
     * Searches the remote workspace for an object matching [clientIssueId].
     *
     * Returns whether a match was found, the recovered remote id, and whether the lookup was
     * complete. Because the public list endpoint may not return the entire workspace, an incomplete
     * lookup is treated conservatively: no blind POST is issued.
     */
    private suspend fun recoverRemoteIdByClientIssueId(clientIssueId: String): Recovery {
        return try {
            val response = api.listObjects()
            val body = response.body()
            val list = when (body) {
                is kotlinx.serialization.json.JsonArray -> body
                else -> kotlinx.serialization.json.JsonArray(emptyList())
            }
            var foundId: String? = null
            var complete = response.isSuccessful
            for (element in list) {
                val remote = RemoteIssueParser.parse(element)
                if (remote.data != null &&
                    RemoteIssueParser.workspace(remote.data) == ApiConfig.WORKSPACE_KEY &&
                    RemoteIssueParser.clientIssueId(remote.data) == clientIssueId) {
                    foundId = remote.id
                    break
                }
            }
            Recovery(found = foundId != null, remoteId = foundId, lookupComplete = complete)
        } catch (e: Exception) {
            Recovery(found = false, remoteId = null, lookupComplete = false)
        }
    }

    // ------------------------------------------------------------------
    // Pull remote changes
    // ------------------------------------------------------------------

    private suspend fun pullRemoteChanges(errors: MutableList<String>) {
        val response = try {
            api.listObjects()
        } catch (e: Exception) {
            errors.add("Unable to retrieve remote issues.")
            return
        }

        if (!response.isSuccessful) {
            errors.add("Unable to retrieve remote issues.")
            return
        }

        val body = response.body()
        val list = when (body) {
            is kotlinx.serialization.json.JsonArray -> body
            else -> kotlinx.serialization.json.JsonArray(emptyList())
        }

        val synced = dao.getAllSyncedIssues()

        for (element in list) {
            val remote = RemoteIssueParser.parse(element)
            if (remote.data == null) continue
            if (RemoteIssueParser.workspace(remote.data) != ApiConfig.WORKSPACE_KEY) continue

            val clientIssueId = RemoteIssueParser.clientIssueId(remote.data) ?: continue
            val existing = synced.firstOrNull { it.clientIssueId == clientIssueId }
            val localPending = dao.getIssueByClientIssueId(clientIssueId)

            if (existing == null && localPending == null) {
                // Unknown valid remote issue: insert locally as synced.
                dao.insertIssue(
                    IssueEntity(
                        clientIssueId = clientIssueId,
                        remoteId = remote.id,
                        title = remote.name ?: "",
                        description = RemoteIssueParser.description(remote.data) ?: "",
                        priority = RemoteIssueParser.priority(remote.data) ?: IssuePriority.MEDIUM,
                        status = RemoteIssueParser.status(remote.data) ?: IssueStatus.OPEN,
                        createdAt = RemoteIssueParser.createdAt(remote.data) ?: System.currentTimeMillis(),
                        updatedAt = RemoteIssueParser.updatedAt(remote.data) ?: System.currentTimeMillis(),
                        syncState = SyncState.SYNCED
                    )
                )
            } else if (existing != null && localPending == null) {
                // Known synced issue: update local data only if remote is newer.
                val remoteUpdatedAt = RemoteIssueParser.updatedAt(remote.data) ?: existing.updatedAt
                if (remoteUpdatedAt > existing.updatedAt) {
                    dao.updateIssue(
                        existing.copy(
                            title = remote.name ?: existing.title,
                            description = RemoteIssueParser.description(remote.data) ?: existing.description,
                            priority = RemoteIssueParser.priority(remote.data) ?: existing.priority,
                            status = RemoteIssueParser.status(remote.data) ?: existing.status,
                            updatedAt = remoteUpdatedAt
                        )
                    )
                }
            }
            // Locally pending issues are never overwritten with remote data.

            // Remote deletion safety: we do not hard-delete local synced issues merely because they
            // are absent from a single remote list response; the public list may be incomplete.
        }
    }

    // ------------------------------------------------------------------
    // Result types
    // ------------------------------------------------------------------

    private sealed class CreateResult {
        abstract val error: String?
        abstract val isSuccess: Boolean
        abstract val isUncertain: Boolean
        data class Success(val remoteId: String) : CreateResult() {
            override val error: String? = null
            override val isSuccess: Boolean = true
            override val isUncertain: Boolean = false
        }
        data class Uncertain(override val error: String?) : CreateResult() {
            override val isSuccess: Boolean = false
            override val isUncertain: Boolean = true
        }
        data class Failure(override val error: String?) : CreateResult() {
            override val isSuccess: Boolean = false
            override val isUncertain: Boolean = false
        }
    }

    private sealed class UpdateResult {
        abstract val error: String?
        abstract val isSuccess: Boolean
        object Success : UpdateResult() {
            override val error: String? = null
            override val isSuccess: Boolean = true
        }
        object Missing : UpdateResult() {
            override val error: String? = null
            override val isSuccess: Boolean = false
        }
        data class Failure(override val error: String?) : UpdateResult() {
            override val isSuccess: Boolean = false
        }
    }

    private sealed class DeleteResult {
        abstract val error: String?
        abstract val isSuccess: Boolean
        abstract val isAlreadyGone: Boolean
        object Success : DeleteResult() {
            override val error: String? = null
            override val isSuccess: Boolean = true
            override val isAlreadyGone: Boolean = false
        }
        object AlreadyGone : DeleteResult() {
            override val error: String? = null
            override val isSuccess: Boolean = true
            override val isAlreadyGone: Boolean = true
        }
        data class Failure(override val error: String?) : DeleteResult() {
            override val isSuccess: Boolean = false
            override val isAlreadyGone: Boolean = false
        }
    }

    private data class Recovery(
        val found: Boolean,
        val remoteId: String?,
        val lookupComplete: Boolean
    )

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

        fun getInstance(context: Context, appScope: CoroutineScope): IssueRepository {
            return INSTANCE ?: synchronized(this) {
                val database = AppDatabase.getDatabase(context)
                val instance = IssueRepository(
                    dao = database.issueDao(),
                    api = RetrofitProvider.getApi(),
                    appScope = appScope
                )
                INSTANCE = instance
                instance
            }
        }
    }
}
