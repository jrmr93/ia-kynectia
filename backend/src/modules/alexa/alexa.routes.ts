import { Router, Request, Response } from 'express';
import crypto from 'crypto';
import https from 'https';
import { URL } from 'url';
import { TvService, TvSession } from '../tv/tv.routes';
import { sendSuccess } from '../../utils/response';
import { pool } from '../../database/pool';
import { syncManager } from '../../utils/syncManager';
import { PlansService } from '../plans/plans.service';
import { WorkoutsService } from '../workouts/workouts.service';
import {
  AlexaTimerContext,
  cancelRestTimer,
  consumePendingRestForPermission,
  createOrReplaceRestTimer,
  pauseRestTimer,
  rememberAlexaContext,
  resumeRestTimer,
  setPendingRestForPermission,
} from './alexaTimers';

const router = Router();

interface AlexaSlot {
  name?: string;
  value?: string;
}

interface AlexaRequestEnvelope {
  version?: string;
  session?: {
    new?: boolean;
    sessionId?: string;
    application?: { applicationId?: string };
    user?: { userId?: string; accessToken?: string; permissions?: { consentToken?: string } };
    attributes?: Record<string, any>;
  };
  context?: {
    System?: {
      apiEndpoint?: string;
      apiAccessToken?: string;
      device?: {
        deviceId?: string;
        supportedInterfaces?: Record<string, any>;
      };
      user?: {
        userId?: string;
        permissions?: { consentToken?: string };
      };
    };
  };
  request?: {
    type?: string;
    requestId?: string;
    timestamp?: string;
    locale?: string;
    reason?: string;
    name?: string;
    status?: { code?: string; message?: string };
    payload?: { status?: string };
    intent?: {
      name?: string;
      confirmationStatus?: string;
      slots?: Record<string, AlexaSlot>;
    };
  };
}

// Caché en memoria de certificados de firma de Amazon Alexa
const certCache = new Map<string, string>();

function isValidAlexaCertUrl(rawUrl: string): boolean {
  try {
    const parsed = new URL(rawUrl);
    if (parsed.protocol !== 'https:') return false;
    if (parsed.hostname.toLowerCase() !== 's3.amazonaws.com') return false;
    if (parsed.port && parsed.port !== '443') return false;
    if (!parsed.pathname.startsWith('/echo.api/')) return false;
    return true;
  } catch {
    return false;
  }
}

function fetchCertificate(certUrl: string): Promise<string> {
  const cached = certCache.get(certUrl);
  if (cached) return Promise.resolve(cached);

  return new Promise((resolve, reject) => {
    const req = https.get(certUrl, { family: 4 }, (res) => {
      if (res.statusCode !== 200) {
        reject(new Error(`Error descargando certificado Alexa: HTTP ${res.statusCode}`));
        return;
      }
      const chunks: Buffer[] = [];
      res.on('data', (c) => chunks.push(Buffer.isBuffer(c) ? c : Buffer.from(c)));
      res.on('end', () => {
        const pem = Buffer.concat(chunks).toString('utf8');
        certCache.set(certUrl, pem);
        resolve(pem);
      });
    });
    req.setTimeout(4000, () => {
      req.destroy(new Error('Timeout descargando certificado de Amazon Alexa'));
    });
    req.on('error', reject);
  });
}

async function verifyAlexaSignatureIfPresent(req: Request): Promise<{ ok: boolean; reason?: string }> {
  const certUrl = req.header('signaturecertchainurl');
  const signature = req.header('signature');
  const rawBody: Buffer | undefined = (req as any).rawBody;

  // Permitir pruebas locales/curl sin cabeceras Alexa únicamente si ALEXA_REQUIRE_SIGNATURE !== 'true'
  if (!certUrl && !signature) {
    if (process.env.ALEXA_REQUIRE_SIGNATURE === 'true') {
      return { ok: false, reason: 'Faltan cabeceras de firma de Amazon Alexa.' };
    }
    return { ok: true };
  }

  if (!certUrl || !signature || !rawBody) {
    return { ok: false, reason: 'Cabeceras de firma o cuerpo incompletos.' };
  }

  if (!isValidAlexaCertUrl(certUrl)) {
    return { ok: false, reason: 'URL de certificado Alexa no válida.' };
  }

  // Validar antigüedad de timestamp (máximo 150 segundos según especificación ASK)
  const timestamp = (req.body as AlexaRequestEnvelope)?.request?.timestamp;
  if (timestamp) {
    const tsMs = Date.parse(timestamp);
    if (!Number.isNaN(tsMs) && Math.abs(Date.now() - tsMs) > 150_000) {
      return { ok: false, reason: 'Timestamp de solicitud Alexa expirado.' };
    }
  }

  // Validar Skill ID si fue configurado en el entorno
  const configuredSkillId = process.env.ALEXA_SKILL_ID?.trim();
  const reqSkillId = (req.body as AlexaRequestEnvelope)?.session?.application?.applicationId?.trim();
  if (configuredSkillId && reqSkillId && configuredSkillId !== reqSkillId) {
    return { ok: false, reason: 'Application ID de Alexa no coincide.' };
  }

  try {
    const pemChain = await fetchCertificate(certUrl);
    const x509 = new crypto.X509Certificate(pemChain);
    const now = Date.now();
    if (now < Date.parse(x509.validFrom) || now > Date.parse(x509.validTo)) {
      return { ok: false, reason: 'Certificado de Amazon Alexa fuera de vigencia.' };
    }
    if (!x509.subjectAltName || !x509.subjectAltName.includes('echo-api.amazon.com')) {
      return { ok: false, reason: 'El certificado no pertenece a echo-api.amazon.com.' };
    }

    // Amazon firma con SHA256 (actual) o SHA1 (legado)
    const sigBuf = Buffer.from(signature, 'base64');
    const verifiedSha256 = crypto.verify('sha256', rawBody, x509.publicKey, sigBuf);
    const verifiedSha1 = verifiedSha256 || crypto.verify('sha1', rawBody, x509.publicKey, sigBuf);
    if (!verifiedSha1) {
      return { ok: false, reason: 'Firma criptográfica de Alexa inválida.' };
    }
    return { ok: true };
  } catch (err: any) {
    return { ok: false, reason: err?.message || 'Error verificando firma de Alexa.' };
  }
}

