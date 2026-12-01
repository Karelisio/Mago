# CLAUDE.md — Mago (appli Android native + Worker Cloudflare)

Listes partagées d'un foyer. `app/` : Kotlin + Jetpack Compose (module `:app`, Gradle à la racine). `worker/` : Worker Cloudflare + D1 `mago-db` + push FCM. Lis ce fichier avant de toucher à la sync, au widget ou au Worker.

## Standards
- Kotlin, Compose, Material 3 Expressive (compileSdk 37.2 exigé par material3 1.5 ; targetSdk 36 ; minSdk 26). Libs dans `gradle/libs.versions.toml`.
- DI manuelle : `data/AppContainer.kt` (`by lazy`), accès `(context.applicationContext as MagoApp).container`. Aucune lib DI.
- Logique pure hors Android (SyncEngine, SyncQueue, Rules, ExternalImport, LinkGate, PushPolicy, WidgetModel, Version, UpdatePolicy…) + tests JVM dans `app/src/test` (fakes : `data/Fakes.kt`). Pas de test instrumenté.
- Lint doit passer sans baseline (seul `NotificationPermission` désactivé, voir `app/build.gradle.kts`). Room : schémas exportés dans `app/schemas/` (version 1 ; tout changement = migration).
- Tout chemin exécuté dans le processus en arrière-plan (FCM, widget, WorkManager) est enveloppé dans `try/catch` (rethrow `CancellationException`) : une exception tuerait l'appli.

## Commandes
- `export ANDROID_HOME=$HOME/android-sdk` puis `./gradlew assembleDebug assembleRelease lint testDebugUnitTest`.
- Conteneurs Claude : Maven Central répond 429 → ajouter `--init-script <scratchpad>/mirror.init.gradle.kts` (miroir) ; plateforme `platforms;android-37.2` via `sdkmanager`.
- Worker : `cd worker && npm ci && npm test && npx tsc --noEmit` ; local : `npx wrangler d1 migrations apply mago-db --local && npm run dev` (anti force brute de `/pair/join` : 10 essais/10 min/IP, `DELETE FROM pair_attempts` si besoin). URL du Worker dans `BuildConfig.API_URL`.

## Architecture (`app/src/main/java/com/karelisio/mago/`)
- `data/` : `model` (entités Room = colonnes du Worker, `SyncTable`, `MagoJson`, `isoTimestamp()`), `db` (Room, DAO, `RoomSyncStore`), `api` (`ApiClient` OkHttp, Bearer), `sync` (`SyncQueue`, `SyncEngine`, `SyncManager`, `SyncTriggers`, `SyncScheduler`/`SyncWorker`, `NetworkMonitor`), `repo` (`MagoRepository` : toute écriture = Room + file dans une transaction ; `Rules.kt`), `prefs` (`SessionStore`, `PrefsStore`), `legacy` (reprise Capacitor).
- `push/` (`MagoFcmService`, `PushTokenManager`, `PushPolicy`), `importer/` (deep link), `widget/` (Glance), `update/` (MAJ in-app), `system/` (batterie, sources inconnues), `ui/` (écrans par paquet + `theme/`, `navigation/`, `components/`).

