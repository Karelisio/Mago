import { useState, type FormEvent } from 'react';
import { useAuth } from '../contexts/AuthContext';
import { MagoIcon } from '../components/MagoIcon';

// Premier lancement (ou après avoir quitté le foyer) : ce téléphone crée le
// foyer, ou rejoint celui de l'autre avec le code à 6 chiffres affiché dans
// ses Réglages. Plus de compte ni d'e-mail.
export function Pairing() {
  const { createHousehold, joinHousehold } = useAuth();
  const [code, setCode] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState<'create' | 'join' | null>(null);

  async function handleCreate() {
    setBusy('create');
    setError(null);
    const { error } = await createHousehold();
    setBusy(null);
    if (error) setError(error);
  }

  async function handleJoin(e: FormEvent) {
    e.preventDefault();
    setBusy('join');
    setError(null);
    const { error } = await joinHousehold(code);
    setBusy(null);
    if (error) setError(error);
  }

  return (
    <div style={{ display: 'flex', flexDirection: 'column', justifyContent: 'center', height: '100%', padding: 24, gap: 16 }}>
      <div style={{ display: 'flex', alignItems: 'center', gap: 12 }}>
        <MagoIcon size={40} />
        <h1 style={{ color: 'var(--md-primary)', margin: 0 }}>Mago</h1>
      </div>

      <form className="card" onSubmit={handleJoin} style={{ display: 'flex', flexDirection: 'column', gap: 12 }}>
        <strong>Rejoindre un foyer</strong>
        <label htmlFor="pair-code" style={{ fontSize: 13, color: 'var(--md-on-surface-variant)' }}>
          Code à 6 chiffres affiché sur l’autre téléphone (Réglages → Foyer)
        </label>
        <input
          id="pair-code"
          inputMode="numeric"
          autoComplete="one-time-code"
          maxLength={6}
          value={code}
          onChange={(e) => setCode(e.target.value.replace(/\D/g, ''))}
          placeholder="123456"
          style={{ fontSize: 24, letterSpacing: 8, textAlign: 'center' }}
        />
        <button type="submit" className="btn-primary" disabled={busy !== null || code.length !== 6}>
          {busy === 'join' ? 'Connexion…' : 'Rejoindre'}
        </button>
      </form>

      <div className="card" style={{ display: 'flex', flexDirection: 'column', gap: 12 }}>
        <strong>Premier téléphone ?</strong>
        <p style={{ margin: 0, fontSize: 13, color: 'var(--md-on-surface-variant)' }}>
          Crée le foyer ici, puis affiche un code dans Réglages pour y ajouter l’autre téléphone.
        </p>
        <button className="btn-text" onClick={handleCreate} disabled={busy !== null}>
          {busy === 'create' ? 'Création…' : 'Créer un foyer'}
        </button>
      </div>

      {error && (
        <p role="alert" style={{ color: 'var(--md-error)', margin: 0 }}>
          {error}
        </p>
      )}
    </div>
  );
}
