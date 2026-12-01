import { useEffect } from 'react';
import { Capacitor } from '@capacitor/core';
import { useAuth } from '../contexts/AuthContext';
import { api } from '../lib/api';
import { PushToken } from '../lib/pushToken';

// Enregistre le token FCM de l'appareil auprès du Worker (PUT /device/fcm)
// dès qu'il est appairé, pour recevoir les push {type:"sync"} (sync de
// l'app + aperçu du widget). Best-effort : une erreur ici (Firebase pas encore
// configuré, pas de réseau, etc.) ne doit jamais empêcher l'app de
// fonctionner normalement.
export function usePushRegistration() {
  const { session } = useAuth();

  useEffect(() => {
    if (!session || !Capacitor.isNativePlatform()) return;

    let cancelled = false;

    async function register() {
      try {
        // Si MagoFcmService a reçu un nouveau token pendant que l'app était
        // fermée, il a été mis de côté nativement (pas de session JS à qui
        // le donner sur le moment) : on le récupère et on l'efface d'abord.
        const pending = await PushToken.getPendingToken();
        if (pending.token) {
          await PushToken.clearPendingToken();
        }

        const { token } = pending.token ? { token: pending.token } : await PushToken.getFcmToken();
        if (cancelled || !session) return;

        await api('PUT', '/device/fcm', { fcm_token: token });
      } catch {
        // Best-effort, voir commentaire plus haut.
      }
    }

    void register();

    return () => {
      cancelled = true;
    };
  }, [session]);
}
