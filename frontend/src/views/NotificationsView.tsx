import React, { useEffect, useState } from 'react';
import { apiRequest } from '../api/client';
import { useToast } from '../context/ToastContext';
import { ConfirmDialog } from '../components/ConfirmDialog';
import { ImageUpload } from '../components/ImageUpload';
import {
  Bell,
  Send,
  RefreshCw,
  Users,
  Smartphone,
  CheckCircle,
  AlertTriangle,
  Megaphone,
  CalendarCheck2,
  Activity,
  CreditCard,
  Trash2,
} from 'lucide-react';

interface NotificationStatus {
  configured: boolean;
  credentialsPresent: boolean;
  projectId: string | null;
  error: string | null;
  stats: {
    registered_users: number;
    registered_devices: number;
    total_campaigns: number;
    total_sent: number;
  };
}

interface NotificationHistoryItem {
  id: number;
  title: string;
  body: string;
  image_url: string | null;
  category: string;
  target_segment: string;
  target_user_id: number | null;
  target_user_name?: string | null;
  target_user_email?: string | null;
  action_type: string;
  action_target: string | null;
  sent_count: number;
  failed_count: number;
  created_by_email: string | null;
  sent_at: string;
}

const CATEGORY_LABELS: Record<string, { label: string; color: string }> = {
  new_routine: { label: 'Nueva rutina', color: 'badge-info' },
  new_exercise: { label: 'Nuevos ejercicios', color: 'badge-success' },
  promotion: { label: 'Promoción', color: 'badge-warning' },
  plan_alert: { label: 'Aviso de plan', color: 'badge-danger' },
  announcement: { label: 'Anuncio general', color: 'badge-info' },
};

const SEGMENT_LABELS: Record<string, string> = {
  all: 'Todos los usuarios',
  plan_free: 'Plan Free',
  plan_pro: 'Plan Pro',
  plan_vip: 'Plan VIP',
  user: 'Usuario específico',
};

