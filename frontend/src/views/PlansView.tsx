import React, { useEffect, useState } from 'react';
import { apiRequest } from '../api/client';
import type { Plan, PlanFeaturesConfig } from '../types';
import { useToast } from '../context/ToastContext';
import { Modal } from '../components/Modal';
import { ConfirmDialog } from '../components/ConfirmDialog';
import {
  CreditCard,
  Plus,
  Edit2,
  Trash2,
  Power,
  RefreshCw,
  CheckCircle,
  XCircle,
  Users,
  Percent,
  Sliders,
  Film,
  BookOpen,
  ShieldCheck,
  Tv,
  Calendar,
  Layers,
  Download,
  Search,
  Repeat,
  TrendingUp,
  Timer,
  Sparkles,
  Scale,
  Bluetooth,
  Camera,
  BarChart3,
  Utensils,
  Gamepad2,
  Music,
  Headphones,
  Palette,
  Ban,
  LifeBuoy,
  Bell,
  ChevronDown,
  ChevronUp,
} from 'lucide-react';

type BooleanFeatureKey = {
  [K in keyof PlanFeaturesConfig]: PlanFeaturesConfig[K] extends boolean ? K : never;
}[keyof PlanFeaturesConfig];

interface FeatureMeta {
  key: BooleanFeatureKey;
  label: string;
  desc: string;
  icon: React.ReactNode;
}

interface FeatureCategory {
  id: string;
  title: string;
  subtitle: string;
  features: FeatureMeta[];
}

const FEATURE_CATEGORIES: FeatureCategory[] = [
  {
    id: 'content',
    title: 'Contenido y Guía de Ejercicios',
    subtitle: 'Controla qué información educativa y visual puede consultar el atleta.',
    features: [
      { key: 'allowVideoPlayback', label: 'Videos demostrativos', desc: 'Reproducción de videos en ejercicios y sesiones', icon: <Film size={15} color="var(--accent-cyan)" /> },
      { key: 'allowHdOfflineMedia', label: 'Caché / descarga offline', desc: 'Guardar videos e imágenes para entrenar sin internet', icon: <Download size={15} color="var(--accent-cyan)" /> },
      { key: 'allowInstructions', label: 'Instrucciones paso a paso', desc: 'Guía detallada de ejecución técnica por ejercicio', icon: <BookOpen size={15} color="var(--accent-cyan)" /> },
      { key: 'allowSafetyRecommendations', label: 'Recomendaciones y seguridad', desc: 'Tips posturales, respiración y prevención de lesiones', icon: <ShieldCheck size={15} color="var(--accent-orange)" /> },
      { key: 'allowExerciseCatalogFilter', label: 'Filtros avanzados de catálogo', desc: 'Buscar por músculo, implemento y coincidencia ES/EN', icon: <Search size={15} color="var(--accent-cyan)" /> },
    ],
  },
  {
    id: 'training',
    title: 'Rutinas y Entrenamiento',
    subtitle: 'Herramientas de planificación, sobrecarga progresiva e inteligencia artificial.',
    features: [
      { key: 'allowCustomRoutines', label: 'Crear rutinas propias', desc: 'Armar, editar y reordenar Mis Rutinas', icon: <Layers size={15} color="var(--accent-cyan)" /> },
      { key: 'allowCyclicRoutines', label: 'Rutinas cíclicas automáticas', desc: 'Sugerencia automática de la siguiente rutina al terminar', icon: <Repeat size={15} color="var(--accent-green)" /> },
      { key: 'allowProgressiveOverload', label: 'Sobrecarga progresiva', desc: 'Ver cargas/reps anteriores para superar marcas', icon: <TrendingUp size={15} color="var(--accent-orange)" /> },
      { key: 'allowRestTimerCustomization', label: 'Temporizador personalizable', desc: 'Ajustar descansos y saltar descanso al entrenar', icon: <Timer size={15} color="var(--accent-cyan)" /> },
      { key: 'allowAiRoutineSuggestions', label: 'Sugerencias con IA (Gemini)', desc: 'Generación inteligente de rutinas según objetivo', icon: <Sparkles size={15} color="#c084fc" /> },
    ],
  },
  {
    id: 'progress',
    title: 'Progreso Corporal y Salud',
    subtitle: 'Seguimiento físico, báscula Bluetooth, fotografías y nutrición.',
    features: [
      { key: 'allowWorkoutHistory', label: 'Historial y calendario', desc: 'Consulta y filtrado por fecha de sesiones pasadas', icon: <Calendar size={15} color="var(--accent-cyan)" /> },
      { key: 'allowBodyMeasurements', label: 'Registro de peso y medidas', desc: 'Guardar peso manual, % grasa y perímetros corporales', icon: <Scale size={15} color="var(--accent-green)" /> },
      { key: 'allowBleScale', label: 'Báscula Bluetooth (BLE)', desc: 'Emparejamiento y pesaje automático por BLE', icon: <Bluetooth size={15} color="#60a5fa" /> },
      { key: 'allowProgressPhotos', label: 'Fotos de progreso', desc: 'Captura con cámara (frontal/lateral izq./lateral der./espalda) en móvil', icon: <Camera size={15} color="var(--accent-orange)" /> },
      { key: 'allowBodyProgressCharts', label: 'Gráficas de evolución', desc: 'Tendencias visuales de peso y estadísticas avanzadas', icon: <BarChart3 size={15} color="var(--accent-green)" /> },
      { key: 'allowNutritionModule', label: 'Módulo de Alimentación', desc: 'Acceso al apartado de nutrición y planes alimenticios', icon: <Utensils size={15} color="#fbbf24" /> },
      { key: 'allowReminders', label: 'Recordatorios y alarmas', desc: 'Alarmas exactas de pesaje, agua, comidas y rutinas (Móvil/TV)', icon: <Bell size={15} color="var(--accent-cyan)" /> },
    ],
  },
  {
    id: 'experience',
    title: 'TV, Música y Experiencia',
    subtitle: 'Conectividad multipantalla, multimedia, personalización y soporte.',
    features: [
      { key: 'allowTvMonitor', label: 'Modo Monitor Android TV', desc: 'Vincular y sincronizar entrenamiento en tiempo real', icon: <Tv size={15} color="var(--accent-cyan)" /> },
      { key: 'allowTvRemoteMapping', label: 'Mapeo de control remoto TV', desc: 'Asignar teclas personalizadas de volumen y modales', icon: <Gamepad2 size={15} color="var(--accent-cyan)" /> },
      { key: 'allowMusicPlayer', label: 'Reproductor multimedia', desc: 'Controles básicos de música y volumen durante la sesión', icon: <Music size={15} color="var(--accent-green)" /> },
      { key: 'allowSpotifyIntegration', label: 'API de Spotify', desc: 'Control avanzado con carátula y pista en vivo desde Spotify', icon: <Headphones size={15} color="#1db954" /> },
      { key: 'allowCustomThemes', label: 'Temas y apariencia', desc: 'Modo claro/oscuro y temas visuales personalizados', icon: <Palette size={15} color="#f472b6" /> },
      { key: 'allowAdFreeExperience', label: 'Sin publicidad', desc: 'Oculta banners y anuncios promocionales en las apps', icon: <Ban size={15} color="var(--accent-green)" /> },
      { key: 'allowPrioritySupport', label: 'Soporte prioritario', desc: 'Atención directa y preferencial para el atleta', icon: <LifeBuoy size={15} color="#38bdf8" /> },
    ],
  },
];

