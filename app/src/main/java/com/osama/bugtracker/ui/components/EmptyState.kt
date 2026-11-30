/**
 * Bug Tracker App - Assignment Activity Unit 3
 *
 * File: EmptyState.kt
 * Purpose: Displays a friendly empty state with an icon, message, and an action to create an issue.
 * Author: Osama Anwar Mohsen
 */

package com.osama.bugtracker.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.osama.bugtracker.ui.theme.BugTrackerColors as C
import com.osama.bugtracker.ui.theme.BugTrackerType as T
import com.osama.bugtracker.R

/**
 * Displays the empty state when there are no issues, with an action to create one.
 */
@Composable
fun EmptyState(onCreateIssue: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.List,
            contentDescription = null,
            tint = C.NeutralSoftSlate,
            modifier = Modifier.size(64.dp)
        )
        Text(
            text = stringResource(R.string.empty_state_title),
            style = T.TitleMedium,
            modifier = Modifier.padding(top = 16.dp, bottom = 8.dp)
        )
        Text(
            text = stringResource(R.string.empty_state_message),
            style = T.BodyMedium,
            textAlign = TextAlign.Center,
            color = C.NeutralSoftSlate,
            modifier = Modifier.padding(horizontal = 32.dp)
        )
        Button(onClick = onCreateIssue, modifier = Modifier.padding(top = 24.dp)) {
            Text(text = stringResource(R.string.empty_state_action))
        }
    }
}
