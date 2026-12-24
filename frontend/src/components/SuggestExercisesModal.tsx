import React, { useCallback, useEffect, useState } from 'react';
import {
  Sparkles,
  RefreshCw,
  CheckCircle2,
  Plus,
  ChevronDown,
  ChevronUp,
  CheckSquare,
  Square,
  Dumbbell,
  AlertCircle,
} from 'lucide-react';
import { apiRequest } from '../api/client';
import type { MuscleGroup } from '../types';
import { useToast } from '../context/ToastContext';
import { Modal } from './Modal';
import { ExerciseThumbnail } from './ExerciseThumbnail';

interface ExistingMuscleExercise {
  id: number;
  name: string;
  name_en?: string | null;
  demo_image_url?: string | null;
  demo_video_url?: string | null;
  difficulty_level: string;
  exercise_type: string;
  equipment_names: string[];
  secondary_muscle_names: string[];
}

interface SuggestedExerciseItem {
  name: string;
  nameEn?: string;
  primaryMuscleGroupId: number;
  primaryMuscleName: string;
  secondaryMuscleGroupIds: number[];
  secondaryMuscleNames: string[];
  equipmentIds: number[];
  equipmentNames: string[];
  newEquipmentNames?: string[];
  difficultyLevel: 'beginner' | 'intermediate' | 'advanced';
  exerciseType: 'strength' | 'cardio' | 'flexibility' | 'hiit' | 'plyometric';
  description: string;
  executionInstructions: string;
  safetyRecommendations: string;
}

interface CreatedEquipmentInfo {
  id: number;
  name: string;
  category: string;
}

interface SuggestExercisesModalProps {
  isOpen: boolean;
  onClose: () => void;
  muscleGroups: MuscleGroup[];
  defaultMuscleId?: number | null;
  onAdded: () => void;
}

const difficultyLabels: Record<string, string> = {
  beginner: 'Principiante',
  intermediate: 'Intermedio',
  advanced: 'Avanzado',
};

const difficultyBadges: Record<string, string> = {
  beginner: 'badge-success',
  intermediate: 'badge-warning',
  advanced: 'badge-danger',
};

const typeLabels: Record<string, string> = {
  strength: 'Fuerza',
  cardio: 'Cardio',
  flexibility: 'Flexibilidad / Core',
  hiit: 'HIIT',
  plyometric: 'Pliometría',
};

