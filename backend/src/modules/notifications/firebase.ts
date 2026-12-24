import fs from 'fs';
import path from 'path';
import { initializeApp, cert, getApps, getApp, type App } from 'firebase-admin/app';
import { getMessaging, type Messaging } from 'firebase-admin/messaging';

let initialized = false;
let initError: string | null = null;
let firebaseApp: App | null = null;
let loadedProjectId: string | null = null;

function resolveCredentialsPath(): string {
  const fromEnv = process.env.FIREBASE_CREDENTIALS_PATH?.trim();
  if (fromEnv) return path.resolve(fromEnv);
  return path.resolve('/opt/kynectia/backend/firebase-adminsdk.json');
}

export function getFirebaseMessaging(): Messaging | null {
  if (initialized) {
    return firebaseApp && !initError ? getMessaging(firebaseApp) : null;
  }
  initialized = true;
  const credPath = resolveCredentialsPath();
  if (!fs.existsSync(credPath)) {
    initError = `Archivo de credenciales Firebase no encontrado en ${credPath}`;
    console.warn(`⚠️ [FCM] ${initError}`);
    return null;
  }
  try {
    const raw = fs.readFileSync(credPath, 'utf8');
    const serviceAccount = JSON.parse(raw);
    firebaseApp = getApps().length === 0
      ? initializeApp({ credential: cert(serviceAccount) })
      : getApp();
    loadedProjectId = serviceAccount.project_id || firebaseApp.options.projectId || null;
    initError = null;
    console.log(`🔔 [FCM] Firebase Admin inicializado (proyecto: ${loadedProjectId || 'desconocido'})`);
    return getMessaging(firebaseApp);
  } catch (err: any) {
    initError = err?.message || 'Error inicializando Firebase Admin.';
    console.error(`❌ [FCM] ${initError}`);
    return null;
  }
}

export function getFirebaseStatus() {
  const credPath = resolveCredentialsPath();
  const messaging = getFirebaseMessaging();
  return {
    configured: Boolean(messaging),
    credentialsPresent: fs.existsSync(credPath),
    projectId: loadedProjectId,
    error: initError,
  };
}
