# Bug Tracker

Author: Osama Anwar Mohsen

Assignment Activity Unit 3

## Overview

Bug Tracker is a native Android application for creating, editing, and tracking software issues.
It is offline-first: Room is the single source of truth, and a real Retrofit backend handles remote
CRUD. WorkManager performs reliable background synchronization, and Jetpack Compose provides a
polished Material 3 interface with a deep teal, warm amber, and slate identity.

## Maintenance releases

Version 1.2.1 fixed remote pull merging, uncertain remote-creation markers, idempotent local
creation, edited status persistence, pending-delete counts, draft restoration, startup sync, and
AGP/API 36 compatibility.

Version 1.2.2 completes bidirectional CRUD by reconciling confirmed remote deletions into Room,
compares recovered remote content before marking issues synced, bounds uncertain-create attempts,
serializes synchronization runs with a Mutex, reports pull failures accurately, rethrows coroutine
cancellation, and refines the editor with dropdown selection and clearer action hierarchy.

Version 1.2.3 fixes a data-integrity bug: network results are now merged into the current Room
record inside transactional DAO operations instead of writing pre-request snapshots. Edits made
while a POST, PUT, recovery, or pull is in flight are preserved, and a delayed response can no
longer mark newer local content as synchronized or reverse a pending deletion.

## Technology stack

- Kotlin, Jetpack Compose, Material 3, Navigation Compose.
- Room with KSP, Retrofit with kotlinx.serialization, OkHttp, kotlinx.serialization JSON.
- Kotlin Coroutines, Flow, ViewModel, StateFlow, `collectAsStateWithLifecycle()`.
- WorkManager with `CoroutineWorker`, constraints, and exponential backoff.
- ConnectivityManager callback for real network state.
- SavedStateHandle with `CreationExtras` for lifecycle-safe form state.
- Gradle version catalog, AGP 8.13.2 with Gradle 8.14, minSdk 26, targetSdk 36, Java 17.

## Features mapped to the assignment questions

### Question 1 - Local and remote data operations

- Room entity `issues` with a unique `clientIssueId` index and full sync metadata.
- Reactive DAO queries for visible issues and single issues.
- Offline-first CRUD: every change is written to Room before any remote request.
- Retrofit service for `POST`, `GET`, `PUT`, and `DELETE` on the public object API.
- Defensive JSON parsing: null, missing, and malformed `data` fields are handled safely;
  objects outside the workspace are ignored.

### Question 2 - In-progress submissions and failed synchronization

- SavedStateHandle stores editor form values, editor mode, issue id, and a stable draft UUID.
- WorkManager defers work until a network is connected, survives process death, and retries
  transient failures with exponential backoff.
- Per-issue attempt limit with manual retry for permanently failed records.
- Real connectivity monitoring and a sync status bar with actual pending and failed counts.

### Question 3 - Git version control

- Feature branches, descriptive Conventional Commits, merge commits with `--no-ff`, a real hotfix
  branch, three release tags, and GitHub publishing.

## Package structure

```text
com.osama.bugtracker/
├── BugTrackerApp.kt
├── MainActivity.kt
├── data/
│   ├── local/       IssueEntity, IssueDao, AppDatabase
│   ├── remote/      ApiConfig, IssueDto, IssueApi, RetrofitProvider
│   └── repository/  IssueRepository
├── sync/            SyncWorker, SyncScheduler, NetworkMonitor
└── ui/
    ├── theme/       Color, Type, Theme
    ├── components/  PriorityChip, StatusChip, SyncBadge, EmptyState,
    │                AboutDialog, SyncStatusBar
    ├── navigation/  AppNavigation
    ├── list/        IssueListScreen, IssueListViewModel
    ├── detail/      IssueDetailScreen, IssueDetailViewModel
    └── editor/      IssueEditorScreen, IssueEditorViewModel
```

## Architecture

```text
UI
 |
ViewModel
 |
IssueRepository
 /             \
Room           Retrofit
                 |
             Remote API

WorkManager handles background synchronization.
```

## Offline-first behavior

All issue operations are persisted locally before network access. A new issue receives a stable
`clientIssueId` once and keeps it for its entire lifetime. Pending changes remain visible with a
sync badge, and local pending edits are never overwritten by remote pull data.

## Synchronization workflow

