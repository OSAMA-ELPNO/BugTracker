/**
 * Bug Tracker App - Assignment Activity Unit 3
 *
 * File: BugTrackerApp.kt
 * Purpose: The Application class that lazily wires Room, Retrofit, the repository, a coroutine scope, and the ViewModel factory.
 * Author: Osama Anwar Mohsen
 */

package com.osama.bugtracker

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.osama.bugtracker.data.repository.IssueRepository
import com.osama.bugtracker.ui.editor.IssueEditorViewModel
import com.osama.bugtracker.ui.detail.IssueDetailViewModel
import com.osama.bugtracker.ui.list.IssueListViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Application-level dependency wiring for Bug Tracker.
 *
 * Lazily creates the Room database, Retrofit API, and IssueRepository. Exposes an
 * application-level [CoroutineScope] backed by a [SupervisorJob] and [Dispatchers.IO] for
 * fire-and-forget synchronization triggers. Provides a simple [ViewModelProvider.Factory].
 */
class BugTrackerApp : Application() {

    /** Application-level coroutine scope for background synchronization. */
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Lazily created issue repository, single source of truth for issue data. */
    private val repository by lazy { IssueRepository.getInstance(this, applicationScope) }

    /** Simple ViewModel factory that supplies the repository to each ViewModel. */
    val viewModelFactory: ViewModelProvider.Factory by lazy {
        IssueViewModelFactory(repository)
    }

    /**
     * Simple ViewModel factory for this assignment.
     *
     * Prompt 2 will extend this factory to support SavedStateHandle using CreationExtras.
     */
    private class IssueViewModelFactory(private val repository: IssueRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return when {
                modelClass.isAssignableFrom(IssueListViewModel::class.java) ->
                    IssueListViewModel(repository) as T
                modelClass.isAssignableFrom(IssueDetailViewModel::class.java) ->
                    IssueDetailViewModel(repository) as T
                modelClass.isAssignableFrom(IssueEditorViewModel::class.java) ->
                    IssueEditorViewModel(repository) as T
                else -> throw IllegalArgumentException("Unknown ViewModel class: $modelClass")
            }
        }
    }
}
