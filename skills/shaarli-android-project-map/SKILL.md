---
name: shaarli-android-project-map
description: Reference map of the 26 Kotlin source files and responsibilities in the ShaarliAndroid project (package com.straangli.shaarli). Use when working on ShaarliAndroid code, build errors, dialogs, screens, API clients, or offline sync, or when the user mentions ShaarliAndroid, EditLinkApi.kt, LinkDialogs.kt, LinksScreen.kt, ShaarliRestApiV1.kt, ShaarliApp.kt, or ConfigRepository.kt.
---

# shaarli-android-project-map

Provide an exact file map of the 26 Kotlin source files in ShaarliAndroid so edits, build fixes, and code reviews target the real files without inventing or renaming paths.

## When to Use

- Editing, reviewing, or debugging Kotlin files in the ShaarliAndroid repository.
- Resolving compiler or build errors referencing ShaarliAndroid classes or files.
- Answering questions about where a feature, screen, dialog, cache, or API client lives in ShaarliAndroid.

## Steps

1. Keep the root package as `com.straangli.shaarli` and subpackages as `com.straangli.shaarli.data` and `com.straangli.shaarli.ui`.
2. Target only the exact file paths listed below under `app/src/main/java/com/straangli/shaarli/`:

- `MainActivity.kt`: Android activity entry point and global initialization.
- `MainScreen.kt`: Main screen and link flow orchestration.
- `AboutDialog.kt`: About dialog and Shaarli version lookup (`ShaarliInfoApiClient`).
- `LinkDialogs.kt`: `AddLinkDialog` and `EditLinkDialog`, including page metadata fetching and description fallback helpers (`LinkPageMeta`, `fetchLinkPageMeta`).
- `DescriptionNoteComposer.kt`: Description and instance/link note composer.
- `EditLinkApi.kt`: `EditableLink`, `LinkUpdater`, `ShaarliJwtSigner`, `ShaarliJwtGate`, `ShaarliRestLinkUpdater`, and `ShaarliInfoApiClient`.
- `ShaarliRestApiV1.kt`: Shaarli REST API v1 client (`ShaarliRestApiV1`, `LinkVisibility`, `ShaarliTagItem`, and related types).
- `ShaarliOverflowMenu.kt`: Top bar overflow menu actions.
- `ShaarliDiagLog.kt`: Diagnostic logging helpers (`ShaarliDiagLog.diag`, `.http`, `.jwt`).
- `data/ConfigRepository.kt`: `ShaarliConfig` and encrypted preference storage (`ConfigRepository`).
- `data/ShaarliApiClient.kt`: API data access client layer.
- `data/ClientBookmarkCache.kt`: Local bookmark and link cache.
- `data/OfflineSyncManager.kt`: Offline operation queue and synchronization (`flushQueue`, `pendingLinkIds`).
- `data/ShaarliBackup.kt`: Backup import and export data models and logic.
- `ui/ShaarliApp.kt`: Root Compose app container and state coordination (`ShaarliApp`).
- `ui/LinksScreen.kt`: Link list, filters, pagination, and preview dialog (`LinksScreen`, `LinkPreviewDialog`).
- `ui/SettingsDialog.kt`: Settings configuration dialog (`SettingsDialog`).
- `ui/TagsScreen.kt`: Tag management screen.
- `ui/ActivityScreen.kt`: Activity and diagnostic log screen.
- `ui/CreateLinkScreen.kt`: Dedicated link creation screen (for example Android share intent).
- `ui/CreateLinkViewModel.kt`: ViewModel for link creation.
- `ui/EntryThumbnail.kt`: Thumbnail resolution, disk/memory cache, and rendering (`EntryThumbnailResolver`, `EntryThumbnail`).
- `ui/LinkAiSummarizer.kt`: AI summary generation for links (`LinkAiSummarizer`).
- `ui/AiSummaryConfigDialog.kt`: AI summary configuration dialog.
- `ui/ShaarliBackupSection.kt`: Import and export UI components.
- `ui/ShaarliBackupViewModel.kt`: Import and export ViewModel.

3. When asked for a complete file, output the full code for that exact path without renaming or splitting into duplicate files.

## Gotchas

- Do not create duplicate files like `AddLinkDialog.kt` when `AddLinkDialog` and `EditLinkDialog` live in `LinkDialogs.kt`.
- Avoid symbol redeclarations across files in the same package, such as defining `FetchedPageMeta` in multiple files.
- Keep `LinkDialogs.kt` and `EditLinkApi.kt` distinct according to their responsibilities above.