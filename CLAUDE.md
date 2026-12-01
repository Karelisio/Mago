# CLAUDE.md — notes pour travailler sur Mago

Lis ça avant de toucher au natif Android ou au Worker : plusieurs bugs réels
(pas hypothétiques) ont déjà été trouvés et corrigés ici, souvent seulement
détectables sur un vrai téléphone. Ne les refais pas.

## Environnement de dev

**Aucun SDK Android, émulateur ni téléphone réel ici.** Toute validation
locale du natif se limite à :
1. `rm -rf android && npx cap add android` (régénère le template Capacitor),
2. lancer tous les scripts `scripts/*.mjs` dans l'ordre du workflow CI,
3. vérifier que les XML générés sont bien formés (`python3 -c "import xml.dom.minidom as m; m.parse('...')"`),
4. `kotlinc <fichier>.kt -include-runtime -d /tmp/x.jar 2>&1 | grep error:` sur
   chaque `.kt` modifié — ignorer les erreurs `unresolved reference`
   (normal, pas de classpath Android/Firebase/Capacitor ici), traiter le
   reste comme un vrai bug. Ce `kotlinc` est une vieille version (1.3.31,
   via apt) qui **ne supporte pas les virgules finales** dans un appel —
   le vrai projet compile en Kotlin 1.9.24 qui les supporte, mais retire-les
   quand même pour que ce check local reste utilisable.