const ALL_FEATURE_ITEMS: FeatureMeta[] = FEATURE_CATEGORIES.flatMap((c) => c.features);
const TOTAL_BOOLEAN_FEATURES = ALL_FEATURE_ITEMS.length;

const DEFAULT_FEATURES: PlanFeaturesConfig = {
  allowVideoPlayback: true,
  allowHdOfflineMedia: true,
  allowInstructions: true,
  allowSafetyRecommendations: true,
  allowExerciseCatalogFilter: true,
  allowCustomRoutines: true,
  allowCyclicRoutines: true,
  allowProgressiveOverload: true,
  allowRestTimerCustomization: true,
  allowAiRoutineSuggestions: false,
  allowWorkoutHistory: true,
  allowBodyMeasurements: true,
  allowBleScale: true,
  allowProgressPhotos: true,
  allowBodyProgressCharts: true,
  allowNutritionModule: true,
  allowReminders: true,
  allowTvMonitor: true,
  allowTvRemoteMapping: true,
  allowMusicPlayer: true,
  allowSpotifyIntegration: false,
  allowCustomThemes: true,
  allowAdFreeExperience: true,
  allowPrioritySupport: false,
  maxCustomRoutines: null,
  maxWeeklyWorkouts: null,
  maxBodyMeasurementsPerMonth: null,
  maxProgressPhotosPerMonth: null,
  maxTvDevices: null,
  maxReminders: null,
};

const PLAN_PRESETS: Record<'free' | 'pro' | 'vip', PlanFeaturesConfig> = {
  free: {
    allowVideoPlayback: false,
    allowHdOfflineMedia: false,
    allowInstructions: true,
    allowSafetyRecommendations: false,
    allowExerciseCatalogFilter: true,
    allowCustomRoutines: true,
    allowCyclicRoutines: false,
    allowProgressiveOverload: false,
    allowRestTimerCustomization: true,
    allowAiRoutineSuggestions: false,
    allowWorkoutHistory: true,
    allowBodyMeasurements: true,
    allowBleScale: false,
    allowProgressPhotos: false,
    allowBodyProgressCharts: false,
    allowNutritionModule: false,
    allowReminders: true,
    allowTvMonitor: true,
    allowTvRemoteMapping: false,
    allowMusicPlayer: true,
    allowSpotifyIntegration: false,
    allowCustomThemes: false,
    allowAdFreeExperience: false,
    allowPrioritySupport: false,
    maxCustomRoutines: 2,
    maxWeeklyWorkouts: 3,
    maxBodyMeasurementsPerMonth: 4,
    maxProgressPhotosPerMonth: 0,
    maxTvDevices: 1,
    maxReminders: 3,
  },
  pro: {
    allowVideoPlayback: true,
    allowHdOfflineMedia: true,
    allowInstructions: true,
    allowSafetyRecommendations: true,
    allowExerciseCatalogFilter: true,
    allowCustomRoutines: true,
    allowCyclicRoutines: true,
    allowProgressiveOverload: true,
    allowRestTimerCustomization: true,
    allowAiRoutineSuggestions: false,
    allowWorkoutHistory: true,
    allowBodyMeasurements: true,
    allowBleScale: true,
    allowProgressPhotos: true,
    allowBodyProgressCharts: true,
    allowNutritionModule: true,
    allowReminders: true,
    allowTvMonitor: true,
    allowTvRemoteMapping: true,
    allowMusicPlayer: true,
    allowSpotifyIntegration: false,
    allowCustomThemes: true,
    allowAdFreeExperience: true,
    allowPrioritySupport: false,
    maxCustomRoutines: 10,
    maxWeeklyWorkouts: null,
    maxBodyMeasurementsPerMonth: 30,
    maxProgressPhotosPerMonth: 12,
    maxTvDevices: 2,
    maxReminders: 15,
  },
  vip: {
    allowVideoPlayback: true,
    allowHdOfflineMedia: true,
    allowInstructions: true,
    allowSafetyRecommendations: true,
    allowExerciseCatalogFilter: true,
    allowCustomRoutines: true,
    allowCyclicRoutines: true,
    allowProgressiveOverload: true,
    allowRestTimerCustomization: true,
    allowAiRoutineSuggestions: true,
    allowWorkoutHistory: true,
    allowBodyMeasurements: true,
    allowBleScale: true,
    allowProgressPhotos: true,
    allowBodyProgressCharts: true,
    allowNutritionModule: true,
    allowReminders: true,
    allowTvMonitor: true,
    allowTvRemoteMapping: true,
    allowMusicPlayer: true,
    allowSpotifyIntegration: true,
    allowCustomThemes: true,
    allowAdFreeExperience: true,
    allowPrioritySupport: true,
    maxCustomRoutines: null,
    maxWeeklyWorkouts: null,
    maxBodyMeasurementsPerMonth: null,
    maxProgressPhotosPerMonth: null,
    maxTvDevices: null,
    maxReminders: null,
  },
};

