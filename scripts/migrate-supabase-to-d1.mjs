#!/usr/bin/env node
// Migration ponctuelle Supabase → D1 (à lancer en local, une fois).
//
//   SUPABASE_URL=https://xxx.supabase.co SUPABASE_SERVICE_ROLE_KEY=... \
//     node scripts/migrate-supabase-to-d1.mjs
//   cd worker && npx wrangler d1 execute mago-db --remote --file=../migration/supabase-export.sql
//
// Lit (lecture seule) lists, items, catégories, partnerships et les comptes
// via l'API REST/admin de Supabase, et génère migration/supabase-export.sql
// (gitignoré : données personnelles) : un seul foyer, un membre par compte
// Supabase (mêmes UUID, donc owner_id/added_by/listes privées conservés) et
// UN code de réclamation (7 jours) pour le premier téléphone (« Rejoindre »),
// rattaché au compte MIGRATION_EMAIL (sinon celui qui possède le plus de
// listes). Le deuxième téléphone saisit ensuite un code généré dans l'app
// (Réglages → Foyer → « Code pour l'autre personne ») : le Worker le rattache
// au membre importé qui n'a encore aucun appareil. Relançable tant qu'aucun
// téléphone n'est appairé (INSERT OR REPLACE, id de foyer dérivé des membres).
//
// N'écrit rien côté Supabase (le projet reste intact).

import { createHash, randomInt } from 'node:crypto';
import { mkdirSync, writeFileSync } from 'node:fs';

const url = (process.env.SUPABASE_URL ?? '').replace(/\/+$/, '');
const key = process.env.SUPABASE_SERVICE_ROLE_KEY ?? '';
if (!url || !key) {
  console.error('SUPABASE_URL et SUPABASE_SERVICE_ROLE_KEY doivent être définis (variables d’environnement locales).');
  process.exit(1);
}

const headers = { apikey: key, Authorization: `Bearer ${key}` };
const PAGE = 1000;
const CLAIM_TTL_MS = 7 * 24 * 60 * 60 * 1000;

async function fetchAll(table) {
  const rows = [];
  for (let offset = 0; ; offset += PAGE) {
    const res = await fetch(`${url}/rest/v1/${table}?select=*&order=id&limit=${PAGE}&offset=${offset}`, { headers });
    if (!res.ok) throw new Error(`${table} : HTTP ${res.status} ${await res.text()}`);
    const page = await res.json();
    rows.push(...page);
    if (page.length < PAGE) return rows;
  }
}

async function fetchUsers() {
  const users = [];
  for (let page = 1; ; page++) {
    const res = await fetch(`${url}/auth/v1/admin/users?page=${page}&per_page=${PAGE}`, { headers });
    if (!res.ok) throw new Error(`auth users : HTTP ${res.status} ${await res.text()}`);
    const body = await res.json();
    const batch = body.users ?? [];
    users.push(...batch);
    if (batch.length < PAGE) return users;
  }
}

function iso(value, fallback) {
  const date = new Date(value ?? fallback);
  if (Number.isNaN(date.getTime())) throw new Error(`Date invalide : ${value}`);
  return date.toISOString();
}

function sql(value) {
  if (value === null || value === undefined) return 'NULL';
  if (typeof value === 'boolean') return value ? '1' : '0';
  if (typeof value === 'number') {
    if (!Number.isFinite(value)) throw new Error(`Nombre invalide : ${value}`);
    return String(value);
  }
  return `'${String(value).replace(/'/g, "''")}'`;
}

function insert(table, row) {
  const cols = Object.keys(row);
  return `INSERT OR REPLACE INTO ${table} (${cols.join(', ')}) VALUES (${cols.map((c) => sql(row[c])).join(', ')});`;
}

function uuidFrom(text) {
  const h = createHash('sha256').update(text).digest('hex');
  return `${h.slice(0, 8)}-${h.slice(8, 12)}-4${h.slice(13, 16)}-a${h.slice(17, 20)}-${h.slice(20, 32)}`;
}

const [lists, items, listCategories, itemCategories, partnerships, users] = await Promise.all([
  fetchAll('lists'),
  fetchAll('items'),
  fetchAll('list_categories'),
  fetchAll('item_categories'),
  fetchAll('partnerships'),
  fetchUsers(),
]);

// Membres : tout compte référencé par les données ou le jumelage.
const memberIds = new Set();
for (const p of partnerships) memberIds.add(p.user_a).add(p.user_b);
for (const l of lists) memberIds.add(l.owner_id);
for (const i of items) memberIds.add(i.added_by).add(i.last_modified_by ?? i.added_by);
for (const c of [...listCategories, ...itemCategories]) memberIds.add(c.created_by);
memberIds.delete(null);
memberIds.delete(undefined);
if (memberIds.size === 0) for (const u of users) memberIds.add(u.id);
const members = [...memberIds].sort();
const emailOf = new Map(users.map((u) => [u.id, u.email ?? '(sans e-mail)']));

