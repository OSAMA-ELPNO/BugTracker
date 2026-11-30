/**
 * Bug Tracker App - Assignment Activity Unit 3
 *
 * File: SyncStatusBar.kt
 * Purpose: Displays real connectivity, pending, failed, and active-sync state with safe user messages.
 * Author: Osama Anwar Mohsen
 */

package com.osama.bugtracker.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val background = when {
        !isOnline -> MaterialTheme.colorScheme.errorContainer
        failedCount > 0 -> MaterialTheme.colorScheme.errorContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val foreground = when {
        !isOnline || failedCount > 0 -> MaterialTheme.colorScheme.onErrorContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(color = background, modifier = modifier.fillMaxWidth()) {
        Column {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = when {
                        !isOnline -> stringResource(R.string.status_offline)
                        failedCount > 0 -> pluralStringResource(
                            R.plurals.status_failed_count, failedCount, failedCount
                        )
                        pendingCount > 0 -> pluralStringResource(
                            R.plurals.status_pending_count, pendingCount, pendingCount
                        )
                        else -> stringResource(R.string.status_all_synced)
                    },
                    style = T.BodySmall,
                    color = if (!isOnline) C.SyncFailed else foreground,
                    modifier = Modifier
                        .weight(1f)
                        .clickable(enabled = failedCount > 0 && isOnline, onClick = onRetry)
                )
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