function buildAlexaResponse(
  speechText: string,
  shouldEndSession = true,
  repromptText?: string,
  sessionAttributes?: Record<string, any>
) {
  const response: any = {
    version: '1.0',
    response: {
      outputSpeech: {
        type: 'PlainText',
        text: speechText,
      },
      card: {
        type: 'Simple',
        title: 'Kynectia Entrenamiento',
        content: speechText,
      },
      shouldEndSession,
    },
  };

  if (sessionAttributes && Object.keys(sessionAttributes).length > 0) {
    response.sessionAttributes = sessionAttributes;
  }

  if (!shouldEndSession && repromptText) {
    response.response.reprompt = {
      outputSpeech: {
        type: 'PlainText',
        text: repromptText,
      },
    };
  }
  return response;
}

function buildAskTimerPermissionResponse(speechText: string) {
  return {
    version: '1.0',
    response: {
      outputSpeech: {
        type: 'PlainText',
        text: speechText,
      },
      directives: [
        {
          type: 'Connections.SendRequest',
          name: 'AskFor',
          payload: {
            '@type': 'AskForPermissionsConsentRequest',
            '@version': '1',
            permissionScope: 'alexa::alerts:timers:skill:readwrite',
          },
          token: 'kynectia_timer_permission',
        },
      ],
    },
  };
}

function extractAlexaTimerContext(envelope: AlexaRequestEnvelope): AlexaTimerContext | undefined {
  const apiEndpoint = envelope?.context?.System?.apiEndpoint;
  const apiAccessToken = envelope?.context?.System?.apiAccessToken;
  if (!apiEndpoint || !apiAccessToken) return undefined;
  return {
    apiEndpoint: apiEndpoint.replace(/\/+$/, ''),
    apiAccessToken,
    locale: envelope?.request?.locale || 'es-US',
    updatedAt: Date.now(),
  };
}

function parseSlotNumber(slots: Record<string, AlexaSlot> | undefined, ...names: string[]): number | null {
  if (!slots) return null;
  for (const name of names) {
    const raw = slots[name]?.value;
    if (raw && raw !== '?') {
      const normalized = raw.replace(',', '.').trim();
      const num = Number(normalized);
      if (Number.isFinite(num)) return num;
    }
  }
  return null;
}

function formatWeightSpoken(kg: number): string {
  const rounded = Math.round(kg * 10) / 10;
  return Number.isInteger(rounded) ? `${rounded}` : `${rounded}`.replace('.', ' punto ');
}

function formatDurationSpoken(totalSeconds: number): string {
  const mins = Math.floor(totalSeconds / 60);
  const secs = totalSeconds % 60;
  if (mins <= 0) return `${secs} segundos`;
  if (secs === 0) return `${mins} ${mins === 1 ? 'minuto' : 'minutos'}`;
  return `${mins} ${mins === 1 ? 'minuto' : 'minutos'} y ${secs} segundos`;
}

function resolveSessionForAlexa(): TvSession | null {
  const defaultAthleteId = process.env.ALEXA_DEFAULT_ATHLETE_ID
    ? parseInt(process.env.ALEXA_DEFAULT_ATHLETE_ID, 10)
    : undefined;
  return TvService.findActiveWorkoutSession(
    defaultAthleteId && !Number.isNaN(defaultAthleteId) ? defaultAthleteId : undefined
  );
}

function normalizeRoutineText(raw: string): string {
  return raw
    .toLowerCase()
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .replace(/[^a-z0-9\s]/g, ' ')
    .replace(/\b(de|del|la|el|los|las|y|con|para|rutina|entrenamiento|mi)\b/g, ' ')
    .replace(/\s+/g, ' ')
    .trim();
}

function todayGuayaquil(): string {
  return new Intl.DateTimeFormat('en-CA', {
    timeZone: 'America/Guayaquil',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
  }).format(new Date());
}

function resolveAthleteIdForAlexa(session: TvSession | null): number | null {
  if (session?.pairedAthleteId && session.pairedAthleteId > 0) {
    return session.pairedAthleteId;
  }
  const envId = process.env.ALEXA_DEFAULT_ATHLETE_ID
    ? parseInt(process.env.ALEXA_DEFAULT_ATHLETE_ID, 10)
    : NaN;
  return Number.isInteger(envId) && envId > 0 ? envId : null;
}

function normalizeExerciseText(raw: string): string {
  return raw
    .toLowerCase()
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .replace(/[^a-z0-9\s]/g, ' ')
    .replace(/\b(de|del|la|el|los|las|y|con|para|en|al|un|una|ejercicio|muestrame|muestra|ver|abre|abrir)\b/g, ' ')
    .replace(/\s+/g, ' ')
    .trim();
}