**La validation fonctionnelle réelle attend systématiquement un build CI +
un test sur le téléphone de l'utilisateur.** Un CI vert ne garantit rien
(voir le bug d'icône ci-dessous) — annonce toujours qu'un point natif reste
à confirmer par un test réel, et prévoit 1-2 allers-retours.

## `android/` est entièrement régénéré à chaque run CI

`android/` est gitignored et recréé par `npx cap add android` à chaque build.
**Rien de ce qui y est modifié directement ne survit.** Toute personnalisation
native vit dans `android-templates/` + `scripts/copy-android-templates.mjs`
(copie les fichiers, active Kotlin, ajoute les deps Gradle, enregistre les
plugins Capacitor) et les `scripts/patch-android-*.mjs` (patchs ciblés du
manifest/gradle générés). Voir `.github/workflows/android-release.yml` pour
l'ordre exact des étapes — il compte.

Chaque script est idempotent (déjà patché = OK) mais **échoue (code 1,
« motif attendu introuvable »)** dès qu'une ancre du template Capacitor
manque (`scripts/lib/patch-utils.mjs` : `replaceOrFail` puis
`assertIncludes` sur le résultat). Avant, un template modifié faisait
« réussir » le script sans rien changer, et l'erreur n'apparaissait qu'à
l'exécution sur le téléphone (plugin non enregistré, permission absente).
Tout nouveau patch passe par ces helpers, jamais par un `.replace()` nu.
Côté release, `fail_on_unmatched_files: true` : pas de release sans APK.

Pour ajouter un nouveau plugin Capacitor : l'ajouter au tableau `pluginFiles`
dans `copy-android-templates.mjs`, la boucle d'enregistrement dans
`MainActivity.java` s'occupe du reste. Un composant natif qui n'est PAS un
plugin Capacitor (`AppWidgetProvider`, `FirebaseMessagingService`) se copie
à part et se déclare dans le manifest via un script `patch-android-*.mjs`
dédié (un script par concern, pas un fourre-tout).

## Pièges déjà rencontrés (vérifiés en réel, pas des suppositions)

- **Qualificatif de ressource Android** : le template Capacitor stock
  embarque son propre `ic_launcher_foreground.xml` dans
  `res/drawable-v24/`, qui l'emporte sur notre `res/drawable/` non qualifié
  (qualificatif plus spécifique). CI compilait sans erreur, mais l'icône
  affichée sur le téléphone était le robot Android générique. Le script
  scanne maintenant tous les `res/drawable*/` et supprime les variantes
  stock avant de copier les nôtres. **Réflexe à avoir pour toute nouvelle
  ressource** : vérifier si le template stock a déjà un fichier du même nom
  ailleurs avec un qualificatif plus spécifique.
- **Secrets** : ne jamais demander à l'utilisateur de coller un secret brut
  dans le chat s'il peut l'ajouter lui-même (GitHub Settings → Secrets,
  `npx wrangler secret put` pour le Worker). Si un fichier sensible
  est quand même envoyé dans le chat, le traiter (ex. l'encoder en base64)
  sans le reformuler plus que nécessaire.
- **Qualificatifs de ressource combinés** : `values-v31/` (Android 12+) ne
  s'applique **qu'en thème clair** — `values-night/` (qualificatif "night"
  seul) est plus spécifique et gagne en thème sombre. Pour du contenu
  dynamique Android 12+ qui doit aussi s'appliquer en sombre, il faut un
  dossier combiné `values-night-v31/` (ordre imposé : night avant version).
  Vécu avec les couleurs du widget (`widget_colors_v31.xml`) : le dégradé
  Material dynamique ne s'affichait qu'en thème clair, jamais en sombre.
- **Ne jamais bloquer une action sur une table de catégories vidable par
  l'utilisateur** : `list_categories`/`item_categories` sont gérées par
  l'utilisateur (Réglages, suppression possible). Rendre une action (ajouter
  un article, créer une liste) `disabled` tant qu'aucune catégorie n'est
  sélectionnée revient à bloquer totalement l'app si l'utilisateur vide la
  table concernée — vécu en prod (plus moyen d'ajouter le moindre article).
  La catégorie doit rester optionnelle sur l'action elle-même (null en
  base), seul le confort de présélection en dépend.

## Backend : Worker Cloudflare + D1 (`worker/`)

Supabase a été remplacé (v0.2.0) par un Worker (`worker/src/index.ts`) et
une base D1 `mago-db` (`worker/migrations/`). Le projet Supabase existe
encore côté cloud mais n'est plus utilisé ; son code a été retiré du repo
(historique git). Pas de RLS : **tout contrôle d'accès est dans le Worker**
(`worker/src/sync.ts#planChange`, testé par `worker/test/sync.test.ts`).

- **Modèle** : `households` (foyer) → `members` (personnes, = `owner_id`,
  `added_by`, `last_modified_by`, `created_by`) → `devices` (jeton Bearer
  aléatoire, seul son SHA-256 est stocké ; `fcm_token`). Toutes les lignes de
  données portent `household_id`. Liste `is_private` : visible du seul
  `owner_id` (ses articles aussi), y compris pour les push.
- **Champs figés** à la mise à jour (`FROZEN`) : `owner_id`, `is_private`,
  `list_id`, `added_by`, `created_by`, `created_at`. Auteur forcé côté
  serveur (`last_modified_by` = membre de l'appareil). Supprimer/restaurer
  une liste (`deleted_at`) : propriétaire seulement.
- **Sync** (`POST /sync {since, changes}`) : chaque écriture est arbitrée en
  last-write-wins sur `updated_at` (ISO posé par l'appareil, ramené à
  l'heure serveur s'il est dans le futur), et l'upsert SQL reste conditionné
  (`WHERE updated_at <= excluded.updated_at`) pour que deux lots concurrents
  ne fassent pas gagner le plus ancien. Résultat par écriture : `ok`,
  `stale` (serveur plus récent), `rejected`, `missing` (patch sur ligne
  absente) ; pour les refus, la ligne serveur est renvoyée dans
  `conflicts`. Le pull renvoie les lignes de `rev > since` ; `rev` = compteur
  global `sync_state.rev`, incrémenté en tête de chaque lot d'écritures. Le
  curseur est lu **avant** les SELECT du pull (une ligne écrite entre-temps
  repart au pull suivant, jamais perdue). `since = 0` : lignes vivantes
  seulement.
- **Suppression = douce partout** (`deleted_at`), y compris listes et
  catégories : tout passe par la file hors ligne. Les articles d'une liste
  supprimée restent en base, masqués par l'app.
- **Push** : après un lot accepté, `ctx.waitUntil(notifyHousehold)` envoie
  un FCM data `{type:"sync", snapshot}` (une liste visible modifiée = un
  message avec son aperçu de widget, max 3) ou `{type:"sync"}` seul
  (catégories, liste supprimée) aux autres appareils du foyer. Jeton purgé
  (mis à NULL) sur 404 / `UNREGISTERED`. Secret `FCM_SERVICE_ACCOUNT` (JSON
  du compte de service, `project_id` lu dedans), recopié depuis le secret
  GitHub du même nom par `worker-deploy.yml`. L'APK déduit l'URL du Worker du
  sous-domaine workers.dev du compte (`android-release.yml`) si le secret
  `VITE_API_URL` n'existe pas.
- **Appairage** : `POST /pair/create` (nouveau foyer), `POST /pair/code`
  (code 6 chiffres, 10 min, usage unique ; `for_me: true` = même membre),
  `POST /pair/join` (10 échecs / 10 min / IP max). Un code sans `member_id`
  (« pour l'autre personne ») rattache l'appareil au membre du foyer qui n'a
  **aucun appareil** s'il en existe un (membre importé de Supabase pas encore
  réclamé, ou personne qui a quitté le foyer sur tous ses téléphones), sinon
  crée un membre. La migration Supabase ne produit qu'un code `member_id`
  (7 jours) pour le premier téléphone ; le second passe par un code in-app.
- Tester en local : `cd worker && npx wrangler d1 migrations apply mago-db
  --local && npm run dev`, puis l'app avec `VITE_API_URL=http://127.0.0.1:8787`.
  Attention, l'anti force brute de `/pair/join` compte aussi les essais de
  tests locaux (même IP) : `DELETE FROM pair_attempts` si besoin.

## App : cache local + file hors ligne

- `src/lib/localStore.ts` : toutes les données visibles dans un JSON
  (Preferences `mago_store_v1`) + curseur. Les hooks React Query
  (`useLists`, `useItems`, `useCategories`) lisent **uniquement** ce cache ;
  les écritures passent par `SyncContext.enqueue` (cache local + file) et un
  `patchCache` React Query pour l'affichage immédiat.
- `SyncContext.flush()` = un `POST /sync` (100 entrées max par requête,
  boucle tant qu'il en reste) : lancé au démarrage, au retour au premier
  plan, sur l'événement `sync` de `PushTokenPlugin` (push reçu app
  ouverte), après chaque `enqueue`, au retour du réseau, et toutes les 60 s
  app visible (filet si un push se perd). Toute entrée envoyée quitte la
  file dès que le Worker a répondu (même refusée — journalisée dans
  `syncErrorLog`), sauf si une version plus récente a été mise en file
  pendant la requête (`removeEntryIfUnchanged`). Une ligne reçue du serveur
  n'écrase pas une ligne qui a encore une écriture locale en file
  (`mergeServerRows`).
- 401 du Worker (appareil retiré) → `AuthContext` efface tout et revient à
  l'écran d'appairage.

## Widget écran d'accueil (Phase 5)

- Une seule liste : celle choisie dans Réglages (préférence par appareil,
  `useWidgetListPref.ts`), sinon **la première par `created_at`
  ascendant**, même tri que `useLists.ts`. Si ce tri change un jour, le
  widget change de liste en même temps — c'est voulu.
- Snapshot unique en JSON, stocké dans les `SharedPreferences` "mago_widget"
  sous la clé "snapshot_json", forme `{list_id, list_name, user_id, total,
  remaining, items}` : `total` = articles de la liste (cochés compris),
  `remaining` = articles non cochés (tous, pas seulement ceux affichés),
  `items` = articles **non cochés** seulement, triés comme l'app
  (`useItems.ts`), réduits à `{id, list_id, name, qty, unit, completed}`
  (noms de colonnes Postgres). Le natif ne lit ces champs qu'avec `opt*` +
  valeur par défaut (repli sur un décompte des articles affichés si
  `remaining` manque). Alimenté par deux chemins qui doivent rester au même
  format : `WidgetBridgePlugin.updateSnapshot()` (app ouverte, JS,
  `useWidgetSync.ts`) et `MagoFcmService.onMessageReceived()` (app fermée,
  push FCM data-only — le Worker, `worker/src/snapshot.ts`, construit
  exactement ce JSON et l'envoie sous la clé `snapshot`, à côté de
  `type: "sync"`). `user_id` = membre du **destinataire** (le widget s'en
  sert pour ses patchs ; le Worker réécrit de toute façon l'auteur).
- **Charge data FCM limitée à 4 Ko** : le Worker retire des articles
  en fin d'aperçu tant que `JSON.stringify({ type, snapshot })` dépasse 3500
  octets (≈ 14 à 19 articles selon la longueur des noms), `remaining`/`total`
  restant exacts. Avec des lignes complètes (`select('*')`), plus aucun push
  n'arrivait dès ~9 articles. Tout envoi FCM non OK est journalisé (status +
  `errorCode`, lu dans le détail `google.firebase.fcm.v1.FcmError`) ; un
  token n'est purgé que sur 404 ou `UNREGISTERED`.
- **Pas de `@capacitor/push-notifications`** : il déclare son propre
  `FirebaseMessagingService`, et un seul reçoit les messages — il
  priverait `MagoFcmService` (widget app fermée) des push. Le token passe par
  `PushTokenPlugin`, et les push `sync` reçus app ouverte sont relayés au JS
  par `PushTokenPlugin.notifySync()` (événement `sync`).
- Le push concerne la liste modifiée, quelle qu'elle soit :
  `MagoFcmService` l'ignore si le snapshot déjà stocké a un autre `list_id`
  non vide (le widget reste sur sa liste). Sans snapshot stocké, le push
  est accepté tel quel — sauf après avoir quitté le foyer : `clearSnapshot()`
  pose `signed_out` dans "mago_widget", et tout push est ignoré jusqu'au
  prochain `updateSnapshot()` (qui le retire).
- Tout chemin de mise à jour du widget (`onUpdate`, `refreshAll`, coche)
  est enveloppé dans `try { … } catch (e: Throwable)` : il tourne dans le
  processus de l'app, une exception la fermerait.
- **Cocher un article depuis le widget ne fait aucun appel réseau natif.**
  Un **patch** `{id, list_id, completed, last_modified_by, updated_at}` —
  jamais la ligne entière du snapshot, qui peut être périmée (renommage
  écrasé, article retiré ressuscité) — est ajouté directement dans la queue
  de sync hors-ligne de l'app (mêmes `SharedPreferences` que
  `@capacitor/preferences`, groupe par défaut `"CapacitorStorage"`, clé
  `"mago_sync_queue_v1"`, même format que `QueueEntry` dans
  `offlineQueue.ts` : `{table, row, enqueuedAt, version, patch?,
  attempts?}`). Si une
  entrée existe déjà pour cet article, le widget fusionne le patch dans sa
  `row` (en gardant ses autres colonnes et son drapeau `patch`), **à sa
  place dans la file**, au lieu de la remplacer. `SyncContext.flush()` la
  synchronise au prochain passage de l'app au premier plan
  (`appStateChange` relit la file) — aucun jeton d'accès natif à
  maintenir. Si cette queue change de nom/clé/format côté JS,
  `MagoWidgetProvider.kt` doit être mis à jour en même temps.
- La file est envoyée **dans l'ordre** : une nouvelle version d'une ligne
  déjà en file la remplace **sur place** (`enqueueEntry`, et la fusion du
  widget), jamais en fin de file — sinon une liste créée hors ligne puis
  renommée/déplacée passait derrière ses propres articles, dont l'insert
  était refusé (« liste inconnue ») tant qu'elle n'existait pas côté serveur.
- Champs de `QueueEntry` à garder alignés JS ↔ Kotlin :
  - `version` : UUID neuf à **chaque** mise en file (JS
    `crypto.randomUUID()`, Kotlin `UUID.randomUUID()`). `flush()` ne retire
    que la version envoyée (`removeEntryIfUnchanged`) : une version mise en
    file pendant la requête (cocher puis décocher vite, « Annuler » un
    import) n'est pas perdue. Repli sur `enqueuedAt` pour une ancienne entrée
    sans `version`.
  - `patch: true` : jamais inséré. Le Worker fusionne le patch dans la ligne
    serveur ; ligne absente → `missing`, entrée abandonnée (journalisée) et
    copie locale retirée.
  - `attempts` : vestige de l'ancienne sync Supabase (compteur d'échecs),
    encore retiré par la fusion du widget, ignoré par le JS.