export const SuggestExercisesModal: React.FC<SuggestExercisesModalProps> = ({
  isOpen,
  onClose,
  muscleGroups,
  defaultMuscleId,
  onAdded,
}) => {
  const { showToast } = useToast();

  const [muscleId, setMuscleId] = useState<number | ''>('');
  const [count, setCount] = useState<number>(8);
  const [difficultyFilter, setDifficultyFilter] = useState<string>('');
  const [focusNotes, setFocusNotes] = useState<string>('');

  const [loadingExisting, setLoadingExisting] = useState(false);
  const [existingExercises, setExistingExercises] = useState<ExistingMuscleExercise[]>([]);

  const [generating, setGenerating] = useState(false);
  const [suggestions, setSuggestions] = useState<SuggestedExerciseItem[]>([]);
  const [skippedDuplicates, setSkippedDuplicates] = useState<string[]>([]);
  const [createdEquipment, setCreatedEquipment] = useState<CreatedEquipmentInfo[]>([]);
  const [lastModel, setLastModel] = useState<string | null>(null);
  const [selectedNames, setSelectedNames] = useState<Set<string>>(new Set());
  const [expandedNames, setExpandedNames] = useState<Set<string>>(new Set());

  const [adding, setAdding] = useState(false);

  const loadExistingForMuscle = useCallback(async (targetMuscleId: number) => {
    setLoadingExisting(true);
    try {
      const res = await apiRequest<{
        primaryMuscleGroupId: number;
        primaryMuscleName: string;
        exercises: ExistingMuscleExercise[];
      }>(`/exercises/by-muscle-existing/${targetMuscleId}`);
      setExistingExercises(res.data?.exercises || []);
    } catch {
      setExistingExercises([]);
    } finally {
      setLoadingExisting(false);
    }
  }, []);

  useEffect(() => {
    if (!isOpen) return;
    const initialMuscle =
      defaultMuscleId || (muscleGroups.length > 0 ? muscleGroups[0].id : '');
    setMuscleId(initialMuscle);
    setSuggestions([]);
    setSkippedDuplicates([]);
    setCreatedEquipment([]);
    setSelectedNames(new Set());
    setExpandedNames(new Set());
    setLastModel(null);
    if (initialMuscle) {
      loadExistingForMuscle(initialMuscle as number);
    }
  }, [isOpen, defaultMuscleId, muscleGroups, loadExistingForMuscle]);

  const handleMuscleChange = (newId: number) => {
    setMuscleId(newId);
    setSuggestions([]);
    setSkippedDuplicates([]);
    setCreatedEquipment([]);
    setSelectedNames(new Set());
    setExpandedNames(new Set());
    setLastModel(null);
    loadExistingForMuscle(newId);
  };

  const handleGenerate = async () => {
    if (!muscleId) {
      showToast('error', 'Selecciona un grupo muscular primero.');
      return;
    }
    setGenerating(true);
    setSuggestions([]);
    setSkippedDuplicates([]);
    setCreatedEquipment([]);
    setSelectedNames(new Set());
    setExpandedNames(new Set());

    try {
      const res = await apiRequest<{
        primaryMuscleGroupId: number;
        primaryMuscleName: string;
        existingExercises: ExistingMuscleExercise[];
        suggestions: SuggestedExerciseItem[];
        skippedDuplicates: string[];
        createdEquipment?: CreatedEquipmentInfo[];
        model: string;
      }>('/exercises/suggest-by-muscle', {
        method: 'POST',
        body: {
          primaryMuscleGroupId: Number(muscleId),
          count,
          difficultyLevel: difficultyFilter || null,
          focusNotes: focusNotes.trim() || null,
        },
      });

      const list = res.data?.suggestions || [];
      const newEqList = res.data?.createdEquipment || [];
      setExistingExercises(res.data?.existingExercises || []);
      setSuggestions(list);
      setSkippedDuplicates(res.data?.skippedDuplicates || []);
      setCreatedEquipment(newEqList);
      setLastModel(res.data?.model || null);
      // Pre-seleccionar todos los sugeridos para agilizar el alta rápida
      setSelectedNames(new Set(list.map((i) => i.name)));

      if (list.length > 0) {
        const extra =
          newEqList.length > 0
            ? ` Implementos nuevos creados: ${newEqList.map((e) => e.name).join(', ')}.`
            : '';
        showToast(
          'success',
          `Gemini sugirió ${list.length} ejercicio(s) nuevos sin repetir.${extra}`
        );
      } else {
        showToast(
          'info',
          'Gemini no encontró ejercicios nuevos distintos. Prueba cambiar el enfoque o pedir más.'
        );
      }
    } catch (err: any) {
      showToast('error', err.message || 'No se pudieron generar sugerencias con Gemini.');
    } finally {
      setGenerating(false);
    }
  };

  const toggleSelect = (name: string) => {
    setSelectedNames((prev) => {
      const next = new Set(prev);
      if (next.has(name)) next.delete(name);
      else next.add(name);
      return next;
    });
  };

  const toggleSelectAll = () => {
    if (selectedNames.size === suggestions.length) {
      setSelectedNames(new Set());
    } else {
      setSelectedNames(new Set(suggestions.map((s) => s.name)));
    }
  };

  const toggleExpanded = (name: string) => {
    setExpandedNames((prev) => {
      const next = new Set(prev);
      if (next.has(name)) next.delete(name);
      else next.add(name);
      return next;
    });
  };

  const handleAddSelected = async () => {
    const toAdd = suggestions.filter((s) => selectedNames.has(s.name));
    if (toAdd.length === 0) {
      showToast('error', 'Selecciona al menos un ejercicio para añadir.');
      return;
    }

    setAdding(true);
    try {
      const res = await apiRequest<{
        created: any[];
        skipped: string[];
      }>('/exercises/bulk-create', {
        method: 'POST',
        body: {
          exercises: toAdd.map((item) => ({
            name: item.name,
            nameEn: item.nameEn || '',
            description: item.description,
            executionInstructions: item.executionInstructions,
            difficultyLevel: item.difficultyLevel,
            exerciseType: item.exerciseType,
            safetyRecommendations: item.safetyRecommendations,
            publicationStatus: 'published',
            isActive: true,
            primaryMuscleGroupId: item.primaryMuscleGroupId,
            secondaryMuscleGroupIds: item.secondaryMuscleGroupIds,
            equipmentIds: item.equipmentIds,
          })),
        },
      });

      const createdCount = res.data?.created?.length || 0;
      const skippedNames = res.data?.skipped || [];

      if (createdCount > 0) {
        showToast(
          'success',
          `${createdCount} ejercicio(s) añadido(s) al catálogo.${
            skippedNames.length > 0 ? ` (${skippedNames.length} omitidos por existir).` : ''
          }`
        );
        const removedSet = new Set(toAdd.map((i) => i.name));
        setSuggestions((prev) => prev.filter((s) => !removedSet.has(s.name)));
        setSelectedNames(new Set());
        if (muscleId) {
          await loadExistingForMuscle(muscleId as number);
        }
        onAdded();
      } else {
        showToast('info', 'Los ejercicios seleccionados ya estaban registrados.');
      }
    } catch (err: any) {
      showToast('error', err.message || 'No se pudieron añadir los ejercicios seleccionados.');
    } finally {
      setAdding(false);
    }
  };

  const selectedMuscleName =
    muscleGroups.find((m) => m.id === muscleId)?.name || 'Músculo';

  return (
    <Modal
      isOpen={isOpen}
      onClose={onClose}
      title="Sugerir Ejercicios por Músculo con IA (Gemini)"
      size="large"
      footer={
        <div
          style={{
            display: 'flex',
            justifyContent: 'space-between',
            alignItems: 'center',
            width: '100%',
            gap: '12px',
            flexWrap: 'wrap',
          }}
        >
          <span style={{ fontSize: '0.8rem', color: 'var(--text-secondary)' }}>
            {suggestions.length > 0
              ? `${selectedNames.size} de ${suggestions.length} seleccionado(s) para añadir`
              : `${existingExercises.length} ejercicio(s) ya registrados en ${selectedMuscleName}`}
          </span>
          <div style={{ display: 'flex', gap: '10px' }}>
            <button type="button" className="btn btn-secondary" onClick={onClose} disabled={adding}>
              Cerrar
            </button>
            <button
              type="button"
              className="btn btn-primary"
              onClick={handleAddSelected}
              disabled={adding || selectedNames.size === 0}
              style={{ display: 'inline-flex', alignItems: 'center', gap: '8px' }}
            >
              {adding ? (
                <>
                  <RefreshCw size={15} className="spin-animation" />
                  <span>Añadiendo...</span>
                </>
              ) : (
                <>
                  <Plus size={16} />
                  <span>Añadir Seleccionados ({selectedNames.size})</span>
                </>
              )}
            </button>
          </div>
        </div>
      }
    >
      <div style={{ display: 'flex', flexDirection: 'column', gap: '16px' }}>
        {/* Controles de solicitud */}
        <div
          style={{
            padding: '14px',
            borderRadius: '10px',
            background: 'linear-gradient(135deg, rgba(37, 99, 235, 0.16) 0%, rgba(0, 224, 255, 0.06) 100%)',
            border: '1px solid rgba(0, 224, 255, 0.3)',
            display: 'flex',
            flexDirection: 'column',
            gap: '12px',
          }}
        >
          <div style={{ display: 'grid', gridTemplateColumns: '2fr 1fr 1fr', gap: '10px' }}>
            <div>
              <label className="form-label" style={{ fontSize: '0.75rem' }}>
                Músculo Principal *
              </label>
              <select
                className="form-select"
                value={muscleId}
                onChange={(e) => handleMuscleChange(Number(e.target.value))}
                disabled={generating || adding}
              >
                {muscleGroups.map((m) => (
                  <option key={m.id} value={m.id}>
                    {m.name}
                  </option>
                ))}
              </select>
            </div>

            <div>
              <label className="form-label" style={{ fontSize: '0.75rem' }}>
                Cantidad a sugerir
              </label>
              <select
                className="form-select"
                value={count}
                onChange={(e) => setCount(Number(e.target.value))}
                disabled={generating || adding}
              >
                <option value={5}>5 ejercicios</option>
                <option value={8}>8 ejercicios</option>
                <option value={10}>10 ejercicios</option>
                <option value={12}>12 ejercicios</option>
              </select>
            </div>

            <div>
              <label className="form-label" style={{ fontSize: '0.75rem' }}>
                Dificultad
              </label>
              <select
                className="form-select"
                value={difficultyFilter}
                onChange={(e) => setDifficultyFilter(e.target.value)}
                disabled={generating || adding}
              >
                <option value="">Variada</option>
                <option value="beginner">Principiante</option>
                <option value="intermediate">Intermedio</option>
                <option value="advanced">Avanzado</option>
              </select>
            </div>
          </div>

          <div style={{ display: 'flex', gap: '10px', alignItems: 'flex-end', flexWrap: 'wrap' }}>
            <div style={{ flex: 1, minWidth: '220px' }}>
              <label className="form-label" style={{ fontSize: '0.75rem' }}>
                Enfoque o implementos (opcional)
              </label>
              <input
                type="text"
                className="form-input"
                value={focusNotes}
                onChange={(e) => setFocusNotes(e.target.value)}
                placeholder="Ej: solo mancuernas, en casa sin equipo, poleas, hipertrofia..."
                disabled={generating || adding}
              />
            </div>

            <button
              type="button"
              onClick={handleGenerate}
              disabled={generating || adding || !muscleId}
              className="btn btn-primary"
              style={{
                display: 'inline-flex',
                alignItems: 'center',
                gap: '8px',
                whiteSpace: 'nowrap',
                height: '40px',
              }}
            >
              {generating ? (
                <>
                  <RefreshCw size={16} className="spin-animation" />
                  <span>Consultando Gemini...</span>
                </>
              ) : (
                <>
                  <Sparkles size={16} />
                  <span>Generar Sugerencias</span>
                </>
              )}
            </button>
          </div>
        </div>

        {/* Lista 1: Ya registrados en el catálogo */}
        <div
          style={{
            padding: '12px 14px',
            borderRadius: '10px',
            background: 'rgba(16, 185, 129, 0.06)',
            border: '1px solid rgba(16, 185, 129, 0.28)',
          }}
        >
          <div
            style={{
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'space-between',
              marginBottom: '8px',
              gap: '8px',
            }}
          >
            <div
              style={{
                display: 'flex',
                alignItems: 'center',
                gap: '8px',
                color: '#10b981',
                fontWeight: 700,
                fontSize: '0.86rem',
              }}
            >
              <CheckCircle2 size={16} />
              <span>
                Ya registrados en {selectedMuscleName} ({existingExercises.length})
              </span>
            </div>
            {loadingExisting && (
              <RefreshCw size={14} className="spin-animation" color="#10b981" />
            )}
          </div>

          {existingExercises.length === 0 ? (
            <p style={{ margin: 0, fontSize: '0.8rem', color: 'var(--text-muted)' }}>
              Aún no hay ejercicios registrados con este músculo principal.
            </p>
          ) : (
            <div
              style={{
                display: 'flex',
                flexWrap: 'wrap',
                gap: '8px',
                maxHeight: '130px',
                overflowY: 'auto',
                paddingRight: '4px',
              }}
            >
              {existingExercises.map((ex) => (
                <div
                  key={ex.id}
                  style={{
                    display: 'inline-flex',
                    alignItems: 'center',
                    gap: '6px',
                    padding: '5px 10px',
                    borderRadius: '999px',
                    background: 'rgba(0, 0, 0, 0.32)',
                    border: '1px solid rgba(16, 185, 129, 0.3)',
                    fontSize: '0.77rem',
                    color: '#e2e8f0',
                  }}
                  title={
                    ex.equipment_names?.length > 0
                      ? `Implementos: ${ex.equipment_names.join(', ')}`
                      : 'Peso corporal'
                  }
                >
                  <ExerciseThumbnail
                    exerciseId={ex.id}
                    name={ex.name}
                    nameEn={ex.name_en}
                    imageUrl={ex.demo_image_url}
                    videoUrl={ex.demo_video_url}
                    width={24}
                    height={30}
                    borderRadius={5}
                  />
                  <CheckCircle2 size={12} color="#10b981" />
                  <span style={{ fontWeight: 600 }}>{ex.name}</span>
                  <span style={{ fontSize: '0.68rem', color: 'var(--text-muted)' }}>
                    • {difficultyLabels[ex.difficulty_level] || ex.difficulty_level}
                  </span>
                </div>
              ))}
            </div>
          )}
        </div>

        {/* Aviso si se crearon automáticamente implementos nuevos en la BD */}
        {createdEquipment.length > 0 && (
          <div
            style={{
              display: 'flex',
              alignItems: 'center',
              gap: '8px',
              padding: '9px 12px',
              borderRadius: '8px',
              background: 'rgba(0, 224, 255, 0.1)',
              border: '1px solid rgba(0, 224, 255, 0.35)',
              fontSize: '0.78rem',
              color: '#a5f3fc',
            }}
          >
            <Dumbbell size={15} color="#00E0FF" style={{ flexShrink: 0 }} />
            <span>
              Se crearon automáticamente {createdEquipment.length} implemento(s) nuevo(s) en la base de datos:{' '}
              <strong style={{ color: '#ffffff' }}>
                {createdEquipment.map((e) => e.name).join(', ')}
              </strong>
              .
            </span>
          </div>
        )}

        {/* Aviso si se descartaron duplicados devueltos por Gemini */}
        {skippedDuplicates.length > 0 && (
          <div
            style={{
              display: 'flex',
              alignItems: 'center',
              gap: '8px',
              padding: '8px 12px',
              borderRadius: '8px',
              background: 'rgba(245, 158, 11, 0.1)',
              border: '1px solid rgba(245, 158, 11, 0.3)',
              fontSize: '0.77rem',
              color: '#fcd34d',
            }}
          >
            <AlertCircle size={14} style={{ flexShrink: 0 }} />
            <span>
              Se omitieron {skippedDuplicates.length} sugerencia(s) por ya existir:{' '}
              <strong>{skippedDuplicates.join(', ')}</strong>.
            </span>
          </div>
        )}

        {/* Lista 2: Nuevos ejercicios sugeridos por IA para seleccionar */}
        <div>
          <div
            style={{
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'space-between',
              marginBottom: '10px',
              gap: '10px',
              flexWrap: 'wrap',
            }}
          >
            <div style={{ display: 'flex', alignItems: 'center', gap: '8px' }}>
              <Sparkles size={16} color="var(--accent-cyan)" />
              <span style={{ fontWeight: 700, fontSize: '0.88rem', color: '#ffffff' }}>
                Nuevos ejercicios sugeridos ({suggestions.length})
              </span>
              {lastModel && (
                <span className="badge badge-info" style={{ fontSize: '0.68rem' }}>
                  {lastModel}
                </span>
              )}
            </div>

            {suggestions.length > 0 && (
              <button
                type="button"
                onClick={toggleSelectAll}
                className="btn btn-secondary btn-sm"
                style={{ display: 'inline-flex', alignItems: 'center', gap: '6px', fontSize: '0.76rem' }}
              >
                {selectedNames.size === suggestions.length ? (
                  <>
                    <Square size={14} /> Deseleccionar todos
                  </>
                ) : (
                  <>
                    <CheckSquare size={14} /> Seleccionar todos
                  </>
                )}
              </button>
            )}
          </div>

          {generating ? (
            <div
              style={{
                padding: '36px 20px',
                textAlign: 'center',
                borderRadius: '10px',
                border: '1px dashed var(--border-subtle)',
                color: 'var(--text-secondary)',
              }}
            >
              <RefreshCw
                size={26}
                className="spin-animation"
                style={{ color: 'var(--accent-cyan)', marginBottom: '10px' }}
              />
              <p style={{ margin: 0, fontSize: '0.88rem' }}>
                Analizando los ejercicios existentes de <strong>{selectedMuscleName}</strong> y generando nuevas propuestas con Gemini...
              </p>
            </div>
          ) : suggestions.length === 0 ? (
            <div
              style={{
                padding: '28px 20px',
                textAlign: 'center',
                borderRadius: '10px',
                border: '1px dashed var(--border-subtle)',
                color: 'var(--text-muted)',
                fontSize: '0.84rem',
              }}
            >
              Haz clic en <strong>Generar Sugerencias</strong> para que Gemini proponga ejercicios nuevos para{' '}
              <strong style={{ color: '#ffffff' }}>{selectedMuscleName}</strong> sin repetir los ya registrados.
            </div>
          ) : (
            <div
              style={{
                display: 'flex',
                flexDirection: 'column',
                gap: '8px',
                maxHeight: '340px',
                overflowY: 'auto',
                paddingRight: '4px',
              }}
            >
              {suggestions.map((item) => {
                const isSelected = selectedNames.has(item.name);
                const isExpanded = expandedNames.has(item.name);
                return (
                  <div
                    key={item.name}
                    style={{
                      borderRadius: '10px',
                      border: `1px solid ${
                        isSelected ? 'rgba(0, 242, 254, 0.45)' : 'var(--border-subtle)'
                      }`,
                      background: isSelected
                        ? 'rgba(0, 242, 254, 0.06)'
                        : 'rgba(255, 255, 255, 0.02)',
                      padding: '10px 12px',
                      transition: 'all 0.15s ease',
                    }}
                  >
                    <div
                      style={{
                        display: 'flex',
                        alignItems: 'flex-start',
                        gap: '10px',
                      }}
                    >
                      <button
                        type="button"
                        onClick={() => toggleSelect(item.name)}
                        style={{
                          background: 'none',
                          border: 'none',
                          color: isSelected ? 'var(--accent-cyan)' : 'var(--text-muted)',
                          cursor: 'pointer',
                          padding: '2px 0 0',
                          flexShrink: 0,
                        }}
                        aria-label={`Seleccionar ${item.name}`}
                      >
                        {isSelected ? <CheckSquare size={19} /> : <Square size={19} />}
                      </button>

                      <div style={{ flex: 1, minWidth: 0 }}>
                        <div
                          style={{
                            display: 'flex',
                            alignItems: 'center',
                            justifyContent: 'space-between',
                            gap: '8px',
                            flexWrap: 'wrap',
                          }}
                        >
                          <div
                            onClick={() => toggleSelect(item.name)}
                            style={{
                              fontWeight: 700,
                              fontSize: '0.92rem',
                              color: '#ffffff',
                              cursor: 'pointer',
                            }}
                          >
                            {item.name}
                            {item.nameEn && (
                              <div
                                style={{
                                  fontWeight: 400,
                                  fontSize: '0.74rem',
                                  color: 'var(--text-muted)',
                                  marginTop: '1px',
                                }}
                              >
                                {item.nameEn}
                              </div>
                            )}
                          </div>

                          <div style={{ display: 'flex', gap: '6px', flexWrap: 'wrap', alignItems: 'center' }}>
                            <span className={`badge ${difficultyBadges[item.difficultyLevel] || 'badge-info'}`} style={{ fontSize: '0.68rem' }}>
                              {difficultyLabels[item.difficultyLevel] || item.difficultyLevel}
                            </span>
                            <span className="badge badge-info" style={{ fontSize: '0.68rem' }}>
                              {typeLabels[item.exerciseType] || item.exerciseType}
                            </span>
                            <span
                              style={{
                                display: 'inline-flex',
                                alignItems: 'center',
                                gap: '4px',
                                fontSize: '0.72rem',
                                color: 'var(--text-secondary)',
                                padding: '2px 8px',
                                borderRadius: '6px',
                                background: 'rgba(255,255,255,0.06)',
                              }}
                            >
                              <Dumbbell size={11} />
                              {item.equipmentNames.length > 0
                                ? item.equipmentNames.join(', ')
                                : 'Peso corporal'}
                              {item.newEquipmentNames && item.newEquipmentNames.length > 0 && (
                                <span
                                  style={{
                                    marginLeft: '4px',
                                    padding: '1px 5px',
                                    borderRadius: '4px',
                                    background: 'rgba(0, 224, 255, 0.2)',
                                    color: '#00E0FF',
                                    fontSize: '0.62rem',
                                    fontWeight: 700,
                                  }}
                                >
                                  NUEVO
                                </span>
                              )}
                            </span>
                          </div>
                        </div>

                        {item.description && (
                          <p
                            style={{
                              margin: '5px 0 0',
                              fontSize: '0.8rem',
                              color: 'var(--text-secondary)',
                              lineHeight: 1.4,
                            }}
                          >
                            {item.description}
                          </p>
                        )}

                        <div
                          style={{
                            display: 'flex',
                            alignItems: 'center',
                            justifyContent: 'space-between',
                            gap: '8px',
                            marginTop: '6px',
                            flexWrap: 'wrap',
                          }}
                        >
                          <div style={{ fontSize: '0.72rem', color: 'var(--text-muted)' }}>
                            {item.secondaryMuscleNames.length > 0
                              ? `Secundarios: ${item.secondaryMuscleNames.join(', ')}`
                              : 'Sin músculos secundarios adicionales'}
                          </div>
                          <button
                            type="button"
                            onClick={() => toggleExpanded(item.name)}
                            style={{
                              background: 'none',
                              border: 'none',
                              color: 'var(--accent-cyan)',
                              cursor: 'pointer',
                              fontSize: '0.74rem',
                              display: 'inline-flex',
                              alignItems: 'center',
                              gap: '3px',
                              padding: 0,
                            }}
                          >
                            {isExpanded ? (
                              <>
                                Ocultar detalle <ChevronUp size={13} />
                              </>
                            ) : (
                              <>
                                Ver pasos y seguridad <ChevronDown size={13} />
                              </>
                            )}
                          </button>
                        </div>

                        {isExpanded && (
                          <div
                            style={{
                              marginTop: '8px',
                              padding: '10px',
                              borderRadius: '8px',
                              background: 'rgba(0, 0, 0, 0.3)',
                              border: '1px solid rgba(255, 255, 255, 0.08)',
                              display: 'grid',
                              gridTemplateColumns: '1fr 1fr',
                              gap: '10px',
                              fontSize: '0.76rem',
                              color: 'var(--text-secondary)',
                              whiteSpace: 'pre-wrap',
                            }}
                          >
                            <div>
                              <strong style={{ color: '#ffffff', display: 'block', marginBottom: '4px' }}>
                                Instrucciones de Ejecución
                              </strong>
                              {item.executionInstructions || '—'}
                            </div>
                            <div>
                              <strong style={{ color: '#f59e0b', display: 'block', marginBottom: '4px' }}>
                                Seguridad y Postura
                              </strong>
                              {item.safetyRecommendations || '—'}
                            </div>
                          </div>
                        )}
                      </div>
                    </div>
                  </div>
                );
              })}
            </div>
          )}
        </div>
      </div>
    </Modal>
  );
};
