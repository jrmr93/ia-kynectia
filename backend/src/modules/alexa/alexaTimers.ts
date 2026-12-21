import https from 'https';
import { URL } from 'url';

export interface AlexaTimerContext {
  apiEndpoint: string;
  apiAccessToken: string;
  locale: string;
  updatedAt: number;
}

export type TimerOperationResult =
  | { ok: true; timerId?: string }
  | { ok: false; needsPermission?: boolean; statusCode?: number; error?: string };

// Tiempo tras llegar a 00:00 para dejar que Alexa termine de decir "Termina descanso" y luego auto-apagar el timer
const AUTO_STOP_AFTER_RING_MS = (() => {
  const parsed = parseInt(process.env.ALEXA_TIMER_RING_MS || '4500', 10);
  return Number.isFinite(parsed) && parsed >= 2000 ? parsed : 4500;
})();

interface SessionTimerTracking {
  context?: AlexaTimerContext;
  activeTimerId?: string;
  autoDismissHandle?: NodeJS.Timeout;
  timerStartedAtMs?: number;
  timerRemainingMs?: number;
  pendingRestSeconds?: number;
  pendingExerciseName?: string;
  lastCreatedAtMs?: number;
  creatingInFlight?: boolean;
}

const sessionTimers = new Map<string, SessionTimerTracking>();

function clearAutoDismiss(tracking: SessionTimerTracking) {
  if (tracking.autoDismissHandle) {
    clearTimeout(tracking.autoDismissHandle);
    tracking.autoDismissHandle = undefined;
  }
}

function scheduleAutoDismiss(sessionId: string, timerId: string, remainingMs: number) {
  const tracking = getTracking(sessionId);
  clearAutoDismiss(tracking);

  const safeRemainingMs = Math.max(0, remainingMs);
  tracking.timerStartedAtMs = Date.now();
  tracking.timerRemainingMs = safeRemainingMs;

  const delayMs = safeRemainingMs + AUTO_STOP_AFTER_RING_MS;
  tracking.autoDismissHandle = setTimeout(async () => {
    const current = sessionTimers.get(sessionId);
    if (!current || current.activeTimerId !== timerId) return;
    current.autoDismissHandle = undefined;
    current.activeTimerId = undefined;
    current.timerStartedAtMs = undefined;
    current.timerRemainingMs = undefined;

    const ctx = current.context;
    if (!ctx) return;
    try {
      // Borrar todos los temporizadores activos de la skill para garantizar que no quede ninguno sonando
      const res = await alexaApiRequest(ctx.apiEndpoint, ctx.apiAccessToken, 'DELETE', '/v1/alerts/timers');
      console.log(`🔕 [AlexaTimer] Temporizador ${timerId} auto-apagado tras anunciar fin de descanso (HTTP ${res.statusCode})`);
    } catch (err: any) {
      console.warn(`⚠️ [AlexaTimer] Error al auto-apagar temporizador ${timerId}:`, err?.message);
    }
  }, delayMs);

  if (tracking.autoDismissHandle.unref) {
    tracking.autoDismissHandle.unref();
  }
}

function getTracking(sessionId: string): SessionTimerTracking {
  let t = sessionTimers.get(sessionId);
  if (!t) {
    t = {};
    sessionTimers.set(sessionId, t);
  }
  return t;
}

export function rememberAlexaContext(
  sessionId: string | null | undefined,
  apiEndpoint?: string,
  apiAccessToken?: string,
  locale?: string
) {
  if (!sessionId || !apiEndpoint || !apiAccessToken) return;
  const tracking = getTracking(sessionId);
  tracking.context = {
    apiEndpoint: apiEndpoint.replace(/\/+$/, ''),
    apiAccessToken,
    locale: locale || 'es-US',
    updatedAt: Date.now(),
  };
}

export function setPendingRestForPermission(sessionId: string, seconds: number, exerciseName?: string) {
  const tracking = getTracking(sessionId);
  tracking.pendingRestSeconds = seconds;
  tracking.pendingExerciseName = exerciseName;
}