- Réglages > Synchronisation : nombre d'écritures en attente, « Vider la
  file » (après confirmation, `resetQueue`) et journal des erreurs d'envoi
  (`syncErrorLog.ts`, 20 dernières).
- Push FCM **data-only** (pas de clé `notification`) : réveil silencieux,
  pas de popup système, pas de permission `POST_NOTIFICATIONS` (Android 13+)
  à demander.
- Jusqu'à **20 articles** affichés (`WIDGET_MAX_ITEMS`, dupliqué dans
  `useWidgetSync.ts` et `worker/src/snapshot.ts` — pas de constante
  partagée entre l'app et le Worker). Le layout RemoteViews
  (`widget_list_glance.xml`) a 20 lignes fixes (pas de `ListView`/
  `RemoteViewsService`) : changer ce nombre veut dire régénérer ce fichier
  et les tableaux `rowIds`/`textIds`/`checkIds` de `MagoWidgetProvider.kt`
  en même temps.

## Appairage (plus de compte ni d'e-mail)

- Écran `Pairing.tsx` quand aucun jeton n'est stocké (Preferences
  `mago_device_v1` : `{token, member_id, household_id}`) : « Créer un foyer »
  ou « Rejoindre » avec le code affiché par l'autre téléphone (Réglages →
  Foyer : code pour l'autre personne = nouveau membre ; code pour un autre de
  mes téléphones = même membre, listes privées comprises).
