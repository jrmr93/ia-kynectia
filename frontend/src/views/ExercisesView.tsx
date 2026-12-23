import React, { useEffect, useState, useCallback } from 'react';
import { apiRequest, getMediaUrl } from '../api/client';
import type { Exercise, MuscleGroup, Equipment } from '../types';
import { useToast } from '../context/ToastContext';
import { Modal } from '../components/Modal';
import { ConfirmDialog } from '../components/ConfirmDialog';
import { ImageUpload } from '../components/ImageUpload';
import { HumanBodyVisualizer } from '../components/HumanBodyVisualizer';
import { SuggestExercisesModal } from '../components/SuggestExercisesModal';
import {
  Activity,
  Plus,
  Eye,
  Edit2,
  Trash2,
  Power,
  RefreshCw,
  Search,
  ChevronLeft,
  ChevronRight,
  ShieldCheck,
  Film,
  UploadCloud,
  CheckCircle2,
  Filter,
  X,
  Sparkles,
  Copy,
  Check,
  Download,
  ExternalLink,
  KeyRound,
  AlertTriangle,
  Wand2,
} from 'lucide-react';

const captureVideoThumbnailBase64 = (videoSrc: string): Promise<string | null> => {
  return new Promise((resolve) => {
    if (!videoSrc) {
      resolve(null);
      return;
    }

    const video = document.createElement('video');
    let settled = false;
    let timeoutId: number | null = null;

    const finish = (result: string | null) => {
      if (settled) return;
      settled = true;
      if (timeoutId !== null) window.clearTimeout(timeoutId);
      video.onloadedmetadata = null;
      video.onseeked = null;
      video.onerror = null;
      try {
        video.pause();
        video.removeAttribute('src');
        video.load();
      } catch {
        // Ignorar errores de limpieza
      }
      resolve(result);
    };

    timeoutId = window.setTimeout(() => finish(null), 10000);

    video.crossOrigin = 'anonymous';
    video.muted = true;
    video.playsInline = true;
    video.preload = 'auto';

    video.onerror = () => finish(null);

    video.onloadedmetadata = () => {
      const duration = Number.isFinite(video.duration) && video.duration > 0 ? video.duration : 1;
      const targetTime = Math.min(0.8, Math.max(0.1, duration * 0.15));
      try {
        video.currentTime = Math.min(targetTime, Math.max(0, duration - 0.05));
      } catch {
        finish(null);
      }
    };

    video.onseeked = () => {
      try {
        const vw = video.videoWidth;
        const vh = video.videoHeight;
        if (!vw || !vh) {
          finish(null);
          return;
        }
        const maxDim = 720;
        const scale = Math.min(1, maxDim / Math.max(vw, vh));
        const cw = Math.max(1, Math.round(vw * scale));
        const ch = Math.max(1, Math.round(vh * scale));
        const canvas = document.createElement('canvas');
        canvas.width = cw;
        canvas.height = ch;
        const ctx = canvas.getContext('2d');
        if (!ctx) {
          finish(null);
          return;
        }
        ctx.drawImage(video, 0, 0, cw, ch);
        const dataUrl = canvas.toDataURL('image/jpeg', 0.85);
        finish(dataUrl && dataUrl.length > 200 ? dataUrl : null);
      } catch {
        // Por ejemplo, canvas contaminado por CORS en videos externos
        finish(null);
      }
    };

    video.src = videoSrc;
  });
};

