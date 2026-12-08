---
name: shaarli-android-project-map
description: Reference map of the 26 Kotlin source files, string resources (values/strings.xml and values-en/strings.xml), and i18n/language handling in the ShaarliAndroid project (package com.straangli.shaarli). Use when working on ShaarliAndroid code, build errors, internationalization (i18n), app language selection, string resources, dialogs, screens, API clients, or offline sync, or when the user mentions ShaarliAndroid, EditLinkApi.kt, LinkDialogs.kt, LinksScreen.kt, ShaarliRestApiV1.kt, ShaarliApp.kt, ConfigRepository.kt, or strings.xml.
---

# shaarli-android-project-map

Provide an exact file map of the 26 Kotlin source files and string resource files in ShaarliAndroid so edits, build fixes, i18n migrations, and code reviews target the real files without inventing or renaming paths.

## When to Use

- Editing, reviewing, or debugging Kotlin files or string resources in the ShaarliAndroid repository.
- Migrating UI composables to `stringResource(...)` / `context.getString(...)` or managing in-app language switching (`system`, `fr`, `en`).
- Resolving compiler, resource merger, or build errors referencing ShaarliAndroid classes, files, or `R.string.*` keys.
- Answering questions about where a feature, screen, dialog, cache, string resource, or API client lives in ShaarliAndroid.

## Steps

1. Keep the root package as `com.straangli.shaarli` and subpackages as `com.straangli.shaarli.data` and `com.straangli.shaarli.ui`.
2. Target only the exact file paths listed below under `app/src/main/java/com/straangli/shaarli/` and `app/src/main/res/`:

- `MainActivity.kt`: Android activity entry point, global initialization, and `applyAppLanguage(...)` locale handling.
- `MainScreen.kt`: Main screen and link flow orchestration (single source for `ShaarliMainScreen`, `ShaarliLink.toEditableLink`, `EditableLink.toShaarliLink`).
- `AboutDialog.kt`: About dialog and Shaarli version lookup (`ShaarliInfoApiClient`).
- `LinkDialogs.kt`: `AddLinkDialog` and `EditLinkDialog`, including page metadata fetching and description fallback helpers (`LinkPageMeta`, `fetchLinkPageMeta`).
- `DescriptionNoteComposer.kt`: Description and instance/link note composer.
- `EditLinkApi.kt`: `EditableLink`, `LinkUpdater`, `ShaarliJwtSigner`, `ShaarliJwtGate`, `ShaarliRestLinkUpdater`, and `ShaarliInfoApiClient`.
- `ShaarliRestApiV1.kt`: Shaarli REST API v1 client (`ShaarliRestApiV1`, `LinkVisibility`, `ShaarliTagItem`, and related types).
- `ShaarliOverflowMenu.kt`: Top bar overflow menu actions.
- `ShaarliDiagLog.kt`: Diagnostic logging helpers (`ShaarliDiagLog.diag`, `.http`, `.jwt`).
- `data/ConfigRepository.kt`: `ShaarliConfig` (including `defaultPrivateLinks` and `appLanguage`) and encrypted preference storage (`ConfigRepository`).
- `data/ShaarliApiClient.kt`: API data access client layer.
- `data/ClientBookmarkCache.kt`: Local bookmark and link cache.
- `data/OfflineSyncManager.kt`: Offline operation queue and synchronization (`flushQueue`, `pendingLinkIds`).
- `data/ShaarliBackup.kt`: Backup import and export data models and logic.
- `ui/ShaarliApp.kt`: Root Compose app container, state coordination (`ShaarliApp`), language change recreation, and default private link handling.
- `ui/LinksScreen.kt`: Link list, filters, pagination, and preview dialog (`LinksScreen`, `LinkPreviewDialog`).
- `ui/SettingsDialog.kt`: Settings configuration dialog (`SettingsDialog`), including `defaultPrivateLinks` and app language selection.
- `ui/TagsScreen.kt`: Tag management screen.
- `ui/ActivityScreen.kt`: Activity and diagnostic log screen.
- `ui/CreateLinkScreen.kt`: Dedicated link creation screen (for example Android share intent).
- `ui/CreateLinkViewModel.kt`: ViewModel for link creation.
- `ui/EntryThumbnail.kt`: Thumbnail resolution, disk/memory cache, and rendering (`EntryThumbnailResolver`, `EntryThumbnail`).
- `ui/LinkAiSummarizer.kt`: AI summary generation for links (`LinkAiSummarizer`).
- `ui/AiSummaryConfigDialog.kt`: AI summary configuration dialog.
- `ui/ShaarliBackupSection.kt`: Import and export UI components.
- `ui/ShaarliBackupViewModel.kt`: Import and export ViewModel.
- `res/values/strings.xml`: Default (French) localized UI string resources.
- `res/values-en/strings.xml`: English localized UI string resources.

3. When migrating UI files to i18n:
   - Replace hardcoded UI labels, titles, placeholders, and content descriptions in composables with `stringResource(...)` or `context.getString(...)`.
   - Keep `data/*`, `ShaarliJwtSigner`, `ShaarliJwtGate`, `ShaarliRestApiV1`, `ShaarliDiagLog`, `LinkAiSummarizer`, and `ViewModel` classes free of UI resource lookups unless strictly required.
   - Add matching keys to both `res/values/strings.xml` and `res/values-en/strings.xml` with zero duplicate `<string name="...">` entries per file.
4. When asked for a complete file, output the full code for that exact path without renaming or splitting into duplicate files.

## Gotchas

- Never leave duplicate `<string name="...">` keys in `res/values/strings.xml` or `res/values-en/strings.xml` (`:app:mergeReleaseResources` fails on duplicate items).
- Do not create duplicate files like `AddLinkDialog.kt` when `AddLinkDialog` and `EditLinkDialog` live in `LinkDialogs.kt`.
- Avoid symbol redeclarations across files in the same package, such as defining `FetchedPageMeta` in multiple files or duplicating `ShaarliMainScreen` / `toEditableLink` / `toShaarliLink` between `MainActivity.kt` and `MainScreen.kt`.
- Preserve `defaultPrivateLinks` and `appLanguage` in `SettingsDialog.kt` and `ShaarliApp.kt` when refactoring settings.
- Keep `LinkDialogs.kt` and `EditLinkApi.kt` distinct according to their responsibilities above.