export function consumePendingRestForPermission(sessionId: string): { seconds: number; exerciseName?: string } | null {
  const tracking = sessionTimers.get(sessionId);
  if (!tracking || !tracking.pendingRestSeconds) return null;
  const result = { seconds: tracking.pendingRestSeconds, exerciseName: tracking.pendingExerciseName };
  tracking.pendingRestSeconds = undefined;
  tracking.pendingExerciseName = undefined;
  return result;
}

function formatIsoDuration(totalSeconds: number): string {
  const clamped = Math.max(5, Math.min(3600, Math.round(totalSeconds)));
  const mins = Math.floor(clamped / 60);
  const secs = clamped % 60;
  if (mins > 0 && secs > 0) return `PT${mins}M${secs}S`;
  if (mins > 0) return `PT${mins}M`;
  return `PT${secs}S`;
}

function alexaApiRequest(
  apiEndpoint: string,
  apiAccessToken: string,
  method: 'GET' | 'POST' | 'DELETE',
  apiPath: string,
  body?: any
): Promise<{ statusCode: number; body: any }> {
  return new Promise((resolve, reject) => {
    try {
      const parsed = new URL(`${apiEndpoint}${apiPath}`);
      const payload = body !== undefined ? Buffer.from(JSON.stringify(body), 'utf8') : null;
      const headers: Record<string, string | number> = {
        Authorization: `Bearer ${apiAccessToken}`,
        Accept: 'application/json',
      };
      if (payload) {
        headers['Content-Type'] = 'application/json';
        headers['Content-Length'] = payload.length;
      }

      const req = https.request(
        {
          hostname: parsed.hostname,
          port: parsed.port || 443,
          path: parsed.pathname + parsed.search,
          method,
          family: 4,
          headers,
        },
        (res) => {
          const chunks: Buffer[] = [];
          res.on('data', (c) => chunks.push(Buffer.isBuffer(c) ? c : Buffer.from(c)));
          res.on('end', () => {
            const raw = Buffer.concat(chunks).toString('utf8');
            let parsedBody: any = raw;
            try {
              parsedBody = raw ? JSON.parse(raw) : null;
            } catch {
              // mantener texto plano si no es JSON
            }
            resolve({ statusCode: res.statusCode || 0, body: parsedBody });
          });
        }
      );

      req.setTimeout(3500, () => {
        req.destroy(new Error('Timeout llamando a Alexa Timers API'));
      });
      req.on('error', reject);
      if (payload) req.write(payload);
      req.end();
    } catch (err) {
      reject(err);
    }
  });
}

function resolveContext(sessionId: string, override?: AlexaTimerContext): AlexaTimerContext | null {
  if (override?.apiEndpoint && override?.apiAccessToken) {
    rememberAlexaContext(sessionId, override.apiEndpoint, override.apiAccessToken, override.locale);
    return override;
  }
  const stored = sessionTimers.get(sessionId)?.context;
  if (!stored) return null;
  // Los tokens de sesión de Alexa caducan tras unos minutos; si tiene más de 15 min evitar llamadas inútiles
  if (Date.now() - stored.updatedAt > 15 * 60 * 1000) return null;
  return stored;
}

/**
 * Cancela el temporizador de descanso activo en Alexa (si existe) para que no suene
 * al saltar el descanso, cambiar de ejercicio o terminar el entrenamiento.
 */
export async function cancelRestTimer(sessionId: string, overrideCtx?: AlexaTimerContext): Promise<TimerOperationResult> {
  const ctx = resolveContext(sessionId, overrideCtx);
  if (!ctx) return { ok: false, error: 'Sin contexto Alexa activo' };

  const tracking = getTracking(sessionId);
  clearAutoDismiss(tracking);
  const timerId = tracking.activeTimerId;
  tracking.activeTimerId = undefined;
  tracking.timerStartedAtMs = undefined;
  tracking.timerRemainingMs = undefined;

  try {
    // Borrar siempre todos los temporizadores de esta skill para evitar duplicados huérfanos
    const res = await alexaApiRequest(ctx.apiEndpoint, ctx.apiAccessToken, 'DELETE', '/v1/alerts/timers');
    if (res.statusCode === 401 || res.statusCode === 403) {
      return { ok: false, needsPermission: true, statusCode: res.statusCode };
    }
    return { ok: (res.statusCode >= 200 && res.statusCode < 300) || res.statusCode === 404, statusCode: res.statusCode };
  } catch (err: any) {
    return { ok: false, error: err?.message };
  }
}

