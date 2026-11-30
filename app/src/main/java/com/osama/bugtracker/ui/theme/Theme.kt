/**
 * Bug Tracker App - Assignment Activity Unit 3
 *
 * File: Theme.kt
 * Purpose: Defines the BugTracker Compose theme with hand-defined light and dark color schemes and dynamic color disabled.
 * Author: Osama Anwar Mohsen
 */

package com.osama.bugtracker.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.osama.bugtracker.ui.theme.BugTrackerColors as C
import com.osama.bugtracker.ui.theme.BugTrackerType as T

private val DarkColorScheme = darkColorScheme(
    primary = C.PrimaryDeepTeal,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF004D40),
    onPrimaryContainer = Color(0xFFCCEDE8),
    secondary = C.AccentWarmAmber,
    onSecondary = Color(0xFF000000),
    secondaryContainer = Color(0xFF3A2E00),
    background = Color(0xFF0B1120),
    onBackground = Color(0xFFE8EAF2),
    surface = Color(0xFF131A2B),
    onSurface = Color(0xFFE8EAF2),
    surfaceVariant = Color(0xFF1E293B),
    onSurfaceVariant = Color(0xFFCBD5E1),
    outline = Color(0xFF334055),
    inverseSurface = Color(0xFFE8EAF2),
    inverseOnSurface = Color(0xFF131A2B),
    inversePrimary = Color(0xFF6EE7B7)
)

private val LightColorScheme = lightColorScheme(
    primary = C.PrimaryDeepTeal,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCCEDE8),
    onPrimaryContainer = Color(0xFF003C34),
    secondary = C.AccentWarmAmber,
    onSecondary = Color(0xFF000000),
    secondaryContainer = Color(0xFFFFE39C),
    background = Color(0xFFF5F7FA),
    onBackground = Color(0xFF1F2937),
    surface = Color.White,
    onSurface = Color(0xFF1F2937),
    surfaceVariant = Color(0xFFE7ECEF),
    onSurfaceVariant = Color(0xFF475569),
    outline = Color(0xFFC9D2D9),
    inverseSurface = Color(0xFF1F2937),
    inverseOnSurface = Color.White,
    inversePrimary = Color(0xFF00695C)
)

/**
 * The Bug Tracker Compose theme.
 *
 * Provides hand-defined light and dark color schemes with dynamic color disabled. Use this at the
 * root of the Compose hierarchy.
 */
@Composable
fun BugTrackerTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = MaterialTheme.typography,
        content = content
    )
}
