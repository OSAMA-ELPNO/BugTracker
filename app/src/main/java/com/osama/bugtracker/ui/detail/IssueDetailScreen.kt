/**
 * Bug Tracker App - Assignment Activity Unit 3
 *
 * File: IssueDetailScreen.kt
 * Purpose: Displays full issue details with edit, delete, and change-status actions.
 * Author: Osama Anwar Mohsen
 */

package com.osama.bugtracker.ui.detail

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.osama.bugtracker.data.local.IssueStatus
import com.osama.bugtracker.data.local.SyncState
import com.osama.bugtracker.ui.components.PriorityChip
import com.osama.bugtracker.ui.components.SyncBadge
import com.osama.bugtracker.ui.theme.BugTrackerColors as C
import com.osama.bugtracker.ui.theme.BugTrackerType as T
import com.osama.bugtracker.R

private const val DateFormat = "dd MMM yyyy, HH:mm"

/**
 * The issue detail screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IssueDetailScreen(
    navController: androidx.navigation.NavHostController,
    factory: ViewModelProvider.Factory,
    issueId: Long
) {
    val viewModel: IssueDetailViewModel = viewModel(factory = factory)
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var deleteDialogOpen by remember { mutableStateOf(false) }
    var statusDialogOpen by remember { mutableStateOf(false) }

    LaunchedEffect(issueId) {
        viewModel.attach(issueId)
    }

    LaunchedEffect(uiState.issueMissing) {
        if (uiState.issueMissing) {
            navController.popBackStack()
        }
    }

    val issue = uiState.issue

    if (issue == null) {
        Column(
            modifier = Modifier.fillMaxSize().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center
        ) {
            Text(text = stringResource(R.string.detail_title), style = T.TitleMedium)
        }
        return
    }

    val dateFormat = java.text.SimpleDateFormat(DateFormat, java.util.Locale.ENGLISH)

    Scaffold { paddingValues ->
        Column(modifier = Modifier.fillMaxSize().padding(paddingValues)) {
            TopAppBar(
                title = { Text(text = issue.title, style = T.TitleMedium) },
                colors = androidx.compose.material3.TopAppBarDefaults.mediumTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                actions = {
                    IconButton(onClick = { navController.navigate("editor/${issue.id}") }) {
                        Icon(imageVector = Icons.Filled.Edit, contentDescription = stringResource(R.string.action_edit))
                    }
                    IconButton(onClick = { deleteDialogOpen = true }) {
                        Icon(imageVector = Icons.Filled.Delete, contentDescription = stringResource(R.string.action_delete))
                    }
                }
            )

            DetailRow(label = stringResource(R.string.detail_title)) {
                Text(text = issue.title, style = T.TitleLarge)
            }
            DetailRow(label = stringResource(R.string.detail_description)) {
                Text(text = issue.description, style = T.BodyLarge)
            }
            DetailRow(label = stringResource(R.string.detail_priority)) {
                com.osama.bugtracker.ui.components.PriorityChip(priority = issue.priority)
            }
            DetailRow(label = stringResource(R.string.detail_status)) {
                Button(onClick = { statusDialogOpen = true }) {
                    Text(text = when (issue.status) {
                        IssueStatus.OPEN -> stringResource(R.string.status_open)
                        IssueStatus.IN_PROGRESS -> stringResource(R.string.status_in_progress)
                        IssueStatus.RESOLVED -> stringResource(R.string.status_resolved)
                        IssueStatus.CLOSED -> stringResource(R.string.status_closed)
                    })
                }
            }
            DetailRow(label = stringResource(R.string.detail_created)) {
                Text(text = dateFormat.format(java.util.Date(issue.createdAt)), style = T.BodyMedium)
            }
            DetailRow(label = stringResource(R.string.detail_updated)) {
                Text(text = dateFormat.format(java.util.Date(issue.updatedAt)), style = T.BodyMedium)
            }
            DetailRow(label = stringResource(R.string.detail_sync_status)) {
                SyncBadge(
                    syncState = issue.syncState,
                    hasError = issue.lastSyncError != null && issue.syncState != SyncState.SYNCED
                )
            }
            if (issue.lastSyncError != null) {
                DetailRow(label = stringResource(R.string.detail_last_error)) {
                    Text(
                        text = stringResource(R.string.detail_sync_error_friendly),
                        style = T.BodySmall,
                        color = C.SyncFailed
                    )
                }
            }

            TextButton(onClick = { deleteDialogOpen = true }, modifier = Modifier.padding(start = 16.dp, top = 24.dp)) {
                Text(text = stringResource(R.string.action_delete))
            }

            uiState.syncMessage?.let { message ->
                Text(
                    text = message,
                    modifier = Modifier.padding(start = 16.dp, top = 8.dp),
                    style = T.BodySmall,
                    color = if (message.startsWith("Synchronization failed")) C.SyncFailed else C.SyncSynced
                )
            }
        }
    }

    if (deleteDialogOpen) {
        AlertDialog(
            onDismissRequest = { deleteDialogOpen = false },
            title = { Text(text = stringResource(R.string.confirm_delete_title)) },
            text = { Text(text = stringResource(R.string.confirm_delete_message)) },
            confirmButton = {
                Button(onClick = { deleteDialogOpen = false; viewModel.deleteIssue() }) {
                    Text(text = stringResource(R.string.confirm_delete_button))
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteDialogOpen = false }) {
                    Text(text = stringResource(R.string.confirm_cancel_button))
                }
            }
        )
    }

    if (statusDialogOpen) {
        AlertDialog(
            onDismissRequest = { statusDialogOpen = false },
            title = { Text(text = stringResource(R.string.action_change_status)) },
            text = {
                Column {
                    listOf(
                        IssueStatus.OPEN to R.string.status_open,
                        IssueStatus.IN_PROGRESS to R.string.status_in_progress,
                        IssueStatus.RESOLVED to R.string.status_resolved,
                        IssueStatus.CLOSED to R.string.status_closed
                    ).forEach { (status, resId) ->
                        TextButton(onClick = {
                            statusDialogOpen = false
                            viewModel.changeStatus(status)
                        }) {
                            Text(text = stringResource(resId))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { statusDialogOpen = false }) {
                    Text(text = stringResource(R.string.button_cancel))
                }
            }
        )
    }
}

/**
 * A labeled row in the detail screen.
 */
@Composable
private fun DetailRow(label: String, content: @Composable () -> Unit) {
    Row(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, style = T.Label, modifier = Modifier.width(100.dp))
        content()
    }
}
