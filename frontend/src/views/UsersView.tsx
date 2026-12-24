import React, { useEffect, useState, useCallback } from 'react';
import { apiRequest } from '../api/client';
import type { User } from '../types';
import { useToast } from '../context/ToastContext';
import { Modal } from '../components/Modal';
import { ConfirmDialog } from '../components/ConfirmDialog';
import {
  Search,
  Plus,
  Eye,
  Edit2,
  Trash2,
  Power,
  UserCheck,
  UserX,
  ChevronLeft,
  ChevronRight,
  RefreshCw,
  CheckCircle2,
  Clock,
  Activity,
  RotateCcw,
  AlertTriangle,
} from 'lucide-react';

const GOAL_LABELS: Record<string, string> = {
  hypertrophy: 'Hipertrofia Muscular',
  strength: 'Fuerza y Potencia',
  fat_loss: 'Pérdida de Grasa',
  endurance: 'Resistencia Cardiovascular',
  mobility: 'Movilidad y Salud',
  toning: 'Tonificación y Salud',
};

const LEVEL_LABELS: Record<string, string> = {
  beginner: 'Principiante',
  intermediate: 'Intermedio',
  advanced: 'Avanzado',
};

const ACTIVITY_LABELS: Record<string, string> = {
  sedentary: 'Sedentario',
  light: 'Ligero',
  moderate: 'Moderado',
  high: 'Alto',
};

const LOCATION_LABELS: Record<string, string> = {
  gym: 'Gimnasio',
  home: 'Casa',
  outdoor: 'Aire libre',
  mixed: 'Mixto',
};

const GENDER_LABELS: Record<string, string> = {
  male: 'Masculino',
  female: 'Femenino',
  other: 'Otro',
  unspecified: 'No especificado',
};

function calcAge(birthDate?: string): number | null {
  if (!birthDate) return null;
  const d = new Date(birthDate);
  if (Number.isNaN(d.getTime())) return null;
  const now = new Date();
  let age = now.getFullYear() - d.getFullYear();
  const m = now.getMonth() - d.getMonth();
  if (m < 0 || (m === 0 && now.getDate() < d.getDate())) age -= 1;
  return age >= 0 && age < 120 ? age : null;
}

function calcImc(heightCm?: number, weightKg?: number): { value: string; label: string } | null {
  const h = Number(heightCm);
  const w = Number(weightKg);
  if (!h || !w || h <= 0 || w <= 0) return null;
  const hm = h / 100;
  const imc = w / (hm * hm);
  const label =
    imc < 18.5 ? 'Bajo peso' : imc < 25 ? 'Normal' : imc < 30 ? 'Sobrepeso' : 'Obesidad';
  return { value: imc.toFixed(1), label };
}

function renderProviderBadge(u: User) {
  if (u.auth_provider === 'google') {
    return (
      <span className="badge badge-info" style={{ fontSize: '0.68rem', padding: '2px 7px' }}>
        Google
      </span>
    );
  }
  if (u.auth_provider === 'both') {
    return (
      <span className="badge badge-success" style={{ fontSize: '0.68rem', padding: '2px 7px' }}>
        Google + Manual
      </span>
    );
  }
  return (
    <span className="badge" style={{ fontSize: '0.68rem', padding: '2px 7px', background: 'rgba(255,255,255,0.08)', color: 'var(--text-secondary)' }}>
      Manual Web
    </span>
  );
}

