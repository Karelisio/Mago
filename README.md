# Mago

Application de listes partagées (courses, DIY, cadeaux…) pour un couple, avec synchronisation quasi instantanée (push FCM), mode hors-ligne, et un widget Android qui se met à jour tout seul quand l'un·e des deux modifie une liste — même app fermée.

## Stack

- **App** : React + TypeScript + Vite, empaquetée en app Android native via [Capacitor](https://capacitorjs.com/).
- **Backend** : [Cloudflare Worker](https://developers.cloudflare.com/workers/) + base [D1](https://developers.cloudflare.com/d1/) `mago-db` (`worker/`), API REST : appairage, sync (push des modifications + pull depuis un curseur, last-write-wins), jeton FCM.
- **Push** : Firebase Cloud Messaging (FCM, API HTTP v1) : message data silencieux `{type:"sync"}` (+ aperçu du widget) envoyé par le Worker aux autres appareils du foyer après chaque écriture.
- **CI/CD** : GitHub Actions — build + signature de l'APK à chaque push sur `main` (GitHub Release) ; déploiement du Worker quand `worker/` change.

## Fonctionnalités

- Foyer sans compte ni e-mail : un téléphone crée le foyer, l'autre saisit un code à 6 chiffres (Réglages → Foyer). Toutes les listes sont partagées, sauf les listes privées.
- Cache local : affichage immédiat au lancement, puis synchronisation en arrière-plan.
- Catégories de listes et d'articles gérées à la volée (Réglages), pas de valeurs figées.
- Mode hors-ligne : les modifications faites sans réseau sont mises en attente et synchronisées automatiquement au retour de la connexion.
- Couleurs Material You dynamiques (Android 12+), dérivées du fond d'écran.
- Widget écran d'accueil affichant la liste la plus ancienne, avec cases à cocher fonctionnelles (cocher depuis le widget fonctionne même app fermée, voir `CLAUDE.md`).
- Mise à jour de l'app directement depuis l'app (téléchargement + installation de l'APK, sans passer par un store).
- Import d'articles depuis une autre app via deep link `mago://import` (voir ci-dessous), avec écran de confirmation, fusion des quantités et annulation.

## Import externe (`mago://import`)

Une autre app (ex. une app de recettes) peut envoyer des articles à Mago en ouvrant :

```
mago://import?data=<base64url du JSON>
```

```json
{
  "version": 1,
  "source": "Mes Recettes",
  "listName": "Courses",
  "items": [
    { "name": "Tomates", "quantity": 3, "unit": null, "category": "Légumes", "note": null, "recipeTitle": "Ratatouille" }
  ]
}
```

`version` (1), `source` et `items` (1 à 300) sont obligatoires ; `listName`, `quantity` (nombre > 0), `unit`, `category`, `note` et `recipeTitle` sont optionnels. Un payload invalide est refusé avec un message. Sans `listName` existant, Mago propose de créer la liste. Pour construire un lien : `buildImportUrl(payload)` dans `src/lib/externalImport.ts`.

## Démarrage

```bash
npm install
cp .env.example .env   # VITE_API_URL=http://127.0.0.1:8787 pour le Worker local
npm run dev            # app web (utile pour itérer sur l'UI, le natif ne s'y active pas)
npm test               # tests unitaires (vitest)

cd worker && npm install
npx wrangler d1 migrations apply mago-db --local
npm run dev            # Worker + D1 locale sur http://127.0.0.1:8787
npm test               # tests du Worker
```

### Variables d'environnement

| Variable | Description |
| --- | --- |
| `VITE_API_URL` | URL du Worker (`https://mago-api.<compte>.workers.dev`) |
| `VITE_APP_VERSION` | Injectée par la CI (tag de la release), sert à détecter les mises à jour |

### Build Android local

```bash
npm run build
npx cap add android        # régénère android/ (gitignored) à partir du template Capacitor
node scripts/copy-android-templates.mjs   # réapplique tout le natif custom — voir CLAUDE.md
node scripts/patch-android-deeplink.mjs
node scripts/patch-android-manifest-extra.mjs
node scripts/patch-android-widget-manifest.mjs
node scripts/patch-android-signing.mjs     # nécessite android/keystore.properties en local
```

Sans SDK Android dans l'environnement de dev, seule la structure des fichiers générés peut être vérifiée localement (voir `CLAUDE.md`) — la compilation réelle se fait en CI.

### Secrets nécessaires (GitHub Actions)

- `CLOUDFLARE_API_TOKEN` (déploiement du Worker ; sert aussi à déduire l'URL du Worker pour l'APK) — `CLOUDFLARE_ACCOUNT_ID` facultatif (jeton à plusieurs comptes)
- `FCM_SERVICE_ACCOUNT` : JSON du compte de service Firebase, recopié en secret du Worker par `worker-deploy.yml`
- `VITE_API_URL` facultatif (sinon `https://mago-api.<sous-domaine>.workers.dev`)
- `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD` (signature APK)
- `GOOGLE_SERVICES_JSON` (base64 du fichier Firebase, pour FCM)

### Secret du Worker

- `FCM_SERVICE_ACCOUNT` : JSON complet du compte de service Firebase, posé par la CI depuis le secret GitHub du même nom (ou `npx wrangler secret put FCM_SERVICE_ACCOUNT` dans `worker/`), jamais dans le repo.

### Migration depuis Supabase (une fois)

`scripts/migrate-supabase-to-d1.mjs` exporte les données Supabase (lecture seule, `SUPABASE_URL` + `SUPABASE_SERVICE_ROLE_KEY` en variables locales) vers `migration/supabase-export.sql` (gitignoré), à importer avec `wrangler d1 execute mago-db --remote --file=…`. Il affiche un seul code, pour le premier téléphone (« Rejoindre un foyer ») ; le second saisit ensuite un code généré dans l'app (Réglages → Foyer), et retrouve ses listes, privées comprises.

## Structure du projet

```
src/                    app React (pages, hooks, contexts)
android-templates/      fichiers natifs Android custom (plugins Capacitor, widget, service FCM)
scripts/                scripts Node réappliqués après chaque régénération de android/
worker/                 Worker Cloudflare (API, sync, push FCM) + migrations D1
```

Voir `CLAUDE.md` pour les détails d'architecture et les pièges déjà rencontrés.
