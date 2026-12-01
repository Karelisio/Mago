import { readFileSync, writeFileSync, existsSync } from 'node:fs';
import { assertIncludes, fail, replaceOrFail } from './lib/patch-utils.mjs';

const manifestPath = 'android/app/src/main/AndroidManifest.xml';

// Chaque deep link est injecté indépendamment (idempotent) dans l'activité
// principale : les imports externes (mago://import, voir
// src/lib/externalImport.ts — Mijote), reçus côté JS via @capacitor/app
// (appUrlOpen / getLaunchUrl). L'ancien retour du lien magique Supabase
// (com.karelisio.mago://login-callback) n'existe plus : appairage par code.
const deepLinks = [{ scheme: 'mago', host: 'import' }];

if (!existsSync(manifestPath)) {
  fail(`${manifestPath} introuvable — lance "npx cap add android" avant ce script.`);
}

let content = readFileSync(manifestPath, 'utf8');

for (const { scheme, host } of deepLinks) {
  const dataTag = `<data android:scheme="${scheme}" android:host="${host}" />`;
  if (content.includes(dataTag)) {
    console.log(`Deep link ${scheme}://${host} déjà présent, rien à faire.`);
    continue;
  }

  const filter = `            <intent-filter>
                <action android:name="android.intent.action.VIEW" />
                <category android:name="android.intent.category.DEFAULT" />
                <category android:name="android.intent.category.BROWSABLE" />
                ${dataTag}
            </intent-filter>

`;
  content = replaceOrFail(
    content,
    /(\s*)<\/activity>/,
    `\n${filter}$1</activity>`,
    `AndroidManifest.xml (deep link ${scheme}://${host})`,
  );
  console.log(`Intent-filter de deep link (${scheme}://${host}) injecté dans AndroidManifest.xml`);
}

for (const { scheme, host } of deepLinks) {
  assertIncludes(content, `<data android:scheme="${scheme}" android:host="${host}" />`, 'AndroidManifest.xml');
}
writeFileSync(manifestPath, content);
