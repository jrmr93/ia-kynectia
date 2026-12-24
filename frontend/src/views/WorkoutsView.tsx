import React, { useEffect, useState, useCallback, useMemo } from 'react';
import { apiRequest, getMediaUrl } from '../api/client';
import type { WorkoutRoutine, Exercise, RoutineExercise, MuscleGroup, Equipment } from '../types';
import { useToast } from '../context/ToastContext';
import { Modal } from '../components/Modal';
import { ConfirmDialog } from '../components/ConfirmDialog';
import { ImageUpload } from '../components/ImageUpload';
import { CatalogAiSuggestModal } from '../components/CatalogAiSuggestModal';
import { ExerciseThumbnail } from '../components/ExerciseThumbnail';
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
  ChevronUp,
  ChevronDown,
  GripVertical,
  X,
  Sparkles,
  ImagePlus,
  Check,
} from 'lucide-react';

const normalizeText = (value?: string): string =>
  String(value || '')
    .toLowerCase()
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .trim();

type EditableRoutineExercise = RoutineExercise & { _uid?: string };

let nextExerciseUid = 1;
const makeExerciseUid = (): string => `rex_${Date.now()}_${nextExerciseUid++}`;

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
  const [muscleGroups, setMuscleGroups] = useState<MuscleGroup[]>([]);
  const [equipmentList, setEquipmentList] = useState<Equipment[]>([]);
  const [pickerSearch, setPickerSearch] = useState('');
  const [pickerMuscleId, setPickerMuscleId] = useState<number | 'all'>('all');
  const [pickerEquipmentId, setPickerEquipmentId] = useState<number | 'all' | 'bodyweight'>('all');
  const [pickerOnlyUnlinked, setPickerOnlyUnlinked] = useState(false);
  const [pendingRemoveExerciseIdx, setPendingRemoveExerciseIdx] = useState<number | null>(null);
  const [draggedExerciseIdx, setDraggedExerciseIdx] = useState<number | null>(null);
  const [dragOverExerciseIdx, setDragOverExerciseIdx] = useState<number | null>(null);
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
  const [autofillingInfo, setAutofillingInfo] = useState(false);
  const [autofillingExercises, setAutofillingExercises] = useState(false);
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
    exercises: [] as EditableRoutineExercise[],
  });

  const fetchExercisesList = async () => {
    try {
      const firstPage = await apiRequest<Exercise[]>('/exercises', { params: { page: 1, limit: 100 } });
      let allExercises = Array.isArray(firstPage.data) ? [...firstPage.data] : [];
      const totalP = firstPage.pagination?.totalPages || 1;
      if (totalP > 1) {
        const restPromises = [];
        for (let p = 2; p <= totalP; p++) {
          restPromises.push(apiRequest<Exercise[]>('/exercises', { params: { page: p, limit: 100 } }));
        }
        const restPages = await Promise.all(restPromises);
        for (const resPage of restPages) {
          if (Array.isArray(resPage.data)) {
            allExercises = allExercises.concat(resPage.data);
          }
        }
      }
      setExercisesList(allExercises);
    } catch (err: any) {
      console.error('Error al cargar catálogo de ejercicios para rutinas:', err);
    }
  };

  const fetchCatalogFilters = async () => {
    try {
      const [musclesRes, equipRes] = await Promise.all([
        apiRequest<MuscleGroup[]>('/muscles'),
        apiRequest<Equipment[]>('/equipment'),
      ]);
      setMuscleGroups(Array.isArray(musclesRes.data) ? musclesRes.data : []);
      setEquipmentList(Array.isArray(equipRes.data) ? equipRes.data : []);
    } catch (err: any) {
      console.error('Error al cargar músculos/implementos para selector de rutinas:', err);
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
    fetchCatalogFilters();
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
    setPickerSearch('');
    setPickerMuscleId('all');
    setPickerEquipmentId('all');
    setPickerOnlyUnlinked(false);
    setPendingRemoveExerciseIdx(null);
    setDraggedExerciseIdx(null);
    setDragOverExerciseIdx(null);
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
      setPickerSearch('');
      setPickerMuscleId('all');
      setPickerEquipmentId('all');
      setDraggedExerciseIdx(null);
      setDragOverExerciseIdx(null);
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
          _uid: makeExerciseUid(),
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

    if (formData.exercises.some((item) => Number(item.exercise_id) === exerciseId)) {
      showToast('info', `"${ex.name}" ya se encuentra agregado en esta rutina.`);
      return;
    }

    setFormData((prev) => {
      if (prev.exercises.some((item) => Number(item.exercise_id) === exerciseId)) {
        return prev;
      }
      return {
        ...prev,
        exercises: [
          ...prev.exercises,
          {
            _uid: makeExerciseUid(),
            exercise_id: ex.id,
            exercise_name: ex.name,
            exercise_name_en: ex.name_en,
            demo_image_url: ex.demo_image_url,
            demo_video_url: ex.demo_video_url,
            sequence_order: prev.exercises.length + 1,
            sets: 4,
            reps: 10,
            duration_seconds: 0,
            rest_seconds: 60,
            recommended_weight_kg: 0,
            specific_instructions: '',
          },
        ],
      };
    });
  };

  const handleMoveExercise = (fromIndex: number, toIndex: number) => {
    if (fromIndex === toIndex || fromIndex < 0 || toIndex < 0) return;
    setFormData((prev) => {
      if (toIndex >= prev.exercises.length) return prev;
      const updated = [...prev.exercises];
      const [moved] = updated.splice(fromIndex, 1);
      updated.splice(toIndex, 0, moved);
      return {
        ...prev,
        exercises: updated.map((item, idx) => ({ ...item, sequence_order: idx + 1 })),
      };
    });
  };

  const filteredPickerExercises = useMemo(() => {
    const q = normalizeText(pickerSearch);
    return exercisesList.filter((ex) => {
      if (pickerMuscleId !== 'all') {
        const matchesPrimary = Number(ex.primary_muscle_id) === pickerMuscleId;
        const matchesSecondary = (ex.secondary_muscles || []).some((m) => Number(m.id) === pickerMuscleId);
        if (!matchesPrimary && !matchesSecondary) return false;
      }
      if (pickerEquipmentId === 'bodyweight') {
        if ((ex.equipment || []).length > 0) return false;
      } else if (pickerEquipmentId !== 'all') {
        const matchesEquip = (ex.equipment || []).some((eq) => Number(eq.id) === pickerEquipmentId);
        if (!matchesEquip) return false;
      }
      if (pickerOnlyUnlinked && Number(ex.routines_count || 0) > 0) {
        return false;
      }
      if (q) {
        const matchesEs = normalizeText(ex.name).includes(q);
        const matchesEn = normalizeText(ex.name_en).includes(q);
        if (!matchesEs && !matchesEn) return false;
      }
      return true;
    });
  }, [exercisesList, pickerSearch, pickerMuscleId, pickerEquipmentId, pickerOnlyUnlinked]);

  const exerciseCountInRoutine = useMemo(() => {
    const map = new Map<number, number>();
    for (const item of formData.exercises) {
      map.set(item.exercise_id, (map.get(item.exercise_id) || 0) + 1);
    }
    return map;
  }, [formData.exercises]);

  const exerciseMetaMap = useMemo(() => {
    const map = new Map<number, { imageUrl?: string; videoUrl?: string; nameEn?: string }>();
    for (const ex of exercisesList) {
      map.set(ex.id, {
        imageUrl: ex.demo_image_url,
        videoUrl: ex.demo_video_url,
        nameEn: ex.name_en,
      });
    }
    return map;
  }, [exercisesList]);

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

    const seenExerciseIds = new Set<number>();
    for (const item of formData.exercises) {
      const exId = Number(item.exercise_id);
      if (seenExerciseIds.has(exId)) {
        showToast(
          'error',
          `El ejercicio "${item.exercise_name || `ID ${exId}`}" está repetido. Quita el duplicado antes de guardar.`
        );
        return;
      }
      seenExerciseIds.add(exId);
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

  const handleAutofillWorkoutInfo = async () => {
    const cleanName = formData.name.trim();
    if (cleanName.length < 2) {
      showToast('error', 'Escribe primero el nombre de la rutina.');
      return;
    }
    setAutofillingInfo(true);
    try {
      const res = await apiRequest<{
        description: string;
        goal: string;
        difficultyLevel: WorkoutRoutine['difficulty_level'];
        category: string;
        estimatedDurationMinutes: number;
        source: string;
      }>('/workouts/autofill', {
        method: 'POST',
        body: { name: cleanName, mode: 'info' },
      });
      const info = res.data;
      setFormData((prev) => ({
        ...prev,
        description: info.description || prev.description,
        goal: info.goal || prev.goal,
        difficultyLevel: info.difficultyLevel || prev.difficultyLevel,
        category: info.category || prev.category,
        estimatedDurationMinutes: info.estimatedDurationMinutes || prev.estimatedDurationMinutes,
      }));
      showToast('success', `Datos de la rutina completados con ${info.source}.`);
    } catch (err: any) {
      showToast('error', err.message || 'No se pudieron autocompletar los datos de la rutina.');
    } finally {
      setAutofillingInfo(false);
    }
  };

  const handleAutofillWorkoutExercises = async () => {
    const cleanName = formData.name.trim();
    if (cleanName.length < 2) {
      showToast('error', 'Escribe primero el nombre de la rutina para sugerir sus ejercicios.');
      return;
    }
    setAutofillingExercises(true);
    try {
      const res = await apiRequest<{
        exercises: RoutineExercise[];
        source: string;
      }>('/workouts/autofill', {
        method: 'POST',
        body: {
          name: cleanName,
          mode: 'exercises',
          description: formData.description || undefined,
          goal: formData.goal,
          difficultyLevel: formData.difficultyLevel,
          category: formData.category,
          estimatedDurationMinutes: Number(formData.estimatedDurationMinutes) || 45,
        },
      });
      const info = res.data;
      if (Array.isArray(info.exercises) && info.exercises.length > 0) {
        setFormData((prev) => ({
          ...prev,
          exercises: info.exercises.map((ex, idx) => ({
            ...ex,
            _uid: makeExerciseUid(),
            sequence_order: Number(ex.sequence_order) || idx + 1,
          })),
        }));
        showToast('success', `${info.exercises.length} ejercicio(s) asignados con ${info.source}.`);
      } else {
        showToast('info', 'Gemini no encontró ejercicios coincidentes en el catálogo.');
      }
    } catch (err: any) {
      showToast('error', err.message || 'No se pudieron autocompletar los ejercicios con Gemini.');
    } finally {
      setAutofillingExercises(false);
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
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '20px', flexWrap: 'wrap', gap: '12px' }}>
        <p style={{ color: 'var(--text-secondary)', fontSize: '0.85rem', margin: 0 }}>
          Diseño, secuenciación de ejercicios, series, repeticiones y versionado ({totalCount} rutinas).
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
                  onClick={handleAutofillWorkoutInfo}
                  disabled={autofillingInfo || formData.name.trim().length < 2}
                  className="btn btn-secondary btn-sm"
                  style={{ borderColor: 'rgba(0, 224, 255, 0.4)', color: '#00E0FF', display: 'inline-flex', alignItems: 'center', gap: '5px', padding: '4px 10px', fontSize: '0.75rem' }}
                  title="Completa únicamente la descripción, objetivo, dificultad, categoría y duración"
                >
                  {autofillingInfo ? <RefreshCw size={13} className="spin-animation" /> : <Sparkles size={13} />}
                  <span>{autofillingInfo ? 'Generando datos...' : 'Autocompletar con Gemini'}</span>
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

          {/* Buscador y Selector Avanzado para Añadir Ejercicios */}
          <div style={{ marginTop: '24px', marginBottom: '16px' }}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '10px', flexWrap: 'wrap', gap: '8px' }}>
              <div style={{ display: 'flex', alignItems: 'center', gap: '10px', flexWrap: 'wrap' }}>
                <label className="form-label" style={{ margin: 0 }}>
                  Ejercicios Configurados ({formData.exercises.length})
                </label>
                <button
                  type="button"
                  onClick={handleAutofillWorkoutExercises}
                  disabled={autofillingExercises || formData.name.trim().length < 2}
                  className="btn btn-secondary btn-sm"
                  style={{ borderColor: 'rgba(16, 185, 129, 0.45)', color: '#34d399', display: 'inline-flex', alignItems: 'center', gap: '5px', padding: '4px 10px', fontSize: '0.75rem' }}
                  title="Selecciona y rellena automáticamente los ejercicios de esta rutina usando Gemini AI"
                >
                  {autofillingExercises ? <RefreshCw size={13} className="spin-animation" /> : <Sparkles size={13} />}
                  <span>{autofillingExercises ? 'Sugiriendo ejercicios...' : 'Autocompletar ejercicios con Gemini'}</span>
                </button>
              </div>
              <span style={{ fontSize: '0.75rem', color: 'var(--text-muted)' }}>
                Arrastra desde el ícono o usa las flechas ↑ ↓ para reordenar
              </span>
            </div>

            {/* Panel de búsqueda por nombre (ES/EN), músculo e implemento */}
            <div
              style={{
                padding: '12px',
                borderRadius: '12px',
                background: 'rgba(0, 242, 254, 0.04)',
                border: '1px solid rgba(0, 242, 254, 0.18)',
                marginBottom: '14px',
                display: 'flex',
                flexDirection: 'column',
                gap: '10px',
              }}
            >
              <div style={{ display: 'flex', gap: '8px', flexWrap: 'wrap', alignItems: 'center' }}>
                <div style={{ position: 'relative', flex: '1 1 220px', minWidth: '180px' }}>
                  <Search
                    size={15}
                    color="var(--text-muted)"
                    style={{ position: 'absolute', left: '10px', top: '50%', transform: 'translateY(-50%)', pointerEvents: 'none' }}
                  />
                  <input
                    type="text"
                    className="form-input"
                    style={{ paddingLeft: '32px', paddingTop: '7px', paddingBottom: '7px', fontSize: '0.84rem' }}
                    placeholder="Buscar por nombre en español o inglés..."
                    value={pickerSearch}
                    onChange={(e) => setPickerSearch(e.target.value)}
                  />
                </div>

                <select
                  className="form-select"
                  style={{ flex: '0 1 190px', padding: '7px 10px', fontSize: '0.82rem' }}
                  value={pickerMuscleId === 'all' ? 'all' : String(pickerMuscleId)}
                  onChange={(e) => setPickerMuscleId(e.target.value === 'all' ? 'all' : Number(e.target.value))}
                >
                  <option value="all">Todos los músculos</option>
                  {muscleGroups.map((m) => (
                    <option key={m.id} value={m.id}>
                      {m.name}
                    </option>
                  ))}
                </select>

                <select
                  className="form-select"
                  style={{ flex: '0 1 195px', padding: '7px 10px', fontSize: '0.82rem' }}
                  value={
                    pickerEquipmentId === 'all' || pickerEquipmentId === 'bodyweight'
                      ? pickerEquipmentId
                      : String(pickerEquipmentId)
                  }
                  onChange={(e) => {
                    const v = e.target.value;
                    setPickerEquipmentId(v === 'all' || v === 'bodyweight' ? v : Number(v));
                  }}
                >
                  <option value="all">Todos los implementos</option>
                  <option value="bodyweight">Peso corporal (sin equipo)</option>
                  {equipmentList.map((eq) => (
                    <option key={eq.id} value={eq.id}>
                      {eq.name}
                    </option>
                  ))}
                </select>

                <label style={{ display: 'inline-flex', alignItems: 'center', gap: '6px', fontSize: '0.78rem', color: 'var(--text-secondary)', cursor: 'pointer', whiteSpace: 'nowrap' }}>
                  <input
                    type="checkbox"
                    checked={pickerOnlyUnlinked}
                    onChange={(e) => setPickerOnlyUnlinked(e.target.checked)}
                  />
                  <span>Sin rutina vinculada</span>
                </label>

                {(pickerSearch || pickerMuscleId !== 'all' || pickerEquipmentId !== 'all' || pickerOnlyUnlinked) && (
                  <button
                    type="button"
                    className="btn btn-secondary"
                    style={{ padding: '6px 10px', fontSize: '0.76rem' }}
                    onClick={() => {
                      setPickerSearch('');
                      setPickerMuscleId('all');
                      setPickerEquipmentId('all');
                      setPickerOnlyUnlinked(false);
                    }}
                  >
                    <X size={13} /> Limpiar
                  </button>
                )}
              </div>

              <div
                style={{
                  maxHeight: '210px',
                  overflowY: 'auto',
                  display: 'flex',
                  flexDirection: 'column',
                  gap: '6px',
                  paddingRight: '4px',
                }}
              >
                {filteredPickerExercises.length === 0 ? (
                  <p style={{ textAlign: 'center', color: 'var(--text-muted)', fontSize: '0.82rem', padding: '14px 8px' }}>
                    No se encontraron ejercicios con los filtros actuales.
                  </p>
                ) : (
                  filteredPickerExercises.map((ex) => {
                    const isAdded = (exerciseCountInRoutine.get(ex.id) || 0) > 0;
                    const equipNames = (ex.equipment || []).map((eq) => eq.name);
                    return (
                      <div
                        key={ex.id}
                        style={{
                          display: 'flex',
                          alignItems: 'center',
                          justifyContent: 'space-between',
                          gap: '10px',
                          padding: '8px 10px',
                          borderRadius: '8px',
                          background: isAdded ? 'rgba(16, 185, 129, 0.14)' : 'rgba(255, 255, 255, 0.03)',
                          border: isAdded ? '1px solid rgba(16, 185, 129, 0.55)' : '1px solid rgba(255, 255, 255, 0.07)',
                          borderLeft: isAdded ? '4px solid #10b981' : '1px solid rgba(255, 255, 255, 0.07)',
                          boxShadow: isAdded ? '0 0 0 1px rgba(16, 185, 129, 0.12) inset' : 'none',
                        }}
                      >
                        <div style={{ display: 'flex', alignItems: 'center', gap: '10px', minWidth: 0, flex: 1 }}>
                          <ExerciseThumbnail
                            exerciseId={ex.id}
                            name={ex.name}
                            nameEn={ex.name_en}
                            imageUrl={ex.demo_image_url}
                            videoUrl={ex.demo_video_url}
                            width={40}
                            height={50}
                          />
                          <div style={{ minWidth: 0, flex: 1 }}>
                            <div style={{ display: 'flex', alignItems: 'center', gap: '8px', flexWrap: 'wrap' }}>
                              <span style={{ fontWeight: 700, color: isAdded ? '#a7f3d0' : '#ffffff', fontSize: '0.86rem' }}>
                                {ex.name}
                              </span>
                              {isAdded && (
                                <span
                                  style={{
                                    display: 'inline-flex',
                                    alignItems: 'center',
                                    gap: '3px',
                                    fontSize: '0.68rem',
                                    fontWeight: 700,
                                    color: '#052e16',
                                    background: '#10b981',
                                    padding: '2px 7px',
                                    borderRadius: '999px',
                                  }}
                                >
                                  <Check size={10} strokeWidth={3} /> Ya agregado
                                </span>
                              )}
                            </div>
                            {ex.name_en && (
                              <p style={{ fontSize: '0.73rem', color: 'var(--accent-cyan)', fontStyle: 'italic', margin: '1px 0 3px' }}>
                                {ex.name_en}
                              </p>
                            )}
                            <div style={{ display: 'flex', gap: '6px', flexWrap: 'wrap', fontSize: '0.7rem', color: 'var(--text-secondary)' }}>
                              {ex.primary_muscle_name && (
                                <span style={{ background: 'rgba(0, 224, 255, 0.12)', color: '#7dd3fc', padding: '1px 6px', borderRadius: '6px' }}>
                                  {ex.primary_muscle_name}
                                </span>
                              )}
                              <span style={{ background: 'rgba(255, 255, 255, 0.06)', padding: '1px 6px', borderRadius: '6px' }}>
                                {equipNames.length > 0 ? equipNames.join(', ') : 'Peso corporal'}
                              </span>
                              <span style={{ opacity: 0.75 }}>{ex.difficulty_level}</span>
                            </div>
                          </div>
                        </div>

                        <button
                          type="button"
                          className="btn btn-secondary"
                          disabled={isAdded}
                          title={isAdded ? 'Este ejercicio ya está en la rutina' : 'Añadir ejercicio a la rutina'}
                          style={{
                            padding: '5px 10px',
                            fontSize: '0.76rem',
                            borderColor: isAdded ? 'rgba(16, 185, 129, 0.45)' : 'rgba(0, 242, 254, 0.4)',
                            background: isAdded ? 'rgba(16, 185, 129, 0.18)' : undefined,
                            color: isAdded ? '#6ee7b7' : '#00E0FF',
                            cursor: isAdded ? 'not-allowed' : 'pointer',
                            whiteSpace: 'nowrap',
                          }}
                          onClick={() => handleAddExerciseToRoutine(ex.id)}
                        >
                          {isAdded ? (
                            <>
                              <Check size={13} /> Agregado
                            </>
                          ) : (
                            <>
                              <Plus size={13} /> Añadir
                            </>
                          )}
                        </button>
                      </div>
                    );
                  })
                )}
              </div>
              <div style={{ fontSize: '0.72rem', color: 'var(--text-muted)', textAlign: 'right' }}>
                Mostrando {filteredPickerExercises.length} de {exercisesList.length} ejercicio(s)
              </div>
            </div>

            {/* Lista Interactiva de Ejercicios (Reordenable por arrastrar o flechas ↑ ↓) */}
            {formData.exercises.length === 0 ? (
              <div
                style={{
                  padding: '26px',
                  textAlign: 'center',
                  background: 'rgba(0,0,0,0.2)',
                  borderRadius: '10px',
                  border: '1px dashed var(--border-subtle)',
                  color: 'var(--text-muted)',
                  fontSize: '0.88rem',
                }}
              >
                Usa el buscador superior para filtrar por nombre (ES/EN), músculo o implemento y añadir ejercicios.
              </div>
            ) : (
              <div style={{ display: 'flex', flexDirection: 'column', gap: '10px' }}>
                {formData.exercises.map((item, index) => {
                  const isDragging = draggedExerciseIdx === index;
                  const isDragOver = dragOverExerciseIdx === index && draggedExerciseIdx !== index;
                  return (
                    <div
                      key={item._uid || `${item.exercise_id}-${index}`}
                      draggable
                      onDragStart={(e) => {
                        setDraggedExerciseIdx(index);
                        e.dataTransfer.effectAllowed = 'move';
                        e.dataTransfer.setData('text/plain', String(index));
                      }}
                      onDragOver={(e) => {
                        e.preventDefault();
                        e.dataTransfer.dropEffect = 'move';
                        if (dragOverExerciseIdx !== index) {
                          setDragOverExerciseIdx(index);
                        }
                      }}
                      onDragLeave={() => {
                        if (dragOverExerciseIdx === index) {
                          setDragOverExerciseIdx(null);
                        }
                      }}
                      onDrop={(e) => {
                        e.preventDefault();
                        const fromRaw = e.dataTransfer.getData('text/plain');
                        const from = draggedExerciseIdx !== null ? draggedExerciseIdx : parseInt(fromRaw, 10);
                        if (!Number.isNaN(from) && from !== index) {
                          handleMoveExercise(from, index);
                        }
                        setDraggedExerciseIdx(null);
                        setDragOverExerciseIdx(null);
                      }}
                      onDragEnd={() => {
                        setDraggedExerciseIdx(null);
                        setDragOverExerciseIdx(null);
                      }}
                      style={{
                        display: 'flex',
                        alignItems: 'center',
                        gap: '10px',
                        padding: '10px 12px',
                        background: isDragOver ? 'rgba(0, 224, 255, 0.12)' : 'rgba(255, 255, 255, 0.03)',
                        border: isDragOver
                          ? '1px dashed var(--accent-cyan)'
                          : '1px solid var(--border-subtle)',
                        borderRadius: '10px',
                        opacity: isDragging ? 0.5 : 1,
                        transition: 'background 0.15s, border-color 0.15s',
                        flexWrap: 'wrap',
                      }}
                    >
                      <div
                        style={{ display: 'flex', alignItems: 'center', gap: '4px', cursor: 'grab' }}
                        title="Arrastrar para reordenar"
                      >
                        <GripVertical size={18} color="var(--text-muted)" />
                        <div style={{ display: 'flex', flexDirection: 'column', gap: '1px' }}>
                          <button
                            type="button"
                            onClick={() => handleMoveExercise(index, index - 1)}
                            disabled={index === 0}
                            title="Subir ejercicio"
                            style={{
                              background: 'rgba(255,255,255,0.06)',
                              border: 'none',
                              borderRadius: '4px',
                              color: index === 0 ? 'rgba(255,255,255,0.2)' : '#ffffff',
                              cursor: index === 0 ? 'not-allowed' : 'pointer',
                              padding: '1px 3px',
                              display: 'flex',
                              alignItems: 'center',
                            }}
                          >
                            <ChevronUp size={13} />
                          </button>
                          <button
                            type="button"
                            onClick={() => handleMoveExercise(index, index + 1)}
                            disabled={index === formData.exercises.length - 1}
                            title="Bajar ejercicio"
                            style={{
                              background: 'rgba(255,255,255,0.06)',
                              border: 'none',
                              borderRadius: '4px',
                              color: index === formData.exercises.length - 1 ? 'rgba(255,255,255,0.2)' : '#ffffff',
                              cursor: index === formData.exercises.length - 1 ? 'not-allowed' : 'pointer',
                              padding: '1px 3px',
                              display: 'flex',
                              alignItems: 'center',
                            }}
                          >
                            <ChevronDown size={13} />
                          </button>
                        </div>
                      </div>

                      <span style={{ fontWeight: 700, color: 'var(--accent-cyan)', width: '24px' }}>
                        #{index + 1}
                      </span>

                      <ExerciseThumbnail
                        exerciseId={item.exercise_id}
                        name={item.exercise_name || `Ejercicio ${item.exercise_id}`}
                        nameEn={item.exercise_name_en || exerciseMetaMap.get(item.exercise_id)?.nameEn}
                        imageUrl={item.demo_image_url || exerciseMetaMap.get(item.exercise_id)?.imageUrl}
                        videoUrl={item.demo_video_url || exerciseMetaMap.get(item.exercise_id)?.videoUrl}
                        width={40}
                        height={50}
                      />

                      <div style={{ flex: '1 1 180px', minWidth: '140px' }}>
                        <p style={{ fontWeight: 600, color: '#ffffff', fontSize: '0.9rem', margin: 0 }}>
                          {item.exercise_name || `Ejercicio ID: ${item.exercise_id}`}
                        </p>
                        {item.exercise_name_en && (
                          <p style={{ fontSize: '0.72rem', color: 'var(--text-muted)', fontStyle: 'italic', margin: 0 }}>
                            {item.exercise_name_en}
                          </p>
                        )}
                      </div>

                      <div style={{ display: 'flex', gap: '10px', alignItems: 'center', flexWrap: 'wrap' }}>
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
                          onClick={() => setPendingRemoveExerciseIdx(index)}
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
                  );
                })}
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
                      <td style={{ fontWeight: 600 }}>
                        <div style={{ display: 'flex', alignItems: 'center', gap: '10px' }}>
                          <ExerciseThumbnail
                            exerciseId={item.exercise_id}
                            name={item.exercise_name || `Ejercicio ${item.exercise_id}`}
                            nameEn={item.exercise_name_en || exerciseMetaMap.get(item.exercise_id)?.nameEn}
                            imageUrl={item.demo_image_url || exerciseMetaMap.get(item.exercise_id)?.imageUrl}
                            videoUrl={item.demo_video_url || exerciseMetaMap.get(item.exercise_id)?.videoUrl}
                            width={36}
                            height={46}
                          />
                          <div>
                            <div style={{ color: '#ffffff' }}>{item.exercise_name}</div>
                            {(item.exercise_name_en || exerciseMetaMap.get(item.exercise_id)?.nameEn) && (
                              <div style={{ fontSize: '0.72rem', color: 'var(--accent-cyan)', fontStyle: 'italic', fontWeight: 400 }}>
                                {item.exercise_name_en || exerciseMetaMap.get(item.exercise_id)?.nameEn}
                              </div>
                            )}
                          </div>
                        </div>
                      </td>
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

      <ConfirmDialog
        isOpen={pendingRemoveExerciseIdx !== null}
        title="Quitar ejercicio de la rutina"
        message={`¿Estás seguro de quitar "${
          pendingRemoveExerciseIdx !== null
            ? formData.exercises[pendingRemoveExerciseIdx]?.exercise_name || 'este ejercicio'
            : ''
        }" de la rutina actual?`}
        confirmLabel="Quitar ejercicio"
        onConfirm={() => {
          if (pendingRemoveExerciseIdx !== null) {
            handleRemoveExercise(pendingRemoveExerciseIdx);
          }
          setPendingRemoveExerciseIdx(null);
        }}
        onCancel={() => setPendingRemoveExerciseIdx(null)}
      />

      <CatalogAiSuggestModal
        isOpen={isSuggestOpen}
        onClose={() => setIsSuggestOpen(false)}
        kind="workouts"
        existingItems={routines.map((r) => ({ id: r.id, name: r.name }))}
        muscleGroups={muscleGroups.map((m) => ({ id: m.id, name: m.name }))}
        onAdded={() => {
          fetchRoutines();
          fetchExercisesList();
        }}
      />
    </div>
  );
};
