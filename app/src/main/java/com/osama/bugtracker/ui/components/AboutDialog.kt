/**
 * Bug Tracker App - Assignment Activity Unit 3
 *
 * File: AboutDialog.kt
 * Purpose: Displays the About dialog with the app name, version, author, and assignment information.
 * Author: Osama Anwar Mohsen
 */

package com.osama.bugtracker.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.osama.bugtracker.BuildConfig
import com.osama.bugtracker.R

/**
 * Displays the About dialog with the app name, actual version, author, and assignment.
 */
@Composable
fun AboutDialog(
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.about_app_name)) },
        text = {
            Column(
                modifier = Modifier.padding(top = 8.dp),
                horizontalAlignment = Alignment.Start
            ) {
                Text(text = stringResource(R.string.about_version, BuildConfig.VERSION_NAME))
                Text(text = stringResource(R.string.about_author))
                Text(text = stringResource(R.string.about_assignment))
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.button_cancel))
            }
        }
    )
}
