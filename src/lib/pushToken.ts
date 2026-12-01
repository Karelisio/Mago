import { registerPlugin, type PluginListenerHandle } from '@capacitor/core';

interface PushTokenPlugin {
  getFcmToken(): Promise<{ token: string }>;
  getPendingToken(): Promise<{ token: string | null }>;
  clearPendingToken(): Promise<void>;
  // Push FCM data {type:"sync"} reçu app ouverte (MagoFcmService) : SyncContext
  // relance une synchronisation.
  addListener(eventName: 'sync', listener: () => void): Promise<PluginListenerHandle>;
}

export const PushToken = registerPlugin<PushTokenPlugin>('PushToken');
