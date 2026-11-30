/**
 * Bug Tracker App - Assignment Activity Unit 3
 *
 * File: StatusChip.kt
 * Purpose: A chip that displays an issue status with a distinct, accessible color.
 * Author: Osama Anwar Mohsen
 */

package com.osama.bugtracker.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.osama.bugtracker.data.local.IssueStatus
import com.osama.bugtracker.ui.theme.BugTrackerColors as C
import com.osama.bugtracker.ui.theme.BugTrackerType as T

/**
 * Displays an [IssueStatus] as a small colored chip.
 */
@Composable
fun StatusChip(
    status: IssueStatus,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val (color, label) = when (status) {
        IssueStatus.OPEN -> Pair(C.StatusOpen, "Open")
        IssueStatus.IN_PROGRESS -> Pair(C.StatusInProgress, "In Progress")
        IssueStatus.RESOLVED -> Pair(C.StatusResolved, "Resolved")
        IssueStatus.CLOSED -> Pair(C.StatusClosed, "Closed")
    }

    Row(
        modifier = modifier.clickable(
            enabled = onClick != null,
            onClickLabel = label,
            onClick = onClick ?: {}
        ),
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
                .width(76.dp)
                .height(22.dp)
        )
    }
}
