// Client HTTP du Worker Mago (worker/src/index.ts). Le jeton de l'appareil
// (obtenu à l'appairage, stocké par AuthContext) part en Bearer.

const API_URL = ((import.meta.env.VITE_API_URL as string | undefined) ?? '').replace(/\/+$/, '');

export class ApiError extends Error {
  constructor(
    public status: number,
    message: string,
  ) {
    super(message);
  }
}

let currentToken: string | null = null;
let onUnauthorized: (() => void) | null = null;

export function setApiToken(token: string | null) {
  currentToken = token;
}

// Jeton refusé (appareil retiré du foyer) : AuthContext repasse sur l'écran
// d'appairage.
export function setUnauthorizedHandler(handler: (() => void) | null) {
  onUnauthorized = handler;
}

const REQUEST_TIMEOUT_MS = 20_000;

export async function api<T>(method: string, path: string, body?: unknown, token = currentToken): Promise<T> {
  if (!API_URL) throw new ApiError(0, 'VITE_API_URL n’est pas défini (voir .env.example)');
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), REQUEST_TIMEOUT_MS);
  let res: Response;
  try {
    res = await fetch(`${API_URL}${path}`, {
      method,
      headers: {
        ...(body !== undefined ? { 'Content-Type': 'application/json' } : {}),
        ...(token ? { Authorization: `Bearer ${token}` } : {}),
      },
      body: body !== undefined ? JSON.stringify(body) : undefined,
      signal: controller.signal,
    });
  } catch (err) {
    // Réseau absent, délai dépassé : status 0 (jamais traité comme un refus).
    throw new ApiError(0, err instanceof Error ? err.message : String(err));
  } finally {
    clearTimeout(timer);
  }
  const data = (await res.json().catch(() => ({}))) as { error?: string };
  if (!res.ok) {
    if (res.status === 401 && token && token === currentToken) onUnauthorized?.();
    throw new ApiError(res.status, data.error ?? `HTTP ${res.status}`);
  }
  return data as T;
}

export interface PairResponse {
  token: string;
  member_id: string;
  household_id: string;
}

export interface MeResponse {
  member_id: string;
  household_id: string;
  members: number;
  devices: number;
}
