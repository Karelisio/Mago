import { createContext, useContext, useEffect, useRef, useState, type ReactNode } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { App } from '@capacitor/app';
import { Capacitor } from '@capacitor/core';
import { api, ApiError } from '../lib/api';
import {
  readQueue,
  enqueueEntry,
  removeEntryIfUnchanged,
  clearQueue,
  entryVersion,
  type QueueEntry,
  type QueueTable,
} from '../lib/offlineQueue';
import {
  applyServerRows,
  loadStore,
  pendingKey,
  putRows,
  removeRows,
  STORE_TABLES,
  type RowOf,
  type StoreTable,
} from '../lib/localStore';
import { logSyncError } from '../lib/syncErrorLog';
import { PushToken } from '../lib/pushToken';
import { useAuth } from './AuthContext';

export type SyncStatus = 'synced' | 'pending' | 'offline';

interface SyncContextValue {
  status: SyncStatus;
  pendingCount: number;
  // Écriture locale : cache local mis à jour tout de suite, puis envoi au
  // Worker via la file hors ligne.
  enqueue: (table: QueueTable, row: QueueEntry['row']) => Promise<void>;
  // Envoie la file puis récupère les changements du foyer. Un appel pendant
  // une sync en cours renvoie la même promesse (qui refait un passage).
  flush: () => Promise<void>;
  resetQueue: () => Promise<void>;
}

const SyncContext = createContext<SyncContextValue | undefined>(undefined);

type Rows = { [T in StoreTable]: RowOf[T][] };

interface SyncResponse {
  results: ('ok' | 'stale' | 'rejected' | 'missing')[];
  reasons?: (string | null)[];
  rows: Rows;
  conflicts: Rows;
  cursor: number;
}

// Lot maximal par requête (le Worker en accepte 200).
const MAX_BATCH = 100;
// Filet de sécurité si un push FCM se perd : resync périodique app ouverte.
const POLL_MS = 60_000;

