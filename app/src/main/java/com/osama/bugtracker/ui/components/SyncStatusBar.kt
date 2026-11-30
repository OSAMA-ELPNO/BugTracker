/**
 * Bug Tracker App - Assignment Activity Unit 3
 *
 * File: SyncStatusBar.kt
 * Purpose: Displays real connectivity, pending, failed, pull, and work state with safe user messages.
 * Author: Osama Anwar Mohsen
 */

package com.osama.bugtracker.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.osama.bugtracker.R
import com.osama.bugtracker.data.repository.ErrorCategory
import com.osama.bugtracker.ui.theme.BugTrackerColors as C
import com.osama.bugtracker.ui.theme.BugTrackerType as T

/**
 * Maps an internal error category to a short, safe, user-facing message.
 *
 * Technical exception details and raw server responses are never displayed.
 */
@Composable
fun friendlyMessage(category: ErrorCategory): String = when (category) {
    ErrorCategory.TRANSIENT -> stringResource(R.string.error_transient)
    ErrorCategory.PERMANENT -> stringResource(R.string.error_permanent)
    ErrorCategory.UNCERTAIN -> stringResource(R.string.error_uncertain)
    ErrorCategory.LOOKUP_INCOMPLETE -> stringResource(R.string.error_lookup_incomplete)
}

/**
 * A compact status bar placed under the list top app bar.
 */
@Composable
fun SyncStatusBar(
    isOnline: Boolean,
    pendingCount: Int,
    failedCount: Int,
    isSyncing: Boolean,
    isSyncQueued: Boolean,
    pullFailed: Boolean,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val alert = !isOnline || failedCount > 0 || pullFailed
    val background = if (alert) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val foreground = if (alert) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(color = background, modifier = modifier.fillMaxWidth()) {
        Column {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = statusText(
                        isOnline, pendingCount, failedCount, pullFailed, isSyncing, isSyncQueued
                    ),
                    style = T.BodySmall,
                    color = if (!isOnline) C.SyncFailed else foreground,
                    modifier = Modifier.weight(1f)
                )
                if (failedCount > 0 && isOnline) {
                    Button(
                        onClick = onRetry,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error
                        ),
                        modifier = Modifier.padding(start = 8.dp)
                    ) {
                        Text(text = stringResource(R.string.retry_action), style = T.Label)
                    }
                }
            }
            if (isSyncing) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    color = C.PrimaryDeepTeal
                )
            }
        }
    }
}

/**
 * Derives a single accurate status text from real Room, network, and WorkManager state.
 */
@Composable
private fun statusText(
    isOnline: Boolean,
    pendingCount: Int,
    failedCount: Int,
    pullFailed: Boolean,
    isSyncing: Boolean,
    isSyncQueued: Boolean
): String = when {
    !isOnline -> stringResource(R.string.status_offline)
    failedCount > 0 -> pluralStringResource(
        R.plurals.status_failed_count, failedCount, failedCount
    )
    pullFailed -> stringResource(R.string.message_sync_failed)
    isSyncing -> stringResource(R.string.sync_started)
    isSyncQueued -> stringResource(R.string.status_queued)
    pendingCount > 0 -> pluralStringResource(
        R.plurals.status_pending_count, pendingCount, pendingCount
    )
    else -> stringResource(R.string.status_all_synced)
}
