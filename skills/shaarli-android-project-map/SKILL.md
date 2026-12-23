---
name: shaarli-android-project-map
description: Reference map of the Kotlin source files (including ui/TagPredictionField.kt and ui/PeriodEntriesScreen.kt), string resources (values/strings.xml and values-en/strings.xml), RSS 2.0 deduplicated export, tag prediction/auto-complete, Shaarli REST API v1 completeness, and i18n/language handling in the ShaarliAndroid project (package com.straangli.shaarli). Use when working on ShaarliAndroid code, creating new UI helper files, build errors, internationalization (i18n), app language selection, string resources, dialogs, screens, API clients, or offline sync, or when the user mentions ShaarliAndroid, EditLinkApi.kt, LinkDialogs.kt, LinksScreen.kt, PeriodEntriesScreen.kt, ShaarliRestApiV1.kt, ShaarliApp.kt, ConfigRepository.kt, TagPredictionField.kt, or strings.xml.
---

# shaarli-android-project-map

Provide an exact file map of the Kotlin source files and string resource files in ShaarliAndroid so edits, new file creation, build fixes, i18n migrations, API completeness checks, and code reviews target the real files without inventing or renaming paths.

## When to Use

  - Editing, creating, reviewing, or debugging Kotlin files or string resources in the ShaarliAndroid repository.
  - Working on RSS 2.0 export, deduplicated backup/restore (`ShaarliBackup.kt`, `ShaarliBackupViewModel.kt`, `ShaarliBackupSection.kt`), or tag prediction/auto-complete (`ui/TagPredictionField.kt`, `CreateLinkScreen.kt`, `LinkDialogs.kt`).
  - Working on period-based entry filtering and display (`ui/PeriodEntriesScreen.kt` — `EntryPeriod`, `filterLinksByPeriod`, `PeriodEntriesScreen`) and date/tag parsing (`created`, `updated`, date tags).
  - Migrating UI composables to `stringResource(...)` / `context.getString(...)` or managing in-app language switching (`system`, `fr`, `en`).
  - Resolving compiler, resource merger, or build errors referencing ShaarliAndroid classes, files, or `R.string.*` keys.
  - Answering questions about where a feature, screen, dialog, cache, string resource, or API client lives in ShaarliAndroid, or verifying complete Shaarli REST API v1 support.

## Steps

1.  Ask the user to provide the full current content of each existing target file before modifying or outputting it so changes preserve their local code.
2.  When introducing a genuinely new reusable component or helper (such as `ui/TagPredictionField.kt` or `ui/PeriodEntriesScreen.kt`), creating a dedicated file under `app/src/main/java/com/straangli/shaarli/ui/` is allowed, provided it does not duplicate symbols already defined in existing project files.
3.  Keep the root package as `com.straangli.shaarli` and subpackages as `com.straangli.shaarli.data` and `com.straangli.shaarli.ui`.
4.  Target only the exact file paths listed below under `app/src/main/java/com/straangli/shaarli/` and `app/src/main/res/` (plus newly added dedicated UI components such as `ui/TagPredictionField.kt` and `ui/PeriodEntriesScreen.kt`):

