/**
 * Bug Tracker App - Assignment Activity Unit 3
 *
 * File: SyncScheduler.kt
 * Purpose: Creates and manages WorkManager requests for one-time and periodic issue synchronization.
 * Author: Osama Anwar Mohsen
 */

package com.osama.bugtracker.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.osama.bugtracker.BugTrackerApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

/**
 * Central WorkManager request management for issue synchronization.
 */
class SyncScheduler(context: Context) {

    private val appContext = context.applicationContext
    private val workManager = WorkManager.getInstance(appContext)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Enqueues a normal synchronization request.
     *
     * APPEND_OR_REPLACE keeps a newly arriving request in the chain while an earlier worker is
     * running, so local writes are not silently dropped.
     */
    fun requestSync(forcePull: Boolean = false) {
        workManager.enqueueUniqueWork(
            WORK_NAME,
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            buildOneTimeRequest(forcePull)
        )
    }

    /**
     * Resets failed issues and enqueues an explicit manual retry.
     *
     * REPLACE is appropriate here because the user explicitly asked for a fresh attempt.
     */
    fun retryNow() {
        scope.launch {
            (appContext as BugTrackerApp).repository.retryFailed()
            workManager.enqueueUniqueWork(
                WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                buildOneTimeRequest(forcePull = true)
            )
        }
    }

    /**
     * Schedules the twelve-hour periodic synchronization without creating duplicates.
     */
    fun schedulePeriodicSync() {
        val request = PeriodicWorkRequestBuilder<SyncWorker>(
            SyncWorker.PERIODIC_INTERVAL_MINUTES,
            TimeUnit.MINUTES
        )
            .setConstraints(networkConstraint())
            .setInputData(inputData(forcePull = true))
            .build()
        workManager.enqueueUniquePeriodicWork(
            PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    /** Observes the state of the unique one-time synchronization chain. */
    fun observeWork(): Flow<List<WorkInfo>> =
        workManager.getWorkInfosForUniqueWorkFlow(WORK_NAME)

    private fun buildOneTimeRequest(forcePull: Boolean) =
        OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(networkConstraint())
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                SyncWorker.BACKOFF_INITIAL_SECONDS,
                TimeUnit.SECONDS
            )
            .setInputData(inputData(forcePull))
            .build()

    private fun networkConstraint() = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    private fun inputData(forcePull: Boolean) =
        Data.Builder().putBoolean(KEY_FORCE_PULL, forcePull).build()

    companion object {
        /** Unique name of the one-time synchronization chain. */
        const val WORK_NAME = "issue-sync"

        /** Unique name of the periodic synchronization job. */
        const val PERIODIC_WORK_NAME = "issue-periodic-sync"

        /** Input-data key controlling whether a remote pull is performed. */
        const val KEY_FORCE_PULL = "forcePull"
    }
}