export const UsersView: React.FC = () => {
  const { showToast } = useToast();

  const [users, setUsers] = useState<User[]>([]);
  const [loading, setLoading] = useState(true);
  const [search, setSearch] = useState('');
  const [isActiveFilter, setIsActiveFilter] = useState<string>('all');
  const [providerFilter, setProviderFilter] = useState<string>('all');
  const [onboardingFilter, setOnboardingFilter] = useState<string>('all');
  const [page, setPage] = useState(1);
  const [totalPages, setTotalPages] = useState(1);
  const [totalCount, setTotalCount] = useState(0);

  // Modales
  const [detailUser, setDetailUser] = useState<User | null>(null);
  const [editingUser, setEditingUser] = useState<Partial<User> | null>(null);
  const [isCreateOpen, setIsCreateOpen] = useState(false);
  const [deleteConfirmUser, setDeleteConfirmUser] = useState<User | null>(null);
  const [resetUser, setResetUser] = useState<User | null>(null);
  const [resetPreviewCounts, setResetPreviewCounts] = useState<{
    workout_sessions: number;
    workout_sets: number;
    my_routines: number;
    owned_routines: number;
    body_measurements: number;
    progress_photo_entries: number;
    spotify_tokens: number;
    subscriptions: number;
  } | null>(null);
  const [resetLoadingPreview, setResetLoadingPreview] = useState(false);
  const [resetSubscriptions, setResetSubscriptions] = useState(false);
  const [actionLoading, setActionLoading] = useState(false);

  // Form State
  const [formData, setFormData] = useState({
    fullName: '',
    email: '',
    phone: '',
    birthDate: '',
    gender: 'unspecified',
    heightCm: '',
    weightKg: '',
    targetWeightKg: '',
    fitnessGoal: 'hypertrophy',
    fitnessLevel: 'intermediate' as '' | 'beginner' | 'intermediate' | 'advanced',
    activityLevel: 'moderate' as '' | 'sedentary' | 'light' | 'moderate' | 'high',
    trainingDaysPerWeek: '',
    preferredSessionMinutes: '',
    trainingLocation: 'gym' as '' | 'gym' | 'home' | 'outdoor' | 'mixed',
    injuriesNotes: '',
    healthNotes: '',
    userType: 'desarrollador' as 'atleta' | 'desarrollador',
    isActive: true,
  });

  const fetchUsers = useCallback(async () => {
    setLoading(true);
    try {
      const params: any = { page, limit: 8 };
      if (search) params.search = search;
      if (isActiveFilter !== 'all') params.isActive = isActiveFilter === 'active';
      if (providerFilter !== 'all') params.authProvider = providerFilter;
      if (onboardingFilter !== 'all') params.onboardingCompleted = onboardingFilter === 'complete';

      const res = await apiRequest<User[]>('/users', { params });
      setUsers(res.data);
      if (res.pagination) {
        setTotalPages(res.pagination.totalPages);
        setTotalCount(res.pagination.total);
      }
    } catch (err: any) {
      showToast('error', err.message || 'Error al obtener usuarios.');
    } finally {
      setLoading(false);
    }
  }, [page, search, isActiveFilter, providerFilter, onboardingFilter, showToast]);

  useEffect(() => {
    fetchUsers();
  }, [fetchUsers]);

  const handleOpenCreate = () => {
    setFormData({
      fullName: '',
      email: '',
      phone: '',
      birthDate: '',
      gender: 'unspecified',
      heightCm: '',
      weightKg: '',
      targetWeightKg: '',
      fitnessGoal: 'hypertrophy',
      fitnessLevel: 'intermediate',
      activityLevel: 'moderate',
      trainingDaysPerWeek: '4',
      preferredSessionMinutes: '60',
      trainingLocation: 'gym',
      injuriesNotes: '',
      healthNotes: '',
      userType: 'desarrollador',
      isActive: true,
    });
    setIsCreateOpen(true);
  };

  const handleOpenEdit = (user: User) => {
    setEditingUser(user);
    setFormData({
      fullName: user.full_name,
      email: user.email,
      phone: user.phone || '',
      birthDate: user.birth_date ? user.birth_date.split('T')[0] : '',
      gender: user.gender || 'unspecified',
      heightCm: user.height_cm ? String(user.height_cm) : '',
      weightKg: user.weight_kg ? String(user.weight_kg) : '',
      targetWeightKg: user.target_weight_kg ? String(user.target_weight_kg) : '',
      fitnessGoal: user.fitness_goal || 'hypertrophy',
      fitnessLevel: user.fitness_level || '',
      activityLevel: user.activity_level || '',
      trainingDaysPerWeek: user.training_days_per_week ? String(user.training_days_per_week) : '',
      preferredSessionMinutes: user.preferred_session_minutes ? String(user.preferred_session_minutes) : '',
      trainingLocation: user.training_location || '',
      injuriesNotes: user.injuries_notes || '',
      healthNotes: user.health_notes || '',
      userType: user.user_type === 'desarrollador' ? 'desarrollador' : 'atleta',
      isActive: user.is_active,
    });
  };

  const handleViewDetail = async (user: User) => {
    try {
      const res = await apiRequest<User>(`/users/${user.id}`);
      setDetailUser(res.data);
    } catch (err: any) {
      showToast('error', err.message || 'Error al cargar detalle del usuario.');
    }
  };

  const handleSaveUser = async (e: React.FormEvent) => {
    e.preventDefault();
    setActionLoading(true);
    try {
      const payload: any = {
        fullName: formData.fullName,
        email: formData.email,
        phone: formData.phone || undefined,
        birthDate: formData.birthDate || undefined,
        gender: formData.gender,
        fitnessGoal: formData.fitnessGoal,
        userType: editingUser ? formData.userType : 'desarrollador',
        isActive: formData.isActive,
        injuriesNotes: formData.injuriesNotes.trim() || null,
        healthNotes: formData.healthNotes.trim() || null,
      };
      if (formData.heightCm) payload.heightCm = parseFloat(formData.heightCm);
      if (formData.weightKg) payload.weightKg = parseFloat(formData.weightKg);
      if (formData.targetWeightKg) payload.targetWeightKg = parseFloat(formData.targetWeightKg);
      if (formData.fitnessLevel) payload.fitnessLevel = formData.fitnessLevel;
      if (formData.activityLevel) payload.activityLevel = formData.activityLevel;
      if (formData.trainingDaysPerWeek) payload.trainingDaysPerWeek = parseInt(formData.trainingDaysPerWeek, 10);
      if (formData.preferredSessionMinutes) payload.preferredSessionMinutes = parseInt(formData.preferredSessionMinutes, 10);
      if (formData.trainingLocation) payload.trainingLocation = formData.trainingLocation;

      if (editingUser) {
        await apiRequest(`/users/${editingUser.id}`, { method: 'PUT', body: payload });
        showToast('success', 'Usuario actualizado correctamente.');
        setEditingUser(null);
      } else {
        await apiRequest('/users', { method: 'POST', body: payload });
        showToast('success', 'Usuario desarrollador creado exitosamente.');
        setIsCreateOpen(false);
      }
      fetchUsers();
    } catch (err: any) {
      showToast('error', err.message || 'Error al guardar el usuario.');
    } finally {
      setActionLoading(false);
    }
  };

  const handleToggleActive = async (user: User) => {
    try {
      await apiRequest(`/users/${user.id}/toggle-active`, {
        method: 'PATCH',
        body: { isActive: !user.is_active },
      });
      showToast('success', `Usuario ${!user.is_active ? 'activado' : 'desactivado'}.`);
      fetchUsers();
    } catch (err: any) {
      showToast('error', err.message || 'Error al cambiar estado.');
    }
  };

  const handleDelete = async (anonymize: boolean) => {
    if (!deleteConfirmUser) return;
    setActionLoading(true);
    try {
      await apiRequest(`/users/${deleteConfirmUser.id}?anonymize=${anonymize}`, {
        method: 'DELETE',
      });
      showToast('success', anonymize ? 'Usuario anonimizado y desactivado.' : 'Usuario eliminado (soft-delete).');
      setDeleteConfirmUser(null);
      fetchUsers();
    } catch (err: any) {
      showToast('error', err.message || 'Error al eliminar usuario.');
    } finally {
      setActionLoading(false);
    }
  };

  const handleOpenReset = async (user: User) => {
    setResetUser(user);
    setResetSubscriptions(false);
    setResetPreviewCounts(null);
    setResetLoadingPreview(true);
    try {
      const res = await apiRequest<{ counts: any }>(`/users/${user.id}/reset-preview`);
      if (res?.data?.counts) {
        setResetPreviewCounts(res.data.counts);
      }
    } catch (err: any) {
      showToast('error', err.message || 'No se pudo obtener el resumen de datos del usuario.');
    } finally {
      setResetLoadingPreview(false);
    }
  };

  const handleConfirmReset = async () => {
    if (!resetUser) return;
    setActionLoading(true);
    try {
      const res = await apiRequest<any>(`/users/${resetUser.id}/reset`, {
        method: 'POST',
        body: { resetSubscriptions },
      });
      const d = res?.data || {};
      const detail = `${d.deletedWorkoutSessions || 0} sesiones, ${d.deletedBodyMeasurements || 0} mediciones, ${(d.deletedMyRoutines || 0) + (d.deletedOwnedRoutines || 0)} rutinas`;
      showToast('success', `${res?.message || 'Datos restablecidos.'} (${detail})`);
      if (detailUser?.id === resetUser.id) {
        setDetailUser(null);
      }
      setResetUser(null);
      fetchUsers();
    } catch (err: any) {
      showToast('error', err.message || 'Error al resetear los datos del usuario.');
    } finally {
      setActionLoading(false);
    }
  };

  const detailImc = detailUser ? calcImc(detailUser.height_cm, detailUser.weight_kg) : null;
  const detailAge = detailUser ? calcAge(detailUser.birth_date) : null;

  return (
    <div className="page-container">
      {/* Header de Sección */}
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '20px', gap: '12px', flexWrap: 'wrap' }}>
        <p style={{ color: 'var(--text-secondary)', fontSize: '0.85rem', margin: 0 }}>
          Atletas registrados con Google desde la app móvil, desarrolladores creados en web y sus perfiles físicos ({totalCount} registros).
        </p>
        <button onClick={handleOpenCreate} className="btn btn-primary">
          <Plus size={18} />
          <span>Nuevo Desarrollador</span>
        </button>
      </div>

      {/* Filtros y Búsqueda */}
      <div className="filter-bar">
        <div className="search-input-wrapper">
          <Search size={18} className="search-icon" />
          <input
            type="text"
            className="form-input"
            placeholder="Buscar por nombre, correo o teléfono..."
            value={search}
            onChange={(e) => {
              setSearch(e.target.value);
              setPage(1);
            }}
          />
        </div>

        <div style={{ display: 'flex', gap: '10px', alignItems: 'center', flexWrap: 'wrap' }}>
          <select
            className="form-select"
            value={providerFilter}
            onChange={(e) => {
              setProviderFilter(e.target.value);
              setPage(1);
            }}
            style={{ width: '150px' }}
          >
            <option value="all">Todo acceso</option>
            <option value="google">Solo Google</option>
            <option value="manual">Manual Web</option>
          </select>

          <select
            className="form-select"
            value={onboardingFilter}
            onChange={(e) => {
              setOnboardingFilter(e.target.value);
              setPage(1);
            }}
            style={{ width: '165px' }}
          >
            <option value="all">Todo perfil físico</option>
            <option value="complete">Perfil completo</option>
            <option value="pending">Pendiente onboarding</option>
          </select>

          <select
            className="form-select"
            value={isActiveFilter}
            onChange={(e) => {
              setIsActiveFilter(e.target.value);
              setPage(1);
            }}
            style={{ width: '145px' }}
          >
            <option value="all">Todo estado</option>
            <option value="active">Solo Activos</option>
            <option value="inactive">Solo Inactivos</option>
          </select>

          <button onClick={fetchUsers} className="btn btn-secondary btn-sm" title="Recargar">
            <RefreshCw size={16} className={loading ? 'spin-animation' : ''} />
          </button>
        </div>
      </div>

      {/* Tabla de Usuarios */}
      <div className="table-container">
        <table className="custom-table">
          <thead>
            <tr>
              <th>Usuario</th>
              <th>Acceso</th>
              <th>Perfil Físico & Objetivo</th>
              <th>Suscripción</th>
              <th>Estado</th>
              <th>Último Acceso</th>
              <th style={{ textAlign: 'right' }}>Acciones</th>
            </tr>
          </thead>
          <tbody>
            {loading ? (
              <tr>
                <td colSpan={7} style={{ textAlign: 'center', padding: '40px', color: 'var(--text-muted)' }}>
                  <RefreshCw size={24} className="spin-animation" style={{ color: 'var(--accent-cyan)', marginBottom: '8px' }} />
                  <p>Cargando usuarios desde PostgreSQL...</p>
                </td>
              </tr>
            ) : users.length === 0 ? (
              <tr>
                <td colSpan={7} style={{ textAlign: 'center', padding: '40px', color: 'var(--text-muted)' }}>
                  No se encontraron usuarios con los criterios de búsqueda aplicados.
                </td>
              </tr>
            ) : (
              users.map((u) => (
                <tr key={u.id}>
                  <td>
                    <div style={{ display: 'flex', alignItems: 'center', gap: '12px' }}>
                      {u.avatar_url ? (
                        <img
                          src={u.avatar_url}
                          alt={u.full_name}
                          referrerPolicy="no-referrer"
                          style={{
                            width: '36px',
                            height: '36px',
                            borderRadius: '50%',
                            objectFit: 'cover',
                            border: '1px solid var(--border-subtle)',
                          }}
                        />
                      ) : (
                        <div
                          style={{
                            width: '36px',
                            height: '36px',
                            borderRadius: '50%',
                            background: 'rgba(56, 189, 248, 0.1)',
                            color: 'var(--accent-cyan)',
                            display: 'flex',
                            alignItems: 'center',
                            justifyContent: 'center',
                            fontWeight: 700,
                            fontSize: '0.85rem',
                          }}
                        >
                          {u.full_name[0]?.toUpperCase()}
                        </div>
                      )}
                      <div>
                        <div style={{ display: 'flex', alignItems: 'center', gap: '6px', flexWrap: 'wrap' }}>
                          <p style={{ fontWeight: 600, color: '#ffffff', margin: 0 }}>{u.full_name}</p>
                          {u.user_type === 'desarrollador' && (
                            <span className="badge badge-purple" style={{ fontSize: '0.66rem', padding: '2px 7px' }}>
                              Desarrollador
                            </span>
                          )}
                        </div>
                        <span style={{ fontSize: '0.75rem', color: 'var(--text-muted)' }}>{u.email}</span>
                      </div>
                    </div>
                  </td>
                  <td>
                    <div style={{ display: 'flex', flexDirection: 'column', gap: '4px', alignItems: 'flex-start' }}>
                      {renderProviderBadge(u)}
                      <span style={{ fontSize: '0.72rem', color: u.email_verified ? '#10b981' : '#f59e0b' }}>
                        {u.email_verified ? 'Correo verificado' : 'Sin verificar'}
                      </span>
                    </div>
                  </td>
                  <td>
                    <div style={{ display: 'flex', flexDirection: 'column', gap: '4px', alignItems: 'flex-start' }}>
                      <div style={{ display: 'flex', gap: '6px', flexWrap: 'wrap', alignItems: 'center' }}>
                        <span className="badge badge-info" style={{ fontSize: '0.7rem' }}>
                          {GOAL_LABELS[u.fitness_goal || ''] || u.fitness_goal || 'Sin definir'}
                        </span>
                        {u.onboarding_completed ? (
                          <span className="badge badge-success" style={{ fontSize: '0.66rem', padding: '2px 6px' }}>
                            <CheckCircle2 size={11} /> Completo
                          </span>
                        ) : (
                          <span className="badge badge-warning" style={{ fontSize: '0.66rem', padding: '2px 6px' }}>
                            <Clock size={11} /> Pendiente
                          </span>
                        )}
                      </div>
                      <span style={{ fontSize: '0.72rem', color: 'var(--text-muted)' }}>
                        {u.height_cm ? `${u.height_cm} cm` : '—'} • {u.weight_kg ? `${u.weight_kg} kg` : '—'}
                        {u.fitness_level ? ` • ${LEVEL_LABELS[u.fitness_level] || u.fitness_level}` : ''}
                      </span>
                    </div>
                  </td>
                  <td>
                    {u.active_plan_name ? (
                      <span className="badge badge-success">{u.active_plan_name}</span>
                    ) : (
                      <span className="badge" style={{ background: 'rgba(255, 255, 255, 0.05)', color: 'var(--text-muted)' }}>
                        Sin suscripción
                      </span>
                    )}
                  </td>
                  <td>
                    <span className={`badge ${u.is_active ? 'badge-success' : 'badge-danger'}`}>
                      {u.is_active ? (
                        <>
                          <UserCheck size={12} /> Activo
                        </>
                      ) : (
                        <>
                          <UserX size={12} /> Inactivo
                        </>
                      )}
                    </span>
                  </td>
                  <td style={{ color: 'var(--text-muted)', fontSize: '0.78rem' }}>
                    {u.last_login_at
                      ? new Date(u.last_login_at).toLocaleString()
                      : new Date(u.created_at).toLocaleDateString()}
                  </td>
                  <td style={{ textAlign: 'right' }}>
                    <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '6px' }}>
                      <button
                        onClick={() => handleViewDetail(u)}
                        className="btn btn-secondary btn-sm"
                        title="Ver ficha física completa y suscripciones"
                      >
                        <Eye size={14} />
                      </button>
                      <button
                        onClick={() => handleOpenEdit(u)}
                        className="btn btn-secondary btn-sm"
                        title="Editar información"
                      >
                        <Edit2 size={14} />
                      </button>
                      <button
                        onClick={() => handleToggleActive(u)}
                        className="btn btn-secondary btn-sm"
                        title={u.is_active ? 'Desactivar cuenta' : 'Activar cuenta'}
                        style={{ color: u.is_active ? '#f59e0b' : '#10b981' }}
                      >
                        <Power size={14} />
                      </button>
                      <button
                        onClick={() => handleOpenReset(u)}
                        className="btn btn-secondary btn-sm"
                        title="Resetear datos del usuario (como cuenta nueva)"
                        style={{ color: '#f59e0b' }}
                      >
                        <RotateCcw size={14} />
                      </button>
                      <button
                        onClick={() => setDeleteConfirmUser(u)}
                        className="btn btn-danger btn-sm"
                        title="Eliminar o anonimizar"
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
            Página {page} de {Math.max(1, totalPages)} ({totalCount} usuarios)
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

      {/* Modal Crear Desarrollador / Editar Usuario */}
      <Modal
        isOpen={isCreateOpen || editingUser !== null}
        onClose={() => {
          setIsCreateOpen(false);
          setEditingUser(null);
        }}
        title={editingUser ? `Editar Usuario: ${editingUser.full_name}` : 'Crear Usuario Desarrollador'}
        size="large"
      >
        <form onSubmit={handleSaveUser}>
          {!editingUser && (
            <div
              style={{
                padding: '10px 14px',
                borderRadius: '10px',
                background: 'rgba(56, 189, 248, 0.08)',
                border: '1px solid rgba(56, 189, 248, 0.3)',
                color: '#bfeaff',
                fontSize: '0.8rem',
                marginBottom: '16px',
              }}
            >
              Desde el panel web solo se crean cuentas de tipo <strong>Desarrollador</strong>. Los usuarios <strong>Atleta</strong> se registran exclusivamente con su cuenta de Google desde la app móvil.
            </div>
          )}

          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '14px' }}>
            <div className="form-group">
              <label className="form-label">Nombre Completo *</label>
              <input
                type="text"
                className="form-input"
                required
                value={formData.fullName}
                onChange={(e) => setFormData({ ...formData, fullName: e.target.value })}
                placeholder="Ej. Carlos Mendoza"
              />
            </div>
            <div className="form-group">
              <label className="form-label">Correo Electrónico *</label>
              <input
                type="email"
                className="form-input"
                required
                value={formData.email}
                onChange={(e) => setFormData({ ...formData, email: e.target.value })}
                placeholder="ejemplo@email.com"
              />
            </div>
          </div>

          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr 1fr', gap: '14px' }}>
            <div className="form-group">
              <label className="form-label">Teléfono</label>
              <input
                type="text"
                className="form-input"
                value={formData.phone}
                onChange={(e) => setFormData({ ...formData, phone: e.target.value })}
                placeholder="+593 98 123 4567"
              />
            </div>
            <div className="form-group">
              <label className="form-label">Fecha de Nacimiento</label>
              <input
                type="date"
                className="form-input"
                value={formData.birthDate}
                onChange={(e) => setFormData({ ...formData, birthDate: e.target.value })}
              />
            </div>
            <div className="form-group">
              <label className="form-label">Género</label>
              <select
                className="form-select"
                value={formData.gender}
                onChange={(e) => setFormData({ ...formData, gender: e.target.value })}
              >
                <option value="male">Masculino</option>
                <option value="female">Femenino</option>
                <option value="other">Otro</option>
                <option value="unspecified">No especificado</option>
              </select>
            </div>
          </div>

          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(4, 1fr)', gap: '14px' }}>
            <div className="form-group">
              <label className="form-label">Estatura (cm)</label>
              <input
                type="number"
                step="0.5"
                className="form-input"
                value={formData.heightCm}
                onChange={(e) => setFormData({ ...formData, heightCm: e.target.value })}
                placeholder="175"
              />
            </div>
            <div className="form-group">
              <label className="form-label">Peso actual (kg)</label>
              <input
                type="number"
                step="0.1"
                className="form-input"
                value={formData.weightKg}
                onChange={(e) => setFormData({ ...formData, weightKg: e.target.value })}
                placeholder="74.5"
              />
            </div>
            <div className="form-group">
              <label className="form-label">Peso objetivo (kg)</label>
              <input
                type="number"
                step="0.1"
                className="form-input"
                value={formData.targetWeightKg}
                onChange={(e) => setFormData({ ...formData, targetWeightKg: e.target.value })}
                placeholder="70.0"
              />
            </div>
            <div className="form-group">
              <label className="form-label">Objetivo</label>
              <select
                className="form-select"
                value={formData.fitnessGoal}
                onChange={(e) => setFormData({ ...formData, fitnessGoal: e.target.value })}
              >
                <option value="hypertrophy">Hipertrofia</option>
                <option value="strength">Fuerza</option>
                <option value="fat_loss">Pérdida de grasa</option>
                <option value="endurance">Resistencia</option>
                <option value="mobility">Movilidad</option>
                <option value="toning">Tonificación</option>
              </select>
            </div>
          </div>

          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(4, 1fr)', gap: '14px' }}>
            <div className="form-group">
              <label className="form-label">Nivel Físico</label>
              <select
                className="form-select"
                value={formData.fitnessLevel}
                onChange={(e) => setFormData({ ...formData, fitnessLevel: e.target.value as any })}
              >
                <option value="">Sin especificar</option>
                <option value="beginner">Principiante</option>
                <option value="intermediate">Intermedio</option>
                <option value="advanced">Avanzado</option>
              </select>
            </div>
            <div className="form-group">
              <label className="form-label">Actividad Diaria</label>
              <select
                className="form-select"
                value={formData.activityLevel}
                onChange={(e) => setFormData({ ...formData, activityLevel: e.target.value as any })}
              >
                <option value="">Sin especificar</option>
                <option value="sedentary">Sedentario</option>
                <option value="light">Ligero</option>
                <option value="moderate">Moderado</option>
                <option value="high">Alto</option>
              </select>
            </div>
            <div className="form-group">
              <label className="form-label">Días / semana</label>
              <input
                type="number"
                min={1}
                max={7}
                className="form-input"
                value={formData.trainingDaysPerWeek}
                onChange={(e) => setFormData({ ...formData, trainingDaysPerWeek: e.target.value })}
                placeholder="4"
              />
            </div>
            <div className="form-group">
              <label className="form-label">Min / sesión</label>
              <input
                type="number"
                min={10}
                max={240}
                className="form-input"
                value={formData.preferredSessionMinutes}
                onChange={(e) => setFormData({ ...formData, preferredSessionMinutes: e.target.value })}
                placeholder="60"
              />
            </div>
          </div>

          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr 1fr', gap: '14px' }}>
            <div className="form-group">
              <label className="form-label">Lugar de Entreno</label>
              <select
                className="form-select"
                value={formData.trainingLocation}
                onChange={(e) => setFormData({ ...formData, trainingLocation: e.target.value as any })}
              >
                <option value="">Sin especificar</option>
                <option value="gym">Gimnasio</option>
                <option value="home">Casa</option>
                <option value="outdoor">Aire libre</option>
                <option value="mixed">Mixto</option>
              </select>
            </div>
            <div className="form-group">
              <label className="form-label">Tipo de Usuario</label>
              <select
                className="form-select"
                value={editingUser ? formData.userType : 'desarrollador'}
                disabled={!editingUser}
                onChange={(e) => setFormData({ ...formData, userType: e.target.value as 'atleta' | 'desarrollador' })}
              >
                <option value="desarrollador">Desarrollador (Web Admin)</option>
                {editingUser && <option value="atleta">Atleta (Google)</option>}
              </select>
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
          </div>

          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '14px' }}>
            <div className="form-group">
              <label className="form-label">Lesiones o Limitaciones</label>
              <textarea
                className="form-textarea"
                rows={2}
                value={formData.injuriesNotes}
                onChange={(e) => setFormData({ ...formData, injuriesNotes: e.target.value })}
                placeholder="Ej. Molestia en rodilla izquierda..."
              />
            </div>
            <div className="form-group">
              <label className="form-label">Notas de Salud</label>
              <textarea
                className="form-textarea"
                rows={2}
                value={formData.healthNotes}
                onChange={(e) => setFormData({ ...formData, healthNotes: e.target.value })}
                placeholder="Ej. Hipertensión controlada, alergias..."
              />
            </div>
          </div>

          <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '12px', marginTop: '20px' }}>
            <button
              type="button"
              className="btn btn-secondary"
              onClick={() => {
                setIsCreateOpen(false);
                setEditingUser(null);
              }}
              disabled={actionLoading}
            >
              Cancelar
            </button>
            <button type="submit" className="btn btn-primary" disabled={actionLoading}>
              {actionLoading ? 'Guardando en BD...' : editingUser ? 'Actualizar Usuario' : 'Crear Desarrollador'}
            </button>
          </div>
        </form>
      </Modal>

      {/* Modal Ver Detalle Completo */}
      <Modal
        isOpen={detailUser !== null}
        onClose={() => setDetailUser(null)}
        title={`Ficha Completa: ${detailUser?.full_name}`}
        size="large"
      >
        {detailUser && (
          <div>
            {/* Cabecera de cuenta e identidad */}
            <div
              style={{
                display: 'flex',
                alignItems: 'center',
                gap: '16px',
                padding: '14px 16px',
                background: 'rgba(255, 255, 255, 0.025)',
                borderRadius: '12px',
                border: '1px solid var(--border-subtle)',
                marginBottom: '16px',
                flexWrap: 'wrap',
              }}
            >
              {detailUser.avatar_url ? (
                <img
                  src={detailUser.avatar_url}
                  alt={detailUser.full_name}
                  referrerPolicy="no-referrer"
                  style={{ width: '56px', height: '56px', borderRadius: '50%', objectFit: 'cover', border: '2px solid rgba(56,189,248,0.4)' }}
                />
              ) : (
                <div
                  style={{
                    width: '56px',
                    height: '56px',
                    borderRadius: '50%',
                    background: 'rgba(56,189,248,0.14)',
                    color: 'var(--accent-cyan)',
                    display: 'flex',
                    alignItems: 'center',
                    justifyContent: 'center',
                    fontWeight: 700,
                    fontSize: '1.3rem',
                  }}
                >
                  {detailUser.full_name[0]?.toUpperCase()}
                </div>
              )}
              <div style={{ flex: 1, minWidth: '200px' }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: '8px', flexWrap: 'wrap', marginBottom: '4px' }}>
                  <h4 style={{ margin: 0, color: '#fff', fontSize: '1.05rem' }}>{detailUser.full_name}</h4>
                  {renderProviderBadge(detailUser)}
                  <span className={`badge ${detailUser.user_type === 'desarrollador' ? 'badge-purple' : 'badge-info'}`}>
                    {detailUser.user_type === 'desarrollador' ? 'Desarrollador' : 'Atleta'}
                  </span>
                  <span className={`badge ${detailUser.onboarding_completed ? 'badge-success' : 'badge-warning'}`}>
                    {detailUser.onboarding_completed ? 'Onboarding Completo' : 'Onboarding Pendiente'}
                  </span>
                </div>
                <p style={{ margin: 0, fontSize: '0.84rem', color: 'var(--text-secondary)' }}>
                  {detailUser.email} • {detailUser.phone || 'Sin teléfono'}
                </p>
                <p style={{ margin: '4px 0 0', fontSize: '0.75rem', color: 'var(--text-muted)' }}>
                  Alta: {new Date(detailUser.created_at).toLocaleString()}
                  {detailUser.registered_platform ? ` (${detailUser.registered_platform})` : ''}
                  {detailUser.last_login_at ? ` • Último acceso: ${new Date(detailUser.last_login_at).toLocaleString()}` : ''}
                </p>
              </div>
            </div>

            {/* Perfil Físico y Objetivos */}
            <h4 style={{ fontSize: '0.92rem', fontWeight: 700, marginBottom: '10px', color: '#00E0FF', display: 'flex', alignItems: 'center', gap: '6px' }}>
              <Activity size={16} /> Estado Físico y Objetivos
            </h4>
            <div
              style={{
                display: 'grid',
                gridTemplateColumns: 'repeat(auto-fit, minmax(170px, 1fr))',
                gap: '12px',
                marginBottom: '16px',
                padding: '14px 16px',
                background: 'rgba(255, 255, 255, 0.02)',
                borderRadius: '12px',
                border: '1px solid var(--border-subtle)',
              }}
            >
              <div>
                <span style={{ fontSize: '0.72rem', color: 'var(--text-muted)' }}>Edad / Género</span>
                <p style={{ fontWeight: 600, margin: '2px 0 0' }}>
                  {detailAge != null ? `${detailAge} años` : '—'} • {GENDER_LABELS[detailUser.gender] || detailUser.gender}
                </p>
              </div>
              <div>
                <span style={{ fontSize: '0.72rem', color: 'var(--text-muted)' }}>Estatura / Peso Actual</span>
                <p style={{ fontWeight: 600, margin: '2px 0 0' }}>
                  {detailUser.height_cm ? `${detailUser.height_cm} cm` : '—'} / {detailUser.weight_kg ? `${detailUser.weight_kg} kg` : '—'}
                </p>
              </div>
              <div>
                <span style={{ fontSize: '0.72rem', color: 'var(--text-muted)' }}>Peso Objetivo</span>
                <p style={{ fontWeight: 600, margin: '2px 0 0' }}>
                  {detailUser.target_weight_kg ? `${detailUser.target_weight_kg} kg` : 'No definido'}
                </p>
              </div>
              <div>
                <span style={{ fontSize: '0.72rem', color: 'var(--text-muted)' }}>IMC Calculado</span>
                <p style={{ fontWeight: 600, margin: '2px 0 0', color: detailImc ? '#38bdf8' : 'inherit' }}>
                  {detailImc ? `${detailImc.value} (${detailImc.label})` : '—'}
                </p>
              </div>
              <div>
                <span style={{ fontSize: '0.72rem', color: 'var(--text-muted)' }}>Objetivo Principal</span>
                <p style={{ fontWeight: 600, margin: '2px 0 0' }}>
                  {GOAL_LABELS[detailUser.fitness_goal || ''] || detailUser.fitness_goal || 'No definido'}
                </p>
              </div>
              <div>
                <span style={{ fontSize: '0.72rem', color: 'var(--text-muted)' }}>Nivel Físico</span>
                <p style={{ fontWeight: 600, margin: '2px 0 0' }}>
                  {LEVEL_LABELS[detailUser.fitness_level || ''] || 'No especificado'}
                </p>
              </div>
              <div>
                <span style={{ fontSize: '0.72rem', color: 'var(--text-muted)' }}>Actividad Diaria</span>
                <p style={{ fontWeight: 600, margin: '2px 0 0' }}>
                  {ACTIVITY_LABELS[detailUser.activity_level || ''] || 'No especificado'}
                </p>
              </div>
              <div>
                <span style={{ fontSize: '0.72rem', color: 'var(--text-muted)' }}>Frecuencia / Duración</span>
                <p style={{ fontWeight: 600, margin: '2px 0 0' }}>
                  {detailUser.training_days_per_week ? `${detailUser.training_days_per_week} días/sem` : '—'} •{' '}
                  {detailUser.preferred_session_minutes ? `${detailUser.preferred_session_minutes} min` : '—'}
                </p>
              </div>
              <div>
                <span style={{ fontSize: '0.72rem', color: 'var(--text-muted)' }}>Lugar de Entreno</span>
                <p style={{ fontWeight: 600, margin: '2px 0 0' }}>
                  {LOCATION_LABELS[detailUser.training_location || ''] || 'No especificado'}
                </p>
              </div>
            </div>

            {/* Salud y lesiones */}
            <div
              style={{
                display: 'grid',
                gridTemplateColumns: '1fr 1fr',
                gap: '12px',
                marginBottom: '20px',
              }}
            >
              <div style={{ padding: '12px 14px', borderRadius: '10px', background: 'rgba(245, 158, 11, 0.06)', border: '1px solid rgba(245, 158, 11, 0.25)' }}>
                <span style={{ fontSize: '0.72rem', color: '#f59e0b', fontWeight: 700 }}>Lesiones / Limitaciones</span>
                <p style={{ margin: '4px 0 0', fontSize: '0.84rem', color: 'var(--text-primary)' }}>
                  {detailUser.injuries_notes || 'Sin lesiones reportadas.'}
                </p>
              </div>
              <div style={{ padding: '12px 14px', borderRadius: '10px', background: 'rgba(56, 189, 248, 0.06)', border: '1px solid rgba(56, 189, 248, 0.25)' }}>
                <span style={{ fontSize: '0.72rem', color: '#38bdf8', fontWeight: 700 }}>Notas de Salud</span>
                <p style={{ margin: '4px 0 0', fontSize: '0.84rem', color: 'var(--text-primary)' }}>
                  {detailUser.health_notes || 'Sin observaciones de salud.'}
                </p>
              </div>
            </div>

            <h4 style={{ fontSize: '0.95rem', fontWeight: 700, marginBottom: '12px', color: '#ffffff' }}>
              Historial de Suscripciones
            </h4>
            {detailUser.subscriptions && detailUser.subscriptions.length > 0 ? (
              <div className="table-container">
                <table className="custom-table">
                  <thead>
                    <tr>
                      <th>Plan</th>
                      <th>Ciclo</th>
                      <th>Vigencia</th>
                      <th>Precio Pagado</th>
                      <th>Estado</th>
                    </tr>
                  </thead>
                  <tbody>
                    {detailUser.subscriptions.map((s) => (
                      <tr key={s.id}>
                        <td style={{ fontWeight: 600 }}>{s.plan_name}</td>
                        <td>
                          {s.billing_cycle === 'monthly' ? 'Mensual' : s.billing_cycle === 'annual' ? 'Anual' : s.billing_cycle === 'lifetime' ? 'Vitalicio' : s.billing_cycle}
                        </td>
                        <td style={{ fontSize: '0.8rem', color: 'var(--text-muted)' }}>
                          {new Date(s.start_date).toLocaleDateString()} — {new Date(s.end_date).toLocaleDateString()}
                        </td>
                        <td>${parseFloat(s.price_paid).toFixed(2)} {s.currency}</td>
                        <td>
                          <span className={`badge ${s.status === 'active' ? 'badge-success' : 'badge-warning'}`}>
                            {s.status === 'active' ? 'Activa' : s.status === 'canceled' ? 'Cancelada' : s.status === 'expired' ? 'Expirada' : s.status}
                          </span>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            ) : (
              <p style={{ color: 'var(--text-muted)', fontSize: '0.85rem' }}>
                El usuario no posee suscripciones registradas actualmente.
              </p>
            )}
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginTop: '18px', paddingTop: '14px', borderTop: '1px solid var(--border-subtle)' }}>
              <button
                type="button"
                className="btn btn-secondary btn-sm"
                style={{ color: '#f59e0b', borderColor: 'rgba(245, 158, 11, 0.4)', gap: '6px' }}
                onClick={() => handleOpenReset(detailUser)}
              >
                <RotateCcw size={14} />
                Resetear datos del usuario
              </button>
              <button type="button" className="btn btn-secondary btn-sm" onClick={() => setDetailUser(null)}>
                Cerrar
              </button>
            </div>
          </div>
        )}
      </Modal>

      {/* Diálogo Reset Total de Datos de Usuario */}
      <Modal
        isOpen={resetUser !== null}
        onClose={() => !actionLoading && setResetUser(null)}
        title={`Resetear cuenta: ${resetUser?.full_name || ''}`}
        size="normal"
      >
        {resetUser && (
          <div style={{ display: 'flex', flexDirection: 'column', gap: '14px' }}>
            <div style={{ display: 'flex', gap: '12px', alignItems: 'flex-start', padding: '12px 14px', borderRadius: '10px', background: 'rgba(245, 158, 11, 0.1)', border: '1px solid rgba(245, 158, 11, 0.35)' }}>
              <AlertTriangle size={22} color="#f59e0b" style={{ flexShrink: 0, marginTop: '2px' }} />
              <div style={{ fontSize: '0.84rem', color: 'var(--text-primary)' }}>
                Esto borrará <strong>toda la información de progreso y configuración</strong> de{' '}
                <strong>{resetUser.full_name}</strong> ({resetUser.email}) para que vuelva a iniciar desde cero (como usuario nuevo).
                <div style={{ fontSize: '0.78rem', color: 'var(--text-muted)', marginTop: '4px' }}>
                  Se conserva su cuenta de acceso (correo, nombre, tipo de usuario, estado activo y vínculo Google/manual).
                </div>
              </div>
            </div>

            <div style={{ padding: '12px 14px', borderRadius: '10px', background: 'rgba(255, 255, 255, 0.03)', border: '1px solid var(--border-subtle)' }}>
              <div style={{ fontSize: '0.75rem', fontWeight: 700, color: 'var(--accent-cyan)', textTransform: 'uppercase', marginBottom: '8px' }}>
                Información que se eliminará:
              </div>
              {resetLoadingPreview ? (
                <div style={{ fontSize: '0.82rem', color: 'var(--text-muted)', display: 'flex', alignItems: 'center', gap: '8px' }}>
                  <RefreshCw size={14} className="spin-animation" /> Calculando registros actuales...
                </div>
              ) : (
                <ul style={{ margin: 0, paddingLeft: '18px', fontSize: '0.82rem', color: 'var(--text-secondary)', display: 'flex', flexDirection: 'column', gap: '4px' }}>
                  <li>Entrenamientos e historial: <strong>{resetPreviewCounts?.workout_sessions ?? 0} sesiones</strong> ({resetPreviewCounts?.workout_sets ?? 0} series)</li>
                  <li>Rutinas del usuario: <strong>{resetPreviewCounts?.my_routines ?? 0} en Mis Rutinas</strong> + <strong>{resetPreviewCounts?.owned_routines ?? 0} rutinas propias</strong></li>
                  <li>Peso, medidas corporales y fotos: <strong>{resetPreviewCounts?.body_measurements ?? 0} registros</strong> ({resetPreviewCounts?.progress_photo_entries ?? 0} con fotos)</li>
                  <li>Báscula Bluetooth vinculada, preferencias de tema y rutinas cíclicas</li>
                  <li>Vinculación de Spotify ({resetPreviewCounts?.spotify_tokens ?? 0} token(s))</li>
                  <li>Ficha física, objetivos, notas de salud/lesiones y estado de onboarding (vuelve a pendiente)</li>
                </ul>
              )}
            </div>

            <label
              style={{
                display: 'flex',
                alignItems: 'center',
                gap: '10px',
                padding: '10px 12px',
                borderRadius: '10px',
                background: resetSubscriptions ? 'rgba(239, 68, 68, 0.12)' : 'rgba(255, 255, 255, 0.02)',
                border: resetSubscriptions ? '1px solid rgba(239, 68, 68, 0.45)' : '1px solid var(--border-subtle)',
                cursor: 'pointer',
                fontSize: '0.83rem',
                color: 'var(--text-primary)',
              }}
            >
              <input
                type="checkbox"
                checked={resetSubscriptions}
                onChange={(e) => setResetSubscriptions(e.target.checked)}
                style={{ width: '16px', height: '16px', accentColor: '#EF4444', cursor: 'pointer' }}
              />
              <span>
                También borrar suscripciones asignadas ({resetPreviewCounts?.subscriptions ?? 0} registro(s), volverá al plan gratuito)
              </span>
            </label>

            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '10px', marginTop: '6px' }}>
              <button
                type="button"
                className="btn btn-secondary"
                onClick={() => setResetUser(null)}
                disabled={actionLoading}
              >
                Cancelar
              </button>
              <button
                type="button"
                className="btn btn-danger"
                onClick={handleConfirmReset}
                disabled={actionLoading}
                style={{ background: '#f59e0b', color: '#0b1120', border: 'none', fontWeight: 700, gap: '6px' }}
              >
                <RotateCcw size={15} />
                {actionLoading ? 'Reseteando...' : 'Sí, resetear usuario'}
              </button>
            </div>
          </div>
        )}
      </Modal>

      {/* Diálogo Eliminar / Anonimizar */}
      <ConfirmDialog
        isOpen={deleteConfirmUser !== null}
        title="Opciones de Baja de Usuario"
        message={`¿Deseas dar de baja a "${deleteConfirmUser?.full_name}"? Puedes realizar un borrado lógico (soft-delete) o anonimizar completamente sus datos personales protegiendo el historial de entrenamientos.`}
        confirmLabel="Eliminar (Soft-delete)"
        cancelLabel="Cancelar"
        loading={actionLoading}
        onConfirm={() => handleDelete(false)}
        onCancel={() => setDeleteConfirmUser(null)}
      />
    </div>
  );
};