1. A local write persists to Room and requests WorkManager synchronization.
2. `SyncWorker` runs only with a connected network and processes eligible pending issues.
3. Creates, updates, and deletes are pushed independently; one failure does not block others.
4. A remote pull may be requested for refresh. It inserts unknown workspace objects, updates synced
   issues when the remote timestamp is newer, and removes locally synced issues whose remoteId is
   absent from the complete verified collection. Pending local records are never overwritten or
   removed by pull reconciliation.
5. Sync runs are serialized per process; Room is re-queried after acquiring the lock. Cancellation
   is rethrown so WorkManager can cooperate. Pull failures are reported and retried at most five
   times, independently of per-issue attempts.
6. Results are written back to Room; UI flows reflect the real state.

## Duplicate recovery limitations

Before the first POST the `remoteCreateMayHaveSucceeded` marker is persisted. If the outcome is
uncertain, the app searches the workspace by `clientIssueId` before retrying. If the lookup cannot
be completed, no blind POST is issued. The public API is shared and does not enforce a unique
`clientIssueId`, so absolute server-side uniqueness is not guaranteed. A missing record in one list
response is never treated as a confirmed remote deletion. Remote deletion reconciliation runs only
after a successful, complete JSON array response, and recovered objects are compared with local
content before an issue is marked synced.

## Automatic retry rules

- Transient errors (IOException, timeouts, HTTP 408, 429, 5xx) keep the issue pending, increment
  `syncAttempts`, and return `Result.retry()` with exponential backoff from 15 seconds.
- Other HTTP 4xx errors are permanent: the issue stays pending, attempts are set to the maximum,
  and no automatic retry is attempted.
- HTTP 404 or 410 on DELETE is treated as a completed remote deletion and the local record is
  removed. On PUT, a lookup recovers or recreates the record.
- Each issue has at most five automatic attempts, applied independently to creates, updates, and
  deletions. Exhausted issues (including failed deletions) stay in Room and stop automatic retry.
- A complete lookup is required before recreating a remote record; an incomplete lookup keeps the
  issue pending and does not blindly issue another POST.

## Manual retry behavior

## Testing actually performed

Verification was limited to successful `assembleDebug` and `lintDebug` runs, static code review,
and inspection of the public API endpoint. No emulator or physical device was attached through
`adb`, so no runtime CRUD, synchronization, rotation, or lifecycle test was executed. The offline
create/restart/sync flow, remote deletion reconciliation, uncertain POST recovery, and manual retry
remain for manual device testing.

## Manual retry behavior

The Retry action resets `syncAttempts` and error metadata for failed issues only, then enqueues a
one-time WorkManager request with `ExistingWorkPolicy.REPLACE`. Issue data, `clientIssueId`, and
`remoteId` are preserved.

## Lifecycle state preservation

Editor form values and list query/filter live in SavedStateHandle. A draft UUID is generated once
and reused across recreation and repeated save attempts. The list preserves scroll position. These
mechanisms cover rotation, activity recreation, and supported system-initiated recreation; they do
not promise restoration after force stop, clear data, or uninstall.

## Error handling

Failures are classified into transient, permanent, uncertain, and incomplete-lookup categories and
mapped to short friendly messages. Stack traces, raw JSON, and internal server details are never
displayed.

## Backend limitation and public-data warning

Backend: `https://api.restful-api.dev/`. The workspace key
`bugtracker-unit3-osama-anwar-mohsen` is only an application-level filter. It is NOT authentication
or authorization, and workspace records are NOT private. The public API allows 50 daily requests,
so polling is avoided and periodic sync runs every 12 hours.

## Git workflow

Branches: `main`, `feature/room-database`, `feature/retrofit-remote`,
`feature/issue-repository`, `feature/issue-ui`, `hotfix/remote-404-stuck-sync`,
`feature/sync-retry`, `feature/lifecycle-state`, `feature/ui-polish-and-errors`,
`release/v1.2`, `fix/final-v1.2.1-correctness`, `fix/rubric-level5-final-review`.

Release tags: `v1.0`, `v1.1`, `v1.2`, `v1.2.1`, `v1.2.2`, `v1.2.3`.

## Build and run

Open in Android Studio, or run:

```text
./gradlew assembleDebug
./gradlew lintDebug
```

The APK is at `app/build/outputs/apk/debug/app-debug.apk`.

## Essential Git commands

```text
git status
git log --oneline --graph --all --decorate
git branch -a
git tag -n
git remote -v
git push -u origin main
git push origin --all
git push origin --tags
```
