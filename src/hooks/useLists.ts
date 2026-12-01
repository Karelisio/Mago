import { useQuery, useQueryClient } from '@tanstack/react-query';
import type { ListRow, ListType } from '../lib/database.types';
import { loadStore, selectLists } from '../lib/localStore';
import { useSync } from '../contexts/SyncContext';
import { useAuth } from '../contexts/AuthContext';

const LISTS_KEY = ['lists'] as const;

type QueueRow = Record<string, unknown> & { id: string; updated_at: string };

// Listes lues dans le cache local (affichage immédiat, hors ligne compris),
// tenu à jour par SyncContext. Tri par created_at croissant : le widget
// prend la première par défaut.
export function useLists() {
  const queryClient = useQueryClient();
  const { enqueue } = useSync();
  const { session } = useAuth();

  const query = useQuery({
    queryKey: LISTS_KEY,
    queryFn: async () => selectLists(await loadStore()),
    enabled: !!session,
  });

  function patchCache(updater: (lists: ListRow[]) => ListRow[]) {
    queryClient.setQueryData<ListRow[]>(LISTS_KEY, (old) => updater(old ?? []));
  }

  async function createList(name: string, type: ListType, isPrivate = false) {
    if (!session) return;
    const now = new Date().toISOString();
    const siblings = (query.data ?? []).filter((l) => l.type === type);
    const position = siblings.length > 0 ? Math.max(...siblings.map((l) => l.position)) + 1 : 0;
    const newList: ListRow = {
      id: crypto.randomUUID(),
      name,
      type,
      position,
      is_private: isPrivate,
      owner_id: session.user.id,
      created_at: now,
      updated_at: now,
      deleted_at: null,
    };
    patchCache((lists) => [...lists, newList]);
    await enqueue('lists', newList as unknown as QueueRow);
    return newList;
  }

  // Échange la position de deux listes du même type (boutons monter/descendre
  // dans Lists.tsx) — pas de renumérotation globale, juste un swap entre
  // voisines dans le groupe affiché.
  async function swapPositions(a: ListRow, b: ListRow) {
    const now = new Date().toISOString();
    const updatedA: ListRow = { ...a, position: b.position, updated_at: now };
    const updatedB: ListRow = { ...b, position: a.position, updated_at: now };
    patchCache((lists) => lists.map((l) => (l.id === a.id ? updatedA : l.id === b.id ? updatedB : l)));
    await enqueue('lists', updatedA as unknown as QueueRow);
    await enqueue('lists', updatedB as unknown as QueueRow);
  }

  async function renameList(list: ListRow, name: string) {
    const updated: ListRow = { ...list, name, updated_at: new Date().toISOString() };
    patchCache((lists) => lists.map((l) => (l.id === list.id ? updated : l)));
    await enqueue('lists', updated as unknown as QueueRow);
  }

  // Suppression douce (deleted_at), via la file : marche hors ligne. Réservée
  // au/à la propriétaire (refusée sinon par le Worker, qui renvoie alors la
  // liste intacte). Ses articles disparaissent avec elle à l'affichage.
  async function deleteList(list: ListRow): Promise<{ error: string | null }> {
    if (!session) return { error: 'Appareil non appairé' };
    if (list.owner_id !== session.user.id) {
      return { error: 'Seule la personne qui a créé cette liste peut la supprimer.' };
    }
    const now = new Date().toISOString();
    patchCache((lists) => lists.filter((l) => l.id !== list.id));
    await enqueue('lists', { ...list, deleted_at: now, updated_at: now } as unknown as QueueRow);
    queryClient.removeQueries({ queryKey: ['items', list.id] });
    return { error: null };
  }

  return { ...query, createList, renameList, deleteList, swapPositions };
}
