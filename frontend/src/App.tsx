import React, { Suspense, useState } from 'react';
import { AuthProvider, useAuth } from './context/AuthContext';
import { ToastProvider } from './context/ToastContext';
import { ExerciseVideoPreviewProvider } from './context/ExerciseVideoPreviewContext';
import { Sidebar } from './components/Sidebar';
import type { NavigationTab } from './components/Sidebar';
import { Header } from './components/Header';
import { LoginView } from './views/LoginView';
import { DashboardView } from './views/DashboardView';
import { RefreshCw } from 'lucide-react';

// Code splitting por pestaña: el panel carga rápido y descarga cada módulo solo al abrirlo
const UsersView = React.lazy(() => import('./views/UsersView').then((m) => ({ default: m.UsersView })));
const MusclesView = React.lazy(() => import('./views/MusclesView').then((m) => ({ default: m.MusclesView })));
const EquipmentView = React.lazy(() => import('./views/EquipmentView').then((m) => ({ default: m.EquipmentView })));
const ExercisesView = React.lazy(() => import('./views/ExercisesView').then((m) => ({ default: m.ExercisesView })));
const WorkoutsView = React.lazy(() => import('./views/WorkoutsView').then((m) => ({ default: m.WorkoutsView })));
const WorkoutSessionsView = React.lazy(() => import('./views/WorkoutSessionsView').then((m) => ({ default: m.WorkoutSessionsView })));
const PlansView = React.lazy(() => import('./views/PlansView').then((m) => ({ default: m.PlansView })));
const AdsView = React.lazy(() => import('./views/AdsView').then((m) => ({ default: m.AdsView })));
const NotificationsView = React.lazy(() => import('./views/NotificationsView').then((m) => ({ default: m.NotificationsView })));
const AiSettingsView = React.lazy(() => import('./views/AiSettingsView').then((m) => ({ default: m.AiSettingsView })));
const AppConnectionView = React.lazy(() => import('./views/AppConnectionView').then((m) => ({ default: m.AppConnectionView })));
const AuditView = React.lazy(() => import('./views/AuditView').then((m) => ({ default: m.AuditView })));

const ViewFallback: React.FC = () => (
  <div
    style={{
      display: 'flex',
      alignItems: 'center',
      justifyContent: 'center',
      padding: '48px 16px',
      color: 'var(--text-muted)',
      gap: '12px',
    }}
  >
    <RefreshCw size={22} className="spin-animation" style={{ color: 'var(--accent-cyan)' }} />
    <span style={{ fontSize: '0.9rem' }}>Cargando módulo...</span>
  </div>
);

const AdminLayout: React.FC = () => {
  const { admin, loading } = useAuth();
  const [activeTab, setActiveTab] = useState<NavigationTab>('dashboard');

  if (loading) {
    return (
      <div
        style={{
          display: 'flex',
          flexDirection: 'column',
          alignItems: 'center',
          justifyContent: 'center',
          height: '100vh',
          width: '100vw',
          background: 'var(--bg-primary)',
          color: 'var(--text-muted)',
          gap: '16px',
        }}
      >
        <RefreshCw size={36} className="spin-animation" style={{ color: 'var(--accent-cyan)' }} />
        <p style={{ fontSize: '0.95rem' }}>Verificando sesión administrativa...</p>
      </div>
    );
  }

  if (!admin) {
    return <LoginView />;
  }

  const getHeaderInfo = () => {
    switch (activeTab) {
      case 'dashboard':
        return { title: 'Dashboard Principal', subtitle: 'Monitoreo de métricas en vivo y salud de la plataforma Kynectia' };
      case 'users':
        return { title: 'Gestión de Usuarios', subtitle: 'Administración de cuentas de atletas, historial físico y membresías' };
      case 'muscles':
        return { title: 'Grupos Musculares', subtitle: 'Clasificación anatómica para organización de ejercicios' };
      case 'equipment':
        return { title: 'Implementos Deportivos', subtitle: 'Control de pesas libres, máquinas guiadas y accesorios de gimnasio' };
      case 'exercises':
        return { title: 'Catálogo de Ejercicios', subtitle: 'Biblioteca de movimientos con técnica, seguridad y multimedia' };
      case 'workouts':
        return { title: 'Rutinas de Entrenamiento', subtitle: 'Diseño de programas estructurados, secuenciación y versionado' };
      case 'sessions':
        return { title: 'Historial de Entrenamientos', subtitle: 'Registro global de sesiones ejecutadas en Móvil y Android TV, control de sobrecarga y rendimiento' };
      case 'plans':
        return { title: 'Planes y Precios', subtitle: 'Estrategia comercial, tarifas y consulta de suscripciones activas' };
      case 'ads':
        return { title: 'Gestión de Publicidad', subtitle: 'Campañas promocionales, banners dinámicos y métricas de clics' };
      case 'notifications':
        return { title: 'Notificaciones Push (Móvil)', subtitle: 'Envío de avisos, nuevas rutinas, ejercicios y promociones mediante Firebase FCM' };
      case 'ai':
        return { title: 'Inteligencia Artificial (Gemini)', subtitle: 'Configuración de API Key, selección de modelo y prueba de conexión en tiempo real' };
      case 'connection':
        return { title: 'Conexión Apps', subtitle: 'Modo de conexión global (Internet HTTPS vs Red Local LAN) para Android TV y Mobile' };
      case 'audit':
        return { title: 'Auditoría y Seguridad', subtitle: 'Trazabilidad y registro inmutable de acciones administrativas en PostgreSQL' };
      default:
        return { title: 'Panel de Administración', subtitle: 'Kynectia Fitness Platform' };
    }
  };

  const headerInfo = getHeaderInfo();

  return (
    <div className="app-layout">
      <Sidebar activeTab={activeTab} onTabChange={setActiveTab} />
      <div className="main-content">
        <Header title={headerInfo.title} subtitle={headerInfo.subtitle} />
        {activeTab === 'dashboard' && <DashboardView />}
        <Suspense fallback={<ViewFallback />}>
          {activeTab === 'users' && <UsersView />}
          {activeTab === 'muscles' && <MusclesView />}
          {activeTab === 'equipment' && <EquipmentView />}
          {activeTab === 'exercises' && <ExercisesView />}
          {activeTab === 'workouts' && <WorkoutsView />}
          {activeTab === 'sessions' && <WorkoutSessionsView />}
          {activeTab === 'plans' && <PlansView />}
          {activeTab === 'ads' && <AdsView />}
          {activeTab === 'notifications' && <NotificationsView />}
          {activeTab === 'ai' && <AiSettingsView />}
          {activeTab === 'connection' && <AppConnectionView />}
          {activeTab === 'audit' && <AuditView />}
        </Suspense>
      </div>
    </div>
  );
};

export const App: React.FC = () => {
  return (
    <ToastProvider>
      <AuthProvider>
        <ExerciseVideoPreviewProvider>
          <AdminLayout />
        </ExerciseVideoPreviewProvider>
      </AuthProvider>
    </ToastProvider>
  );
};

export default App;
