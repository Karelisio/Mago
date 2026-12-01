import { Preferences } from '@capacitor/preferences';
import type { CategoryRow, ItemRow, ListRow } from './database.types';

// Cache local de toutes les données du foyer (visibles par ce membre), pour
// un affichage immédiat au lancement et hors ligne : un seul JSON dans
// Preferences, chargé en mémoire au démarrage, réécrit après chaque
// changement. Alimenté par les modifications locales (SyncContext.enqueue)
// et par les pulls du Worker (SyncContext.sync). Les hooks React Query
// (useLists, useItems, useCategories) lisent ici, jamais sur le réseau.

const STORE_KEY = 'mago_store_v1';

export type StoreTable = 'lists' | 'items' | 'list_categories' | 'item_categories';
export const STORE_TABLES: StoreTable[] = ['lists', 'items', 'list_categories', 'item_categories'];

export interface RowOf {
  lists: ListRow;
  items: ItemRow;
  list_categories: CategoryRow;
  item_categories: CategoryRow;
}

export type StoreRow = RowOf[StoreTable];

export interface StoreState {
  // Révision serveur du dernier pull (POST /sync { since }).
  cursor: number;
  lists: Record<string, ListRow>;
  items: Record<string, ItemRow>;
  list_categories: Record<string, CategoryRow>;
  item_categories: Record<string, CategoryRow>;
}

export function emptyState(): StoreState {
  return { cursor: 0, lists: {}, items: {}, list_categories: {}, item_categories: {} };
}

let state: StoreState | null = null;
let loading: Promise<StoreState> | null = null;
let writing: Promise<void> = Promise.resolve();
let dirty = false;

export function loadStore(): Promise<StoreState> {
  if (state) return Promise.resolve(state);
  if (!loading) {
    loading = (async () => {
      let loaded = emptyState();
      try {
        const { value } = await Preferences.get({ key: STORE_KEY });
        if (value) loaded = { ...loaded, ...(JSON.parse(value) as Partial<StoreState>) };
      } catch {
        // Cache illisible : repart de zéro (le prochain pull complet le reconstruit).
      }
      // Un putRows/clearStore a pu passer pendant la lecture : il l'emporte.
      state ??= loaded;
      return state;
    })();
  }
  return loading;
}

// Écritures coalescées : la sérialisation se fait au moment d'écrire, donc
// plusieurs changements rapprochés partent en une seule fois.
function schedulePersist(): Promise<void> {
  if (dirty) return writing;
  dirty = true;
  writing = writing
    .then(async () => {
      dirty = false;
      if (state) await Preferences.set({ key: STORE_KEY, value: JSON.stringify(state) });
    })
    .catch(() => undefined);
  return writing;
}

export async function putRows<T extends StoreTable>(table: T, rows: RowOf[T][]): Promise<void> {
  const current = await loadStore();
  const next = { ...current[table] } as Record<string, RowOf[T]>;
  for (const row of rows) next[row.id] = row;
  state = { ...current, [table]: next };
  await schedulePersist();
}

export async function removeRows(table: StoreTable, ids: string[]): Promise<void> {
  const current = await loadStore();
  const next = { ...current[table] } as Record<string, StoreRow>;
  for (const id of ids) delete next[id];
  state = { ...current, [table]: next };
  await schedulePersist();
}

export function pendingKey(table: string, id: string) {
  return `${table}:${id}`;
}

// Lignes reçues du serveur, sauf celles qui ont encore une modification
// locale en file (la version locale, plus récente, partira au prochain envoi).
export function mergeServerRows<R extends { id: string }>(
  table: StoreTable,
  current: Record<string, R>,
  incoming: R[],
  pending: Set<string>,
): Record<string, R> {
  const next = { ...current };
  for (const row of incoming) {
    if (pending.has(pendingKey(table, row.id))) continue;
    next[row.id] = row;
  }
  return next;
}

export async function applyServerRows(
  rows: Partial<{ [T in StoreTable]: RowOf[T][] }>,
  pending: Set<string>,
  cursor?: number,
): Promise<void> {
  const current = await loadStore();
  const next: StoreState = { ...current };
  for (const table of STORE_TABLES) {
    const incoming = rows[table];
    if (incoming && incoming.length > 0) {
      (next as unknown as Record<StoreTable, Record<string, StoreRow>>)[table] = mergeServerRows(
        table,
        current[table] as Record<string, StoreRow>,
        incoming as StoreRow[],
        pending,
      );
    }
  }
  if (cursor !== undefined) next.cursor = cursor;
  state = next;
  await schedulePersist();
}

export async function clearStore(): Promise<void> {
  state = emptyState();
  dirty = false;
  writing = writing.then(() => Preferences.remove({ key: STORE_KEY })).catch(() => undefined);
  await writing;
}

const collator = new Intl.Collator('fr', { sensitivity: 'base' });

export function selectLists(s: StoreState): ListRow[] {
  return Object.values(s.lists)
    .filter((l) => !l.deleted_at)
    .sort((a, b) => a.created_at.localeCompare(b.created_at));
}

// Même tri que l'ancienne requête Supabase (useItems) et que l'aperçu du
// widget côté Worker : catégorie (sans catégorie en dernier), puis nom.
export function compareItems(a: ItemRow, b: ItemRow): number {
  if (a.category !== b.category) {
    if (a.category === null) return 1;
    if (b.category === null) return -1;
    const byCategory = collator.compare(a.category, b.category);
    if (byCategory !== 0) return byCategory;
  }
  return collator.compare(a.name, b.name);
}

export function selectItems(s: StoreState, listId: string): ItemRow[] {
  return Object.values(s.items)
    .filter((i) => i.list_id === listId && !i.deleted_at)
    .sort(compareItems);
}

export function selectCategories(s: StoreState, table: 'list_categories' | 'item_categories'): CategoryRow[] {
  return Object.values(s[table])
    .filter((c) => !c.deleted_at)
    .sort((a, b) => collator.compare(a.name, b.name));
}