export const NotificationsView: React.FC = () => {
  const { showToast } = useToast();
  const [status, setStatus] = useState<NotificationStatus | null>(null);
  const [history, setHistory] = useState<NotificationHistoryItem[]>([]);
  const [users, setUsers] = useState<any[]>([]);
  const [routines, setRoutines] = useState<any[]>([]);
  const [exercises, setExercises] = useState<any[]>([]);
  const [loading, setLoading] = useState(true);
  const [sending, setSending] = useState(false);
  const [confirmSendOpen, setConfirmSendOpen] = useState(false);
  const [selectedIds, setSelectedIds] = useState<number[]>([]);
  const [deleting, setDeleting] = useState(false);
  const [confirmDeleteTarget, setConfirmDeleteTarget] = useState<
    | { mode: 'single'; item: NotificationHistoryItem }
    | { mode: 'bulk'; ids: number[] }
    | null
  >(null);

  const [preview, setPreview] = useState<{ usersCount: number; tokensCount: number } | null>(null);
  const [previewLoading, setPreviewLoading] = useState(false);

  const [form, setForm] = useState({
    title: '',
    body: '',
    imageUrl: '',
    category: 'new_routine',
    targetSegment: 'all',
    targetUserId: '',
    actionType: 'none',
    actionTarget: '',
  });

  const loadAll = async () => {
    setLoading(true);
    try {
      const [statusRes, histRes, usersRes, routinesRes, exercisesRes] = await Promise.all([
        apiRequest<NotificationStatus>('/notifications/admin/status'),
        apiRequest<NotificationHistoryItem[]>('/notifications/admin/history'),
        apiRequest<any[]>('/users', { params: { limit: 200 } }),
        apiRequest<any[]>('/workouts', { params: { limit: 200 } }),
        apiRequest<any[]>('/exercises', { params: { limit: 300 } }),
      ]);
      const nextHistory = histRes.data || [];
      setStatus(statusRes.data);
      setHistory(nextHistory);
      setSelectedIds((prev) => prev.filter((id) => nextHistory.some((h) => h.id === id)));
      setUsers(usersRes.data || []);
      setRoutines(routinesRes.data || []);
      setExercises(exercisesRes.data || []);
    } catch (err: any) {
      showToast('error', err.message || 'Error al cargar módulo de notificaciones.');
    } finally {
      setLoading(false);
    }
  };

  const loadPreview = async () => {
    if (form.targetSegment === 'user' && !form.targetUserId) {
      setPreview({ usersCount: 0, tokensCount: 0 });
      return;
    }
    setPreviewLoading(true);
    try {
      const params: Record<string, any> = {
        segment: form.targetSegment,
        category: form.category,
      };
      if (form.targetSegment === 'user' && form.targetUserId) {
        params.targetUserId = form.targetUserId;
      }
      const res = await apiRequest<{ usersCount: number; tokensCount: number }>('/notifications/admin/preview', { params });
      setPreview(res.data);
    } catch {
      setPreview(null);
    } finally {
      setPreviewLoading(false);
    }
  };

  useEffect(() => {
    loadAll();
  }, []);

  useEffect(() => {
    loadPreview();
  }, [form.targetSegment, form.category, form.targetUserId]);

  const handleApplyRoutinePreset = (routineId: string) => {
    const r = routines.find((x) => String(x.id) === routineId);
    setForm((prev) => ({
      ...prev,
      actionType: 'routine',
      actionTarget: routineId,
      title: prev.title || (r ? `Nueva rutina: ${r.name}` : ''),
      body: prev.body || (r ? r.description || `Ya está disponible "${r.name}" en Kynectia. ¡Empieza a entrenar hoy!` : ''),
      imageUrl: prev.imageUrl || (r?.cover_image_url || ''),
    }));
  };

  const handleApplyExercisePreset = (exerciseId: string) => {
    const e = exercises.find((x) => String(x.id) === exerciseId);
    setForm((prev) => ({
      ...prev,
      actionType: 'exercise',
      actionTarget: exerciseId,
      title: prev.title || (e ? `Nuevo ejercicio: ${e.name}` : ''),
      body: prev.body || (e ? `Revisa la técnica y demostración de "${e.name}" en el catálogo.` : ''),
      imageUrl: prev.imageUrl || (e?.demo_image_url || ''),
    }));
  };

  const handleRequestSend = (e: React.FormEvent) => {
    e.preventDefault();
    if (!form.title.trim() || !form.body.trim()) {
      showToast('error', 'Debes completar título y mensaje.');
      return;
    }
    if (form.targetSegment === 'user' && !form.targetUserId) {
      showToast('error', 'Selecciona el usuario destinatario.');
      return;
    }
    if (form.actionType === 'routine' && !form.actionTarget) {
      showToast('error', 'Selecciona la rutina destino.');
      return;
    }
    if (form.actionType === 'exercise' && !form.actionTarget) {
      showToast('error', 'Selecciona el ejercicio destino.');
      return;
    }
    if (form.actionType === 'url' && !form.actionTarget.trim()) {
      showToast('error', 'Ingresa la URL destino.');
      return;
    }
    setConfirmSendOpen(true);
  };

  const handleSendConfirmed = async () => {
    setSending(true);
    try {
      const res = await apiRequest('/notifications/admin/send', {
        method: 'POST',
        body: {
          title: form.title.trim(),
          body: form.body.trim(),
          imageUrl: form.imageUrl.trim() || null,
          category: form.category,
          targetSegment: form.targetSegment,
          targetUserId: form.targetSegment === 'user' ? Number(form.targetUserId) : null,
          actionType: form.actionType,
          actionTarget: form.actionTarget.trim() || null,
        },
      });
      showToast('success', res.message || 'Notificación enviada correctamente.');
      setConfirmSendOpen(false);
      setForm((prev) => ({
        ...prev,
        title: '',
        body: '',
        imageUrl: '',
        actionTarget: '',
      }));
      loadAll();
      loadPreview();
    } catch (err: any) {
      showToast('error', err.message || 'Error al enviar la notificación.');
    } finally {
      setSending(false);
    }
  };

  const allSelected = history.length > 0 && selectedIds.length === history.length;

  const toggleSelectAll = () => {
    if (allSelected) {
      setSelectedIds([]);
    } else {
      setSelectedIds(history.map((h) => h.id));
    }
  };

  const toggleSelectOne = (id: number) => {
    setSelectedIds((prev) => (prev.includes(id) ? prev.filter((x) => x !== id) : [...prev, id]));
  };

  const handleConfirmDelete = async () => {
    if (!confirmDeleteTarget) return;
    setDeleting(true);
    try {
      const res =
        confirmDeleteTarget.mode === 'single'
          ? await apiRequest(`/notifications/admin/history/${confirmDeleteTarget.item.id}`, {
              method: 'DELETE',
            })
          : await apiRequest('/notifications/admin/history/delete-bulk', {
              method: 'POST',
              body: { ids: confirmDeleteTarget.ids },
            });
      showToast('success', res.message || 'Registro(s) eliminado(s) del historial.');
      setConfirmDeleteTarget(null);
      setSelectedIds([]);
      loadAll();
    } catch (err: any) {
      showToast('error', err.message || 'Error al eliminar del historial.');
    } finally {
      setDeleting(false);
    }
  };

  return (
    <div className="page-container">
      {/* Encabezado y estado FCM */}
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '18px', gap: '12px', flexWrap: 'wrap' }}>
        <p style={{ color: 'var(--text-secondary)', fontSize: '0.85rem', margin: 0 }}>
          Envía notificaciones push gratuitas (Firebase Cloud Messaging) únicamente a la app móvil Android.
        </p>
        <button className="btn btn-secondary btn-sm" onClick={loadAll} disabled={loading}>
          <RefreshCw size={15} className={loading ? 'spin-animation' : ''} />
          <span>Actualizar</span>
        </button>
      </div>

      {/* Estado de conexión y métricas */}
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(200px, 1fr))', gap: '14px', marginBottom: '20px' }}>
        <div className="card" style={{ padding: '16px', display: 'flex', alignItems: 'center', gap: '12px' }}>
          {status?.configured ? (
            <CheckCircle size={26} color="#10b981" />
          ) : (
            <AlertTriangle size={26} color="#f59e0b" />
          )}
          <div>
            <div style={{ fontSize: '0.72rem', color: 'var(--text-muted)', textTransform: 'uppercase' }}>Firebase FCM</div>
            <div style={{ fontSize: '0.95rem', fontWeight: 700, color: '#fff' }}>
              {status?.configured ? `Activo (${status.projectId || 'OK'})` : 'Sin configurar'}
            </div>
          </div>
        </div>

        <div className="card" style={{ padding: '16px', display: 'flex', alignItems: 'center', gap: '12px' }}>
          <Users size={24} color="var(--accent-cyan)" />
          <div>
            <div style={{ fontSize: '0.72rem', color: 'var(--text-muted)', textTransform: 'uppercase' }}>Usuarios suscritos</div>
            <div style={{ fontSize: '1.2rem', fontWeight: 800, color: '#fff' }}>{status?.stats?.registered_users ?? 0}</div>
          </div>
        </div>

        <div className="card" style={{ padding: '16px', display: 'flex', alignItems: 'center', gap: '12px' }}>
          <Smartphone size={24} color="#a78bfa" />
          <div>
            <div style={{ fontSize: '0.72rem', color: 'var(--text-muted)', textTransform: 'uppercase' }}>Dispositivos móviles</div>
            <div style={{ fontSize: '1.2rem', fontWeight: 800, color: '#fff' }}>{status?.stats?.registered_devices ?? 0}</div>
          </div>
        </div>

        <div className="card" style={{ padding: '16px', display: 'flex', alignItems: 'center', gap: '12px' }}>
          <Bell size={24} color="#f59e0b" />
          <div>
            <div style={{ fontSize: '0.72rem', color: 'var(--text-muted)', textTransform: 'uppercase' }}>Push entregados</div>
            <div style={{ fontSize: '1.2rem', fontWeight: 800, color: '#fff' }}>{status?.stats?.total_sent ?? 0}</div>
          </div>
        </div>
      </div>

      {/* Formulario de envío */}
      <div className="card" style={{ marginBottom: '22px' }}>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '14px', flexWrap: 'wrap', gap: '8px' }}>
          <h3 style={{ margin: 0, fontSize: '1rem', display: 'flex', alignItems: 'center', gap: '8px' }}>
            <Send size={18} color="var(--accent-cyan)" />
            Enviar nueva notificación push
          </h3>
          <span className="badge badge-info">
            {previewLoading
              ? 'Calculando alcance...'
              : preview
              ? `Alcance estimado: ${preview.usersCount} usuario(s) · ${preview.tokensCount} dispositivo(s)`
              : 'Alcance desconocido'}
          </span>
        </div>

        <form onSubmit={handleRequestSend}>
          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(220px, 1fr))', gap: '14px' }}>
            <div className="form-group">
              <label className="form-label">Categoría</label>
              <select
                className="form-select"
                value={form.category}
                onChange={(e) => setForm((p) => ({ ...p, category: e.target.value }))}
              >
                <option value="new_routine">Nueva rutina</option>
                <option value="new_exercise">Nuevos ejercicios</option>
                <option value="promotion">Promoción / Oferta</option>
                <option value="plan_alert">Aviso de plan</option>
                <option value="announcement">Anuncio general</option>
              </select>
            </div>

            <div className="form-group">
              <label className="form-label">Audiencia destino</label>
              <select
                className="form-select"
                value={form.targetSegment}
                onChange={(e) => setForm((p) => ({ ...p, targetSegment: e.target.value, targetUserId: '' }))}
              >
                <option value="all">Todos los usuarios</option>
                <option value="plan_free">Solo Plan Free</option>
                <option value="plan_pro">Solo Plan Pro</option>
                <option value="plan_vip">Solo Plan VIP</option>
                <option value="user">Usuario específico</option>
              </select>
            </div>

            {form.targetSegment === 'user' && (
              <div className="form-group">
                <label className="form-label">Seleccionar atleta *</label>
                <select
                  className="form-select"
                  value={form.targetUserId}
                  onChange={(e) => setForm((p) => ({ ...p, targetUserId: e.target.value }))}
                >
                  <option value="">-- Elegir usuario --</option>
                  {users.map((u) => (
                    <option key={u.id} value={u.id}>
                      {u.full_name} ({u.email})
                    </option>
                  ))}
                </select>
              </div>
            )}

            <div className="form-group">
              <label className="form-label">Acción al tocar la notificación</label>
              <select
                className="form-select"
                value={form.actionType}
                onChange={(e) => setForm((p) => ({ ...p, actionType: e.target.value, actionTarget: '' }))}
              >
                <option value="none">Solo abrir la app</option>
                <option value="routine">Abrir rutina específica</option>
                <option value="exercise">Abrir ejercicio específico</option>
                <option value="workouts">Ir a pestaña Rutinas</option>
                <option value="exercises">Ir a catálogo Ejercicios</option>
                <option value="progress">Ir a Medidas</option>
                <option value="settings">Ir a Ajustes</option>
                <option value="url">Abrir enlace externo</option>
              </select>
            </div>
          </div>

          {form.actionType === 'routine' && (
            <div className="form-group">
              <label className="form-label" style={{ display: 'flex', alignItems: 'center', gap: '6px' }}>
                <CalendarCheck2 size={14} color="var(--accent-cyan)" />
                Rutina destino (autocompleta título, mensaje e imagen si están vacíos)
              </label>
              <select
                className="form-select"
                value={form.actionTarget}
                onChange={(e) => handleApplyRoutinePreset(e.target.value)}
              >
                <option value="">-- Seleccionar rutina --</option>
                {routines.map((r) => (
                  <option key={r.id} value={r.id}>
                    {r.name}
                  </option>
                ))}
              </select>
            </div>
          )}

          {form.actionType === 'exercise' && (
            <div className="form-group">
              <label className="form-label" style={{ display: 'flex', alignItems: 'center', gap: '6px' }}>
                <Activity size={14} color="var(--accent-cyan)" />
                Ejercicio destino (autocompleta título, mensaje e imagen si están vacíos)
              </label>
              <select
                className="form-select"
                value={form.actionTarget}
                onChange={(e) => handleApplyExercisePreset(e.target.value)}
              >
                <option value="">-- Seleccionar ejercicio --</option>
                {exercises.map((ex) => (
                  <option key={ex.id} value={ex.id}>
                    {ex.name}
                  </option>
                ))}
              </select>
            </div>
          )}

          {form.actionType === 'url' && (
            <div className="form-group">
              <label className="form-label">URL externa *</label>
              <input
                type="url"
                className="form-input"
                placeholder="https://kynectia.maldo.uk/promo"
                value={form.actionTarget}
                onChange={(e) => setForm((p) => ({ ...p, actionTarget: e.target.value }))}
              />
            </div>
          )}

          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(260px, 1fr))', gap: '14px' }}>
            <div>
              <div className="form-group">
                <label className="form-label">Título *</label>
                <input
                  type="text"
                  maxLength={120}
                  className="form-input"
                  placeholder="Ej: ¡Nueva rutina disponible!"
                  value={form.title}
                  onChange={(e) => setForm((p) => ({ ...p, title: e.target.value }))}
                  required
                />
              </div>

              <div className="form-group">
                <label className="form-label">Mensaje *</label>
                <textarea
                  rows={4}
                  maxLength={600}
                  className="form-textarea"
                  placeholder="Ej: Entrena espalda y bíceps con la nueva rutina guiada. ¡Pruébala hoy!"
                  value={form.body}
                  onChange={(e) => setForm((p) => ({ ...p, body: e.target.value }))}
                  required
                />
              </div>
            </div>

            <div className="form-group">
              <label className="form-label">Imagen opcional (banner grande en Android)</label>
              <ImageUpload
                label="Subir o pegar URL de imagen"
                value={form.imageUrl}
                onChange={(url) => setForm((p) => ({ ...p, imageUrl: url }))}
              />
            </div>
          </div>

          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginTop: '10px', flexWrap: 'wrap', gap: '10px' }}>
            <div style={{ display: 'flex', gap: '8px', flexWrap: 'wrap', fontSize: '0.75rem', color: 'var(--text-muted)' }}>
              <span style={{ display: 'inline-flex', alignItems: 'center', gap: '4px' }}>
                <Megaphone size={13} /> Respeta las preferencias activadas por cada usuario en Ajustes.
              </span>
              <span style={{ display: 'inline-flex', alignItems: 'center', gap: '4px' }}>
                <CreditCard size={13} /> Costo FCM: \$0.
              </span>
            </div>
            <button type="submit" className="btn btn-primary" disabled={sending || !status?.configured}>
              <Send size={16} />
              <span>{sending ? 'Enviando...' : 'Enviar notificación push'}</span>
            </button>
          </div>
        </form>
      </div>

      {/* Historial */}
      <div className="table-container">
        <div
          style={{
            padding: '14px 16px',
            borderBottom: '1px solid var(--border-subtle)',
            display: 'flex',
            justifyContent: 'space-between',
            alignItems: 'center',
            gap: '12px',
            flexWrap: 'wrap',
          }}
        >
          <span style={{ fontWeight: 700, fontSize: '0.92rem' }}>
            Historial de notificaciones enviadas ({history.length})
          </span>
          {selectedIds.length > 0 && (
            <div style={{ display: 'flex', alignItems: 'center', gap: '8px' }}>
              <button
                type="button"
                className="btn btn-secondary btn-sm"
                onClick={() => setSelectedIds([])}
                disabled={deleting}
              >
                Limpiar selección
              </button>
              <button
                type="button"
                className="btn btn-danger btn-sm"
                onClick={() => setConfirmDeleteTarget({ mode: 'bulk', ids: [...selectedIds] })}
                disabled={deleting}
              >
                <Trash2 size={14} />
                <span>Eliminar seleccionadas ({selectedIds.length})</span>
              </button>
            </div>
          )}
        </div>
        <table className="custom-table">
          <thead>
            <tr>
              <th style={{ width: '40px', textAlign: 'center' }}>
                <input
                  type="checkbox"
                  checked={allSelected}
                  onChange={toggleSelectAll}
                  disabled={history.length === 0}
                  aria-label="Seleccionar todas las notificaciones"
                  style={{ width: '16px', height: '16px', cursor: history.length === 0 ? 'default' : 'pointer' }}
                />
              </th>
              <th>Fecha</th>
              <th>Notificación</th>
              <th>Categoría</th>
              <th>Audiencia</th>
              <th>Entregadas</th>
              <th>Fallidas</th>
              <th style={{ width: '68px', textAlign: 'center' }}>Acción</th>
            </tr>
          </thead>
          <tbody>
            {history.length === 0 ? (
              <tr>
                <td colSpan={8} style={{ textAlign: 'center', padding: '32px', color: 'var(--text-muted)' }}>
                  Aún no se han enviado notificaciones push.
                </td>
              </tr>
            ) : (
              history.map((item) => {
                const cat = CATEGORY_LABELS[item.category] || { label: item.category, color: 'badge-info' };
                const isSelected = selectedIds.includes(item.id);
                return (
                  <tr
                    key={item.id}
                    style={isSelected ? { background: 'rgba(239, 68, 68, 0.08)' } : undefined}
                  >
                    <td style={{ textAlign: 'center' }}>
                      <input
                        type="checkbox"
                        checked={isSelected}
                        onChange={() => toggleSelectOne(item.id)}
                        aria-label={`Seleccionar notificación ${item.title}`}
                        style={{ width: '16px', height: '16px', cursor: 'pointer' }}
                      />
                    </td>
                    <td style={{ fontSize: '0.8rem', color: 'var(--text-muted)', whiteSpace: 'nowrap' }}>
                      {new Date(item.sent_at).toLocaleString('es-EC', { timeZone: 'America/Guayaquil' })}
                    </td>
                    <td>
                      <div style={{ display: 'flex', alignItems: 'center', gap: '10px' }}>
                        {item.image_url && (
                          <img
                            src={item.image_url}
                            alt=""
                            style={{ width: '44px', height: '44px', borderRadius: '8px', objectFit: 'cover', flexShrink: 0 }}
                          />
                        )}
                        <div>
                          <div style={{ fontWeight: 600, color: '#fff', fontSize: '0.88rem' }}>{item.title}</div>
                          <div style={{ fontSize: '0.78rem', color: 'var(--text-muted)' }}>{item.body}</div>
                        </div>
                      </div>
                    </td>
                    <td>
                      <span className={`badge ${cat.color}`}>{cat.label}</span>
                    </td>
                    <td style={{ fontSize: '0.82rem' }}>
                      {item.target_segment === 'user'
                        ? item.target_user_name || item.target_user_email || `Usuario #${item.target_user_id}`
                        : SEGMENT_LABELS[item.target_segment] || item.target_segment}
                    </td>
                    <td style={{ color: '#34d399', fontWeight: 700 }}>{item.sent_count}</td>
                    <td style={{ color: item.failed_count > 0 ? '#f87171' : 'var(--text-muted)', fontWeight: 600 }}>
                      {item.failed_count}
                    </td>
                    <td style={{ textAlign: 'center' }}>
                      <button
                        type="button"
                        className="btn btn-danger btn-sm"
                        title="Eliminar notificación"
                        aria-label={`Eliminar notificación ${item.title}`}
                        onClick={() => setConfirmDeleteTarget({ mode: 'single', item })}
                        disabled={deleting}
                        style={{ padding: '6px 8px' }}
                      >
                        <Trash2 size={14} />
                      </button>
                    </td>
                  </tr>
                );
              })
            )}
          </tbody>
        </table>
      </div>

      <ConfirmDialog
        isOpen={confirmSendOpen}
        title="Confirmar envío de notificación push"
        message={`Se enviará "${form.title}" a aproximadamente ${preview?.tokensCount ?? 0} dispositivo(s) móvil(es) (${preview?.usersCount ?? 0} usuario(s)) del segmento seleccionado.`}
        confirmLabel="Enviar ahora"
        loading={sending}
        onConfirm={handleSendConfirmed}
        onCancel={() => setConfirmSendOpen(false)}
      />

      <ConfirmDialog
        isOpen={confirmDeleteTarget !== null}
        title={
          confirmDeleteTarget?.mode === 'bulk'
            ? `Eliminar ${confirmDeleteTarget.ids.length} notificaciones`
            : 'Eliminar notificación del historial'
        }
        message={
          confirmDeleteTarget?.mode === 'bulk'
            ? `¿Seguro que deseas eliminar permanentemente las ${confirmDeleteTarget.ids.length} notificaciones seleccionadas del historial? También se quitarán de la bandeja de entrada de los usuarios.`
            : confirmDeleteTarget
            ? `¿Seguro que deseas eliminar permanentemente "${confirmDeleteTarget.item.title}" del historial? También se quitará de la bandeja de entrada de los usuarios.`
            : ''
        }
        confirmLabel={confirmDeleteTarget?.mode === 'bulk' ? 'Eliminar seleccionadas' : 'Eliminar'}
        isDanger
        loading={deleting}
        onConfirm={handleConfirmDelete}
        onCancel={() => setConfirmDeleteTarget(null)}
      />
    </div>
  );
};
