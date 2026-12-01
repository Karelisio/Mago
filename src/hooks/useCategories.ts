import { useQuery, useQueryClient } from '@tanstack/react-query';
import type { CategoryRow } from '../lib/database.types';
import { loadStore, selectCategories } from '../lib/localStore';
import { useSync } from '../contexts/SyncContext';
import { useAuth } from '../contexts/AuthContext';

type QueueRow = Record<string, unknown> & { id: string; updated_at: string };

// Catégories de listes et d'articles gérées par les membres du foyer
// (Réglages), synchronisées comme le reste (cache local + file hors ligne).
// Même logique pour les deux, seule la table change.
function useCategories(table: 'list_categories' | 'item_categories') {
  const queryClient = useQueryClient();
  const { enqueue } = useSync();
  const { session } = useAuth();
  const queryKey = [table] as const;

  const query = useQuery({
    queryKey,
    queryFn: async () => selectCategories(await loadStore(), table),
    enabled: !!session,
  });

  async function addCategory(name: string): Promise<{ error: string | null }> {
    const trimmed = name.trim();
    if (!session || !trimmed) return { error: null };
    const existing = query.data ?? [];
    if (existing.some((c) => c.name.localeCompare(trimmed, 'fr', { sensitivity: 'base' }) === 0)) {
      return { error: `« ${trimmed} » existe déjà.` };
    }
    const now = new Date().toISOString();
    const row: CategoryRow = {
      id: crypto.randomUUID(),
      name: trimmed,
      created_by: session.user.id,
      created_at: now,
      updated_at: now,
      deleted_at: null,
    };
    queryClient.setQueryData<CategoryRow[]>(queryKey, (old) =>
      [...(old ?? []), row].sort((a, b) => a.name.localeCompare(b.name, 'fr')),
    );
    await enqueue(table, row as unknown as QueueRow);
    return { error: null };
  }

  async function deleteCategory(id: string): Promise<{ error: string | null }> {
    const row = (query.data ?? []).find((c) => c.id === id);
    if (!row) return { error: null };
    const now = new Date().toISOString();
    queryClient.setQueryData<CategoryRow[]>(queryKey, (old) => (old ?? []).filter((c) => c.id !== id));
    await enqueue(table, { ...row, deleted_at: now, updated_at: now } as unknown as QueueRow);
    return { error: null };
  }

  return { ...query, addCategory, deleteCategory };
}

export function useListCategories() {
  return useCategories('list_categories');
}

export function useItemCategories() {
  return useCategories('item_categories');
}
