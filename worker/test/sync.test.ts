import { describe, expect, it } from 'vitest';
import { planChange, toApiRow, upsertSql, type DbRow, type ListAccess, type SyncCtx } from '../src/sync';
import { buildSyncData, FCM_DATA_BUDGET_BYTES } from '../src/snapshot';

const NOW = '2026-12-01T12:00:00.000Z';

function ctx(lists: Record<string, ListAccess> = {}): SyncCtx {
  return { householdId: 'h1', memberId: 'me', now: NOW, lists: new Map(Object.entries(lists)) };
}

const sharedList: ListAccess = { owner_id: 'other', is_private: false, deleted: false };

function dbItem(extra: Partial<DbRow> = {}): DbRow {
  return {
    id: 'i1',
    household_id: 'h1',
    list_id: 'l1',
    name: 'Pain',
    qty: null,
    unit: null,
    category: null,
    note: null,
    recipe_title: null,
    completed: 0,
    added_by: 'other',
    last_modified_by: 'other',
    created_at: '2026-12-01T10:00:00.000Z',
    updated_at: '2026-12-01T10:00:00.000Z',
    deleted_at: null,
    rev: 3,
    ...extra,
  };
}

function dbList(extra: Partial<DbRow> = {}): DbRow {
  return {
    id: 'l1',
    household_id: 'h1',
    name: 'Courses',
    type: '',
    position: 0,
    is_private: 0,
    owner_id: 'other',
    created_at: '2026-12-01T10:00:00.000Z',
    updated_at: '2026-12-01T10:00:00.000Z',
    deleted_at: null,
    rev: 1,
    ...extra,
  };
}

describe('planChange', () => {
  it('insère un nouvel article en forçant auteur et foyer', () => {
    const plan = planChange(
      {
        table: 'items',
        row: { id: 'i9', list_id: 'l1', name: 'Lait', completed: false, added_by: 'pirate', updated_at: '2026-12-01T11:00:00.000Z' },
      },
      null,
      ctx({ l1: sharedList }),
    );
    expect(plan.result).toBe('ok');
    if (plan.result !== 'ok') return;
    expect(plan.row).toMatchObject({ household_id: 'h1', added_by: 'me', last_modified_by: 'me', completed: 0, qty: null });
    expect(plan.row.created_at).toBe('2026-12-01T11:00:00.000Z');
  });

  it('last-write-wins : version serveur plus récente → stale', () => {
    const plan = planChange(
      { table: 'items', row: { ...toApiRow(dbItem()), completed: true, updated_at: '2026-12-01T09:00:00.000Z' } },
      dbItem(),
      ctx({ l1: sharedList }),
    );
    expect(plan.result).toBe('stale');
  });

  it('un patch (widget) ne modifie que ses colonnes et garde le reste de la ligne serveur', () => {
    const plan = planChange(
      { table: 'items', patch: true, row: { id: 'i1', completed: true, updated_at: '2026-12-01T11:00:00.000Z' } },
      dbItem({ name: 'Pain complet' }),
      ctx({ l1: sharedList }),
    );
    expect(plan.result).toBe('ok');
    if (plan.result !== 'ok') return;
    expect(plan.row).toMatchObject({ name: 'Pain complet', completed: 1, last_modified_by: 'me', added_by: 'other' });
  });

  it('patch sur une ligne absente → missing (jamais d’insert incomplet)', () => {
    const plan = planChange({ table: 'items', patch: true, row: { id: 'i1', completed: true, updated_at: NOW } }, null, ctx());
    expect(plan.result).toBe('missing');
  });

  it('refuse un article d’une liste privée d’un autre membre ou inconnue', () => {
    const row = { id: 'i9', list_id: 'l1', name: 'X', updated_at: NOW };
    expect(planChange({ table: 'items', row }, null, ctx({ l1: { ...sharedList, is_private: true } })).result).toBe('rejected');
    expect(planChange({ table: 'items', row }, null, ctx()).result).toBe('rejected');
  });

  it('accepte un article d’une liste créée plus haut dans le même lot', () => {
    const c = ctx();
    const list = planChange({ table: 'lists', row: { id: 'l2', name: 'Bricolage', updated_at: NOW } }, null, c);
    expect(list.result).toBe('ok');
    const item = planChange({ table: 'items', row: { id: 'i9', list_id: 'l2', name: 'Vis', updated_at: NOW } }, null, c);
    expect(item.result).toBe('ok');
  });

  it('seul·e le/la propriétaire peut supprimer une liste ; owner_id et is_private sont figés', () => {
    const del = planChange(
      { table: 'lists', row: { ...toApiRow(dbList()), deleted_at: NOW, updated_at: NOW } },
      dbList(),
      ctx(),
    );
    expect(del.result).toBe('rejected');

    const rename = planChange(
      { table: 'lists', row: { ...toApiRow(dbList()), name: 'Marché', owner_id: 'me', is_private: true, updated_at: NOW } },
      dbList(),
      ctx(),
    );
    expect(rename.result).toBe('ok');
    if (rename.result !== 'ok') return;
    expect(rename.row).toMatchObject({ name: 'Marché', owner_id: 'other', is_private: 0 });

    const ownDelete = planChange(
      { table: 'lists', row: { ...toApiRow(dbList({ owner_id: 'me' })), deleted_at: NOW, updated_at: NOW } },
      dbList({ owner_id: 'me' }),
      ctx(),
    );
    expect(ownDelete.result).toBe('ok');
  });

  it('refuse une ligne d’un autre foyer et une liste privée d’un autre membre', () => {
    expect(planChange({ table: 'items', row: { ...toApiRow(dbItem()), updated_at: NOW } }, dbItem({ household_id: 'h2' }), ctx({ l1: sharedList })).result).toBe('rejected');
    expect(planChange({ table: 'lists', row: { ...toApiRow(dbList()), updated_at: NOW } }, dbList({ is_private: 1 }), ctx()).result).toBe('rejected');
  });

  it('ramène à l’heure serveur un updated_at dans le futur, et normalise le format', () => {
    const future = planChange({ table: 'list_categories', row: { id: 'c1', name: 'Courses', updated_at: '2030-01-01T00:00:00Z' } }, null, ctx());
    expect(future.result === 'ok' && future.row.updated_at).toBe(NOW);
    const offset = planChange({ table: 'list_categories', row: { id: 'c1', name: 'Courses', updated_at: '2026-12-01T11:00:00+01:00' } }, null, ctx());
    expect(offset.result === 'ok' && offset.row.updated_at).toBe('2026-12-01T10:00:00.000Z');
  });

  it('refuse table inconnue, colonnes invalides, nom vide', () => {
    expect(planChange({ table: 'devices', row: { id: 'x', updated_at: NOW } }, null, ctx()).result).toBe('rejected');
    expect(planChange({ table: 'lists', row: { id: 'l9', name: 'A', position: 'x', updated_at: NOW } }, null, ctx()).result).toBe('rejected');
    expect(planChange({ table: 'lists', row: { id: 'l9', name: '  ', updated_at: NOW } }, null, ctx()).result).toBe('rejected');
  });
});

