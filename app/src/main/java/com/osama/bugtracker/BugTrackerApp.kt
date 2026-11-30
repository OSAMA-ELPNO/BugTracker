/**
 * Bug Tracker App - Assignment Activity Unit 3
 *
 * File: BugTrackerApp.kt
 * Purpose: The Application class that lazily wires Room, Retrofit, the repository, WorkManager, and the ViewModel factory.
 * Author: Osama Anwar Mohsen
 */

package com.osama.bugtracker

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.CreationExtras
import com.osama.bugtracker.data.repository.IssueRepository
import com.osama.bugtracker.sync.NetworkMonitor
import com.osama.bugtracker.sync.SyncScheduler
import com.osama.bugtracker.ui.editor.IssueEditorViewModel
import com.osama.bugtracker.ui.detail.IssueDetailViewModel
import com.osama.bugtracker.ui.list.IssueListViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Application-level dependency wiring for Bug Tracker.
 *
 * Lazily creates the Room database, Retrofit API, repository, WorkManager requests and connectivity
 * monitor. Exposes an application-level [CoroutineScope] and a simple [ViewModelProvider.Factory].
 */
class BugTrackerApp : Application() {

    /** Application-level coroutine scope for background work. */
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** WorkManager request manager. */
    val syncScheduler: SyncScheduler by lazy { SyncScheduler(this) }

    /** Real connectivity state for the UI. */
    val networkMonitor: NetworkMonitor by lazy { NetworkMonitor(this) }

    /** Lazily created issue repository, single source of truth for issue data. */
    val repository: IssueRepository by lazy {
        IssueRepository.getInstance(this) { syncScheduler.requestSync() }
    }

    /** Simple ViewModel factory that supplies the repository to each ViewModel. */
    val viewModelFactory: ViewModelProvider.Factory by lazy {
        IssueViewModelFactory(repository, syncScheduler, networkMonitor)
    }

    override fun onCreate() {
        super.onCreate()
        syncScheduler.schedulePeriodicSync()
        // One initial deferred sync. The worker queries Room first and performs no remote request
        // when there is nothing pending and no forced pull was requested.
        syncScheduler.requestSync(forcePull = false)
    }

    /**
     * Simple ViewModel factory for this assignment.
     */
    private class IssueViewModelFactory(
        private val repository: IssueRepository,
        private val scheduler: SyncScheduler,
        private val monitor: NetworkMonitor
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(
            modelClass: Class<T>,
            extras: CreationExtras
        ): T {
            val handle = extras.createSavedStateHandle()
            return when {
                modelClass.isAssignableFrom(IssueListViewModel::class.java) ->
                    IssueListViewModel(handle, repository, scheduler, monitor) as T
                modelClass.isAssignableFrom(IssueDetailViewModel::class.java) ->
                    IssueDetailViewModel(repository) as T
                modelClass.isAssignableFrom(IssueEditorViewModel::class.java) ->
                    IssueEditorViewModel(handle, repository) as T
                else -> throw IllegalArgumentException("Unknown ViewModel class: $modelClass")
            }
        }
    }
}