- `AuthContext` garde le nom et l'API `useAuth().session.user.id` (= id du
  membre) pour limiter les changements dans les hooks.
- Le deep link `com.karelisio.mago://login-callback` (lien magique) a été
  retiré ; seul `mago://import` reste.

## Quitter le foyer (Réglages > Ce téléphone)

Rien du foyer ne doit survivre sur le téléphone :
1. la file de sync est d'abord envoyée (`flush()` attendu, 10 s max) ; la
   confirmation indique les modifications restantes qui seront perdues, et
   rappelle que les listes privées ne seront plus accessibles depuis ce
   téléphone ;
2. `DELETE /device` (best-effort, 5 s max) : plus de push vers cet appareil ;
3. jeton, file (`clearQueue`), cache local (`clearStore`), cache React Query,
   préférence de liste du widget, `WidgetBridge.clearSnapshot()` (widget sur
   son écran d'attente, push ignorés).

## Catégories (listes et articles)

Tables `list_categories`/`item_categories`, propres à chaque foyer,
synchronisées comme le reste (suppression douce, file hors ligne).
La couleur d'une catégorie (`.list-dot`) est calculée par hash du nom
(`categoryTone()`), pas par une classe CSS fixe par valeur — voir
`theme.css` (`.list-dot.tone-0` à `.tone-5`).

Les listes sont groupées par type (une section par type, plusieurs listes
possibles par section) et triées dans chaque section par `lists.position`
(pas par nom) : les boutons monter/descendre de `Lists.tsx` échangent la
position de deux listes voisines du même type via `useLists.ts#swapPositions`
— pas de renumérotation globale à chaque déplacement. Le type est
optionnel à la création (seul le nom est exigé) : si `list_categories` est
vide, la liste est créée avec `type = ''` (le sélecteur de type est alors
masqué) et apparaît dans une section « Sans type », placée en dernier.

`lists.is_private` (choix à la création, `Lists.tsx`, figé ensuite) : liste
et articles visibles du seul membre propriétaire (filtrage dans le Worker :
pull, écritures, push).

Supprimer une liste (`useLists.ts#deleteList`) : bouton affiché au/à la
propriétaire seulement, après confirmation (`ConfirmDialog`), suppression
douce via la file (marche hors ligne). Refusée par le Worker pour un·e autre
membre : la ligne serveur revient dans `conflicts` et la liste réapparaît.

## Imports externes (`mago://import`)

- Lien `mago://import?data=<base64url(JSON)>` (ou payload en dernier segment
  de chemin), format et validation zod dans `src/lib/externalImport.ts` —
  module pur, testé par `externalImport.test.ts` (`npm test`, lancé aussi en
  CI avant le build). Sur le web : `/import?data=…` pour tester.
- Réception dans `ImportContext` : `App.getLaunchUrl()` (démarrage à froid)
  + `appUrlOpen` (app déjà ouverte, activité `singleTask`) ; un doublon de la
  même URL dans les 3 s est ignoré. Le listener de `AuthContext` reçoit aussi
  ces URL et les ignore (pas un retour de connexion) — et inversement.
- **Rejeu de l'URL de lancement** : `getLaunchUrl()` la renvoie tant que
  l'activité vit (« Recharger l'app »), et Android recrée l'activité avec
  son intent d'origine après la mort du processus (retour par les récents)
  — Capacitor la relivre alors aussi en `appUrlOpen` (événement retenu).
  L'import était réappliqué (doublons, quantités additionnées deux fois).
  `handledLinks.ts` mémorise (Preferences, 50 dernières) l'empreinte des
  imports **traités** (appliqués, annulés ou refusés — pas un écran de
  confirmation jamais validé) ; un lien déjà traité livré **au lancement**
  (`getLaunchUrl`, ou `appUrlOpen` dans les 5 s qui suivent l'abonnement)
  est ignoré. Un lien reçu app déjà ouverte passe toujours : renvoyer
  volontairement le même import reste possible, sauf s'il relance l'app à
  froid (indiscernable d'un rejeu).
- Écritures via la file de sync (`useApplyImport.ts`) : marche hors ligne.
  Fusion = même nom + même unité (casse/accents ignorés), seulement avec un
  article non coché. Annuler = suppression douce des ajouts + restauration
  des lignes fusionnées ; si l'import avait créé la liste, elle est
  supprimée (douce, via la file).
- Mijote envoie ses ingrédients par ce lien (`sendToMago`, repo
  Karelisio/Mijote) : 100 % côté client, indépendant du backend.
- Réglage "Importer sans confirmer" : n'agit que si listes et types de liste
  sont chargés, sinon retombe sur l'écran de confirmation (pas de doublon de
  liste créé à l'aveugle).
- Plusieurs imports : **file** dans `ImportContext` (`pending` = le premier,
  `clearPending()` passe au suivant). Un import reçu pendant qu'un autre est
  affiché ou appliqué attend son tour (en-tête « N autre(s) en attente ») ;
  avant, il remplaçait l'écran en cours, ou restait invisible et jamais
  appliqué pendant un import sans confirmation (`ImportHost` relance son
  effet à la fin de chaque import automatique).

## Mise à jour in-app, barre d'état

- `useAppUpdate.ts` ne propose une release que si son tag est **plus
  récent** (`version.ts` : tags `v<package.json>-<n° de run CI>` comparés
  numériquement partie par partie, n° de build compris) — un simple `!==`
  proposait aussi une version plus ancienne. `ApkInstallerPlugin` pose des
  délais de connexion (15 s) et de lecture (30 s).
- Icônes de la barre d'état (`statusBar.ts`) : style selon le thème
  **effectif** (préférence de Réglages, sinon système), réappliqué à chaque
  changement de l'un ou de l'autre.

## Git

Cette branche (`claude/mago-shared-list-app-65gd2s`) est réutilisée d'une PR
à l'autre. Une fois une PR mergée (squash), l'historique local diverge de
`origin/main` de façon non-fast-forwardable. Ne pas faire `git checkout -B`
(souvent bloqué par le sandbox) : faire `git merge origin/main` (merge
normal, pas `--ff-only`) avant de continuer — le contenu étant identique,
ça se résout sans conflit.