/**
 * Crea (o reemplaza) un único temporizador VISIBLE en la pantalla del Echo Spot / Echo Show
 * que al llegar a 00:00 dice "Termina descanso" y luego se auto-apaga sin intervención.
 */
export async function createOrReplaceRestTimer(
  sessionId: string,
  restSeconds: number,
  exerciseName?: string,
  _isLastSet = false,
  overrideCtx?: AlexaTimerContext
): Promise<TimerOperationResult> {
  const ctx = resolveContext(sessionId, overrideCtx);
  if (!ctx) return { ok: false, error: 'Sin contexto Alexa activo' };

  const clampedSec = Math.max(5, Math.round(restSeconds));
  const tracking = getTracking(sessionId);

  // Evitar doble creación simultánea (race condition entre comando de voz y tv/state SSE)
  if (tracking.creatingInFlight) {
    return { ok: true, timerId: tracking.activeTimerId };
  }
  tracking.creatingInFlight = true;
  tracking.lastCreatedAtMs = Date.now();
  clearAutoDismiss(tracking);

  try {
    // Garantizar que nunca haya más de un temporizador activo en el Echo Spot
    await alexaApiRequest(ctx.apiEndpoint, ctx.apiAccessToken, 'DELETE', '/v1/alerts/timers').catch(() => {});
    tracking.activeTimerId = undefined;

    const label = exerciseName
      ? `Descanso ${exerciseName}`.slice(0, 40)
      : 'Descanso';

    const body = {
      duration: formatIsoDuration(clampedSec),
      timerLabel: label,
      creationBehavior: {
        displayExperience: {
          visibility: 'VISIBLE',
        },
      },
      triggeringBehavior: {
        operation: {
          type: 'ANNOUNCE',
          textToAnnounce: [
            { locale: ctx.locale || 'es-MX', text: 'Termina descanso.' },
          ],
        },
        notificationConfig: {
          // playAudible: false hace que Alexa diga "Termina descanso." inmediatamente al llegar a 00:00
          // sin quedarse pitando esperando "Alexa, para"
          playAudible: false,
        },
      },
    };

    const res = await alexaApiRequest(ctx.apiEndpoint, ctx.apiAccessToken, 'POST', '/v1/alerts/timers', body);
    if (res.statusCode === 401 || res.statusCode === 403) {
      return { ok: false, needsPermission: true, statusCode: res.statusCode };
    }
    if (res.statusCode >= 200 && res.statusCode < 300) {
      const id = res.body?.id;
      tracking.activeTimerId = id;
      tracking.lastCreatedAtMs = Date.now();
      console.log(`⏱️ [AlexaTimer] Único temporizador creado (${clampedSec}s, id=${id})`);
      if (id) {
        scheduleAutoDismiss(sessionId, id, clampedSec * 1000);
      }
      return { ok: true, timerId: id };
    }
    console.warn(`⚠️ Alexa Timers API respondió HTTP ${res.statusCode}:`, JSON.stringify(res.body));
    return { ok: false, statusCode: res.statusCode, error: JSON.stringify(res.body) };
  } catch (err: any) {
    console.warn(`⚠️ Error creando temporizador en Alexa:`, err?.message);
    return { ok: false, error: err?.message };
  } finally {
    tracking.creatingInFlight = false;
  }
}

export async function pauseRestTimer(sessionId: string, overrideCtx?: AlexaTimerContext): Promise<TimerOperationResult> {
  const ctx = resolveContext(sessionId, overrideCtx);
  const tracking = sessionTimers.get(sessionId);
  const timerId = tracking?.activeTimerId;
  if (!ctx || !tracking || !timerId) return { ok: false };

  clearAutoDismiss(tracking);
  if (tracking.timerStartedAtMs && tracking.timerRemainingMs !== undefined) {
    const elapsed = Math.max(0, Date.now() - tracking.timerStartedAtMs);
    tracking.timerRemainingMs = Math.max(0, tracking.timerRemainingMs - elapsed);
    tracking.timerStartedAtMs = undefined;
  }

  try {
    const res = await alexaApiRequest(ctx.apiEndpoint, ctx.apiAccessToken, 'POST', `/v1/alerts/timers/${encodeURIComponent(timerId)}/pause`);
    return { ok: res.statusCode >= 200 && res.statusCode < 300, statusCode: res.statusCode };
  } catch (err: any) {
    return { ok: false, error: err?.message };
  }
}