export const PlansView: React.FC = () => {
  const { showToast } = useToast();

  const [plans, setPlans] = useState<Plan[]>([]);
  const [subscriptions, setSubscriptions] = useState<any[]>([]);
  const [activeTab, setActiveTab] = useState<'plans' | 'subscriptions'>('plans');
  const [loading, setLoading] = useState(true);

  // Modales
  const [isFormOpen, setIsFormOpen] = useState(false);
  const [editingPlan, setEditingPlan] = useState<Plan | null>(null);
  const [deletePlan, setDeletePlan] = useState<Plan | null>(null);
  const [actionLoading, setActionLoading] = useState(false);

  // Form State
  const [formData, setFormData] = useState({
    name: '',
    description: '',
    billingCycle: 'monthly' as Plan['billing_cycle'],
    price: 14.99,
    currency: 'USD',
    benefitsText: 'Acceso a catálogo completo\nRutinas ilimitadas\nSoporte prioritario',
    discountPercent: 0,
    isActive: true,
    featuresConfig: { ...DEFAULT_FEATURES } as PlanFeaturesConfig,
  });
  const [assigningUserId, setAssigningUserId] = useState<number | null>(null);
  const [expandedPlanIds, setExpandedPlanIds] = useState<number[]>([]);

  // Filtros de Suscripciones de Atletas
  const [subSearch, setSubSearch] = useState('');
  const [subStatusFilter, setSubStatusFilter] = useState('all');
  const [subDateField, setSubDateField] = useState<'end_date' | 'start_date' | 'created_at'>('end_date');
  const [subDateFrom, setSubDateFrom] = useState('');
  const [subDateTo, setSubDateTo] = useState('');

  // Modal de Edición manual de Suscripción
  const [editingSub, setEditingSub] = useState<any | null>(null);
  const [subFormData, setSubFormData] = useState({
    planId: 1,
    startDate: '',
    endDate: '',
    status: 'active' as 'active' | 'expired' | 'canceled',
    notes: '',
  });
  const [savingSub, setSavingSub] = useState(false);

  const toggleExpandPlan = (id: number) => {
    setExpandedPlanIds((prev) => (prev.includes(id) ? prev.filter((x) => x !== id) : [...prev, id]));
  };

  const applyCategoryToggle = (cat: FeatureCategory, value: boolean) => {
    setFormData((prev) => {
      const next = { ...prev.featuresConfig };
      for (const f of cat.features) {
        next[f.key] = value;
      }
      return { ...prev, featuresConfig: next };
    });
  };

  const fetchPlans = async () => {
    setLoading(true);
    try {
      const res = await apiRequest<Plan[]>('/plans');
      setPlans(res.data);
    } catch (err: any) {
      showToast('error', err.message || 'Error al obtener planes comerciales.');
    } finally {
      setLoading(false);
    }
  };

  const fetchSubscriptions = async () => {
    setLoading(true);
    try {
      const params: Record<string, any> = { limit: 100 };
      if (subSearch.trim()) params.search = subSearch.trim();
      if (subStatusFilter !== 'all') params.status = subStatusFilter;
      if (subDateFrom) {
        params.dateField = subDateField;
        params.dateFrom = subDateFrom;
      }
      if (subDateTo) {
        params.dateField = subDateField;
        params.dateTo = subDateTo;
      }
      const [subsRes, plansRes] = await Promise.all([
        apiRequest<any[]>('/plans/subscriptions', { params }),
        apiRequest<Plan[]>('/plans'),
      ]);
      setSubscriptions(subsRes.data);
      setPlans(plansRes.data);
    } catch (err: any) {
      showToast('error', err.message || 'Error al obtener suscripciones de usuarios.');
    } finally {
      setLoading(false);
    }
  };

  const handleOpenEditSub = (sub: any) => {
    const toDateInput = (iso?: string) => {
      if (!iso) return '';
      const d = new Date(iso);
      if (Number.isNaN(d.getTime())) return '';
      return new Intl.DateTimeFormat('en-CA', {
        timeZone: 'America/Guayaquil',
        year: 'numeric',
        month: '2-digit',
        day: '2-digit',
      }).format(d);
    };
    setEditingSub(sub);
    setSubFormData({
      planId: Number(sub.plan_id),
      startDate: toDateInput(sub.start_date),
      endDate: toDateInput(sub.end_date),
      status: sub.status === 'active' || sub.status === 'canceled' || sub.status === 'expired' ? sub.status : 'active',
      notes: sub.notes || '',
    });
  };

  const handleSaveSubscription = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!editingSub) return;
    if (!subFormData.startDate || !subFormData.endDate) {
      showToast('error', 'Debes indicar fecha de inicio y de vencimiento.');
      return;
    }
    if (subFormData.endDate < subFormData.startDate) {
      showToast('error', 'La fecha de vencimiento no puede ser anterior a la fecha de inicio.');
      return;
    }
    const nowEc = new Date(new Date().toLocaleString('en-US', { timeZone: 'America/Guayaquil' }));
    const todayStr = `${nowEc.getFullYear()}-${String(nowEc.getMonth() + 1).padStart(2, '0')}-${String(nowEc.getDate()).padStart(2, '0')}`;
    if (subFormData.status === 'active' && subFormData.endDate < todayStr) {
      showToast('error', 'No puedes dejar la suscripción como Activa con una fecha de vencimiento pasada. Actualiza la fecha o selecciona Expirada.');
      return;
    }
    setSavingSub(true);
    try {
      const res = await apiRequest(`/plans/subscriptions/${editingSub.id}`, {
        method: 'PUT',
        body: {
          planId: subFormData.planId,
          startDate: `${subFormData.startDate}T00:00:00-05:00`,
          endDate: `${subFormData.endDate}T23:59:59-05:00`,
          status: subFormData.status,
          notes: subFormData.notes.trim() || null,
        },
      });
      showToast('success', res.message || 'Suscripción actualizada correctamente.');
      setEditingSub(null);
      fetchSubscriptions();
    } catch (err: any) {
      showToast('error', err.message || 'Error al actualizar suscripción.');
    } finally {
      setSavingSub(false);
    }
  };

  useEffect(() => {
    if (activeTab === 'subscriptions') {
      fetchSubscriptions();
    }
  }, [subSearch, subStatusFilter, subDateField, subDateFrom, subDateTo]);

  const handleAssignUserPlan = async (userId: number, planId: number) => {
    setAssigningUserId(userId);
    try {
      const res = await apiRequest('/plans/subscriptions/assign', {
        method: 'POST',
        body: { userId, planId },
      });
      showToast('success', res.message || 'Plan actualizado para el atleta.');
      fetchSubscriptions();
    } catch (err: any) {
      showToast('error', err.message || 'Error al cambiar el plan del atleta.');
    } finally {
      setAssigningUserId(null);
    }
  };

  useEffect(() => {
    if (activeTab === 'plans') {
      fetchPlans();
    } else {
      fetchSubscriptions();
    }
  }, [activeTab]);

  const handleOpenCreate = () => {
    setEditingPlan(null);
    setFormData({
      name: '',
      description: '',
      billingCycle: 'monthly',
      price: 19.99,
      currency: 'USD',
      benefitsText: 'Catálogo ilimitado de ejercicios\nRutinas personalizadas\nSoporte por chat',
      discountPercent: 0,
      isActive: true,
      featuresConfig: { ...DEFAULT_FEATURES },
    });
    setIsFormOpen(true);
  };

  const handleOpenEdit = (plan: Plan) => {
    setEditingPlan(plan);
    const benefitsList = Array.isArray(plan.benefits) ? plan.benefits : [];
    const fc = plan.features_config ? { ...DEFAULT_FEATURES, ...plan.features_config } : { ...DEFAULT_FEATURES };
    setFormData({
      name: plan.name,
      description: plan.description || '',
      billingCycle: plan.billing_cycle,
      price: parseFloat(String(plan.price)),
      currency: plan.currency,
      benefitsText: benefitsList.join('\n'),
      discountPercent: parseFloat(String(plan.discount_percent || 0)),
      isActive: plan.is_active,
      featuresConfig: fc,
    });
    setIsFormOpen(true);
  };

  const handleSave = async (e: React.FormEvent) => {
    e.preventDefault();
    setActionLoading(true);
    try {
      const benefits = formData.benefitsText
        .split('\n')
        .map((b) => b.trim())
        .filter((b) => b.length > 0);

      const payload = {
        name: formData.name,
        description: formData.description,
        billingCycle: formData.billingCycle,
        price: formData.price,
        currency: formData.currency,
        benefits,
        featuresConfig: formData.featuresConfig,
        discountPercent: formData.discountPercent,
        isActive: formData.isActive,
      };

      if (editingPlan) {
        await apiRequest(`/plans/${editingPlan.id}`, { method: 'PUT', body: payload });
        showToast('success', 'Plan comercial actualizado.');
      } else {
        await apiRequest('/plans', { method: 'POST', body: payload });
        showToast('success', 'Nuevo plan creado exitosamente.');
      }
      setIsFormOpen(false);
      fetchPlans();
    } catch (err: any) {
      showToast('error', err.message || 'Error al guardar plan comercial.');
    } finally {
      setActionLoading(false);
    }
  };

  const handleToggleActive = async (plan: Plan) => {
    try {
      await apiRequest(`/plans/${plan.id}/toggle-active`, {
        method: 'PATCH',
        body: { isActive: !plan.is_active },
      });
      showToast('success', `Plan ${!plan.is_active ? 'activado' : 'desactivado'}.`);
      fetchPlans();
    } catch (err: any) {
      showToast('error', err.message || 'Error al actualizar estado del plan.');
    }
  };

  const handleDelete = async () => {
    if (!deletePlan) return;
    setActionLoading(true);
    try {
      await apiRequest(`/plans/${deletePlan.id}`, { method: 'DELETE' });
      showToast('success', 'Plan comercial eliminado (soft-delete).');
      setDeletePlan(null);
      fetchPlans();
    } catch (err: any) {
      showToast('error', err.message || 'Error al eliminar el plan.');
    } finally {
      setActionLoading(false);
    }
  };

  return (
    <div className="page-container">
      {/* Encabezado */}
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '20px', flexWrap: 'wrap', gap: '12px' }}>
        <p style={{ color: 'var(--text-secondary)', fontSize: '0.85rem', margin: 0 }}>
          Gestión comercial de membresías de Kynectia y seguimiento de atletas suscritos.
        </p>
        <div style={{ display: 'flex', gap: '10px' }}>
          <div style={{ display: 'flex', background: 'rgba(255, 255, 255, 0.05)', borderRadius: '8px', padding: '4px' }}>
            <button
              onClick={() => setActiveTab('plans')}
              className={`btn btn-sm ${activeTab === 'plans' ? 'btn-primary' : 'btn-secondary'}`}
              style={{ border: 'none' }}
            >
              Oferta Comercial ({plans.length})
            </button>
            <button
              onClick={() => setActiveTab('subscriptions')}
              className={`btn btn-sm ${activeTab === 'subscriptions' ? 'btn-primary' : 'btn-secondary'}`}
              style={{ border: 'none' }}
            >
              Suscripciones de Atletas
            </button>
          </div>
          {activeTab === 'plans' && (
            <button onClick={handleOpenCreate} className="btn btn-primary">
              <Plus size={18} />
              <span>Nuevo Plan</span>
            </button>
          )}
        </div>
      </div>

      {activeTab === 'plans' ? (
        /* Vista de Cards de Planes Comerciales */
        loading ? (
          <div style={{ textAlign: 'center', padding: '60px', color: 'var(--text-muted)' }}>
            <RefreshCw size={28} className="spin-animation" style={{ color: 'var(--accent-cyan)', marginBottom: '12px' }} />
            <p>Cargando planes comerciales...</p>
          </div>
        ) : plans.length === 0 ? (
          <div className="empty-state">
            <CreditCard size={48} className="empty-state-icon" />
            <h4 className="empty-state-title">No hay planes registrados</h4>
            <p className="empty-state-desc">Configura el primer plan mensual, trimestral o gratuito para los atletas.</p>
          </div>
        ) : (
          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(320px, 1fr))', gap: '24px' }}>
            {plans.map((p) => {
              const benefitsList = Array.isArray(p.benefits) ? p.benefits : [];
              return (
                <div
                  key={p.id}
                  className="card"
                  style={{
                    display: 'flex',
                    flexDirection: 'column',
                    justifyContent: 'space-between',
                    border: p.is_active ? '1px solid rgba(0, 242, 254, 0.25)' : '1px solid var(--border-subtle)',
                    position: 'relative',
                  }}
                >
                  {parseFloat(String(p.discount_percent)) > 0 && (
                    <div
                      style={{
                        position: 'absolute',
                        top: '16px',
                        right: '16px',
                        display: 'flex',
                        alignItems: 'center',
                        gap: '4px',
                        background: 'rgba(239, 68, 68, 0.2)',
                        color: '#f87171',
                        border: '1px solid rgba(239, 68, 68, 0.4)',
                        padding: '4px 8px',
                        borderRadius: '6px',
                        fontSize: '0.72rem',
                        fontWeight: 700,
                      }}
                    >
                      <Percent size={12} /> {p.discount_percent}% OFF
                    </div>
                  )}

                  <div>
                    <span
                      style={{
                        fontSize: '0.72rem',
                        fontWeight: 700,
                        textTransform: 'uppercase',
                        color: 'var(--accent-cyan)',
                        letterSpacing: '0.05em',
                      }}
                    >
                      Ciclo: {p.billing_cycle === 'monthly' ? 'Mensual' : p.billing_cycle === 'quarterly' ? 'Trimestral' : p.billing_cycle === 'biannual' ? 'Semestral' : p.billing_cycle === 'annual' ? 'Anual' : 'Gratuito'}
                    </span>
                    <h3 style={{ fontSize: '1.4rem', fontWeight: 700, color: '#ffffff', marginTop: '4px' }}>
                      {p.name}
                    </h3>
                    <p style={{ color: 'var(--text-secondary)', fontSize: '0.85rem', marginTop: '6px', minHeight: '40px' }}>
                      {p.description || 'Sin descripción.'}
                    </p>

                    <div style={{ margin: '20px 0', display: 'flex', alignItems: 'baseline', gap: '6px' }}>
                      <span style={{ fontSize: '2.2rem', fontWeight: 800, color: '#ffffff' }}>
                        ${parseFloat(String(p.price)).toFixed(2)}
                      </span>
                      <span style={{ color: 'var(--text-muted)', fontSize: '0.85rem' }}>
                        {p.currency} / {p.billing_cycle === 'free' ? 'gratis' : p.billing_cycle === 'monthly' ? 'mes' : p.billing_cycle === 'quarterly' ? 'trimestre' : p.billing_cycle === 'biannual' ? 'semestre' : 'año'}
                      </span>
                    </div>

                    <div style={{ borderTop: '1px solid var(--border-subtle)', paddingTop: '14px', marginBottom: '16px' }}>
                      {(() => {
                        const fc = { ...DEFAULT_FEATURES, ...(p.features_config || {}) };
                        const activeCount = ALL_FEATURE_ITEMS.filter((f) => fc[f.key]).length;
                        const isExpanded = expandedPlanIds.includes(p.id);
                        const previewItems = isExpanded ? ALL_FEATURE_ITEMS : ALL_FEATURE_ITEMS.slice(0, 8);
                        const pct = Math.round((activeCount / TOTAL_BOOLEAN_FEATURES) * 100);
                        return (
                          <>
                            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '6px' }}>
                              <p style={{ fontSize: '0.75rem', fontWeight: 700, color: 'var(--accent-cyan)', textTransform: 'uppercase', margin: 0, display: 'flex', alignItems: 'center', gap: '6px' }}>
                                <Sliders size={13} /> Características activas
                              </p>
                              <span style={{ fontSize: '0.75rem', fontWeight: 700, color: 'var(--accent-green)' }}>
                                {activeCount} / {TOTAL_BOOLEAN_FEATURES}
                              </span>
                            </div>
                            <div style={{ width: '100%', height: '5px', borderRadius: '99px', background: 'rgba(255,255,255,0.08)', marginBottom: '10px', overflow: 'hidden' }}>
                              <div style={{ width: `${pct}%`, height: '100%', background: 'linear-gradient(90deg, var(--accent-cyan), var(--accent-green))' }} />
                            </div>

                            <div style={{ display: 'grid', gridTemplateColumns: '1fr', gap: '5px', marginBottom: '8px' }}>
                              {previewItems.map((item) => {
                                const on = Boolean(fc[item.key]);
                                return (
                                  <div key={item.key} style={{ display: 'flex', alignItems: 'center', gap: '8px', fontSize: '0.79rem', color: on ? 'var(--text-secondary)' : 'var(--text-muted)' }}>
                                    {on ? (
                                      <CheckCircle size={13} color="var(--accent-green)" style={{ flexShrink: 0 }} />
                                    ) : (
                                      <XCircle size={13} color="#ef4444" style={{ flexShrink: 0 }} />
                                    )}
                                    <span style={{ textDecoration: on ? 'none' : 'line-through', opacity: on ? 1 : 0.65 }}>
                                      {item.label}
                                    </span>
                                  </div>
                                );
                              })}
                            </div>

                            <button
                              type="button"
                              onClick={() => toggleExpandPlan(p.id)}
                              className="btn btn-secondary btn-sm"
                              style={{ width: '100%', justifyContent: 'center', gap: '6px', fontSize: '0.74rem', marginBottom: '10px' }}
                            >
                              {isExpanded ? <ChevronUp size={13} /> : <ChevronDown size={13} />}
                              {isExpanded ? 'Mostrar resumen' : `Ver las ${TOTAL_BOOLEAN_FEATURES} características`}
                            </button>

                            <div style={{ display: 'flex', flexWrap: 'wrap', gap: '6px', marginBottom: '8px' }}>
                              <span className="badge badge-info" style={{ fontSize: '0.68rem' }}>
                                Entrenos/sem: {fc.maxWeeklyWorkouts ?? '∞'}
                              </span>
                              <span className="badge badge-info" style={{ fontSize: '0.68rem' }}>
                                Rutinas: {fc.allowCustomRoutines ? (fc.maxCustomRoutines ?? '∞') : 'No'}
                              </span>
                              <span className="badge badge-info" style={{ fontSize: '0.68rem' }}>
                                Medidas/mes: {fc.allowBodyMeasurements ? (fc.maxBodyMeasurementsPerMonth ?? '∞') : 'No'}
                              </span>
                              <span className="badge badge-info" style={{ fontSize: '0.68rem' }}>
                                Fotos/mes: {fc.allowProgressPhotos ? (fc.maxProgressPhotosPerMonth ?? '∞') : 'No'}
                              </span>
                              <span className="badge badge-info" style={{ fontSize: '0.68rem' }}>
                                TVs: {fc.allowTvMonitor ? (fc.maxTvDevices ?? '∞') : 'No'}
                              </span>
                            </div>
                          </>
                        );
                      })()}

                      {benefitsList.length > 0 && (
                        <>
                          <p style={{ fontSize: '0.72rem', fontWeight: 700, color: 'var(--text-muted)', textTransform: 'uppercase', marginBottom: '6px', marginTop: '10px' }}>
                            Beneficios Comerciales:
                          </p>
                          <ul style={{ listStyle: 'none', display: 'flex', flexDirection: 'column', gap: '5px' }}>
                            {benefitsList.map((b, i) => (
                              <li key={i} style={{ display: 'flex', alignItems: 'center', gap: '8px', fontSize: '0.8rem', color: 'var(--text-secondary)' }}>
                                <CheckCircle size={13} color="var(--accent-cyan)" />
                                <span>{b}</span>
                              </li>
                            ))}
                          </ul>
                        </>
                      )}
                    </div>
                  </div>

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
                      <span style={{ fontSize: '0.78rem', color: 'var(--text-muted)', display: 'flex', alignItems: 'center', gap: '6px' }}>
                        <Users size={13} color="var(--accent-cyan)" /> Suscripciones activas:
                      </span>
                      <span style={{ fontWeight: 700, color: 'var(--accent-cyan)' }}>
                        {p.active_subscriptions_count || 0}
                      </span>
                    </div>

                    <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
                      <span className={`badge ${p.is_active ? 'badge-success' : 'badge-danger'}`}>
                        {p.is_active ? 'Activo' : 'Inactivo'}
                      </span>

                      <div style={{ display: 'flex', gap: '6px' }}>
                        <button
                          onClick={() => handleOpenEdit(p)}
                          className="btn btn-secondary btn-sm"
                          title="Editar características o precio"
                        >
                          <Edit2 size={14} />
                        </button>
                        <button
                          onClick={() => handleToggleActive(p)}
                          className="btn btn-secondary btn-sm"
                          title={p.is_active ? 'Desactivar plan' : 'Activar plan'}
                          style={{ color: p.is_active ? '#f59e0b' : '#10b981' }}
                        >
                          <Power size={14} />
                        </button>
                        <button
                          onClick={() => setDeletePlan(p)}
                          className="btn btn-danger btn-sm"
                          title="Eliminar plan"
                        >
                          <Trash2 size={14} />
                        </button>
                      </div>
                    </div>
                  </div>
                </div>
              );
            })}
          </div>
        )
      ) : (
        /* Tabla y Filtros de Suscripciones de Atletas */
        <div>
          <div className="card" style={{ marginBottom: '16px', padding: '14px 16px' }}>
            <div style={{ display: 'flex', gap: '10px', flexWrap: 'wrap', alignItems: 'center' }}>
              <div style={{ position: 'relative', flex: '1 1 230px' }}>
                <Search size={15} style={{ position: 'absolute', left: '11px', top: '50%', transform: 'translateY(-50%)', color: 'var(--text-muted)' }} />
                <input
                  type="text"
                  className="form-input"
                  placeholder="Buscar por nombre o correo..."
                  value={subSearch}
                  onChange={(e) => setSubSearch(e.target.value)}
                  style={{ paddingLeft: '34px' }}
                />
              </div>

              <select
                className="form-select"
                value={subStatusFilter}
                onChange={(e) => setSubStatusFilter(e.target.value)}
                style={{ width: '155px' }}
              >
                <option value="all">Todos los estados</option>
                <option value="active">Activa</option>
                <option value="expired">Expirada</option>
                <option value="canceled">Cancelada</option>
              </select>

              <select
                className="form-select"
                value={subDateField}
                onChange={(e) => setSubDateField(e.target.value as any)}
                style={{ width: '175px' }}
              >
                <option value="end_date">Fecha de vencimiento</option>
                <option value="start_date">Fecha de inicio</option>
                <option value="created_at">Fecha de registro</option>
              </select>

              <input
                type="date"
                className="form-input"
                title="Desde"
                value={subDateFrom}
                onChange={(e) => setSubDateFrom(e.target.value)}
                style={{ width: '150px' }}
              />
              <input
                type="date"
                className="form-input"
                title="Hasta"
                value={subDateTo}
                onChange={(e) => setSubDateTo(e.target.value)}
                style={{ width: '150px' }}
              />

              {(subSearch || subStatusFilter !== 'all' || subDateFrom || subDateTo) && (
                <button
                  type="button"
                  className="btn btn-secondary btn-sm"
                  onClick={() => {
                    setSubSearch('');
                    setSubStatusFilter('all');
                    setSubDateFrom('');
                    setSubDateTo('');
                  }}
                >
                  Limpiar
                </button>
              )}

              <button
                type="button"
                className="btn btn-secondary btn-sm"
                onClick={fetchSubscriptions}
                title="Recargar suscripciones"
              >
                <RefreshCw size={15} className={loading ? 'spin-animation' : ''} />
              </button>
            </div>
          </div>

          <div className="table-container">
            <table className="custom-table">
              <thead>
                <tr>
                  <th>Atleta</th>
                  <th>Plan Contratado</th>
                  <th>Ciclo</th>
                  <th>Monto</th>
                  <th>Vigencia</th>
                  <th>Estado</th>
                  <th>Cambiar Plan</th>
                  <th style={{ textAlign: 'right' }}>Editar</th>
                </tr>
              </thead>
              <tbody>
                {subscriptions.length === 0 ? (
                  <tr>
                    <td colSpan={8} style={{ textAlign: 'center', padding: '40px', color: 'var(--text-muted)' }}>
                      No hay registros de suscripciones con los filtros aplicados.
                    </td>
                  </tr>
                ) : (
                  subscriptions.map((s) => (
                    <tr key={s.id}>
                      <td>
                        <p style={{ fontWeight: 600, color: '#ffffff', margin: 0 }}>{s.user_name}</p>
                        <span style={{ fontSize: '0.75rem', color: 'var(--text-muted)' }}>{s.user_email}</span>
                      </td>
                      <td>
                        <span className="badge badge-info">{s.plan_name}</span>
                      </td>
                      <td>
                        {s.billing_cycle === 'monthly' ? 'Mensual' : s.billing_cycle === 'annual' ? 'Anual' : s.billing_cycle === 'lifetime' ? 'Vitalicio' : s.billing_cycle === 'free' ? 'Gratuito' : s.billing_cycle}
                      </td>
                      <td>
                        <strong style={{ color: '#ffffff' }}>${parseFloat(s.price_paid).toFixed(2)}</strong> {s.currency}
                      </td>
                      <td style={{ fontSize: '0.82rem', color: 'var(--text-muted)' }}>
                        <div>
                          {new Date(s.start_date).toLocaleDateString('es-EC', { timeZone: 'America/Guayaquil' })} — {new Date(s.end_date).toLocaleDateString('es-EC', { timeZone: 'America/Guayaquil' })}
                        </div>
                        {s.status === 'active' && typeof s.days_remaining === 'number' && (
                          <div
                            style={{
                              fontSize: '0.72rem',
                              marginTop: '2px',
                              color: s.days_remaining < 0 ? '#f87171' : s.days_remaining <= 7 ? '#fbbf24' : '#34d399',
                            }}
                          >
                            {s.days_remaining < 0
                              ? `Venció hace ${Math.abs(s.days_remaining)} día(s)`
                              : s.days_remaining === 0
                              ? 'Vence hoy'
                              : `Vence en ${s.days_remaining} día(s)`}
                          </div>
                        )}
                      </td>
                      <td>
                        <span className={`badge ${s.status === 'active' ? 'badge-success' : s.status === 'canceled' ? 'badge-danger' : 'badge-warning'}`}>
                          {s.status === 'active' ? 'Activa' : s.status === 'canceled' ? 'Cancelada' : s.status === 'expired' ? 'Expirada' : s.status}
                        </span>
                      </td>
                      <td>
                        <select
                          className="form-select"
                          style={{ minWidth: '170px', padding: '6px 10px', fontSize: '0.8rem' }}
                          value={s.plan_id}
                          disabled={assigningUserId === s.user_id}
                          onChange={(e) => handleAssignUserPlan(s.user_id, parseInt(e.target.value, 10))}
                        >
                          {plans.map((pl) => (
                            <option key={pl.id} value={pl.id}>
                              {pl.name}
                            </option>
                          ))}
                        </select>
                      </td>
                      <td style={{ textAlign: 'right' }}>
                        <button
                          type="button"
                          onClick={() => handleOpenEditSub(s)}
                          className="btn btn-secondary btn-sm"
                          title="Editar vigencia, estado o notas"
                        >
                          <Edit2 size={14} />
                        </button>
                      </td>
                    </tr>
                  ))
                )}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {/* Modal Editar Suscripción / Vigencia Manual */}
      <Modal
        isOpen={editingSub !== null}
        onClose={() => !savingSub && setEditingSub(null)}
        title={editingSub ? `Editar Suscripción #${editingSub.id} — ${editingSub.user_name}` : 'Editar Suscripción'}
        size="normal"
      >
        {editingSub && (
          <form onSubmit={handleSaveSubscription}>
            <p style={{ fontSize: '0.82rem', color: 'var(--text-muted)', marginTop: 0, marginBottom: '14px' }}>
              Cuenta: <strong style={{ color: '#fff' }}>{editingSub.user_email}</strong>. El sistema valida automáticamente que no existan dos planes activos al mismo tiempo en la misma cuenta.
            </p>
            <div className="form-group">
              <label className="form-label">Plan</label>
              <select
                className="form-select"
                value={subFormData.planId}
                onChange={(e) => setSubFormData((prev) => ({ ...prev, planId: parseInt(e.target.value, 10) }))}
              >
                {plans.map((pl) => (
                  <option key={pl.id} value={pl.id}>
                    {pl.name}
                  </option>
                ))}
              </select>
            </div>
            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '14px' }}>
              <div className="form-group">
                <label className="form-label">Fecha de inicio *</label>
                <input
                  type="date"
                  required
                  className="form-input"
                  value={subFormData.startDate}
                  onChange={(e) => setSubFormData((prev) => ({ ...prev, startDate: e.target.value }))}
                />
              </div>
              <div className="form-group">
                <label className="form-label">Fecha de vencimiento *</label>
                <input
                  type="date"
                  required
                  className="form-input"
                  value={subFormData.endDate}
                  onChange={(e) => setSubFormData((prev) => ({ ...prev, endDate: e.target.value }))}
                />
              </div>
            </div>
            <div className="form-group">
              <label className="form-label">Estado</label>
              <select
                className="form-select"
                value={subFormData.status}
                onChange={(e) => setSubFormData((prev) => ({ ...prev, status: e.target.value as any }))}
              >
                <option value="active">Activa (máx. 1 por cuenta)</option>
                <option value="expired">Expirada</option>
                <option value="canceled">Cancelada</option>
              </select>
            </div>
            <div className="form-group">
              <label className="form-label">Notas</label>
              <textarea
                className="form-textarea"
                rows={2}
                value={subFormData.notes}
                onChange={(e) => setSubFormData((prev) => ({ ...prev, notes: e.target.value }))}
                placeholder="Ej. Extensión cortesía, renovación manual..."
              />
            </div>
            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '10px', marginTop: '14px' }}>
              <button type="button" className="btn btn-secondary" onClick={() => setEditingSub(null)} disabled={savingSub}>
                Cancelar
              </button>
              <button type="submit" className="btn btn-primary" disabled={savingSub}>
                {savingSub ? 'Guardando...' : 'Guardar cambios'}
              </button>
            </div>
          </form>
        )}
      </Modal>

      {/* Modal Crear / Editar Plan */}
      <Modal
        isOpen={isFormOpen}
        onClose={() => setIsFormOpen(false)}
        title={editingPlan ? `Editar Plan: ${editingPlan.name}` : 'Crear Plan Comercial'}
        size="large"
      >
        <form onSubmit={handleSave}>
          <div className="form-group">
            <label className="form-label">Nombre del Plan *</label>
            <input
              type="text"
              className="form-input"
              required
              value={formData.name}
              onChange={(e) => setFormData({ ...formData, name: e.target.value })}
              placeholder="Ej. Plan Trimestral Élite"
            />
          </div>

          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '16px' }}>
            <div className="form-group">
              <label className="form-label">Ciclo de Facturación *</label>
              <select
                className="form-select"
                value={formData.billingCycle}
                onChange={(e) => setFormData({ ...formData, billingCycle: e.target.value as any })}
              >
                <option value="free">Gratuito</option>
                <option value="monthly">Mensual</option>
                <option value="quarterly">Trimestral (3 meses)</option>
                <option value="biannual">Semestral (6 meses)</option>
                <option value="annual">Anual (12 meses)</option>
              </select>
            </div>
            <div className="form-group">
              <label className="form-label">Precio ({formData.currency}) *</label>
              <input
                type="number"
                step="0.01"
                min="0"
                className="form-input"
                required
                value={formData.price}
                onChange={(e) => setFormData({ ...formData, price: parseFloat(e.target.value) })}
              />
            </div>
          </div>

          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '16px' }}>
            <div className="form-group">
              <label className="form-label">Descuento Promocional (%)</label>
              <input
                type="number"
                step="1"
                min="0"
                max="100"
                className="form-input"
                value={formData.discountPercent}
                onChange={(e) => setFormData({ ...formData, discountPercent: parseFloat(e.target.value) })}
              />
            </div>
            <div className="form-group">
              <label className="form-label">Estado</label>
              <select
                className="form-select"
                value={formData.isActive ? 'true' : 'false'}
                onChange={(e) => setFormData({ ...formData, isActive: e.target.value === 'true' })}
              >
                <option value="true">Activo para Venta</option>
                <option value="false">Desactivado</option>
              </select>
            </div>
          </div>

          <div className="form-group">
            <label className="form-label">Descripción Comercial</label>
            <input
              type="text"
              className="form-input"
              value={formData.description}
              onChange={(e) => setFormData({ ...formData, description: e.target.value })}
              placeholder="Breve reseña del público objetivo o ahorro..."
            />
          </div>

          {/* Panel de Permisos y Límites Configurables por Plan */}
          <div
            style={{
              padding: '16px',
              borderRadius: '12px',
              background: 'rgba(8, 20, 44, 0.55)',
              border: '1px solid var(--border-subtle)',
              marginBottom: '18px',
            }}
          >
            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', flexWrap: 'wrap', gap: '10px', marginBottom: '14px' }}>
              <div style={{ display: 'flex', alignItems: 'center', gap: '8px' }}>
                <Sliders size={16} color="var(--accent-cyan)" />
                <div>
                  <h4 style={{ fontSize: '0.92rem', fontWeight: 700, color: '#ffffff', margin: 0 }}>
                    Características y Límites del Plan
                  </h4>
                  <span style={{ fontSize: '0.73rem', color: 'var(--accent-green)', fontWeight: 600 }}>
                    {ALL_FEATURE_ITEMS.filter((f) => formData.featuresConfig[f.key]).length} de {TOTAL_BOOLEAN_FEATURES} características habilitadas
                  </span>
                </div>
              </div>
              <div style={{ display: 'flex', gap: '6px', flexWrap: 'wrap' }}>
                <button
                  type="button"
                  className="btn btn-secondary btn-sm"
                  style={{ fontSize: '0.72rem', padding: '4px 10px' }}
                  onClick={() => setFormData((prev) => ({ ...prev, featuresConfig: { ...PLAN_PRESETS.free } }))}
                >
                  Preset Gratuito
                </button>
                <button
                  type="button"
                  className="btn btn-secondary btn-sm"
                  style={{ fontSize: '0.72rem', padding: '4px 10px', borderColor: 'rgba(0, 242, 254, 0.4)', color: 'var(--accent-cyan)' }}
                  onClick={() => setFormData((prev) => ({ ...prev, featuresConfig: { ...PLAN_PRESETS.pro } }))}
                >
                  Preset Pro
                </button>
                <button
                  type="button"
                  className="btn btn-secondary btn-sm"
                  style={{ fontSize: '0.72rem', padding: '4px 10px', borderColor: 'rgba(159, 232, 0, 0.45)', color: '#9FE800' }}
                  onClick={() => setFormData((prev) => ({ ...prev, featuresConfig: { ...PLAN_PRESETS.vip } }))}
                >
                  Preset VIP Élite
                </button>
              </div>
            </div>

            <div style={{ display: 'flex', flexDirection: 'column', gap: '14px', marginBottom: '16px' }}>
              {FEATURE_CATEGORIES.map((category) => {
                const enabledInCat = category.features.filter((f) => formData.featuresConfig[f.key]).length;
                return (
                  <div
                    key={category.id}
                    style={{
                      padding: '12px',
                      borderRadius: '10px',
                      background: 'rgba(255, 255, 255, 0.02)',
                      border: '1px solid var(--border-subtle)',
                    }}
                  >
                    <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: '8px', marginBottom: '10px' }}>
                      <div>
                        <div style={{ fontSize: '0.82rem', fontWeight: 700, color: 'var(--accent-cyan)' }}>
                          {category.title}{' '}
                          <span style={{ color: 'var(--text-muted)', fontWeight: 600 }}>
                            ({enabledInCat}/{category.features.length})
                          </span>
                        </div>
                        <div style={{ fontSize: '0.7rem', color: 'var(--text-muted)' }}>{category.subtitle}</div>
                      </div>
                      <div style={{ display: 'flex', gap: '6px' }}>
                        <button
                          type="button"
                          className="btn btn-secondary btn-sm"
                          style={{ fontSize: '0.68rem', padding: '3px 8px' }}
                          onClick={() => applyCategoryToggle(category, true)}
                        >
                          Activar todas
                        </button>
                        <button
                          type="button"
                          className="btn btn-secondary btn-sm"
                          style={{ fontSize: '0.68rem', padding: '3px 8px' }}
                          onClick={() => applyCategoryToggle(category, false)}
                        >
                          Desactivar todas
                        </button>
                      </div>
                    </div>

                    <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(240px, 1fr))', gap: '8px' }}>
                      {category.features.map((item) => {
                        const checked = Boolean(formData.featuresConfig[item.key]);
                        return (
                          <label
                            key={item.key}
                            style={{
                              display: 'flex',
                              alignItems: 'center',
                              justifyContent: 'space-between',
                              gap: '10px',
                              padding: '9px 11px',
                              borderRadius: '9px',
                              cursor: 'pointer',
                              background: checked ? 'rgba(16, 185, 129, 0.12)' : 'rgba(255, 255, 255, 0.025)',
                              border: checked ? '1px solid rgba(16, 185, 129, 0.45)' : '1px solid var(--border-subtle)',
                              transition: 'all 0.15s ease',
                            }}
                          >
                            <div style={{ display: 'flex', alignItems: 'center', gap: '9px' }}>
                              {item.icon}
                              <div>
                                <div style={{ fontSize: '0.8rem', fontWeight: 600, color: '#ffffff' }}>{item.label}</div>
                                <div style={{ fontSize: '0.69rem', color: 'var(--text-muted)' }}>{item.desc}</div>
                              </div>
                            </div>
                            <input
                              type="checkbox"
                              checked={checked}
                              onChange={(e) =>
                                setFormData({
                                  ...formData,
                                  featuresConfig: {
                                    ...formData.featuresConfig,
                                    [item.key]: e.target.checked,
                                  },
                                })
                              }
                              style={{ width: '17px', height: '17px', accentColor: '#10b981', cursor: 'pointer', flexShrink: 0 }}
                            />
                          </label>
                        );
                      })}
                    </div>
                  </div>
                );
              })}
            </div>

            <div style={{ fontSize: '0.8rem', fontWeight: 700, color: 'var(--accent-cyan)', marginBottom: '10px' }}>
              Límites Cuantitativos (deja vacío para ilimitado)
            </div>
            <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(180px, 1fr))', gap: '12px' }}>
              <div className="form-group" style={{ marginBottom: 0 }}>
                <label className="form-label" style={{ fontSize: '0.75rem' }}>
                  Entrenamientos / semana
                </label>
                <input
                  type="number"
                  min="1"
                  max="100"
                  className="form-input"
                  placeholder="Ilimitado"
                  value={formData.featuresConfig.maxWeeklyWorkouts ?? ''}
                  onChange={(e) => {
                    const val = e.target.value.trim();
                    setFormData({
                      ...formData,
                      featuresConfig: {
                        ...formData.featuresConfig,
                        maxWeeklyWorkouts: val === '' ? null : Math.max(1, parseInt(val, 10) || 1),
                      },
                    });
                  }}
                />
              </div>
              <div className="form-group" style={{ marginBottom: 0 }}>
                <label className="form-label" style={{ fontSize: '0.75rem' }}>
                  Rutinas personalizadas
                </label>
                <input
                  type="number"
                  min="1"
                  max="200"
                  className="form-input"
                  placeholder="Ilimitado"
                  disabled={!formData.featuresConfig.allowCustomRoutines}
                  value={formData.featuresConfig.maxCustomRoutines ?? ''}
                  onChange={(e) => {
                    const val = e.target.value.trim();
                    setFormData({
                      ...formData,
                      featuresConfig: {
                        ...formData.featuresConfig,
                        maxCustomRoutines: val === '' ? null : Math.max(1, parseInt(val, 10) || 1),
                      },
                    });
                  }}
                />
              </div>
              <div className="form-group" style={{ marginBottom: 0 }}>
                <label className="form-label" style={{ fontSize: '0.75rem' }}>
                  Peso y medidas / mes
                </label>
                <input
                  type="number"
                  min="0"
                  max="500"
                  className="form-input"
                  placeholder="Ilimitado"
                  disabled={!formData.featuresConfig.allowBodyMeasurements}
                  value={formData.featuresConfig.maxBodyMeasurementsPerMonth ?? ''}
                  onChange={(e) => {
                    const val = e.target.value.trim();
                    setFormData({
                      ...formData,
                      featuresConfig: {
                        ...formData.featuresConfig,
                        maxBodyMeasurementsPerMonth: val === '' ? null : Math.max(0, parseInt(val, 10) || 0),
                      },
                    });
                  }}
                />
              </div>
              <div className="form-group" style={{ marginBottom: 0 }}>
                <label className="form-label" style={{ fontSize: '0.75rem' }}>
                  Fotos progreso / mes
                </label>
                <input
                  type="number"
                  min="0"
                  max="300"
                  className="form-input"
                  placeholder="Ilimitado"
                  disabled={!formData.featuresConfig.allowProgressPhotos}
                  value={formData.featuresConfig.maxProgressPhotosPerMonth ?? ''}
                  onChange={(e) => {
                    const val = e.target.value.trim();
                    setFormData({
                      ...formData,
                      featuresConfig: {
                        ...formData.featuresConfig,
                        maxProgressPhotosPerMonth: val === '' ? null : Math.max(0, parseInt(val, 10) || 0),
                      },
                    });
                  }}
                />
              </div>
              <div className="form-group" style={{ marginBottom: 0 }}>
                <label className="form-label" style={{ fontSize: '0.75rem' }}>
                  Pantallas TV vinculables
                </label>
                <input
                  type="number"
                  min="1"
                  max="50"
                  className="form-input"
                  placeholder="Ilimitado"
                  disabled={!formData.featuresConfig.allowTvMonitor}
                  value={formData.featuresConfig.maxTvDevices ?? ''}
                  onChange={(e) => {
                    const val = e.target.value.trim();
                    setFormData({
                      ...formData,
                      featuresConfig: {
                        ...formData.featuresConfig,
                        maxTvDevices: val === '' ? null : Math.max(1, parseInt(val, 10) || 1),
                      },
                    });
                  }}
                />
              </div>
              <div className="form-group" style={{ marginBottom: 0 }}>
                <label className="form-label" style={{ fontSize: '0.75rem' }}>
                  Recordatorios máximos
                </label>
                <input
                  type="number"
                  min="0"
                  max="200"
                  className="form-input"
                  placeholder="Ilimitado"
                  disabled={!formData.featuresConfig.allowReminders}
                  value={formData.featuresConfig.maxReminders ?? ''}
                  onChange={(e) => {
                    const val = e.target.value.trim();
                    setFormData({
                      ...formData,
                      featuresConfig: {
                        ...formData.featuresConfig,
                        maxReminders: val === '' ? null : Math.max(0, parseInt(val, 10) || 0),
                      },
                    });
                  }}
                />
              </div>
            </div>
          </div>

          <div className="form-group">
            <label className="form-label">Lista de Beneficios (Un beneficio por línea)</label>
            <textarea
              className="form-textarea"
              value={formData.benefitsText}
              onChange={(e) => setFormData({ ...formData, benefitsText: e.target.value })}
              placeholder="Acceso ilimitado a videos 4K&#10;Rutinas personalizadas ilimitadas&#10;Planes nutricionales"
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
              {actionLoading ? 'Guardando...' : editingPlan ? 'Actualizar Plan' : 'Crear Plan'}
            </button>
          </div>
        </form>
      </Modal>

      {/* Confirmación Eliminar */}
      <ConfirmDialog
        isOpen={deletePlan !== null}
        title="Eliminar Plan Comercial"
        message={`¿Estás seguro de eliminar el plan "${deletePlan?.name}"? Esta acción solo es posible si no hay suscripciones activas asociadas.`}
        confirmLabel="Eliminar Definitivamente"
        loading={actionLoading}
        onConfirm={handleDelete}
        onCancel={() => setDeletePlan(null)}
      />
    </div>
  );
};