export function SyncProvider({ children }: { children: ReactNode }) {
  const [queue, setQueue] = useState<QueueEntry[]>([]);
  const [isOnline, setIsOnline] = useState(navigator.onLine);
  // Dernière requête au Worker impossible (réseau, serveur injoignable).
  const [unreachable, setUnreachable] = useState(false);
  const syncRun = useRef<Promise<void> | null>(null);
  const syncAgain = useRef(false);
  const queryClient = useQueryClient();
  const { session } = useAuth();
  // Session courante pour flush(), dont les listeners gardent la closure du
  // premier rendu. Sans appareil appairé, rien n'est envoyé.
  const sessionRef = useRef(session);
  sessionRef.current = session;
  const memberId = session?.user.id;

  // Démarrage ou appairage : affichage depuis le cache local (hooks), puis
  // sync complète en arrière-plan.
  useEffect(() => {
    void readQueue().then(setQueue);
    if (memberId) void flush();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [memberId]);

  useEffect(() => {
    const onOnline = () => {
      setIsOnline(true);
      void flush();
    };
    const onOffline = () => setIsOnline(false);
    window.addEventListener('online', onOnline);
    window.addEventListener('offline', onOffline);
    const timer = setInterval(() => {
      if (document.visibilityState === 'visible') void flush();
    }, POLL_MS);
    return () => {
      window.removeEventListener('online', onOnline);
      window.removeEventListener('offline', onOffline);
      clearInterval(timer);
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  // Retour au premier plan (le widget a pu mettre des coches en file en
  // natif) et push FCM {type:"sync"} reçu app ouverte.
  useEffect(() => {
    const appState = App.addListener('appStateChange', ({ isActive }) => {
      if (!isActive) return;
      void readQueue().then(setQueue);
      void flush();
    });
    const push = Capacitor.isNativePlatform() ? PushToken.addListener('sync', () => void flush()) : null;
    return () => {
      void appState.then((listener) => listener.remove());
      void push?.then((listener) => listener.remove());
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  async function enqueue(table: QueueTable, row: QueueEntry['row']) {
    await putRows(table, [row as unknown as RowOf[typeof table]]);
    const entry: QueueEntry = { table, row, enqueuedAt: new Date().toISOString(), version: crypto.randomUUID() };
    setQueue(await enqueueEntry(entry));
    void flush();
  }

  function flush(): Promise<void> {
    if (syncRun.current) {
      syncAgain.current = true;
      return syncRun.current;
    }
    if (!sessionRef.current) return Promise.resolve();
    syncRun.current = runSync().finally(() => {
      syncRun.current = null;
    });
    return syncRun.current;
  }

  async function runSync() {
    let changed = false;
    try {
      do {
        syncAgain.current = false;
        if (!sessionRef.current) return;
        const current = await readQueue();
        const batch = current.slice(0, MAX_BATCH);
        const { cursor } = await loadStore();

        let res: SyncResponse;
        try {
          res = await api<SyncResponse>('POST', '/sync', {
            since: cursor,
            changes: batch.map((e) => ({ table: e.table, row: e.row, patch: e.patch === true })),
          });
          setUnreachable(false);
        } catch (err) {
          if (err instanceof ApiError && err.status === 0) setUnreachable(true);
          else console.error('Sync échouée', err);
          return;
        }

        // Toute entrée envoyée a reçu une réponse définitive (acceptée, plus
        // ancienne que le serveur, refusée) : elle quitte la file, sauf si une
        // version plus récente y a été mise pendant la requête.
        let remaining = current;
        const conflictIds = new Set(
          STORE_TABLES.flatMap((t) => (res.conflicts?.[t] ?? []).map((r) => pendingKey(t, r.id))),
        );
        const dropLocal: { table: StoreTable; id: string }[] = [];
        for (const [i, entry] of batch.entries()) {
          remaining = (await removeEntryIfUnchanged(entry.table, entry.row.id, entryVersion(entry))).queue;
          const result = res.results[i];
          if (result === 'rejected' || result === 'missing') {
            const reason = res.reasons?.[i] ?? (result === 'missing' ? 'ligne absente du serveur' : 'refusée');
            void logSyncError(entry.table, entry.row.id, `Refusée par le serveur : ${reason}`, undefined, sessionRef.current?.user.id);
            // Ligne inconnue du serveur : la copie locale disparaît aussi.
            if (!conflictIds.has(pendingKey(entry.table, entry.row.id))) dropLocal.push({ table: entry.table, id: entry.row.id });
          }
        }
        setQueue(remaining);

        const pending = new Set(remaining.map((e) => pendingKey(e.table, e.row.id)));
        const merged = Object.fromEntries(
          STORE_TABLES.map((t) => [t, [...(res.rows?.[t] ?? []), ...(res.conflicts?.[t] ?? [])]]),
        ) as Rows;
        await applyServerRows(merged, pending, res.cursor);
        for (const { table, id } of dropLocal) {
          if (!pending.has(pendingKey(table, id))) await removeRows(table, [id]);
        }
        if (batch.length > 0 || STORE_TABLES.some((t) => merged[t].length > 0)) changed = true;
        if (current.length > batch.length) syncAgain.current = true;
      } while (syncAgain.current);
    } finally {
      if (changed) {
        void queryClient.invalidateQueries({ queryKey: ['lists'] });
        void queryClient.invalidateQueries({ queryKey: ['items'] });
        void queryClient.invalidateQueries({ queryKey: ['list_categories'] });
        void queryClient.invalidateQueries({ queryKey: ['item_categories'] });
      }
    }
  }

  async function resetQueue() {
    setQueue(await clearQueue());
  }

  const status: SyncStatus = !isOnline || unreachable ? 'offline' : queue.length > 0 ? 'pending' : 'synced';

  return (
    <SyncContext.Provider value={{ status, pendingCount: queue.length, enqueue, flush, resetQueue }}>
      {children}
    </SyncContext.Provider>
  );
}

export function useSync() {
  const ctx = useContext(SyncContext);
  if (!ctx) throw new Error('useSync doit être utilisé dans un SyncProvider');
  return ctx;
}
