/**
 * Bug Tracker App - Assignment Activity Unit 3
 *
 * File: IssueEditorViewModel.kt
 * Purpose: Manages issue editor form state, validation, and save/cancel for create and edit modes.
 * Author: Osama Anwar Mohsen
 */

package com.osama.bugtracker.ui.editor

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.osama.bugtracker.data.local.IssueEntity
import com.osama.bugtracker.data.local.IssuePriority
import com.osama.bugtracker.data.local.IssueStatus
import com.osama.bugtracker.data.repository.IssueRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * UI state for the issue editor screen.
 */
data class EditorUiState(
    val title: String = "",
    val description: String = "",
    val priority: IssuePriority = IssuePriority.MEDIUM,
    val status: IssueStatus = IssueStatus.OPEN,
    val titleError: String? = null
)

/**
 * ViewModel for the issue editor screen, reusable for both creation and editing.
 *
 * Provides form state, inline validation (required title, max 100 characters), and duplicate
 * submission protection via a save-in-progress flag.
 */
class IssueEditorViewModel(private val repository: IssueRepository) : ViewModel() {

    private val _uiState = MutableStateFlow(EditorUiState())
    val uiState: StateFlow<EditorUiState> = _uiState.asStateFlow()

    private var issueId: Long? = null
    private var isEdit = false
    private var saving = false

    val isEditMode: Boolean
        get() = isEdit

    fun attach(issueId: Long?) {
        this.issueId = issueId
        isEdit = issueId != null
        val idToLoad = issueId
        if (isEdit && idToLoad != null) {
            viewModelScope.launch {
                val issue = repository.getIssue(idToLoad)
                if (issue != null) {
                    _uiState.value = _uiState.value.copy(
                        title = issue.title,
                        description = issue.description,
                        priority = issue.priority,
                        status = issue.status
                    )
                }
            }
        }
    }

    fun setTitle(title: String) {
        _uiState.value = _uiState.value.copy(title = title, titleError = null)
    }

    fun setDescription(description: String) {
        _uiState.value = _uiState.value.copy(description = description)
    }

    fun setPriority(priority: IssuePriority) {
        _uiState.value = _uiState.value.copy(priority = priority)
    }

    fun setStatus(status: IssueStatus) {
        _uiState.value = _uiState.value.copy(status = status)
    }

    /**
     * Validates the form. Returns true when the title is non-empty and within 100 characters.
     */
    fun validate(): Boolean {
        val title = uiState.value.title.trim()
        if (title.isEmpty()) {
            _uiState.value = _uiState.value.copy(titleError = "Title is required")
            return false
        }
        if (title.length > 100) {
            _uiState.value = _uiState.value.copy(titleError = "Title must be 100 characters or fewer")
            return false
        }
        _uiState.value = _uiState.value.copy(titleError = null)
        return true
    }

    fun save() = viewModelScope.launch {
        if (saving) return@launch // Duplicate-submission protection
        if (!validate()) return@launch
        saving = true
        try {
            val current = uiState.value
            val title = current.title.trim()
            if (isEdit) {
                issueId?.let { repository.updateIssue(it, title, current.description, current.priority) }
            } else {
                repository.createIssue(title, current.description, current.priority, current.status)
            }
        } finally {
            saving = false
        }
    }
}
