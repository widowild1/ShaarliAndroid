# Carte du projet ShaarliAndroid

Package racine : `com.straangli.shaarli` (sous-packages `.data` et `.ui`).
Ne jamais renommer ni inventer de noms de fichiers : utiliser uniquement les 26 fichiers ci-dessous.

## Racine (`app/src/main/java/com/straangli/shaarli/`)
- `MainActivity.kt` — Point d'entrée Android (`Activity`), initialisation globale.
- `MainScreen.kt` — Écran principal / orchestration des flux liés aux liens.
- `AboutDialog.kt` — Dialogue « À propos » et version Shaarli (`ShaarliInfoApiClient`).
- `LinkDialogs.kt` — Dialogues `AddLinkDialog` et `EditLinkDialog` + métadonnées/fallback (`LinkPageMeta`, `fetchLinkPageMeta`).
- `DescriptionNoteComposer.kt` — Compositeur de description / note liée à l'instance ou au lien.
- `EditLinkApi.kt` — `EditableLink`, `LinkUpdater`, `ShaarliJwtSigner`, `ShaarliJwtGate`, `ShaarliRestLinkUpdater`, `ShaarliInfoApiClient`.
- `ShaarliRestApiV1.kt` — Client API REST v1 Shaarli (`ShaarliRestApiV1`, `LinkVisibility`, `ShaarliTagItem`, etc.).
- `ShaarliOverflowMenu.kt` — Menu contextuel / overflow de la barre d'actions.
- `ShaarliDiagLog.kt` — Journalisation de diagnostic (`ShaarliDiagLog.diag`, `.http`, `.jwt`).

## Données (`.../shaarli/data/`)
- `data/ConfigRepository.kt` — `ShaarliConfig` et persistance sécurisée (`ConfigRepository`).
- `data/ShaarliApiClient.kt` — Couche d'accès API / client de données.
- `data/ClientBookmarkCache.kt` — Cache local des favoris / liens.
- `data/OfflineSyncManager.kt` — File d'attente hors ligne et synchronisation (`flushQueue`, `pendingLinkIds`).
- `data/ShaarliBackup.kt` — Modèles et logique d'import/export de sauvegarde.

## Interface (`.../shaarli/ui/`)
- `ui/ShaarliApp.kt` — Conteneur racine Compose et coordination d'état (`ShaarliApp`).
- `ui/LinksScreen.kt` — Liste des liens, filtres, pagination et aperçu (`LinksScreen`, `LinkPreviewDialog`).
- `ui/SettingsDialog.kt` — Dialogue de configuration (`SettingsDialog`).
- `ui/TagsScreen.kt` — Écran de gestion des tags.
- `ui/ActivityScreen.kt` — Écran d'activité / logs / historique.
- `ui/CreateLinkScreen.kt` — Écran de création de lien (partage Android).
- `ui/CreateLinkViewModel.kt` — `ViewModel` de création de lien.
- `ui/EntryThumbnail.kt` — Résolution, cache et affichage des vignettes (`EntryThumbnailResolver`, `EntryThumbnail`).
- `ui/LinkAiSummarizer.kt` — Résumé IA d'un lien (`LinkAiSummarizer`).
- `ui/AiSummaryConfigDialog.kt` — Dialogue de configuration du résumé IA.
- `ui/ShaarliBackupSection.kt` — Composants UI d'import/export.
- `ui/ShaarliBackupViewModel.kt` — `ViewModel` d'import/export.