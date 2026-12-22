import React, { useEffect, useState } from 'react';
import { Globe, Wifi, RefreshCw, CheckCircle2, Smartphone, Tv, ShieldCheck, Save } from 'lucide-react';
import { apiRequest } from '../api/client';
import { useToast } from '../context/ToastContext';

export const AppConnectionView: React.FC = () => {
  const { showToast } = useToast();
  const [appConnectionMode, setAppConnectionMode] = useState<'internet' | 'lan'>('internet');
  const [loading, setLoading] = useState(true);
  const [savingConnMode, setSavingConnMode] = useState(false);

  const [googleWebClientId, setGoogleWebClientId] = useState('');
  const [googleConfigured, setGoogleConfigured] = useState(false);
  const [savingGoogle, setSavingGoogle] = useState(false);

  const loadConnectionMode = async () => {
    setLoading(true);
    try {
      const [res, gRes] = await Promise.all([
        apiRequest<{ mode: 'internet' | 'lan' }>('/sync/connection-mode'),
        apiRequest<{ configured: boolean; webClientId: string }>('/auth/google-config'),
      ]);
      if (res?.data?.mode === 'lan' || res?.data?.mode === 'internet') {
        setAppConnectionMode(res.data.mode);
      }
      if (gRes?.data) {
        setGoogleWebClientId(gRes.data.webClientId || '');
        setGoogleConfigured(Boolean(gRes.data.configured));
      }
    } catch (err: any) {
      showToast('error', err.message || 'No se pudo consultar la configuración actual.');
    } finally {
      setLoading(false);
    }
  };

  const handleSaveGoogleClientId = async (e: React.FormEvent) => {
    e.preventDefault();
    setSavingGoogle(true);
    try {
      const res = await apiRequest<{ configured: boolean; webClientId: string }>('/auth/google-config', {
        method: 'PUT',
        body: { webClientId: googleWebClientId.trim() },
      });
      setGoogleWebClientId(res.data.webClientId || '');
      setGoogleConfigured(Boolean(res.data.configured));
      showToast(
        'success',
        res.data.configured
          ? 'Client ID Web de Google guardado. La app móvil ya puede iniciar sesión con Google.'
          : 'Client ID Web de Google limpiado.'
      );
    } catch (err: any) {
      showToast('error', err.message || 'No se pudo guardar el Client ID Web de Google.');
    } finally {
      setSavingGoogle(false);
    }
  };

  useEffect(() => {
    loadConnectionMode();
  }, []);

  const handleChangeConnectionMode = async (mode: 'internet' | 'lan') => {
    if (mode === appConnectionMode || savingConnMode) return;
    setSavingConnMode(true);
    try {
      await apiRequest('/sync/connection-mode', { method: 'PUT', body: { mode } });
      setAppConnectionMode(mode);
      showToast(
        'success',
        `Conexión global de las apps cambiada a ${mode === 'internet' ? 'Internet (HTTPS)' : 'Red Local (LAN)'}.`
      );
    } catch (err: any) {
      showToast('error', err.message || 'No se pudo actualizar el modo de conexión.');
    } finally {
      setSavingConnMode(false);
    }
  };

  return (
    <div className="page-container" style={{ maxWidth: '920px' }}>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '22px', flexWrap: 'wrap', gap: '12px' }}>
        <div>
          <h2 style={{ fontSize: '1.5rem', fontWeight: 700, color: '#ffffff' }}>Conexión Apps</h2>
          <p style={{ color: 'var(--text-secondary)', fontSize: '0.86rem' }}>
            Configura el modo de red global para las aplicaciones Android TV y Android Mobile.
          </p>
        </div>
        <button onClick={loadConnectionMode} className="btn btn-secondary btn-sm" disabled={loading}>
          <RefreshCw size={15} className={loading ? 'spin-animation' : ''} />
          <span>Actualizar</span>
        </button>
      </div>

      {/* Tarjeta principal de selección */}
      <div
        className="card"
        style={{
          padding: '22px 24px',
          marginBottom: '20px',
          display: 'flex',
          flexWrap: 'wrap',
          alignItems: 'center',
          justifyContent: 'space-between',
          gap: '18px',
          border: appConnectionMode === 'internet'
            ? '1px solid rgba(56, 189, 248, 0.4)'
            : '1px solid rgba(245, 158, 11, 0.4)',
        }}
      >
        <div style={{ display: 'flex', alignItems: 'center', gap: '14px', flex: '1 1 320px' }}>
          <div
            style={{
              padding: '14px',
              borderRadius: '14px',
              background: appConnectionMode === 'internet' ? 'rgba(56, 189, 248, 0.15)' : 'rgba(245, 158, 11, 0.15)',
              color: appConnectionMode === 'internet' ? '#38bdf8' : '#f59e0b',
            }}
          >
            {appConnectionMode === 'internet' ? <Globe size={28} /> : <Wifi size={28} />}
          </div>
          <div>
            <div style={{ display: 'flex', alignItems: 'center', gap: '8px', flexWrap: 'wrap', marginBottom: '4px' }}>
              <h4 style={{ fontSize: '1.05rem', fontWeight: 700, color: '#ffffff', margin: 0 }}>
                Modo de Conexión de las Apps (Android TV y Mobile)
              </h4>
              <span className={`badge ${appConnectionMode === 'internet' ? 'badge-info' : 'badge-warning'}`}>
                {appConnectionMode === 'internet' ? 'Internet (HTTPS)' : 'Red Local (LAN)'}
              </span>
            </div>
            <p style={{ fontSize: '0.82rem', color: 'var(--text-secondary)', margin: 0, lineHeight: 1.5 }}>
              Controla si las apps de los usuarios se conectan por <strong>Internet (https://kynectia.maldo.uk)</strong> o por <strong>Red Local LAN (192.168.20.8)</strong>. Los usuarios <em>Desarrollador</em> conservan además el switch manual en sus Ajustes.
            </p>
          </div>
        </div>

        <div style={{ display: 'flex', gap: '10px', alignItems: 'center', flexWrap: 'wrap' }}>
          <button
            type="button"
            disabled={savingConnMode || loading}
            onClick={() => handleChangeConnectionMode('internet')}
            className={`btn btn-sm ${appConnectionMode === 'internet' ? 'btn-primary' : 'btn-secondary'}`}
          >
            <Globe size={15} />
            <span>Internet (HTTPS)</span>
          </button>
          <button
            type="button"
            disabled={savingConnMode || loading}
            onClick={() => handleChangeConnectionMode('lan')}
            className={`btn btn-sm ${appConnectionMode === 'lan' ? 'btn-primary' : 'btn-secondary'}`}
          >
            <Wifi size={15} />
            <span>Red Local (LAN)</span>
          </button>
        </div>
      </div>

      {/* Tarjetas comparativas */}
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(270px, 1fr))', gap: '16px' }}>
        <div
          className="card"
          style={{
            padding: '18px 20px',
            borderColor: appConnectionMode === 'internet' ? 'rgba(56, 189, 248, 0.45)' : 'var(--border-subtle)',
          }}
        >
          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: '8px' }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: '8px', color: '#38bdf8', fontWeight: 700 }}>
              <Globe size={18} />
              <span>Internet (HTTPS)</span>
            </div>
            {appConnectionMode === 'internet' && <CheckCircle2 size={18} color="#10b981" />}
          </div>
          <p style={{ margin: 0, fontSize: '0.8rem', color: 'var(--text-secondary)', lineHeight: 1.5 }}>
            Endpoint: <code style={{ color: 'var(--accent-cyan)' }}>https://kynectia.maldo.uk</code>
            <br />
            Recomendado para clientes fuera de la red local con acceso cifrado.
          </p>
        </div>

        <div
          className="card"
          style={{
            padding: '18px 20px',
            borderColor: appConnectionMode === 'lan' ? 'rgba(245, 158, 11, 0.45)' : 'var(--border-subtle)',
          }}
        >
          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: '8px' }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: '8px', color: '#f59e0b', fontWeight: 700 }}>
              <Wifi size={18} />
              <span>Red Local (LAN)</span>
            </div>
            {appConnectionMode === 'lan' && <CheckCircle2 size={18} color="#10b981" />}
          </div>
          <p style={{ margin: 0, fontSize: '0.8rem', color: 'var(--text-secondary)', lineHeight: 1.5 }}>
            Endpoint: <code style={{ color: '#f59e0b' }}>http://192.168.20.8:4000</code>
            <br />
            Máxima velocidad dentro del gimnasio / red Wi-Fi local.
          </p>
        </div>
      </div>

      <div
        className="card"
        style={{
          marginTop: '16px',
          padding: '14px 18px',
          display: 'flex',
          alignItems: 'center',
          gap: '12px',
          fontSize: '0.8rem',
          color: 'var(--text-secondary)',
        }}
      >
        <Tv size={18} color="var(--accent-cyan)" />
        <Smartphone size={18} color="var(--accent-cyan)" />
        <span>
          Los cambios se aplican en tiempo real a través del canal de sincronización en PostgreSQL (`app_settings.app_connection_mode`).
        </span>
      </div>

      {/* Configuración de Google Sign-In (Client ID Web) */}
      <div
        className="card"
        style={{
          marginTop: '20px',
          padding: '20px 24px',
          border: googleConfigured
            ? '1px solid rgba(16, 185, 129, 0.4)'
            : '1px solid rgba(56, 189, 248, 0.35)',
        }}
      >
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', flexWrap: 'wrap', gap: '10px', marginBottom: '12px' }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: '10px' }}>
            <ShieldCheck size={22} color={googleConfigured ? '#10b981' : '#38bdf8'} />
            <div>
              <h4 style={{ margin: 0, fontSize: '1.02rem', fontWeight: 700, color: '#ffffff' }}>
                Registro e Inicio de Sesión con Google (Atletas)
              </h4>
              <p style={{ margin: 0, fontSize: '0.78rem', color: 'var(--text-secondary)' }}>
                OAuth Client ID de tipo <strong>Web</strong> de Google Cloud Console (la app móvil lo obtiene automáticamente).
              </p>
            </div>
          </div>
          <span className={`badge ${googleConfigured ? 'badge-success' : 'badge-warning'}`}>
            {googleConfigured ? 'Configurado' : 'Pendiente de configurar'}
          </span>
        </div>

        <form onSubmit={handleSaveGoogleClientId} style={{ display: 'flex', gap: '10px', flexWrap: 'wrap', alignItems: 'center' }}>
          <input
            type="text"
            className="form-input"
            style={{ flex: '1 1 320px' }}
            placeholder="Ej. 1234567890-abcdef.apps.googleusercontent.com"
            value={googleWebClientId}
            onChange={(e) => setGoogleWebClientId(e.target.value)}
            disabled={loading || savingGoogle}
          />
          <button
            type="submit"
            className="btn btn-primary btn-sm"
            disabled={loading || savingGoogle}
            style={{ display: 'inline-flex', alignItems: 'center', gap: '6px', padding: '9px 14px' }}
          >
            {savingGoogle ? <RefreshCw size={14} className="spin-animation" /> : <Save size={14} />}
            <span>{savingGoogle ? 'Guardando...' : 'Guardar Client ID'}</span>
          </button>
        </form>
      </div>
    </div>
  );
};
