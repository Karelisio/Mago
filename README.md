# Mago

Appli Android de listes partagées (courses, bricolage, cadeaux…) pour un foyer : ce que l'un·e ajoute ou coche apparaît en quelques secondes sur le téléphone de l'autre, même hors ligne au moment de la modification, et jusque sur le widget de l'écran d'accueil.

## Fonctionnalités

- **Foyer sans compte ni e-mail** : un téléphone crée le foyer, l'autre saisit un code à 6 chiffres (Réglages → Foyer). Un code « pour un autre de mes téléphones » rattache un second appareil à la même personne.
- **Listes partagées ou privées**, groupées par type et réordonnables ; types de listes et catégories d'articles gérés dans Réglages (toujours facultatifs).
- **Hors ligne d'abord** : tout est stocké sur le téléphone ; les modifications partent dès que le réseau revient, même appli fermée.
- **Synchro instantanée** : push FCM silencieux après chaque modification de l'autre appareil, plus un passage toutes les 60 s quand l'appli est ouverte.
- **Material You / Material 3 Expressive** : couleurs dynamiques (Android 12+), thème clair/sombre/système, animations (coches, transitions, compteurs, formes).
- **Widget** (Jetpack Glance) : la liste choisie dans Réglages, cases à cocher qui fonctionnent appli fermée.
- **Import externe** `mago://import` (ex. ingrédients envoyés par l'appli Mijote) : écran de confirmation (ou réglage « Importer sans confirmer »), fusion des quantités, annulation, file d’imports, anti-rejeu du lien de lancement.
- **Mise à jour in-app** depuis les releases GitHub, sans store.

## Architecture

```
app/        appli Android native (Kotlin, Jetpack Compose, Room, WorkManager, Glance, OkHttp)
worker/     Worker Cloudflare (API REST) + base D1 mago-db + envoi des push FCM (API HTTP v1)
```

- **Appli** : base Room locale + file de sync ordonnée ; `POST /sync` envoie la file par lots de 100 et récupère les changements du foyer depuis un curseur. DI manuelle (`AppContainer`).
- **Worker** : appairage (`/pair/*`), sync en last-write-wins sur `updated_at`, contrôle d'accès (listes privées, champs figés), puis push data `{type:"sync"}` aux autres appareils du foyer.
- Détails, contrat de sync et pièges connus : [`CLAUDE.md`](CLAUDE.md).

## Build local

Prérequis : JDK 17, SDK Android avec la plateforme `android-37.2` (`sdkmanager "platforms;android-37.2"`).

```bash
export ANDROID_HOME=$HOME/android-sdk
./gradlew assembleDebug                      # APK de debug
./gradlew lint testDebugUnitTest             # lint + tests JVM
./gradlew assembleRelease                    # signé seulement si ANDROID_KEYSTORE_FILE, ANDROID_KEYSTORE_PASSWORD,
                                             # ANDROID_KEY_ALIAS et ANDROID_KEY_PASSWORD sont définis
```

Sans `app/google-services.json` (gitignored), l'appli se construit mais sans push FCM. L'URL du Worker est `BuildConfig.API_URL` (`app/build.gradle.kts`).

Worker :

```bash
cd worker && npm ci
npm test                                          # tests
npx wrangler d1 migrations apply mago-db --local  # base D1 locale
npm run dev                                       # http://127.0.0.1:8787
```

## CI et releases

- `.github/workflows/android-release.yml` (push et PR sur `main`) : build release signé, lint, tests, APK en artefact. Sur `main`, si le tag `v<VERSION>` n'existe pas encore, publie une release GitHub « latest » avec `app-release.apk` et la section `## [<VERSION>]` de `CHANGELOG.md` comme notes.
- Version : `versionName` = fichier `VERSION`, `versionCode` = numéro de run CI. Pour publier : monter `VERSION` et ajouter la section correspondante au `CHANGELOG.md`.
- `.github/workflows/worker-deploy.yml` (changement dans `worker/`) : typecheck + tests, puis sur `main` migrations D1, déploiement et secret FCM du Worker.

### Secrets GitHub

| Secret | Usage |
| --- | --- |
| `ANDROID_KEYSTORE_BASE64` | keystore de signature (base64) |
| `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD` | signature de l'APK release |
| `GOOGLE_SERVICES_JSON` | `google-services.json` Firebase en base64 (FCM) |
| `CLOUDFLARE_API_TOKEN` | déploiement du Worker |
| `CLOUDFLARE_ACCOUNT_ID` | facultatif (jeton donnant accès à plusieurs comptes) |
| `FCM_SERVICE_ACCOUNT` | JSON du compte de service Firebase, recopié en secret du Worker |

Les secrets s'ajoutent dans GitHub → Settings → Secrets (ou `npx wrangler secret put FCM_SERVICE_ACCOUNT` dans `worker/`), jamais dans le dépôt.

## Migration depuis l'appli Capacitor

L'appli native garde le même `applicationId` (`com.karelisio.mago`) et doit être signée avec la même clé : elle s'installe par-dessus l'ancienne version (proposée par sa mise à jour in-app, le tag `v1.0.0` étant plus récent que les anciens `v0.x.y-N`). Au premier lancement, elle reprend une seule fois l'appairage (`mago_device_v1`) et les modifications encore en attente (`mago_sync_queue_v1`) depuis les Preferences Capacitor, puis les supprime ; les listes sont rechargées depuis le Worker. Aucun nouvel appairage n'est nécessaire.

## Lien d'import `mago://import`

```
mago://import?data=<base64url du JSON>      (ou mago://import/<base64url du JSON>)
```

```json
{
  "version": 1,
  "source": "Mijote",
  "listName": "Courses",
  "items": [
    { "name": "Tomates", "quantity": 3, "unit": null, "category": "Légumes", "note": null, "recipeTitle": "Ratatouille" }
  ]
}
```

`version` (1), `source` et `items` (1 à 300) sont obligatoires ; `listName`, `quantity` (nombre > 0), `unit`, `category`, `note` et `recipeTitle` sont facultatifs. Un contenu invalide est refusé avec un message. Sans liste de ce nom, Mago propose de la créer. Un article est fusionné avec un article non coché de même nom et même unité (casse et accents ignorés). Un lien déjà traité n'est pas réappliqué si Android le rejoue au relancement de l'appli.

## Choix et points ambigus

Décisions prises pendant la réécriture native :

- **compileSdk 37.2 / targetSdk 36** : Compose 1.13 / material3 1.5 (API Expressive) exigent compileSdk 37.2 ; le comportement d'exécution reste celui d'Android 16.
- **Anti-rejeu des imports** : empreintes SHA-256 au lieu du cyrb53 de l'ancienne appli ; celles de l'ancienne appli ne sont pas reprises (un lien de lancement juste avant la mise à jour pourrait donc être reproposé une fois).
- **Nouvelle liste créée par un import** : type par défaut = dernier type utilisé, sinon aucun.
- **Annuler une fusion d'import** restaure la quantité d'origine mais conserve une coche faite entre-temps.
- **Widget** : suit le thème du système (pas celui choisi dans l'appli) et n'affiche que les articles non cochés.
- **Réglages** sur un écran unique, par sections.
- **Mises à jour in-app** : sur Android 12+, les mises à jour suivantes s'installent sans confirmation une fois Mago installeur de l'appli.
- **`allowBackup=false`** : le jeton d'appareil n'est jamais cloné sur un autre téléphone par la sauvegarde Android.
- **Push** : l'aperçu `snapshot` envoyé par le Worker est ignoré ; un push déclenche une sync, Room alimente le widget.
- **Release v1.0.0** publiée au merge sur `main`.