<!-- end list -->

  - `MainActivity.kt`: Android activity entry point, global initialization, and `applyAppLanguage(...)` locale handling.
  - `MainScreen.kt`: Main screen and link flow orchestration (single source for `ShaarliMainScreen`, `ShaarliLink.toEditableLink`, `EditableLink.toShaarliLink`).
  - `AboutDialog.kt`: About dialog and Shaarli version lookup (`ShaarliInfoApiClient`).
  - `LinkDialogs.kt`: `AddLinkDialog` and `EditLinkDialog`, including page metadata fetching, description fallback helpers (`LinkPageMeta`, `fetchLinkPageMeta`), and tag suggestions.
  - `DescriptionNoteComposer.kt`: Description and instance/link note composer.
  - `EditLinkApi.kt`: `EditableLink`, `LinkUpdater`, `ShaarliJwtSigner`, `ShaarliJwtGate`, `ShaarliRestLinkUpdater`, and `ShaarliInfoApiClient`.
  - `ShaarliRestApiV1.kt`: Shaarli REST API v1 client (`ShaarliRestApiV1`, `LinkVisibility`, `ShaarliTagItem`, and related types).
  - `ShaarliOverflowMenu.kt`: Top bar overflow menu actions.
  - `ShaarliDiagLog.kt`: Diagnostic logging helpers (`ShaarliDiagLog.diag`, `.http`, `.jwt`).
  - `data/ConfigRepository.kt`: `ShaarliConfig` (including `defaultPrivateLinks` and `appLanguage`) and encrypted preference storage (`ConfigRepository`).
  - `data/ShaarliApiClient.kt`: API data access client layer.
  - `data/ClientBookmarkCache.kt`: Local bookmark and link/tag cache.
  - `data/OfflineSyncManager.kt`: Offline operation queue and synchronization (`flushQueue`, `pendingLinkIds`).
  - `data/ShaarliBackup.kt`: Backup import/export models and logic, including link deduplication (`deduplicateLinks`) and RSS 2.0 export (`exportToRss`).
  - `ui/ShaarliApp.kt`: Root Compose app container, state coordination (`ShaarliApp`), language change recreation, and default private link handling.
  - `ui/LinksScreen.kt`: Link list, filters, pagination, and preview dialog (`LinksScreen`, `LinkPreviewDialog`).
  - `ui/PeriodEntriesScreen.kt`: Daily, weekly, and monthly link filtering and screen (`EntryPeriod`, `filterLinksByPeriod`, `PeriodEntriesScreen`) using `created`/`updated` dates and date tags.
  - `ui/SettingsDialog.kt`: Settings configuration dialog (`SettingsDialog`), including `defaultPrivateLinks` and app language selection.
  - `ui/TagsScreen.kt`: Tag management screen.
  - `ui/ActivityScreen.kt`: Activity and diagnostic log screen.
  - `ui/CreateLinkScreen.kt`: Dedicated link creation screen (for example Android share intent), integrating `TagPredictionField` and `rememberShaarliTags`.
  - `ui/CreateLinkViewModel.kt`: ViewModel for link creation.
  - `ui/TagPredictionField.kt`: Reusable tag auto-complete/prediction composable (`TagPredictionField`) and cached/API tag loader (`rememberShaarliTags`) for online and offline tag filtering.
  - `ui/EntryThumbnail.kt`: Thumbnail resolution, disk/memory cache, and rendering (`EntryThumbnailResolver`, `EntryThumbnail`).
  - `ui/LinkAiSummarizer.kt`: AI summary generation for links (`LinkAiSummarizer`).
  - `ui/AiSummaryConfigDialog.kt`: AI summary configuration dialog.
  - `ui/ShaarliBackupSection.kt`: Import and export UI components (JSON, HTML, RSS 2.0 via `onRefreshAfterImport`).
  - `ui/ShaarliBackupViewModel.kt`: Import and export ViewModel (`exportJson`, `exportHtml`, `exportRss`, `importJson`, `importHtml`).
  - `res/values/strings.xml`: Default (French) localized UI string resources.
  - `res/values-en/strings.xml`: English localized UI string resources.

<!-- end list -->

5.  **Complete Shaarli REST API v1 Implementation Requirement:**
      - The project must implement the Shaarli REST API v1 completely across its API clients (`ShaarliRestApiV1.kt`, `EditLinkApi.kt`, `data/ShaarliApiClient.kt`), covering endpoints (`links`, `tags`, `info`, `history`), query/path parameters (`offset`, `limit` including `all` where applicable, `searchterm`, `searchtags`, `visibility`, `since`), HS512 JWT authentication (`Authorization: Bearer <token>`), and status/error handling (including `401` retry/cooldown and `409` duplicate link handling).
      - When reviewing or updating API clients, flag missing or incomplete Shaarli REST API v1 features and ensure changes stay faithful to the Shaarli REST API v1 specification without altering unrelated code unless requested.
6.  When migrating UI files to i18n:
      - Replace hardcoded UI labels, titles, placeholders, and content descriptions in composables with `stringResource(...)` or `context.getString(...)`.
      - Keep `data/*`, `ShaarliJwtSigner`, `ShaarliJwtGate`, `ShaarliRestApiV1`, `ShaarliDiagLog`, `LinkAiSummarizer`, and `ViewModel` classes free of UI resource lookups unless strictly required.
      - Add matching keys to both `res/values/strings.xml` and `res/values-en/strings.xml` with zero duplicate `<string name="...">` entries per file.
7.  Output the full modified code for each requested file path without renaming or splitting into duplicate files once the user shares its current content.

## Gotchas

  - Always request the full current content of an existing file before applying edits so existing features or fixes are not overwritten.
  - Never leave duplicate `<string name="...">` keys in `res/values/strings.xml` or `res/values-en/strings.xml` (`:app:mergeReleaseResources` fails on duplicate items).
  - Do not create duplicate files like `AddLinkDialog.kt` when `AddLinkDialog` and `EditLinkDialog` live in `LinkDialogs.kt`, and do not duplicate `TagPredictionField` across multiple files.
  - Keep `ShaarliBackupSection` parameter names consistent (`onRefreshAfterImport`, not `onRefreshLinks`) and keep `TagPredictionField` call arguments aligned with its declared parameters.
  - Avoid symbol redeclarations across files in the same package, such as defining `FetchedPageMeta` in multiple files or duplicating `ShaarliMainScreen` / `toEditableLink` / `toShaarliLink` between `MainActivity.kt` and `MainScreen.kt`.
  - Preserve `defaultPrivateLinks` and `appLanguage` in `SettingsDialog.kt` and `ShaarliApp.kt` when refactoring settings.
  - Keep `LinkDialogs.kt` and `EditLinkApi.kt` distinct according to their responsibilities above.