## Contrat de sync (ne pas casser, le Worker l'impose)
- `POST /sync {since, changes}` (≤ 100 par requête = `SyncEngine.MAX_BATCH`, boucle tant qu'il en reste). Réponse : `results[i]` ∈ ok/stale/rejected/missing (+ `reasons`), `conflicts` (ligne serveur des refus), `rows` (rev > since), `cursor`.
- File **ordonnée** : une nouvelle version d'une ligne déjà en file la remplace **sur place** (même `seq`), jamais en fin (sinon une liste créée hors ligne passe derrière ses articles → « liste inconnue »). `version` = UUID neuf à chaque mise en file ; après réponse, `removeIfUnchanged` ne retire que la version envoyée.
- Toute entrée envoyée quitte la file dès la réponse, même refusée (journal `sync_errors`, 20 dernières). rejected/missing hors `conflicts` → copie locale supprimée. Une ligne serveur n'écrase jamais une ligne encore en file. Curseur enregistré dans la même transaction.
- 401 sur le jeton courant → `SessionStore.wipeLocal()` (base, prefs du foyer, WorkManager, jeton FCM) → écran d'appairage. Réponse arrivée après changement de session ignorée.
- Suppression **douce** partout (`deleted_at`), listes et catégories comprises. `updated_at` ISO UTC en ms (`isoTimestamp()`), last-write-wins côté Worker. Champs figés côté Worker : `owner_id`, `is_private`, `list_id`, `added_by`, `created_by`, `created_at` ; auteur (`last_modified_by`) réécrit par le Worker. Liste `is_private` : visible du seul propriétaire ; suppression de liste : propriétaire seulement.
- `patch: true` (entrées reprises de l'ancienne appli seulement) : jamais inséré, fusionné côté serveur, ligne absente → missing.

## Déclencheurs de sync
Lancement/premier plan/appairage puis toutes les 60 s appli visible (`SyncTriggers`), après chaque modif (`requestSyncAfterLocalChange`), retour du réseau (appli visible : `NetworkMonitor` ; sinon WorkManager `scheduleOnNetwork`, contrainte CONNECTED). Push FCM data `{type:"sync"}` → `syncNowExpedited()` ; le champ `snapshot` (aperçu widget de l'ancienne appli) est ignoré, Room suffit. Un seul `FirebaseMessagingService` (`MagoFcmService`) : n'ajoute aucune lib qui en déclare un. Push data-only : pas de `POST_NOTIFICATIONS` (retirée du manifest).

## Foyer, listes, import
- Appairage sans compte (`/pair/create`, `/pair/code` 6 chiffres 10 min, `for_me` = même membre listes privées comprises, `/pair/join`). Quitter le foyer (`SessionStore.leave`) : flush 10 s max, `DELETE /device` 5 s max, puis `wipeLocal()`.
- Listes groupées par type (`groupListsByType`, « Sans type » en dernier), ordonnées par `position` dans la section (`swapPositions`/`moveList`, pas de renumérotation globale).
- `mago://import?data=<base64url(JSON)>` (Mijote) : parsing/validation pure dans `importer/ExternalImport.kt` ; fusion = même nom + unité (casse/accents ignorés) avec un article non coché ; annulation = `undoImport`. `LinkGate` : doublon < 3 s ignoré, et lien déjà traité (empreinte SHA-256, 50 dernières) ignoré seulement s'il arrive au lancement (< 5 s : Android rejoue l'intent d'origine après mort du processus) ; `ImportCoordinator` = file FIFO.

## Reprise de l'appli Capacitor (même applicationId)
`CapacitorMigration` (au `MagoApp.onCreate`, avant tout) lit une fois les Preferences `CapacitorStorage` : `mago_device_v1` → session, `mago_sync_queue_v1` → file (seulement si appairé) ; cache non repris (curseur 0 = pull complet). Toutes les clés `mago_*` sont ensuite supprimées ; échec = nouvel essai au démarrage suivant.

## Widget (Glance)
`MagoWidget`/`MagoWidgetReceiver`, état lu dans Room (`WidgetData`, `buildWidgetState`) : liste choisie dans Réglages sinon la plus ancienne (`created_at`), ≤ `WIDGET_MAX_ITEMS` (20) articles non cochés. Redessiné par `WidgetUpdater` (lancé dans `MagoApp`, donc aussi processus réveillé par push/WorkManager). Coche = `ToggleItemAction` → `repository.toggleItem` (file de sync) + `scheduleOnNetwork()`, **aucun appel réseau direct**. R8 : garder `-keep class * extends ActionCallback { <init>(); }` (`proguard-rules.pro`), sans quoi la coche échoue en release.

## MAJ in-app & CI
- `VERSION` (racine) → `versionName` ; `-PversionCode=${{ github.run_number }}` → `versionCode`. Release = push sur `main` dont le tag `vX.Y.Z` n'existe pas : tag, release « latest », asset `app-release.apk`, notes = section `## [X.Y.Z]` de `CHANGELOG.md` (awk). Monter `VERSION` + ajouter la section pour publier.
- `UpdateChecker` lit `releases/latest`, `isNewerVersion` compare numériquement partie par partie (jamais de rétrogradation) ; installation `PackageInstaller` (`USER_ACTION_NOT_REQUIRED` dès Android 12), résultat dans `UpdateInstallReceiver`.
- `.github/workflows/android-release.yml` : JDK 17, sdkmanager 37.2, secrets → `google-services.json` + keystore, `assembleRelease lint testDebugUnitTest`, `fail_on_unmatched_files`. `worker-deploy.yml` : tests puis migrations D1 + deploy + secret `FCM_SERVICE_ACCOUNT` (main seulement).

## Pièges déjà vécus (en réel)
- **Ne jamais renommer ni déplacer la classe du receiver du widget** (`widget.MagoWidgetReceiver`) : Android lie chaque widget posé au nom du composant ; s'il disparaît à la mise à jour, les widgets sont supprimés (« Impossible de charger le widget »). Vécu au passage Capacitor → v1.0.0 (`MagoWidgetProvider` remplacé). Glance : un `itemId` de LazyColumn < -2^62 (sauf `Long.MIN_VALUE`) lève une exception → widget « Impossible d'afficher le contenu » (`stableItemId` ≥ 0, lignes spéciales -1/-2).
- **Qualificatifs de ressource** : un fichier de même nom sous un qualificatif plus spécifique gagne (ex. `drawable-v24` d'un template a éclipsé notre icône). `values-v31` ne s'applique qu'en clair : du dynamique Android 12+ en sombre exige `values-night-v31` (ordre night puis version), cf. `colors_widget.xml`.
- **Ne jamais bloquer une action sur une table de catégories vidable** (`list_categories`/`item_categories`, supprimables dans Réglages) : la catégorie/le type reste optionnel (`''`/null), seul le préremplissage en dépend.
- **Charge FCM ≤ 4 Ko** : le Worker tronque l'aperçu (`worker/src/snapshot.ts`, 3500 o) ; tout nouveau champ de push doit tenir dedans. Jeton FCM purgé seulement sur 404/`UNREGISTERED`.
- **Secrets** : jamais collés dans le chat ; l'utilisateur les pose lui-même (GitHub → Settings → Secrets, `npx wrangler secret put` dans `worker/`).
- **Validation réelle = build CI + test sur le téléphone de l'utilisateur** : un CI vert ne prouve rien pour le natif (push, widget, install). Annonce ce qui reste à confirmer et prévois 1-2 allers-retours.

## Git
Branche de travail réutilisée d'une PR à l'autre ; après un squash merge, l'historique diverge de `origin/main` : `git merge origin/main` (merge normal, pas `--ff-only`, pas de `checkout -B`), le contenu identique se résout sans conflit.