async function findExerciseBySpokenName(
  spokenName: string
): Promise<{ match: { id: number; name: string } | null; suggestions: string[] }> {
  let rows: any[] = [];
  try {
    const res = await pool.query(
      `SELECT id, name, name_en FROM exercises WHERE deleted_at IS NULL AND is_active = true ORDER BY name ASC LIMIT 500;`
    );
    rows = res.rows;
  } catch (err) {
    console.warn('⚠️ Error consultando ejercicios para Alexa:', err);
    return { match: null, suggestions: [] };
  }

  const target = normalizeExerciseText(spokenName);
  if (!target || rows.length === 0) {
    return { match: null, suggestions: rows.slice(0, 4).map((r) => String(r.name)) };
  }

  // 1. Coincidencia exacta normalizada (español o inglés)
  const exact = rows.find(
    (r) =>
      normalizeExerciseText(String(r.name || '')) === target ||
      (r.name_en && normalizeExerciseText(String(r.name_en)) === target)
  );
  if (exact) return { match: { id: Number(exact.id), name: String(exact.name) }, suggestions: [] };

  // 2. Coincidencia por inclusión
  const includesMatch = rows.find((r) => {
    const es = normalizeExerciseText(String(r.name || ''));
    const en = r.name_en ? normalizeExerciseText(String(r.name_en)) : '';
    return (es && (es.includes(target) || target.includes(es))) ||
           (en && (en.includes(target) || target.includes(en)));
  });
  if (includesMatch) {
    return { match: { id: Number(includesMatch.id), name: String(includesMatch.name) }, suggestions: [] };
  }

  // 3. Puntuación por palabras compartidas
  const targetWords = target.split(' ').filter((w) => w.length >= 2);
  let best: { id: number; name: string; score: number } | null = null;
  const scored: Array<{ id: number; name: string; score: number }> = [];
  for (const r of rows) {
    const combined = `${normalizeExerciseText(String(r.name || ''))} ${normalizeExerciseText(String(r.name_en || ''))}`.trim();
    const words = combined.split(' ').filter((w) => w.length >= 2);
    let score = 0;
    for (const tw of targetWords) {
      if (words.some((w) => w === tw || w.startsWith(tw) || tw.startsWith(w))) {
        score += 1;
      }
    }
    if (score > 0) {
      const entry = { id: Number(r.id), name: String(r.name), score };
      scored.push(entry);
      if (!best || score > best.score) best = entry;
    }
  }
  if (best) {
    return { match: { id: best.id, name: best.name }, suggestions: [] };
  }

  scored.sort((a, b) => b.score - a.score);
  return { match: null, suggestions: scored.slice(0, 4).map((s) => s.name) };
}

function normalizeMuscleText(raw: string): string {
  return raw
    .toLowerCase()
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .replace(/[^a-z0-9\s]/g, ' ')
    .replace(/\b(de|del|la|el|los|las|para|ejercicios|ejercicio|musculo|grupo|muscular)\b/g, ' ')
    .replace(/\s+/g, ' ')
    .trim();
}

const MUSCLE_SYNONYMS: Array<{ patterns: string[]; target: string }> = [
  { patterns: ['pecho', 'pectoral', 'pectorales', 'chest'], target: 'pectorales' },
  { patterns: ['espalda', 'dorsal', 'dorsales', 'back'], target: 'dorsales y espalda' },
  { patterns: ['hombro', 'hombros', 'deltoide', 'deltoides', 'shoulder', 'shoulders'], target: 'deltoides (hombros)' },
  { patterns: ['bicep', 'biceps', 'brazo', 'brazos'], target: 'biceps' },
  { patterns: ['tricep', 'triceps'], target: 'triceps' },
  { patterns: ['abdomen', 'abdominal', 'abdominales', 'abs', 'core', 'panza'], target: 'abdomen y core' },
  { patterns: ['pierna', 'piernas', 'cuadricep', 'cuadriceps', 'muslo', 'muslos', 'legs'], target: 'cuadriceps' },
  { patterns: ['isquio', 'isquios', 'isquiotibial', 'isquiotibiales', 'femoral', 'femorales', 'hamstring'], target: 'isquiotibiales' },
  { patterns: ['gluteo', 'gluteos', 'cola', 'glutes'], target: 'gluteos' },
  { patterns: ['pantorrilla', 'pantorrillas', 'gemelo', 'gemelos', 'calf', 'calves'], target: 'pantorrillas' },
];

async function findMuscleGroupBySpokenName(
  spokenName: string
): Promise<{ match: { id: number; name: string } | null; available: string[] }> {
  let rows: any[] = [];
  try {
    const res = await pool.query(
      `SELECT id, name FROM muscle_groups WHERE deleted_at IS NULL ORDER BY name ASC;`
    );
    rows = res.rows;
  } catch (err) {
    console.warn('⚠️ Error consultando grupos musculares para Alexa:', err);
    return { match: null, available: [] };
  }

  const available = rows.map((r) => String(r.name));
  const rawNorm = normalizeMuscleText(spokenName);
  if (!rawNorm || rows.length === 0) return { match: null, available };

  // Expandir sinónimos frecuentes en español/inglés
  let canonical = rawNorm;
  for (const syn of MUSCLE_SYNONYMS) {
    if (syn.patterns.some((p) => rawNorm === p || rawNorm.includes(p))) {
      canonical = syn.target;
      break;
    }
  }

  const exact = rows.find((r) => {
    const n = normalizeMuscleText(String(r.name || ''));
    return n === canonical || n === rawNorm;
  });
  if (exact) return { match: { id: Number(exact.id), name: String(exact.name) }, available };

  const includesMatch = rows.find((r) => {
    const n = normalizeMuscleText(String(r.name || ''));
    return n.includes(canonical) || canonical.includes(n) || n.includes(rawNorm) || rawNorm.includes(n);
  });
  if (includesMatch) return { match: { id: Number(includesMatch.id), name: String(includesMatch.name) }, available };

  return { match: null, available };
}

function parseWaterAmountMl(slots: Record<string, AlexaSlot> | undefined): number | null {
  const num = parseSlotNumber(slots, 'amountMl', 'amount', 'waterAmount');
  if (num === null || num <= 0) return null;
  const rawUnit = String(slots?.waterUnit?.value || 'ml').toLowerCase().trim();
  let ml = num;
  if (rawUnit.includes('litro') || rawUnit === 'l' || rawUnit === 'lt' || rawUnit === 'lts') {
    ml = num * 1000;
  } else if (rawUnit.includes('vaso')) {
    ml = num * 250;
  }
  const rounded = Math.round(ml);
  if (rounded < 1 || rounded > 5000) return null;
  return rounded;
}