export const ExercisesView: React.FC = () => {
  const { showToast } = useToast();

  const [exercises, setExercises] = useState<Exercise[]>([]);
  const [muscleGroups, setMuscleGroups] = useState<MuscleGroup[]>([]);
  const [equipmentList, setEquipmentList] = useState<Equipment[]>([]);

  const [loading, setLoading] = useState(true);
  const [search, setSearch] = useState('');
  const [difficultyFilter, setDifficultyFilter] = useState('all');
  const [typeFilter, setTypeFilter] = useState('all');
  const [statusFilter, setStatusFilter] = useState('all');
  const [selectedMuscleGroupId, setSelectedMuscleGroupId] = useState<number | null>(null);
  const [hoveredMuscleGroupId, setHoveredMuscleGroupId] = useState<number | null>(null);
  const [showBodyVisualizer, setShowBodyVisualizer] = useState(true);
  const [page, setPage] = useState(1);
  const [totalPages, setTotalPages] = useState(1);
  const [totalCount, setTotalCount] = useState(0);

  // Modales
  const [detailExercise, setDetailExercise] = useState<Exercise | null>(null);
  const [isFormOpen, setIsFormOpen] = useState(false);
  const [editingExercise, setEditingExercise] = useState<Exercise | null>(null);
  const [deleteExercise, setDeleteExercise] = useState<Exercise | null>(null);
  const [isSuggestOpen, setIsSuggestOpen] = useState(false);
  const [actionLoading, setActionLoading] = useState(false);

  // Form State
  const [formData, setFormData] = useState({
    name: '',
    nameEn: '',
    description: '',
    executionInstructions: '',
    difficultyLevel: 'intermediate' as Exercise['difficulty_level'],
    exerciseType: 'strength' as Exercise['exercise_type'],
    demoImageUrl: '',
    demoVideoUrl: '',
    safetyRecommendations: '',
    videoPrompt: '',
    videoPromptGender: 'hombre' as 'hombre' | 'mujer',
    publicationStatus: 'published' as Exercise['publication_status'],
    isActive: true,
    primaryMuscleGroupId: 0,
    secondaryMuscleGroupIds: [] as number[],
    equipmentIds: [] as number[],
  });

  const [uploadingVideo, setUploadingVideo] = useState(false);
  const [videoInputMode, setVideoInputMode] = useState<'upload' | 'url'>('upload');
  const [autofilling, setAutofilling] = useState(false);
  const [autofillMeta, setAutofillMeta] = useState<{ source: string; matchedName?: string; primaryMuscleName?: string } | null>(null);

  // Estado para Google Gemini AI y Prompt de Google Flow
  const [geminiConfig, setGeminiConfig] = useState<{
    configured: boolean;
    source: 'env' | 'db' | null;
    maskedKey: string | null;
    model: string;
  } | null>(null);
  const [showGeminiConfig, setShowGeminiConfig] = useState(false);
  const [geminiApiKeyInput, setGeminiApiKeyInput] = useState('');
  const [geminiModelInput, setGeminiModelInput] = useState('gemini-3.5-flash-lite');
  const [savingGeminiConfig, setSavingGeminiConfig] = useState(false);
  const [generatingPrompt, setGeneratingPrompt] = useState(false);
  const [promptCopied, setPromptCopied] = useState(false);

  const fetchGeminiConfig = useCallback(async () => {
    try {
      const res = await apiRequest<{
        configured: boolean;
        source: 'env' | 'db' | null;
        maskedKey: string | null;
        model: string;
      }>('/exercises/gemini-config');
      setGeminiConfig(res.data);
      if (res.data?.model) {
        setGeminiModelInput(res.data.model);
      }
    } catch {
      setGeminiConfig(null);
    }
  }, []);

  const handleSaveGeminiConfig = async () => {
    const cleanKey = geminiApiKeyInput.trim();
    if (!cleanKey && !geminiConfig?.configured) {
      showToast('error', 'Ingresa tu API Key de Google Gemini.');
      return;
    }
    setSavingGeminiConfig(true);
    try {
      const body: any = { model: geminiModelInput.trim() || 'gemini-3.5-flash-lite' };
      if (cleanKey) body.apiKey = cleanKey;
      const res = await apiRequest<{
        configured: boolean;
        source: 'env' | 'db' | null;
        maskedKey: string | null;
        model: string;
      }>('/exercises/gemini-config', {
        method: 'PUT',
        body,
      });
      setGeminiConfig(res.data);
      setGeminiApiKeyInput('');
      setShowGeminiConfig(false);
      showToast('success', `Gemini AI configurado correctamente (${res.data.model}).`);
    } catch (err: any) {
      showToast('error', err.message || 'No se pudo guardar la configuración de Gemini AI.');
    } finally {
      setSavingGeminiConfig(false);
    }
  };

  const copyTextSafe = async (text: string): Promise<boolean> => {
    try {
      if (navigator.clipboard && window.isSecureContext) {
        await navigator.clipboard.writeText(text);
        return true;
      }
    } catch {
      // Fallback para origen HTTP en LAN
    }
    try {
      const ta = document.createElement('textarea');
      ta.value = text;
      ta.style.position = 'fixed';
      ta.style.left = '-9999px';
      document.body.appendChild(ta);
      ta.focus();
      ta.select();
      const ok = document.execCommand('copy');
      document.body.removeChild(ta);
      return ok;
    } catch {
      return false;
    }
  };

  const handleCopyPrompt = async (text: string) => {
    if (!text.trim()) return;
    const ok = await copyTextSafe(text);
    if (ok) {
      setPromptCopied(true);
      showToast('success', 'Prompt copiado. Pégalo en Google Flow junto con el logo de Kynectia.');
      window.setTimeout(() => setPromptCopied(false), 2200);
    } else {
      showToast('error', 'No se pudo copiar automáticamente. Selecciona el texto y cópialo manualmente.');
    }
  };

  const handleAutofillExercise = async () => {
    const trimmedName = formData.name.trim();
    if (trimmedName.length < 2) {
      showToast('error', 'Ingresa primero el nombre del ejercicio para autocompletar con Gemini AI.');
      return;
    }

    setAutofilling(true);
    setAutofillMeta(null);
    try {
      const res = await apiRequest<{
        name?: string;
        nameEn?: string;
        translatedFromEnglish?: boolean;
        primaryMuscleGroupId: number;
        primaryMuscleName: string;
        difficultyLevel: Exercise['difficulty_level'];
        exerciseType: Exercise['exercise_type'];
        secondaryMuscleGroupIds: number[];
        equipmentIds: number[];
        createdEquipment?: { id: number; name: string; category: string }[];
        description: string;
        executionInstructions: string;
        safetyRecommendations: string;
        source: string;
        model: string;
        matchedName?: string;
      }>('/exercises/autofill', {
        method: 'POST',
        body: {
          name: trimmedName,
          primaryMuscleGroupId: formData.primaryMuscleGroupId || null,
        },
      });

      const info = res.data;
      const nextPrimaryId = info.primaryMuscleGroupId || formData.primaryMuscleGroupId;
      const resolvedNameEs = info.name?.trim() || '';
      setFormData((prev) => ({
        ...prev,
        name: resolvedNameEs || prev.name,
        nameEn: info.nameEn || prev.nameEn,
        primaryMuscleGroupId: nextPrimaryId,
        difficultyLevel: info.difficultyLevel || prev.difficultyLevel,
        exerciseType: info.exerciseType || prev.exerciseType,
        secondaryMuscleGroupIds: Array.isArray(info.secondaryMuscleGroupIds)
          ? info.secondaryMuscleGroupIds.filter((id) => id !== nextPrimaryId)
          : prev.secondaryMuscleGroupIds,
        equipmentIds: Array.isArray(info.equipmentIds) ? info.equipmentIds : prev.equipmentIds,
        description: info.description || prev.description,
        executionInstructions: info.executionInstructions || prev.executionInstructions,
        safetyRecommendations: info.safetyRecommendations || prev.safetyRecommendations,
      }));

      setAutofillMeta({
        source: info.source,
        matchedName: resolvedNameEs || info.matchedName,
        primaryMuscleName: info.primaryMuscleName,
      });
      const createdEq = info.createdEquipment || [];
      if (createdEq.length > 0) {
        await fetchAuxiliaryData();
      }
      const eqSuffix =
        createdEq.length > 0
          ? ` Implementos creados: ${createdEq.map((e) => e.name).join(', ')}.`
          : '';
      const translatedSuffix =
        info.translatedFromEnglish && resolvedNameEs
          ? ` Nombre traducido al español: "${resolvedNameEs}".`
          : '';
      showToast(
        'success',
        `Ejercicio completado con ${info.source}. Músculo principal: ${info.primaryMuscleName}.${translatedSuffix}${eqSuffix}`
      );
    } catch (err: any) {
      const msg = err.message || 'No se pudo autocompletar el ejercicio con Gemini AI.';
      showToast('error', msg);
      if (msg.toLowerCase().includes('api key')) {
        setShowGeminiConfig(true);
      }
    } finally {
      setAutofilling(false);
    }
  };

  const handleGenerateVideoPrompt = async () => {
    const trimmedName = formData.name.trim();
    if (trimmedName.length < 2) {
      showToast('error', 'Ingresa primero el nombre del ejercicio para generar el prompt de Google Flow.');
      return;
    }

    setGeneratingPrompt(true);
    try {
      const primaryMuscleName = muscleGroups.find((m) => m.id === formData.primaryMuscleGroupId)?.name || null;
      const res = await apiRequest<{
        videoPrompt: string;
        gender: 'hombre' | 'mujer';
        model: string;
        savedToExercise: boolean;
        logoUrl: string;
      }>('/exercises/generate-video-prompt', {
        method: 'POST',
        body: {
          exerciseId: editingExercise?.id || null,
          name: trimmedName,
          gender: formData.videoPromptGender,
          primaryMuscleGroupId: formData.primaryMuscleGroupId || null,
          primaryMuscleName,
          secondaryMuscleGroupIds: formData.secondaryMuscleGroupIds,
          equipmentIds: formData.equipmentIds,
          difficultyLevel: formData.difficultyLevel,
          exerciseType: formData.exerciseType,
          executionInstructions: formData.executionInstructions,
          safetyRecommendations: formData.safetyRecommendations,
        },
      });

      setFormData((prev) => ({
        ...prev,
        videoPrompt: res.data.videoPrompt,
        videoPromptGender: res.data.gender,
      }));
      if (res.data.savedToExercise) {
        setEditingExercise((prev) =>
          prev
            ? { ...prev, video_prompt: res.data.videoPrompt, video_prompt_gender: res.data.gender }
            : prev
        );
        fetchExercises();
        showToast('success', 'Prompt para Google Flow generado y almacenado en el ejercicio.');
      } else {
        showToast('success', 'Prompt para Google Flow generado. Se guardará al registrar el ejercicio.');
      }
    } catch (err: any) {
      const msg = err.message || 'No se pudo generar el prompt para Google Flow.';
      showToast('error', msg);
      if (msg.toLowerCase().includes('api key')) {
        setShowGeminiConfig(true);
      }
    } finally {
      setGeneratingPrompt(false);
    }
  };

  const handleVideoFileChange = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;

    if (!file.type.startsWith('video/')) {
      showToast('error', 'Por favor selecciona un archivo de video válido (MP4, WebM, MOV).');
      return;
    }

    if (file.size > 100 * 1024 * 1024) {
      showToast('error', 'El video no debe exceder los 100MB.');
      return;
    }

    setUploadingVideo(true);
    try {
      const data = new FormData();
      data.append('video', file);

      const res = await apiRequest<{ videoUrl: string }>('/exercises/upload-video', {
        method: 'POST',
        body: data,
        isFormData: true,
      });

      setFormData((prev) => ({ ...prev, demoVideoUrl: res.data.videoUrl }));
      showToast('success', 'Video subido correctamente al almacenamiento.');
    } catch (err: any) {
      showToast('error', err.message || 'Error al subir el video.');
    } finally {
      setUploadingVideo(false);
      e.target.value = '';
    }
  };

  const handleRemoveVideo = async () => {
    if (!formData.demoVideoUrl) return;

    const confirmDelete = window.confirm(
      '¿Deseas eliminar este video? Se borrará permanentemente del almacenamiento para no consumir espacio en disco.'
    );
    if (!confirmDelete) return;

    setActionLoading(true);
    try {
      if (editingExercise?.id && editingExercise.demo_video_url === formData.demoVideoUrl) {
        await apiRequest(`/exercises/${editingExercise.id}/video`, { method: 'DELETE' });
      } else {
        await apiRequest('/exercises/delete-video-file', {
          method: 'POST',
          body: { videoUrl: formData.demoVideoUrl },
        });
      }
      setFormData((prev) => ({ ...prev, demoVideoUrl: '' }));
      showToast('success', 'Video eliminado y espacio liberado.');
      fetchExercises();
    } catch (err: any) {
      showToast('error', err.message || 'Error al eliminar el video.');
    } finally {
      setActionLoading(false);
    }
  };

  const fetchAuxiliaryData = async () => {
    try {
      const [musclesRes, equipRes] = await Promise.all([
        apiRequest<MuscleGroup[]>('/muscles'),
        apiRequest<Equipment[]>('/equipment'),
      ]);
      setMuscleGroups(musclesRes.data);
      setEquipmentList(equipRes.data);
    } catch (err: any) {
      console.error('Error al cargar datos auxiliares:', err);
    }
  };

  const fetchExercises = useCallback(async () => {
    setLoading(true);
    try {
      const params: any = { page, limit: 8 };
      if (search) params.search = search;
      if (difficultyFilter !== 'all') params.difficultyLevel = difficultyFilter;
      if (typeFilter !== 'all') params.exerciseType = typeFilter;
      if (statusFilter !== 'all') params.publicationStatus = statusFilter;
      if (selectedMuscleGroupId) params.muscleGroupId = selectedMuscleGroupId;

      const res = await apiRequest<Exercise[]>('/exercises', { params });
      setExercises(res.data);
      if (res.pagination) {
        setTotalPages(res.pagination.totalPages);
        setTotalCount(res.pagination.total);
      }
    } catch (err: any) {
      showToast('error', err.message || 'Error al obtener ejercicios.');
    } finally {
      setLoading(false);
    }
  }, [page, search, difficultyFilter, typeFilter, statusFilter, selectedMuscleGroupId, showToast]);

  useEffect(() => {
    fetchAuxiliaryData();
  }, []);

  useEffect(() => {
    fetchExercises();
  }, [fetchExercises]);

  const handleOpenCreate = () => {
    setEditingExercise(null);
    setAutofillMeta(null);
    setPromptCopied(false);
    setShowGeminiConfig(false);
    fetchGeminiConfig();
    setFormData({
      name: '',
      nameEn: '',
      description: '',
      executionInstructions: '',
      difficultyLevel: 'intermediate',
      exerciseType: 'strength',
      demoImageUrl: '',
      demoVideoUrl: '',
      safetyRecommendations: '',
      videoPrompt: '',
      videoPromptGender: 'hombre',
      publicationStatus: 'published',
      isActive: true,
      primaryMuscleGroupId: 0,
      secondaryMuscleGroupIds: [],
      equipmentIds: [],
    });
    setIsFormOpen(true);
  };

  const handleOpenEdit = async (ex: Exercise) => {
    try {
      const res = await apiRequest<Exercise>(`/exercises/${ex.id}`);
      const fullEx = res.data;
      setEditingExercise(fullEx);
      setAutofillMeta(null);
      setPromptCopied(false);
      setShowGeminiConfig(false);
      fetchGeminiConfig();

      setFormData({
        name: fullEx.name,
        nameEn: fullEx.name_en || '',
        description: fullEx.description || '',
        executionInstructions: fullEx.execution_instructions || '',
        difficultyLevel: fullEx.difficulty_level,
        exerciseType: fullEx.exercise_type,
        demoImageUrl: fullEx.demo_image_url || '',
        demoVideoUrl: fullEx.demo_video_url || '',
        safetyRecommendations: fullEx.safety_recommendations || '',
        videoPrompt: fullEx.video_prompt || '',
        videoPromptGender: fullEx.video_prompt_gender === 'mujer' ? 'mujer' : 'hombre',
        publicationStatus: fullEx.publication_status,
        isActive: fullEx.is_active,
        primaryMuscleGroupId: fullEx.primary_muscle_id || (fullEx as any).primary_muscle?.id || 0,
        secondaryMuscleGroupIds: fullEx.secondary_muscles ? fullEx.secondary_muscles.map((m) => m.id) : [],
        equipmentIds: fullEx.equipment ? fullEx.equipment.map((eq) => eq.id) : [],
      });
      setIsFormOpen(true);
    } catch (err: any) {
      showToast('error', err.message || 'Error al cargar detalle del ejercicio.');
    }
  };

  const handleViewDetail = async (ex: Exercise) => {
    try {
      const res = await apiRequest<Exercise>(`/exercises/${ex.id}`);
      setDetailExercise(res.data);
    } catch (err: any) {
      showToast('error', err.message || 'Error al obtener detalle.');
    }
  };

  const handleSave = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!formData.primaryMuscleGroupId) {
      showToast('error', 'Debes seleccionar un grupo muscular primario.');
      return;
    }

    setActionLoading(true);
    try {
      const hasCover = formData.demoImageUrl.trim().length > 0;
      const effectiveVideoUrl = formData.demoVideoUrl.trim();
      let targetExerciseId: number | null = editingExercise?.id ?? null;

      if (editingExercise) {
        await apiRequest(`/exercises/${editingExercise.id}`, {
          method: 'PUT',
          body: formData,
        });
      } else {
        const created = await apiRequest('/exercises', {
          method: 'POST',
          body: formData,
        });
        targetExerciseId = created?.data?.id ?? null;
      }

      let autoCoverGenerated = false;
      let autoCoverAttempted = false;
      if (!hasCover && effectiveVideoUrl && targetExerciseId) {
        autoCoverAttempted = true;
        const capturedBase64 = await captureVideoThumbnailBase64(getMediaUrl(effectiveVideoUrl));
        if (capturedBase64) {
          try {
            await apiRequest(`/exercises/${targetExerciseId}/thumbnail`, {
              method: 'POST',
              body: { imageBase64: capturedBase64 },
            });
            autoCoverGenerated = true;
          } catch {
            // Si el backend no pudo guardar la captura, el fallback móvil/TV la regenerará luego
          }
        }
      }

      if (autoCoverGenerated) {
        showToast(
          'success',
          editingExercise
            ? 'Ejercicio actualizado y portada obtenida automáticamente del video.'
            : 'Ejercicio registrado con portada obtenida automáticamente del video.'
        );
      } else if (autoCoverAttempted) {
        showToast(
          'success',
          editingExercise
            ? 'Ejercicio actualizado. La portada se obtendrá del video al reproducirse.'
            : 'Ejercicio registrado. La portada se obtendrá del video al reproducirse.'
        );
      } else {
        showToast(
          'success',
          editingExercise ? 'Ejercicio actualizado correctamente.' : 'Ejercicio registrado en el catálogo.'
        );
      }

      setIsFormOpen(false);
      fetchExercises();
    } catch (err: any) {
      showToast('error', err.message || 'Error al guardar ejercicio.');
    } finally {
      setActionLoading(false);
    }
  };

  const handleToggleActive = async (ex: Exercise) => {
    try {
      await apiRequest(`/exercises/${ex.id}/toggle-active`, {
        method: 'PATCH',
        body: { isActive: !ex.is_active },
      });
      showToast('success', `Ejercicio ${!ex.is_active ? 'activado' : 'desactivado'}.`);
      fetchExercises();
    } catch (err: any) {
      showToast('error', err.message || 'Error al cambiar estado.');
    }
  };

  const handleDelete = async () => {
    if (!deleteExercise) return;
    setActionLoading(true);
    try {
      await apiRequest(`/exercises/${deleteExercise.id}`, { method: 'DELETE' });
      showToast('success', 'Ejercicio eliminado (soft-delete).');
      setDeleteExercise(null);
      fetchExercises();
    } catch (err: any) {
      showToast('error', err.message || 'Error al eliminar ejercicio.');
    } finally {
      setActionLoading(false);
    }
  };

  const toggleSecondaryMuscle = (id: number) => {
    setFormData((prev) => {
      const exists = prev.secondaryMuscleGroupIds.includes(id);
      return {
        ...prev,
        secondaryMuscleGroupIds: exists
          ? prev.secondaryMuscleGroupIds.filter((item) => item !== id)
          : [...prev.secondaryMuscleGroupIds, id],
      };
    });
  };

  const toggleEquipment = (id: number) => {
    setFormData((prev) => {
      const exists = prev.equipmentIds.includes(id);
      return {
        ...prev,
        equipmentIds: exists
          ? prev.equipmentIds.filter((item) => item !== id)
          : [...prev.equipmentIds, id],
      };
    });
  };

  const selectedMuscleObj = muscleGroups.find((m) => m.id === selectedMuscleGroupId);

  return (
    <div className="page-container">
      {/* Encabezado */}
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '20px', flexWrap: 'wrap', gap: '12px' }}>
        <div>
          <h2 style={{ fontSize: '1.5rem', fontWeight: 700, color: '#ffffff' }}>Catálogo de Ejercicios</h2>
          <p style={{ color: 'var(--text-secondary)', fontSize: '0.85rem' }}>
            Repositorio maestro de movimientos, instrucciones técnicas, seguridad y multimedia ({totalCount} registrados).
          </p>
        </div>
        <div style={{ display: 'flex', gap: '10px', flexWrap: 'wrap' }}>
          <button
            type="button"
            onClick={() => setShowBodyVisualizer(!showBodyVisualizer)}
            className="btn btn-secondary"
            title="Alternar vista del modelo anatómico interactivo"
          >
            <Activity size={16} color="var(--accent-cyan)" />
            <span>{showBodyVisualizer ? 'Ocultar Modelo Anatómico' : 'Ver Modelo Anatómico'}</span>
          </button>
          <button
            type="button"
            onClick={() => setIsSuggestOpen(true)}
            className="btn btn-secondary"
            style={{
              borderColor: 'rgba(0, 224, 255, 0.4)',
              color: '#00E0FF',
              display: 'inline-flex',
              alignItems: 'center',
              gap: '7px',
            }}
            title="Pedir a Gemini AI ejercicios nuevos por músculo sin repetir los existentes"
          >
            <Sparkles size={16} />
            <span>Sugerir con IA</span>
          </button>
          <button onClick={handleOpenCreate} className="btn btn-primary">
            <Plus size={18} />
            <span>Nuevo Ejercicio</span>
          </button>
        </div>
      </div>

      {/* Modelo Anatómico Interactivo para filtrado por grupo muscular */}
      {showBodyVisualizer && (
        <HumanBodyVisualizer
          muscles={muscleGroups}
          selectedMuscleId={selectedMuscleGroupId}
          hoveredMuscleId={hoveredMuscleGroupId}
          onSelectMuscle={(m) => {
            setSelectedMuscleGroupId(m ? m.id : null);
            setPage(1);
          }}
        />
      )}

      {/* Filtros */}
      <div className="filter-bar">
        <div className="search-input-wrapper">
          <Search size={18} className="search-icon" />
          <input
            type="text"
            className="form-input"
            placeholder="Buscar por nombre o descripción..."
            value={search}
            onChange={(e) => {
              setSearch(e.target.value);
              setPage(1);
            }}
          />
        </div>

        {selectedMuscleGroupId && selectedMuscleObj && (
          <div
            style={{
              display: 'flex',
              alignItems: 'center',
              gap: '8px',
              padding: '6px 14px',
              background: 'rgba(0, 242, 254, 0.12)',
              borderRadius: '8px',
              border: '1px solid var(--accent-cyan)',
              color: 'var(--accent-cyan)',
              fontSize: '0.82rem',
              fontWeight: 600,
            }}
          >
            <Filter size={14} />
            <span>Músculo: {selectedMuscleObj.name}</span>
            <button
              type="button"
              onClick={() => {
                setSelectedMuscleGroupId(null);
                setPage(1);
              }}
              style={{
                background: 'none',
                border: 'none',
                color: 'var(--accent-cyan)',
                cursor: 'pointer',
                display: 'flex',
                alignItems: 'center',
                padding: 0,
              }}
              title="Quitar filtro de músculo"
            >
              <X size={15} />
            </button>
          </div>
        )}

        <div style={{ display: 'flex', gap: '10px', flexWrap: 'wrap' }}>
          <select
            className="form-select"
            value={difficultyFilter}
            onChange={(e) => {
              setDifficultyFilter(e.target.value);
              setPage(1);
            }}
            style={{ width: '150px' }}
          >
            <option value="all">Toda Dificultad</option>
            <option value="beginner">Principiante</option>
            <option value="intermediate">Intermedio</option>
            <option value="advanced">Avanzado</option>
          </select>

          <select
            className="form-select"
            value={typeFilter}
            onChange={(e) => {
              setTypeFilter(e.target.value);
              setPage(1);
            }}
            style={{ width: '150px' }}
          >
            <option value="all">Todo Tipo</option>
            <option value="strength">Fuerza</option>
            <option value="cardio">Cardio</option>
            <option value="flexibility">Flexibilidad / Core</option>
            <option value="hiit">HIIT</option>
            <option value="plyometric">Pliometría</option>
          </select>

          <select
            className="form-select"
            value={statusFilter}
            onChange={(e) => {
              setStatusFilter(e.target.value);
              setPage(1);
            }}
            style={{ width: '150px' }}
          >
            <option value="all">Todo Estado</option>
            <option value="published">Publicado</option>
            <option value="draft">Borrador</option>
            <option value="archived">Archivado</option>
          </select>

          <button onClick={fetchExercises} className="btn btn-secondary btn-sm" title="Recargar">
            <RefreshCw size={16} className={loading ? 'spin-animation' : ''} />
          </button>
        </div>
      </div>

      {/* Tabla de Ejercicios */}
      <div className="table-container">
        <table className="custom-table">
          <thead>
            <tr>
              <th>Ejercicio</th>
              <th>Músculo Principal</th>
              <th>Dificultad</th>
              <th>Tipo</th>
              <th>Implementos</th>
              <th>Publicación</th>
              <th>Estado</th>
              <th style={{ textAlign: 'right' }}>Acciones</th>
            </tr>
          </thead>
          <tbody>
            {loading ? (
              <tr>
                <td colSpan={8} style={{ textAlign: 'center', padding: '40px', color: 'var(--text-muted)' }}>
                  <RefreshCw size={24} className="spin-animation" style={{ color: 'var(--accent-cyan)', marginBottom: '8px' }} />
                  <p>Cargando ejercicios desde la base de datos...</p>
                </td>
              </tr>
            ) : exercises.length === 0 ? (
              <tr>
                <td colSpan={8} style={{ textAlign: 'center', padding: '40px', color: 'var(--text-muted)' }}>
                  No se encontraron ejercicios coincidentes con los filtros aplicados.
                </td>
              </tr>
            ) : (
              exercises.map((ex) => (
                <tr
                  key={ex.id}
                  onMouseEnter={() => setHoveredMuscleGroupId((ex as any).primary_muscle_id || null)}
                  onMouseLeave={() => setHoveredMuscleGroupId(null)}
                >
                  <td>
                    <div style={{ display: 'flex', alignItems: 'center', gap: '12px' }}>
                      <div
                        style={{
                          width: ex.demo_video_url ? '36px' : '46px',
                          height: ex.demo_video_url ? '64px' : '46px',
                          borderRadius: '8px',
                          background: ex.demo_image_url && !ex.demo_video_url
                            ? `url(${getMediaUrl(ex.demo_image_url)}) center/cover`
                            : ex.demo_video_url
                              ? '#000000'
                              : 'rgba(0, 242, 254, 0.1)',
                          border: '1px solid var(--border-subtle)',
                          display: 'flex',
                          alignItems: 'center',
                          justifyContent: 'center',
                          flexShrink: 0,
                          position: 'relative',
                          overflow: 'hidden',
                        }}
                      >
                        {ex.demo_video_url ? (
                          <video
                            src={getMediaUrl(ex.demo_video_url)}
                            muted
                            loop
                            autoPlay
                            playsInline
                            style={{ width: '100%', height: '100%', objectFit: 'contain' }}
                          />
                        ) : !ex.demo_image_url ? (
                          <Activity size={18} color="var(--accent-cyan)" />
                        ) : null}
                        {ex.demo_video_url && (
                          <div
                            style={{
                              position: 'absolute',
                              bottom: '2px',
                              right: '2px',
                              background: 'rgba(0,0,0,0.7)',
                              borderRadius: '3px',
                              padding: '1px 3px',
                            }}
                          >
                            <Film size={10} color="#00f2fe" />
                          </div>
                        )}
                      </div>
                      <div>
                        <p style={{ fontWeight: 600, color: '#ffffff' }}>{ex.name}</p>
                        {ex.name_en && (
                          <p style={{ fontSize: '0.74rem', color: 'var(--accent-cyan)', opacity: 0.85, margin: '1px 0 2px' }}>
                            {ex.name_en}
                          </p>
                        )}
                        <span style={{ fontSize: '0.75rem', color: 'var(--text-muted)' }}>
                          {ex.routines_count || 0} rutina(s) activa(s)
                        </span>
                      </div>
                    </div>
                  </td>
                  <td>
                    <span className="badge badge-info">{ex.primary_muscle_name || 'Sin asignar'}</span>
                  </td>
                  <td>
                    <span
                      className={`badge ${ex.difficulty_level === 'beginner'
                        ? 'badge-success'
                        : ex.difficulty_level === 'intermediate'
                          ? 'badge-info'
                          : 'badge-warning'
                        }`}
                    >
                      {ex.difficulty_level === 'beginner'
                        ? 'Principiante'
                        : ex.difficulty_level === 'intermediate'
                          ? 'Intermedio'
                          : 'Avanzado'}
                    </span>
                  </td>
                  <td>
                    <span style={{ fontSize: '0.82rem', textTransform: 'capitalize', color: 'var(--text-secondary)' }}>
                      {ex.exercise_type === 'strength'
                        ? 'Fuerza'
                        : ex.exercise_type === 'cardio'
                          ? 'Cardio'
                          : ex.exercise_type === 'flexibility'
                            ? 'Flexibilidad / Core'
                            : ex.exercise_type === 'hiit'
                              ? 'HIIT'
                              : ex.exercise_type === 'plyometric'
                                ? 'Pliometría'
                                : ex.exercise_type}
                    </span>
                  </td>
                  <td>
                    <div style={{ display: 'flex', flexWrap: 'wrap', gap: '4px', maxWidth: '160px' }}>
                      {ex.equipment && ex.equipment.length > 0 ? (
                        ex.equipment.map((eq) => (
                          <span
                            key={eq.id}
                            style={{
                              fontSize: '0.7rem',
                              padding: '2px 6px',
                              borderRadius: '4px',
                              background: 'rgba(255, 255, 255, 0.05)',
                              color: 'var(--text-secondary)',
                            }}
                          >
                            {eq.name}
                          </span>
                        ))
                      ) : (
                        <span style={{ fontSize: '0.75rem', color: 'var(--text-muted)' }}>Ninguno</span>
                      )}
                    </div>
                  </td>
                  <td>
                    <span
                      className={`badge ${ex.publication_status === 'published'
                        ? 'badge-success'
                        : ex.publication_status === 'draft'
                          ? 'badge-warning'
                          : 'badge-danger'
                        }`}
                    >
                      {ex.publication_status === 'published'
                        ? 'Publicado'
                        : ex.publication_status === 'draft'
                          ? 'Borrador'
                          : 'Archivado'}
                    </span>
                  </td>
                  <td>
                    <span className={`badge ${ex.is_active ? 'badge-success' : 'badge-danger'}`}>
                      {ex.is_active ? 'Activo' : 'Inactivo'}
                    </span>
                  </td>
                  <td style={{ textAlign: 'right' }}>
                    <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '6px' }}>
                      <button
                        onClick={() => handleViewDetail(ex)}
                        className="btn btn-secondary btn-sm"
                        title="Ver instrucciones completas"
                      >
                        <Eye size={14} />
                      </button>
                      <button
                        onClick={() => handleOpenEdit(ex)}
                        className="btn btn-secondary btn-sm"
                        title="Editar ejercicio"
                      >
                        <Edit2 size={14} />
                      </button>
                      <button
                        onClick={() => handleToggleActive(ex)}
                        className="btn btn-secondary btn-sm"
                        title={ex.is_active ? 'Desactivar' : 'Activar'}
                        style={{ color: ex.is_active ? '#f59e0b' : '#10b981' }}
                      >
                        <Power size={14} />
                      </button>
                      <button
                        onClick={() => setDeleteExercise(ex)}
                        className="btn btn-danger btn-sm"
                        title="Eliminar ejercicio"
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
            Página {page} de {Math.max(1, totalPages)} ({totalCount} ejercicios)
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

      {/* Modal Formulario Completo Crear / Editar */}
      <Modal
        isOpen={isFormOpen}
        onClose={() => setIsFormOpen(false)}
        title={editingExercise ? `Modificar Ejercicio: ${editingExercise.name}` : 'Crear Nuevo Ejercicio Maestro'}
        size="large"
      >
        <form onSubmit={handleSave}>
          <div style={{ display: 'grid', gridTemplateColumns: '1.35fr 1.15fr 1fr', gap: '14px' }}>
            <div className="form-group">
              <label className="form-label">Nombre del Ejercicio *</label>
              <input
                type="text"
                className="form-input"
                required
                value={formData.name}
                onChange={(e) => setFormData({ ...formData, name: e.target.value })}
                placeholder="Ej. Press Militar con Barra"
              />
            </div>
            <div className="form-group">
              <label className="form-label">Nombre en Inglés</label>
              <input
                type="text"
                className="form-input"
                value={formData.nameEn}
                onChange={(e) => setFormData({ ...formData, nameEn: e.target.value })}
                placeholder="Ej. Barbell Overhead Press"
              />
            </div>
            <div className="form-group">
              <label className="form-label">Músculo Principal *</label>
              <select
                className="form-select"
                required
                value={formData.primaryMuscleGroupId}
                onChange={(e) => setFormData({ ...formData, primaryMuscleGroupId: parseInt(e.target.value, 10) })}
              >
                <option value="">Selecciona el músculo objetivo</option>
                {muscleGroups.map((m) => (
                  <option key={m.id} value={m.id}>
                    {m.name}
                  </option>
                ))}
              </select>
            </div>
          </div>

          {/* Barra de Autocompletado EXCLUSIVO con IA de Google Gemini */}
          <div
            style={{
              display: 'flex',
              flexDirection: 'column',
              gap: '10px',
              padding: '12px 14px',
              marginBottom: '16px',
              borderRadius: '10px',
              background: 'linear-gradient(135deg, rgba(37, 99, 235, 0.18) 0%, rgba(0, 224, 255, 0.08) 100%)',
              border: '1px solid rgba(0, 224, 255, 0.35)',
            }}
          >
            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: '14px', flexWrap: 'wrap' }}>
              <div style={{ display: 'flex', alignItems: 'center', gap: '10px', flex: 1, minWidth: '220px' }}>
                <Sparkles size={18} color="#00E0FF" style={{ flexShrink: 0 }} />
                <div style={{ fontSize: '0.8rem', lineHeight: 1.35 }}>
                  {autofillMeta ? (
                    <>
                      <div style={{ color: '#00E0FF', fontWeight: 700 }}>
                        Completado con {autofillMeta.source}
                      </div>
                      <div style={{ color: 'var(--text-secondary)', fontSize: '0.75rem' }}>
                        {autofillMeta.primaryMuscleName
                          ? `Músculo principal asignado: ${autofillMeta.primaryMuscleName}. Revisa y ajusta si lo deseas.`
                          : 'Puedes revisar y ajustar cualquier campo antes de guardar.'}
                      </div>
                    </>
                  ) : (
                    <>
                      <div style={{ color: '#ffffff', fontWeight: 700, display: 'flex', alignItems: 'center', gap: '8px', flexWrap: 'wrap' }}>
                        <span>Autocompletar con IA de Gemini</span>
                        {geminiConfig?.configured ? (
                          <span className="badge badge-success" style={{ fontSize: '0.68rem', padding: '1px 6px' }}>
                            Conectado • {geminiConfig.model}
                          </span>
                        ) : (
                          <span className="badge badge-warning" style={{ fontSize: '0.68rem', padding: '1px 6px', display: 'inline-flex', alignItems: 'center', gap: '4px' }}>
                            <AlertTriangle size={10} /> API Key requerida
                          </span>
                        )}
                      </div>
                      <div style={{ color: 'var(--text-secondary)', fontSize: '0.75rem' }}>
                        Solo escribe el nombre del ejercicio. Gemini completará músculo principal, secundarios, dificultad, tipo, implementos, descripción, pasos y seguridad.
                      </div>
                    </>
                  )}
                </div>
              </div>
              <div style={{ display: 'flex', alignItems: 'center', gap: '8px', flexWrap: 'wrap' }}>
                <button
                  type="button"
                  onClick={() => setShowGeminiConfig((v) => !v)}
                  className="btn btn-secondary btn-sm"
                  style={{ display: 'inline-flex', alignItems: 'center', gap: '5px', padding: '8px 10px' }}
                  title="Configurar API Key y modelo de Google Gemini"
                >
                  <KeyRound size={14} />
                  <span>{geminiConfig?.configured ? 'Key Gemini' : 'Configurar Key'}</span>
                </button>
                <button
                  type="button"
                  onClick={handleAutofillExercise}
                  disabled={autofilling || actionLoading || formData.name.trim().length < 2}
                  className="btn btn-primary btn-sm"
                  style={{
                    whiteSpace: 'nowrap',
                    display: 'inline-flex',
                    alignItems: 'center',
                    gap: '8px',
                    padding: '9px 14px',
                    opacity: formData.name.trim().length < 2 ? 0.55 : 1,
                  }}
                  title={
                    formData.name.trim().length < 2
                      ? 'Escribe primero el nombre del ejercicio'
                      : 'Completar automáticamente toda la información usando solo Gemini AI'
                  }
                >
                  {autofilling ? (
                    <>
                      <RefreshCw size={15} className="spin-animation" />
                      <span>Consultando Gemini...</span>
                    </>
                  ) : (
                    <>
                      <Sparkles size={15} />
                      <span>Autocompletar con Gemini</span>
                    </>
                  )}
                </button>
              </div>
            </div>

            {showGeminiConfig && (
              <div
                style={{
                  marginTop: '4px',
                  padding: '12px',
                  borderRadius: '8px',
                  background: 'rgba(0, 0, 0, 0.32)',
                  border: '1px solid rgba(255, 255, 255, 0.1)',
                  display: 'flex',
                  flexDirection: 'column',
                  gap: '8px',
                }}
              >
                <div style={{ fontSize: '0.78rem', color: 'var(--text-secondary)' }}>
                  Configura tu clave de Google AI Studio (Gemini). Se guarda en la base de datos del servidor y no se expone completa al navegador.
                  {geminiConfig?.configured && geminiConfig.maskedKey && (
                    <span style={{ color: '#10b981', marginLeft: '6px' }}>
                      Actual: {geminiConfig.maskedKey} ({geminiConfig.source === 'db' ? 'BD' : '.env'})
                    </span>
                  )}
                </div>
                <div style={{ display: 'grid', gridTemplateColumns: '2fr 1fr auto', gap: '8px', alignItems: 'center' }}>
                  <input
                    type="password"
                    className="form-input"
                    value={geminiApiKeyInput}
                    onChange={(e) => setGeminiApiKeyInput(e.target.value)}
                    placeholder={geminiConfig?.configured ? 'Dejar vacío para conservar la clave actual' : 'Pega aquí tu GEMINI_API_KEY (AIza...)'}
                    style={{ padding: '7px 10px', fontSize: '0.82rem' }}
                  />
                  <select
                    className="form-select"
                    value={geminiModelInput}
                    onChange={(e) => setGeminiModelInput(e.target.value)}
                    style={{ padding: '7px 10px', fontSize: '0.82rem' }}
                  >
                    <option value="gemini-3.5-flash-lite">gemini-3.5-flash-lite (Recomendado)</option>
                    <option value="gemini-3.5-flash">gemini-3.5-flash</option>
                    <option value="gemini-flash-lite-latest">gemini-flash-lite-latest</option>
                    <option value="gemini-flash-latest">gemini-flash-latest</option>
                  </select>
                  <button
                    type="button"
                    onClick={handleSaveGeminiConfig}
                    disabled={savingGeminiConfig}
                    className="btn btn-primary btn-sm"
                    style={{ whiteSpace: 'nowrap', padding: '8px 12px' }}
                  >
                    {savingGeminiConfig ? 'Guardando...' : 'Guardar'}
                  </button>
                </div>
              </div>
            )}
          </div>

          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr 1fr', gap: '16px' }}>
            <div className="form-group">
              <label className="form-label">Nivel de Dificultad</label>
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
              <label className="form-label">Tipo de Ejercicio</label>
              <select
                className="form-select"
                value={formData.exerciseType}
                onChange={(e) => setFormData({ ...formData, exerciseType: e.target.value as any })}
              >
                <option value="strength">Fuerza / Hipertrofia</option>
                <option value="cardio">Cardiovascular</option>
                <option value="flexibility">Flexibilidad / Core</option>
                <option value="hiit">HIIT Metabólico</option>
                <option value="plyometric">Pliometría / Potencia</option>
              </select>
            </div>
            <div className="form-group">
              <label className="form-label">Publicación</label>
              <select
                className="form-select"
                value={formData.publicationStatus}
                onChange={(e) => setFormData({ ...formData, publicationStatus: e.target.value as any })}
              >
                <option value="published">Publicado</option>
                <option value="draft">Borrador</option>
                <option value="archived">Archivado</option>
              </select>
            </div>
          </div>

          {/* Músculos Secundarios (Selección Múltiple) */}
          <div className="form-group">
            <label className="form-label">Músculos Secundarios / Sinérgicos</label>
            <div style={{ display: 'flex', flexWrap: 'wrap', gap: '8px', maxHeight: '110px', overflowY: 'auto', padding: '8px', background: 'rgba(0,0,0,0.2)', borderRadius: '8px' }}>
              {muscleGroups
                .filter((m) => m.id !== formData.primaryMuscleGroupId)
                .map((m) => {
                  const isSelected = formData.secondaryMuscleGroupIds.includes(m.id);
                  return (
                    <button
                      type="button"
                      key={m.id}
                      onClick={() => toggleSecondaryMuscle(m.id)}
                      className={`btn btn-sm ${isSelected ? 'btn-primary' : 'btn-secondary'}`}
                      style={{ fontSize: '0.78rem' }}
                    >
                      {m.name}
                    </button>
                  );
                })}
            </div>
          </div>

          {/* Implementos Requeridos */}
          <div className="form-group">
            <label className="form-label">Implementos y Equipos Necesarios</label>
            <div style={{ display: 'flex', flexWrap: 'wrap', gap: '8px', maxHeight: '110px', overflowY: 'auto', padding: '8px', background: 'rgba(0,0,0,0.2)', borderRadius: '8px' }}>
              {equipmentList.map((eq) => {
                const isSelected = formData.equipmentIds.includes(eq.id);
                return (
                  <button
                    type="button"
                    key={eq.id}
                    onClick={() => toggleEquipment(eq.id)}
                    className={`btn btn-sm ${isSelected ? 'btn-primary' : 'btn-secondary'}`}
                    style={{ fontSize: '0.78rem' }}
                  >
                    {eq.name}
                  </button>
                );
              })}
            </div>
          </div>

          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '20px' }}>
            <ImageUpload
              value={formData.demoImageUrl}
              onChange={(url) => setFormData({ ...formData, demoImageUrl: url })}
              label="Imagen Demostrativa"
              helperText="Si borras la portada y guardas teniendo un video asignado, se obtendrá automáticamente desde el video."
              disabled={actionLoading}
            />

            <div className="form-group">
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '6px' }}>
                <label className="form-label" style={{ margin: 0, display: 'flex', alignItems: 'center', gap: '6px' }}>
                  <Film size={15} color="var(--accent-cyan)" />
                  Video Demostrativo
                </label>
                <button
                  type="button"
                  onClick={() => setVideoInputMode(videoInputMode === 'upload' ? 'url' : 'upload')}
                  style={{ background: 'none', border: 'none', color: 'var(--accent-cyan)', fontSize: '0.75rem', cursor: 'pointer', textDecoration: 'underline' }}
                >
                  {videoInputMode === 'upload' ? 'Ingresar URL manual' : 'Subir archivo de video'}
                </button>
              </div>

              {formData.demoVideoUrl ? (
                <div style={{
                  padding: '12px',
                  borderRadius: '10px',
                  background: 'rgba(0, 242, 254, 0.04)',
                  border: '1px solid rgba(0, 242, 254, 0.2)',
                  display: 'flex',
                  flexDirection: 'column',
                  gap: '8px',
                }}>
                  <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
                    <span style={{ fontSize: '0.8rem', color: '#10b981', fontWeight: 600, display: 'flex', alignItems: 'center', gap: '4px' }}>
                      <CheckCircle2 size={14} /> Video configurado
                    </span>
                    <button
                      type="button"
                      onClick={handleRemoveVideo}
                      disabled={actionLoading}
                      className="btn btn-sm btn-danger"
                      style={{ padding: '4px 10px', fontSize: '0.75rem', display: 'flex', alignItems: 'center', gap: '4px' }}
                      title="Eliminar y liberar espacio en disco"
                    >
                      <Trash2 size={13} /> Eliminar video
                    </button>
                  </div>
                  <div style={{ display: 'flex', justifyContent: 'center', background: '#05080f', borderRadius: '10px', padding: '10px', border: '1px solid rgba(255,255,255,0.06)' }}>
                    <video
                      src={getMediaUrl(formData.demoVideoUrl)}
                      controls
                      loop
                      muted
                      playsInline
                      style={{
                        width: '158px',
                        aspectRatio: '9 / 16',
                        maxHeight: '280px',
                        borderRadius: '8px',
                        background: '#000',
                        objectFit: 'contain',
                      }}
                    />
                  </div>
                  <span style={{ fontSize: '0.72rem', color: 'var(--text-muted)', wordBreak: 'break-all' }}>
                    Almacenamiento: {formData.demoVideoUrl}
                  </span>
                </div>
              ) : videoInputMode === 'upload' ? (
                <label
                  style={{
                    display: 'flex',
                    flexDirection: 'column',
                    alignItems: 'center',
                    justifyContent: 'center',
                    padding: '20px 16px',
                    borderRadius: '10px',
                    border: '2px dashed var(--border-subtle)',
                    background: 'rgba(255, 255, 255, 0.02)',
                    cursor: uploadingVideo ? 'wait' : 'pointer',
                    transition: 'all 0.2s ease',
                    textAlign: 'center',
                  }}
                  onMouseEnter={(e) => (e.currentTarget.style.borderColor = 'var(--accent-cyan)')}
                  onMouseLeave={(e) => (e.currentTarget.style.borderColor = 'var(--border-subtle)')}
                >
                  <input
                    type="file"
                    accept="video/mp4,video/webm,video/quicktime,video/x-matroska,video/ogg"
                    style={{ display: 'none' }}
                    disabled={uploadingVideo}
                    onChange={handleVideoFileChange}
                  />
                  {uploadingVideo ? (
                    <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', gap: '8px' }}>
                      <RefreshCw size={24} className="spin" color="var(--accent-cyan)" />
                      <span style={{ fontSize: '0.85rem', color: 'var(--text-secondary)' }}>
                        Subiendo y almacenando video...
                      </span>
                    </div>
                  ) : (
                    <>
                      <UploadCloud size={28} color="var(--accent-cyan)" style={{ marginBottom: '6px' }} />
                      <span style={{ fontSize: '0.85rem', fontWeight: 600, color: '#ffffff' }}>
                        Subir video demostrativo
                      </span>
                      <span style={{ fontSize: '0.75rem', color: 'var(--text-muted)', marginTop: '4px' }}>
                        MP4, WebM o MOV (Hasta 100MB)
                      </span>
                    </>
                  )}
                </label>
              ) : (
                <div>
                  <input
                    type="text"
                    className="form-input"
                    value={formData.demoVideoUrl}
                    onChange={(e) => setFormData({ ...formData, demoVideoUrl: e.target.value })}
                    placeholder="https://... o /uploads/videos/..."
                  />
                </div>
              )}
            </div>
          </div>

          <div className="form-group">
            <label className="form-label">Descripción General del Ejercicio</label>
            <textarea
              className="form-textarea"
              style={{ minHeight: '62px' }}
              value={formData.description}
              onChange={(e) => setFormData({ ...formData, description: e.target.value })}
              placeholder="Breve descripción técnica y objetivo principal del ejercicio..."
            />
          </div>

          <div className="form-group">
            <label className="form-label">Instrucciones Paso a Paso de Ejecución</label>
            <textarea
              className="form-textarea"
              style={{ minHeight: '100px' }}
              value={formData.executionInstructions}
              onChange={(e) => setFormData({ ...formData, executionInstructions: e.target.value })}
              placeholder="1. Posición inicial...&#10;2. Fase excéntrica y control...&#10;3. Fase concéntrica y bloqueo..."
            />
          </div>

          <div className="form-group">
            <label className="form-label">Recomendaciones de Seguridad y Tips Posturales</label>
            <textarea
              className="form-textarea"
              value={formData.safetyRecommendations}
              onChange={(e) => setFormData({ ...formData, safetyRecommendations: e.target.value })}
              placeholder="Cuidado con hiperextender la zona lumbar; mantener codos en ángulo de 45°..."
            />
          </div>

          {/* Generador y Almacenamiento de Prompt para Google Flow (Video con Logo Kynectia) */}
          <div
            style={{
              padding: '14px',
              marginTop: '14px',
              marginBottom: '12px',
              borderRadius: '12px',
              background: 'linear-gradient(135deg, rgba(16, 185, 129, 0.12) 0%, rgba(0, 224, 255, 0.08) 100%)',
              border: '1px solid rgba(16, 185, 129, 0.35)',
              display: 'flex',
              flexDirection: 'column',
              gap: '12px',
            }}
          >
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '12px', flexWrap: 'wrap' }}>
              <div style={{ display: 'flex', alignItems: 'center', gap: '10px', flex: 1, minWidth: '220px' }}>
                <Wand2 size={18} color="#10b981" style={{ flexShrink: 0 }} />
                <div>
                  <div style={{ color: '#ffffff', fontWeight: 700, fontSize: '0.88rem' }}>
                    Prompt de Video para Google Flow (con Logo Kynectia)
                  </div>
                  <div style={{ color: 'var(--text-secondary)', fontSize: '0.75rem' }}>
                    Genera y guarda un prompt en español listo para pegar en Google Flow junto con el logo de la marca para que el atleta vista la camiseta oficial.
                  </div>
                </div>
              </div>

              <div style={{ display: 'flex', alignItems: 'center', gap: '8px', flexWrap: 'wrap' }}>
                <div
                  style={{
                    display: 'inline-flex',
                    background: 'rgba(0, 0, 0, 0.35)',
                    borderRadius: '8px',
                    padding: '3px',
                    border: '1px solid rgba(255, 255, 255, 0.12)',
                  }}
                >
                  <button
                    type="button"
                    onClick={() => setFormData((prev) => ({ ...prev, videoPromptGender: 'hombre' }))}
                    className={`btn btn-sm ${formData.videoPromptGender === 'hombre' ? 'btn-primary' : 'btn-secondary'}`}
                    style={{
                      padding: '5px 12px',
                      fontSize: '0.76rem',
                      border: 'none',
                      background: formData.videoPromptGender === 'hombre' ? '#00a8e8' : 'transparent',
                    }}
                  >
                    Hombre
                  </button>
                  <button
                    type="button"
                    onClick={() => setFormData((prev) => ({ ...prev, videoPromptGender: 'mujer' }))}
                    className={`btn btn-sm ${formData.videoPromptGender === 'mujer' ? 'btn-primary' : 'btn-secondary'}`}
                    style={{
                      padding: '5px 12px',
                      fontSize: '0.76rem',
                      border: 'none',
                      background: formData.videoPromptGender === 'mujer' ? '#ec4899' : 'transparent',
                    }}
                  >
                    Mujer
                  </button>
                </div>

                <button
                  type="button"
                  onClick={handleGenerateVideoPrompt}
                  disabled={generatingPrompt || actionLoading || formData.name.trim().length < 2}
                  className="btn btn-primary btn-sm"
                  style={{
                    display: 'inline-flex',
                    alignItems: 'center',
                    gap: '7px',
                    padding: '8px 14px',
                    background: 'linear-gradient(135deg, #10b981 0%, #059669 100%)',
                    border: 'none',
                    opacity: formData.name.trim().length < 2 ? 0.55 : 1,
                  }}
                >
                  {generatingPrompt ? (
                    <>
                      <RefreshCw size={14} className="spin-animation" />
                      <span>Generando...</span>
                    </>
                  ) : (
                    <>
                      <Wand2 size={14} />
                      <span>{editingExercise ? 'Generar y Guardar Prompt' : 'Generar Prompt'}</span>
                    </>
                  )}
                </button>
              </div>
            </div>

            {/* Vista previa del logo oficial para adjuntar en Google Flow + acciones */}
            <div
              style={{
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'space-between',
                gap: '12px',
                flexWrap: 'wrap',
                padding: '10px 12px',
                borderRadius: '8px',
                background: 'rgba(0, 0, 0, 0.28)',
                border: '1px solid rgba(255, 255, 255, 0.08)',
              }}
            >
              <div style={{ display: 'flex', alignItems: 'center', gap: '12px' }}>
                <div
                  style={{
                    background: '#05080f',
                    borderRadius: '8px',
                    padding: '6px 12px',
                    border: '1px solid rgba(0, 224, 255, 0.25)',
                    display: 'flex',
                    alignItems: 'center',
                  }}
                >
                  <img
                    src="/kynectia-logo-dark.png"
                    alt="Logo oficial Kynectia"
                    style={{ height: '24px', width: 'auto', display: 'block' }}
                  />
                </div>
                <span style={{ fontSize: '0.75rem', color: 'var(--text-secondary)' }}>
                  Adjunta este logo en Google Flow como referencia visual junto con el prompt.
                </span>
              </div>

              <div style={{ display: 'flex', alignItems: 'center', gap: '8px', flexWrap: 'wrap' }}>
                <a
                  href="/kynectia-logo-dark.png"
                  download="kynectia-logo-dark.png"
                  className="btn btn-secondary btn-sm"
                  style={{ display: 'inline-flex', alignItems: 'center', gap: '6px', textDecoration: 'none' }}
                >
                  <Download size={13} />
                  <span>Descargar Logo</span>
                </a>
                <button
                  type="button"
                  onClick={() => handleCopyPrompt(formData.videoPrompt)}
                  disabled={!formData.videoPrompt.trim()}
                  className="btn btn-secondary btn-sm"
                  style={{
                    display: 'inline-flex',
                    alignItems: 'center',
                    gap: '6px',
                    opacity: !formData.videoPrompt.trim() ? 0.5 : 1,
                    color: promptCopied ? '#10b981' : undefined,
                  }}
                >
                  {promptCopied ? <Check size={13} /> : <Copy size={13} />}
                  <span>{promptCopied ? 'Copiado' : 'Copiar Prompt'}</span>
                </button>
                <a
                  href="https://labs.google/fx/tools/flow"
                  target="_blank"
                  rel="noopener noreferrer"
                  className="btn btn-secondary btn-sm"
                  style={{ display: 'inline-flex', alignItems: 'center', gap: '6px', textDecoration: 'none', color: '#00E0FF' }}
                >
                  <ExternalLink size={13} />
                  <span>Abrir Google Flow</span>
                </a>
              </div>
            </div>

            <textarea
              className="form-textarea"
              style={{ minHeight: '115px', fontFamily: 'monospace', fontSize: '0.8rem', lineHeight: 1.45 }}
              value={formData.videoPrompt}
              onChange={(e) => setFormData({ ...formData, videoPrompt: e.target.value })}
              placeholder="Aquí aparecerá el prompt en español listo para pegar en Google Flow (Gemini incluirá las instrucciones de ejecución, el género elegido y la camiseta con el logo oficial de Kynectia)..."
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
              {actionLoading ? 'Guardando en BD...' : editingExercise ? 'Actualizar Ejercicio' : 'Registrar Ejercicio'}
            </button>
          </div>
        </form>
      </Modal>

      {/* Modal Ficha Detallada */}
      <Modal
        isOpen={detailExercise !== null}
        onClose={() => setDetailExercise(null)}
        title={`Ficha Técnica: ${detailExercise?.name}`}
        size="large"
      >
        {detailExercise && (
          <div>
            <div style={{ display: 'flex', gap: '20px', marginBottom: '20px', flexWrap: 'wrap' }}>
              {detailExercise.demo_video_url ? (
                <div
                  style={{
                    width: '216px',
                    aspectRatio: '9 / 16',
                    maxHeight: '384px',
                    borderRadius: '12px',
                    overflow: 'hidden',
                    border: '1px solid rgba(0, 242, 254, 0.25)',
                    background: '#000',
                    position: 'relative',
                    flexShrink: 0,
                  }}
                >
                  <video
                    src={getMediaUrl(detailExercise.demo_video_url)}
                    autoPlay
                    loop
                    muted
                    playsInline
                    controls
                    style={{ width: '100%', height: '100%', objectFit: 'contain' }}
                  />
                  <div style={{ position: 'absolute', top: '8px', left: '8px', background: 'rgba(0,0,0,0.72)', borderRadius: '4px', padding: '2px 6px', fontSize: '0.65rem', color: '#00f2fe', display: 'flex', alignItems: 'center', gap: '4px', pointerEvents: 'none' }}>
                    <Film size={10} /> 9:16 VERTICAL
                  </div>
                </div>
              ) : detailExercise.demo_image_url ? (
                <img
                  src={getMediaUrl(detailExercise.demo_image_url)}
                  alt={detailExercise.name}
                  style={{ width: '180px', aspectRatio: '9 / 16', maxHeight: '320px', objectFit: 'contain', background: '#000', borderRadius: '12px', border: '1px solid var(--border-subtle)', flexShrink: 0 }}
                />
              ) : null}
              <div style={{ flex: 1, minWidth: '240px' }}>
                {detailExercise.name_en && (
                  <p style={{ margin: '0 0 8px', fontSize: '0.88rem', color: 'var(--accent-cyan)', fontWeight: 500 }}>
                    Nombre en inglés: {detailExercise.name_en}
                  </p>
                )}
                <div style={{ display: 'flex', gap: '8px', marginBottom: '10px' }}>
                  <span className="badge badge-info">{detailExercise.primary_muscle_name || (detailExercise as any).primary_muscle?.name}</span>
                  <span className="badge badge-purple">
                    {detailExercise.difficulty_level === 'beginner'
                      ? 'Principiante'
                      : detailExercise.difficulty_level === 'intermediate'
                        ? 'Intermedio'
                        : 'Avanzado'}
                  </span>
                  <span className="badge badge-success">
                    {detailExercise.publication_status === 'published'
                      ? 'Publicado'
                      : detailExercise.publication_status === 'draft'
                        ? 'Borrador'
                        : 'Archivado'}
                  </span>
                </div>
                <p style={{ color: 'var(--text-secondary)', fontSize: '0.9rem', lineHeight: '1.5' }}>
                  {detailExercise.description || 'Sin descripción general.'}
                </p>
                {detailExercise.demo_video_url && (
                  <div style={{ marginTop: '12px', fontSize: '0.78rem', color: 'var(--text-muted)' }}>
                    <span>Archivo de video: {detailExercise.demo_video_url}</span>
                  </div>
                )}
              </div>
            </div>

            <div style={{ marginBottom: '18px' }}>
              <h4 style={{ fontSize: '0.95rem', fontWeight: 700, color: '#ffffff', marginBottom: '8px' }}>
                Instrucciones de Ejecución
              </h4>
              <div
                style={{
                  padding: '14px',
                  background: 'rgba(0,0,0,0.25)',
                  borderRadius: '8px',
                  border: '1px solid var(--border-subtle)',
                  whiteSpace: 'pre-line',
                  fontSize: '0.88rem',
                  color: 'var(--text-secondary)',
                }}
              >
                {detailExercise.execution_instructions || 'No se han cargado instrucciones paso a paso.'}
              </div>
            </div>

            {detailExercise.safety_recommendations && (
              <div style={{ marginBottom: '20px' }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: '6px', marginBottom: '8px' }}>
                  <ShieldCheck size={16} color="var(--accent-orange)" />
                  <h4 style={{ fontSize: '0.95rem', fontWeight: 700, color: '#ffffff' }}>
                    Recomendaciones de Seguridad
                  </h4>
                </div>
                <div
                  style={{
                    padding: '12px 14px',
                    background: 'rgba(245, 158, 11, 0.08)',
                    border: '1px solid rgba(245, 158, 11, 0.25)',
                    borderRadius: '8px',
                    fontSize: '0.85rem',
                    color: '#fde68a',
                  }}
                >
                  {detailExercise.safety_recommendations}
                </div>
              </div>
            )}

            {detailExercise.video_prompt && (
              <div style={{ marginBottom: '12px' }}>
                <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', marginBottom: '8px', gap: '10px', flexWrap: 'wrap' }}>
                  <div style={{ display: 'flex', alignItems: 'center', gap: '8px' }}>
                    <Wand2 size={16} color="#10b981" />
                    <h4 style={{ fontSize: '0.95rem', fontWeight: 700, color: '#ffffff', margin: 0 }}>
                      Prompt para Google Flow ({detailExercise.video_prompt_gender === 'mujer' ? 'Mujer' : 'Hombre'})
                    </h4>
                  </div>
                  <div style={{ display: 'flex', gap: '6px' }}>
                    <a
                      href="/kynectia-logo-dark.png"
                      download="kynectia-logo-dark.png"
                      className="btn btn-secondary btn-sm"
                      style={{ display: 'inline-flex', alignItems: 'center', gap: '5px', textDecoration: 'none' }}
                    >
                      <Download size={12} /> Logo
                    </a>
                    <button
                      type="button"
                      onClick={() => handleCopyPrompt(detailExercise.video_prompt || '')}
                      className="btn btn-secondary btn-sm"
                      style={{ display: 'inline-flex', alignItems: 'center', gap: '5px' }}
                    >
                      <Copy size={12} /> Copiar Prompt
                    </button>
                  </div>
                </div>
                <div
                  style={{
                    padding: '12px 14px',
                    background: 'rgba(16, 185, 129, 0.08)',
                    border: '1px solid rgba(16, 185, 129, 0.25)',
                    borderRadius: '8px',
                    fontSize: '0.8rem',
                    fontFamily: 'monospace',
                    color: 'var(--text-secondary)',
                    whiteSpace: 'pre-wrap',
                  }}
                >
                  {detailExercise.video_prompt}
                </div>
              </div>
            )}
          </div>
        )}
      </Modal>

      {/* Confirmación Eliminar */}
      <ConfirmDialog
        isOpen={deleteExercise !== null}
        title="Eliminar Ejercicio del Catálogo"
        message={`¿Estás seguro de eliminar el ejercicio "${deleteExercise?.name}"? Si el ejercicio forma parte de una o más rutinas activas, la base de datos protegerá la integridad referencial y no permitirá la eliminación física.`}
        confirmLabel="Eliminar (Soft-delete)"
        loading={actionLoading}
        onConfirm={handleDelete}
        onCancel={() => setDeleteExercise(null)}
      />

      {/* Modal Sugerir Ejercicios por Músculo con IA (Gemini) */}
      <SuggestExercisesModal
        isOpen={isSuggestOpen}
        onClose={() => setIsSuggestOpen(false)}
        muscleGroups={muscleGroups}
        defaultMuscleId={selectedMuscleGroupId}
        onAdded={() => {
          fetchExercises();
          fetchAuxiliaryData();
        }}
      />
    </div>
  );
};
