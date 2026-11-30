/**
 * Bug Tracker App - Assignment Activity Unit 3
 *
 * File: IssueEditorScreen.kt
 * Purpose: A reusable issue editor screen with dropdown selection and unsaved-change protection.
 * Author: Osama Anwar Mohsen
 */

package com.osama.bugtracker.ui.editor

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.osama.bugtracker.R
import com.osama.bugtracker.data.local.IssuePriority
import com.osama.bugtracker.data.local.IssueStatus
import com.osama.bugtracker.ui.theme.BugTrackerColors as C
import com.osama.bugtracker.ui.theme.BugTrackerType as T

/**
 * The issue editor screen, reusable for creating and editing issues.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IssueEditorScreen(
    navController: androidx.navigation.NavHostController,
    factory: ViewModelProvider.Factory,
    issueId: Long?
) {
    val viewModel: IssueEditorViewModel = viewModel(factory = factory)
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isDirty by viewModel.hasUnsavedChanges.collectAsStateWithLifecycle()
    var discardDialogOpen by remember { mutableStateOf(false) }
    var priorityExpanded by remember { mutableStateOf(false) }
    var statusExpanded by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val appContext = LocalContext.current

    LaunchedEffect(issueId) {
        viewModel.attach(issueId)
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                EditorEvent.Saved -> navController.popBackStack()
                EditorEvent.SaveFailed -> snackbarHostState.showSnackbar(
                    appContext.getString(R.string.message_save_failed)
                )
            }
        }
    }

    fun requestBack() {
        if (isDirty) discardDialogOpen = true else navController.popBackStack()
    }

    BackHandler(enabled = true) { requestBack() }

    val title = if (uiState.isEditMode) {
        stringResource(R.string.editor_title_edit)
    } else {
        stringResource(R.string.editor_title_create)
    }

    Scaffold(
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
    ) { paddingValues ->
        Column(modifier = Modifier.fillMaxSize().padding(paddingValues)) {
            TopAppBar(
                title = { Text(text = title, style = T.TitleMedium) },
                colors = androidx.compose.material3.TopAppBarDefaults.mediumTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                actions = {
                    IconButton(onClick = { requestBack() }) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.button_cancel)
                        )
                    }
                }
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 24.dp)
            ) {
                Text(text = stringResource(R.string.field_title), style = T.Label)
                OutlinedTextField(
                    value = uiState.title,
                    onValueChange = { viewModel.setTitle(it) },
                    label = { Text(text = stringResource(R.string.field_title_hint)) },
                    singleLine = true,
                    enabled = !uiState.isSubmitting,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)
                )
                uiState.titleError?.let { error ->
                    Text(
                        text = appContext.getString(error),
                        style = T.BodySmall,
                        color = C.SyncFailed,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }

                Text(
                    text = stringResource(R.string.field_description),
                    style = T.Label,
                    modifier = Modifier.padding(top = 8.dp)
                )
                OutlinedTextField(
                    value = uiState.description,
                    onValueChange = { viewModel.setDescription(it) },
                    label = { Text(text = stringResource(R.string.field_description_hint)) },
                    minLines = 3,
                    enabled = !uiState.isSubmitting,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)
                )

                PrioritySelector(
                    priority = uiState.priority,
                    expanded = priorityExpanded,
                    onExpandedChange = { priorityExpanded = it },
                    enabled = !uiState.isSubmitting,
                    onSelect = { viewModel.setPriority(it) }
                )

                if (uiState.isEditMode) {
                    StatusSelector(
                        status = uiState.status,
                        expanded = statusExpanded,
                        onExpandedChange = { statusExpanded = it },
                        enabled = !uiState.isSubmitting,
                        onSelect = { viewModel.setStatus(it) }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = { requestBack() },
                        enabled = !uiState.isSubmitting,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(text = stringResource(R.string.button_cancel))
                    }
                    Button(
                        onClick = { viewModel.save() },
                        enabled = uiState.title.trim().isNotEmpty() && !uiState.isSubmitting,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = C.AccentWarmAmber,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        if (uiState.isSubmitting) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp,
                                modifier = Modifier.padding(end = 8.dp).size(18.dp)
                            )
                        }
                        Text(text = stringResource(R.string.button_save))
                    }
                }
            }
        }
    }

    if (discardDialogOpen) {
        AlertDialog(
            onDismissRequest = { discardDialogOpen = false },
            title = { Text(text = stringResource(R.string.discard_title)) },
            text = { Text(text = stringResource(R.string.discard_message)) },
            confirmButton = {
                Button(
                    onClick = { discardDialogOpen = false; navController.popBackStack() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text(text = stringResource(R.string.discard_confirm))
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { discardDialogOpen = false }) {
                    Text(text = stringResource(R.string.button_cancel))
                }
            }
        )
    }
}

/**
 * Dropdown selector for issue priority.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PrioritySelector(
    priority: IssuePriority,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    enabled: Boolean,
    onSelect: (IssuePriority) -> Unit
) {
    Text(text = stringResource(R.string.field_priority), style = T.Label)
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { if (enabled) onExpandedChange(it) },
        modifier = Modifier.padding(bottom = 16.dp)
    ) {
        OutlinedTextField(
            value = priorityLabel(priority),
            onValueChange = {},
            readOnly = true,
            enabled = enabled,
            label = { Text(text = stringResource(R.string.field_priority)) },
            trailingIcon = {
                ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
            },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(MenuAnchorType.PrimaryNotEditable, enabled)
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { onExpandedChange(false) }
        ) {
            IssuePriority.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(text = priorityLabel(option)) },
                    onClick = {
                        onSelect(option)
                        onExpandedChange(false)
                    }
                )
            }
        }
    }
}

/**
 * Dropdown selector for issue status.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StatusSelector(
    status: IssueStatus,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    enabled: Boolean,
    onSelect: (IssueStatus) -> Unit
) {
    Text(text = stringResource(R.string.field_status), style = T.Label)
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { if (enabled) onExpandedChange(it) },
        modifier = Modifier.padding(bottom = 16.dp)
    ) {
        OutlinedTextField(
            value = statusLabel(status),
            onValueChange = {},
            readOnly = true,
            enabled = enabled,
            label = { Text(text = stringResource(R.string.field_status)) },
            trailingIcon = {
                ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
            },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(MenuAnchorType.PrimaryNotEditable, enabled)
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { onExpandedChange(false) }
        ) {
            IssueStatus.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(text = statusLabel(option)) },
                    onClick = {
                        onSelect(option)
                        onExpandedChange(false)
                    }
                )
            }
        }
    }
}

@Composable
private fun priorityLabel(priority: IssuePriority): String = when (priority) {
    IssuePriority.LOW -> stringResource(R.string.priority_low)
    IssuePriority.MEDIUM -> stringResource(R.string.priority_medium)
    IssuePriority.HIGH -> stringResource(R.string.priority_high)
    IssuePriority.CRITICAL -> stringResource(R.string.priority_critical)
}

@Composable
private fun statusLabel(status: IssueStatus): String = when (status) {
    IssueStatus.OPEN -> stringResource(R.string.status_open)
    IssueStatus.IN_PROGRESS -> stringResource(R.string.status_in_progress)
    IssueStatus.RESOLVED -> stringResource(R.string.status_resolved)
    IssueStatus.CLOSED -> stringResource(R.string.status_closed)
}
