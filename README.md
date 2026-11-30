# Bug Tracker

Author: Osama Anwar Mohsen

Assignment Activity Unit 3

A native Android application for creating, editing, and tracking software issues. The app is
offline-first: all issue data is stored locally with Room and synchronized with a real remote
backend using Retrofit when connectivity is available.

## Features

- Offline-first issue management using Room.
- Real remote CRUD using Retrofit and the public educational API at `https://api.restful-api.dev/`.
- Repository pattern as the single source of truth.
- Sync metadata with stable client-generated UUIDs and best-effort duplicate recovery for uncertain POST outcomes.
- Jetpack Compose UI with Material 3, light and dark color schemes, and a deep teal / warm amber visual identity.
- Issue list with search, status filtering, pull-to-refresh, and an empty state.
- Issue detail with edit, delete confirmation, and status changes.
- Reusable issue editor for create and edit with inline validation.
- About dialog showing the actual application version and author information.

## Technology stack

- Kotlin, Jetpack Compose, Material 3, Navigation Compose.
- Room with KSP, Retrofit with kotlinx.serialization, OkHttp, Kotlin Coroutines and Flow.
- ViewModel with StateFlow, `collectAsStateWithLifecycle()`, and a simple `ViewModelProvider.Factory`.
- Gradle version catalog, minSdk 26, targetSdk 36, Java 17 compatibility.

## Backend and public API limitations

The remote backend is the public `https://api.restful-api.dev/` object store. A workspace key
(`bugtracker-unit3-osama-anwar-mohsen`) is used only as an application-level filtering identifier.
It is NOT authentication, authorization, or protection from other API users. Workspace records
are not private.

Observed behavior: `POST /objects` returns a server-generated string `id`; `GET /objects/{id}`,
`PUT /objects/{id}`, and `DELETE /objects/{id}` work as expected. The shared `data` object may be
null or have arbitrary fields, so all remote parsing is defensive and objects outside the
workspace are ignored.

The public API documents 50 daily requests for its public endpoints. The app avoids unnecessary
polling and only performs a remote lookup when recovering an uncertain POST outcome, rather than
before every create.

The shared `GET /objects` list may not represent the entire remote workspace and may contain other
users' objects. Because reliable complete-workspace lookup is not guaranteed:

- Duplicate recovery is best-effort only and is not absolute server-side uniqueness.
- Missing records in one list response are never treated as confirmed remote deletions.
- Uncertain POSTs are kept pending until existence can be determined safely; no blind repeated POST is issued.
- The public API has no backend-enforced unique constraint or idempotency key for the workspace field.

## Building

Open the project in Android Studio, or from a terminal with a configured Android SDK:

```text
./gradlew assembleDebug
```

The debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.

## Git workflow

Development used feature branches (`feature/room-database`, `feature/retrofit-remote`,
`feature/issue-repository`, `feature/issue-ui`) merged into `main` with merge commits. The stable
release is tagged `v1.0`.
