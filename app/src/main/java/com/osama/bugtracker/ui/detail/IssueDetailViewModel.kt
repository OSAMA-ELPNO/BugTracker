/**
 * Bug Tracker App - Assignment Activity Unit 3
 *
 * File: IssueDetailViewModel.kt
 * Purpose: Prepares issue detail data and handles delete and status change actions for the detail screen.
 * Author: Osama Anwar Mohsen
 */

package com.osama.bugtracker.ui.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.osama.bugtracker.data.local.IssueEntity
import com.osama.bugtracker.data.local.IssueStatus
import com.osama.bugtracker.data.repository.IssueRepository
import com.osama.bugtracker.data.repository.SyncResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * UI state for the issue detail screen.
 */
data class IssueDetailUiState(
    val issue: IssueEntity? = null,
    val issueMissing: Boolean = false,
    val syncMessage: String? = null
)

/**
 * ViewModel for the issue detail screen.
 *
 * Observes a single issue reactively and handles deletion and status changes. Gracefully handles
 * the issue disappearing (for example after synchronization or deletion elsewhere).
 */
class IssueDetailViewModel(private val repository: IssueRepository) : ViewModel() {

    private val _uiState = MutableStateFlow(IssueDetailUiState())
    val uiState: StateFlow<IssueDetailUiState> = _uiState.asStateFlow()

    private var issueId: Long = 0

    fun attach(issueId: Long) {
        this.issueId = issueId
        viewModelScope.launch {
            repository.observeIssue(issueId).collect { list ->
                val found = list.firstOrNull()
                _uiState.value = _uiState.value.copy(
                    issue = found,
                    issueMissing = found == null
                )
            }
        }
    }

    fun deleteIssue() = viewModelScope.launch {
        repository.deleteIssue(issueId)
    }

    fun changeStatus(status: IssueStatus) = viewModelScope.launch {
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
