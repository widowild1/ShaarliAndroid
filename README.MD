# ShaarliAndroid

Client Android moderne en **Kotlin / Jetpack Compose** pour interagir avec une instance **Shaarli** (API REST v1, repli cache local et file de synchronisation hors ligne).

## Fonctionnalités

* **Gestion des liens (`LinksScreen` & `ShaarliApp`)**
  * Liste paginée avec recherche instantanée (anti-rebond), filtres de visibilité (tous, publics, privés), filtrage multi-tags avec suggestions et filtres rapides (YouTube, vignette, en attente de synchro).
  * Tri (défaut, A-Z, résumés en premier), aperçu détaillé au clic long, rendu Markdown des descriptions, copie d'URL, ouverture externe et partage.
  * Création, édition et suppression en mode *offline-first* avec détection de doublon d'URL.
* **Tag masqué configurable (`ConfigRepository`, `SettingsDialog`, `ShaarliApp`, `LinksScreen`)**
  * Option cochable (`hiddenTagEnabled`) et tag personnalisable (`hiddenTagName`, normalisé sans `#`, insensible à la casse).
  * Filtrage appliqué au cache local, aux réponses API et en garde-fou dans `LinksScreen`, avec re-filtrage immédiat à la modification.
* **Synchronisation & cache local**
  * Persistance sécurisée de la configuration via `EncryptedSharedPreferences`.
  * Mode cache complet (`cacheAllMode`) avec reprise sur *offset* (`resume_offset`), synchronisation des vignettes (visibles ou globales) et option *Wi-Fi uniquement*.
* **Médias & résumés IA**
  * Lecteur YouTube intégré et visionneuse d'images pour les vignettes résolues.
  * Génération de résumés IA (ajout en tête, en fin ou remplacement de la description) et configuration dédiée.
* **Écrans annexes & internationalisation**
  * Gestion des tags (`TagsScreen`), activité d'instance (`ActivityScreen`), vue périodique/journalière (`PeriodEntriesScreen`), sauvegarde/restauration (`AppSettingsBackupManager`) et sélecteur de langue (`system`, `fr`, `en`).
* **Diagnostic centralisé (`DebugLogScreen`, `ShaarliDiagLog`, `ShaarliLocalLogFile`, `ShaarliOverflowMenu`)**
  * Menu débordant allégé ne conservant que l'entrée **Debug**.
  * Contrôles *Debug logs*, *Fichier .log local* (rotation à 8 Mo, accès synchronisé, `FileProvider`), vidage (mémoire + fichier) et partage centralisés dans `DebugLogScreen`.

## État du projet

* **Intégré dans la conversation**
  * Masquage de tag câblé sur `ShaarliConfig` / `ConfigRepository`, `SettingsDialog`, `ShaarliApp` (incluant le `LaunchedEffect` et le passage des paramètres à `LinksScreen`) et `LinksScreen`.
  * Centralisation des logs effectuée sur `ShaarliOverflowMenu`, `ShaarliDiagLog`, `DebugLogScreen` et `ShaarliLocalLogFile`.
* **À vérifier / points ouverts**
  * Inclure `hiddenTagEnabled` et `hiddenTagName` dans l'export/import JSON (`AppSettingsBackupManager` / `AppSettingsBundle`) si vous souhaitez les sauvegarder avec le reste des réglages.
  * Vérifier la cohérence de `totalCount` en pagination API lorsqu'un tag masqué est actif hors `cacheAllMode`.
  * Valider la compilation Gradle complète et les chaînes de ressources (`strings.xml`) associées aux nouveaux libellés.