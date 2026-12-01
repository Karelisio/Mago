import { beforeEach, describe, expect, it, vi } from 'vitest';

const prefs = vi.hoisted(() => new Map<string, string>());
vi.mock('@capacitor/preferences', () => ({
  Preferences: {
    get: async ({ key }: { key: string }) => ({ value: prefs.get(key) ?? null }),
    set: async ({ key, value }: { key: string; value: string }) => {
      prefs.set(key, value);
    },
    remove: async ({ key }: { key: string }) => {
      prefs.delete(key);
    },
  },
}));

import type { ItemRow, ListRow } from './database.types';
import {
  applyServerRows,
  clearStore,
  loadStore,
  mergeServerRows,
  pendingKey,
  putRows,
  selectItems,
  selectLists,
} from './localStore';

function item(id: string, extra: Partial<ItemRow> = {}): ItemRow {
  return {
    id,
    list_id: 'l1',
    name: id,
    qty: null,
    unit: null,
    category: null,
    note: null,
    recipe_title: null,
    completed: false,
    added_by: 'm',
    last_modified_by: 'm',
    created_at: '2026-01-01T00:00:00.000Z',
    updated_at: '2026-01-01T00:00:00.000Z',
    deleted_at: null,
    ...extra,
  };
}

function list(id: string, extra: Partial<ListRow> = {}): ListRow {
  return {
    id,
    name: id,
    type: '',
    position: 0,
    is_private: false,
    owner_id: 'm',
    created_at: '2026-01-01T00:00:00.000Z',
    updated_at: '2026-01-01T00:00:00.000Z',
    deleted_at: null,
    ...extra,
  };
}

beforeEach(async () => {
  await clearStore();
  prefs.clear();
});

describe('mergeServerRows', () => {
  it('garde la version locale d’une ligne encore en file', () => {
    const local = { a: item('a', { completed: true }) };
    const merged = mergeServerRows('items', local, [item('a'), item('b')], new Set([pendingKey('items', 'a')]));
    expect(merged.a.completed).toBe(true);
    expect(merged.b).toBeDefined();
  });
});

describe('sélecteurs', () => {
  it('trie les articles par catégorie (sans catégorie en dernier) puis nom, sans les supprimés', async () => {
    await putRows('items', [
      item('z', { name: 'Zeste', category: null }),
      item('p', { name: 'pain', category: 'Boulangerie' }),
      item('b', { name: 'Baguette', category: 'boulangerie' }),
      item('x', { name: 'Supprimé', deleted_at: '2026-01-02T00:00:00.000Z' }),
      item('o', { name: 'Autre liste', list_id: 'l2' }),
    ]);
    expect(selectItems(await loadStore(), 'l1').map((i) => i.id)).toEqual(['b', 'p', 'z']);
  });

  it('listes vivantes par created_at croissant', async () => {
    await applyServerRows(
      {
        lists: [
          list('b', { created_at: '2026-01-02T00:00:00.000Z' }),
          list('a'),
          list('d', { deleted_at: '2026-01-03T00:00:00.000Z' }),
        ],
      },
      new Set(),
      7,
    );
    const state = await loadStore();
    expect(selectLists(state).map((l) => l.id)).toEqual(['a', 'b']);
    expect(state.cursor).toBe(7);
  });
});

describe('persistance', () => {
  it('écrit le cache dans Preferences et le vide', async () => {
    await putRows('lists', [list('a')]);
    expect(JSON.parse(prefs.get('mago_store_v1') ?? '{}').lists.a.id).toBe('a');
    await clearStore();
    expect(prefs.has('mago_store_v1')).toBe(false);
    expect(selectLists(await loadStore())).toEqual([]);
  });
});
