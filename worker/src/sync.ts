// Logique pure de la sync (aucun accès D1 ici, testée par test/sync.test.ts) :
// validation/normalisation d'une écriture envoyée par un appareil, règles
// d'accès (foyer, listes privées, champs figés) et arbitrage last-write-wins.

export type Table = 'lists' | 'items' | 'list_categories' | 'item_categories';
export const TABLES: readonly Table[] = ['lists', 'items', 'list_categories', 'item_categories'];

type ColumnKind = 'id' | 'text' | 'nullableText' | 'int' | 'bool' | 'nullableNumber' | 'iso' | 'nullableIso';

const SPECS: Record<Table, Record<string, ColumnKind>> = {
  lists: {
    id: 'id',
    name: 'text',
    type: 'text',
    position: 'int',
    is_private: 'bool',
    owner_id: 'id',
    created_at: 'iso',
    updated_at: 'iso',
    deleted_at: 'nullableIso',
  },
  items: {
    id: 'id',
    list_id: 'id',
    name: 'text',
    qty: 'nullableNumber',
    unit: 'nullableText',
    category: 'nullableText',
    note: 'nullableText',
    recipe_title: 'nullableText',
    completed: 'bool',
    added_by: 'id',
    last_modified_by: 'id',
    created_at: 'iso',
    updated_at: 'iso',
    deleted_at: 'nullableIso',
  },
  list_categories: {
    id: 'id',
    name: 'text',
    created_by: 'id',
    created_at: 'iso',
    updated_at: 'iso',
    deleted_at: 'nullableIso',
  },
  item_categories: {
    id: 'id',
    name: 'text',
    created_by: 'id',
    created_at: 'iso',
    updated_at: 'iso',
    deleted_at: 'nullableIso',
  },
};

export const COLUMNS: Record<Table, string[]> = Object.fromEntries(
  TABLES.map((t) => [t, Object.keys(SPECS[t])]),
) as Record<Table, string[]>;

const BOOL_COLUMNS = new Set(['is_private', 'completed']);

const DEFAULTS: Record<Table, Record<string, unknown>> = {
  lists: { type: '', position: 0, is_private: 0, deleted_at: null },
  items: { qty: null, unit: null, category: null, note: null, recipe_title: null, completed: 0, deleted_at: null },
  list_categories: { deleted_at: null },
  item_categories: { deleted_at: null },
};

// Colonnes qu'une mise à jour ne peut jamais changer (reprises de la ligne
// existante) : appartenance, visibilité, rattachement, auteur, création.
const FROZEN: Record<Table, string[]> = {
  lists: ['owner_id', 'is_private', 'created_at'],
  items: ['list_id', 'added_by', 'created_at'],
  list_categories: ['created_by', 'created_at'],
  item_categories: ['created_by', 'created_at'],
};

const MAX_TEXT = 500;

export type DbRow = Record<string, unknown> & { id: string; household_id: string; updated_at: string };

export interface Change {
  table: string;
  row: unknown;
  patch?: boolean;
}

export type ChangeResult = 'ok' | 'stale' | 'rejected' | 'missing';

export interface ListAccess {
  owner_id: string;
  is_private: boolean;
  deleted: boolean;
}

export interface SyncCtx {
  householdId: string;
  memberId: string;
  // Heure serveur (ISO) : un updated_at dans le futur (horloge du téléphone
  // en avance) y est ramené, sinon cette ligne gagnerait tous les conflits.
  now: string;
  // Listes du foyer (mise à jour au fil du lot : une liste créée plus haut
  // dans le même lot accepte ensuite ses articles).
  lists: Map<string, ListAccess>;
}

export type Plan =
  | { result: 'ok'; table: Table; row: DbRow }
  | { result: Exclude<ChangeResult, 'ok'>; table: Table | null; id: string | null; reason: string };

export function isTable(value: unknown): value is Table {
  return typeof value === 'string' && (TABLES as readonly string[]).includes(value);
}

function normalizeIso(value: unknown): string | null {
  if (typeof value !== 'string' || value.length > 40) return null;
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? null : date.toISOString();
}

// undefined = valeur invalide.
function coerce(kind: ColumnKind, value: unknown): unknown {
  switch (kind) {
    case 'id':
      return typeof value === 'string' && value.length > 0 && value.length <= 64 ? value : undefined;
    case 'text':
      return typeof value === 'string' && value.length <= MAX_TEXT ? value : undefined;
    case 'nullableText':
      if (value === null) return null;
      return typeof value === 'string' && value.length <= MAX_TEXT ? value : undefined;
    case 'int':
      return typeof value === 'number' && Number.isInteger(value) && Math.abs(value) < 1e9 ? value : undefined;
    case 'bool':
      if (typeof value === 'boolean') return value ? 1 : 0;
      return value === 0 || value === 1 ? value : undefined;
    case 'nullableNumber':
      if (value === null) return null;
      return typeof value === 'number' && Number.isFinite(value) ? value : undefined;
    case 'iso':
      return normalizeIso(value) ?? undefined;
    case 'nullableIso':
      if (value === null) return null;
      return normalizeIso(value) ?? undefined;
  }
}

