import React, { useEffect, useState } from 'react';
import { apiRequest, getMediaUrl } from '../api/client';
import type { Ad } from '../types';
import { useToast } from '../context/ToastContext';
import { Modal } from '../components/Modal';
import { ConfirmDialog } from '../components/ConfirmDialog';
import { ImageUpload } from '../components/ImageUpload';
import {
  Megaphone,
  Plus,
  Edit2,
  Trash2,
  Power,
  RefreshCw,
  ExternalLink,
  Eye,
  MousePointer,
  Calendar,
  Sparkles,
  ImagePlus,
  Clock,
  Save,
  Smartphone,
  Tv,
} from 'lucide-react';

interface AdsSettingsState {
  enabled: boolean;
  intervalSeconds: number;
  minDisplaySeconds: number;
  showOnMobile: boolean;
  showOnTv: boolean;
}

export const AdsView: React.FC = () => {
  const { showToast } = useToast();

  const [ads, setAds] = useState<Ad[]>([]);
  const [loading, setLoading] = useState(true);
  const [placementFilter, setPlacementFilter] = useState('all');
  const [isFormOpen, setIsFormOpen] = useState(false);
  const [editingAd, setEditingAd] = useState<Ad | null>(null);
  const [deleteAd, setDeleteAd] = useState<Ad | null>(null);
  const [actionLoading, setActionLoading] = useState(false);
  const [generatingCover, setGeneratingCover] = useState(false);
  const [coverIncludeText, setCoverIncludeText] = useState(true);
  const [coverNotes, setCoverNotes] = useState('');
  const [adsSettings, setAdsSettings] = useState<AdsSettingsState>({
    enabled: true,
    intervalSeconds: 300,
    minDisplaySeconds: 5,
    showOnMobile: true,
    showOnTv: true,
  });
  const [savingSettings, setSavingSettings] = useState(false);

  const [formData, setFormData] = useState({
    title: '',
    description: '',
    mediaUrl: '',
    destinationUrl: '',
    placement: 'banner_home' as Ad['placement'],
    priority: 1,
    startsAt: new Date().toISOString().split('T')[0],
    endsAt: new Date(Date.now() + 30 * 24 * 60 * 60 * 1000).toISOString().split('T')[0],
    isActive: true,
  });

  const fetchAds = async () => {
    setLoading(true);
    try {
      const params: any = {};
      if (placementFilter !== 'all') params.placement = placementFilter;

      const [res, settingsRes] = await Promise.all([
        apiRequest<Ad[]>('/ads', { params }),
        apiRequest<AdsSettingsState>('/ads/settings'),
      ]);
      setAds(res.data);
      if (settingsRes?.data) {
        setAdsSettings(settingsRes.data);
      }
    } catch (err: any) {
      showToast('error', err.message || 'Error al obtener anuncios.');
    } finally {
      setLoading(false);
    }
  };

  const handleSaveAdsSettings = async () => {
    setSavingSettings(true);
    try {
      const payload = {
        enabled: adsSettings.enabled,
        intervalSeconds: Math.max(15, Math.min(86400, Number(adsSettings.intervalSeconds) || 300)),
        minDisplaySeconds: Math.max(0, Math.min(60, Number(adsSettings.minDisplaySeconds) || 0)),
        showOnMobile: adsSettings.showOnMobile,
        showOnTv: adsSettings.showOnTv,
      };
      const res = await apiRequest<AdsSettingsState>('/ads/settings', {
        method: 'PUT',
        body: payload,
      });
      if (res?.data) {
        setAdsSettings(res.data);
      }
      showToast('success', 'Configuración de emisión y frecuencia de publicidad guardada.');
    } catch (err: any) {
      showToast('error', err.message || 'No se pudo guardar la configuración de publicidad.');
    } finally {
      setSavingSettings(false);
    }
  };

  useEffect(() => {
    fetchAds();
  }, [placementFilter]);

  const handleOpenCreate = () => {
    setEditingAd(null);
    setFormData({
      title: '',
      description: '',
      mediaUrl: '',
      destinationUrl: '',
      placement: 'banner_home',
      priority: 1,
      startsAt: new Date().toISOString().split('T')[0],
      endsAt: new Date(Date.now() + 30 * 24 * 60 * 60 * 1000).toISOString().split('T')[0],
      isActive: true,
    });
    setIsFormOpen(true);
  };

  const handleOpenEdit = (ad: Ad) => {
    setEditingAd(ad);
    setFormData({
      title: ad.title,
      description: ad.description || '',
      mediaUrl: ad.media_url,
      destinationUrl: ad.destination_url || '',
      placement: ad.placement,
      priority: ad.priority,
      startsAt: ad.starts_at.split('T')[0],
      endsAt: ad.ends_at.split('T')[0],
      isActive: ad.is_active,
    });
    setIsFormOpen(true);
  };

  const handleSave = async (e: React.FormEvent) => {
    e.preventDefault();
    setActionLoading(true);
    try {
      if (editingAd) {
        await apiRequest(`/ads/${editingAd.id}`, { method: 'PUT', body: formData });
        showToast('success', 'Anuncio actualizado.');
      } else {
        await apiRequest('/ads', { method: 'POST', body: formData });
        showToast('success', 'Anuncio creado con éxito.');
      }
      setIsFormOpen(false);
      fetchAds();
    } catch (err: any) {
      showToast('error', err.message || 'Error al guardar el anuncio.');
    } finally {
      setActionLoading(false);
    }
  };

  const handleToggleActive = async (ad: Ad) => {
    try {
      await apiRequest(`/ads/${ad.id}/toggle-active`, {
        method: 'PATCH',
        body: { isActive: !ad.is_active },
      });
      showToast('success', `Anuncio ${!ad.is_active ? 'activado' : 'desactivado'}.`);
      fetchAds();
    } catch (err: any) {
      showToast('error', err.message || 'Error al cambiar estado.');
    }
  };

  const handleDelete = async () => {
    if (!deleteAd) return;
    setActionLoading(true);
    try {
      await apiRequest(`/ads/${deleteAd.id}`, { method: 'DELETE' });
      showToast('success', 'Anuncio eliminado correctamente.');
      setDeleteAd(null);
      fetchAds();
    } catch (err: any) {
      showToast('error', err.message || 'Error al eliminar anuncio.');
    } finally {
      setActionLoading(false);
    }
  };

  const getPlacementLabel = (p: string) => {
    switch (p) {
      case 'banner_home': return 'Banner Principal Inicio';
      case 'interstitial_workout': return 'Intersticial Post-Rutina';
      case 'sidebar': return 'Barra Lateral';
      case 'footer': return 'Pie de Aplicación';
      default: return p;
    }
  };

  const handleGenerateCover = async () => {
    const cleanTitle = formData.title.trim();
    if (cleanTitle.length < 2) {
      showToast('error', 'Escribe primero el título del anuncio para generar su imagen.');
      return;
    }
    setGeneratingCover(true);
    try {
      const res = await apiRequest<{ mediaUrl: string; model: string; aspectRatio: string }>('/ads/generate-cover', {
        method: 'POST',
        body: {
          title: cleanTitle,
          description: formData.description || undefined,
          placement: formData.placement,
          includeText: coverIncludeText,
          extraNotes: coverNotes.trim() || undefined,
        },
      });
      setFormData((prev) => ({ ...prev, mediaUrl: res.data.mediaUrl }));
      showToast('success', `Banner publicitario generado con IA (${res.data.model}, ${res.data.aspectRatio}).`);
    } catch (err: any) {
      showToast('error', err.message || 'No se pudo generar la imagen publicitaria con IA.');
    } finally {
      setGeneratingCover(false);
    }
  };

  return (
    <div className="page-container">
      {/* Encabezado */}
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '20px', flexWrap: 'wrap', gap: '12px' }}>
        <p style={{ color: 'var(--text-secondary)', fontSize: '0.85rem', margin: 0 }}>
          Control de banners, marcas patrocinadas, fechas de vigencia y analíticas de impresiones/clics ({ads.length} anuncios).
        </p>
        <button onClick={handleOpenCreate} className="btn btn-primary">
          <Plus size={18} />
          <span>Nuevo Anuncio</span>
        </button>
      </div>

      {/* Configuración global de emisión y frecuencia (solo planes con publicidad activa) */}
      <div
        className="card"
        style={{
          marginBottom: '20px',
          padding: '18px 20px',
          border: adsSettings.enabled ? '1px solid rgba(0, 242, 254, 0.35)' : '1px solid var(--border-subtle)',
        }}
      >
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: '12px', marginBottom: '14px' }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: '10px' }}>
            <Clock size={18} color="var(--accent-cyan)" />
            <div>
              <h4 style={{ margin: 0, fontSize: '0.95rem', fontWeight: 700, color: '#ffffff' }}>
                Emisión y Frecuencia en Apps (Planes con Publicidad)
              </h4>
              <p style={{ margin: 0, fontSize: '0.76rem', color: 'var(--text-muted)' }}>
                Se muestra únicamente en cuentas cuyo plan tenga desactivado <strong>"Sin publicidad"</strong>.
              </p>
            </div>
          </div>
          <label style={{ display: 'flex', alignItems: 'center', gap: '8px', cursor: 'pointer', fontSize: '0.84rem', fontWeight: 700, color: adsSettings.enabled ? 'var(--accent-green)' : 'var(--text-muted)' }}>
            <input
              type="checkbox"
              checked={adsSettings.enabled}
              onChange={(e) => setAdsSettings((prev) => ({ ...prev, enabled: e.target.checked }))}
              style={{ width: '17px', height: '17px', accentColor: '#10b981', cursor: 'pointer' }}
            />
            {adsSettings.enabled ? 'Publicidad Activa' : 'Publicidad Pausada'}
          </label>
        </div>

        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(220px, 1fr))', gap: '14px', alignItems: 'end' }}>
          <div className="form-group" style={{ marginBottom: 0 }}>
            <label className="form-label" style={{ fontSize: '0.76rem' }}>
              Mostrar cada (segundos)
            </label>
            <input
              type="number"
              min={15}
              max={86400}
              className="form-input"
              value={adsSettings.intervalSeconds}
              onChange={(e) =>
                setAdsSettings((prev) => ({ ...prev, intervalSeconds: Math.max(15, parseInt(e.target.value, 10) || 15) }))
              }
            />
            <div style={{ display: 'flex', gap: '5px', flexWrap: 'wrap', marginTop: '6px' }}>
              {[
                { label: '1 min', s: 60 },
                { label: '3 min', s: 180 },
                { label: '5 min', s: 300 },
                { label: '10 min', s: 600 },
                { label: '15 min', s: 900 },
              ].map((preset) => (
                <button
                  key={preset.s}
                  type="button"
                  className={`btn btn-sm ${adsSettings.intervalSeconds === preset.s ? 'btn-primary' : 'btn-secondary'}`}
                  style={{ fontSize: '0.68rem', padding: '2px 7px' }}
                  onClick={() => setAdsSettings((prev) => ({ ...prev, intervalSeconds: preset.s }))}
                >
                  {preset.label}
                </button>
              ))}
            </div>
          </div>

          <div className="form-group" style={{ marginBottom: 0 }}>
            <label className="form-label" style={{ fontSize: '0.76rem' }}>
              Tiempo obligatorio antes de cerrar (seg)
            </label>
            <input
              type="number"
              min={0}
              max={60}
              className="form-input"
              value={adsSettings.minDisplaySeconds}
              onChange={(e) =>
                setAdsSettings((prev) => ({ ...prev, minDisplaySeconds: Math.max(0, Math.min(60, parseInt(e.target.value, 10) || 0)) }))
              }
            />
            <div style={{ display: 'flex', gap: '5px', flexWrap: 'wrap', marginTop: '6px' }}>
              {[3, 5, 8, 10].map((sec) => (
                <button
                  key={sec}
                  type="button"
                  className={`btn btn-sm ${adsSettings.minDisplaySeconds === sec ? 'btn-primary' : 'btn-secondary'}`}
                  style={{ fontSize: '0.68rem', padding: '2px 7px' }}
                  onClick={() => setAdsSettings((prev) => ({ ...prev, minDisplaySeconds: sec }))}
                >
                  {sec} s
                </button>
              ))}
            </div>
          </div>

          <div style={{ display: 'flex', flexDirection: 'column', gap: '8px' }}>
            <label style={{ display: 'flex', alignItems: 'center', gap: '8px', cursor: 'pointer', fontSize: '0.82rem', color: 'var(--text-primary)' }}>
              <input
                type="checkbox"
                checked={adsSettings.showOnMobile}
                onChange={(e) => setAdsSettings((prev) => ({ ...prev, showOnMobile: e.target.checked }))}
                style={{ width: '16px', height: '16px', accentColor: 'var(--accent-cyan)' }}
              />
              <Smartphone size={14} color="var(--accent-cyan)" /> Mostrar en App Móvil
            </label>
            <label style={{ display: 'flex', alignItems: 'center', gap: '8px', cursor: 'pointer', fontSize: '0.82rem', color: 'var(--text-primary)' }}>
              <input
                type="checkbox"
                checked={adsSettings.showOnTv}
                onChange={(e) => setAdsSettings((prev) => ({ ...prev, showOnTv: e.target.checked }))}
                style={{ width: '16px', height: '16px', accentColor: 'var(--accent-cyan)' }}
              />
              <Tv size={14} color="var(--accent-cyan)" /> Mostrar en Android TV
            </label>
          </div>

          <div style={{ display: 'flex', justifyContent: 'flex-end' }}>
            <button
              type="button"
              onClick={handleSaveAdsSettings}
              disabled={savingSettings}
              className="btn btn-primary"
              style={{ gap: '8px' }}
            >
              <Save size={15} />
              {savingSettings ? 'Guardando...' : 'Guardar configuración'}
            </button>
          </div>
        </div>
      </div>

      {/* Filtros */}
      <div className="filter-bar">
        <select
          className="form-select"
          value={placementFilter}
          onChange={(e) => setPlacementFilter(e.target.value)}
          style={{ width: '240px' }}
        >
          <option value="all">Todas las Ubicaciones</option>
          <option value="banner_home">Banner Principal Inicio</option>
          <option value="interstitial_workout">Intersticial Post-Rutina</option>
          <option value="sidebar">Barra Lateral</option>
          <option value="footer">Pie de Aplicación</option>
        </select>

        <button onClick={fetchAds} className="btn btn-secondary btn-sm" title="Recargar">
          <RefreshCw size={16} className={loading ? 'spin-animation' : ''} />
        </button>
      </div>

      {/* Grid de Banners y Anuncios */}
      {loading ? (
        <div style={{ textAlign: 'center', padding: '60px', color: 'var(--text-muted)' }}>
          <RefreshCw size={28} className="spin-animation" style={{ color: 'var(--accent-cyan)', marginBottom: '12px' }} />
          <p>Cargando anuncios publicitarios...</p>
        </div>
      ) : ads.length === 0 ? (
        <div className="empty-state">
          <Megaphone size={48} className="empty-state-icon" />
          <h4 className="empty-state-title">No hay anuncios configurados</h4>
          <p className="empty-state-desc">Publica ofertas de productos, suplementación o indumentaria deportiva.</p>
        </div>
      ) : (
        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fill, minmax(350px, 1fr))', gap: '20px' }}>
          {ads.map((ad) => (
            <div
              key={ad.id}
              className="card"
              style={{
                display: 'flex',
                flexDirection: 'column',
                overflow: 'hidden',
                padding: '0',
              }}
            >
              {/* Media Preview */}
              <div
                style={{
                  height: '160px',
                  width: '100%',
                  background: `linear-gradient(180deg, rgba(0,0,0,0.1) 0%, rgba(17,22,34,0.95) 100%), url(${getMediaUrl(ad.media_url)}) center/cover`,
                  display: 'flex',
                  alignItems: 'flex-end',
                  padding: '16px 20px',
                }}
              >
                <div>
                  <span className="badge badge-purple" style={{ marginBottom: '6px', fontSize: '0.7rem' }}>
                    {getPlacementLabel(ad.placement)}
                  </span>
                  <h3 style={{ fontSize: '1.15rem', fontWeight: 700, color: '#ffffff' }}>{ad.title}</h3>
                </div>
              </div>

              {/* Contenido */}
              <div style={{ padding: '20px', flex: 1, display: 'flex', flexDirection: 'column', justifyContent: 'space-between' }}>
                <p style={{ color: 'var(--text-secondary)', fontSize: '0.86rem', lineHeight: '1.5', marginBottom: '16px' }}>
                  {ad.description || 'Sin descripción adicional.'}
                </p>

                <div>
                  {/* Fechas de Vigencia */}
                  <div
                    style={{
                      display: 'flex',
                      alignItems: 'center',
                      gap: '8px',
                      fontSize: '0.78rem',
                      color: 'var(--text-muted)',
                      marginBottom: '14px',
                    }}
                  >
                    <Calendar size={14} color="var(--accent-cyan)" />
                    <span>
                      {new Date(ad.starts_at).toLocaleDateString()} — {new Date(ad.ends_at).toLocaleDateString()}
                    </span>
                  </div>

                  {/* Estadísticas de Conversión */}
                  <div
                    style={{
                      display: 'grid',
                      gridTemplateColumns: '1fr 1fr',
                      gap: '8px',
                      padding: '10px 14px',
                      background: 'rgba(255, 255, 255, 0.02)',
                      borderRadius: '8px',
                      marginBottom: '16px',
                      border: '1px solid var(--border-subtle)',
                    }}
                  >
                    <div style={{ display: 'flex', alignItems: 'center', gap: '6px', fontSize: '0.8rem' }}>
                      <Eye size={14} color="var(--accent-cyan)" />
                      <span>{ad.impressions_count} vistas</span>
                    </div>
                    <div style={{ display: 'flex', alignItems: 'center', gap: '6px', fontSize: '0.8rem' }}>
                      <MousePointer size={14} color="var(--accent-green)" />
                      <span>{ad.clicks_count} clics</span>
                    </div>
                  </div>

                  {/* Enlace y Acciones */}
                  <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
                    <div style={{ display: 'flex', alignItems: 'center', gap: '8px' }}>
                      <span className={`badge ${ad.is_active ? 'badge-success' : 'badge-danger'}`}>
                        {ad.is_active ? 'Activo' : 'Inactivo'}
                      </span>
                      {ad.destination_url && (
                        <a
                          href={ad.destination_url}
                          target="_blank"
                          rel="noreferrer"
                          title="Visitar enlace de destino"
                          style={{ color: 'var(--accent-cyan)', display: 'inline-flex', alignItems: 'center' }}
                        >
                          <ExternalLink size={15} />
                        </a>
                      )}
                    </div>

                    <div style={{ display: 'flex', gap: '6px' }}>
                      <button
                        onClick={() => handleOpenEdit(ad)}
                        className="btn btn-secondary btn-sm"
                        title="Editar anuncio"
                      >
                        <Edit2 size={14} />
                      </button>
                      <button
                        onClick={() => handleToggleActive(ad)}
                        className="btn btn-secondary btn-sm"
                        title={ad.is_active ? 'Desactivar anuncio' : 'Activar anuncio'}
                        style={{ color: ad.is_active ? '#f59e0b' : '#10b981' }}
                      >
                        <Power size={14} />
                      </button>
                      <button
                        onClick={() => setDeleteAd(ad)}
                        className="btn btn-danger btn-sm"
                        title="Eliminar anuncio"
                      >
                        <Trash2 size={14} />
                      </button>
                    </div>
                  </div>
                </div>
              </div>
            </div>
          ))}
        </div>
      )}

      {/* Modal Crear / Editar Anuncio */}
      <Modal
        isOpen={isFormOpen}
        onClose={() => setIsFormOpen(false)}
        title={editingAd ? `Editar Anuncio: ${editingAd.title}` : 'Crear Nuevo Anuncio Publicitario'}
      >
        <form onSubmit={handleSave}>
          <div className="form-group">
            <label className="form-label">Título del Anuncio / Campaña *</label>
            <input
              type="text"
              className="form-input"
              required
              value={formData.title}
              onChange={(e) => setFormData({ ...formData, title: e.target.value })}
              placeholder="Ej. Oferta Lanzamiento Kynectia Apparel"
            />
          </div>

          <div style={{ display: 'grid', gridTemplateColumns: '2fr 1fr', gap: '16px' }}>
            <div className="form-group">
              <label className="form-label">Ubicación en la Plataforma *</label>
              <select
                className="form-select"
                value={formData.placement}
                onChange={(e) => setFormData({ ...formData, placement: e.target.value as any })}
              >
                <option value="banner_home">Banner Principal Inicio</option>
                <option value="interstitial_workout">Intersticial Post-Rutina</option>
                <option value="sidebar">Barra Lateral</option>
                <option value="footer">Pie de Aplicación</option>
              </select>
            </div>
            <div className="form-group">
              <label className="form-label">Prioridad (1-10)</label>
              <input
                type="number"
                min={1}
                max={10}
                className="form-input"
                value={formData.priority}
                onChange={(e) => setFormData({ ...formData, priority: parseInt(e.target.value, 10) })}
              />
            </div>
          </div>

          <ImageUpload
            value={formData.mediaUrl}
            onChange={(url) => setFormData({ ...formData, mediaUrl: url })}
            label="Imagen Multimedia del Anuncio *"
            helperText="Sube un banner a uploads/, pega una URL o genéralo automáticamente con IA según la ubicación."
            disabled={actionLoading || generatingCover}
          />

          {/* Generación de imagen publicitaria con IA */}
          <div
            style={{
              marginTop: '-6px',
              marginBottom: '14px',
              padding: '10px 12px',
              borderRadius: '10px',
              background: 'rgba(0, 224, 255, 0.05)',
              border: '1px solid rgba(0, 224, 255, 0.22)',
              display: 'flex',
              flexDirection: 'column',
              gap: '8px',
            }}
          >
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '8px', flexWrap: 'wrap' }}>
              <span style={{ fontSize: '0.78rem', color: '#7dd3fc', fontWeight: 600, display: 'inline-flex', alignItems: 'center', gap: '6px' }}>
                <ImagePlus size={14} /> Banner publicitario automático con IA
              </span>
              <button
                type="button"
                onClick={handleGenerateCover}
                disabled={generatingCover || actionLoading || formData.title.trim().length < 2}
                className="btn btn-secondary btn-sm"
                style={{ borderColor: 'rgba(0, 224, 255, 0.45)', color: '#00E0FF', display: 'inline-flex', alignItems: 'center', gap: '5px', padding: '5px 10px', fontSize: '0.75rem' }}
              >
                {generatingCover ? <RefreshCw size={13} className="spin-animation" /> : <Sparkles size={13} />}
                <span>{generatingCover ? 'Generando banner...' : formData.mediaUrl ? 'Regenerar banner IA' : 'Generar banner con IA'}</span>
              </button>
            </div>
            <div style={{ display: 'flex', gap: '10px', alignItems: 'center', flexWrap: 'wrap' }}>
              <label style={{ display: 'inline-flex', alignItems: 'center', gap: '6px', fontSize: '0.76rem', color: 'var(--text-secondary)', cursor: 'pointer' }}>
                <input
                  type="checkbox"
                  checked={coverIncludeText}
                  onChange={(e) => setCoverIncludeText(e.target.checked)}
                  disabled={generatingCover}
                />
                <span>Incluir título en el banner</span>
              </label>
              <input
                type="text"
                className="form-input"
                style={{ flex: 1, minWidth: '180px', padding: '6px 10px', fontSize: '0.78rem' }}
                placeholder="Indicación visual opcional (ej. atleta con camiseta deportiva negra y luz neón)"
                value={coverNotes}
                onChange={(e) => setCoverNotes(e.target.value)}
                disabled={generatingCover}
              />
            </div>
          </div>

          <div className="form-group">
            <label className="form-label">Enlace de Destino (Call to Action)</label>
            <input
              type="url"
              className="form-input"
              value={formData.destinationUrl}
              onChange={(e) => setFormData({ ...formData, destinationUrl: e.target.value })}
              placeholder="https://kynectia.com/tienda"
            />
          </div>

          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '16px' }}>
            <div className="form-group">
              <label className="form-label">Fecha de Inicio *</label>
              <input
                type="date"
                className="form-input"
                required
                value={formData.startsAt}
                onChange={(e) => setFormData({ ...formData, startsAt: e.target.value })}
              />
            </div>
            <div className="form-group">
              <label className="form-label">Fecha de Finalización *</label>
              <input
                type="date"
                className="form-input"
                required
                value={formData.endsAt}
                onChange={(e) => setFormData({ ...formData, endsAt: e.target.value })}
              />
            </div>
          </div>

          <div className="form-group">
            <label className="form-label">Descripción o Copy Promocional</label>
            <textarea
              className="form-textarea"
              value={formData.description}
              onChange={(e) => setFormData({ ...formData, description: e.target.value })}
              placeholder="Texto complementario del anuncio..."
            />
          </div>

          <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '12px', marginTop: '20px' }}>
            <button
              type="button"
              className="btn btn-secondary"
              onClick={() => setIsFormOpen(false)}
              disabled={actionLoading}
            >
              Cancelar
            </button>
            <button type="submit" className="btn btn-primary" disabled={actionLoading}>
              {actionLoading ? 'Guardando...' : editingAd ? 'Actualizar Anuncio' : 'Crear Anuncio'}
            </button>
          </div>
        </form>
      </Modal>

      {/* Confirmación Eliminar */}
      <ConfirmDialog
        isOpen={deleteAd !== null}
        title="Eliminar Anuncio Publicitario"
        message={`¿Estás seguro de eliminar el anuncio "${deleteAd?.title}"? Esta acción removerá el banner de la plataforma.`}
        confirmLabel="Eliminar Definitivamente"
        loading={actionLoading}
        onConfirm={handleDelete}
        onCancel={() => setDeleteAd(null)}
      />
    </div>
  );
};
