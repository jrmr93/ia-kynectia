import React, { useEffect, useState } from 'react';
import {
  Sparkles,
  RefreshCw,
  CheckCircle2,
  Plus,
  CheckSquare,
  Square,
  AlertCircle,
  ChevronDown,
  ChevronUp,
} from 'lucide-react';
import { apiRequest } from '../api/client';
import { useToast } from '../context/ToastContext';
import { Modal } from './Modal';
import { ExerciseThumbnail } from './ExerciseThumbnail';

export type CatalogAiKind = 'muscles' | 'equipment' | 'workouts';

interface CatalogAiSuggestModalProps {
  isOpen: boolean;
  onClose: () => void;
  kind: CatalogAiKind;
  existingItems: { id: number; name: string; extra?: string }[];
  muscleGroups?: { id: number; name: string }[];
  onAdded: () => void;
}

const META: Record<
  CatalogAiKind,
  {
    title: string;
    singular: string;
    plural: string;
    suggestPath: string;
    bulkPath: string;
    counts: number[];
    defaultCount: number;
    placeholder: string;
  }
> = {
  muscles: {
    title: 'Sugerir Grupos Musculares con IA (Gemini)',
    singular: 'grupo muscular',
    plural: 'grupos musculares',
    suggestPath: '/muscles/suggest',
    bulkPath: '/muscles/bulk-create',
    counts: [4, 6, 8, 10],
    defaultCount: 6,
    placeholder: 'Ej: tren inferior específico, antebrazos, estabilizadores de core...',
  },
  equipment: {
    title: 'Sugerir Implementos con IA (Gemini)',
    singular: 'implemento',
    plural: 'implementos',
    suggestPath: '/equipment/suggest',
    bulkPath: '/equipment/bulk-create',
    counts: [4, 6, 8, 10],
    defaultCount: 6,
    placeholder: 'Ej: peso libre, calistenia, máquinas de pierna, accesorios de polea...',
  },
  workouts: {
    title: 'Sugerir Rutinas con IA (Gemini)',
    singular: 'rutina',
    plural: 'rutinas',
    suggestPath: '/workouts/suggest',
    bulkPath: '/workouts/bulk-create',
    counts: [1, 2, 3, 4, 6],
    defaultCount: 1,
    placeholder: 'Ej: hipertrofia push/pull, fuerza principiante, full body rápido...',
  },
};

const EQUIP_CATEGORY_LABELS: Record<string, string> = {
  free_weights: 'Pesas Libres',
  machines: 'Máquinas Guiadas',
  bodyweight: 'Autocarga / Calistenia',
  accessories: 'Accesorios',
  resistance: 'Resistencia Elástica',
};

const GOAL_LABELS: Record<string, string> = {
  hypertrophy: 'Hipertrofia',
  strength: 'Fuerza',
  fat_loss: 'Quema de Grasa',
  endurance: 'Resistencia',
  mobility: 'Movilidad',
};

const DIFF_LABELS: Record<string, string> = {
  beginner: 'Principiante',
  intermediate: 'Intermedio',
  advanced: 'Avanzado',
};

