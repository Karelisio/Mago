import { useQuery, useQueryClient } from '@tanstack/react-query';
import type { ItemRow } from '../lib/database.types';
import { loadStore, selectItems } from '../lib/localStore';
import { useSync } from '../contexts/SyncContext';
import { useAuth } from '../contexts/AuthContext';

type QueueRow = Record<string, unknown> & { id: string; updated_at: string };

export function itemsKey(listId: string) {
  return ['items', listId] as const;
}

// Articles vivants de la liste, lus dans le cache local (voir localStore.ts).
export async function fetchItems(listId: string) {
  return selectItems(await loadStore(), listId);
}

export function useItems(listId: string) {
  const queryClient = useQueryClient();
  const { enqueue, flush } = useSync();
  const { session } = useAuth();

  const query = useQuery({
    queryKey: itemsKey(listId),
    queryFn: () => fetchItems(listId),
    enabled: !!session && !!listId,
  });

  function patchCache(updater: (items: ItemRow[]) => ItemRow[]) {
    queryClient.setQueryData<ItemRow[]>(itemsKey(listId), (old) => updater(old ?? []));
  }

  async function addItem(input: Pick<ItemRow, 'name' | 'qty' | 'unit' | 'category'>) {
    if (!session) return;
    const now = new Date().toISOString();
    const item: ItemRow = {
      id: crypto.randomUUID(),
      list_id: listId,
      name: input.name,
      qty: input.qty,
      unit: input.unit,
      category: input.category,
      note: null,
      recipe_title: null,
      completed: false,
      added_by: session.user.id,
      last_modified_by: session.user.id,
      created_at: now,
      updated_at: now,
      deleted_at: null,
    };
    patchCache((items) => [...items, item]);
    await enqueue('items', item as unknown as QueueRow);
  }

  async function toggleCompleted(item: ItemRow) {
    if (!session) return;
    const updated: ItemRow = {
      ...item,
      completed: !item.completed,
      last_modified_by: session.user.id,
      updated_at: new Date().toISOString(),
    };
    patchCache((items) => items.map((i) => (i.id === item.id ? updated : i)));
    await enqueue('items', updated as unknown as QueueRow);
  }

  async function editItem(item: ItemRow, changes: Partial<Pick<ItemRow, 'name' | 'qty' | 'unit' | 'category'>>) {
    if (!session) return;
    const updated: ItemRow = {
      ...item,
      ...changes,
      last_modified_by: session.user.id,
      updated_at: new Date().toISOString(),
    };
    patchCache((items) => items.map((i) => (i.id === item.id ? updated : i)));
    await enqueue('items', updated as unknown as QueueRow);
  }

  // Suppression douce (deleted_at) des articles cochés.
  async function clearCheckedItems(items: ItemRow[]) {
    if (!session) return;
    const checked = items.filter((i) => i.completed);
    if (checked.length === 0) return;
    const now = new Date().toISOString();
    const checkedIds = new Set(checked.map((i) => i.id));
    patchCache((current) => current.filter((i) => !checkedIds.has(i.id)));
    for (const item of checked) {
      const updated: ItemRow = { ...item, deleted_at: now, last_modified_by: session.user.id, updated_at: now };
      await enqueue('items', updated as unknown as QueueRow);
    }
  }

  // « Tirer pour rafraîchir » : synchronise avec le Worker puis relit le cache.
  async function refresh() {
    await flush();
    return query.refetch();
  }

  return { ...query, refetch: refresh, addItem, toggleCompleted, editItem, clearCheckedItems };
}
