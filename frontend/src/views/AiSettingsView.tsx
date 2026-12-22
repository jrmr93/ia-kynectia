import React, { useCallback, useEffect, useState } from 'react';
import {
  Sparkles,
  KeyRound,
  RefreshCw,
  CheckCircle2,
  XCircle,
  ExternalLink,
  Eye,
  EyeOff,
  Save,
  PlugZap,
  AlertTriangle,
  Wand2,
  Dumbbell,
} from 'lucide-react';
import { apiRequest } from '../api/client';
import { useToast } from '../context/ToastContext';

interface GeminiConfigStatus {
  configured: boolean;
  source: 'env' | 'db' | null;
  maskedKey: string | null;
  model: string;
}

interface GeminiTestResult {
  ok: boolean;
  model: string;
  latencyMs: number;
  reply: string;
  source: 'input' | 'db' | 'env';
  availableModels: string[];
}

const DEFAULT_MODELS = [
  'gemini-3.5-flash-lite',
  'gemini-3.5-flash',
  'gemini-flash-lite-latest',
  'gemini-flash-latest',
];

export const AiSettingsView: React.FC = () => {
  const { showToast } = useToast();
  const [loading, setLoading] = useState(true);
  const [config, setConfig] = useState<GeminiConfigStatus | null>(null);
  const [apiKeyInput, setApiKeyInput] = useState('');
  const [showKey, setShowKey] = useState(false);
  const [modelInput, setModelInput] = useState('gemini-3.5-flash-lite');
  const [modelOptions, setModelOptions] = useState<string[]>(DEFAULT_MODELS);
  const [saving, setSaving] = useState(false);
  const [testing, setTesting] = useState(false);
  const [testResult, setTestResult] = useState<GeminiTestResult | null>(null);
  const [testError, setTestError] = useState<string | null>(null);

  const loadConfig = useCallback(async () => {
    setLoading(true);
    try {
      const res = await apiRequest<GeminiConfigStatus>('/exercises/gemini-config');
      setConfig(res.data);
      if (res.data?.model) {
        setModelInput(res.data.model);
        setModelOptions((prev) =>
          prev.includes(res.data.model) ? prev : [res.data.model, ...prev]
        );
      }
    } catch (err: any) {
      showToast('error', err.message || 'No se pudo cargar la configuración de IA.');
    } finally {
      setLoading(false);
    }
  }, [showToast]);

  useEffect(() => {
    loadConfig();
  }, [loadConfig]);

  const handleSave = async (e: React.FormEvent) => {
    e.preventDefault();
    const cleanKey = apiKeyInput.trim();
    if (!cleanKey && !config?.configured) {
      showToast('error', 'Ingresa tu API Key de Google Gemini.');
      return;
    }

    setSaving(true);
    setTestError(null);
    try {
      const body: Record<string, string> = {
        model: modelInput.trim() || 'gemini-3.5-flash-lite',
      };
      if (cleanKey) {
        body.apiKey = cleanKey;
      }

      const res = await apiRequest<GeminiConfigStatus>('/exercises/gemini-config', {
        method: 'PUT',
        body,
      });
      setConfig(res.data);
      setApiKeyInput('');
      setShowKey(false);
      showToast('success', `Configuración de Gemini guardada (${res.data.model}).`);
    } catch (err: any) {
      showToast('error', err.message || 'No se pudo guardar la configuración de Gemini.');
    } finally {
      setSaving(false);
    }
  };

  const handleTestConnection = async () => {
    const cleanKey = apiKeyInput.trim();
    if (!cleanKey && !config?.configured) {
      setTestResult(null);
      setTestError('Ingresa una API Key de Google Gemini antes de probar la conexión.');
      showToast('error', 'Ingresa una API Key de Google Gemini primero.');
      return;
    }

    setTesting(true);
    setTestResult(null);
    setTestError(null);
    try {
      const body: Record<string, string> = {
        model: modelInput.trim() || 'gemini-3.5-flash-lite',
      };
      if (cleanKey) {
        body.apiKey = cleanKey;
      }

      const res = await apiRequest<GeminiTestResult>('/exercises/gemini-test', {
        method: 'POST',
        body,
      });
      setTestResult(res.data);
      if (res.data.availableModels?.length > 0) {
        setModelOptions((prev) => {
          const merged = Array.from(
            new Set([res.data.model, ...DEFAULT_MODELS, ...res.data.availableModels, ...prev])
          );
          return merged;
        });
      }
      showToast('success', `Conexión exitosa con ${res.data.model} (${res.data.latencyMs} ms).`);
    } catch (err: any) {
      const msg = err.message || 'Error al probar la conexión con Google Gemini.';
      setTestError(msg);
      showToast('error', msg);
    } finally {
      setTesting(false);
    }
  };

  const formatSource = (source: 'env' | 'db' | 'input' | null) => {
    if (source === 'db') return 'Base de datos';
    if (source === 'env') return 'Variable .env';
    if (source === 'input') return 'Clave escrita (sin guardar)';
    return 'No configurada';
  };

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '20px', maxWidth: '920px' }}>
      {/* Tarjeta de estado actual */}
      <div
        className="card"
        style={{
          padding: '20px 24px',
          background: 'linear-gradient(135deg, rgba(37, 99, 235, 0.16) 0%, rgba(0, 224, 255, 0.06) 100%)',
          border: '1px solid rgba(0, 224, 255, 0.28)',
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'space-between',
          gap: '16px',
          flexWrap: 'wrap',
        }}
      >
        <div style={{ display: 'flex', alignItems: 'center', gap: '14px' }}>
          <div
            style={{
              width: '48px',
              height: '48px',
              borderRadius: '12px',
              background: 'rgba(0, 242, 254, 0.12)',
              border: '1px solid rgba(0, 242, 254, 0.35)',
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'center',
              flexShrink: 0,
            }}
          >
            <Sparkles size={24} color="var(--accent-cyan)" />
          </div>
          <div>
            <div style={{ display: 'flex', alignItems: 'center', gap: '10px', flexWrap: 'wrap' }}>
              <h2 style={{ fontSize: '1.1rem', fontWeight: 700, color: '#ffffff', margin: 0 }}>
                Google Gemini AI
              </h2>
              {loading ? (
                <span className="badge badge-secondary">Verificando...</span>
              ) : config?.configured ? (
                <span className="badge badge-success" style={{ display: 'inline-flex', alignItems: 'center', gap: '5px' }}>
                  <CheckCircle2 size={12} /> Configurado
                </span>
              ) : (
                <span className="badge badge-warning" style={{ display: 'inline-flex', alignItems: 'center', gap: '5px' }}>
                  <AlertTriangle size={12} /> API Key requerida
                </span>
              )}
            </div>
            <p style={{ margin: '4px 0 0', fontSize: '0.84rem', color: 'var(--text-secondary)' }}>
              {loading
                ? 'Consultando configuración en PostgreSQL...'
                : config?.configured
                ? `Modelo activo: ${config.model} • Origen: ${formatSource(config.source)} • Clave: ${config.maskedKey}`
                : 'Ingresa tu API Key de Google AI Studio para habilitar las funciones de inteligencia artificial.'}
            </p>
          </div>
        </div>

        <a
          href="https://aistudio.google.com/app/apikey"
          target="_blank"
          rel="noopener noreferrer"
          className="btn btn-secondary btn-sm"
          style={{ display: 'inline-flex', alignItems: 'center', gap: '6px', textDecoration: 'none' }}
        >
          <ExternalLink size={14} />
          <span>Obtener API Key</span>
        </a>
      </div>

      {/* Formulario de configuración */}
      <form className="card" onSubmit={handleSave} style={{ padding: '24px', display: 'flex', flexDirection: 'column', gap: '18px' }}>
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', flexWrap: 'wrap', gap: '8px' }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: '10px' }}>
            <KeyRound size={19} color="var(--accent-cyan)" />
            <h3 style={{ margin: 0, fontSize: '1rem', fontWeight: 700, color: '#ffffff' }}>
              Configuración de API y Modelo
            </h3>
          </div>
          <button
            type="button"
            className="btn btn-secondary btn-sm"
            onClick={loadConfig}
            disabled={loading}
            title="Recargar configuración actual"
          >
            <RefreshCw size={15} className={loading ? 'spin-animation' : ''} />
          </button>
        </div>

        <div className="form-group" style={{ marginBottom: 0 }}>
          <label className="form-label">API Key de Google Gemini</label>
          <div style={{ position: 'relative', display: 'flex', alignItems: 'center' }}>
            <input
              type={showKey ? 'text' : 'password'}
              className="form-input"
              value={apiKeyInput}
              onChange={(e) => setApiKeyInput(e.target.value)}
              placeholder={
                config?.configured
                  ? `Dejar vacío para conservar la clave actual (${config.maskedKey})`
                  : 'Pega aquí tu GEMINI_API_KEY (AIza...)'
              }
              autoComplete="off"
              style={{ paddingRight: '44px' }}
            />
            <button
              type="button"
              onClick={() => setShowKey((v) => !v)}
              title={showKey ? 'Ocultar API Key' : 'Mostrar API Key'}
              style={{
                position: 'absolute',
                right: '10px',
                background: 'none',
                border: 'none',
                color: 'var(--text-muted)',
                cursor: 'pointer',
                display: 'flex',
                alignItems: 'center',
                padding: '4px',
              }}
            >
              {showKey ? <EyeOff size={17} /> : <Eye size={17} />}
            </button>
          </div>
          <span style={{ fontSize: '0.76rem', color: 'var(--text-muted)', marginTop: '6px', display: 'block' }}>
            La clave se almacena de forma persistente en la tabla <code style={{ color: 'var(--accent-cyan)' }}>app_settings</code> de PostgreSQL y nunca se muestra completa en el navegador.
          </span>
        </div>

        <div className="form-group" style={{ marginBottom: 0 }}>
          <label className="form-label">Modelo de Gemini</label>
          <select
            className="form-select"
            value={modelInput}
            onChange={(e) => setModelInput(e.target.value)}
          >
            {modelOptions.map((m) => (
              <option key={m} value={m}>
                {m === 'gemini-3.5-flash-lite' ? `${m} (Recomendado)` : m}
              </option>
            ))}
          </select>
          <span style={{ fontSize: '0.76rem', color: 'var(--text-muted)', marginTop: '6px', display: 'block' }}>
            Al ejecutar el test de conexión se actualiza automáticamente la lista de modelos disponibles para tu API Key.
          </span>
        </div>

        <div style={{ display: 'flex', alignItems: 'center', gap: '12px', flexWrap: 'wrap', paddingTop: '6px' }}>
          <button
            type="submit"
            className="btn btn-primary"
            disabled={saving || testing}
            style={{ display: 'inline-flex', alignItems: 'center', gap: '8px' }}
          >
            {saving ? <RefreshCw size={16} className="spin-animation" /> : <Save size={16} />}
            <span>{saving ? 'Guardando...' : 'Guardar Configuración'}</span>
          </button>

          <button
            type="button"
            className="btn btn-secondary"
            onClick={handleTestConnection}
            disabled={testing || saving}
            style={{
              display: 'inline-flex',
              alignItems: 'center',
              gap: '8px',
              borderColor: 'rgba(0, 242, 254, 0.35)',
              color: 'var(--accent-cyan)',
            }}
          >
            {testing ? <RefreshCw size={16} className="spin-animation" /> : <PlugZap size={16} />}
            <span>{testing ? 'Probando conexión...' : 'Probar Conexión'}</span>
          </button>
        </div>

        {/* Resultado del test de conexión */}
        {testResult && (
          <div
            style={{
              padding: '14px 16px',
              borderRadius: '10px',
              background: 'rgba(16, 185, 129, 0.1)',
              border: '1px solid rgba(16, 185, 129, 0.35)',
              display: 'flex',
              flexDirection: 'column',
              gap: '6px',
            }}
          >
            <div style={{ display: 'flex', alignItems: 'center', gap: '8px', color: '#10b981', fontWeight: 700, fontSize: '0.9rem' }}>
              <CheckCircle2 size={18} />
              <span>Conexión verificada correctamente</span>
            </div>
            <div style={{ fontSize: '0.82rem', color: 'var(--text-secondary)', display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(180px, 1fr))', gap: '6px', marginTop: '4px' }}>
              <div><strong style={{ color: '#ffffff' }}>Modelo:</strong> {testResult.model}</div>
              <div><strong style={{ color: '#ffffff' }}>Latencia:</strong> {testResult.latencyMs} ms</div>
              <div><strong style={{ color: '#ffffff' }}>Origen:</strong> {formatSource(testResult.source)}</div>
              <div><strong style={{ color: '#ffffff' }}>Modelos detectados:</strong> {testResult.availableModels.length}</div>
            </div>
            <div style={{ fontSize: '0.8rem', color: 'var(--text-muted)', marginTop: '4px' }}>
              Respuesta de Gemini: <span style={{ color: '#ffffff' }}>"{testResult.reply}"</span>
            </div>
          </div>
        )}

        {testError && (
          <div
            style={{
              padding: '14px 16px',
              borderRadius: '10px',
              background: 'rgba(239, 68, 68, 0.1)',
              border: '1px solid rgba(239, 68, 68, 0.35)',
              display: 'flex',
              alignItems: 'flex-start',
              gap: '10px',
            }}
          >
            <XCircle size={18} color="#ef4444" style={{ flexShrink: 0, marginTop: '2px' }} />
            <div style={{ fontSize: '0.84rem', color: '#fca5a5', lineHeight: 1.45 }}>
              <div style={{ fontWeight: 700, color: '#ef4444', marginBottom: '2px' }}>Error de conexión</div>
              <div>{testError}</div>
            </div>
          </div>
        )}
      </form>

      {/* Funciones activas */}
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(260px, 1fr))', gap: '14px' }}>
        <div className="card" style={{ padding: '18px' }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: '10px', marginBottom: '8px' }}>
            <Dumbbell size={18} color="var(--accent-cyan)" />
            <strong style={{ color: '#ffffff', fontSize: '0.92rem' }}>Autocompletado de Ejercicios</strong>
          </div>
          <p style={{ margin: 0, fontSize: '0.8rem', color: 'var(--text-secondary)', lineHeight: 1.5 }}>
            Solo con el nombre del ejercicio, Gemini asigna el músculo principal, músculos secundarios, implementos, dificultad, tipo, descripción, instrucciones y seguridad.
          </p>
        </div>

        <div className="card" style={{ padding: '18px' }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: '10px', marginBottom: '8px' }}>
            <Wand2 size={18} color="#10b981" />
            <strong style={{ color: '#ffffff', fontSize: '0.92rem' }}>Prompts en Español para Google Flow</strong>
          </div>
          <p style={{ margin: 0, fontSize: '0.8rem', color: 'var(--text-secondary)', lineHeight: 1.5 }}>
            Genera y almacena en cada ejercicio el prompt en español listo para pegar en Google Flow junto con el logo oficial de Kynectia, eligiendo atleta hombre o mujer.
          </p>
        </div>
      </div>
    </div>
  );
};
