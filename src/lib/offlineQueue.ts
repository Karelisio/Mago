import { Preferences } from '@capacitor/preferences';

const QUEUE_KEY = 'mago_sync_queue_v1';

export type QueueTable = 'items' | 'lists' | 'list_categories' | 'item_categories';

// Format partagé avec MagoWidgetProvider.kt (qui écrit directement dans cette
// file en natif) : tout changement ici doit y être répercuté.
export interface QueueEntry {
  table: QueueTable;
  row: Record<string, unknown> & { id: string; updated_at: string };
  enqueuedAt: string;
  // Identifiant unique (UUID) de cette mise en file, renouvelé à chaque
  // remplacement : flush() ne retire ainsi que la version qu'il a réellement
  // envoyée, jamais une version plus récente mise en file pendant la requête.
  // Absent des entrées écrites par une ancienne version de l'app ou du widget
  // (repli sur enqueuedAt, voir entryVersion()).
  version?: string;
  // Écriture partielle (coche depuis le widget : id, list_id, completed,
  // last_modified_by, updated_at) : le Worker ne met à jour que ces colonnes,
  // et la refuse (« missing ») si la ligne n'existe pas côté serveur.
  patch?: boolean;
  // Hérité de l'ancienne sync Supabase (compteur d'échecs), encore retiré
  // par la fusion du widget : plus utilisé.
  attempts?: number;
}

export function entryVersion(entry: QueueEntry): string {
  return entry.version ?? entry.enqueuedAt;
}

function isSameRow(entry: QueueEntry, table: QueueTable, id: string): boolean {
  return entry.table === table && entry.row.id === id;
}

// Toutes les lectures/écritures de la queue passent par ce mutex : deux appels
// concurrents (ex. créer une liste puis ajouter plusieurs articles très vite)
// ne doivent jamais faire un read-modify-write basé sur un état déjà périmé.
let mutex: Promise<unknown> = Promise.resolve();

function withLock<T>(fn: () => Promise<T>): Promise<T> {
  const result = mutex.then(fn, fn);
  mutex = result.catch(() => undefined);
  return result;
}

async function readQueueRaw(): Promise<QueueEntry[]> {
  const { value } = await Preferences.get({ key: QUEUE_KEY });
  if (!value) return [];
  try {
    return JSON.parse(value) as QueueEntry[];
  } catch {
    return [];
  }
}

async function writeQueueRaw(queue: QueueEntry[]): Promise<void> {
  await Preferences.set({ key: QUEUE_KEY, value: JSON.stringify(queue) });
}

export function readQueue(): Promise<QueueEntry[]> {
  return withLock(() => readQueueRaw());
}

// Une nouvelle version d'une ligne déjà en file la remplace SUR PLACE : la
// file est envoyée dans l'ordre, et une liste créée hors ligne puis
// renommée/déplacée doit rester devant ses articles (sinon le Worker les
// refuse, « liste inconnue », tant qu'elle n'existe pas côté serveur). Même règle
// côté widget (MagoWidgetProvider.enqueueForSync).
export function enqueueEntry(entry: QueueEntry): Promise<QueueEntry[]> {
  return withLock(async () => {
    const queue = await readQueueRaw();
    const index = queue.findIndex((q) => isSameRow(q, entry.table, entry.row.id));
    const next =
      index === -1
        ? [...queue, entry]
        : [
            ...queue.slice(0, index),
            entry,
            ...queue.slice(index + 1).filter((q) => !isSameRow(q, entry.table, entry.row.id)),
          ];
    await writeQueueRaw(next);
    return next;
  });
}

// Retire l'entrée seulement si elle est toujours la version envoyée : une
// version plus récente, mise en file pendant la requête, reste en attente.
export function removeEntryIfUnchanged(
  table: QueueTable,
  id: string,
  version: string,
): Promise<{ removed: boolean; queue: QueueEntry[] }> {
  return withLock(async () => {
    const queue = await readQueueRaw();
    const next = queue.filter((q) => !(isSameRow(q, table, id) && entryVersion(q) === version));
    if (next.length === queue.length) return { removed: false, queue };
    await writeQueueRaw(next);
    return { removed: true, queue: next };
  });
}

export function clearQueue(): Promise<QueueEntry[]> {
  return withLock(async () => {
    await writeQueueRaw([]);
    return [];
  });
}