function reject(table: Table | null, id: string | null, reason: string, result: Exclude<ChangeResult, 'ok'> = 'rejected'): Plan {
  return { result, table, id, reason };
}

// Décide du sort d'une écriture. `existing` : ligne actuelle en base (null si
// absente), lue avant le lot. L'écriture réelle reste conditionnée en SQL
// (updated_at) : deux lots concurrents ne peuvent pas faire gagner le plus
// ancien.
export function planChange(change: Change, existing: DbRow | null, ctx: SyncCtx): Plan {
  if (!isTable(change.table)) return reject(null, null, 'table inconnue');
  const table = change.table;
  if (!change.row || typeof change.row !== 'object') return reject(table, null, 'ligne invalide');
  const incoming = change.row as Record<string, unknown>;
  const id = coerce('id', incoming.id) as string | undefined;
  if (!id) return reject(table, null, 'id invalide');

  if (existing && existing.household_id !== ctx.householdId) return reject(table, id, 'ligne d’un autre foyer');
  if (change.patch && !existing) return reject(table, id, 'ligne absente du serveur', 'missing');

  const spec = SPECS[table];
  const sanitized: Record<string, unknown> = {};
  for (const [column, kind] of Object.entries(spec)) {
    if (!(column in incoming)) continue;
    const value = coerce(kind, incoming[column]);
    if (value === undefined) return reject(table, id, `colonne ${column} invalide`);
    sanitized[column] = value;
  }
  if (!sanitized.updated_at) return reject(table, id, 'updated_at manquant');
  if ((sanitized.updated_at as string) > ctx.now) sanitized.updated_at = ctx.now;

  const merged: Record<string, unknown> = { ...DEFAULTS[table], ...(existing ?? {}), ...sanitized, id };
  if (existing) {
    for (const column of FROZEN[table]) merged[column] = existing[column];
  } else {
    if (!merged.created_at) merged.created_at = merged.updated_at;
    if (table === 'lists') merged.owner_id = ctx.memberId;
    if (table === 'items') merged.added_by = ctx.memberId;
    if (table === 'list_categories' || table === 'item_categories') merged.created_by = ctx.memberId;
  }
  if (table === 'items') merged.last_modified_by = ctx.memberId;
  merged.household_id = ctx.householdId;

  if (typeof merged.name !== 'string' || merged.name.trim() === '') return reject(table, id, 'nom vide');

  if (table === 'lists') {
    if (existing) {
      const ownerId = existing.owner_id as string;
      if (Number(existing.is_private) === 1 && ownerId !== ctx.memberId) return reject(table, id, 'liste privée');
      if ((existing.deleted_at ?? null) !== (merged.deleted_at ?? null) && ownerId !== ctx.memberId) {
        return reject(table, id, 'seul·e le/la propriétaire peut supprimer cette liste');
      }
    }
  } else if (table === 'items') {
    const list = ctx.lists.get(merged.list_id as string);
    if (!list) return reject(table, id, 'liste inconnue');
    if (list.is_private && list.owner_id !== ctx.memberId) return reject(table, id, 'liste privée');
  }

  if (existing && existing.updated_at > (merged.updated_at as string)) {
    return reject(table, id, 'version serveur plus récente', 'stale');
  }

  if (table === 'lists') {
    ctx.lists.set(id, {
      owner_id: merged.owner_id as string,
      is_private: Number(merged.is_private) === 1,
      deleted: merged.deleted_at != null,
    });
  }
  return { result: 'ok', table, row: merged as DbRow };
}

// INSERT ou mise à jour conditionnelle (last-write-wins atomique), avec la
// révision courante du compteur global (incrémenté en tête de lot).
export function upsertSql(table: Table): string {
  const cols = [...COLUMNS[table], 'household_id'];
  const updates = [...cols.filter((c) => c !== 'id'), 'rev'].map((c) => `${c} = excluded.${c}`).join(', ');
  return (
    `INSERT INTO ${table} (${cols.join(', ')}, rev) ` +
    `VALUES (${cols.map(() => '?').join(', ')}, (SELECT rev FROM sync_state WHERE id = 1)) ` +
    `ON CONFLICT(id) DO UPDATE SET ${updates} ` +
    `WHERE ${table}.updated_at <= excluded.updated_at AND ${table}.household_id = excluded.household_id`
  );
}

export function upsertValues(table: Table, row: DbRow): unknown[] {
  return [...COLUMNS[table], 'household_id'].map((c) => row[c] ?? null);
}

// Ligne telle que l'app la manipule (booléens, sans colonnes internes).
export function toApiRow(row: Record<string, unknown>): Record<string, unknown> {
  const out: Record<string, unknown> = {};
  for (const [key, value] of Object.entries(row)) {
    if (key === 'household_id' || key === 'rev') continue;
    out[key] = BOOL_COLUMNS.has(key) ? Number(value) === 1 : value;
  }
  return out;
}