const now = new Date().toISOString();
const householdId = uuidFrom(`mago-household:${members.join(',')}`);
const out = [
  '-- Généré par scripts/migrate-supabase-to-d1.mjs — ne pas committer (données personnelles).',
  insert('households', { id: householdId, created_at: now }),
];
for (const id of members) out.push(insert('members', { id, household_id: householdId, created_at: now }));

for (const l of lists) {
  const updatedAt = iso(l.updated_at, l.created_at);
  out.push(
    insert('lists', {
      id: l.id,
      household_id: householdId,
      name: l.name,
      type: l.type ?? '',
      position: Number(l.position ?? 0),
      is_private: l.is_private === true,
      owner_id: l.owner_id,
      created_at: iso(l.created_at, now),
      updated_at: updatedAt,
      deleted_at: null,
      rev: 1,
    }),
  );
}

let softDeleted = 0;
for (const i of items) {
  const updatedAt = iso(i.updated_at, i.created_at);
  // Ancien retrait « soft » (is_relevant = false) → deleted_at.
  const deleted = i.is_relevant === false;
  if (deleted) softDeleted++;
  out.push(
    insert('items', {
      id: i.id,
      household_id: householdId,
      list_id: i.list_id,
      name: i.name,
      qty: i.qty === null || i.qty === undefined ? null : Number(i.qty),
      unit: i.unit ?? null,
      category: i.category ?? null,
      note: i.note ?? null,
      recipe_title: i.recipe_title ?? null,
      completed: i.completed === true,
      added_by: i.added_by,
      last_modified_by: i.last_modified_by ?? i.added_by,
      created_at: iso(i.created_at, now),
      updated_at: updatedAt,
      deleted_at: deleted ? updatedAt : null,
      rev: 1,
    }),
  );
}

for (const [table, rows] of [
  ['list_categories', listCategories],
  ['item_categories', itemCategories],
]) {
  for (const c of rows) {
    const createdAt = iso(c.created_at, now);
    out.push(
      insert(table, {
        id: c.id,
        household_id: householdId,
        name: c.name,
        created_by: c.created_by,
        created_at: createdAt,
        updated_at: iso(c.updated_at, createdAt),
        deleted_at: null,
        rev: 1,
      }),
    );
  }
}

out.push('UPDATE sync_state SET rev = MAX(rev, 1) WHERE id = 1;');

// Code de réclamation du premier téléphone.
const wanted = (process.env.MIGRATION_EMAIL ?? '').trim().toLowerCase();
const ownedLists = (id) => lists.filter((l) => l.owner_id === id).length;
const first =
  members.find((id) => wanted && (emailOf.get(id) ?? '').toLowerCase() === wanted) ??
  [...members].sort((a, b) => ownedLists(b) - ownedLists(a))[0];
if (wanted && (emailOf.get(first) ?? '').toLowerCase() !== wanted) {
  console.error(`MIGRATION_EMAIL ${wanted} ne correspond à aucun membre.`);
  process.exit(1);
}
out.push(`DELETE FROM pairing_codes WHERE household_id = ${sql(householdId)};`);
const expiresAt = Date.now() + CLAIM_TTL_MS;
const code = String(randomInt(0, 1_000_000)).padStart(6, '0');
out.push(insert('pairing_codes', { code, household_id: householdId, member_id: first, expires_at: expiresAt }));

mkdirSync('migration', { recursive: true });
writeFileSync('migration/supabase-export.sql', `${out.join('\n')}\n`);

console.log(`Foyer ${householdId}`);
console.log(`${members.length} membre(s), ${lists.length} liste(s), ${items.length} article(s) dont ${softDeleted} retiré(s),`);
console.log(`${listCategories.length} type(s) de liste, ${itemCategories.length} catégorie(s) d’article.`);
console.log('\nFichier : migration/supabase-export.sql');
console.log('Import  : cd worker && npx wrangler d1 execute mago-db --remote --file=../migration/supabase-export.sql\n');
console.log(`Code du premier téléphone (${emailOf.get(first) ?? first}) : ${code}`);
console.log(`Valable jusqu’au ${new Date(expiresAt).toLocaleString('fr-FR')}, une seule fois.`);
console.log('\n1. Ce téléphone : Mago → « Rejoindre un foyer » → ce code.');
console.log('2. Puis Réglages → Foyer → « Code pour l’autre personne », à saisir sur le deuxième téléphone.');
