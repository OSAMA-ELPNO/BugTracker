/**
 * Bug Tracker App - Assignment Activity Unit 3
 *
 * File: IssueEditorViewModel.kt
 * Purpose: Manages lifecycle-safe editor form state, validation, and single-submit save behaviour.
 * Author: Osama Anwar Mohsen
 */

package com.osama.bugtracker.ui.editor

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.osama.bugtracker.data.local.IssuePriority
import com.osama.bugtracker.data.local.IssueStatus
import com.osama.bugtracker.data.repository.IssueRepository
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Immutable editor form state.
 */
data class EditorUiState(
    val title: String = "",
    val description: String = "",
    val priority: IssuePriority = IssuePriority.MEDIUM,
    val status: IssueStatus = IssueStatus.OPEN,
    @androidx.annotation.StringRes val titleError: Int? = null,
    val isSubmitting: Boolean = false,
    val isEditMode: Boolean = false
)

/**
 * One-shot editor events.
 */
sealed interface EditorEvent {
    object Saved : EditorEvent
    object SaveFailed : EditorEvent
}

/**
 * ViewModel for the issue editor, reusable for creation and editing.
 *
 * Form values live in [SavedStateHandle] so they survive supported recreation. A stable draft
 * identifier is generated once and reused for repeated save attempts.
 */
