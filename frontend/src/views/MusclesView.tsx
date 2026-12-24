import React, { useEffect, useState } from 'react';
import { apiRequest, getMediaUrl } from '../api/client';
import type { MuscleGroup } from '../types';
import { useToast } from '../context/ToastContext';
import { Modal } from '../components/Modal';
import { ConfirmDialog } from '../components/ConfirmDialog';
import { ImageUpload } from '../components/ImageUpload';
import { CatalogAiSuggestModal } from '../components/CatalogAiSuggestModal';
import {
  Layers,
  Plus,
  Edit2,
  Trash2,
  Power,
  RefreshCw,
  Search,
  Activity,
  Sparkles,
  ImagePlus,
} from 'lucide-react';

export const MusclesView: React.FC = () => {
  const { showToast } = useToast();

  const [muscles, setMuscles] = useState<MuscleGroup[]>([]);
  const [loading, setLoading] = useState(true);
  const [search, setSearch] = useState('');
  const [isCreateOpen, setIsCreateOpen] = useState(false);
  const [editingMuscle, setEditingMuscle] = useState<MuscleGroup | null>(null);
  const [deleteMuscle, setDeleteMuscle] = useState<MuscleGroup | null>(null);
  const [actionLoading, setActionLoading] = useState(false);
  const [autofilling, setAutofilling] = useState(false);
  const [generatingCover, setGeneratingCover] = useState(false);
  const [coverNotes, setCoverNotes] = useState('');
  const [isSuggestOpen, setIsSuggestOpen] = useState(false);
  const [hoveredMuscleId, setHoveredMuscleId] = useState<number | null>(null);

  const [formData, setFormData] = useState({
    name: '',
    description: '',
    imageUrl: '',
    isActive: true,
  });

  const fetchMuscles = async () => {
    setLoading(true);
    try {
      const res = await apiRequest<MuscleGroup[]>('/muscles', {
        params: search ? { search } : undefined,
      });
      setMuscles(res.data);
    } catch (err: any) {
      showToast('error', err.message || 'Error al obtener grupos musculares.');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    fetchMuscles();
  }, [search]);

  const handleOpenCreate = () => {
    setFormData({ name: '', description: '', imageUrl: '', isActive: true });
    setIsCreateOpen(true);
  };

  const handleOpenEdit = (m: MuscleGroup) => {
    setEditingMuscle(m);
    setFormData({
      name: m.name,
      description: m.description || '',
      imageUrl: m.image_url || '',
      isActive: m.is_active,
    });
  };

  const handleSave = async (e: React.FormEvent) => {
    e.preventDefault();
    setActionLoading(true);
    try {
      if (editingMuscle) {
        await apiRequest(`/muscles/${editingMuscle.id}`, {
          method: 'PUT',
          body: formData,
        });
        showToast('success', 'Grupo muscular actualizado con éxito.');
        setEditingMuscle(null);
      } else {
        await apiRequest('/muscles', {
          method: 'POST',
          body: formData,
        });
        showToast('success', 'Grupo muscular creado.');
        setIsCreateOpen(false);
      }
      fetchMuscles();
    } catch (err: any) {
      showToast('error', err.message || 'Error al guardar grupo muscular.');
    } finally {
      setActionLoading(false);
    }
  };

  const handleToggleActive = async (m: MuscleGroup) => {
    try {
      await apiRequest(`/muscles/${m.id}/toggle-active`, {
        method: 'PATCH',
        body: { isActive: !m.is_active },
      });
      showToast('success', `Grupo muscular ${!m.is_active ? 'activado' : 'desactivado'}.`);
      fetchMuscles();
    } catch (err: any) {
      showToast('error', err.message || 'Error al actualizar estado.');
    }
  };

  const handleAutofillMuscle = async () => {
    const cleanName = formData.name.trim();
    if (cleanName.length < 2) {
      showToast('error', 'Escribe primero el nombre del grupo muscular.');
      return;
    }
    setAutofilling(true);
    try {
      const res = await apiRequest<{ description: string; source: string }>('/muscles/autofill', {
        method: 'POST',
        body: { name: cleanName },
      });
      setFormData((prev) => ({ ...prev, description: res.data.description || prev.description }));
      showToast('success', `Autocompletado con ${res.data.source}.`);
    } catch (err: any) {
      showToast('error', err.message || 'No se pudo autocompletar con Gemini.');
    } finally {
      setAutofilling(false);
    }
  };

  const handleDelete = async () => {
    if (!deleteMuscle) return;
    setActionLoading(true);
    try {
      await apiRequest(`/muscles/${deleteMuscle.id}`, { method: 'DELETE' });
      showToast('success', 'Grupo muscular e imagen eliminados con éxito.');
      setDeleteMuscle(null);
      fetchMuscles();
    } catch (err: any) {
      showToast('error', err.message || 'Error al eliminar grupo muscular.');
    } finally {
      setActionLoading(false);
    }
  };

  const handleGenerateCover = async () => {
    const cleanName = formData.name.trim();
    if (cleanName.length < 2) {
      showToast('error', 'Escribe primero el nombre del grupo muscular para generar su portada.');
      return;
    }
    setGeneratingCover(true);
    try {
      const res = await apiRequest<{ imageUrl: string; model: string }>('/muscles/generate-cover', {
        method: 'POST',
        body: {
          name: cleanName,
          description: formData.description || undefined,
          extraNotes: coverNotes.trim() || undefined,
        },
      });
      setFormData((prev) => ({ ...prev, imageUrl: res.data.imageUrl }));
      showToast('success', `Portada generada con IA (${res.data.model}).`);
    } catch (err: any) {
      showToast('error', err.message || 'No se pudo generar la portada con IA.');
    } finally {
      setGeneratingCover(false);
    }
  };

  return (
    <div className="page-container">
      {/* Encabezado */}
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '20px', flexWrap: 'wrap', gap: '12px' }}>
        <p style={{ color: 'var(--text-secondary)', fontSize: '0.85rem', margin: 0 }}>
          Anatomía deportiva y segmentación para categorización de ejercicios ({muscles.length} grupos registrados).
        </p>
        <div style={{ display: 'flex', gap: '10px', flexWrap: 'wrap' }}>
          <button
            type="button"
            onClick={() => setIsSuggestOpen(true)}
            className="btn btn-secondary"
            style={{ borderColor: 'rgba(0, 224, 255, 0.4)', color: '#00E0FF', display: 'inline-flex', alignItems: 'center', gap: '7px' }}
          >
            <Sparkles size={16} />
            <span>Sugerir con IA</span>
          </button>
          <button onClick={handleOpenCreate} className="btn btn-primary">
            <Plus size={18} />
            <span>Nuevo Grupo Muscular</span>
          </button>
        </div>
      </div>

      {/* Barra de Filtros y Búsqueda */}
      <div className="filter-bar" style={{ marginBottom: '20px' }}>
        <div className="search-input-wrapper">
          <Search size={18} className="search-icon" />
          <input
            type="text"
            className="form-input"
            placeholder="Buscar grupo muscular por nombre..."
            value={search}
            onChange={(e) => setSearch(e.target.value)}
          />
        </div>

        <button onClick={fetchMuscles} className="btn btn-secondary btn-sm" title="Recargar">
          <RefreshCw size={16} className={loading ? 'spin-animation' : ''} />
        </button>
      </div>

      {/* Grid de Cards de Grupos Musculares */}
      {loading ? (
        <div style={{ textAlign: 'center', padding: '60px', color: 'var(--text-muted)' }}>
          <RefreshCw size={28} className="spin-animation" style={{ color: 'var(--accent-cyan)', marginBottom: '12px' }} />
          <p>Cargando grupos musculares...</p>
        </div>
      ) : muscles.length === 0 ? (
        <div className="empty-state">
          <Layers size={48} className="empty-state-icon" />
          <h4 className="empty-state-title">No hay grupos musculares</h4>
          <p className="empty-state-desc">
            Comienza creando el primer grupo muscular o ajusta los términos de búsqueda.
          </p>
        </div>
      ) : (
        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fill, minmax(320px, 1fr))', gap: '20px' }}>
          {muscles.map((m) => {
            const isHovered = hoveredMuscleId === m.id;
            const fullImageUrl = m.image_url ? getMediaUrl(m.image_url) : '';

            return (
              <div
                key={m.id}
                className="card"
                onClick={() => handleOpenEdit(m)}
                onMouseEnter={() => setHoveredMuscleId(m.id)}
                onMouseLeave={() => setHoveredMuscleId(null)}
                style={{
                  display: 'flex',
                  flexDirection: 'column',
                  overflow: 'hidden',
                  padding: '0',
                  position: 'relative',
                  cursor: 'pointer',
                  border: isHovered
                    ? '1.5px solid rgba(0, 242, 254, 0.4)'
                    : '1px solid var(--border-subtle)',
                  transform: isHovered ? 'translateY(-3px)' : 'none',
                  boxShadow: isHovered
                    ? '0 8px 24px rgba(0, 0, 0, 0.5)'
                    : 'none',
                  transition: 'all 0.2s cubic-bezier(0.16, 1, 0.3, 1)',
                }}
                title="Haz clic para editar este grupo muscular"
              >
                {/* Imagen Ilustrativa */}
                <div
                  style={{
                    height: '140px',
                    width: '100%',
                    background: fullImageUrl
                      ? `linear-gradient(180deg, rgba(0,0,0,0.15) 0%, rgba(17,22,34,0.95) 100%), url(${fullImageUrl}) center/cover`
                      : 'linear-gradient(135deg, #1e293b, #0f172a)',
                    display: 'flex',
                    alignItems: 'flex-end',
                    padding: '16px 20px',
                    position: 'relative',
                  }}
                >
                  {/* Badge "Clic para editar" al pasar el cursor */}
                  <span
                    style={{
                      position: 'absolute',
                      top: '12px',
                      right: '12px',
                      background: 'rgba(10, 13, 20, 0.75)',
                      backdropFilter: 'blur(4px)',
                      padding: '3px 8px',
                      borderRadius: '4px',
                      fontSize: '0.7rem',
                      color: 'var(--accent-cyan)',
                      border: '1px solid rgba(0, 242, 254, 0.3)',
                      display: 'flex',
                      alignItems: 'center',
                      gap: '4px',
                    }}
                  >
                    <Edit2 size={11} /> Clic para editar
                  </span>

                  <div>
                    <h3 style={{ fontSize: '1.2rem', fontWeight: 700, color: '#ffffff' }}>{m.name}</h3>
                  </div>
                </div>

                {/* Contenido */}
                <div style={{ padding: '20px', flex: 1, display: 'flex', flexDirection: 'column', justifyContent: 'space-between' }}>
                  <p style={{ color: 'var(--text-secondary)', fontSize: '0.86rem', lineHeight: '1.5', marginBottom: '16px' }}>
                    {m.description || 'Sin descripción anatómica detallada.'}
                  </p>

                  <div>
                    <div
                      style={{
                        display: 'flex',
                        alignItems: 'center',
                        justifyContent: 'space-between',
                        padding: '10px 14px',
                        background: 'rgba(255, 255, 255, 0.02)',
                        borderRadius: '8px',
                        marginBottom: '16px',
                        border: '1px solid var(--border-subtle)',
                      }}
                    >
                      <span style={{ fontSize: '0.8rem', color: 'var(--text-muted)', display: 'flex', alignItems: 'center', gap: '6px' }}>
                        <Activity size={14} color="var(--accent-cyan)" /> Ejercicios asociados:
                      </span>
                      <span style={{ fontWeight: 700, color: 'var(--accent-cyan)' }}>
                        {m.exercises_count || 0}
                      </span>
                    </div>

                    {/* Acciones */}
                    <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
                      <span className={`badge ${m.is_active ? 'badge-success' : 'badge-danger'}`}>
                        {m.is_active ? 'Activo' : 'Inactivo'}
                      </span>

                      <div style={{ display: 'flex', gap: '6px' }} onClick={(e) => e.stopPropagation()}>
                        <button
                          type="button"
                          onClick={(e) => {
                            e.stopPropagation();
                            handleOpenEdit(m);
                          }}
                          className="btn btn-secondary btn-sm"
                          title="Editar grupo muscular"
                        >
                          <Edit2 size={14} />
                        </button>
                        <button
                          type="button"
                          onClick={(e) => {
                            e.stopPropagation();
                            handleToggleActive(m);
                          }}
                          className="btn btn-secondary btn-sm"
                          title={m.is_active ? 'Desactivar' : 'Activar'}
                          style={{ color: m.is_active ? '#f59e0b' : '#10b981' }}
                        >
                          <Power size={14} />
                        </button>
                        <button
                          type="button"
                          onClick={(e) => {
                            e.stopPropagation();
                            setDeleteMuscle(m);
                          }}
                          className="btn btn-danger btn-sm"
                          title="Eliminar grupo"
                        >
                          <Trash2 size={14} />
                        </button>
                      </div>
                    </div>
                  </div>
                </div>
              </div>
            );
          })}
        </div>
      )}

      {/* Modal Crear / Editar */}
      <Modal
        isOpen={isCreateOpen || editingMuscle !== null}
        onClose={() => {
          setIsCreateOpen(false);
          setEditingMuscle(null);
        }}
        title={editingMuscle ? `Editar Grupo: ${editingMuscle.name}` : 'Crear Grupo Muscular'}
      >
        <form onSubmit={handleSave}>
          <div className="form-group">
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '6px', gap: '8px' }}>
              <label className="form-label" style={{ margin: 0 }}>Nombre del Grupo Muscular *</label>
              <button
                type="button"
                onClick={handleAutofillMuscle}
                disabled={autofilling || formData.name.trim().length < 2}
                className="btn btn-secondary btn-sm"
                style={{ borderColor: 'rgba(0, 224, 255, 0.4)', color: '#00E0FF', display: 'inline-flex', alignItems: 'center', gap: '5px', padding: '4px 10px', fontSize: '0.75rem' }}
              >
                {autofilling ? <RefreshCw size={13} className="spin-animation" /> : <Sparkles size={13} />}
                <span>{autofilling ? 'Generando...' : 'Autocompletar con Gemini'}</span>
              </button>
            </div>
            <input
              type="text"
              className="form-input"
              required
              value={formData.name}
              onChange={(e) => setFormData({ ...formData, name: e.target.value })}
              placeholder="Ej. Deltoides (Hombros)"
            />
          </div>

          {/* Subida y Gestión de Imagen en /uploads con eliminación física */}
          <ImageUpload
            value={formData.imageUrl}
            onChange={(url) => setFormData({ ...formData, imageUrl: url })}
            label="Imagen Ilustrativa del Grupo Muscular"
            helperText="Sube la imagen anatómica a uploads/, proporciona una URL o genérala con IA."
            disabled={actionLoading || generatingCover}
          />

          {/* Generación de portada con IA */}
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
                <ImagePlus size={14} /> Portada automática con IA (estilo anatómico Kynectia)
              </span>
              <button
                type="button"
                onClick={handleGenerateCover}
                disabled={generatingCover || actionLoading || formData.name.trim().length < 2}
                className="btn btn-secondary btn-sm"
                style={{ borderColor: 'rgba(0, 224, 255, 0.45)', color: '#00E0FF', display: 'inline-flex', alignItems: 'center', gap: '5px', padding: '5px 10px', fontSize: '0.75rem' }}
              >
                {generatingCover ? <RefreshCw size={13} className="spin-animation" /> : <Sparkles size={13} />}
                <span>{generatingCover ? 'Generando portada...' : formData.imageUrl ? 'Regenerar portada IA' : 'Generar portada con IA'}</span>
              </button>
            </div>
            <input
              type="text"
              className="form-input"
              style={{ padding: '6px 10px', fontSize: '0.78rem' }}
              placeholder="Indicación visual opcional (ej. enfoque en hombros laterales con luz cian)"
              value={coverNotes}
              onChange={(e) => setCoverNotes(e.target.value)}
              disabled={generatingCover}
            />
          </div>

          <div className="form-group">
            <label className="form-label">Descripción Anatómica</label>
            <textarea
              className="form-textarea"
              value={formData.description}
              onChange={(e) => setFormData({ ...formData, description: e.target.value })}
              placeholder="Detalla la función anatómica, inserciones o rol en los ejercicios de empuje/tracción..."
            />
          </div>

          <div className="form-group">
            <label className="form-label">Estado</label>
            <select
              className="form-select"
              value={formData.isActive ? 'true' : 'false'}
              onChange={(e) => setFormData({ ...formData, isActive: e.target.value === 'true' })}
            >
              <option value="true">Activo</option>
              <option value="false">Inactivo</option>
            </select>
          </div>

          <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '12px', marginTop: '20px' }}>
            <button
              type="button"
              className="btn btn-secondary"
              onClick={() => {
                setIsCreateOpen(false);
                setEditingMuscle(null);
              }}
              disabled={actionLoading}
            >
              Cancelar
            </button>
            <button type="submit" className="btn btn-primary" disabled={actionLoading}>
              {actionLoading ? 'Guardando...' : editingMuscle ? 'Actualizar Grupo' : 'Crear Grupo'}
            </button>
          </div>
        </form>
      </Modal>

      {/* Confirmación Eliminar */}
      <ConfirmDialog
        isOpen={deleteMuscle !== null}
        title="Eliminar Grupo Muscular"
        message={`¿Estás seguro de eliminar el grupo muscular "${deleteMuscle?.name}"? Se eliminará la imagen asociada de uploads si existe. Esta acción solo es permitida si no existen ejercicios vinculados.`}
        confirmLabel="Eliminar Definitivamente"
        loading={actionLoading}
        onConfirm={handleDelete}
        onCancel={() => setDeleteMuscle(null)}
      />

      <CatalogAiSuggestModal
        isOpen={isSuggestOpen}
        onClose={() => setIsSuggestOpen(false)}
        kind="muscles"
        existingItems={muscles.map((m) => ({ id: m.id, name: m.name }))}
        onAdded={fetchMuscles}
      />
    </div>
  );
};
