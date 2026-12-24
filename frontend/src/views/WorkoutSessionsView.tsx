import React, { useEffect, useState, useCallback } from 'react';
import { apiRequest, getMediaUrl } from '../api/client';
import type { WorkoutSession } from '../types';
import { useToast } from '../context/ToastContext';
import { Modal } from '../components/Modal';
import { ExerciseThumbnail } from '../components/ExerciseThumbnail';
import {
  History,
  Search,
  RefreshCw,
  Eye,
  Tv,
  Smartphone,
  CheckCircle,
  Clock,
  XCircle,
  Dumbbell,
  User,
  ChevronLeft,
  ChevronRight,
  TrendingUp,
  Trash2,
  AlertTriangle,
  Calendar,
  X,
  CheckSquare,
  Square,
} from 'lucide-react';

const MONTH_NAMES_ES = [
  'Enero', 'Febrero', 'Marzo', 'Abril', 'Mayo', 'Junio',
  'Julio', 'Agosto', 'Septiembre', 'Octubre', 'Noviembre', 'Diciembre',
];
const WEEKDAYS_ES = ['Lun', 'Mar', 'Mié', 'Jue', 'Vie', 'Sáb', 'Dom'];

function toLocalDateKey(iso?: string | null): string | null {
  if (!iso) return null;
  const d = new Date(iso);
  if (isNaN(d.getTime())) return null;
  const y = d.getFullYear();
  const m = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return `${y}-${m}-${day}`;
}

function formatDateKeyReadable(dateKey: string): string {
  const [y, m, d] = dateKey.split('-').map(Number);
  if (!y || !m || !d) return dateKey;
  return `${d} de ${MONTH_NAMES_ES[m - 1]} de ${y}`;
}

