// Lignes telles que renvoyées par le Worker (worker/migrations/0001_init.sql,
// sans household_id/rev). Toutes : updated_at (last-write-wins) et
// deleted_at (suppression douce, null = vivante). owner_id, added_by,
// last_modified_by, created_by = id du membre (personne) du foyer.
export type ListType = string;

export interface CategoryRow {
  id: string;
  name: string;
  created_by: string;
  created_at: string;
  updated_at: string;
  deleted_at: string | null;
}

export interface ListRow {
  id: string;
  name: string;
  type: ListType;
  position: number;
  is_private: boolean;
  owner_id: string;
  created_at: string;
  updated_at: string;
  deleted_at: string | null;
}

export interface ItemRow {
  id: string;
  list_id: string;
  name: string;
  qty: number | null;
  unit: string | null;
  category: string | null;
  note: string | null;
  recipe_title: string | null;
  completed: boolean;
  added_by: string;
  last_modified_by: string;
  created_at: string;
  updated_at: string;
  deleted_at: string | null;
}
