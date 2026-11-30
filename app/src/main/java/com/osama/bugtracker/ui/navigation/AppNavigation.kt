/**
 * Bug Tracker App - Assignment Activity Unit 3
 *
 * File: AppNavigation.kt
 * Purpose: Defines the Compose navigation graph hosting the issue list, detail, and editor screens.
 * Author: Osama Anwar Mohsen
 */

package com.osama.bugtracker.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.osama.bugtracker.BugTrackerApp
import com.osama.bugtracker.ui.components.AboutDialog
import com.osama.bugtracker.ui.editor.IssueEditorScreen
import com.osama.bugtracker.ui.detail.IssueDetailScreen
import com.osama.bugtracker.ui.list.IssueListScreen

/**
 * The navigation graph for Bug Tracker.
 *
 * Hosts the issue list (start destination), issue detail, and issue editor screens. The About
 * dialog is shown as an overlay when requested from the list screen.
 */
@Composable
fun AppNavigation() {
    val context = LocalContext.current
    val app = context.applicationContext as BugTrackerApp
    val factory: ViewModelProvider.Factory = app.viewModelFactory
    val navController = rememberNavController()
    var aboutOpen by remember { mutableStateOf(false) }

    NavHost(
        navController = navController,
        startDestination = "list"
    ) {
        composable("list") {
            IssueListScreen(
                navController = navController,
                factory = factory,
                onAboutClick = { aboutOpen = true }
            )
        }
        composable("detail/{issueId}") { backStackEntry ->
            val issueId = backStackEntry.arguments?.getString("issueId")?.toLongOrNull() ?: 0L
            IssueDetailScreen(
                navController = navController,
                factory = factory,
                issueId = issueId
            )
        }
        composable("editor") {
            IssueEditorScreen(navController = navController, factory = factory, issueId = null)
        }
        composable("editor/{issueId}") { backStackEntry ->
            val issueId = backStackEntry.arguments?.getString("issueId")?.toLongOrNull() ?: 0L
            IssueEditorScreen(navController = navController, factory = factory, issueId = issueId)
        }
    }

    if (aboutOpen) {
        AboutDialog(onDismiss = { aboutOpen = false })
    }
}
