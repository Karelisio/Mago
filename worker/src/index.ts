import { isStaleToken, parseServiceAccount, sendFcmData } from './fcm';
import { buildSyncData, type SnapshotItem } from './snapshot';
import {
  planChange,
  toApiRow,
  upsertSql,
  upsertValues,
  TABLES,
  type Change,
  type ChangeResult,
  type DbRow,
  type ListAccess,
  type SyncCtx,
  type Table,
} from './sync';

export interface Env {
  DB: D1Database;
  FCM_SERVICE_ACCOUNT?: string;
}

interface Device {
  id: string;
  member_id: string;
  household_id: string;
}

const CODE_TTL_MS = 10 * 60 * 1000;
const PAIR_WINDOW_MS = 10 * 60 * 1000;
const PAIR_MAX_FAILURES = 10;
const MAX_CHANGES = 200;
// Listes dont l'aperçu part dans un même push (un lot touche presque
// toujours une seule liste).
const MAX_PUSHED_LISTS = 3;

const CORS = {
  'Access-Control-Allow-Origin': '*',
  'Access-Control-Allow-Methods': 'GET, POST, PUT, DELETE, OPTIONS',
  'Access-Control-Allow-Headers': 'Authorization, Content-Type',
  'Access-Control-Max-Age': '86400',
};

class HttpError extends Error {
  constructor(
    public status: number,
    message: string,
  ) {
    super(message);
  }
}

function json(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json', ...CORS } });
}

async function readJson(req: Request): Promise<Record<string, unknown>> {
  try {
    const body = await req.json();
    return body && typeof body === 'object' ? (body as Record<string, unknown>) : {};
  } catch {
    return {};
  }
}

async function sha256Hex(value: string): Promise<string> {
  const digest = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(value));
  return [...new Uint8Array(digest)].map((b) => b.toString(16).padStart(2, '0')).join('');
}