async function findRoutineBySpokenName(
  spokenName: string,
  session: TvSession | null
): Promise<{ match: { id: number; name: string } | null; available: string[] }> {
  const candidates: Array<{ id: number; name: string }> = [];

  // 1. Rutinas personalizadas del usuario sincronizadas desde el móvil
  if (Array.isArray(session?.userRoutines)) {
    for (const r of session!.userRoutines!) {
      if (r && typeof r.id === 'number' && typeof r.name === 'string' && r.name.trim()) {
        candidates.push({ id: r.id, name: r.name.trim() });
      }
    }
  }

  // 2. Rutinas universales activas en PostgreSQL
  try {
    const { rows } = await pool.query(
      `SELECT id, name FROM workout_routines WHERE is_active = true ORDER BY id ASC LIMIT 100;`
    );
    for (const row of rows) {
      if (!candidates.some((c) => c.id === row.id)) {
        candidates.push({ id: Number(row.id), name: String(row.name).trim() });
      }
    }
  } catch (err) {
    console.warn('⚠️ Error consultando rutinas para Alexa:', err);
  }

  const available = candidates.map((c) => c.name);
  const target = normalizeRoutineText(spokenName);
  if (!target || candidates.length === 0) {
    return { match: null, available };
  }

  // Coincidencia exacta normalizada
  const exact = candidates.find((c) => normalizeRoutineText(c.name) === target);
  if (exact) return { match: exact, available };

  // Coincidencia por inclusión (ej. "pecho" -> "Pecho y Triceps")
  const includesMatch = candidates.find((c) => {
    const norm = normalizeRoutineText(c.name);
    return norm.includes(target) || target.includes(norm);
  });
  if (includesMatch) return { match: includesMatch, available };

  // Coincidencia por puntuación de palabras compartidas
  const targetWords = target.split(' ').filter((w) => w.length >= 2);
  let best: { id: number; name: string } | null = null;
  let bestScore = 0;
  for (const c of candidates) {
    const words = normalizeRoutineText(c.name).split(' ').filter((w) => w.length >= 2);
    let score = 0;
    for (const tw of targetWords) {
      if (words.some((w) => w === tw || w.startsWith(tw) || tw.startsWith(w))) {
        score += 1;
      }
    }
    if (score > bestScore) {
      bestScore = score;
      best = c;
    }
  }

  return { match: bestScore > 0 ? best : null, available };
}

/**
 * GET /api/v1/alexa/status
 * Permite verificar rápidamente por HTTPS si el endpoint de Alexa está activo y qué sesión controla.
 */
router.get('/status', (_req: Request, res: Response) => {
  const session = resolveSessionForAlexa();
  const state = session?.currentState;
  return sendSuccess(
    res,
    {
      alexaReady: true,
      hasPairedSession: Boolean(session),
      sessionId: session?.sessionId || null,
      athleteName: session?.pairedAthleteName || null,
      hasActiveMobile: session ? TvService.hasActiveMobileClient(session.sessionId) : false,
      hasActiveTv: session ? TvService.hasActiveTvClient(session.sessionId) : false,
      hasActiveWorkout: Boolean(state && !state.isFinished),
      activeWorkout: state && !state.isFinished
        ? {
            controllerSource: state.controllerSource || 'mobile',
            routineName: state.routineName,
            exerciseName: state.exerciseName,
            currentSetNumber: state.currentSetNumber,
            totalSets: state.totalSets,
            reps: state.reps,
            weightKg: state.weightKg,
            isResting: state.isResting,
            restSecondsRemaining: state.restSecondsRemaining,
            isPaused: state.isPaused,
          }
        : null,
    },
    'Integración de Amazon Alexa para Kynectia lista.'
  );
});

/**
 * POST /api/v1/alexa
 * Webhook principal compatible con Amazon Alexa Skills Kit (ASK v1).
 */