export const CatalogAiSuggestModal: React.FC<CatalogAiSuggestModalProps> = ({
  isOpen,
  onClose,
  kind,
  existingItems,
  muscleGroups = [],
  onAdded,
}) => {
  const { showToast } = useToast();
  const cfg = META[kind];

  const [count, setCount] = useState(cfg.defaultCount);
  const [categoryFilter, setCategoryFilter] = useState('');
  const [difficultyFilter, setDifficultyFilter] = useState('');
  const [focusNotes, setFocusNotes] = useState('');
  const [selectedMuscleIds, setSelectedMuscleIds] = useState<number[]>([]);
  const [existingExercisesCount, setExistingExercisesCount] = useState<number>(3);
  const [newExercisesCount, setNewExercisesCount] = useState<number>(2);

  const [generating, setGenerating] = useState(false);
  const [suggestions, setSuggestions] = useState<any[]>([]);
  const [skippedDuplicates, setSkippedDuplicates] = useState<string[]>([]);
  const [lastModel, setLastModel] = useState<string | null>(null);
  const [selectedNames, setSelectedNames] = useState<Set<string>>(new Set());
  const [expandedNames, setExpandedNames] = useState<Set<string>>(new Set());
  const [adding, setAdding] = useState(false);

  useEffect(() => {
    if (!isOpen) return;
    setCount(cfg.defaultCount);
    setSuggestions([]);
    setSkippedDuplicates([]);
    setSelectedNames(new Set());
    setExpandedNames(new Set());
    setLastModel(null);
  }, [isOpen, cfg.defaultCount]);

  const toggleMuscle = (id: number) => {
    setSelectedMuscleIds((prev) =>
      prev.includes(id) ? prev.filter((item) => item !== id) : [...prev, id]
    );
  };

  const handleGenerate = async () => {
    if (kind === 'workouts') {
      if (muscleGroups.length > 0 && selectedMuscleIds.length === 0) {
        showToast('error', 'Selecciona al menos 1 grupo muscular para sugerir rutinas.');
        return;
      }
      if (existingExercisesCount + newExercisesCount <= 0) {
        showToast('error', 'Indica al menos 1 ejercicio (existente o nuevo) por rutina.');
        return;
      }
    }

    setGenerating(true);
    setSuggestions([]);
    setSkippedDuplicates([]);
    setSelectedNames(new Set());
    setExpandedNames(new Set());

    try {
      const body: Record<string, any> = {
        count,
        focusNotes: focusNotes.trim() || null,
      };
      if (kind === 'equipment' && categoryFilter) body.category = categoryFilter;
      if (kind === 'workouts') {
        if (difficultyFilter) body.difficultyLevel = difficultyFilter;
        if (selectedMuscleIds.length > 0) body.muscleGroupIds = selectedMuscleIds;
        body.existingExercisesCount = existingExercisesCount;
        body.newExercisesCount = newExercisesCount;
      }

      const res = await apiRequest<{
        suggestions: any[];
        skippedDuplicates: string[];
        model: string;
      }>(cfg.suggestPath, {
        method: 'POST',
        body,
      });

      const list = res.data?.suggestions || [];
      setSuggestions(list);
      setSkippedDuplicates(res.data?.skippedDuplicates || []);
      setLastModel(res.data?.model || null);
      setSelectedNames(new Set(list.map((i) => i.name)));

      if (list.length > 0) {
        showToast('success', `Gemini sugirió ${list.length} ${cfg.plural} nuevos.`);
      } else {
        showToast('info', 'No se encontraron sugerencias nuevas distintas. Cambia el enfoque.');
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
      showToast('error', `Selecciona al menos un ${cfg.singular} para añadir.`);
      return;
    }

    setAdding(true);
    try {
      const res = await apiRequest<{
        created: any[];
        createdExercises?: { id: number; name: string }[];
        createdEquipment?: { id: number; name: string }[];
        skipped: string[];
      }>(cfg.bulkPath, {
        method: 'POST',
        body: { items: toAdd },
      });
      const createdCount = res.data?.created?.length || 0;
      const newExCount = res.data?.createdExercises?.length || 0;
      const newEqCount = res.data?.createdEquipment?.length || 0;
      const skipped = res.data?.skipped || [];
      if (createdCount > 0) {
        const extras: string[] = [];
        if (newExCount > 0) extras.push(`${newExCount} ejercicio(s) nuevo(s) creado(s)`);
        if (newEqCount > 0) extras.push(`${newEqCount} implemento(s) nuevo(s) creado(s)`);
        if (skipped.length > 0) extras.push(`${skipped.length} omitido(s) por existir`);
        showToast(
          'success',
          `${createdCount} añadido(s) correctamente.${extras.length > 0 ? ` (${extras.join(', ')}).` : ''}`
        );
        const removed = new Set(toAdd.map((i) => i.name));
        setSuggestions((prev) => prev.filter((s) => !removed.has(s.name)));
        setSelectedNames(new Set());
        onAdded();
      } else {
        showToast('info', 'Los elementos seleccionados ya existían.');
      }
    } catch (err: any) {
      showToast('error', err.message || 'No se pudieron guardar los elementos seleccionados.');
    } finally {
      setAdding(false);
    }
  };

  return (
    <Modal
      isOpen={isOpen}
      onClose={onClose}
      title={cfg.title}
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
              : `${existingItems.length} ya registrado(s)`}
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
        {/* Controles */}
        <div
          style={{
            padding: '14px',
            borderRadius: '10px',
            background: 'linear-gradient(135deg, rgba(37, 99, 235, 0.16) 0%, rgba(0, 224, 255, 0.06) 100%)',
            border: '1px solid rgba(0, 224, 255, 0.3)',
            display: 'flex',
            flexDirection: 'column',
            gap: '10px',
          }}
        >
          <div style={{ display: 'flex', gap: '10px', flexWrap: 'wrap', alignItems: 'flex-end' }}>
            <div style={{ width: '130px' }}>
              <label className="form-label" style={{ fontSize: '0.75rem' }}>
                Cantidad
              </label>
              <select
                className="form-select"
                value={count}
                onChange={(e) => setCount(Number(e.target.value))}
                disabled={generating || adding}
              >
                {cfg.counts.map((c) => (
                  <option key={c} value={c}>
                    {c} {c === 1 ? cfg.singular : cfg.plural}
                  </option>
                ))}
              </select>
            </div>

            {kind === 'equipment' && (
              <div style={{ width: '185px' }}>
                <label className="form-label" style={{ fontSize: '0.75rem' }}>
                  Categoría
                </label>
                <select
                  className="form-select"
                  value={categoryFilter}
                  onChange={(e) => setCategoryFilter(e.target.value)}
                  disabled={generating || adding}
                >
                  <option value="">Variadas</option>
                  {Object.entries(EQUIP_CATEGORY_LABELS).map(([k, v]) => (
                    <option key={k} value={k}>
                      {v}
                    </option>
                  ))}
                </select>
              </div>
            )}

            {kind === 'workouts' && (
              <>
                <div style={{ width: '160px' }}>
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

                <div style={{ width: '145px' }}>
                  <label className="form-label" style={{ fontSize: '0.75rem' }}>
                    Existentes / rutina
                  </label>
                  <select
                    className="form-select"
                    value={existingExercisesCount}
                    onChange={(e) => setExistingExercisesCount(Number(e.target.value))}
                    disabled={generating || adding}
                  >
                    {[0, 1, 2, 3, 4, 5, 6, 7, 8].map((n) => (
                      <option key={n} value={n}>
                        {n} existente{n === 1 ? '' : 's'}
                      </option>
                    ))}
                  </select>
                </div>

                <div style={{ width: '145px' }}>
                  <label className="form-label" style={{ fontSize: '0.75rem' }}>
                    Nuevos / rutina
                  </label>
                  <select
                    className="form-select"
                    value={newExercisesCount}
                    onChange={(e) => setNewExercisesCount(Number(e.target.value))}
                    disabled={generating || adding}
                  >
                    {[0, 1, 2, 3, 4, 5, 6].map((n) => (
                      <option key={n} value={n}>
                        {n} nuevo{n === 1 ? '' : 's'}
                      </option>
                    ))}
                  </select>
                </div>
              </>
            )}

            <div style={{ flex: 1, minWidth: '200px' }}>
              <label className="form-label" style={{ fontSize: '0.75rem' }}>
                Enfoque (opcional)
              </label>
              <input
                type="text"
                className="form-input"
                value={focusNotes}
                onChange={(e) => setFocusNotes(e.target.value)}
                placeholder={cfg.placeholder}
                disabled={generating || adding}
              />
            </div>

            <button
              type="button"
              onClick={handleGenerate}
              disabled={generating || adding}
              className="btn btn-primary"
              style={{ display: 'inline-flex', alignItems: 'center', gap: '8px', height: '40px', whiteSpace: 'nowrap' }}
            >
              {generating ? (
                <>
                  <RefreshCw size={16} className="spin-animation" />
                  <span>Consultando...</span>
                </>
              ) : (
                <>
                  <Sparkles size={16} />
                  <span>Generar Sugerencias</span>
                </>
              )}
            </button>
          </div>

          {kind === 'workouts' && muscleGroups.length > 0 && (
            <div style={{ display: 'flex', flexDirection: 'column', gap: '6px', paddingTop: '6px', borderTop: '1px solid rgba(255,255,255,0.08)' }}>
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '8px', flexWrap: 'wrap' }}>
                <span style={{ fontSize: '0.76rem', color: '#cbd5e1', fontWeight: 600 }}>
                  Músculos objetivo ({selectedMuscleIds.length} seleccionado{selectedMuscleIds.length === 1 ? '' : 's'}) *
                  <span style={{ fontWeight: 400, color: 'var(--text-muted)', marginLeft: '8px' }}>
                    • Total por rutina: {existingExercisesCount} existente(s) + {newExercisesCount} nuevo(s) = {existingExercisesCount + newExercisesCount} ejercicios
                  </span>
                </span>
                <div style={{ display: 'flex', gap: '8px' }}>
                  <button
                    type="button"
                    onClick={() => setSelectedMuscleIds(muscleGroups.map((m) => m.id))}
                    disabled={generating || adding}
                    style={{ background: 'none', border: 'none', color: '#00E0FF', fontSize: '0.72rem', cursor: 'pointer', textDecoration: 'underline', padding: 0 }}
                  >
                    Todos
                  </button>
                  <button
                    type="button"
                    onClick={() => setSelectedMuscleIds([])}
                    disabled={generating || adding || selectedMuscleIds.length === 0}
                    style={{ background: 'none', border: 'none', color: 'var(--text-muted)', fontSize: '0.72rem', cursor: 'pointer', textDecoration: 'underline', padding: 0 }}
                  >
                    Limpiar
                  </button>
                </div>
              </div>
              <div style={{ display: 'flex', flexWrap: 'wrap', gap: '6px' }}>
                {muscleGroups.map((m) => {
                  const active = selectedMuscleIds.includes(m.id);
                  return (
                    <button
                      key={m.id}
                      type="button"
                      onClick={() => toggleMuscle(m.id)}
                      disabled={generating || adding}
                      style={{
                        padding: '4px 10px',
                        borderRadius: '999px',
                        fontSize: '0.75rem',
                        fontWeight: active ? 700 : 500,
                        cursor: 'pointer',
                        border: active ? '1px solid #00E0FF' : '1px solid rgba(255,255,255,0.16)',
                        background: active ? 'rgba(0, 224, 255, 0.2)' : 'rgba(255,255,255,0.04)',
                        color: active ? '#e0f2fe' : '#cbd5e1',
                        transition: 'all 0.12s ease',
                      }}
                    >
                      {active ? `✓ ${m.name}` : m.name}
                    </button>
                  );
                })}
              </div>
            </div>
          )}
        </div>

        {/* Lista de existentes */}
        <div
          style={{
            padding: '12px 14px',
            borderRadius: '10px',
            background: 'rgba(16, 185, 129, 0.06)',
            border: '1px solid rgba(16, 185, 129, 0.28)',
          }}
        >
          <div style={{ display: 'flex', alignItems: 'center', gap: '8px', color: '#10b981', fontWeight: 700, fontSize: '0.84rem', marginBottom: '8px' }}>
            <CheckCircle2 size={15} />
            <span>Ya registrados ({existingItems.length})</span>
          </div>
          {existingItems.length === 0 ? (
            <p style={{ margin: 0, fontSize: '0.8rem', color: 'var(--text-muted)' }}>Aún no hay elementos registrados.</p>
          ) : (
            <div style={{ display: 'flex', flexWrap: 'wrap', gap: '6px', maxHeight: '110px', overflowY: 'auto' }}>
              {existingItems.map((it) => (
                <span
                  key={it.id}
                  style={{
                    display: 'inline-flex',
                    alignItems: 'center',
                    gap: '5px',
                    padding: '4px 9px',
                    borderRadius: '999px',
                    background: 'rgba(0, 0, 0, 0.32)',
                    border: '1px solid rgba(16, 185, 129, 0.3)',
                    fontSize: '0.75rem',
                    color: '#e2e8f0',
                  }}
                >
                  <CheckCircle2 size={11} color="#10b981" />
                  <span>{it.name}</span>
                  {it.extra && <span style={{ color: 'var(--text-muted)', fontSize: '0.68rem' }}>• {it.extra}</span>}
                </span>
              ))}
            </div>
          )}
        </div>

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
            <AlertCircle size={14} />
            <span>Omitidos por ya existir: <strong>{skippedDuplicates.join(', ')}</strong></span>
          </div>
        )}

        {/* Sugerencias */}
        <div>
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '10px', flexWrap: 'wrap', gap: '8px' }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: '8px' }}>
              <Sparkles size={16} color="var(--accent-cyan)" />
              <span style={{ fontWeight: 700, fontSize: '0.88rem', color: '#ffffff' }}>
                Sugerencias nuevas ({suggestions.length})
              </span>
              {lastModel && <span className="badge badge-info" style={{ fontSize: '0.68rem' }}>{lastModel}</span>}
            </div>
            {suggestions.length > 0 && (
              <button type="button" onClick={toggleSelectAll} className="btn btn-secondary btn-sm" style={{ display: 'inline-flex', alignItems: 'center', gap: '5px', fontSize: '0.76rem' }}>
                {selectedNames.size === suggestions.length ? <><Square size={14} /> Deseleccionar todos</> : <><CheckSquare size={14} /> Seleccionar todos</>}
              </button>
            )}
          </div>

          {generating ? (
            <div style={{ padding: '32px', textAlign: 'center', borderRadius: '10px', border: '1px dashed var(--border-subtle)', color: 'var(--text-secondary)' }}>
              <RefreshCw size={24} className="spin-animation" style={{ color: 'var(--accent-cyan)', marginBottom: '8px' }} />
              <p style={{ margin: 0, fontSize: '0.86rem' }}>Generando propuestas nuevas con Gemini...</p>
            </div>
          ) : suggestions.length === 0 ? (
            <div style={{ padding: '24px', textAlign: 'center', borderRadius: '10px', border: '1px dashed var(--border-subtle)', color: 'var(--text-muted)', fontSize: '0.84rem' }}>
              Pulsa <strong>Generar Sugerencias</strong> para que Gemini proponga {cfg.plural} nuevos sin repetir los existentes.
            </div>
          ) : (
            <div style={{ display: 'flex', flexDirection: 'column', gap: '8px', maxHeight: '320px', overflowY: 'auto' }}>
              {suggestions.map((item) => {
                const isSelected = selectedNames.has(item.name);
                const isExpanded = expandedNames.has(item.name);
                return (
                  <div
                    key={item.name}
                    style={{
                      borderRadius: '10px',
                      border: `1px solid ${isSelected ? 'rgba(0, 242, 254, 0.45)' : 'var(--border-subtle)'}`,
                      background: isSelected ? 'rgba(0, 242, 254, 0.06)' : 'rgba(255, 255, 255, 0.02)',
                      padding: '10px 12px',
                    }}
                  >
                    <div style={{ display: 'flex', alignItems: 'flex-start', gap: '10px' }}>
                      <button
                        type="button"
                        onClick={() => toggleSelect(item.name)}
                        style={{ background: 'none', border: 'none', color: isSelected ? 'var(--accent-cyan)' : 'var(--text-muted)', cursor: 'pointer', padding: '2px 0 0', flexShrink: 0 }}
                      >
                        {isSelected ? <CheckSquare size={19} /> : <Square size={19} />}
                      </button>

                      <div style={{ flex: 1, minWidth: 0 }}>
                        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: '8px', flexWrap: 'wrap' }}>
                          <span onClick={() => toggleSelect(item.name)} style={{ fontWeight: 700, fontSize: '0.92rem', color: '#ffffff', cursor: 'pointer' }}>
                            {item.name}
                          </span>
                          <div style={{ display: 'flex', gap: '6px', flexWrap: 'wrap' }}>
                            {kind === 'equipment' && item.category && (
                              <span className="badge badge-info" style={{ fontSize: '0.68rem' }}>
                                {EQUIP_CATEGORY_LABELS[item.category] || item.category}
                              </span>
                            )}
                            {kind === 'workouts' && (
                              <>
                                <span className="badge badge-info" style={{ fontSize: '0.68rem' }}>
                                  {GOAL_LABELS[item.goal] || item.goal}
                                </span>
                                <span className="badge badge-warning" style={{ fontSize: '0.68rem' }}>
                                  {DIFF_LABELS[item.difficultyLevel] || item.difficultyLevel}
                                </span>
                                <span className="badge badge-success" style={{ fontSize: '0.68rem' }}>
                                  {item.estimatedDurationMinutes} min • {item.exercises?.length || 0} ej.
                                </span>
                                {item.newExercisesCount > 0 && (
                                  <span
                                    style={{
                                      padding: '2px 7px',
                                      borderRadius: '999px',
                                      background: 'rgba(0, 224, 255, 0.18)',
                                      border: '1px solid rgba(0, 224, 255, 0.45)',
                                      color: '#00E0FF',
                                      fontSize: '0.66rem',
                                      fontWeight: 700,
                                    }}
                                  >
                                    +{item.newExercisesCount} ej. nuevo(s)
                                  </span>
                                )}
                              </>
                            )}
                          </div>
                        </div>

                        {item.description && (
                          <p style={{ margin: '4px 0 0', fontSize: '0.8rem', color: 'var(--text-secondary)', lineHeight: 1.4 }}>
                            {item.description}
                          </p>
                        )}

                        {kind === 'workouts' && Array.isArray(item.exercises) && item.exercises.length > 0 && (
                          <div style={{ marginTop: '6px' }}>
                            <button
                              type="button"
                              onClick={() => toggleExpanded(item.name)}
                              style={{ background: 'none', border: 'none', color: 'var(--accent-cyan)', cursor: 'pointer', fontSize: '0.74rem', display: 'inline-flex', alignItems: 'center', gap: '4px', padding: 0 }}
                            >
                              {isExpanded ? <>Ocultar ejercicios <ChevronUp size={13} /></> : <>Ver {item.exercises.length} ejercicios <ChevronDown size={13} /></>}
                            </button>
                            {isExpanded && (
                              <div style={{ marginTop: '6px', padding: '8px 10px', borderRadius: '8px', background: 'rgba(0,0,0,0.3)', fontSize: '0.76rem', color: 'var(--text-secondary)', display: 'flex', flexDirection: 'column', gap: '4px' }}>
                                {item.exercises.map((ex: any, i: number) => (
                                  <div key={`${item.name}-${ex.exerciseName}-${i}`} style={{ display: 'flex', alignItems: 'center', gap: '8px', flexWrap: 'wrap' }}>
                                    <ExerciseThumbnail
                                      exerciseId={ex.exerciseId || null}
                                      name={ex.exerciseName}
                                      nameEn={ex.exerciseNameEn}
                                      imageUrl={ex.demoImageUrl}
                                      videoUrl={ex.demoVideoUrl}
                                      width={30}
                                      height={38}
                                      borderRadius={5}
                                    />
                                    <strong style={{ color: '#ffffff' }}>{i + 1}. {ex.exerciseName}</strong>
                                    {ex.isNew && (
                                      <span
                                        style={{
                                          padding: '1px 5px',
                                          borderRadius: '4px',
                                          background: 'rgba(0, 224, 255, 0.2)',
                                          color: '#00E0FF',
                                          fontSize: '0.62rem',
                                          fontWeight: 700,
                                        }}
                                      >
                                        NUEVO (se creará al añadir)
                                      </span>
                                    )}
                                    <span>— {ex.sets}×{ex.reps} • descanso {ex.restSeconds}s</span>
                                  </div>
                                ))}
                              </div>
                            )}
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
