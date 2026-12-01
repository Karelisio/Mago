import { createContext, useContext, useEffect, useState, type ReactNode } from 'react';
import { Capacitor } from '@capacitor/core';
import { Preferences } from '@capacitor/preferences';
import { useQueryClient } from '@tanstack/react-query';
import { api, setApiToken, setUnauthorizedHandler, type PairResponse } from '../lib/api';
import { clearQueue } from '../lib/offlineQueue';
import { clearStore } from '../lib/localStore';
import { WidgetBridge } from '../lib/widgetBridge';
import { setWidgetListId } from '../hooks/useWidgetListPref';

// Appareil appairé à un foyer (plus de compte e-mail) : jeton aléatoire
// reçu à l'appairage, gardé dans Preferences et envoyé en Bearer au Worker.
// `user.id` = id du membre (la personne) : owner_id/added_by/… des lignes.
export interface DeviceSession {
  token: string;
  householdId: string;
  user: { id: string };
}

interface AuthContextValue {
  session: DeviceSession | null;
  loading: boolean;
  createHousehold: () => Promise<{ error: string | null }>;
  joinHousehold: (code: string) => Promise<{ error: string | null }>;
  signOut: () => Promise<{ error: string | null }>;
}

const AuthContext = createContext<AuthContextValue | undefined>(undefined);

const DEVICE_KEY = 'mago_device_v1';
const LEAVE_TIMEOUT_MS = 5000;

function toSession(p: PairResponse): DeviceSession {
  return { token: p.token, householdId: p.household_id, user: { id: p.member_id } };
}

function errorMessage(err: unknown): string {
  return err instanceof Error ? err.message : String(err);
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const [session, setSession] = useState<DeviceSession | null>(null);
  const [loading, setLoading] = useState(true);
  const queryClient = useQueryClient();

  // Rien du foyer ne doit rester sur le téléphone : jeton, file de sync,
  // cache local, cache React Query, aperçu et liste du widget.
  async function wipeLocal() {
    setApiToken(null);
    await Preferences.remove({ key: DEVICE_KEY }).catch(() => undefined);
    await clearQueue().catch(() => undefined);
    await clearStore().catch(() => undefined);
    queryClient.clear();
    setWidgetListId('');
    if (Capacitor.isNativePlatform()) await WidgetBridge.clearSnapshot().catch(() => undefined);
    setSession(null);
  }

  useEffect(() => {
    void Preferences.get({ key: DEVICE_KEY })
      .then(({ value }) => {
        if (!value) return;
        const stored = JSON.parse(value) as PairResponse;
        if (stored.token && stored.member_id && stored.household_id) {
          setApiToken(stored.token);
          setSession(toSession(stored));
        }
      })
      .catch(() => undefined)
      .finally(() => setLoading(false));
    // Jeton refusé par le Worker (appareil retiré du foyer) : retour à
    // l'écran d'appairage.
    setUnauthorizedHandler(() => void wipeLocal());
    return () => setUnauthorizedHandler(null);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  async function savePairing(p: PairResponse) {
    await Preferences.set({ key: DEVICE_KEY, value: JSON.stringify(p) });
    setApiToken(p.token);
    setSession(toSession(p));
  }

  async function createHousehold() {
    try {
      await savePairing(await api<PairResponse>('POST', '/pair/create', {}, null));
      return { error: null };
    } catch (err) {
      return { error: `Création impossible : ${errorMessage(err)}` };
    }
  }

  async function joinHousehold(code: string) {
    try {
      await savePairing(await api<PairResponse>('POST', '/pair/join', { code: code.trim() }, null));
      return { error: null };
    } catch (err) {
      return { error: errorMessage(err) };
    }
  }

  // Quitter le foyer sur CET appareil (Réglages, après envoi de la file) :
  // l'appareil est retiré côté Worker (plus de push), best-effort et borné
  // dans le temps (hors ligne : nettoyage local quand même).
  async function signOut(): Promise<{ error: string | null }> {
    if (session) {
      await Promise.race([
        api('DELETE', '/device').catch(() => undefined),
        new Promise((resolve) => setTimeout(resolve, LEAVE_TIMEOUT_MS)),
      ]);
    }
    await wipeLocal();
    return { error: null };
  }

  return (
    <AuthContext.Provider value={{ session, loading, createHousehold, joinHousehold, signOut }}>
      {children}
    </AuthContext.Provider>
  );
}

export function useAuth() {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error('useAuth doit être utilisé dans un AuthProvider');
  return ctx;
}
