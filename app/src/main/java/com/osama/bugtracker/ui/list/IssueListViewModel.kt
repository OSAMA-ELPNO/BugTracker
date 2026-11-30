/**
 * Bug Tracker App - Assignment Activity Unit 3
 *
 * File: IssueListViewModel.kt
 * Purpose: Prepares issue list data for the UI, combining Room observations with search and status filtering.
 * Author: Osama Anwar Mohsen
 */

package com.osama.bugtracker.ui.list

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.osama.bugtracker.data.local.IssueEntity
import com.osama.bugtracker.data.local.IssuePriority
import com.osama.bugtracker.data.local.IssueStatus
import com.osama.bugtracker.data.repository.IssueRepository
import com.osama.bugtracker.data.repository.SyncResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * UI state for the issue list screen.
 */
data class IssueListUiState(
    val issues: List<IssueEntity> = emptyList(),
    val query: String = "",
    val filter: IssueStatus? = null,
    val syncMessage: String? = null
)

/**
 * ViewModel for the issue list screen.
 *
 * Reactively observes issues from Room and applies search and status filter in the ViewModel,
 * keeping the list reactive without hardcoded records.
 */
class IssueListViewModel(private val repository: IssueRepository) : ViewModel() {

    private val _uiState = MutableStateFlow(IssueListUiState())
    val uiState: StateFlow<IssueListUiState> = _uiState.asStateFlow()

    private var issues: List<IssueEntity> = emptyList()
    private var query: String = ""
    private var filter: IssueStatus? = null

    init {
        viewModelScope.launch {
            repository.observeIssues().collect { list ->
                issues = list
                refresh()
            }
        }
    }

    private fun refresh() {
        val filtered = issues.filter { issue ->
            val matchesQuery = query.isEmpty() ||
                issue.title.contains(query, ignoreCase = true) ||
                issue.description.contains(query, ignoreCase = true)
            val matchesFilter = filter == null || issue.status == filter
            matchesQuery && matchesFilter
        }
        _uiState.value = _uiState.value.copy(issues = filtered, query = query, filter = filter)
    }

    fun setQuery(newQuery: String) {
        query = newQuery
        refresh()
    }

    fun setFilter(newFilter: IssueStatus?) {
        filter = newFilter
        refresh()
    }

    fun createIssue(
        title: String,
        description: String,
        priority: IssuePriority,
        status: IssueStatus
    ) = viewModelScope.launch {
        repository.createIssue(title, description, priority, status)
        _uiState.value = _uiState.value.copy(syncMessage = null)
    }

    fun deleteIssue(issueId: Long) = viewModelScope.launch {
        repository.deleteIssue(issueId)
    }

    fun changeStatus(issueId: Long, status: IssueStatus) = viewModelScope.launch {
        repository.changeStatus(issueId, status)
    }

    fun sync() = viewModelScope.launch {
        val result = repository.sync()
        _uiState.value = _uiState.value.copy(
            syncMessage = when (result) {
                is SyncResult.Success -> "Synchronization completed."
                is SyncResult.Failed -> "Synchronization failed: ${result.message}"
            }
        )
    }
}
