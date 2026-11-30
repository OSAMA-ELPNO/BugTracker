/**
 * Bug Tracker App - Assignment Activity Unit 3
 *
 * File: IssueEditorScreen.kt
 * Purpose: A reusable issue editor screen for creating and editing issues with inline validation.
 * Author: Osama Anwar Mohsen
 */

package com.osama.bugtracker.ui.editor

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.osama.bugtracker.data.local.IssuePriority
import com.osama.bugtracker.data.local.IssueStatus
import com.osama.bugtracker.ui.theme.BugTrackerColors as C
import com.osama.bugtracker.ui.theme.BugTrackerType as T
import com.osama.bugtracker.R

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

    LaunchedEffect(issueId) {
        viewModel.attach(issueId)
    }

    val title = if (viewModel.isEditMode) {
        stringResource(R.string.editor_title_edit)
    } else {
        stringResource(R.string.editor_title_create)
    }

    Scaffold { paddingValues ->
        Column(modifier = Modifier.fillMaxSize().padding(paddingValues)) {
            TopAppBar(
                title = { Text(text = title, style = T.TitleMedium) },
                colors = androidx.compose.material3.TopAppBarDefaults.mediumTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                actions = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Icon(imageVector = Icons.Filled.Close, contentDescription = stringResource(R.string.button_cancel))
                    }
                }
            )

            Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp)) {
                Text(text = stringResource(R.string.field_title), style = T.Label)
                OutlinedTextField(
                    value = uiState.title,
                    onValueChange = { viewModel.setTitle(it) },
                    label = { Text(text = stringResource(R.string.field_title_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)
                )
                uiState.titleError?.let { error ->
                    Text(text = error, style = T.BodySmall, color = C.SyncFailed, modifier = Modifier.padding(bottom = 8.dp))
                }

                Text(text = stringResource(R.string.field_description), style = T.Label, modifier = Modifier.padding(top = 8.dp))
                OutlinedTextField(
                    value = uiState.description,
                    onValueChange = { viewModel.setDescription(it) },
                    label = { Text(text = stringResource(R.string.field_description_hint)) },
                    modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)
                )

                Text(text = stringResource(R.string.field_priority), style = T.Label)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(text = priorityLabel(uiState.priority), style = T.BodyMedium, modifier = Modifier.weight(1f))
                    Button(onClick = {
                        val values = IssuePriority.entries
                        val next = (values.indexOf(uiState.priority) + 1) % values.size
                        viewModel.setPriority(values[next])
                    }) {
                        Text(text = stringResource(R.string.action_change_status))
                    }
                }

                if (viewModel.isEditMode) {
                    Text(text = stringResource(R.string.field_status), style = T.Label)
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(text = statusLabel(uiState.status), style = T.BodyMedium, modifier = Modifier.weight(1f))
                        Button(onClick = {
                            val values = IssueStatus.entries
                            val next = (values.indexOf(uiState.status) + 1) % values.size
                            viewModel.setStatus(values[next])
                        }) {
                            Text(text = stringResource(R.string.action_change_status))
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.End
                ) {
                    TextButton(onClick = { navController.popBackStack() }) {
                        Text(text = stringResource(R.string.button_cancel))
                    }
                    Button(
                        onClick = { viewModel.save(); navController.popBackStack() },
                        enabled = uiState.title.trim().isNotEmpty(),
                        colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                            containerColor = C.AccentWarmAmber
                        )
                    ) {
                        Text(text = stringResource(R.string.button_save))
                    }
                }
            }
        }
    }
}

/**
 * Returns a readable label for an [IssuePriority].
 */
@Composable
private fun priorityLabel(priority: IssuePriority): String = when (priority) {
    IssuePriority.LOW -> stringResource(R.string.priority_low)
    IssuePriority.MEDIUM -> stringResource(R.string.priority_medium)
    IssuePriority.HIGH -> stringResource(R.string.priority_high)
    IssuePriority.CRITICAL -> stringResource(R.string.priority_critical)
}

/**
 * Returns a readable label for an [IssueStatus].
 */
@Composable
private fun statusLabel(status: IssueStatus): String = when (status) {
    IssueStatus.OPEN -> stringResource(R.string.status_open)
    IssueStatus.IN_PROGRESS -> stringResource(R.string.status_in_progress)
    IssueStatus.RESOLVED -> stringResource(R.string.status_resolved)
    IssueStatus.CLOSED -> stringResource(R.string.status_closed)
}
