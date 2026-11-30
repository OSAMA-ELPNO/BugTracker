/**
 * Bug Tracker App - Assignment Activity Unit 3
 *
 * File: MainActivity.kt
 * Purpose: The single activity that enables edge-to-edge rendering and hosts the Compose navigation graph.
 * Author: Osama Anwar Mohsen
 */

package com.osama.bugtracker

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import com.osama.bugtracker.ui.theme.BugTrackerTheme
import com.osama.bugtracker.ui.navigation.AppNavigation

/**
 * The single activity of the application.
 *
 * Enables edge-to-edge content and hosts the Jetpack Compose navigation graph using the
 * application theme. No additional activities are required.
 */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Edge-to-edge: draw behind the system bars.
        WindowCompat.setDecorFitsSystemWindows(window, false)

        setContent {
            BugTrackerTheme {
                AppNavigation()
            }
        }
    }
}
