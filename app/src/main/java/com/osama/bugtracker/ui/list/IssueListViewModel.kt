/**
 * Bug Tracker App - Assignment Activity Unit 3
 *
 * File: IssueListViewModel.kt
 * Purpose: Prepares reactive issue list state, sync status, and user events for the list screen.
 * Author: Osama Anwar Mohsen
 */

package com.osama.bugtracker.ui.list

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.osama.bugtracker.data.local.IssueEntity
import com.osama.bugtracker.data.local.IssuePriority
import com.osama.bugtracker.data.local.IssueStatus
import com.osama.bugtracker.data.repository.IssueRepository
import com.osama.bugtracker.data.repository.PullOutcome
import com.osama.bugtracker.sync.NetworkMonitor
import com.osama.bugtracker.sync.SyncScheduler
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * UI state for the issue list screen.
 */
data class IssueListUiState(
    val issues: List<IssueEntity> = emptyList(),
    val query: String = "",
    val filter: IssueStatus? = null,
    val pendingCount: Int = 0,
    val failedCount: Int = 0,
    val isOnline: Boolean = true,
    val isSyncing: Boolean = false,
    val isSyncQueued: Boolean = false,
    val pullFailed: Boolean = false
)

/**
 * One-shot messages for the list screen.
 */
sealed interface ListEvent {
    data class Message(val resId: Int) : ListEvent
}

/**
 * ViewModel for the issue list screen.
 *
 * Search text and filter live in [SavedStateHandle]. Counts and sync activity come from real
 * Room and WorkManager state.
 */
class IssueListViewModel(
    private val savedStateHandle: SavedStateHandle,
    private val repository: IssueRepository,
    private val scheduler: SyncScheduler,
    networkMonitor: NetworkMonitor
) : ViewModel() {

    private val queryFlow = savedStateHandle.getStateFlow(KEY_QUERY, "")
    private val filterFlow = savedStateHandle.getStateFlow(KEY_FILTER, "")

    private val eventChannel = Channel<ListEvent>(Channel.BUFFERED)
    val events = eventChannel.receiveAsFlow()

    private var wasRunning = false

    init {
        viewModelScope.launch {
            scheduler.observeWork().collect { workInfos ->
                val running = workInfos.any {
                    it.state == androidx.work.WorkInfo.State.RUNNING
                }
                if (wasRunning && !running) {
                    val pending = repository.observePendingCount().first()
                    val failed = repository.observeFailedCount().first()
                    val pullOk = repository.observePullOutcome().first() == PullOutcome.SUCCESS
                    val complete = pending == 0 && failed == 0 && pullOk
                    eventChannel.send(
                        ListEvent.Message(
                            if (complete) com.osama.bugtracker.R.string.sync_completed
                            else com.osama.bugtracker.R.string.sync_failed
                        )
                    )
                }
                wasRunning = running
            }
        }
    }

    private val visibleIssuesFlow = combine(
        repository.observeIssues(), queryFlow, filterFlow
    ) { issues, query, filterName ->
        val filter = runCatching { IssueStatus.valueOf(filterName) }.getOrNull()
        val visible = issues.filter { issue ->
            val matchesQuery = query.isEmpty() ||
                issue.title.contains(query, ignoreCase = true) ||
                issue.description.contains(query, ignoreCase = true)
            matchesQuery && (filter == null || issue.status == filter)
        }
        VisibleIssues(visible, query, filter)
    }

    private val statusFlow = combine(
        repository.observePendingCount(),
        repository.observeFailedCount(),
        networkMonitor.isOnline,
        scheduler.observeWork(),
        repository.observePullOutcome()
    ) { pending, failed, online, workInfos, pull ->
        SyncStatus(
            pending = pending,
            failed = failed,
            online = online,
            syncing = workInfos.any { it.state == androidx.work.WorkInfo.State.RUNNING },
            queued = workInfos.any {
                it.state == androidx.work.WorkInfo.State.ENQUEUED ||
                    it.state == androidx.work.WorkInfo.State.BLOCKED
            },
            pullFailed = pull != PullOutcome.SUCCESS
        )
    }

    val uiState: StateFlow<IssueListUiState> = combine(
        visibleIssuesFlow, statusFlow
    ) { visible, status ->
        IssueListUiState(
            issues = visible.issues,
            query = visible.query,
            filter = visible.filter,
            pendingCount = status.pending,
            failedCount = status.failed,
            isOnline = status.online,
            isSyncing = status.syncing,
            isSyncQueued = status.queued,
            pullFailed = status.pullFailed
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = IssueListUiState()
    )

    fun setQuery(value: String) {
        savedStateHandle[KEY_QUERY] = value
    }

    fun setFilter(status: IssueStatus?) {
        savedStateHandle[KEY_FILTER] = status?.name.orEmpty()
    }

    fun createIssue(
        title: String,
        description: String,
        priority: IssuePriority,
        status: IssueStatus
    ) = viewModelScope.launch {
        repository.createIssue(title, description, priority, status)
        eventChannel.send(ListEvent.Message(com.osama.bugtracker.R.string.message_saved_offline))
    }

    fun deleteIssue(issueId: Long) = viewModelScope.launch {
        repository.deleteIssue(issueId)
    }

    fun changeStatus(issueId: Long, status: IssueStatus) = viewModelScope.launch {
        repository.changeStatus(issueId, status)
    }

    /** Requests a real manual pull through WorkManager. */
    fun sync() {
        scheduler.requestSync(forcePull = true)
        viewModelScope.launch {
            eventChannel.send(ListEvent.Message(com.osama.bugtracker.R.string.sync_started))
        }
    }

    /** Resets failed issues and enqueues an explicit retry. */
    fun retryFailed() {
        scheduler.retryNow()
        viewModelScope.launch {
            eventChannel.send(ListEvent.Message(com.osama.bugtracker.R.string.sync_started))
        }
    }

    private data class VisibleIssues(
        val issues: List<IssueEntity>,
        val query: String,
        val filter: IssueStatus?
    )

    private data class SyncStatus(
        val pending: Int,
        val failed: Int,
        val online: Boolean,
        val syncing: Boolean,
        val queued: Boolean,
        val pullFailed: Boolean
    )

    companion object {
        private const val KEY_QUERY = "query"
        private const val KEY_FILTER = "filter"
    }
}
