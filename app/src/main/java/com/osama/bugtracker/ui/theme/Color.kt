/**
 * Bug Tracker App - Assignment Activity Unit 3
 *
 * File: Color.kt
 * Purpose: Defines the hand-crafted light and dark color palettes for the Bug Tracker visual identity.
 * Author: Osama Anwar Mohsen
 */

package com.osama.bugtracker.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Deep teal primary, warm amber accent, and soft slate neutral tones used across light and dark themes.
 */
object BugTrackerColors {

    // ------------------------------------------------------------------
    // Brand colors
    // ------------------------------------------------------------------
    val PrimaryDeepTeal = Color(0xFF00695C)
    val AccentWarmAmber = Color(0xFFFFB300)
    val NeutralSoftSlate = Color(0xFF475569)

    // ------------------------------------------------------------------
    // Priority colors
    // ------------------------------------------------------------------
    val PriorityLow = Color(0xFF16A34A)     // Green
    val PriorityMedium = Color(0xFF2563EB)  // Blue
    val PriorityHigh = Color(0xFFF59E0B)    // Orange
    val PriorityCritical = Color(0xFFDC2626) // Red

    // ------------------------------------------------------------------
    // Status colors
    // ------------------------------------------------------------------
    val StatusOpen = Color(0xFF16A34A)      // Green
    val StatusInProgress = Color(0xFF2563EB) // Blue
    val StatusResolved = Color(0xFF7C3AED)   // Purple
    val StatusClosed = Color(0xFF6B7280)     // Slate

    // ------------------------------------------------------------------
    // Sync colors
    // ------------------------------------------------------------------
    val SyncSynced = Color(0xFF16A34A)
    val SyncPending = Color(0xFFF59E0B)
    val SyncFailed = Color(0xFFDC2626)
}