export async function resumeRestTimer(sessionId: string, overrideCtx?: AlexaTimerContext): Promise<TimerOperationResult> {
  const ctx = resolveContext(sessionId, overrideCtx);
  const tracking = sessionTimers.get(sessionId);
  const timerId = tracking?.activeTimerId;
  if (!ctx || !tracking || !timerId) return { ok: false };
  try {
    const res = await alexaApiRequest(ctx.apiEndpoint, ctx.apiAccessToken, 'POST', `/v1/alerts/timers/${encodeURIComponent(timerId)}/resume`);
    if (res.statusCode >= 200 && res.statusCode < 300 && tracking.timerRemainingMs !== undefined) {
      scheduleAutoDismiss(sessionId, timerId, tracking.timerRemainingMs);
    }
    return { ok: res.statusCode >= 200 && res.statusCode < 300, statusCode: res.statusCode };
  } catch (err: any) {
    return { ok: false, error: err?.message };
  }
}

/**
 * Sincroniza en segundo plano transiciones de descanso iniciadas desde el celular o la TV
 * mientras el token de sesión de Alexa siga vigente.
 */
export function syncRestTransitionFromWorkoutState(
  sessionId: string,
  prev: { isResting: boolean; restSecondsRemaining: number; isPaused: boolean; isFinished: boolean } | undefined,
  next: { isResting: boolean; restSecondsRemaining: number; restSecondsTotal: number; exerciseName: string; currentSetNumber: number; totalSets: number; isPaused: boolean; isFinished: boolean }
) {
  const tracking = sessionTimers.get(sessionId);
  if (!tracking?.context) return;
  if (Date.now() - tracking.context.updatedAt > 10 * 60 * 1000) return;

  // Evitar duplicar si Alexa acaba de crear (o está creando) el timer por comando de voz
  const justCreatedByVoice =
    Boolean(tracking.creatingInFlight) ||
    Boolean(tracking.lastCreatedAtMs && Date.now() - tracking.lastCreatedAtMs < 8000);

  if (next.isFinished) {
    if (tracking.activeTimerId) {
      void cancelRestTimer(sessionId);
    }
    return;
  }

  // Transición: comenzó el descanso desde móvil/TV
  if (!prev?.isResting && next.isResting && next.restSecondsRemaining >= 5 && !justCreatedByVoice) {
    const isLastSet = next.currentSetNumber >= next.totalSets;
    void createOrReplaceRestTimer(sessionId, next.restSecondsRemaining, next.exerciseName, isLastSet);
    return;
  }

  // Transición: terminó o se saltó el descanso desde móvil/TV
  if (prev?.isResting && !next.isResting && tracking.activeTimerId) {
    // Si se saltó manualmente (>2s restantes), cancelar de inmediato.
    // Si llegó a 00:00 naturalmente, dejar que autoDismissHandle lo apague tras los 3 tonos.
    if ((prev.restSecondsRemaining || 0) > 2) {
      void cancelRestTimer(sessionId);
    }
    return;
  }

  // Pausa / reanudación del descanso desde móvil/TV
  if (next.isResting && prev && prev.isPaused !== next.isPaused && tracking.activeTimerId) {
    if (next.isPaused) {
      void pauseRestTimer(sessionId);
    } else {
      void resumeRestTimer(sessionId);
    }
    return;
  }

  // Ajuste manual de tiempo de descanso (+15s / -15s) desde móvil/TV mientras corre
  if (prev?.isResting && next.isResting && !justCreatedByVoice) {
    const diff = Math.abs(next.restSecondsRemaining - prev.restSecondsRemaining);
    if (diff >= 5 && next.restSecondsRemaining >= 5) {
      const isLastSet = next.currentSetNumber >= next.totalSets;
      void createOrReplaceRestTimer(sessionId, next.restSecondsRemaining, next.exerciseName, isLastSet);
    }
  }
}
