/**
 * Bug Tracker App - Assignment Activity Unit 3
 *
 * File: IssueListScreen.kt
 * Purpose: The main issue list screen with search, filtering, pull-to-refresh, and saved scroll state.
 * Author: Osama Anwar Mohsen
 */

package com.osama.bugtracker.ui.list

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.osama.bugtracker.R
import com.osama.bugtracker.data.local.IssueEntity
import com.osama.bugtracker.data.local.IssueStatus
import com.osama.bugtracker.ui.components.EmptyState
import com.osama.bugtracker.ui.components.PriorityChip
import com.osama.bugtracker.ui.components.StatusChip
import com.osama.bugtracker.ui.components.SyncBadge
import com.osama.bugtracker.ui.components.SyncStatusBar
import com.osama.bugtracker.ui.theme.BugTrackerColors as C
import com.osama.bugtracker.ui.theme.BugTrackerType as T
import kotlinx.coroutines.launch

private const val DateFormat = "dd MMM yyyy, HH:mm"

/**
 * The main issue list screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IssueListScreen(
    navController: androidx.navigation.NavHostController,
    factory: ViewModelProvider.Factory,
    onAboutClick: () -> Unit
) {
    val viewModel: IssueListViewModel = viewModel(factory = factory)
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var isRefreshing by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val appContext = LocalContext.current
    val listState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is ListEvent.Message -> snackbarHostState.showSnackbar(appContext.getString(event.resId))
            }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { navController.navigate("editor") },
                containerColor = C.AccentWarmAmber
            ) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = stringResource(R.string.fab_new_issue)
                )
            }
        },
        floatingActionButtonPosition = androidx.compose.material3.FabPosition.End
    ) { paddingValues ->
        Column(modifier = Modifier.fillMaxSize().padding(paddingValues)) {
            TopAppBar(
                title = { Text(text = stringResource(R.string.app_name), style = T.TitleLarge) },
                colors = androidx.compose.material3.TopAppBarDefaults.mediumTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                actions = {
                    IconButton(onClick = onAboutClick) {
                        Icon(
                            imageVector = Icons.Filled.Info,
                            contentDescription = stringResource(R.string.about_action)
                        )
                    }
                }
            )

            SyncStatusBar(
                isOnline = uiState.isOnline,
                pendingCount = uiState.pendingCount,
                failedCount = uiState.failedCount,
                isSyncing = uiState.isSyncing,
                isSyncQueued = uiState.isSyncQueued,
                pullFailed = uiState.pullFailed,
                onRetry = { viewModel.retryFailed() }
            )

            OutlinedTextField(
                value = uiState.query,
                onValueChange = { viewModel.setQuery(it) },
                label = { Text(text = stringResource(R.string.search_hint)) },
                leadingIcon = { Icon(imageVector = Icons.Filled.Search, contentDescription = null) },
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp)
            )

            Row(
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = uiState.filter == null,
                    onClick = { viewModel.setFilter(null) },
                    label = { Text(text = stringResource(R.string.filter_all)) }
                )
                listOf(
                    IssueStatus.OPEN to R.string.filter_open,
                    IssueStatus.IN_PROGRESS to R.string.filter_in_progress,
                    IssueStatus.RESOLVED to R.string.filter_resolved,
                    IssueStatus.CLOSED to R.string.filter_closed
                ).forEach { (status, resId) ->
                    FilterChip(
                        selected = uiState.filter == status,
                        onClick = { viewModel.setFilter(status) },
                        label = { Text(text = stringResource(resId)) }
                    )
                }
            }

            PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = {
                    isRefreshing = true
                    scope.launch {
                        viewModel.sync()
                        isRefreshing = false
                    }
                },
                modifier = Modifier.fillMaxSize()
            ) {
                if (uiState.issues.isEmpty()) {
                    EmptyState(onCreateIssue = { navController.navigate("editor") })
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        state = listState
                    ) {
                        items(
                            items = uiState.issues,
                            key = { item -> item.id }
                        ) { issue ->
                            IssueListItem(
                                issue = issue,
                                onClick = { navController.navigate("detail/${issue.id}") },
                                onRetry = { viewModel.retryFailed() }
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * A single issue row in the list.
 */
@Composable
private fun IssueListItem(
    issue: IssueEntity,
    onClick: () -> Unit,
    onRetry: () -> Unit
) {
    val dateFormat = java.text.SimpleDateFormat(DateFormat, java.util.Locale.ENGLISH)
    val created = dateFormat.format(java.util.Date(issue.createdAt))

    androidx.compose.material3.Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clickable(onClick = onClick),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = issue.title,
                style = T.TitleMedium,
                modifier = Modifier.padding(bottom = 4.dp)
            )
            Text(
                text = issue.description,
                style = T.BodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(bottom = 12.dp)
            )
            Row(
                modifier = Modifier.padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PriorityChip(priority = issue.priority)
                StatusChip(status = issue.status)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = created,
                    style = T.BodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                SyncBadge(
                    syncState = issue.syncState,
                    hasError = issue.lastSyncError != null &&
                        issue.syncState != com.osama.bugtracker.data.local.SyncState.SYNCED
                )
            }
            if (issue.lastSyncError != null &&
                issue.syncState != com.osama.bugtracker.data.local.SyncState.SYNCED
            ) {
                androidx.compose.material3.TextButton(
                    onClick = onRetry,
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    Text(text = stringResource(R.string.retry_action), style = T.BodySmall)
                }
            }
        }
    }
}
