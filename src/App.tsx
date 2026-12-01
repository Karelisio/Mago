import { Navigate, NavLink, Route, Routes, useLocation } from 'react-router-dom';
import { useAuth } from './contexts/AuthContext';
import { usePushRegistration } from './hooks/usePushRegistration';
import { useWidgetSync } from './hooks/useWidgetSync';
import { Pairing } from './pages/Pairing';
import { Lists } from './pages/Lists';
import { ListDetail } from './pages/ListDetail';
import { Settings } from './pages/Settings';
import { ImportHost } from './components/ImportSheet';
import { Snackbar } from './components/Snackbar';

function RequireAuth({ children }: { children: React.ReactNode }) {
  const { session, loading } = useAuth();
  if (loading) return <p style={{ padding: 24 }}>Chargement…</p>;
  if (!session) return <Navigate to="/pair" replace />;
  return <>{children}</>;
}

export function App() {
  const { session } = useAuth();
  const location = useLocation();
  const isGradientRoute = location.pathname.startsWith('/lists') || location.pathname.startsWith('/settings');
  usePushRegistration();
  useWidgetSync();

  return (
    <div className="app-shell">
      <div className={`app-content ${isGradientRoute ? 'gradient-bg' : ''}`}>
        <Routes>
          <Route path="/pair" element={session ? <Navigate to="/lists" replace /> : <Pairing />} />
          <Route
            path="/lists"
            element={
              <RequireAuth>
                <Lists />
              </RequireAuth>
            }
          />
          <Route
            path="/lists/:id"
            element={
              <RequireAuth>
                <ListDetail />
              </RequireAuth>
            }
          />
          <Route
            path="/settings"
            element={
              <RequireAuth>
                <Settings />
              </RequireAuth>
            }
          />
          <Route path="*" element={<Navigate to={session ? '/lists' : '/pair'} replace />} />
        </Routes>
      </div>
      {session && <ImportHost />}
      <Snackbar />
      {session && (
        <nav className="bottom-nav">
          <NavLink to="/lists" className={({ isActive }) => (isActive ? 'active' : '')}>
            Listes
          </NavLink>
          <NavLink to="/settings" className={({ isActive }) => (isActive ? 'active' : '')}>
            Réglages
          </NavLink>
        </nav>
      )}
    </div>
  );
}
