-- Schéma Mago sur D1 (remplace les migrations Supabase 0001-0014).
-- Un foyer (household) regroupe des membres (personnes) ; chaque appareil
-- appairé appartient à un membre et s'authentifie avec un jeton aléatoire
-- (seul son SHA-256 est stocké). Les listes sont partagées dans tout le
-- foyer, sauf is_private = 1 (visible du seul owner_id).
--
-- Sync last-write-wins : updated_at (ISO 8601 UTC, posé par l'appareil qui
-- modifie, borné à l'heure serveur) arbitre les conflits ; deleted_at =
-- suppression douce ; rev = numéro de révision serveur (compteur global
-- sync_state.rev) servant de curseur au pull (« tout ce qui a changé depuis »).

CREATE TABLE households (
  id TEXT PRIMARY KEY,
  created_at TEXT NOT NULL
);

CREATE TABLE members (
  id TEXT PRIMARY KEY,
  household_id TEXT NOT NULL REFERENCES households(id),
  created_at TEXT NOT NULL
);
CREATE INDEX idx_members_household ON members(household_id);

CREATE TABLE devices (
  id TEXT PRIMARY KEY,
  member_id TEXT NOT NULL REFERENCES members(id),
  household_id TEXT NOT NULL REFERENCES households(id),
  token_hash TEXT NOT NULL UNIQUE,
  fcm_token TEXT,
  created_at TEXT NOT NULL,
  last_seen_at TEXT
);
CREATE INDEX idx_devices_household ON devices(household_id);

-- Code à 6 chiffres à usage unique. member_id NULL : crée un nouveau membre
-- (partenaire) ; renseigné : rattache l'appareil à ce membre (autre appareil
-- de la même personne, ou code de réclamation de la migration Supabase).
CREATE TABLE pairing_codes (
  code TEXT PRIMARY KEY,
  household_id TEXT NOT NULL REFERENCES households(id),
  member_id TEXT REFERENCES members(id),
  expires_at INTEGER NOT NULL
);

-- Essais de code ratés, par IP (anti force brute).
CREATE TABLE pair_attempts (
  ip TEXT NOT NULL,
  at INTEGER NOT NULL
);
CREATE INDEX idx_pair_attempts_ip ON pair_attempts(ip, at);

CREATE TABLE sync_state (
  id INTEGER PRIMARY KEY CHECK (id = 1),
  rev INTEGER NOT NULL
);
INSERT INTO sync_state (id, rev) VALUES (1, 0);

CREATE TABLE lists (
  id TEXT PRIMARY KEY,
  household_id TEXT NOT NULL,
  name TEXT NOT NULL,
  type TEXT NOT NULL DEFAULT '',
  position INTEGER NOT NULL DEFAULT 0,
  is_private INTEGER NOT NULL DEFAULT 0,
  owner_id TEXT NOT NULL,
  created_at TEXT NOT NULL,
  updated_at TEXT NOT NULL,
  deleted_at TEXT,
  rev INTEGER NOT NULL
);
CREATE INDEX idx_lists_household_rev ON lists(household_id, rev);

CREATE TABLE items (
  id TEXT PRIMARY KEY,
  household_id TEXT NOT NULL,
  list_id TEXT NOT NULL,
  name TEXT NOT NULL,
  qty REAL,
  unit TEXT,
  category TEXT,
  note TEXT,
  recipe_title TEXT,
  completed INTEGER NOT NULL DEFAULT 0,
  added_by TEXT NOT NULL,
  last_modified_by TEXT NOT NULL,
  created_at TEXT NOT NULL,
  updated_at TEXT NOT NULL,
  deleted_at TEXT,
  rev INTEGER NOT NULL
);
CREATE INDEX idx_items_household_rev ON items(household_id, rev);
CREATE INDEX idx_items_list ON items(list_id);

CREATE TABLE list_categories (
  id TEXT PRIMARY KEY,
  household_id TEXT NOT NULL,
  name TEXT NOT NULL,
  created_by TEXT NOT NULL,
  created_at TEXT NOT NULL,
  updated_at TEXT NOT NULL,
  deleted_at TEXT,
  rev INTEGER NOT NULL
);
CREATE INDEX idx_list_categories_household_rev ON list_categories(household_id, rev);

CREATE TABLE item_categories (
  id TEXT PRIMARY KEY,
  household_id TEXT NOT NULL,
  name TEXT NOT NULL,
  created_by TEXT NOT NULL,
  created_at TEXT NOT NULL,
  updated_at TEXT NOT NULL,
  deleted_at TEXT,
  rev INTEGER NOT NULL
);
CREATE INDEX idx_item_categories_household_rev ON item_categories(household_id, rev);