class IssueEditorViewModel(
    private val savedStateHandle: SavedStateHandle,
    private val repository: IssueRepository
) : ViewModel() {

    private val titleFlow = savedStateHandle.getStateFlow(KEY_TITLE, "")
    private val descriptionFlow = savedStateHandle.getStateFlow(KEY_DESCRIPTION, "")
    private val priorityFlow = savedStateHandle.getStateFlow(
        KEY_PRIORITY, IssuePriority.MEDIUM.name
    )
    private val statusFlow = savedStateHandle.getStateFlow(
        KEY_STATUS, IssueStatus.OPEN.name
    )
    private val isEditFlow = savedStateHandle.getStateFlow(KEY_IS_EDIT, false)

    private val baseTitleFlow = savedStateHandle.getStateFlow(KEY_BASE_TITLE, "")
    private val baseDescriptionFlow = savedStateHandle.getStateFlow(KEY_BASE_DESCRIPTION, "")
    private val basePriorityFlow = savedStateHandle.getStateFlow(
        KEY_BASE_PRIORITY, IssuePriority.MEDIUM.name
    )
    private val baseStatusFlow = savedStateHandle.getStateFlow(
        KEY_BASE_STATUS, IssueStatus.OPEN.name
    )

    private val titleError = MutableStateFlow<Int?>(null)
    private val isSubmitting = MutableStateFlow(false)
    private val eventChannel = Channel<EditorEvent>(Channel.BUFFERED)

    val events = eventChannel.receiveAsFlow()

    private val formFlow = combine(
        titleFlow, descriptionFlow, priorityFlow, statusFlow
    ) { title, description, priority, status ->
        FormValues(title, description, priority.toPriority(), status.toStatus())
    }

    val uiState: StateFlow<EditorUiState> = combine(
        formFlow, isEditFlow, titleError, isSubmitting
    ) { form, isEdit, error, submitting ->
        EditorUiState(
            title = form.title,
            description = form.description,
            priority = form.priority,
            status = form.status,
            titleError = error,
            isSubmitting = submitting,
            isEditMode = isEdit
        )
    }.stateIn(
        scope = viewModelScope,
        started = kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(5000),
        initialValue = EditorUiState()
    )

    private val baselineFlow = combine(
        baseTitleFlow, baseDescriptionFlow, basePriorityFlow, baseStatusFlow
    ) { title, description, priority, status ->
        FormValues(title, description, priority.toPriority(), status.toStatus())
    }

    val hasUnsavedChanges: StateFlow<Boolean> = combine(
        formFlow, baselineFlow
    ) { form, baseline ->
        form != baseline
    }.stateIn(
        scope = viewModelScope,
        started = kotlinx.coroutines.flow.SharingStarted.WhileSubscribed(5000),
        initialValue = false
    )

    init {
        if (savedStateHandle.get<String>(KEY_DRAFT_ID) == null) {
            savedStateHandle[KEY_DRAFT_ID] = UUID.randomUUID().toString()
        }
    }

    /**
     * Attaches the editor mode and loads Room data only on the first entry into an edit session.
     *
     * After supported recreation the initialized marker matches the issue id, so restored form
     * values in SavedStateHandle are preserved instead of being overwritten by Room data.
     */
    fun attach(issueId: Long?) {
        if (issueId != null) {
            savedStateHandle[KEY_IS_EDIT] = true
            savedStateHandle[KEY_ISSUE_ID] = issueId
            if (savedStateHandle.get<Long>(KEY_INITIALIZED_ISSUE_ID) == issueId) {
                return
            }
            viewModelScope.launch {
                val issue = repository.getIssue(issueId)
                if (issue != null) {
                    setFormValues(
                        issue.title,
                        issue.description,
                        issue.priority.name,
                        issue.status.name
                    )
                    setBaseline(issue.title, issue.description, issue.priority.name, issue.status.name)
                }
                savedStateHandle[KEY_INITIALIZED_ISSUE_ID] = issueId
            }
        } else {
            savedStateHandle[KEY_IS_EDIT] = false
            savedStateHandle[KEY_ISSUE_ID] = null
            savedStateHandle[KEY_INITIALIZED_ISSUE_ID] = null
            setBaseline(
                savedStateHandle.get<String>(KEY_TITLE).orEmpty(),
                savedStateHandle.get<String>(KEY_DESCRIPTION).orEmpty(),
                savedStateHandle.get<String>(KEY_PRIORITY) ?: IssuePriority.MEDIUM.name,
                savedStateHandle.get<String>(KEY_STATUS) ?: IssueStatus.OPEN.name
            )
        }
    }

    fun setTitle(title: String) {
        savedStateHandle[KEY_TITLE] = title
        titleError.value = null
    }

    fun setDescription(description: String) {
        savedStateHandle[KEY_DESCRIPTION] = description
    }

    fun setPriority(priority: IssuePriority) {
        savedStateHandle[KEY_PRIORITY] = priority.name
    }

    fun setStatus(status: IssueStatus) {
        savedStateHandle[KEY_STATUS] = status.name
    }

    /**
     * Validates the form. Returns true when the title is non-empty and within 100 characters.
     */
    fun validate(): Boolean {
        val title = savedStateHandle.get<String>(KEY_TITLE).orEmpty().trim()
        if (title.isEmpty()) {
            titleError.value = com.osama.bugtracker.R.string.validation_title_required
            return false
        }
        if (title.length > 100) {
            titleError.value = com.osama.bugtracker.R.string.validation_title_too_long
            return false
        }
        titleError.value = null
        return true
    }

    /**
     * Saves the issue once. Additional taps while submitting are ignored.
     */
    fun save() {
        if (isSubmitting.value) return
        if (!validate()) return
        isSubmitting.value = true
        viewModelScope.launch {
            try {
                val title = savedStateHandle.get<String>(KEY_TITLE).orEmpty().trim()
                val description = savedStateHandle.get<String>(KEY_DESCRIPTION).orEmpty()
                val priority = savedStateHandle.get<String>(KEY_PRIORITY).orEmpty().toPriority()
                val status = savedStateHandle.get<String>(KEY_STATUS).orEmpty().toStatus()

                if (uiState.value.isEditMode) {
                    savedStateHandle.get<Long>(KEY_ISSUE_ID)?.let { id ->
                        repository.updateIssue(id, title, description, priority, status)
                    }
                } else {
                    val draftId = savedStateHandle.get<String>(KEY_DRAFT_ID)!!
                    repository.createIssue(title, description, priority, status, draftId)
                }

                markClean()
                eventChannel.send(EditorEvent.Saved)
            } catch (_: Exception) {
                eventChannel.send(EditorEvent.SaveFailed)
            } finally {
                isSubmitting.value = false
            }
        }
    }

    private fun setFormValues(
        title: String,
        description: String,
        priority: String,
        status: String
    ) {
        savedStateHandle[KEY_TITLE] = title
        savedStateHandle[KEY_DESCRIPTION] = description
        savedStateHandle[KEY_PRIORITY] = priority
        savedStateHandle[KEY_STATUS] = status
    }

    private fun markClean() {
        setBaseline(
            savedStateHandle.get<String>(KEY_TITLE).orEmpty(),
            savedStateHandle.get<String>(KEY_DESCRIPTION).orEmpty(),
            savedStateHandle.get<String>(KEY_PRIORITY) ?: IssuePriority.MEDIUM.name,
            savedStateHandle.get<String>(KEY_STATUS) ?: IssueStatus.OPEN.name
        )
        if (!uiState.value.isEditMode) {
            savedStateHandle[KEY_DRAFT_ID] = UUID.randomUUID().toString()
        }
    }

    private fun setBaseline(
        title: String,
        description: String,
        priority: String,
        status: String
    ) {
        savedStateHandle[KEY_BASE_TITLE] = title
        savedStateHandle[KEY_BASE_DESCRIPTION] = description
        savedStateHandle[KEY_BASE_PRIORITY] = priority
        savedStateHandle[KEY_BASE_STATUS] = status
    }

    private fun String.toPriority(): IssuePriority =
        runCatching { IssuePriority.valueOf(this) }.getOrDefault(IssuePriority.MEDIUM)

    private fun String.toStatus(): IssueStatus =
        runCatching { IssueStatus.valueOf(this) }.getOrDefault(IssueStatus.OPEN)

    private data class FormValues(
        val title: String,
        val description: String,
        val priority: IssuePriority,
        val status: IssueStatus
    )

    companion object {
        private const val KEY_TITLE = "title"
        private const val KEY_DESCRIPTION = "description"
        private const val KEY_PRIORITY = "priority"
        private const val KEY_STATUS = "status"
        private const val KEY_IS_EDIT = "isEdit"
        private const val KEY_ISSUE_ID = "issueId"
        private const val KEY_DRAFT_ID = "draftClientIssueId"
        private const val KEY_INITIALIZED_ISSUE_ID = "initializedIssueId"
        private const val KEY_BASE_TITLE = "baseTitle"
        private const val KEY_BASE_DESCRIPTION = "baseDescription"
        private const val KEY_BASE_PRIORITY = "basePriority"
        private const val KEY_BASE_STATUS = "baseStatus"
    }
}