describe('upsertSql / toApiRow', () => {
  it('conditionne la mise à jour au last-write-wins et au foyer', () => {
    const sql = upsertSql('items');
    expect(sql).toContain('ON CONFLICT(id) DO UPDATE');
    expect(sql).toContain('items.updated_at <= excluded.updated_at AND items.household_id = excluded.household_id');
  });

  it('convertit les booléens et retire les colonnes internes', () => {
    expect(toApiRow(dbItem({ completed: 1 }))).toMatchObject({ completed: true });
    expect(toApiRow(dbItem())).not.toHaveProperty('household_id');
    expect(toApiRow(dbItem())).not.toHaveProperty('rev');
  });
});

describe('buildSyncData', () => {
  it('reste sous le budget FCM en gardant total/remaining exacts', () => {
    const items = Array.from({ length: 40 }, (_, i) => ({
      id: `00000000-0000-0000-0000-${String(i).padStart(12, '0')}`,
      list_id: 'l1',
      name: `Article au nom vraiment très long pour remplir le budget numéro ${i}`,
      qty: 2,
      unit: 'kg',
      completed: i % 4 === 0,
    }));
    const data = buildSyncData({ id: 'l1', name: 'Courses' }, items, 'me');
    expect(data.type).toBe('sync');
    expect(new TextEncoder().encode(JSON.stringify(data)).length).toBeLessThanOrEqual(FCM_DATA_BUDGET_BYTES);
    const snapshot = JSON.parse(data.snapshot);
    expect(snapshot).toMatchObject({ list_id: 'l1', user_id: 'me', total: 40, remaining: 30 });
    expect(snapshot.items.length).toBeGreaterThan(0);
    expect(snapshot.items.length).toBeLessThan(20);
  });
});
