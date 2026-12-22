import React, { useEffect, useState, useCallback } from 'react';
import { apiRequest, getMediaUrl } from '../api/client';
import type { WorkoutRoutine, Exercise, RoutineExercise } from '../types';
import { useToast } from '../context/ToastContext';
import { Modal } from '../components/Modal';
import { ConfirmDialog } from '../components/ConfirmDialog';
import { ImageUpload } from '../components/ImageUpload';
import { CatalogAiSuggestModal } from '../components/CatalogAiSuggestModal';
import {
  CalendarCheck2,
  Plus,
  Eye,
  Edit2,
  Trash2,
  RefreshCw,
  Search,
  Clock,
  Send,
  Archive,
  ChevronLeft,
  ChevronRight,
  GripVertical,
  X,
  Sparkles,
  ImagePlus,
  Check,
} from 'lucide-react';

interface CoverReferenceOption {
  id: number;
  name: string;
  coverImageUrl: string;
  isLocal: boolean;
}

export const WorkoutsView: React.FC = () => {
  const { showToast } = useToast();

  const [routines, setRoutines] = useState<WorkoutRoutine[]>([]);
  const [exercisesList, setExercisesList] = useState<Exercise[]>([]);
  const [loading, setLoading] = useState(true);
  const [search, setSearch] = useState('');
  const [statusFilter, setStatusFilter] = useState('all');
  const [difficultyFilter, setDifficultyFilter] = useState('all');
  const [page, setPage] = useState(1);
  const [totalPages, setTotalPages] = useState(1);
  const [totalCount, setTotalCount] = useState(0);

  // Modales
  const [detailRoutine, setDetailRoutine] = useState<WorkoutRoutine | null>(null);
  const [isFormOpen, setIsFormOpen] = useState(false);
  const [editingRoutine, setEditingRoutine] = useState<WorkoutRoutine | null>(null);
  const [deleteRoutine, setDeleteRoutine] = useState<WorkoutRoutine | null>(null);
  const [actionLoading, setActionLoading] = useState(false);
  const [autofilling, setAutofilling] = useState(false);
  const [isSuggestOpen, setIsSuggestOpen] = useState(false);

  // Generación de portadas con IA usando referencias existentes
  const [coverRefs, setCoverRefs] = useState<CoverReferenceOption[]>([]);
  const [selectedCoverRefIds, setSelectedCoverRefIds] = useState<number[]>([]);
  const [coverGenerating, setCoverGenerating] = useState(false);
  const [coverAthleteGender, setCoverAthleteGender] = useState<'auto' | 'hombre' | 'mujer'>('auto');
  const [coverIncludeText, setCoverIncludeText] = useState(true);
  const [coverExtraNotes, setCoverExtraNotes] = useState('');
  const [coverDraftUrls, setCoverDraftUrls] = useState<string[]>([]);
  const [originalCoverUrl, setOriginalCoverUrl] = useState('');

  // Form State
  const [formData, setFormData] = useState({
    name: '',
    description: '',
    coverImageUrl: '',
    goal: 'hypertrophy',
    difficultyLevel: 'intermediate' as WorkoutRoutine['difficulty_level'],
    category: 'full_body',
    estimatedDurationMinutes: 45,
    publicationStatus: 'published' as WorkoutRoutine['publication_status'],
    exercises: [] as RoutineExercise[],
  });

  const fetchExercisesList = async () => {
    try {
      const res = await apiRequest<Exercise[]>('/exercises', { params: { limit: 100 } });
      setExercisesList(res.data);
    } catch (err: any) {
      console.error('Error al cargar catálogo de ejercicios para rutinas:', err);
    }
  };

  const fetchRoutines = useCallback(async () => {
    setLoading(true);
    try {
      const params: any = { page, limit: 8 };
      if (search) params.search = search;
      if (statusFilter !== 'all') params.publicationStatus = statusFilter;
      if (difficultyFilter !== 'all') params.difficultyLevel = difficultyFilter;

      const res = await apiRequest<WorkoutRoutine[]>('/workouts', { params });
      setRoutines(res.data);
      if (res.pagination) {
        setTotalPages(res.pagination.totalPages);
        setTotalCount(res.pagination.total);
      }
    } catch (err: any) {
      showToast('error', err.message || 'Error al obtener rutinas.');
    } finally {
      setLoading(false);
    }
  }, [page, search, statusFilter, difficultyFilter, showToast]);

  useEffect(() => {
    fetchExercisesList();
  }, []);

  useEffect(() => {
    fetchRoutines();
  }, [fetchRoutines]);

  const loadCoverReferences = useCallback(async (excludeRoutineId?: number) => {
    try {
      const res = await apiRequest<CoverReferenceOption[]>('/workouts/cover-references');
      const all = Array.isArray(res.data) ? res.data : [];
      const filtered = excludeRoutineId ? all.filter((item) => item.id !== excludeRoutineId) : all;
      const list = filtered.length > 0 ? filtered : all;
      setCoverRefs(list);
      const localPreferred = list.filter((item) => item.isLocal);
      const defaults = (localPreferred.length > 0 ? localPreferred : list).slice(0, 3).map((item) => item.id);
      setSelectedCoverRefIds(defaults);
    } catch {
      setCoverRefs([]);
      setSelectedCoverRefIds([]);
    }
  }, []);

  const toggleCoverRef = (id: number) => {
    setSelectedCoverRefIds((prev) => {
      if (prev.includes(id)) return prev.filter((x) => x !== id);
      if (prev.length >= 3) {
        showToast('info', 'Puedes seleccionar hasta 3 portadas de referencia.');
        return prev;
      }
      return [...prev, id];
    });
  };

  const handleGenerateCover = async () => {
    const cleanName = formData.name.trim();
    if (cleanName.length < 2) {
      showToast('error', 'Escribe primero el nombre de la rutina para generar su portada.');
      return;
    }

    setCoverGenerating(true);
    try {
      const previousDraft = formData.coverImageUrl;
      const res = await apiRequest<{
        coverImageUrl: string;
        model: string;
        referenceCount: number;
      }>('/workouts/generate-cover', {
        method: 'POST',
        body: {
          name: cleanName,
          description: formData.description || '',
          goal: formData.goal,
          difficultyLevel: formData.difficultyLevel,
          estimatedDurationMinutes: Number(formData.estimatedDurationMinutes) || 45,
          exerciseNames: formData.exercises.map((ex) => ex.exercise_name || '').filter(Boolean),
          referenceRoutineIds: selectedCoverRefIds.length > 0 ? selectedCoverRefIds : undefined,
          athleteGender: coverAthleteGender,
          includeText: coverIncludeText,
          extraNotes: coverExtraNotes.trim() || undefined,
        },
      });

      const newUrl = res.data.coverImageUrl;
      // Limpiar borrador anterior no guardado si fue generado en esta misma sesión del modal
      if (
        previousDraft &&
        previousDraft !== originalCoverUrl &&
        coverDraftUrls.includes(previousDraft) &&
        previousDraft.includes('/uploads/')
      ) {
        try {
          await apiRequest('/media/delete-by-path', {
            method: 'POST',
            body: { fileUrl: previousDraft },
          });
        } catch {
          // Ignorar error de limpieza
        }
      }

      setCoverDraftUrls((prev) => [...prev, newUrl]);
      setFormData((prev) => ({ ...prev, coverImageUrl: newUrl }));
      showToast(
        'success',
        `Portada generada con ${res.data.model} usando ${res.data.referenceCount} referencia(s).`
      );
    } catch (err: any) {
      showToast('error', err.message || 'No se pudo generar la portada con IA.');
    } finally {
      setCoverGenerating(false);
    }
  };

  const handleOpenCreate = () => {
    setEditingRoutine(null);
    setOriginalCoverUrl('');
    setCoverDraftUrls([]);
    setCoverExtraNotes('');
    setCoverAthleteGender('auto');
    setCoverIncludeText(true);
    setFormData({
      name: '',
      description: '',
      coverImageUrl: '',
      goal: 'hypertrophy',
      difficultyLevel: 'intermediate',
      category: 'upper_lower',
      estimatedDurationMinutes: 50,
      publicationStatus: 'published',
      exercises: [],
    });
    loadCoverReferences();
    setIsFormOpen(true);
  };

  const handleOpenEdit = async (r: WorkoutRoutine) => {
    try {
      const res = await apiRequest<WorkoutRoutine>(`/workouts/${r.id}`);
      const full = res.data;
      setEditingRoutine(full);
      setOriginalCoverUrl(full.cover_image_url || '');
      setCoverDraftUrls([]);
      setCoverExtraNotes('');
      setCoverAthleteGender('auto');
      setCoverIncludeText(true);
      setFormData({
        name: full.name,
        description: full.description || '',
        coverImageUrl: full.cover_image_url || '',
        goal: full.goal || 'hypertrophy',
        difficultyLevel: full.difficulty_level,
        category: full.category || 'full_body',
        estimatedDurationMinutes: Number(full.estimated_duration_minutes) || 45,
        publicationStatus: full.publication_status,
        exercises: (full.exercises || []).map((ex, idx) => ({
          ...ex,
          exercise_id: Number(ex.exercise_id),
          sequence_order: Number(ex.sequence_order) || idx + 1,
          sets: Number(ex.sets) || 3,
          reps: Number(ex.reps) || 10,
          duration_seconds: Number(ex.duration_seconds) || 0,
          rest_seconds: Number(ex.rest_seconds) || 60,
          recommended_weight_kg: Number(ex.recommended_weight_kg) || 0,
          specific_instructions: ex.specific_instructions || '',
        })),
      });
      loadCoverReferences(full.id);
      setIsFormOpen(true);
    } catch (err: any) {
      showToast('error', err.message || 'Error al obtener rutina.');
    }
  };

  const handleViewDetail = async (r: WorkoutRoutine) => {
    try {
      const res = await apiRequest<WorkoutRoutine>(`/workouts/${r.id}`);
      setDetailRoutine(res.data);
    } catch (err: any) {
      showToast('error', err.message || 'Error al obtener detalle de rutina.');
    }
  };

  const handleAddExerciseToRoutine = (exerciseId: number) => {
    const ex = exercisesList.find((e) => e.id === exerciseId);
    if (!ex) return;

    setFormData((prev) => ({
      ...prev,
      exercises: [
        ...prev.exercises,
        {
          exercise_id: ex.id,
          exercise_name: ex.name,
          sequence_order: prev.exercises.length + 1,
          sets: 4,
          reps: 10,
          duration_seconds: 0,
          rest_seconds: 60,
          recommended_weight_kg: 0,
          specific_instructions: '',
        },
      ],
    }));
  };

  const handleRemoveExercise = (index: number) => {
    setFormData((prev) => {
      const updated = prev.exercises.filter((_, i) => i !== index);
      // Re-secuenciar orden
      return {
        ...prev,
        exercises: updated.map((item, idx) => ({ ...item, sequence_order: idx + 1 })),
      };
    });
  };

  const handleUpdateExerciseParam = (index: number, field: string, value: any) => {
    setFormData((prev) => {
      const updated = [...prev.exercises];
      updated[index] = { ...updated[index], [field]: value };
      return { ...prev, exercises: updated };
    });
  };

  const handleSave = async (e: React.FormEvent) => {
    e.preventDefault();
    if (formData.exercises.length === 0) {
      showToast('error', 'Debes incluir al menos un ejercicio en la rutina.');
      return;
    }

    setActionLoading(true);
    try {
      const payload = {
        name: formData.name.trim(),
        description: formData.description || '',
        coverImageUrl: formData.coverImageUrl?.trim() || '',
        goal: formData.goal || 'hypertrophy',
        difficultyLevel: formData.difficultyLevel,
        category: formData.category || 'full_body',
        estimatedDurationMinutes: Math.max(1, Number(formData.estimatedDurationMinutes) || 45),
        publicationStatus: formData.publicationStatus,
        exercises: formData.exercises.map((item, idx) => ({
          exerciseId: Number(item.exercise_id),
          sequenceOrder: idx + 1,
          sets: Math.max(1, Number(item.sets) || 1),
          reps: Math.max(1, Number(item.reps) || 1),
          durationSeconds: Math.max(0, Number(item.duration_seconds) || 0),
          restSeconds: Math.max(0, Number(item.rest_seconds) || 0),
          recommendedWeightKg: Math.max(0, Number(item.recommended_weight_kg) || 0),
          specificInstructions: item.specific_instructions || '',
        })),
      };

      if (editingRoutine) {
        await apiRequest(`/workouts/${editingRoutine.id}`, {
          method: 'PUT',
          body: payload,
        });
        showToast('success', 'Rutina actualizada y versionada.');
      } else {
        await apiRequest('/workouts', {
          method: 'POST',
          body: payload,
        });
        showToast('success', 'Rutina predefinida creada con éxito.');
      }
      setIsFormOpen(false);
      fetchRoutines();
    } catch (err: any) {
      showToast('error', err.message || 'Error al guardar rutina.');
    } finally {
      setActionLoading(false);
    }
  };

  const handleSetStatus = async (r: WorkoutRoutine, status: 'draft' | 'published' | 'archived') => {
    try {
      await apiRequest(`/workouts/${r.id}/status`, {
        method: 'PATCH',
        body: { status },
      });
      const statusLabel = status === 'draft' ? 'borrador' : status === 'published' ? 'publicada' : 'archivada';
      showToast('success', `Rutina marcada como ${statusLabel}.`);
      fetchRoutines();
    } catch (err: any) {
      showToast('error', err.message || 'Error al cambiar estado de publicación.');
    }
  };

  const handleAutofillWorkout = async () => {
    const cleanName = formData.name.trim();
    if (cleanName.length < 2) {
      showToast('error', 'Escribe primero el nombre de la rutina.');
      return;
    }
    setAutofilling(true);
    try {
      const res = await apiRequest<{
        description: string;
        goal: string;
        difficultyLevel: WorkoutRoutine['difficulty_level'];
        category: string;
        estimatedDurationMinutes: number;
        exercises: RoutineExercise[];
        source: string;
      }>('/workouts/autofill', {
        method: 'POST',
        body: { name: cleanName },
      });
      const info = res.data;
      setFormData((prev) => ({
        ...prev,
        description: info.description || prev.description,
        goal: info.goal || prev.goal,
        difficultyLevel: info.difficultyLevel || prev.difficultyLevel,
        category: info.category || prev.category,
        estimatedDurationMinutes: info.estimatedDurationMinutes || prev.estimatedDurationMinutes,
        exercises: Array.isArray(info.exercises) && info.exercises.length > 0 ? info.exercises : prev.exercises,
      }));
      showToast('success', `Rutina completada con ${info.source} (${info.exercises?.length || 0} ejercicios asignados).`);
    } catch (err: any) {
      showToast('error', err.message || 'No se pudo autocompletar la rutina con Gemini.');
    } finally {
      setAutofilling(false);
    }
  };

  const handleDelete = async () => {
    if (!deleteRoutine) return;
    setActionLoading(true);
    try {
      await apiRequest(`/workouts/${deleteRoutine.id}`, { method: 'DELETE' });
      showToast('success', 'Rutina eliminada (soft-delete).');
      setDeleteRoutine(null);
      fetchRoutines();
    } catch (err: any) {
      showToast('error', err.message || 'Error al eliminar rutina.');
    } finally {
      setActionLoading(false);
    }
  };

  return (
    <div className="page-container">
      {/* Encabezado */}
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '24px' }}>
        <div>
          <h2 style={{ fontSize: '1.5rem', fontWeight: 700, color: '#ffffff' }}>Rutinas de Entrenamiento</h2>
          <p style={{ color: 'var(--text-secondary)', fontSize: '0.85rem' }}>
            Diseño, secuenciación de ejercicios, series, repeticiones y versionado ({totalCount} rutinas).
          </p>
        </div>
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
            <span>Crear Nueva Rutina</span>
          </button>
        </div>
      </div>

      {/* Filtros */}
      <div className="filter-bar">
        <div className="search-input-wrapper">
          <Search size={18} className="search-icon" />
          <input
            type="text"
            className="form-input"
            placeholder="Buscar rutina por nombre u objetivo..."
            value={search}
            onChange={(e) => {
              setSearch(e.target.value);
              setPage(1);
            }}
          />
        </div>

        <div style={{ display: 'flex', gap: '10px' }}>
          <select
            className="form-select"
            value={statusFilter}
            onChange={(e) => {
              setStatusFilter(e.target.value);
              setPage(1);
            }}
            style={{ width: '160px' }}
          >
            <option value="all">Todo Estado</option>
            <option value="published">Publicadas</option>
            <option value="draft">Borradores</option>
            <option value="archived">Archivadas</option>
          </select>

          <select
            className="form-select"
            value={difficultyFilter}
            onChange={(e) => {
              setDifficultyFilter(e.target.value);
              setPage(1);
            }}
            style={{ width: '160px' }}
          >
            <option value="all">Toda Dificultad</option>
            <option value="beginner">Principiante</option>
            <option value="intermediate">Intermedio</option>
            <option value="advanced">Avanzado</option>
          </select>

          <button onClick={fetchRoutines} className="btn btn-secondary btn-sm" title="Recargar">
            <RefreshCw size={16} className={loading ? 'spin-animation' : ''} />
          </button>
        </div>
      </div>

      {/* Tabla de Rutinas */}
      <div className="table-container">
        <table className="custom-table">
          <thead>
            <tr>
              <th>Rutina</th>
              <th>Objetivo & Categoría</th>
              <th>Dificultad</th>
              <th>Duración</th>
              <th>Versión</th>
              <th>Publicación</th>
              <th style={{ textAlign: 'right' }}>Acciones</th>
            </tr>
          </thead>
          <tbody>
            {loading ? (
              <tr>
                <td colSpan={7} style={{ textAlign: 'center', padding: '40px', color: 'var(--text-muted)' }}>
                  <RefreshCw size={24} className="spin-animation" style={{ color: 'var(--accent-cyan)', marginBottom: '8px' }} />
                  <p>Cargando rutinas...</p>
                </td>
              </tr>
            ) : routines.length === 0 ? (
              <tr>
                <td colSpan={7} style={{ textAlign: 'center', padding: '40px', color: 'var(--text-muted)' }}>
                  No se encontraron rutinas registradas.
                </td>
              </tr>
            ) : (
              routines.map((r) => (
                <tr key={r.id}>
                  <td>
                    <div style={{ display: 'flex', alignItems: 'center', gap: '12px' }}>
                      <div
                        style={{
                          width: '42px',
                          height: '42px',
                          borderRadius: '8px',
                          background: r.cover_image_url
                            ? `url(${getMediaUrl(r.cover_image_url)}) center/cover`
                            : 'rgba(245, 158, 11, 0.1)',
                          border: '1px solid var(--border-subtle)',
                          display: 'flex',
                          alignItems: 'center',
                          justifyContent: 'center',
                          flexShrink: 0,
                        }}
                      >
                        {!r.cover_image_url && <CalendarCheck2 size={18} color="var(--accent-orange)" />}
                      </div>
                      <div>
                        <p style={{ fontWeight: 600, color: '#ffffff' }}>{r.name}</p>
                        <span style={{ fontSize: '0.75rem', color: 'var(--text-muted)' }}>
                          {r.exercises_count || 0} ejercicio(s) incluidos
                        </span>
                      </div>
                    </div>
                  </td>
                  <td>
                    <p style={{ fontSize: '0.85rem', textTransform: 'capitalize' }}>{r.goal}</p>
                    <span style={{ fontSize: '0.75rem', color: 'var(--text-muted)', textTransform: 'capitalize' }}>
                      {r.category}
                    </span>
                  </td>
                  <td>
                    <span
                      className={`badge ${r.difficulty_level === 'beginner'
                        ? 'badge-success'
                        : r.difficulty_level === 'intermediate'
                          ? 'badge-info'
                          : 'badge-warning'
                        }`}
                    >
                      {r.difficulty_level === 'beginner'
                        ? 'Principiante'
                        : r.difficulty_level === 'intermediate'
                          ? 'Intermedio'
                          : 'Avanzado'}
                    </span>
                  </td>
                  <td>
                    <div style={{ display: 'flex', alignItems: 'center', gap: '6px', fontSize: '0.85rem' }}>
                      <Clock size={14} color="var(--accent-cyan)" />
                      <span>{r.estimated_duration_minutes} min</span>
                    </div>
                  </td>
                  <td>
                    <span className="badge badge-purple">v{r.version}</span>
                  </td>
                  <td>
                    <span
                      className={`badge ${r.publication_status === 'published'
                        ? 'badge-success'
                        : r.publication_status === 'draft'
                          ? 'badge-warning'
                          : 'badge-danger'
                        }`}
                    >
                      {r.publication_status === 'published'
                        ? 'Publicada'
                        : r.publication_status === 'draft'
                          ? 'Borrador'
                          : 'Archivada'}
                    </span>
                  </td>
                  <td style={{ textAlign: 'right' }}>
                    <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '6px' }}>
                      <button
                        onClick={() => handleViewDetail(r)}
                        className="btn btn-secondary btn-sm"
                        title="Ver desglose de ejercicios"
                      >
                        <Eye size={14} />
                      </button>
                      <button
                        onClick={() => handleOpenEdit(r)}
                        className="btn btn-secondary btn-sm"
                        title="Editar rutina"
                      >
                        <Edit2 size={14} />
                      </button>
                      {r.publication_status !== 'published' ? (
                        <button
                          onClick={() => handleSetStatus(r, 'published')}
                          className="btn btn-secondary btn-sm"
                          title="Publicar rutina"
                          style={{ color: '#10b981' }}
                        >
                          <Send size={14} />
                        </button>
                      ) : (
                        <button
                          onClick={() => handleSetStatus(r, 'archived')}
                          className="btn btn-secondary btn-sm"
                          title="Archivar rutina"
                          style={{ color: '#f59e0b' }}
                        >
                          <Archive size={14} />
                        </button>
                      )}
                      <button
                        onClick={() => setDeleteRoutine(r)}
                        className="btn btn-danger btn-sm"
                        title="Eliminar rutina"
                      >
                        <Trash2 size={14} />
                      </button>
                    </div>
                  </td>
                </tr>
              ))
            )}
          </tbody>
        </table>

        {/* Paginación */}
        <div className="pagination">
          <span>
            Página {page} de {Math.max(1, totalPages)} ({totalCount} rutinas)
          </span>
          <div className="pagination-controls">
            <button
              onClick={() => setPage((p) => Math.max(1, p - 1))}
              disabled={page <= 1 || loading}
              className="btn btn-secondary btn-sm"
            >
              <ChevronLeft size={16} />
            </button>
            <button
              onClick={() => setPage((p) => Math.min(totalPages, p + 1))}
              disabled={page >= totalPages || loading}
              className="btn btn-secondary btn-sm"
            >
              <ChevronRight size={16} />
            </button>
          </div>
        </div>
      </div>

      {/* Modal Creador / Editor de Rutinas */}
      <Modal
        isOpen={isFormOpen}
        onClose={() => setIsFormOpen(false)}
        title={editingRoutine ? `Editar Rutina: ${editingRoutine.name} (v${editingRoutine.version})` : 'Constructor de Rutina'}
        size="large"
      >
        <form onSubmit={handleSave}>
          <div style={{ display: 'grid', gridTemplateColumns: '2fr 1fr', gap: '16px' }}>
            <div className="form-group">
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '6px', gap: '8px' }}>
                <label className="form-label" style={{ margin: 0 }}>Nombre de la Rutina *</label>
                <button
                  type="button"
                  onClick={handleAutofillWorkout}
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
                placeholder="Ej. Torso Potencia e Hipertrofia"
              />
            </div>
            <div className="form-group">
              <label className="form-label">Duración Estimada (min) *</label>
              <input
                type="number"
                className="form-input"
                required
                min={10}
                max={240}
                value={formData.estimatedDurationMinutes}
                onChange={(e) => setFormData({ ...formData, estimatedDurationMinutes: parseInt(e.target.value, 10) })}
              />
            </div>
          </div>

          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr 1fr', gap: '16px' }}>
            <div className="form-group">
              <label className="form-label">Objetivo de Entrenamiento</label>
              <select
                className="form-select"
                value={formData.goal}
                onChange={(e) => setFormData({ ...formData, goal: e.target.value })}
              >
                <option value="hypertrophy">Hipertrofia Muscular</option>
                <option value="strength">Fuerza Máxima</option>
                <option value="fat_loss">Quema de Grasa</option>
                <option value="endurance">Resistencia</option>
                <option value="mobility">Movilidad y Salud</option>
              </select>
            </div>
            <div className="form-group">
              <label className="form-label">Dificultad</label>
              <select
                className="form-select"
                value={formData.difficultyLevel}
                onChange={(e) => setFormData({ ...formData, difficultyLevel: e.target.value as any })}
              >
                <option value="beginner">Principiante</option>
                <option value="intermediate">Intermedio</option>
                <option value="advanced">Avanzado</option>
              </select>
            </div>
            <div className="form-group">
              <label className="form-label">Estado de Publicación</label>
              <select
                className="form-select"
                value={formData.publicationStatus}
                onChange={(e) => setFormData({ ...formData, publicationStatus: e.target.value as any })}
              >
                <option value="published">Publicado (Universal para todos los usuarios)</option>
                <option value="draft">Borrador</option>
                <option value="archived">Archivado</option>
              </select>
            </div>
          </div>

          <ImageUpload
            label="Imagen de Portada"
            value={formData.coverImageUrl}
            onChange={(url) => setFormData({ ...formData, coverImageUrl: url })}
            recommendedDimensions="1280 × 720 px (proporción 16:9 horizontal, mín. 800 × 450 px)"
            helperText="Formatos soportados: JPG, PNG o WEBP. Máx. 10 MB."
          />

          {/* Generación automática de portada con IA tomando portadas existentes como referencia */}
          <div
            style={{
              marginTop: '-6px',
              marginBottom: '18px',
              padding: '12px 14px',
              borderRadius: '10px',
              background: 'rgba(0, 224, 255, 0.04)',
              border: '1px solid rgba(0, 224, 255, 0.22)',
            }}
          >
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '10px', flexWrap: 'wrap', marginBottom: '10px' }}>
              <div style={{ display: 'flex', alignItems: 'center', gap: '8px' }}>
                <ImagePlus size={16} color="#00E0FF" />
                <div>
                  <span style={{ fontSize: '0.84rem', fontWeight: 600, color: '#ffffff' }}>
                    Generar portada con IA (estilo de referencia)
                  </span>
                  <span style={{ display: 'block', fontSize: '0.73rem', color: 'var(--text-muted)' }}>
                    Usa hasta 3 portadas existentes como guía de iluminación, paleta y estilo Kynectia (16:9).
                  </span>
                </div>
              </div>
              <button
                type="button"
                onClick={handleGenerateCover}
                disabled={coverGenerating || formData.name.trim().length < 2}
                className="btn btn-secondary btn-sm"
                style={{
                  borderColor: 'rgba(0, 224, 255, 0.45)',
                  color: '#00E0FF',
                  background: 'rgba(0, 224, 255, 0.08)',
                  display: 'inline-flex',
                  alignItems: 'center',
                  gap: '6px',
                  padding: '6px 12px',
                  fontSize: '0.8rem',
                }}
              >
                {coverGenerating ? <RefreshCw size={14} className="spin-animation" /> : <Sparkles size={14} />}
                <span>
                  {coverGenerating
                    ? 'Generando portada...'
                    : formData.coverImageUrl
                      ? 'Regenerar portada con IA'
                      : 'Generar portada con IA'}
                </span>
              </button>
            </div>

            {coverRefs.length > 0 && (
              <div style={{ marginBottom: '10px' }}>
                <div style={{ fontSize: '0.73rem', color: 'var(--text-secondary)', marginBottom: '6px' }}>
                  Portadas de referencia ({selectedCoverRefIds.length}/3 seleccionadas):
                </div>
                <div style={{ display: 'flex', gap: '8px', flexWrap: 'wrap' }}>
                  {coverRefs.slice(0, 8).map((ref) => {
                    const selected = selectedCoverRefIds.includes(ref.id);
                    return (
                      <button
                        key={ref.id}
                        type="button"
                        onClick={() => toggleCoverRef(ref.id)}
                        title={`${ref.name}${ref.isLocal ? ' (portada local)' : ''}`}
                        style={{
                          position: 'relative',
                          width: '92px',
                          height: '52px',
                          padding: 0,
                          borderRadius: '7px',
                          overflow: 'hidden',
                          cursor: 'pointer',
                          border: selected ? '2px solid #00E0FF' : '1px solid var(--border-subtle)',
                          boxShadow: selected ? '0 0 0 2px rgba(0, 224, 255, 0.25)' : 'none',
                          background: '#0d131f',
                          opacity: selected ? 1 : 0.7,
                        }}
                      >
                        <img
                          src={getMediaUrl(ref.coverImageUrl)}
                          alt={ref.name}
                          style={{ width: '100%', height: '100%', objectFit: 'cover', display: 'block' }}
                        />
                        {selected && (
                          <span
                            style={{
                              position: 'absolute',
                              top: '3px',
                              right: '3px',
                              width: '16px',
                              height: '16px',
                              borderRadius: '50%',
                              background: '#00E0FF',
                              color: '#04121d',
                              display: 'flex',
                              alignItems: 'center',
                              justifyContent: 'center',
                            }}
                          >
                            <Check size={11} strokeWidth={3} />
                          </span>
                        )}
                        <span
                          style={{
                            position: 'absolute',
                            left: 0,
                            right: 0,
                            bottom: 0,
                            padding: '2px 4px',
                            fontSize: '0.62rem',
                            color: '#ffffff',
                            background: 'linear-gradient(transparent, rgba(0,0,0,0.85))',
                            whiteSpace: 'nowrap',
                            overflow: 'hidden',
                            textOverflow: 'ellipsis',
                            textAlign: 'left',
                          }}
                        >
                          {ref.name}
                        </span>
                      </button>
                    );
                  })}
                </div>
              </div>
            )}

            <div style={{ display: 'flex', gap: '10px', alignItems: 'center', flexWrap: 'wrap' }}>
              <select
                className="form-select"
                style={{ width: '150px', padding: '5px 8px', fontSize: '0.78rem' }}
                value={coverAthleteGender}
                onChange={(e) => setCoverAthleteGender(e.target.value as 'auto' | 'hombre' | 'mujer')}
                disabled={coverGenerating}
              >
                <option value="auto">Atleta: Automático</option>
                <option value="mujer">Atleta: Mujer</option>
                <option value="hombre">Atleta: Hombre</option>
              </select>

              <label style={{ display: 'inline-flex', alignItems: 'center', gap: '6px', fontSize: '0.78rem', color: 'var(--text-secondary)', cursor: 'pointer' }}>
                <input
                  type="checkbox"
                  checked={coverIncludeText}
                  onChange={(e) => setCoverIncludeText(e.target.checked)}
                  disabled={coverGenerating}
                />
                <span>Incluir título y etiquetas</span>
              </label>

              <input
                type="text"
                className="form-input"
                style={{ flex: 1, minWidth: '180px', padding: '5px 10px', fontSize: '0.78rem' }}
                placeholder="Indicación visual opcional (ej. atleta haciendo plancha con disco)"
                value={coverExtraNotes}
                onChange={(e) => setCoverExtraNotes(e.target.value)}
                disabled={coverGenerating}
              />
            </div>
          </div>

          <div className="form-group">
            <label className="form-label">Descripción de la Rutina</label>
            <textarea
              className="form-textarea"
              value={formData.description}
              onChange={(e) => setFormData({ ...formData, description: e.target.value })}
              placeholder="Describe el enfoque metabólico, descanso recomendado entre sesiones y calentamiento..."
            />
          </div>

          {/* Selector para Añadir Ejercicios */}
          <div style={{ marginTop: '24px', marginBottom: '16px' }}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '10px' }}>
              <label className="form-label" style={{ margin: 0 }}>
                Ejercicios Configurados ({formData.exercises.length})
              </label>
              <div style={{ display: 'flex', gap: '8px', alignItems: 'center' }}>
                <select
                  className="form-select"
                  style={{ width: '280px', padding: '6px 10px', fontSize: '0.85rem' }}
                  onChange={(e) => {
                    const id = parseInt(e.target.value, 10);
                    if (id) {
                      handleAddExerciseToRoutine(id);
                      e.target.value = '';
                    }
                  }}
                  defaultValue=""
                >
                  <option value="" disabled>+ Añadir ejercicio del catálogo...</option>
                  {exercisesList.map((ex) => (
                    <option key={ex.id} value={ex.id}>
                      {ex.name} ({ex.difficulty_level})
                    </option>
                  ))}
                </select>
              </div>
            </div>

            {/* Lista Interactiva de Ejercicios */}
            {formData.exercises.length === 0 ? (
              <div
                style={{
                  padding: '30px',
                  textAlign: 'center',
                  background: 'rgba(0,0,0,0.2)',
                  borderRadius: '10px',
                  border: '1px dashed var(--border-subtle)',
                  color: 'var(--text-muted)',
                  fontSize: '0.88rem',
                }}
              >
                Usa el selector superior para añadir ejercicios a la rutina. Podrás ajustar series, repeticiones, descansos y cargas.
              </div>
            ) : (
              <div style={{ display: 'flex', flexDirection: 'column', gap: '10px' }}>
                {formData.exercises.map((item, index) => (
                  <div
                    key={index}
                    style={{
                      display: 'flex',
                      alignItems: 'center',
                      gap: '12px',
                      padding: '12px 14px',
                      background: 'rgba(255, 255, 255, 0.03)',
                      border: '1px solid var(--border-subtle)',
                      borderRadius: '10px',
                    }}
                  >
                    <GripVertical size={18} color="var(--text-muted)" />
                    <span style={{ fontWeight: 700, color: 'var(--accent-cyan)', width: '24px' }}>
                      #{index + 1}
                    </span>

                    <div style={{ flex: 1 }}>
                      <p style={{ fontWeight: 600, color: '#ffffff', fontSize: '0.9rem' }}>
                        {item.exercise_name || `Ejercicio ID: ${item.exercise_id}`}
                      </p>
                    </div>

                    <div style={{ display: 'flex', gap: '10px', alignItems: 'center' }}>
                      <div style={{ display: 'flex', alignItems: 'center', gap: '4px' }}>
                        <span style={{ fontSize: '0.75rem', color: 'var(--text-muted)' }}>Series:</span>
                        <input
                          type="number"
                          className="form-input"
                          style={{ width: '60px', padding: '4px 6px', textAlign: 'center' }}
                          min={1}
                          max={20}
                          value={item.sets}
                          onChange={(e) => handleUpdateExerciseParam(index, 'sets', parseInt(e.target.value, 10))}
                        />
                      </div>

                      <div style={{ display: 'flex', alignItems: 'center', gap: '4px' }}>
                        <span style={{ fontSize: '0.75rem', color: 'var(--text-muted)' }}>Reps:</span>
                        <input
                          type="number"
                          className="form-input"
                          style={{ width: '60px', padding: '4px 6px', textAlign: 'center' }}
                          min={1}
                          max={100}
                          value={item.reps}
                          onChange={(e) => handleUpdateExerciseParam(index, 'reps', parseInt(e.target.value, 10))}
                        />
                      </div>

                      <div style={{ display: 'flex', alignItems: 'center', gap: '4px' }}>
                        <span style={{ fontSize: '0.75rem', color: 'var(--text-muted)' }}>Descanso (s):</span>
                        <input
                          type="number"
                          className="form-input"
                          style={{ width: '65px', padding: '4px 6px', textAlign: 'center' }}
                          min={0}
                          step={15}
                          value={item.rest_seconds}
                          onChange={(e) => handleUpdateExerciseParam(index, 'rest_seconds', parseInt(e.target.value, 10))}
                        />
                      </div>

                      <div style={{ display: 'flex', alignItems: 'center', gap: '4px' }}>
                        <span style={{ fontSize: '0.75rem', color: 'var(--text-muted)' }}>Kg:</span>
                        <input
                          type="number"
                          className="form-input"
                          style={{ width: '65px', padding: '4px 6px', textAlign: 'center' }}
                          min={0}
                          step={0.5}
                          value={item.recommended_weight_kg || 0}
                          onChange={(e) => handleUpdateExerciseParam(index, 'recommended_weight_kg', parseFloat(e.target.value))}
                        />
                      </div>

                      <button
                        type="button"
                        onClick={() => handleRemoveExercise(index)}
                        style={{
                          background: 'transparent',
                          border: 'none',
                          color: '#ef4444',
                          cursor: 'pointer',
                          padding: '4px',
                        }}
                        title="Quitar de la rutina"
                      >
                        <X size={18} />
                      </button>
                    </div>
                  </div>
                ))}
              </div>
            )}
          </div>

          <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '12px', marginTop: '24px' }}>
            <button
              type="button"
              className="btn btn-secondary"
              onClick={() => setIsFormOpen(false)}
              disabled={actionLoading}
            >
              Cancelar
            </button>
            <button type="submit" className="btn btn-primary" disabled={actionLoading}>
              {actionLoading ? 'Guardando...' : editingRoutine ? 'Guardar Versión de Rutina' : 'Publicar / Crear Rutina'}
            </button>
          </div>
        </form>
      </Modal>

      {/* Modal Ficha Detallada */}
      <Modal
        isOpen={detailRoutine !== null}
        onClose={() => setDetailRoutine(null)}
        title={`Desglose: ${detailRoutine?.name} (Versión ${detailRoutine?.version})`}
        size="large"
      >
        {detailRoutine && (
          <div>
            <div style={{ display: 'flex', gap: '16px', marginBottom: '20px', flexWrap: 'wrap' }}>
              {detailRoutine.cover_image_url && (
                <img
                  src={getMediaUrl(detailRoutine.cover_image_url)}
                  alt={detailRoutine.name}
                  style={{ width: '240px', height: '140px', objectFit: 'cover', borderRadius: '12px', border: '1px solid var(--border-subtle)' }}
                />
              )}
              <div style={{ flex: 1 }}>
                <div style={{ display: 'flex', gap: '8px', marginBottom: '10px' }}>
                  <span className="badge badge-success">
                    {detailRoutine.publication_status === 'published'
                      ? 'Publicada'
                      : detailRoutine.publication_status === 'draft'
                        ? 'Borrador'
                        : 'Archivada'}
                  </span>
                  <span className="badge badge-purple">
                    {detailRoutine.difficulty_level === 'beginner'
                      ? 'Principiante'
                      : detailRoutine.difficulty_level === 'intermediate'
                        ? 'Intermedio'
                        : 'Avanzado'}
                  </span>
                  <span className="badge badge-info">
                    {detailRoutine.goal === 'hypertrophy'
                      ? 'Hipertrofia'
                      : detailRoutine.goal === 'strength'
                        ? 'Fuerza'
                        : detailRoutine.goal === 'fat_loss'
                          ? 'Quema de Grasa'
                          : detailRoutine.goal === 'endurance'
                            ? 'Resistencia'
                            : 'Movilidad y Salud'}
                  </span>
                </div>
                <p style={{ color: 'var(--text-secondary)', fontSize: '0.88rem', lineHeight: '1.5' }}>
                  {detailRoutine.description || 'Sin descripción.'}
                </p>
                <div style={{ marginTop: '10px', fontSize: '0.82rem', color: 'var(--text-muted)' }}>
                  Duración aproximada: <strong style={{ color: '#ffffff' }}>{detailRoutine.estimated_duration_minutes} minutos</strong>
                </div>
              </div>
            </div>

            <h4 style={{ fontSize: '1rem', fontWeight: 700, color: '#ffffff', marginBottom: '12px' }}>
              Secuencia de Entrenamiento
            </h4>
            <div className="table-container">
              <table className="custom-table">
                <thead>
                  <tr>
                    <th>Orden</th>
                    <th>Ejercicio</th>
                    <th>Series x Repeticiones</th>
                    <th>Descanso</th>
                    <th>Carga Sugerida</th>
                  </tr>
                </thead>
                <tbody>
                  {detailRoutine.exercises?.map((item) => (
                    <tr key={item.id}>
                      <td style={{ fontWeight: 700, color: 'var(--accent-cyan)' }}>#{item.sequence_order}</td>
                      <td style={{ fontWeight: 600 }}>{item.exercise_name}</td>
                      <td>
                        <span className="badge badge-info">
                          {item.sets} series x {item.reps} reps
                        </span>
                      </td>
                      <td>{item.rest_seconds} segundos</td>
                      <td>{item.recommended_weight_kg ? `${item.recommended_weight_kg} kg` : 'Autocarga'}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        )}
      </Modal>

      {/* Confirmación Eliminar */}
      <ConfirmDialog
        isOpen={deleteRoutine !== null}
        title="Eliminar Rutina"
        message={`¿Estás seguro de dar de baja la rutina "${deleteRoutine?.name}"? Se realizará un soft-delete protegiendo los entrenamientos históricos de los usuarios.`}
        confirmLabel="Eliminar Rutina"
        loading={actionLoading}
        onConfirm={handleDelete}
        onCancel={() => setDeleteRoutine(null)}
      />

      <CatalogAiSuggestModal
        isOpen={isSuggestOpen}
        onClose={() => setIsSuggestOpen(false)}
        kind="workouts"
        existingItems={routines.map((r) => ({ id: r.id, name: r.name }))}
        onAdded={fetchRoutines}
      />
    </div>
  );
};
