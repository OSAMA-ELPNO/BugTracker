/**
 * Bug Tracker App - Assignment Activity Unit 3
 *
 * File: SyncBadge.kt
 * Purpose: A badge that displays the synchronization state of an issue (synced, pending, or failed).
 * Author: Osama Anwar Mohsen
 */

package com.osama.bugtracker.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.osama.bugtracker.data.local.SyncState
import com.osama.bugtracker.ui.theme.BugTrackerColors as C
import com.osama.bugtracker.ui.theme.BugTrackerType as T
import com.osama.bugtracker.R

/**
 * Displays the [SyncState] of an issue as a small badge.
 */
@Composable
fun SyncBadge(
    syncState: SyncState,
    modifier: Modifier = Modifier,
    hasError: Boolean = false
) {
    val (color, label) = when {
        hasError && syncState != SyncState.SYNCED ->
            Pair(C.SyncFailed, stringResource(R.string.sync_status_failed))
        syncState == SyncState.SYNCED ->
            Pair(C.SyncSynced, stringResource(R.string.sync_status_synced))
        else -> Pair(C.SyncPending, stringResource(R.string.sync_status_pending))
    }

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = T.Label.copy(color = color, fontWeight = FontWeight.Bold),
            textAlign = TextAlign.Center,
            modifier = Modifier
                .padding(horizontal = 8.dp, vertical = 2.dp)
                .background(color.copy(alpha = 0.15f), shape = RoundedCornerShape(6.dp))
                .width(64.dp)
                .height(20.dp)
        )
    }
}