function randomToken(): string {
  const bytes = crypto.getRandomValues(new Uint8Array(32));
  let bin = '';
  for (const b of bytes) bin += String.fromCharCode(b);
  return btoa(bin).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

function randomCode(): string {
  const [n] = crypto.getRandomValues(new Uint32Array(1));
  return String(n % 1_000_000).padStart(6, '0');
}

async function authenticate(req: Request, env: Env): Promise<Device> {
  const match = /^Bearer (.+)$/.exec(req.headers.get('Authorization') ?? '');
  if (!match) throw new HttpError(401, 'Jeton manquant');
  const device = await env.DB.prepare('SELECT id, member_id, household_id FROM devices WHERE token_hash = ?')
    .bind(await sha256Hex(match[1]))
    .first<Device>();
  if (!device) throw new HttpError(401, 'Appareil inconnu');
  return device;
}

// Nouvel appareil rattaché à un membre : renvoie le jeton (en clair une
// seule fois, seul son hash est stocké).
async function newDeviceStatement(env: Env, memberId: string, householdId: string, now: string) {
  const token = randomToken();
  const stmt = env.DB.prepare(
    'INSERT INTO devices (id, member_id, household_id, token_hash, created_at) VALUES (?, ?, ?, ?, ?)',
  ).bind(crypto.randomUUID(), memberId, householdId, await sha256Hex(token), now);
  return { token, stmt };
}

async function pairCreate(env: Env): Promise<Response> {
  const now = new Date().toISOString();
  const householdId = crypto.randomUUID();
  const memberId = crypto.randomUUID();
  const device = await newDeviceStatement(env, memberId, householdId, now);
  await env.DB.batch([
    env.DB.prepare('INSERT INTO households (id, created_at) VALUES (?, ?)').bind(householdId, now),
    env.DB.prepare('INSERT INTO members (id, household_id, created_at) VALUES (?, ?, ?)').bind(memberId, householdId, now),
    device.stmt,
  ]);
  return json({ token: device.token, member_id: memberId, household_id: householdId });
}

async function pairCode(req: Request, env: Env): Promise<Response> {
  const device = await authenticate(req, env);
  const body = await readJson(req);
  const memberId = body.for_me === true ? device.member_id : null;
  const expiresAt = Date.now() + CODE_TTL_MS;
  await env.DB.prepare('DELETE FROM pairing_codes WHERE expires_at < ?').bind(Date.now()).run();
  for (let attempt = 0; attempt < 5; attempt++) {
    const code = randomCode();
    try {
      await env.DB.prepare('INSERT INTO pairing_codes (code, household_id, member_id, expires_at) VALUES (?, ?, ?, ?)')
        .bind(code, device.household_id, memberId, expiresAt)
        .run();
      return json({ code, expires_at: expiresAt });
    } catch {
      // Code déjà pris (rarissime) : on en tire un autre.
    }
  }
  throw new HttpError(503, 'Impossible de générer un code, réessaie');
}

async function pairJoin(req: Request, env: Env): Promise<Response> {
  const ip = req.headers.get('CF-Connecting-IP') ?? 'inconnue';
  const nowMs = Date.now();
  await env.DB.prepare('DELETE FROM pair_attempts WHERE at < ?').bind(nowMs - PAIR_WINDOW_MS).run();
  const failures = await env.DB.prepare('SELECT COUNT(*) AS n FROM pair_attempts WHERE ip = ?').bind(ip).first<{ n: number }>();
  if ((failures?.n ?? 0) >= PAIR_MAX_FAILURES) throw new HttpError(429, 'Trop d’essais, réessaie dans 10 minutes');

  const body = await readJson(req);
  const code = typeof body.code === 'string' ? body.code.trim() : '';
  const row = /^\d{6}$/.test(code)
    ? await env.DB.prepare('SELECT household_id, member_id FROM pairing_codes WHERE code = ? AND expires_at > ?')
        .bind(code, nowMs)
        .first<{ household_id: string; member_id: string | null }>()
    : null;
  if (!row) {
    await env.DB.prepare('INSERT INTO pair_attempts (ip, at) VALUES (?, ?)').bind(ip, nowMs).run();
    throw new HttpError(404, 'Code invalide ou expiré');
  }

  // Code « pour l'autre personne » : rattaché au membre du foyer qui n'a
  // encore aucun appareil s'il y en a un (membre importé de Supabase pas
  // encore réclamé : il retrouve ses listes privées et son historique),
  // sinon nouveau membre.
  const unclaimed = row.member_id
    ? null
    : await env.DB.prepare(
        'SELECT m.id FROM members m WHERE m.household_id = ? ' +
          'AND NOT EXISTS (SELECT 1 FROM devices d WHERE d.member_id = m.id) ORDER BY m.created_at, m.id LIMIT 1',
      )
        .bind(row.household_id)
        .first<{ id: string }>();
  const existingMember = row.member_id ?? unclaimed?.id ?? null;

  const now = new Date().toISOString();
  const memberId = existingMember ?? crypto.randomUUID();
  const device = await newDeviceStatement(env, memberId, row.household_id, now);
  const statements = [
    env.DB.prepare('DELETE FROM pairing_codes WHERE code = ?').bind(code),
    device.stmt,
  ];
  if (!existingMember) {
    statements.unshift(
      env.DB.prepare('INSERT INTO members (id, household_id, created_at) VALUES (?, ?, ?)').bind(memberId, row.household_id, now),
    );
  }
  await env.DB.batch(statements);
  return json({ token: device.token, member_id: memberId, household_id: row.household_id });
}

async function me(req: Request, env: Env): Promise<Response> {
  const device = await authenticate(req, env);
  const [members, devices] = await env.DB.batch<{ n: number }>([
    env.DB.prepare('SELECT COUNT(*) AS n FROM members WHERE household_id = ?').bind(device.household_id),
    env.DB.prepare('SELECT COUNT(*) AS n FROM devices WHERE household_id = ?').bind(device.household_id),
  ]);
  return json({
    member_id: device.member_id,
    household_id: device.household_id,
    members: members.results[0]?.n ?? 0,
    devices: devices.results[0]?.n ?? 0,
  });
}

async function putFcm(req: Request, env: Env): Promise<Response> {
  const device = await authenticate(req, env);
  const body = await readJson(req);
  const token = body.fcm_token;
  if (typeof token !== 'string' || token.length === 0 || token.length > 4096) throw new HttpError(400, 'fcm_token invalide');
  // Un même jeton FCM ne vit que sur un appareil (réinstallation, nouvel
  // appairage) : sinon le téléphone recevrait les push en double.
  await env.DB.batch([
    env.DB.prepare('UPDATE devices SET fcm_token = NULL WHERE fcm_token = ? AND id != ?').bind(token, device.id),
    env.DB.prepare('UPDATE devices SET fcm_token = ?, last_seen_at = ? WHERE id = ?').bind(token, new Date().toISOString(), device.id),
  ]);
  return json({ ok: true });
}

async function deleteDevice(req: Request, env: Env): Promise<Response> {
  const device = await authenticate(req, env);
  await env.DB.prepare('DELETE FROM devices WHERE id = ?').bind(device.id).run();
  return json({ ok: true });
}

async function sync(req: Request, env: Env, ctx: ExecutionContext): Promise<Response> {
  const device = await authenticate(req, env);
  const body = await readJson(req);
  const since = typeof body.since === 'number' && Number.isInteger(body.since) && body.since >= 0 ? body.since : 0;
  const changes = Array.isArray(body.changes) ? (body.changes as Change[]) : [];
  if (changes.length > MAX_CHANGES) throw new HttpError(413, `Trop de modifications (max ${MAX_CHANGES})`);

  // --- Push : écritures du lot ---
  const listRows = await env.DB.prepare('SELECT id, owner_id, is_private, deleted_at FROM lists WHERE household_id = ?')
    .bind(device.household_id)
    .all<{ id: string; owner_id: string; is_private: number; deleted_at: string | null }>();
  const lists = new Map<string, ListAccess>(
    listRows.results.map((l) => [l.id, { owner_id: l.owner_id, is_private: l.is_private === 1, deleted: l.deleted_at !== null }]),
  );
  const syncCtx: SyncCtx = { householdId: device.household_id, memberId: device.member_id, now: new Date().toISOString(), lists };

  const existingRows: (DbRow | null)[] = [];
  if (changes.length > 0) {
    const lookups = await env.DB.batch<DbRow>(
      changes.map((c) =>
        TABLES.includes(c?.table as Table)
          ? env.DB.prepare(`SELECT * FROM ${c.table} WHERE id = ?`).bind(String((c.row as { id?: unknown })?.id ?? ''))
          : env.DB.prepare('SELECT NULL AS id WHERE 0'),
      ),
    );
    for (const lookup of lookups) existingRows.push(lookup.results[0] ?? null);
  }

  const results: ChangeResult[] = [];
  const reasons: (string | null)[] = [];
  const conflicts: { table: Table; id: string }[] = [];
  const writes: D1PreparedStatement[] = [];
  const touchedLists = new Set<string>();
  let categoriesChanged = false;
  changes.forEach((change, i) => {
    const plan = planChange(change, existingRows[i], syncCtx);
    results.push(plan.result);
    reasons.push(plan.result === 'ok' ? null : plan.reason);
    if (plan.result !== 'ok') {
      if (plan.table && plan.id) conflicts.push({ table: plan.table, id: plan.id });
      console.warn('Sync : écriture refusée', { result: plan.result, table: plan.table, id: plan.id, reason: plan.reason });
      return;
    }
    writes.push(env.DB.prepare(upsertSql(plan.table)).bind(...upsertValues(plan.table, plan.row)));
    if (plan.table === 'lists') touchedLists.add(plan.row.id);
    else if (plan.table === 'items') touchedLists.add(plan.row.list_id as string);
    else categoriesChanged = true;
  });
  if (writes.length > 0) {
    await env.DB.batch([env.DB.prepare('UPDATE sync_state SET rev = rev + 1 WHERE id = 1'), ...writes]);
  }

  // --- Pull : tout ce qui a changé depuis `since` (curseur lu en premier :
  // une ligne écrite pendant la lecture repartira au prochain pull) ---
  const onlyLive = since === 0 ? ' AND deleted_at IS NULL' : '';
  const hh = device.household_id;
  const pulled = await env.DB.batch<Record<string, unknown>>([
    env.DB.prepare('SELECT rev FROM sync_state WHERE id = 1'),
    env.DB.prepare(
      `SELECT * FROM lists WHERE household_id = ? AND rev > ? AND (is_private = 0 OR owner_id = ?)${onlyLive}`,
    ).bind(hh, since, device.member_id),
    env.DB.prepare(
      `SELECT i.* FROM items i JOIN lists l ON l.id = i.list_id WHERE i.household_id = ? AND i.rev > ? ` +
        `AND (l.is_private = 0 OR l.owner_id = ?)${since === 0 ? ' AND i.deleted_at IS NULL AND l.deleted_at IS NULL' : ''}`,
    ).bind(hh, since, device.member_id),
    env.DB.prepare(`SELECT * FROM list_categories WHERE household_id = ? AND rev > ?${onlyLive}`).bind(hh, since),
    env.DB.prepare(`SELECT * FROM item_categories WHERE household_id = ? AND rev > ?${onlyLive}`).bind(hh, since),
  ]);
  const cursor = Number(pulled[0].results[0]?.rev ?? since);
  const rows: Record<Table, Record<string, unknown>[]> = {
    lists: pulled[1].results.map(toApiRow),
    items: pulled[2].results.map(toApiRow),
    list_categories: pulled[3].results.map(toApiRow),
    item_categories: pulled[4].results.map(toApiRow),
  };

  // Écritures refusées : version serveur actuelle (si visible), pour que
  // l'appareil abandonne sa version locale même si son curseur a déjà passé
  // cette ligne.
  const conflictRows: Record<Table, Record<string, unknown>[]> = { lists: [], items: [], list_categories: [], item_categories: [] };
  conflicts.forEach(({ table, id }) => {
    const index = changes.findIndex((c) => c?.table === table && (c.row as { id?: unknown })?.id === id);
    const existing = index === -1 ? null : existingRows[index];
    if (!existing || existing.household_id !== hh) return;
    if (table === 'lists' && Number(existing.is_private) === 1 && existing.owner_id !== device.member_id) return;
    if (table === 'items') {
      const list = lists.get(existing.list_id as string);
      if (list?.is_private && list.owner_id !== device.member_id) return;
    }
    conflictRows[table].push(toApiRow(existing));
  });

  if (touchedLists.size > 0 || categoriesChanged) {
    ctx.waitUntil(notifyHousehold(env, device, [...touchedLists], categoriesChanged).catch((err) => console.error('Push échoué', err)));
  }

  return json({ results, reasons, rows, conflicts: conflictRows, cursor });
}

// Push data {type:"sync"} (+ aperçu du widget pour chaque liste visible
// modifiée) aux autres appareils du foyer.
async function notifyHousehold(env: Env, sender: Device, listIds: string[], categoriesChanged: boolean) {
  const sa = parseServiceAccount(env.FCM_SERVICE_ACCOUNT);
  if (!sa) return;
  const targets = await env.DB.prepare(
    'SELECT id, member_id, fcm_token FROM devices WHERE household_id = ? AND id != ? AND fcm_token IS NOT NULL',
  )
    .bind(sender.household_id, sender.id)
    .all<{ id: string; member_id: string; fcm_token: string }>();
  if (targets.results.length === 0) return;

  const ids = listIds.slice(0, MAX_PUSHED_LISTS);
  const listInfo = new Map<string, { id: string; name: string; is_private: number; owner_id: string; deleted_at: string | null }>();
  const itemsByList = new Map<string, SnapshotItem[]>();
  if (ids.length > 0) {
    const queries = await env.DB.batch<Record<string, unknown>>([
      env.DB.prepare(
        `SELECT id, name, is_private, owner_id, deleted_at FROM lists WHERE household_id = ? AND id IN (${ids.map(() => '?').join(', ')})`,
      ).bind(sender.household_id, ...ids),
      ...ids.map((id) =>
        env.DB.prepare(
          'SELECT id, list_id, name, qty, unit, completed FROM items WHERE list_id = ? AND deleted_at IS NULL ' +
            'ORDER BY category IS NULL, category COLLATE NOCASE, name COLLATE NOCASE',
        ).bind(id),
      ),
    ]);
    for (const l of queries[0].results) listInfo.set(l.id as string, l as never);
    ids.forEach((id, i) => {
      itemsByList.set(
        id,
        queries[i + 1].results.map((r) => ({
          id: r.id as string,
          list_id: r.list_id as string,
          name: r.name as string,
          qty: (r.qty as number | null) ?? null,
          unit: (r.unit as string | null) ?? null,
          completed: Number(r.completed) === 1,
        })),
      );
    });
  }

  const stale: string[] = [];
  for (const target of targets.results) {
    const visible = [...listInfo.values()].filter((l) => l.is_private === 0 || l.owner_id === target.member_id);
    if (visible.length === 0 && !categoriesChanged) continue;
    const messages = visible
      .filter((l) => l.deleted_at === null)
      .map((l) => ({ key: l.id, data: buildSyncData(l, itemsByList.get(l.id) ?? [], target.member_id) }));
    if (messages.length === 0) messages.push({ key: 'mago-sync', data: { type: 'sync' } });
    for (const { key, data } of messages) {
      const result = await sendFcmData(sa, target.fcm_token, data, key);
      if (result.ok) continue;
      console.error('Envoi FCM échoué', { deviceId: target.id, status: result.status, errorCode: result.errorCode });
      if (isStaleToken(result)) {
        stale.push(target.id);
        break;
      }
    }
  }
  if (stale.length > 0) {
    await env.DB.batch(stale.map((id) => env.DB.prepare('UPDATE devices SET fcm_token = NULL WHERE id = ?').bind(id)));
  }
}

export default {
  async fetch(req: Request, env: Env, ctx: ExecutionContext): Promise<Response> {
    if (req.method === 'OPTIONS') return new Response(null, { status: 204, headers: CORS });
    const { pathname } = new URL(req.url);
    const route = `${req.method} ${pathname}`;
    try {
      switch (route) {
        case 'POST /pair/create':
          return await pairCreate(env);
        case 'POST /pair/code':
          return await pairCode(req, env);
        case 'POST /pair/join':
          return await pairJoin(req, env);
        case 'GET /me':
          return await me(req, env);
        case 'POST /sync':
          return await sync(req, env, ctx);
        case 'PUT /device/fcm':
          return await putFcm(req, env);
        case 'DELETE /device':
          return await deleteDevice(req, env);
        case 'GET /':
          return json({ ok: true, service: 'mago-api' });
        default:
          return json({ error: 'Route inconnue' }, 404);
      }
    } catch (err) {
      if (err instanceof HttpError) return json({ error: err.message }, err.status);
      console.error('Erreur interne', err);
      return json({ error: 'Erreur interne' }, 500);
    }
  },
} satisfies ExportedHandler<Env>;
