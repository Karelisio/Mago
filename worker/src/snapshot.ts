// Aperçu du widget envoyé dans le push (même format que
// WidgetBridgePlugin.updateSnapshot côté app, voir useWidgetSync.ts) :
// {list_id, list_name, user_id, total, remaining, items}, items = articles
// non cochés réduits à {id, list_id, name, qty, unit, completed}.

// Identique à WIDGET_MAX_ITEMS de useWidgetSync.ts et aux 20 lignes de
// widget_list_glance.xml / MagoWidgetProvider.kt.
export const WIDGET_MAX_ITEMS = 20;

// Charge data FCM limitée à 4 Ko : marge pour l'enveloppe.
export const FCM_DATA_BUDGET_BYTES = 3500;

export interface SnapshotItem {
  id: string;
  list_id: string;
  name: string;
  qty: number | null;
  unit: string | null;
  completed: boolean;
}

const encoder = new TextEncoder();

// `items` : articles non supprimés de la liste, déjà triés comme l'app.
// Retourne les données FCM ({type, snapshot}) sous le budget, en retirant
// des articles en fin d'aperçu si besoin (total/remaining restent exacts).
export function buildSyncData(
  list: { id: string; name: string },
  items: SnapshotItem[],
  userId: string,
): Record<string, string> {
  const unchecked = items.filter((i) => !i.completed);
  const shown = unchecked.slice(0, WIDGET_MAX_ITEMS);
  const snapshot = {
    list_id: list.id,
    list_name: list.name,
    user_id: userId,
    total: items.length,
    remaining: unchecked.length,
    items: shown,
  };
  let data = { type: 'sync', snapshot: JSON.stringify(snapshot) };
  while (shown.length > 0 && encoder.encode(JSON.stringify(data)).length > FCM_DATA_BUDGET_BYTES) {
    shown.pop();
    data = { type: 'sync', snapshot: JSON.stringify(snapshot) };
  }
  return data;
}