router.post('/', async (req: Request, res: Response) => {
  const verification = await verifyAlexaSignatureIfPresent(req);
  if (!verification.ok) {
    console.warn(`⚠️ Solicitud Alexa rechazada: ${verification.reason}`);
    return res.status(400).json({ success: false, message: verification.reason });
  }

  const envelope = req.body as AlexaRequestEnvelope;
  const reqType = envelope?.request?.type;
  const reqLocale = envelope?.request?.locale || 'unknown';
  const reqIntent = envelope?.request?.intent?.name || reqType || 'unknown';
  console.log(`🗣️ [Alexa] type=${reqType} intent=${reqIntent} locale=${reqLocale}`);

  if (reqType === 'SessionEndedRequest') {
    return res.status(200).json(buildAlexaResponse('', true));
  }

  const session = resolveSessionForAlexa();
  const live = session?.currentState && !session.currentState.isFinished ? session.currentState : null;
  const alexaTimerCtx = extractAlexaTimerContext(envelope);

  if (session && alexaTimerCtx) {
    rememberAlexaContext(session.sessionId, alexaTimerCtx.apiEndpoint, alexaTimerCtx.apiAccessToken, alexaTimerCtx.locale);
  }

  // Respuesta de Alexa cuando el usuario acepta/rechaza por voz el permiso de Temporizadores
  if (reqType === 'Connections.Response' && envelope.request?.name === 'AskFor') {
    const status = envelope.request?.payload?.status;
    if (status === 'ACCEPTED') {
      if (session) {
        const pending = consumePendingRestForPermission(session.sessionId);
        const restSecs = pending?.seconds || (live?.isResting ? live.restSecondsRemaining : 0);
        if (restSecs >= 5) {
          await createOrReplaceRestTimer(
            session.sessionId,
            restSecs,
            pending?.exerciseName || live?.exerciseName,
            false,
            alexaTimerCtx
          );
          return res.status(200).json(
            buildAlexaResponse(
              `Permiso activado. Inicié el temporizador de ${restSecs} segundos en tu pantalla y te avisaré al terminar el descanso.`,
              true
            )
          );
        }
      }
      return res.status(200).json(
        buildAlexaResponse('Permiso de temporizadores activado. Ahora verás el descanso en tu Echo Spot y te avisaré al finalizar.', true)
      );
    }
    return res.status(200).json(
      buildAlexaResponse('Entendido. Seguiré controlando tus series en Kynectia sin mostrar el temporizador en Alexa.', true)
    );
  }

  if (reqType === 'LaunchRequest') {
    if (live) {
      const restPart = live.isResting
        ? ` Estás descansando, te quedan ${live.restSecondsRemaining} segundos.`
        : '';
      return res.status(200).json(
        buildAlexaResponse(
          `Kynectia activo. Estás en ${live.exerciseName}, serie ${live.currentSetNumber} de ${live.totalSets}, con ${formatWeightSpoken(live.weightKg)} kilos y ${live.reps} repeticiones.${restPart} ¿Qué quieres hacer?`,
          false,
          'Puedes decir siguiente serie, siguiente ejercicio, salta descanso o pausa.'
        )
      );
    }
    return res.status(200).json(
      buildAlexaResponse(
        'Bienvenido a Kynectia. Puedes decirme empieza rutina y el nombre de tu rutina, o iniciar un entrenamiento en tu TV o celular para controlar series, descansos, peso y repeticiones.',
        false,
        '¿En qué te ayudo con tu entrenamiento?'
      )
    );
  }

  if (reqType !== 'IntentRequest' || !envelope.request?.intent?.name) {
    return res.status(200).json(
      buildAlexaResponse('No entendí la orden. Intenta decir siguiente serie, siguiente ejercicio o salta descanso.', true)
    );
  }

  const intentName = envelope.request.intent.name;
  const slots = envelope.request.intent.slots;

  // Intents integrados de Amazon que no requieren sesión activa
  if (intentName === 'AMAZON.HelpIntent') {
    return res.status(200).json(
      buildAlexaResponse(
        'Puedes decir: muéstrame el ejercicio sentadilla, tomé 250 mililitros de agua, qué rutina toca hoy, empieza rutina y el nombre, o durante un entrenamiento: siguiente serie, salta descanso, pon sesenta kilos, gira la pantalla, o termina el entrenamiento.',
        false,
        '¿Qué comando quieres enviar a Kynectia?'
      )
    );
  }

  if (intentName === 'AMAZON.StopIntent' || intentName === 'AMAZON.CancelIntent') {
    return res.status(200).json(buildAlexaResponse('Listo, sigue entrenando fuerte.', true));
  }

  if (intentName === 'AMAZON.FallbackIntent') {
    return res.status(200).json(
      buildAlexaResponse('No reconocí ese comando de Kynectia. Puedes decir siguiente serie, siguiente ejercicio o salta descanso.', true)
    );
  }

  // Confirmación Sí/No tras preguntar si desea empezar la rutina sugerida del día
  const sessionAttrs = envelope?.session?.attributes || {};
  if (intentName === 'AMAZON.YesIntent' && sessionAttrs.pendingRoutineId) {
    const pendingId = Number(sessionAttrs.pendingRoutineId);
    const pendingName = String(sessionAttrs.pendingRoutineName || 'tu rutina');
    if (!session) {
      return res.status(200).json(
        buildAlexaResponse('No encuentro una sesión de Kynectia vinculada. Abre la app en tu TV o celular primero.', true)
      );
    }
    if (live) {
      return res.status(200).json(
        buildAlexaResponse(`Ya tienes en curso la rutina ${live.routineName}. Termínala antes de empezar ${pendingName}.`, true)
      );
    }
    TvService.startRoutineRemotely(session.sessionId, pendingId, pendingName);
    return res.status(200).json(
      buildAlexaResponse(`Empezando la rutina ${pendingName}. ¡Mucho éxito!`, true)
    );
  }

  if (intentName === 'AMAZON.NoIntent' && sessionAttrs.pendingRoutineId) {
    return res.status(200).json(
      buildAlexaResponse('Entendido. Cuando quieras empezar, solo dímelo.', true)
    );
  }

  // 1) Mostrar información de un ejercicio sincronizado en TV y móvil
  if (intentName === 'ShowExerciseIntent') {
    if (!session) {
      return res.status(200).json(
        buildAlexaResponse('No encuentro una sesión de Kynectia vinculada. Abre la app en tu TV o celular primero.', true)
      );
    }
    const spokenExercise = String(slots?.exerciseName?.value || '').trim();
    if (!spokenExercise) {
      return res.status(200).json(
        buildAlexaResponse(
          'Dime el nombre del ejercicio que quieres ver, por ejemplo: muéstrame el ejercicio press de banca.',
          false,
          '¿Qué ejercicio quieres visualizar?'
        )
      );
    }
    const { match, suggestions } = await findExerciseBySpokenName(spokenExercise);
    if (!match) {
      const hint = suggestions.length > 0 ? ` Quizás buscabas: ${suggestions.join(', ')}.` : '';
      return res.status(200).json(
        buildAlexaResponse(`No encontré el ejercicio ${spokenExercise}.${hint}`, true)
      );
    }
    TvService.showExerciseRemotely(session.sessionId, match.id, match.name);
    return res.status(200).json(
      buildAlexaResponse(`Mostrando ${match.name} en tus pantallas.`, true)
    );
  }

  // 1B) Mostrar ejercicios filtrados por grupo muscular sincronizado en TV y móvil
  if (intentName === 'ShowMuscleExercisesIntent') {
    if (!session) {
      return res.status(200).json(
        buildAlexaResponse('No encuentro una sesión de Kynectia vinculada. Abre la app en tu TV o celular primero.', true)
      );
    }
    const spokenMuscle = String(slots?.muscleName?.value || '').trim();
    if (!spokenMuscle) {
      return res.status(200).json(
        buildAlexaResponse(
          'Dime de qué grupo muscular quieres ver ejercicios, por ejemplo: muéstrame ejercicios de espalda.',
          false,
          '¿De qué grupo muscular quieres ver ejercicios?'
        )
      );
    }
    const { match, available } = await findMuscleGroupBySpokenName(spokenMuscle);
    if (!match) {
      const hint = available.length > 0 ? ` Los grupos disponibles son: ${available.slice(0, 6).join(', ')}.` : '';
      return res.status(200).json(
        buildAlexaResponse(`No encontré el grupo muscular ${spokenMuscle}.${hint}`, true)
      );
    }
    TvService.showMuscleExercisesRemotely(session.sessionId, match.name);
    return res.status(200).json(
      buildAlexaResponse(`Mostrando ejercicios de ${match.name} en tus pantallas.`, true)
    );
  }

  // 2) Registrar consumo de agua automáticamente
  if (intentName === 'LogWaterIntent') {
    const userId = resolveAthleteIdForAlexa(session);
    if (!userId) {
      return res.status(200).json(
        buildAlexaResponse('No encuentro una cuenta de Kynectia vinculada para registrar el agua. Vincula tu app primero.', true)
      );
    }
    const amountMl = parseWaterAmountMl(slots);
    if (!amountMl) {
      return res.status(200).json(
        buildAlexaResponse(
          'No entendí la cantidad de agua. Por ejemplo di: tomé 250 mililitros de agua.',
          false,
          '¿Cuántos mililitros de agua tomaste?'
        )
      );
    }
    try {
      const entitlements = await PlansService.getUserSubscriptionEntitlements(userId);
      if (!entitlements.features.allowNutritionModule) {
        return res.status(200).json(
          buildAlexaResponse(`Tu plan ${entitlements.planName} no incluye el módulo de alimentación y agua.`, true)
        );
      }
      const date = todayGuayaquil();
      await pool.query(
        `INSERT INTO nutrition_water_logs (user_id, log_date, amount_ml) VALUES ($1, $2::date, $3);`,
        [userId, date, amountMl]
      );
      const totalRes = await pool.query(
        `SELECT COALESCE(SUM(amount_ml), 0)::int AS total_ml FROM nutrition_water_logs WHERE user_id = $1 AND log_date = $2::date;`,
        [userId, date]
      );
      const totalMl = Number(totalRes.rows[0]?.total_ml || amountMl);
      const nutritionVersion = syncManager.bumpNutrition();
      TvService.notifyUserEvent(userId, 'nutrition', { action: 'water', date, amountMl, nutritionVersion });
      return res.status(200).json(
        buildAlexaResponse(`Listo, registré ${amountMl} mililitros de agua. Hoy llevas ${totalMl} mililitros.`, true)
      );
    } catch (err) {
      console.warn('⚠️ Error registrando agua desde Alexa:', err);
      return res.status(200).json(
        buildAlexaResponse('Ocurrió un error al registrar el agua. Intenta nuevamente en unos segundos.', true)
      );
    }
  }

  // 3) Consultar qué rutina toca hoy según la sugerencia cíclica
  if (intentName === 'TodayRoutineIntent') {
    const userId = resolveAthleteIdForAlexa(session);
    if (!userId) {
      return res.status(200).json(
        buildAlexaResponse('No encuentro una cuenta de Kynectia vinculada. Abre la app y vincula tu cuenta primero.', true)
      );
    }
    try {
      const data = await WorkoutsService.getMyRoutines(userId);
      if (!data.cyclicRoutinesEnabled) {
        return res.status(200).json(
          buildAlexaResponse(
            'La sugerencia cíclica de rutinas está desactivada. Activa la opción de rutinas cíclicas en Ajustes de la app para que pueda decirte qué rutina toca hoy.',
            true
          )
        );
      }
      if (!data.suggestedNextRoutineId || !data.suggestedNextRoutineName) {
        return res.status(200).json(
          buildAlexaResponse(
            'Tienes activada la sugerencia cíclica, pero todavía no tienes rutinas agregadas en Mis Rutinas.',
            true
          )
        );
      }
      const rName = data.suggestedNextRoutineName;
      return res.status(200).json(
        buildAlexaResponse(
          `Hoy te toca la rutina ${rName}. ¿Deseas empezar esta rutina?`,
          false,
          `¿Quieres que inicie la rutina ${rName}? Di sí o no.`,
          {
            pendingRoutineId: data.suggestedNextRoutineId,
            pendingRoutineName: rName,
          }
        )
      );
    } catch (err) {
      console.warn('⚠️ Error consultando rutina del día desde Alexa:', err);
      return res.status(200).json(
        buildAlexaResponse('No pude consultar la rutina de hoy en este momento. Intenta de nuevo.', true)
      );
    }
  }

  // Comandos que solo requieren TV vinculada (iniciar rutina, rotar pantalla y música)
  if (intentName === 'StartRoutineIntent') {
    if (!session) {
      return res.status(200).json(
        buildAlexaResponse('No encuentro una sesión de Kynectia vinculada. Abre la app en tu TV o celular primero.', true)
      );
    }
    if (live) {
      return res.status(200).json(
        buildAlexaResponse(
          `Ya tienes en curso la rutina ${live.routineName}. Termina el entrenamiento actual antes de empezar otra rutina.`,
          true
        )
      );
    }
    const spokenRoutine = (slots?.routineName?.value || '').trim();
    if (!spokenRoutine) {
      return res.status(200).json(
        buildAlexaResponse('Dime el nombre de la rutina que quieres empezar, por ejemplo: empieza rutina pecho y tríceps.', false)
      );
    }

    const { match, available } = await findRoutineBySpokenName(spokenRoutine, session);
    if (!match) {
      const listHint = available.length > 0
        ? ` Tus rutinas disponibles son: ${available.slice(0, 5).join(', ')}.`
        : '';
      return res.status(200).json(
        buildAlexaResponse(`No encontré una rutina llamada ${spokenRoutine}.${listHint}`, true)
      );
    }

    TvService.startRoutineRemotely(session.sessionId, match.id, match.name);
    return res.status(200).json(
      buildAlexaResponse(`Empezando rutina ${match.name}. ¡Mucho éxito!`, true)
    );
  }

  if (intentName === 'RotateTvIntent') {
    if (!session) {
      return res.status(200).json(buildAlexaResponse('No encuentro una pantalla Kynectia TV vinculada.', true));
    }
    TvService.rotateScreen(session.sessionId);
    return res.status(200).json(buildAlexaResponse('Girando la pantalla de Kynectia.', true));
  }

  if (intentName === 'MusicControlIntent') {
    if (!session) {
      return res.status(200).json(buildAlexaResponse('No encuentro una sesión de Kynectia vinculada para controlar la música.', true));
    }
    const rawAction = (slots?.musicAction?.value || '').toLowerCase();
    let action: 'PLAY_PAUSE' | 'NEXT' | 'PREVIOUS' | 'VOLUME_UP' | 'VOLUME_DOWN' = 'PLAY_PAUSE';
    let reply = 'Alternando reproducción de música.';

    if (rawAction.includes('siguiente') || rawAction.includes('cambia') || rawAction.includes('adelanta')) {
      action = 'NEXT';
      reply = 'Siguiente canción.';
    } else if (rawAction.includes('anterior') || rawAction.includes('atrás') || rawAction.includes('atras')) {
      action = 'PREVIOUS';
      reply = 'Canción anterior.';
    } else if (rawAction.includes('sube') || rawAction.includes('más alto') || rawAction.includes('mas alto')) {
      action = 'VOLUME_UP';
      reply = 'Subiendo el volumen.';
    } else if (rawAction.includes('baja') || rawAction.includes('menos')) {
      action = 'VOLUME_DOWN';
      reply = 'Bajando el volumen.';
    }

    TvService.sendMediaControl(session.sessionId, action);
    return res.status(200).json(buildAlexaResponse(reply, true));
  }

  // A partir de aquí se requiere un entrenamiento activo en curso
  if (!session || !live) {
    return res.status(200).json(
      buildAlexaResponse(
        'No encuentro un entrenamiento activo en Kynectia en este momento. Inicia una rutina en tu TV o en tu celular, o dime empieza rutina y el nombre.',
        true
      )
    );
  }

  switch (intentName) {
    case 'NextSetIntent': {
      if (live.isResting) {
        TvService.pushCommand(session.sessionId, 'SKIP_REST');
        await cancelRestTimer(session.sessionId, alexaTimerCtx);
        return res.status(200).json(
          buildAlexaResponse(`Descanso saltado. Vamos con la serie ${live.currentSetNumber} de ${live.exerciseName}.`, true)
        );
      }
      TvService.pushCommand(session.sessionId, 'LOG_SET');
      const isLastSet = live.currentSetNumber >= live.totalSets;
      const restSec = Math.max(5, live.restSecondsTotal || 60);
      const timerRes = await createOrReplaceRestTimer(
        session.sessionId,
        restSec,
        live.exerciseName,
        isLastSet,
        alexaTimerCtx
      );

      if (!timerRes.ok && timerRes.needsPermission) {
        setPendingRestForPermission(session.sessionId, restSec, live.exerciseName);
        return res.status(200).json(
          buildAskTimerPermissionResponse(
            'Empieza descanso. Autoriza el permiso de temporizadores para verlo en pantalla.'
          )
        );
      }

      return res.status(200).json(buildAlexaResponse('Empieza descanso.', true));
    }

    case 'SkipRestIntent': {
      TvService.pushCommand(session.sessionId, 'SKIP_REST');
      await cancelRestTimer(session.sessionId, alexaTimerCtx);
      return res.status(200).json(buildAlexaResponse('Descanso saltado. Listo para la siguiente serie.', true));
    }

    case 'NextExerciseIntent': {
      TvService.pushCommand(session.sessionId, 'NEXT_EXERCISE');
      await cancelRestTimer(session.sessionId, alexaTimerCtx);
      return res.status(200).json(buildAlexaResponse('Pasando al siguiente ejercicio.', true));
    }

    case 'PreviousExerciseIntent': {
      TvService.pushCommand(session.sessionId, 'PREV_EXERCISE');
      await cancelRestTimer(session.sessionId, alexaTimerCtx);
      return res.status(200).json(buildAlexaResponse('Volviendo al ejercicio anterior.', true));
    }

    case 'PauseWorkoutIntent': {
      if (live.isPaused) {
        return res.status(200).json(buildAlexaResponse('El entrenamiento ya está en pausa.', true));
      }
      TvService.pushCommand(session.sessionId, 'TOGGLE_PAUSE');
      if (live.isResting) {
        await pauseRestTimer(session.sessionId, alexaTimerCtx);
      }
      return res.status(200).json(buildAlexaResponse('Entrenamiento en pausa.', true));
    }

    case 'ResumeWorkoutIntent': {
      if (!live.isPaused) {
        return res.status(200).json(buildAlexaResponse('El entrenamiento ya está en marcha.', true));
      }
      TvService.pushCommand(session.sessionId, 'TOGGLE_PAUSE');
      if (live.isResting) {
        await resumeRestTimer(session.sessionId, alexaTimerCtx);
      }
      return res.status(200).json(buildAlexaResponse('Reanudando el entrenamiento.', true));
    }

    case 'AddSetIntent': {
      TvService.pushCommand(session.sessionId, 'ADD_SET');
      return res.status(200).json(
        buildAlexaResponse(`Serie agregada. Ahora tienes ${live.totalSets + 1} series en ${live.exerciseName}.`, true)
      );
    }

    case 'SetWeightIntent': {
      const weight = parseSlotNumber(slots, 'weight', 'amount');
      if (weight === null || weight < 0) {
        return res.status(200).json(buildAlexaResponse('No escuché el peso. Por ejemplo di: pon sesenta kilos.', true));
      }
      TvService.pushCommand(session.sessionId, `SET_WEIGHT:${weight}`);
      return res.status(200).json(
        buildAlexaResponse(`Peso ajustado a ${formatWeightSpoken(weight)} kilos.`, true)
      );
    }

    case 'AdjustWeightIntent': {
      const rawDir = (slots?.direction?.value || '').toLowerCase();
      const deltaVal = parseSlotNumber(slots, 'delta', 'weight', 'amount') ?? 2.5;
      const isDecrease = rawDir.includes('baja') || rawDir.includes('quita') || rawDir.includes('resta') || rawDir.includes('menos');
      const nextWeight = Math.max(0, Math.round((live.weightKg + (isDecrease ? -deltaVal : deltaVal)) * 10) / 10);
      TvService.pushCommand(session.sessionId, `SET_WEIGHT:${nextWeight}`);
      return res.status(200).json(
        buildAlexaResponse(`Peso ajustado a ${formatWeightSpoken(nextWeight)} kilos.`, true)
      );
    }

    case 'SetRepsIntent': {
      const reps = parseSlotNumber(slots, 'reps', 'amount');
      if (reps === null || reps < 1) {
        return res.status(200).json(buildAlexaResponse('No escuché las repeticiones. Por ejemplo di: pon doce repeticiones.', true));
      }
      const intReps = Math.round(reps);
      TvService.pushCommand(session.sessionId, `SET_REPS:${intReps}`);
      return res.status(200).json(buildAlexaResponse(`Repeticiones ajustadas a ${intReps}.`, true));
    }

    case 'AdjustRestIntent': {
      const seconds = parseSlotNumber(slots, 'seconds', 'amount') ?? 15;
      const rawDir = (slots?.direction?.value || '').toLowerCase();
      const intSec = Math.max(5, Math.round(seconds));
      if (rawDir.includes('pon') || rawDir.includes('cambia') || rawDir.includes('ajusta')) {
        TvService.pushCommand(session.sessionId, `SET_REST:${intSec}`);
        return res.status(200).json(buildAlexaResponse(`Descanso configurado en ${intSec} segundos.`, true));
      }
      const isDecrease = rawDir.includes('quita') || rawDir.includes('resta') || rawDir.includes('baja') || rawDir.includes('menos');
      const delta = isDecrease ? -intSec : intSec;
      TvService.pushCommand(session.sessionId, `ADJUST_REST:${delta}`);
      if (live.isResting) {
        const nextRem = Math.max(0, live.restSecondsRemaining + delta);
        if (nextRem >= 5) {
          await createOrReplaceRestTimer(
            session.sessionId,
            nextRem,
            live.exerciseName,
            live.currentSetNumber >= live.totalSets,
            alexaTimerCtx
          );
        } else {
          await cancelRestTimer(session.sessionId, alexaTimerCtx);
        }
      }
      return res.status(200).json(
        buildAlexaResponse(
          isDecrease ? `Se restaron ${intSec} segundos al descanso.` : `Se agregaron ${intSec} segundos al descanso.`,
          true
        )
      );
    }

    case 'RepeatSetIntent': {
      const setNumber = parseSlotNumber(slots, 'setNumber', 'amount');
      if (setNumber === null || setNumber < 1) {
        return res.status(200).json(buildAlexaResponse('Dime el número de serie que quieres repetir, por ejemplo serie dos.', true));
      }
      const target = Math.min(Math.max(1, Math.round(setNumber)), Math.max(1, live.totalSets));
      TvService.pushCommand(session.sessionId, `SELECT_SET:${target}`);
      await cancelRestTimer(session.sessionId, alexaTimerCtx);
      return res.status(200).json(buildAlexaResponse(`Serie ${target} seleccionada en ${live.exerciseName}.`, true));
    }

    case 'WorkoutStatusIntent': {
      const elapsedStr = formatDurationSpoken(live.elapsedWorkoutSeconds);
      const restPart = live.isResting
        ? ` Estás en descanso y te quedan ${live.restSecondsRemaining} segundos.`
        : '';
      const pausePart = live.isPaused ? ' El entrenamiento está en pausa.' : '';
      return res.status(200).json(
        buildAlexaResponse(
          `Estás en ${live.exerciseName}, ejercicio ${live.currentExerciseIndex + 1} de ${live.totalExercises}, serie ${live.currentSetNumber} de ${live.totalSets}, con ${formatWeightSpoken(live.weightKg)} kilos y ${live.reps} repeticiones. Llevas ${elapsedStr}.${restPart}${pausePart}`,
          true
        )
      );
    }

    case 'FinishWorkoutIntent': {
      TvService.pushCommand(session.sessionId, 'FINISH_WORKOUT');
      await cancelRestTimer(session.sessionId, alexaTimerCtx);
      return res.status(200).json(buildAlexaResponse('Entrenamiento terminado y guardado en tu historial. ¡Buen trabajo!', true));
    }

    case 'DiscardWorkoutIntent': {
      TvService.pushCommand(session.sessionId, 'DISCARD_WORKOUT');
      await cancelRestTimer(session.sessionId, alexaTimerCtx);
      return res.status(200).json(buildAlexaResponse('Entrenamiento terminado sin guardar.', true));
    }

    default:
      return res.status(200).json(
        buildAlexaResponse('No reconozco ese comando en Kynectia. Intenta decir siguiente serie o siguiente ejercicio.', true)
      );
  }
});

export default router;