export const WorkoutSessionsView: React.FC = () => {
  const { showToast } = useToast();

  const [sessions, setSessions] = useState<WorkoutSession[]>([]);
  const [loading, setLoading] = useState(true);
  const [search, setSearch] = useState('');
  const [statusFilter, setStatusFilter] = useState('all');
  const [sourceFilter, setSourceFilter] = useState('all');
  const [page, setPage] = useState(1);
  const [totalPages, setTotalPages] = useState(1);
  const [totalCount, setTotalCount] = useState(0);

  // Estado del control gráfico de calendario
  const nowDate = new Date();
  const [calendarYear, setCalendarYear] = useState(nowDate.getFullYear());
  const [calendarMonth, setCalendarMonth] = useState(nowDate.getMonth()); // 0-11
  const [selectedDate, setSelectedDate] = useState<string | null>(null); // YYYY-MM-DD
  const [monthDayCounts, setMonthDayCounts] = useState<Record<string, number>>({});
  const [showCalendar, setShowCalendar] = useState(true);

  // Modal de Detalle y Modal de Eliminación (individual y masiva)
  const [detailSession, setDetailSession] = useState<WorkoutSession | null>(null);
  const [sessionToDelete, setSessionToDelete] = useState<WorkoutSession | null>(null);
  const [deleting, setDeleting] = useState(false);
  const [selectedIds, setSelectedIds] = useState<number[]>([]);
  const [selectAllFiltered, setSelectAllFiltered] = useState(false);
  const [bulkDeleteModalOpen, setBulkDeleteModalOpen] = useState(false);
  const [bulkDeleting, setBulkDeleting] = useState(false);

  const fetchMonthSummary = useCallback(async () => {
    try {
      const monthParam = `${calendarYear}-${String(calendarMonth + 1).padStart(2, '0')}`;
      const params: Record<string, any> = {
        page: 1,
        limit: 500,
        month: monthParam,
      };
      if (statusFilter !== 'all') params.status = statusFilter;
      if (search.trim()) params.search = search.trim();

      const response = await apiRequest<any>('/workouts/admin/sessions', { params });
      if (response?.success && response.data) {
        let items: WorkoutSession[] = Array.isArray(response.data)
          ? response.data
          : response.data.sessions || [];
        if (sourceFilter !== 'all') {
          items = items.filter((s) => s.source === sourceFilter);
        }
        const counts: Record<string, number> = {};
        for (const s of items) {
          const key = toLocalDateKey(s.started_at || s.ended_at || (s as any).created_at);
          if (key) counts[key] = (counts[key] || 0) + 1;
        }
        setMonthDayCounts(counts);
      }
    } catch {
      // Silencioso para no bloquear la vista principal
    }
  }, [calendarYear, calendarMonth, statusFilter, search, sourceFilter]);

  const fetchSessions = useCallback(async () => {
    try {
      setLoading(true);
      const params: Record<string, any> = {
        page,
        limit: 15,
      };
      if (search.trim()) params.search = search.trim();
      if (statusFilter !== 'all') params.status = statusFilter;
      if (sourceFilter !== 'all') params.source = sourceFilter;
      if (selectedDate) params.date = selectedDate;

      const response = await apiRequest<any>('/workouts/admin/sessions', { params });

      if (response?.success && response.data) {
        const items: WorkoutSession[] = Array.isArray(response.data)
          ? response.data
          : response.data.sessions || [];
        const pag = response.pagination || response.data.pagination;
        setSessions(items);
        setTotalPages(pag?.totalPages || 1);
        setTotalCount(pag?.total ?? items.length);
      }
    } catch (error: any) {
      showToast('error', error.message || 'Error al cargar historial de entrenamientos');
    } finally {
      setLoading(false);
    }
  }, [page, search, statusFilter, sourceFilter, selectedDate, showToast]);

  useEffect(() => {
    fetchSessions();
  }, [fetchSessions]);

  useEffect(() => {
    setSelectedIds([]);
    setSelectAllFiltered(false);
  }, [page, search, statusFilter, sourceFilter, selectedDate]);

  useEffect(() => {
    fetchMonthSummary();
  }, [fetchMonthSummary]);

  const handlePrevMonth = () => {
    if (calendarMonth === 0) {
      setCalendarYear((y) => y - 1);
      setCalendarMonth(11);
    } else {
      setCalendarMonth((m) => m - 1);
    }
  };

  const handleNextMonth = () => {
    if (calendarMonth === 11) {
      setCalendarYear((y) => y + 1);
      setCalendarMonth(0);
    } else {
      setCalendarMonth((m) => m + 1);
    }
  };

  const handleJumpToday = () => {
    const today = new Date();
    setCalendarYear(today.getFullYear());
    setCalendarMonth(today.getMonth());
    const key = toLocalDateKey(today.toISOString());
    setSelectedDate(key);
    setPage(1);
  };

  const todayKey = toLocalDateKey(new Date().toISOString());
  const firstDayOfMonth = new Date(calendarYear, calendarMonth, 1);
  // Convertir 0=Dom..6=Sáb a 0=Lun..6=Dom
  const startOffset = (firstDayOfMonth.getDay() + 6) % 7;
  const daysInMonth = new Date(calendarYear, calendarMonth + 1, 0).getDate();
  const calendarCells: (number | null)[] = [
    ...Array(startOffset).fill(null),
    ...Array.from({ length: daysInMonth }, (_, i) => i + 1),
  ];
  while (calendarCells.length % 7 !== 0) {
    calendarCells.push(null);
  }
  const activeDaysInMonth = Object.keys(monthDayCounts).length;

  const handleDeleteSession = async () => {
    if (!sessionToDelete) return;
    try {
      setDeleting(true);
      const res = await apiRequest<{ message?: string }>(`/workouts/sessions/${sessionToDelete.id}`, {
        method: 'DELETE',
      });
      if (res?.success) {
        showToast('success', 'Sesión de entrenamiento eliminada correctamente del historial');
        if (detailSession?.id === sessionToDelete.id) {
          setDetailSession(null);
        }
        setSelectedIds((prev) => prev.filter((id) => id !== sessionToDelete.id));
        setSessionToDelete(null);
        fetchSessions();
        fetchMonthSummary();
      } else {
        showToast('error', res?.message || 'No se pudo eliminar la sesión');
      }
    } catch (err: any) {
      showToast('error', err.message || 'Error al eliminar la sesión');
    } finally {
      setDeleting(false);
    }
  };

  const handleBulkDelete = async () => {
    try {
      setBulkDeleting(true);
      const body = selectAllFiltered
        ? {
            deleteAllFiltered: true,
            filters: {
              status: statusFilter !== 'all' ? statusFilter : undefined,
              source: sourceFilter !== 'all' ? sourceFilter : undefined,
              search: search.trim() || undefined,
              date: selectedDate || undefined,
            },
          }
        : { ids: selectedIds };

      const res = await apiRequest<{ deletedCount: number }>('/workouts/admin/sessions/bulk-delete', {
        method: 'POST',
        body,
      });
      if (res?.success) {
        const count = res.data?.deletedCount ?? 0;
        showToast(
          'success',
          res.message || (count === 1 ? 'Se eliminó 1 sesión.' : `Se eliminaron ${count} sesiones.`)
        );
        if (detailSession && (selectAllFiltered || selectedIds.includes(detailSession.id))) {
          setDetailSession(null);
        }
        setSelectedIds([]);
        setSelectAllFiltered(false);
        setBulkDeleteModalOpen(false);
        setPage(1);
        fetchSessions();
        fetchMonthSummary();
      } else {
        showToast('error', res?.message || 'No se pudieron eliminar las sesiones seleccionadas');
      }
    } catch (err: any) {
      showToast('error', err.message || 'Error al eliminar sesiones seleccionadas');
    } finally {
      setBulkDeleting(false);
    }
  };

  // Formato de duración: mm:ss o hh:mm:ss
  const formatDuration = (seconds: number) => {
    const hrs = Math.floor(seconds / 3600);
    const mins = Math.floor((seconds % 3600) / 60);
    const secs = seconds % 60;
    if (hrs > 0) {
      return `${hrs}h ${mins.toString().padStart(2, '0')}m`;
    }
    return `${mins.toString().padStart(2, '0')}:${secs.toString().padStart(2, '0')} min`;
  };

  // Ordenar por fecha/hora descendente (más reciente primero) y numerar 1..N por cada día
  const sortedSessions = [...sessions].sort((a, b) => {
    const ta = new Date(a.ended_at || a.started_at || (a as any).created_at || 0).getTime();
    const tb = new Date(b.ended_at || b.started_at || (b as any).created_at || 0).getTime();
    return tb - ta || b.id - a.id;
  });

  const dailyOrderById: Record<number, { num: number; total: number }> = {};
  const byDay: Record<string, WorkoutSession[]> = {};
  for (const s of sortedSessions) {
    const key = toLocalDateKey(s.started_at || s.ended_at || (s as any).created_at) || 'sin-fecha';
    if (!byDay[key]) byDay[key] = [];
    byDay[key].push(s);
  }
  Object.values(byDay).forEach((dayList) => {
    const chronological = [...dayList].sort((a, b) => {
      const ta = new Date(a.ended_at || a.started_at || (a as any).created_at || 0).getTime();
      const tb = new Date(b.ended_at || b.started_at || (b as any).created_at || 0).getTime();
      return ta - tb || a.id - b.id;
    });
    chronological.forEach((s, idx) => {
      dailyOrderById[s.id] = { num: idx + 1, total: chronological.length };
    });
  });

  // Métricas acumuladas calculadas de la página o totales
  const totalVolumeSum = sortedSessions.reduce((sum, s) => sum + (Number(s.total_volume_kg) || 0), 0);
  const completedCount = sortedSessions.filter((s) => s.status === 'completed').length;
  const uniqueAthletes = new Set(sortedSessions.map((s) => s.user_id)).size;

  const pageIds = sortedSessions.map((s) => s.id);
  const allPageSelected = pageIds.length > 0 && pageIds.every((id) => selectedIds.includes(id));
  const selectedEffectiveCount = selectAllFiltered ? totalCount : selectedIds.length;

  const toggleSelectPage = () => {
    if (allPageSelected || selectAllFiltered) {
      setSelectedIds([]);
      setSelectAllFiltered(false);
    } else {
      setSelectedIds(pageIds);
      setSelectAllFiltered(false);
    }
  };

  const toggleSelectRow = (id: number) => {
    setSelectAllFiltered(false);
    setSelectedIds((prev) =>
      prev.includes(id) ? prev.filter((item) => item !== id) : [...prev, id]
    );
  };

  return (
    <div className="view-container">
      {/* KPI Cards Superiores */}
      <div className="stats-grid" style={{ marginBottom: '24px' }}>
        <div className="stat-card">
          <div className="stat-header">
            <span className="stat-title">Sesiones Registradas</span>
            <div className="stat-icon-wrapper" style={{ background: 'rgba(0, 242, 254, 0.1)', color: 'var(--accent-cyan)' }}>
              <History size={20} />
            </div>
          </div>
          <div className="stat-value">{totalCount}</div>
          <span className="stat-desc">Total histórico en plataforma</span>
        </div>

        <div className="stat-card">
          <div className="stat-header">
            <span className="stat-title">Sesiones Completadas</span>
            <div className="stat-icon-wrapper" style={{ background: 'rgba(16, 185, 129, 0.1)', color: '#10B981' }}>
              <CheckCircle size={20} />
            </div>
          </div>
          <div className="stat-value">{completedCount}</div>
          <span className="stat-desc">En esta vista</span>
        </div>

        <div className="stat-card">
          <div className="stat-header">
            <span className="stat-title">Volumen Total Levantado</span>
            <div className="stat-icon-wrapper" style={{ background: 'rgba(255, 107, 0, 0.1)', color: 'var(--accent-orange)' }}>
              <Dumbbell size={20} />
            </div>
          </div>
          <div className="stat-value">{totalVolumeSum.toLocaleString('es-ES', { maximumFractionDigits: 1 })} kg</div>
          <span className="stat-desc">Sobrecarga progresiva acumulada</span>
        </div>

        <div className="stat-card">
          <div className="stat-header">
            <span className="stat-title">Atletas Únicos</span>
            <div className="stat-icon-wrapper" style={{ background: 'rgba(159, 232, 0, 0.1)', color: '#9FE800' }}>
              <User size={20} />
            </div>
          </div>
          <div className="stat-value">{uniqueAthletes}</div>
          <span className="stat-desc">Con registros de entrenamiento</span>
        </div>
      </div>

      {/* Barra de Filtros y Búsqueda */}
      <div className="card" style={{ marginBottom: '20px', padding: '16px 20px' }}>
        <div style={{ display: 'flex', gap: '14px', flexWrap: 'wrap', alignItems: 'center', justifyContent: 'space-between' }}>
          <div style={{ display: 'flex', gap: '12px', flexWrap: 'wrap', flex: 1 }}>
            {/* Input de Búsqueda */}
            <div style={{ position: 'relative', minWidth: '260px', flex: 1 }}>
              <Search
                size={16}
                style={{ position: 'absolute', left: '12px', top: '50%', transform: 'translateY(-50%)', color: 'var(--text-muted)' }}
              />
              <input
                type="text"
                className="input-field"
                placeholder="Buscar por atleta o rutina..."
                value={search}
                onChange={(e) => setSearch(e.target.value)}
                style={{ paddingLeft: '38px', height: '40px' }}
              />
            </div>

            {/* Filtro de Estado */}
            <select
              className="input-field"
              value={statusFilter}
              onChange={(e) => {
                setStatusFilter(e.target.value);
                setPage(1);
              }}
              style={{ width: '170px', height: '40px' }}
            >
              <option value="all">Todos los Estados</option>
              <option value="completed">Completados</option>
              <option value="in_progress">En Progreso</option>
              <option value="cancelled">Cancelados</option>
            </select>

            {/* Filtro de Dispositivo / Origen */}
            <select
              className="input-field"
              value={sourceFilter}
              onChange={(e) => {
                setSourceFilter(e.target.value);
                setPage(1);
              }}
              style={{ width: '160px', height: '40px' }}
            >
              <option value="all">Cualquier Dispositivo</option>
              <option value="mobile">App Móvil</option>
              <option value="tv">Android TV</option>
            </select>
          </div>

          <div style={{ display: 'flex', gap: '8px', alignItems: 'center' }}>
            <button
              className="btn btn-secondary"
              onClick={() => setShowCalendar((prev) => !prev)}
              style={{
                height: '40px',
                gap: '8px',
                borderColor: showCalendar ? 'var(--accent-cyan)' : undefined,
                color: showCalendar ? 'var(--accent-cyan)' : undefined,
              }}
            >
              <Calendar size={16} />
              {showCalendar ? 'Ocultar Calendario' : 'Calendario'}
            </button>

            <button
              className="btn btn-secondary"
              onClick={() => {
                fetchSessions();
                fetchMonthSummary();
              }}
              disabled={loading}
              style={{ height: '40px', gap: '8px' }}
            >
              <RefreshCw size={16} className={loading ? 'spin-animation' : ''} />
              Actualizar
            </button>

            {totalCount > 0 && (
              <button
                type="button"
                className="btn btn-secondary"
                onClick={() => {
                  if (selectAllFiltered) {
                    setSelectAllFiltered(false);
                    setSelectedIds([]);
                  } else {
                    setSelectAllFiltered(true);
                    setSelectedIds(pageIds);
                  }
                }}
                style={{
                  height: '40px',
                  gap: '8px',
                  borderColor: selectAllFiltered ? 'rgba(239, 68, 68, 0.55)' : undefined,
                  color: selectAllFiltered ? '#f87171' : undefined,
                }}
              >
                {selectAllFiltered ? <CheckSquare size={16} /> : <Square size={16} />}
                {selectAllFiltered ? `Todos (${totalCount})` : 'Seleccionar todos'}
              </button>
            )}
          </div>
        </div>
      </div>

      {/* Control Gráfico de Calendario para Buscar Entrenamientos por Fecha */}
      {showCalendar && (
        <div className="card" style={{ marginBottom: '20px', padding: '18px 20px' }}>
          <div
            style={{
              display: 'flex',
              justifyContent: 'space-between',
              alignItems: 'center',
              flexWrap: 'wrap',
              gap: '12px',
              marginBottom: '14px',
            }}
          >
            <div style={{ display: 'flex', alignItems: 'center', gap: '10px' }}>
              <button
                type="button"
                className="btn btn-secondary btn-sm"
                onClick={handlePrevMonth}
                title="Mes anterior"
                style={{ padding: '6px 10px' }}
              >
                <ChevronLeft size={16} />
              </button>
              <div style={{ minWidth: '175px', textAlign: 'center' }}>
                <span style={{ fontWeight: 800, fontSize: '1.05rem', color: 'var(--text-primary)' }}>
                  {MONTH_NAMES_ES[calendarMonth]} {calendarYear}
                </span>
                <div style={{ fontSize: '0.74rem', color: 'var(--text-muted)' }}>
                  {activeDaysInMonth} {activeDaysInMonth === 1 ? 'día con registros' : 'días con registros'}
                </div>
              </div>
              <button
                type="button"
                className="btn btn-secondary btn-sm"
                onClick={handleNextMonth}
                title="Mes siguiente"
                style={{ padding: '6px 10px' }}
              >
                <ChevronRight size={16} />
              </button>
            </div>

            <div style={{ display: 'flex', alignItems: 'center', gap: '8px', flexWrap: 'wrap' }}>
              {selectedDate && (
                <span
                  style={{
                    display: 'inline-flex',
                    alignItems: 'center',
                    gap: '6px',
                    padding: '6px 12px',
                    borderRadius: '999px',
                    background: 'rgba(0, 242, 254, 0.14)',
                    border: '1px solid rgba(0, 242, 254, 0.45)',
                    color: 'var(--accent-cyan)',
                    fontSize: '0.8rem',
                    fontWeight: 700,
                  }}
                >
                  <Calendar size={13} />
                  {formatDateKeyReadable(selectedDate)}
                  <button
                    type="button"
                    onClick={() => {
                      setSelectedDate(null);
                      setPage(1);
                    }}
                    title="Mostrar todas las fechas"
                    style={{
                      background: 'transparent',
                      border: 'none',
                      color: 'inherit',
                      cursor: 'pointer',
                      display: 'inline-flex',
                      padding: 0,
                    }}
                  >
                    <X size={14} />
                  </button>
                </span>
              )}

              <button
                type="button"
                className="btn btn-secondary btn-sm"
                onClick={handleJumpToday}
                style={{ fontSize: '0.8rem' }}
              >
                Hoy
              </button>

              {selectedDate && (
                <button
                  type="button"
                  className="btn btn-secondary btn-sm"
                  onClick={() => {
                    setSelectedDate(null);
                    setPage(1);
                  }}
                  style={{ fontSize: '0.8rem' }}
                >
                  Ver todas las fechas
                </button>
              )}
            </div>
          </div>

          {/* Encabezado de días de la semana */}
          <div
            style={{
              display: 'grid',
              gridTemplateColumns: 'repeat(7, 1fr)',
              gap: '6px',
              marginBottom: '6px',
            }}
          >
            {WEEKDAYS_ES.map((wd) => (
              <div
                key={wd}
                style={{
                  textAlign: 'center',
                  fontSize: '0.74rem',
                  fontWeight: 700,
                  color: 'var(--text-muted)',
                  textTransform: 'uppercase',
                  padding: '4px 0',
                }}
              >
                {wd}
              </div>
            ))}
          </div>

          {/* Cuadrícula de días */}
          <div
            style={{
              display: 'grid',
              gridTemplateColumns: 'repeat(7, 1fr)',
              gap: '6px',
            }}
          >
            {calendarCells.map((dayNum, idx) => {
              if (dayNum === null) {
                return <div key={`empty-${idx}`} style={{ height: '46px' }} />;
              }
              const key = `${calendarYear}-${String(calendarMonth + 1).padStart(2, '0')}-${String(dayNum).padStart(2, '0')}`;
              const count = monthDayCounts[key] || 0;
              const isSelected = selectedDate === key;
              const isToday = todayKey === key;

              return (
                <button
                  key={key}
                  type="button"
                  onClick={() => {
                    setSelectedDate((prev) => (prev === key ? null : key));
                    setPage(1);
                  }}
                  style={{
                    height: '46px',
                    borderRadius: '10px',
                    border: isSelected
                      ? '1.5px solid var(--accent-cyan)'
                      : isToday
                        ? '1.5px solid rgba(159, 232, 0, 0.7)'
                        : count > 0
                          ? '1px solid rgba(0, 242, 254, 0.35)'
                          : '1px solid var(--border-subtle)',
                    background: isSelected
                      ? 'rgba(0, 242, 254, 0.22)'
                      : count > 0
                        ? 'rgba(0, 242, 254, 0.08)'
                        : 'rgba(255, 255, 255, 0.02)',
                    color: isSelected ? '#ffffff' : 'var(--text-primary)',
                    cursor: 'pointer',
                    display: 'flex',
                    flexDirection: 'column',
                    alignItems: 'center',
                    justifyContent: 'center',
                    gap: '2px',
                    transition: 'all 0.15s ease',
                    position: 'relative',
                  }}
                  title={
                    count > 0
                      ? `${dayNum} ${MONTH_NAMES_ES[calendarMonth]}: ${count} entrenamiento(s)`
                      : `${dayNum} ${MONTH_NAMES_ES[calendarMonth]}: sin registros`
                  }
                >
                  <span style={{ fontWeight: isSelected || count > 0 ? 800 : 500, fontSize: '0.88rem' }}>
                    {dayNum}
                  </span>
                  {count > 0 ? (
                    <span
                      style={{
                        fontSize: '0.65rem',
                        fontWeight: 800,
                        padding: '0 6px',
                        borderRadius: '999px',
                        background: isSelected ? '#00f2fe' : '#9FE800',
                        color: '#081018',
                        lineHeight: '14px',
                      }}
                    >
                      {count}
                    </span>
                  ) : (
                    <span style={{ height: '14px' }} />
                  )}
                </button>
              );
            })}
          </div>
        </div>
      )}

      {/* Barra contextual de eliminación masiva */}
      {selectedEffectiveCount > 0 && (
        <div
          className="card"
          style={{
            marginBottom: '16px',
            padding: '12px 18px',
            background: 'rgba(239, 68, 68, 0.08)',
            border: '1px solid rgba(239, 68, 68, 0.38)',
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'space-between',
            flexWrap: 'wrap',
            gap: '12px',
          }}
        >
          <div style={{ display: 'flex', alignItems: 'center', gap: '12px', flexWrap: 'wrap' }}>
            <span style={{ fontWeight: 700, color: '#fca5a5', fontSize: '0.9rem' }}>
              {selectAllFiltered
                ? `Seleccionados TODOS los ${totalCount} entrenamientos que coinciden con el filtro actual`
                : `${selectedIds.length} ${selectedIds.length === 1 ? 'sesión seleccionada' : 'sesiones seleccionadas'}`}
            </span>
            {!selectAllFiltered && allPageSelected && totalCount > pageIds.length && (
              <button
                type="button"
                className="btn btn-secondary btn-sm"
                onClick={() => setSelectAllFiltered(true)}
                style={{ fontSize: '0.78rem', borderColor: 'rgba(239, 68, 68, 0.4)', color: '#fca5a5' }}
              >
                Seleccionar los {totalCount} registros totales
              </button>
            )}
          </div>
          <div style={{ display: 'flex', gap: '8px', alignItems: 'center' }}>
            <button
              type="button"
              className="btn btn-secondary btn-sm"
              onClick={() => {
                setSelectedIds([]);
                setSelectAllFiltered(false);
              }}
            >
              Limpiar selección
            </button>
            <button
              type="button"
              className="btn btn-danger btn-sm"
              onClick={() => setBulkDeleteModalOpen(true)}
              style={{
                display: 'inline-flex',
                alignItems: 'center',
                gap: '6px',
                background: '#EF4444',
                color: '#ffffff',
                border: 'none',
                fontWeight: 700,
              }}
            >
              <Trash2 size={14} />
              Eliminar ({selectedEffectiveCount})
            </button>
          </div>
        </div>
      )}

      {/* Tabla de Sesiones */}
      <div className="card" style={{ padding: 0, overflow: 'hidden' }}>
        <div className="table-responsive">
          <table className="data-table">
            <thead>
              <tr>
                <th style={{ width: '42px', textAlign: 'center' }}>
                  <input
                    type="checkbox"
                    checked={allPageSelected || (selectAllFiltered && pageIds.length > 0)}
                    onChange={toggleSelectPage}
                    disabled={pageIds.length === 0}
                    title="Seleccionar o deseleccionar esta página"
                    style={{ width: '16px', height: '16px', accentColor: '#EF4444', cursor: 'pointer' }}
                  />
                </th>
                <th style={{ width: '76px' }}>N° Día</th>
                <th>Fecha / Hora</th>
                <th>Atleta</th>
                <th>Rutina</th>
                <th>Duración</th>
                <th>Volumen Total</th>
                <th>Series</th>
                <th>Dispositivo</th>
                <th>Estado</th>
                <th style={{ textAlign: 'center', width: '90px' }}>Detalles</th>
              </tr>
            </thead>
            <tbody>
              {loading ? (
                <tr>
                  <td colSpan={11} style={{ textAlign: 'center', padding: '40px' }}>
                    <RefreshCw size={24} className="spin-animation" style={{ color: 'var(--accent-cyan)', margin: '0 auto 8px' }} />
                    <p style={{ color: 'var(--text-muted)' }}>Cargando sesiones de entrenamiento...</p>
                  </td>
                </tr>
              ) : sessions.length === 0 ? (
                <tr>
                  <td colSpan={11} style={{ textAlign: 'center', padding: '40px', color: 'var(--text-muted)' }}>
                    No se encontraron sesiones registradas con los filtros aplicados.
                  </td>
                </tr>
              ) : (
                sortedSessions.map((session) => {
                  const dayOrder = dailyOrderById[session.id];
                  const isRowSelected = selectAllFiltered || selectedIds.includes(session.id);
                  return (
                  <tr
                    key={session.id}
                    style={{
                      background: isRowSelected ? 'rgba(239, 68, 68, 0.08)' : undefined,
                    }}
                  >
                    <td style={{ textAlign: 'center' }}>
                      <input
                        type="checkbox"
                        checked={isRowSelected}
                        onChange={() => toggleSelectRow(session.id)}
                        style={{ width: '16px', height: '16px', accentColor: '#EF4444', cursor: 'pointer' }}
                      />
                    </td>
                    <td>
                      <span
                        style={{
                          display: 'inline-flex',
                          alignItems: 'center',
                          justifyContent: 'center',
                          padding: '3px 9px',
                          borderRadius: '8px',
                          background: 'rgba(0, 242, 254, 0.14)',
                          border: '1px solid rgba(0, 242, 254, 0.4)',
                          color: 'var(--accent-cyan)',
                          fontWeight: 800,
                          fontSize: '0.82rem',
                        }}
                        title={`Registro #${dayOrder?.num || 1} de ${dayOrder?.total || 1} en este día (ID #${session.id})`}
                      >
                        #{dayOrder?.num || 1}
                      </span>
                    </td>
                    <td>
                      <div style={{ display: 'flex', flexDirection: 'column' }}>
                        <span style={{ fontWeight: 600, color: 'var(--text-primary)' }}>
                          {session.started_at ? new Date(session.started_at).toLocaleDateString('es-ES', { day: '2-digit', month: 'short', year: 'numeric' }) : '-'}
                        </span>
                        <span style={{ fontSize: '0.75rem', color: 'var(--text-muted)' }}>
                          {session.started_at ? new Date(session.started_at).toLocaleTimeString('es-ES', { hour: '2-digit', minute: '2-digit' }) : ''}
                        </span>
                      </div>
                    </td>
                    <td>
                      <div style={{ display: 'flex', alignItems: 'center', gap: '10px' }}>
                        {session.avatar_url ? (
                          <img
                            src={session.avatar_url}
                            alt=""
                            style={{ width: '32px', height: '32px', borderRadius: '50%', objectFit: 'cover' }}
                          />
                        ) : (
                          <div
                            style={{
                              width: '32px',
                              height: '32px',
                              borderRadius: '50%',
                              background: 'var(--border-subtle)',
                              display: 'flex',
                              alignItems: 'center',
                              justifyContent: 'center',
                              color: 'var(--text-secondary)',
                              fontWeight: 700,
                              fontSize: '0.8rem',
                            }}
                          >
                            {((session as any).user_name?.[0] || session.first_name?.[0] || 'A').toUpperCase()}
                          </div>
                        )}
                        <div>
                          <div style={{ fontWeight: 600, color: 'var(--text-primary)', fontSize: '0.88rem' }}>
                            {(session as any).user_name ||
                              (session.first_name || session.last_name
                                ? `${session.first_name || ''} ${session.last_name || ''}`.trim()
                                : 'Atleta Kynectia')}
                          </div>
                          <div style={{ fontSize: '0.75rem', color: 'var(--text-muted)' }}>
                            {(session as any).user_email || session.email || `Usuario #${session.user_id}`}
                          </div>
                        </div>
                      </div>
                    </td>
                    <td>
                      <div style={{ display: 'flex', alignItems: 'center', gap: '10px' }}>
                        {session.cover_image_url ? (
                          <img
                            src={getMediaUrl(session.cover_image_url)}
                            alt=""
                            style={{ width: '40px', height: '40px', borderRadius: '8px', objectFit: 'cover' }}
                          />
                        ) : (
                          <div
                            style={{
                              width: '40px',
                              height: '40px',
                              borderRadius: '8px',
                              background: 'rgba(0, 242, 254, 0.08)',
                              display: 'flex',
                              alignItems: 'center',
                              justifyContent: 'center',
                              color: 'var(--accent-cyan)',
                            }}
                          >
                            <Dumbbell size={18} />
                          </div>
                        )}
                        <div>
                          <span style={{ fontWeight: 700, color: 'var(--accent-cyan)', display: 'block' }}>{session.routine_name}</span>
                          <span style={{ fontSize: '0.75rem', color: 'var(--text-muted)' }}>
                            {session.total_exercises_completed || session.exercises?.length || 1} ejercicios
                          </span>
                        </div>
                      </div>
                    </td>
                    <td>
                      <div style={{ display: 'flex', alignItems: 'center', gap: '6px' }}>
                        <Clock size={14} style={{ color: 'var(--text-muted)' }} />
                        <span style={{ fontWeight: 600 }}>{formatDuration(session.duration_seconds || 0)}</span>
                      </div>
                    </td>
                    <td>
                      <span
                        style={{
                          display: 'inline-flex',
                          alignItems: 'center',
                          padding: '3px 8px',
                          borderRadius: '6px',
                          background: 'rgba(255, 107, 0, 0.1)',
                          color: 'var(--accent-orange)',
                          fontWeight: 700,
                          fontSize: '0.82rem',
                        }}
                      >
                        {Number(session.total_volume_kg || 0).toLocaleString('es-ES', { maximumFractionDigits: 1 })} kg
                      </span>
                    </td>
                    <td>
                      <span style={{ fontWeight: 700, color: 'var(--text-secondary)' }}>{session.total_sets_completed || 0}</span>
                    </td>
                    <td>
                      {session.source === 'tv' ? (
                        <span
                          style={{
                            display: 'inline-flex',
                            alignItems: 'center',
                            gap: '5px',
                            padding: '4px 8px',
                            borderRadius: '6px',
                            background: 'rgba(0, 242, 254, 0.12)',
                            color: 'var(--accent-cyan)',
                            fontWeight: 600,
                            fontSize: '0.75rem',
                          }}
                        >
                          <Tv size={13} />
                          Android TV
                        </span>
                      ) : (
                        <span
                          style={{
                            display: 'inline-flex',
                            alignItems: 'center',
                            gap: '5px',
                            padding: '4px 8px',
                            borderRadius: '6px',
                            background: 'rgba(159, 232, 0, 0.12)',
                            color: '#9FE800',
                            fontWeight: 600,
                            fontSize: '0.75rem',
                          }}
                        >
                          <Smartphone size={13} />
                          App Móvil
                        </span>
                      )}
                    </td>
                    <td>
                      {session.status === 'completed' ? (
                        <span className="badge badge-success" style={{ gap: '4px' }}>
                          <CheckCircle size={12} />
                          Completado
                        </span>
                      ) : session.status === 'in_progress' ? (
                        <span className="badge badge-warning" style={{ gap: '4px' }}>
                          <Clock size={12} />
                          En Progreso
                        </span>
                      ) : (
                        <span className="badge badge-danger" style={{ gap: '4px' }}>
                          <XCircle size={12} />
                          Cancelado
                        </span>
                      )}
                    </td>
                    <td style={{ textAlign: 'center' }}>
                      <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'center', gap: '6px' }}>
                        <button
                          className="btn-icon"
                          title="Ver detalle de series e imágenes"
                          onClick={() => setDetailSession(session)}
                          style={{ color: 'var(--accent-cyan)' }}
                        >
                          <Eye size={18} />
                        </button>
                        <button
                          className="btn-icon"
                          title="Eliminar sesión del historial"
                          onClick={() => setSessionToDelete(session)}
                          style={{ color: '#EF4444' }}
                        >
                          <Trash2 size={18} />
                        </button>
                      </div>
                    </td>
                  </tr>
                  );
                })
              )}
            </tbody>
          </table>
        </div>

        {/* Paginación */}
        {totalPages > 1 && (
          <div
            style={{
              padding: '16px 20px',
              borderTop: '1px solid var(--border-subtle)',
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'space-between',
            }}
          >
            <span style={{ fontSize: '0.85rem', color: 'var(--text-muted)' }}>
              Mostrando página {page} de {totalPages} ({totalCount} registros en total)
            </span>
            <div style={{ display: 'flex', gap: '8px' }}>
              <button
                className="btn btn-secondary btn-sm"
                disabled={page <= 1}
                onClick={() => setPage((prev) => Math.max(1, prev - 1))}
              >
                <ChevronLeft size={16} />
                Anterior
              </button>
              <button
                className="btn btn-secondary btn-sm"
                disabled={page >= totalPages}
                onClick={() => setPage((prev) => Math.min(totalPages, prev + 1))}
              >
                Siguiente
                <ChevronRight size={16} />
              </button>
            </div>
          </div>
        )}
      </div>

      {/* Modal de Detalle de Sesión y Desglose de Series */}
      {detailSession && (
        <Modal
          title={`Detalle de Sesión #${detailSession.id}: ${detailSession.routine_name}`}
          isOpen={true}
          onClose={() => setDetailSession(null)}
          size="large"
        >
          <div style={{ display: 'flex', flexDirection: 'column', gap: '20px' }}>
            {/* Cabecera de la Rutina y Sesión */}
            <div
              style={{
                display: 'flex',
                gap: '16px',
                alignItems: 'center',
                padding: '16px',
                borderRadius: '10px',
                background: 'rgba(255, 255, 255, 0.02)',
                border: '1px solid var(--border-subtle)',
              }}
            >
              {detailSession.cover_image_url ? (
                <img
                  src={getMediaUrl(detailSession.cover_image_url)}
                  alt=""
                  style={{ width: '64px', height: '64px', borderRadius: '10px', objectFit: 'cover' }}
                />
              ) : (
                <div
                  style={{
                    width: '64px',
                    height: '64px',
                    borderRadius: '10px',
                    background: 'rgba(0, 242, 254, 0.08)',
                    display: 'flex',
                    alignItems: 'center',
                    justifyContent: 'center',
                    color: 'var(--accent-cyan)',
                  }}
                >
                  <Dumbbell size={28} />
                </div>
              )}
              <div style={{ flex: 1 }}>
                <h3 style={{ margin: '0 0 4px', fontSize: '1.2rem', color: 'var(--text-primary)' }}>
                  {detailSession.routine_name}
                </h3>
                <p style={{ margin: 0, fontSize: '0.85rem', color: 'var(--text-muted)' }}>
                  {detailSession.total_exercises_completed || detailSession.exercises?.length || 1} ejercicios • {detailSession.total_sets_completed} series completadas • {detailSession.source === 'tv' ? 'Android TV' : 'App Móvil'}
                </p>
              </div>
            </div>

            {/* Cabecera del Atleta y Sesión */}
            <div
              style={{
                display: 'grid',
                gridTemplateColumns: 'repeat(auto-fit, minmax(200px, 1fr))',
                gap: '14px',
                padding: '16px',
                borderRadius: '10px',
                background: 'rgba(255, 255, 255, 0.02)',
                border: '1px solid var(--border-subtle)',
              }}
            >
              <div>
                <span style={{ fontSize: '0.75rem', color: 'var(--text-muted)', textTransform: 'uppercase', fontWeight: 700 }}>
                  Atleta
                </span>
                <p style={{ fontWeight: 700, margin: '4px 0 0', color: 'var(--text-primary)' }}>
                  {detailSession.first_name || detailSession.last_name
                    ? `${detailSession.first_name || ''} ${detailSession.last_name || ''}`.trim()
                    : 'Atleta Kynectia'}
                </p>
                <p style={{ fontSize: '0.8rem', color: 'var(--text-muted)', margin: 0 }}>{detailSession.email}</p>
              </div>

              <div>
                <span style={{ fontSize: '0.75rem', color: 'var(--text-muted)', textTransform: 'uppercase', fontWeight: 700 }}>
                  Dispositivo / Fuente
                </span>
                <p style={{ fontWeight: 700, margin: '4px 0 0', color: 'var(--accent-cyan)' }}>
                  {detailSession.source === 'tv' ? 'Android TV' : 'App Móvil'}
                </p>
                <p style={{ fontSize: '0.8rem', color: 'var(--text-muted)', margin: 0 }}>
                  {detailSession.notes || 'Entrenamiento registrado'}
                </p>
              </div>

              <div>
                <span style={{ fontSize: '0.75rem', color: 'var(--text-muted)', textTransform: 'uppercase', fontWeight: 700 }}>
                  Duración y Volumen
                </span>
                <p style={{ fontWeight: 700, margin: '4px 0 0', color: 'var(--accent-orange)' }}>
                  {formatDuration(detailSession.duration_seconds || 0)} • {detailSession.total_volume_kg} kg
                </p>
                <p style={{ fontSize: '0.8rem', color: 'var(--text-muted)', margin: 0 }}>
                  {detailSession.total_sets_completed} series completadas
                </p>
              </div>

              <div>
                <span style={{ fontSize: '0.75rem', color: 'var(--text-muted)', textTransform: 'uppercase', fontWeight: 700 }}>
                  Fecha y Hora
                </span>
                <p style={{ fontWeight: 700, margin: '4px 0 0', color: 'var(--text-primary)' }}>
                  {detailSession.started_at ? new Date(detailSession.started_at).toLocaleString('es-ES') : '-'}
                </p>
                <span
                  className={
                    detailSession.status === 'completed'
                      ? 'badge badge-success'
                      : detailSession.status === 'in_progress'
                      ? 'badge badge-warning'
                      : 'badge badge-danger'
                  }
                  style={{ marginTop: '4px' }}
                >
                  {detailSession.status === 'completed'
                    ? 'Completado'
                    : detailSession.status === 'in_progress'
                    ? 'En Progreso'
                    : 'Cancelado'}
                </span>
              </div>
            </div>

            {/* Desglose de Series y Cargas para Sobrecarga Progresiva */}
            <div>
              <h4
                style={{
                  margin: '0 0 12px',
                  fontSize: '0.95rem',
                  fontWeight: 700,
                  color: 'var(--accent-cyan)',
                  display: 'flex',
                  alignItems: 'center',
                  gap: '8px',
                }}
              >
                <TrendingUp size={18} />
                Desglose de Series y Registro de Rendimiento (Sobrecarga Progresiva)
              </h4>

              {(!detailSession.sets || detailSession.sets.length === 0) ? (
                <div style={{ textAlign: 'center', padding: '24px', color: 'var(--text-muted)' }}>
                  No hay series individuales detalladas para esta sesión.
                </div>
              ) : (
                <div className="table-responsive" style={{ maxHeight: '320px', overflowY: 'auto' }}>
                  <table className="data-table">
                    <thead>
                      <tr>
                        <th>Serie #</th>
                        <th>Ejercicio</th>
                        <th>Peso (kg)</th>
                        <th>Reps</th>
                        <th>Volumen Serie</th>
                        <th>Descanso</th>
                        <th>Estado</th>
                      </tr>
                    </thead>
                    <tbody>
                      {detailSession.sets.map((set, idx) => {
                        const setVol = (Number(set.weight_kg) || 0) * (Number(set.reps) || 0);
                        return (
                          <tr key={set.id || idx}>
                            <td style={{ fontWeight: 700, color: 'var(--text-muted)' }}>#{set.set_number}</td>
                            <td style={{ fontWeight: 600, color: 'var(--text-primary)' }}>
                              <div style={{ display: 'flex', alignItems: 'center', gap: '10px' }}>
                                <ExerciseThumbnail
                                  exerciseId={set.exercise_id}
                                  name={set.exercise_name}
                                  imageUrl={set.exercise_image_url}
                                  width={34}
                                  height={42}
                                  borderRadius={6}
                                />
                                <span>{set.exercise_name}</span>
                              </div>
                            </td>
                            <td>
                              <span style={{ fontWeight: 700, color: 'var(--accent-orange)' }}>{set.weight_kg} kg</span>
                            </td>
                            <td>
                              <span style={{ fontWeight: 700 }}>{set.reps}</span>
                            </td>
                            <td style={{ color: 'var(--text-secondary)' }}>{setVol.toFixed(1)} kg</td>
                            <td style={{ color: 'var(--text-muted)' }}>{set.rest_seconds}s</td>
                            <td>
                              {set.is_completed ? (
                                <span style={{ color: '#10B981', display: 'flex', alignItems: 'center', gap: '4px', fontSize: '0.8rem', fontWeight: 600 }}>
                                  <CheckCircle size={14} />
                                  Completada
                                </span>
                              ) : (
                                <span style={{ color: 'var(--text-muted)', fontSize: '0.8rem' }}>No completada</span>
                              )}
                            </td>
                          </tr>
                        );
                      })}
                    </tbody>
                  </table>
                </div>
              )}
            </div>

            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', paddingTop: '10px' }}>
              <button
                className="btn btn-danger"
                onClick={() => setSessionToDelete(detailSession)}
                style={{
                  display: 'flex',
                  alignItems: 'center',
                  gap: '6px',
                  background: 'rgba(239, 68, 68, 0.1)',
                  color: '#EF4444',
                  border: '1px solid rgba(239, 68, 68, 0.3)',
                  padding: '8px 14px',
                  borderRadius: '6px',
                  cursor: 'pointer',
                  fontWeight: 600,
                }}
              >
                <Trash2 size={16} />
                Eliminar Sesión
              </button>
              <button className="btn btn-secondary" onClick={() => setDetailSession(null)}>
                Cerrar
              </button>
            </div>
          </div>
        </Modal>
      )}

      {/* Modal de Confirmación de Eliminación de Sesión */}
      {sessionToDelete && (
        <Modal
          title="Confirmar eliminación de sesión"
          isOpen={true}
          onClose={() => setSessionToDelete(null)}
          size="normal"
        >
          <div style={{ display: 'flex', flexDirection: 'column', gap: '16px', textAlign: 'center', padding: '10px 0' }}>
            <div style={{ color: '#EF4444', display: 'flex', justifyContent: 'center' }}>
              <AlertTriangle size={48} />
            </div>
            <div>
              <h4 style={{ margin: '0 0 8px', color: 'var(--text-primary)' }}>
                ¿Eliminar la sesión #{sessionToDelete.id}?
              </h4>
              <p style={{ margin: 0, color: 'var(--text-muted)', fontSize: '0.88rem' }}>
                Se eliminarán permanentemente todos los datos de series, repeticiones y pesos registrados para la rutina{' '}
                <strong style={{ color: 'var(--accent-cyan)' }}>{sessionToDelete.routine_name}</strong>. Esta acción no se puede deshacer.
              </p>
            </div>
            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '10px', marginTop: '12px' }}>
              <button
                className="btn btn-secondary"
                onClick={() => setSessionToDelete(null)}
                disabled={deleting}
              >
                Cancelar
              </button>
              <button
                className="btn btn-danger"
                onClick={handleDeleteSession}
                disabled={deleting}
                style={{ background: '#EF4444', color: '#fff', border: 'none', padding: '8px 16px', borderRadius: '6px', fontWeight: 600, cursor: 'pointer' }}
              >
                {deleting ? 'Eliminando...' : 'Eliminar sesión'}
              </button>
            </div>
          </div>
        </Modal>
      )}
      {/* Modal de Confirmación de Eliminación Masiva */}
      {bulkDeleteModalOpen && (
        <Modal
          title="Confirmar eliminación masiva"
          isOpen={true}
          onClose={() => !bulkDeleting && setBulkDeleteModalOpen(false)}
          size="normal"
        >
          <div style={{ display: 'flex', flexDirection: 'column', gap: '16px', textAlign: 'center', padding: '10px 0' }}>
            <div style={{ color: '#EF4444', display: 'flex', justifyContent: 'center' }}>
              <AlertTriangle size={48} />
            </div>
            <div>
              <h4 style={{ margin: '0 0 8px', color: 'var(--text-primary)' }}>
                ¿Eliminar {selectedEffectiveCount}{' '}
                {selectedEffectiveCount === 1 ? 'sesión de entrenamiento' : 'sesiones de entrenamiento'}?
              </h4>
              <p style={{ margin: 0, color: 'var(--text-muted)', fontSize: '0.88rem' }}>
                {selectAllFiltered ? (
                  <>
                    Se eliminarán <strong>TODOS</strong> los entrenamientos que coinciden con los filtros activos
                    {selectedDate ? ` (fecha ${formatDateKeyReadable(selectedDate)})` : ''}
                    {search.trim() ? ` (búsqueda "${search.trim()}")` : ''}
                    {statusFilter !== 'all' ? ` (estado ${statusFilter})` : ''}
                    {sourceFilter !== 'all' ? ` (dispositivo ${sourceFilter})` : ''}.
                  </>
                ) : (
                  <>Se eliminarán permanentemente las sesiones seleccionadas junto con todas sus series, repeticiones y cargas.</>
                )}{' '}
                Esta acción no se puede deshacer.
              </p>
            </div>
            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '10px', marginTop: '12px' }}>
              <button
                className="btn btn-secondary"
                onClick={() => setBulkDeleteModalOpen(false)}
                disabled={bulkDeleting}
              >
                Cancelar
              </button>
              <button
                className="btn btn-danger"
                onClick={handleBulkDelete}
                disabled={bulkDeleting}
                style={{ background: '#EF4444', color: '#fff', border: 'none', padding: '8px 16px', borderRadius: '6px', fontWeight: 600, cursor: 'pointer' }}
              >
                {bulkDeleting ? 'Eliminando...' : `Eliminar ${selectedEffectiveCount}`}
              </button>
            </div>
          </div>
        </Modal>
      )}
    </div>
  );
};
