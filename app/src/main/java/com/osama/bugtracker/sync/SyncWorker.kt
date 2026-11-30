/**
 * Bug Tracker App - Assignment Activity Unit 3
 *
 * File: SyncWorker.kt
 * Purpose: Performs real background synchronization of pending issues through the repository.
 * Author: Osama Anwar Mohsen
 */

package com.osama.bugtracker.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.osama.bugtracker.BugTrackerApp
import com.osama.bugtracker.data.repository.IssueRepository

/**
 * WorkManager worker that runs one synchronization pass.
 *
 * Only issues below the per-issue attempt limit are processed. The repository result determines
 * whether another run is useful; WorkManager handles process death and network constraints.
 */
class SyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as BugTrackerApp
        val repository = app.repository
        val forcePull = inputData.getBoolean(SyncScheduler.KEY_FORCE_PULL, false)

        val report = repository.syncOnce(forcePull = forcePull)

        // Re-query Room so writes arriving during the run are not silently lost. Only retry when a
        // retryable issue genuinely remains; exhausted issues stay in Room for manual retry.
        val issueRetry = report.retryableRemaining || repository.hasEligiblePending()
        val pullRetry = report.pullRetryable && runAttemptCount < MAX_PULL_ATTEMPTS
        return if (issueRetry || pullRetry) Result.retry() else Result.success()
    }

    companion object {
        /** Maximum automatic attempts for a single issue. */
        const val MAX_ATTEMPTS_PER_ISSUE: Int = IssueRepository.MAX_ATTEMPTS_PER_ISSUE

        /** Bounded retry limit for a failed remote pull. */
        const val MAX_PULL_ATTEMPTS = 5

        /** Initial delay for exponential backoff. */
        const val BACKOFF_INITIAL_SECONDS: Long = 15

        /** Periodic synchronization interval in minutes (12 hours). */
        const val PERIODIC_INTERVAL_MINUTES: Long = 720
    }
}
