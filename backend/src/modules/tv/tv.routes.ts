import { Router, Request, Response } from 'express';
import { z } from 'zod';
import { validateRequest } from '../../middleware/validate';
import { sendSuccess, sendError } from '../../utils/response';
import { pool } from '../../database/pool';
import { syncManager } from '../../utils/syncManager';
import { PlansService } from '../plans/plans.service';
import { cancelRestTimer, syncRestTransitionFromWorkoutState } from '../alexa/alexaTimers';
import fs from 'fs';
import https from 'https';
import path from 'path';

export interface TvMediaNowPlaying {
  origin: 'mobile' | 'tv';
  isPlaying: boolean;
  title?: string | null;
  artist?: string | null;
  sourceAppName?: string | null;
  artworkBase64?: string | null;
  artworkUrl?: string | null;
  updatedAt: number;
}

const artworkUrlCache = new Map<string, string | null>();

function lookupItunesArtworkUrlIpv4(title?: string | null, artist?: string | null): Promise<string | null> {
  const cleanTitle = (title || '').trim();
  const cleanArtist = (artist || '').trim();
  if (!cleanTitle) return Promise.resolve(null);

  const cacheKey = `${cleanTitle.toLowerCase()}|${cleanArtist.toLowerCase()}`;
  if (artworkUrlCache.has(cacheKey)) {
    return Promise.resolve(artworkUrlCache.get(cacheKey) || null);
  }

  const term = cleanArtist ? `${cleanTitle} ${cleanArtist}` : cleanTitle;
  const queryPath = `/search?term=${encodeURIComponent(term)}&entity=song&limit=1`;

  return new Promise((resolve) => {
    const req = https.request(
      {
        hostname: 'itunes.apple.com',
        port: 443,
        path: queryPath,
        method: 'GET',
        family: 4,
        headers: {
          'User-Agent': 'KynectiaMusic/1.0',
          Accept: 'application/json',
        },
      },
      (res) => {
        const chunks: Buffer[] = [];
        res.on('data', (c) => chunks.push(Buffer.isBuffer(c) ? c : Buffer.from(c)));
        res.on('end', () => {
          try {
            const json: any = JSON.parse(Buffer.concat(chunks).toString('utf8'));
            const first = json?.results?.[0];
            const rawUrl: string | undefined = first?.artworkUrl100 || first?.artworkUrl60;
            const hdUrl = rawUrl ? rawUrl.replace(/100x100bb|60x60bb/i, '300x300bb') : null;
            artworkUrlCache.set(cacheKey, hdUrl);
            resolve(hdUrl);
          } catch {
            artworkUrlCache.set(cacheKey, null);
            resolve(null);
          }
        });
      }
    );
    req.setTimeout(3000, () => {
      req.destroy();
      resolve(null);
    });
    req.on('error', () => resolve(null));
    req.end();
  });
}

export interface TvWorkoutState {
  routineName: string;
  exerciseName: string;
  exerciseNameEn?: string | null;
  demoImageUrl?: string | null;
  demoVideoUrl?: string | null;
  executionInstructions?: string | null;
  safetyRecommendations?: string | null;
  equipmentNames?: string[];
  currentExerciseIndex: number;
  totalExercises: number;
  currentSetNumber: number;
  totalSets: number;
  completedSetsCount?: number;
  completedSetNumbers?: number[];
  reps: number;
  weightKg: number;
  isResting: boolean;
  restSecondsRemaining: number;
  restSecondsTotal: number;
  elapsedWorkoutSeconds: number;
  isPaused: boolean;
  isFinished: boolean;
  controllerSource?: 'mobile' | 'tv';
  summary?: {
    totalDurationSeconds: number;
    totalSetsCompleted: number;
    totalVolumeKg: number;
  } | null;
  clientSeq?: number;
  serverTimestamp: number;
  lastUpdated: number;
}

export interface TvRemoteCommand {
  id: string;
  command: string;
  timestamp: number;
}

export interface TvSession {
  sessionId: string;
  pinCode: string;
  qrPayload: string;
  createdAt: number;
  expiresAt: number;
  isPaired: boolean;
  pairedAthleteId?: number;
  pairedAthleteName?: string;
  pairedAthleteEmail?: string;
  userRoutines?: any[];
  currentState?: TvWorkoutState;
  pendingCommands?: TvRemoteCommand[];
  pendingTvCommands?: TvRemoteCommand[];
  rotateCount?: number;
  orientation?: string;
  themeMode?: 'light' | 'dark';
  uiTheme?: string;
  unpairedByMobile?: boolean;
  mediaState?: TvMediaNowPlaying;
  lastMobilePollAt?: number;
  lastTvHeartbeatAt?: number;
  mobileMedia?: TvMediaNowPlaying;
  tvMedia?: TvMediaNowPlaying;
  activeMedia?: TvMediaNowPlaying;
}

// Almacén de sesiones de TV activas
const tvSessions = new Map<string, TvSession>();
const pinIndex = new Map<string, string>(); // pinCode -> sessionId
const CACHE_FILE = path.join(process.cwd(), 'uploads', 'tv_sessions_cache.json');

// Clientes SSE conectados en tiempo real (latencia < 15ms)
const tvStreamClients = new Map<string, Set<Response>>();
const mobileCommandClients = new Map<string, Set<Response>>();

let lastDiskSaveMs = 0;
let pendingSaveTimer: NodeJS.Timeout | null = null;

function broadcastSse(clientMap: Map<string, Set<Response>>, sessionId: string, eventName: string, payload: any) {
  const clients = clientMap.get(sessionId);
  if (!clients || clients.size === 0) return;
  const serialized = `event: ${eventName}\ndata: ${JSON.stringify(payload)}\n\n`;
  for (const res of Array.from(clients)) {
    try {
      res.write(serialized);
      // Si existe flush (compresión), forzar envío inmediato
      if (typeof (res as any).flush === 'function') {
        (res as any).flush();
      }
    } catch {
      clients.delete(res);
    }
  }
}

function saveSessionsToDisk(immediate = true) {
  const now = Date.now();
  if (!immediate && now - lastDiskSaveMs < 8000) {
    if (!pendingSaveTimer) {
      pendingSaveTimer = setTimeout(() => {
        pendingSaveTimer = null;
        saveSessionsToDisk(true);
      }, 8000);
      if (pendingSaveTimer.unref) pendingSaveTimer.unref();
    }
    return;
  }

  lastDiskSaveMs = now;
  try {
    const dir = path.dirname(CACHE_FILE);
    if (!fs.existsSync(dir)) {
      fs.mkdirSync(dir, { recursive: true });
    }
    const list = Array.from(tvSessions.values());
    fs.writeFileSync(CACHE_FILE, JSON.stringify(list, null, 2), 'utf-8');
  } catch (err) {
    console.error('Error guardando caché de sesiones TV:', err);
  }
}

function loadSessionsFromDisk() {
  try {
    if (fs.existsSync(CACHE_FILE)) {
      const data = fs.readFileSync(CACHE_FILE, 'utf-8');
      const list = JSON.parse(data) as TvSession[];
      const now = Date.now();
      for (const s of list) {
        // Las sesiones vinculadas a una cuenta permanecen indefinidamente hasta cierre manual de sesión
        if (s && s.sessionId && (s.isPaired || s.expiresAt > now)) {
          // Limpiar entrenamientos en vivo huérfanos de más de 15 minutos sin actualización tras reinicios
          if (s.currentState && s.currentState.lastUpdated && now - s.currentState.lastUpdated > 15 * 60 * 1000) {
            s.currentState = undefined;
          }
          tvSessions.set(s.sessionId, s);
          if (s.pinCode) {
            pinIndex.set(s.pinCode, s.sessionId);
          }
        }
      }
    }
  } catch (err) {
    console.error('Error cargando caché de sesiones TV:', err);
  }
}

// Cargar sesiones persistentes al iniciar el servidor
loadSessionsFromDisk();

// Limpieza periódica de sesiones no vinculadas expiradas
const cleanupTimer = setInterval(() => {
  const now = Date.now();
  let changed = false;
  for (const [id, session] of tvSessions.entries()) {
    if (!session.isPaired && session.expiresAt < now) {
      pinIndex.delete(session.pinCode);
      tvSessions.delete(id);
      changed = true;
    }
  }
  if (changed) {
    saveSessionsToDisk(true);
  }
}, 30 * 60 * 1000);
if (cleanupTimer.unref) {
  cleanupTimer.unref();
}

export class TvService {
  static createSession(): TvSession {
    let pinCode: string;
    do {
      pinCode = Math.floor(100000 + Math.random() * 900000).toString();
    } while (pinIndex.has(pinCode));

    const sessionId = `tv_${Date.now()}_${Math.random().toString(36).substring(2, 9)}`;
    const now = Date.now();
    const expiresAt = now + 24 * 60 * 60 * 1000;

    const qrPayload = JSON.stringify({
      app: 'kynectia',
      type: 'tv_pairing',
      sessionId,
      pinCode,
    });

    const session: TvSession = {
      sessionId,
      pinCode,
      qrPayload,
      createdAt: now,
      expiresAt,
      isPaired: false,
    };

    tvSessions.set(sessionId, session);
    pinIndex.set(pinCode, sessionId);
    saveSessionsToDisk(true);

    return session;
  }

  static pairWithPin(
    pinCode: string,
    athleteName?: string,
    athleteEmail?: string,
    athleteId?: number,
    userRoutines?: any[],
    themeMode?: 'light' | 'dark'
  ): TvSession | null {
    const sessionId = pinIndex.get(pinCode.trim());
    if (!sessionId) return null;

    const session = tvSessions.get(sessionId);
    if (!session || (!session.isPaired && session.expiresAt < Date.now())) return null;

    const prevAthleteId = session.pairedAthleteId;
    session.isPaired = true;
    session.unpairedByMobile = false;
    session.pairedAthleteName = athleteName || 'Atleta Kynectia';
    session.pairedAthleteEmail = athleteEmail;
    session.pairedAthleteId = athleteId;
    if (prevAthleteId !== athleteId) {
      session.mediaState = undefined;
      session.mobileMedia = undefined;
      session.tvMedia = undefined;
      session.activeMedia = undefined;
    }
    if (themeMode === 'light' || themeMode === 'dark') {
      session.themeMode = themeMode;
    }
    if (userRoutines && Array.isArray(userRoutines)) {
      session.userRoutines = userRoutines;
    }
    session.expiresAt = Date.now() + 10 * 365 * 24 * 60 * 60 * 1000;
    saveSessionsToDisk(true);

    broadcastSse(tvStreamClients, session.sessionId, 'paired', {
      sessionId: session.sessionId,
      isPaired: true,
      pairedAthleteName: session.pairedAthleteName,
      pairedAthleteEmail: session.pairedAthleteEmail,
      pairedAthleteId: session.pairedAthleteId,
      themeMode: session.themeMode || null,
      serverNow: Date.now(),
    });

    return session;
  }

  static pairWithSessionId(
    sessionId: string,
    athleteName?: string,
    athleteEmail?: string,
    athleteId?: number,
    userRoutines?: any[],
    themeMode?: 'light' | 'dark'
  ): TvSession | null {
    let session = tvSessions.get(sessionId);
    if (!session) {
      loadSessionsFromDisk();
      session = tvSessions.get(sessionId);
    }
    if (!session) {
      session = {
        sessionId,
        pinCode: Math.floor(100000 + Math.random() * 900000).toString(),
        qrPayload: '',
        createdAt: Date.now(),
        expiresAt: Date.now() + 10 * 365 * 24 * 60 * 60 * 1000,
        isPaired: true,
        pairedAthleteName: athleteName || 'Atleta Kynectia',
        pairedAthleteEmail: athleteEmail,
        pairedAthleteId: athleteId,
        userRoutines: userRoutines || [],
        themeMode: themeMode === 'light' || themeMode === 'dark' ? themeMode : undefined,
      };
      tvSessions.set(sessionId, session);
      if (session.pinCode) pinIndex.set(session.pinCode, sessionId);
      saveSessionsToDisk(true);
      broadcastSse(tvStreamClients, session.sessionId, 'paired', {
        sessionId: session.sessionId,
        isPaired: true,
        pairedAthleteName: session.pairedAthleteName,
        pairedAthleteEmail: session.pairedAthleteEmail,
        pairedAthleteId: session.pairedAthleteId,
        themeMode: session.themeMode || null,
        serverNow: Date.now(),
      });
      return session;
    }

    const prevAthleteId = session.pairedAthleteId;
    session.isPaired = true;
    session.unpairedByMobile = false;
    session.pairedAthleteName = athleteName || 'Atleta Kynectia';
    session.pairedAthleteEmail = athleteEmail;
    session.pairedAthleteId = athleteId;
    if (prevAthleteId !== athleteId) {
      session.mediaState = undefined;
      session.mobileMedia = undefined;
      session.tvMedia = undefined;
      session.activeMedia = undefined;
    }
    if (themeMode === 'light' || themeMode === 'dark') {
      session.themeMode = themeMode;
    }
    if (userRoutines && Array.isArray(userRoutines)) {
      session.userRoutines = userRoutines;
    }
    session.expiresAt = Date.now() + 10 * 365 * 24 * 60 * 60 * 1000;
    saveSessionsToDisk(true);

    broadcastSse(tvStreamClients, session.sessionId, 'paired', {
      sessionId: session.sessionId,
      isPaired: true,
      pairedAthleteName: session.pairedAthleteName,
      pairedAthleteEmail: session.pairedAthleteEmail,
      pairedAthleteId: session.pairedAthleteId,
      themeMode: session.themeMode || null,
      serverNow: Date.now(),
    });

    return session;
  }

  static updateState(
    sessionId: string,
    state: Omit<TvWorkoutState, 'lastUpdated' | 'serverTimestamp'>
  ): { updated: boolean; ignoredStale?: boolean } {
    let session = tvSessions.get(sessionId);
    if (!session) {
      loadSessionsFromDisk();
      session = tvSessions.get(sessionId);
    }
    if (!session && sessionId.startsWith('mobile_user_')) {
      session = this.ensureMobileVirtualSession(sessionId) || undefined;
    }
    if (!session) {
      session = {
        sessionId,
        pinCode: '000000',
        qrPayload: '',
        createdAt: Date.now(),
        expiresAt: Date.now() + 10 * 365 * 24 * 60 * 60 * 1000,
        isPaired: true,
      };
      tvSessions.set(sessionId, session);
    }

    // Protección contra paquetes HTTP fuera de orden de la misma rutina
    const prev = session.currentState;
    if (
      prev &&
      typeof state.clientSeq === 'number' &&
      state.clientSeq > 0 &&
      typeof prev.clientSeq === 'number' &&
      prev.clientSeq > 0 &&
      state.routineName === prev.routineName &&
      !state.isFinished &&
      state.clientSeq < prev.clientSeq
    ) {
      return { updated: false, ignoredStale: true };
    }

    const now = Date.now();
    const isStructuralChange =
      !prev ||
      prev.routineName !== state.routineName ||
      prev.exerciseName !== state.exerciseName ||
      prev.currentExerciseIndex !== state.currentExerciseIndex ||
      prev.currentSetNumber !== state.currentSetNumber ||
      prev.totalSets !== state.totalSets ||
      prev.isResting !== state.isResting ||
      prev.isPaused !== state.isPaused ||
      prev.isFinished !== state.isFinished;

    const controllerSource: 'mobile' | 'tv' = state.controllerSource === 'tv' ? 'tv' : 'mobile';

    session.currentState = {
      ...state,
      controllerSource,
      serverTimestamp: now,
      lastUpdated: now,
    };
    session.expiresAt = now + 10 * 365 * 24 * 60 * 60 * 1000;

    if (controllerSource === 'tv') {
      session.lastTvHeartbeatAt = now;
    } else {
      session.lastMobilePollAt = now;
      // Empujar INMEDIATAMENTE a la TV conectada por SSE (<15ms) cuando el origen es el móvil
      broadcastSse(tvStreamClients, sessionId, 'state', {
        sessionId,
        athleteName: session.pairedAthleteName || 'Atleta Kynectia',
        state: session.currentState,
        serverNow: now,
      });
    }

    // Sincronizar transiciones de descanso con Alexa / Echo Spot si hay sesión Alexa reciente
    syncRestTransitionFromWorkoutState(sessionId, prev, session.currentState);

    // Guardar en disco inmediatamente solo en cambios estructurales; en ticks de 1s hacerlo throttled
    saveSessionsToDisk(isStructuralChange);
    return { updated: true };
  }

  static ensureMobileVirtualSession(sessionId: string): TvSession | null {
    if (!sessionId.startsWith('mobile_user_')) return null;
    const existing = tvSessions.get(sessionId);
    if (existing) return existing;

    const rawId = sessionId.substring('mobile_user_'.length);
    const athleteId = parseInt(rawId, 10);
    if (Number.isNaN(athleteId) || athleteId <= 0) return null;

    const now = Date.now();
    const virtualSession: TvSession = {
      sessionId,
      pinCode: '000000',
      qrPayload: '',
      createdAt: now,
      expiresAt: now + 10 * 365 * 24 * 60 * 60 * 1000,
      isPaired: true,
      pairedAthleteId: athleteId,
      pairedAthleteName: 'Atleta Kynectia',
      lastMobilePollAt: now,
    };
    tvSessions.set(sessionId, virtualSession);
    return virtualSession;
  }

  static getSession(sessionId: string): TvSession | null {
    let session = tvSessions.get(sessionId);
    if (!session) {
      loadSessionsFromDisk();
      session = tvSessions.get(sessionId);
    }
    if (!session && sessionId.startsWith('mobile_user_')) {
      session = this.ensureMobileVirtualSession(sessionId) || undefined;
    }
    if (!session || (!session.isPaired && session.expiresAt < Date.now())) return null;
    return session;
  }

  static disconnect(sessionId: string): boolean {
    let session = tvSessions.get(sessionId);
    if (!session) {
      loadSessionsFromDisk();
      session = tvSessions.get(sessionId);
    }
    if (session) {
      session.isPaired = false;
      session.pairedAthleteName = undefined;
      session.pairedAthleteEmail = undefined;
      session.pairedAthleteId = undefined;
      session.userRoutines = [];
      session.currentState = undefined;
      session.pendingCommands = [];
      session.mediaState = undefined;
      session.mobileMedia = undefined;
      session.tvMedia = undefined;
      session.activeMedia = undefined;
      session.unpairedByMobile = true;

      pinIndex.delete(session.pinCode);
      const newPin = Math.floor(100000 + Math.random() * 900000).toString();
      session.pinCode = newPin;
      session.qrPayload = `kynectia://tv-pair?sessionId=${session.sessionId}&pin=${newPin}`;
      session.expiresAt = Date.now() + 2 * 60 * 60 * 1000;
      pinIndex.set(newPin, session.sessionId);
      saveSessionsToDisk(true);

      broadcastSse(tvStreamClients, sessionId, 'unpaired', {
        sessionId: session.sessionId,
        pinCode: session.pinCode,
        qrPayload: session.qrPayload,
        unpairedByMobile: true,
        serverNow: Date.now(),
      });
      return true;
    }
    return false;
  }

  static disconnectAllForUser(userId: number): number {
    if (!Number.isFinite(userId) || userId <= 0) return 0;
    loadSessionsFromDisk();
    let count = 0;
    for (const [sid, session] of tvSessions.entries()) {
      if (session.isPaired && session.pairedAthleteId === userId) {
        if (this.disconnect(sid)) {
          count += 1;
        }
      }
    }
    return count;
  }

  static notifyUserEvent(userId: number, eventName: string, payload: Record<string, any>): void {
    if (!Number.isFinite(userId) || userId <= 0) return;
    loadSessionsFromDisk();
    const notified = new Set<string>();
    const notifySid = (sid: string) => {
      if (notified.has(sid)) return;
      notified.add(sid);
      broadcastSse(tvStreamClients, sid, eventName, payload);
      if (eventName === 'nutrition') {
        const now = Date.now();
        broadcastSse(mobileCommandClients, sid, 'command', {
          id: `${now}_${Math.random().toString(36).substring(2, 7)}`,
          command: 'NUTRITION_REFRESH',
          timestamp: now,
        });
      }
    };
    for (const [sid, session] of tvSessions.entries()) {
      if (session.isPaired && session.pairedAthleteId === userId) {
        notifySid(sid);
      }
    }
    notifySid(`mobile_user_${userId}`);
  }

  static resetWorkout(sessionId: string): boolean {
    const session = this.getSession(sessionId);
    if (!session) return false;
    session.currentState = undefined;
    session.pendingCommands = [];
    session.pendingTvCommands = [];
    saveSessionsToDisk(true);
    void cancelRestTimer(sessionId);

    broadcastSse(tvStreamClients, sessionId, 'reset', {
      sessionId,
      reset: true,
      serverNow: Date.now(),
    });
    return true;
  }

  static pushCommand(sessionId: string, command: string): boolean {
    const session = this.getSession(sessionId);
    if (!session) return false;

    const now = Date.now();
    const cmdObj: TvRemoteCommand = {
      id: `${now}_${Math.random().toString(36).substring(2, 7)}`,
      command,
      timestamp: now,
    };

    const routeToTv =
      session.currentState?.controllerSource === 'tv' ||
      (!this.hasActiveMobileClient(sessionId) && this.hasActiveTvClient(sessionId));

    // Actualización optimista inmediata del estado en memoria
    if (session.currentState) {
      if (command === 'TOGGLE_PAUSE') {
        session.currentState.isPaused = !session.currentState.isPaused;
      } else if (command === 'SKIP_REST') {
        session.currentState.isResting = false;
        session.currentState.restSecondsRemaining = 0;
      } else if (command === 'ADD_SET') {
        session.currentState.totalSets = (session.currentState.totalSets || 1) + 1;
      } else if (command.startsWith('SET_WEIGHT:')) {
        const w = parseFloat(command.substring('SET_WEIGHT:'.length));
        if (!isNaN(w)) {
          session.currentState.weightKg = Math.max(0, w);
        }
      } else if (command.startsWith('SET_REPS:')) {
        const r = parseInt(command.substring('SET_REPS:'.length), 10);
        if (!isNaN(r)) {
          session.currentState.reps = Math.max(1, r);
        }
      } else if (command.startsWith('SET_REST:')) {
        const sec = parseInt(command.substring('SET_REST:'.length), 10);
        if (!isNaN(sec) && !session.currentState.isResting) {
          const clamped = Math.max(5, Math.min(600, sec));
          session.currentState.restSecondsTotal = clamped;
          session.currentState.restSecondsRemaining = clamped;
        }
      }
      session.currentState.serverTimestamp = now;
      session.currentState.lastUpdated = now;
    }

    if (routeToTv) {
      if (!session.pendingTvCommands) session.pendingTvCommands = [];
      session.pendingTvCommands.push(cmdObj);
      if (session.pendingTvCommands.length > 30) {
        session.pendingTvCommands = session.pendingTvCommands.slice(-30);
      }
      broadcastSse(tvStreamClients, sessionId, 'command', cmdObj);
    } else {
      if (!session.pendingCommands) session.pendingCommands = [];
      session.pendingCommands.push(cmdObj);
      if (session.pendingCommands.length > 30) {
        session.pendingCommands = session.pendingCommands.slice(-30);
      }
      // Empujar comando INSTANTÁNEAMENTE al móvil por SSE (<15ms)
      broadcastSse(mobileCommandClients, sessionId, 'command', cmdObj);
    }

    return true;
  }

  static popPendingCommands(sessionId: string): TvRemoteCommand[] {
    const session = this.getSession(sessionId);
    if (!session) return [];
    session.lastMobilePollAt = Date.now();
    if (!session.pendingCommands) return [];
    const commands = [...session.pendingCommands];
    session.pendingCommands = [];
    return commands;
  }

  static popPendingTvCommands(sessionId: string): TvRemoteCommand[] {
    const session = this.getSession(sessionId);
    if (!session) return [];
    session.lastTvHeartbeatAt = Date.now();
    if (!session.pendingTvCommands) return [];
    const commands = [...session.pendingTvCommands];
    session.pendingTvCommands = [];
    return commands;
  }

  static hasActiveMobileClient(sessionId: string): boolean {
    const sseCount = mobileCommandClients.get(sessionId)?.size || 0;
    if (sseCount > 0) return true;
    const session = this.getSession(sessionId);
    if (!session || !session.lastMobilePollAt) return false;
    return Date.now() - session.lastMobilePollAt < 8000;
  }

  static hasActiveTvClient(sessionId: string): boolean {
    const sseCount = tvStreamClients.get(sessionId)?.size || 0;
    if (sseCount > 0) return true;
    const session = this.getSession(sessionId);
    if (!session || !session.lastTvHeartbeatAt) return false;
    return Date.now() - session.lastTvHeartbeatAt < 10000;
  }

  /**
   * Inicia una rutina por nombre/ID de forma remota (p. ej. desde Amazon Alexa):
   * - Si la app móvil está activa/conectada, le envía START_ROUTINE:<id> para arrancar en Móvil (y Modo Monitor si la TV está abierta).
   * - Si el móvil no está abierto y la TV sí, envía `start_routine` por SSE + cola `pendingTvCommands` directo a la TV.
   */
  static startRoutineRemotely(
    sessionId: string,
    routineId: number,
    routineName: string
  ): { started: boolean; target: 'mobile' | 'tv' } {
    const session = this.getSession(sessionId);
    if (!session) return { started: false, target: 'tv' };

    if (this.hasActiveMobileClient(sessionId)) {
      const now = Date.now();
      const cmdObj: TvRemoteCommand = {
        id: `${now}_${Math.random().toString(36).substring(2, 7)}`,
        command: `START_ROUTINE:${routineId}`,
        timestamp: now,
      };
      if (!session.pendingCommands) session.pendingCommands = [];
      session.pendingCommands.push(cmdObj);
      broadcastSse(mobileCommandClients, sessionId, 'command', cmdObj);
      return { started: true, target: 'mobile' };
    }

    const now = Date.now();
    const tvCmd: TvRemoteCommand = {
      id: `${now}_${Math.random().toString(36).substring(2, 7)}`,
      command: `START_ROUTINE:${routineId}`,
      timestamp: now,
    };
    if (!session.pendingTvCommands) session.pendingTvCommands = [];
    session.pendingTvCommands.push(tvCmd);
    broadcastSse(tvStreamClients, sessionId, 'start_routine', {
      sessionId,
      routineId,
      routineName,
      id: tvCmd.id,
      serverNow: now,
    });
    return { started: true, target: 'tv' };
  }

  /**
   * Muestra la ficha detallada de un ejercicio de forma sincronizada tanto en TV como en Móvil
   * (usado por Amazon Alexa al decir "muéstrame el ejercicio <nombre>").
   */
  static showExerciseRemotely(
    sessionId: string,
    exerciseId: number,
    exerciseName: string
  ): { sent: boolean; mobileCount: number; tvCount: number } {
    const session = this.getSession(sessionId);
    if (!session) return { sent: false, mobileCount: 0, tvCount: 0 };

    const now = Date.now();
    const cmdObj: TvRemoteCommand = {
      id: `${now}_${Math.random().toString(36).substring(2, 7)}`,
      command: `SHOW_EXERCISE:${exerciseId}`,
      timestamp: now,
    };

    const targetSessions = new Set<string>([sessionId]);
    if (session.pairedAthleteId) {
      for (const [sid, s] of tvSessions.entries()) {
        if (s.isPaired && s.pairedAthleteId === session.pairedAthleteId) {
          targetSessions.add(sid);
        }
      }
      targetSessions.add(`mobile_user_${session.pairedAthleteId}`);
    }

    let mobileCount = 0;
    let tvCount = 0;
    for (const sid of targetSessions) {
      const targetSession = tvSessions.get(sid);
      if (targetSession) {
        if (!targetSession.pendingCommands) targetSession.pendingCommands = [];
        targetSession.pendingCommands.push(cmdObj);
        if (targetSession.pendingCommands.length > 30) {
          targetSession.pendingCommands = targetSession.pendingCommands.slice(-30);
        }
        if (!targetSession.pendingTvCommands) targetSession.pendingTvCommands = [];
        targetSession.pendingTvCommands.push(cmdObj);
        if (targetSession.pendingTvCommands.length > 30) {
          targetSession.pendingTvCommands = targetSession.pendingTvCommands.slice(-30);
        }
      }
      const mSet = mobileCommandClients.get(sid);
      if (mSet && mSet.size > 0) mobileCount += mSet.size;
      const tSet = tvStreamClients.get(sid);
      if (tSet && tSet.size > 0) tvCount += tSet.size;

      broadcastSse(mobileCommandClients, sid, 'command', cmdObj);
      broadcastSse(tvStreamClients, sid, 'show_exercise', {
        sessionId: sid,
        exerciseId,
        exerciseName,
        id: cmdObj.id,
        serverNow: now,
      });
    }

    return { sent: true, mobileCount, tvCount };
  }

  /**
   * Abre el catálogo de ejercicios filtrado por grupo muscular de forma sincronizada
   * tanto en TV como en Móvil (usado por Amazon Alexa al decir "muéstrame ejercicios de <músculo>").
   */
  static showMuscleExercisesRemotely(
    sessionId: string,
    muscleName: string
  ): { sent: boolean; mobileCount: number; tvCount: number } {
    const session = this.getSession(sessionId);
    if (!session) return { sent: false, mobileCount: 0, tvCount: 0 };

    const now = Date.now();
    const cleanMuscle = muscleName.trim();
    const cmdObj: TvRemoteCommand = {
      id: `${now}_${Math.random().toString(36).substring(2, 7)}`,
      command: `SHOW_MUSCLE_EXERCISES:${cleanMuscle}`,
      timestamp: now,
    };

    const targetSessions = new Set<string>([sessionId]);
    if (session.pairedAthleteId) {
      for (const [sid, s] of tvSessions.entries()) {
        if (s.isPaired && s.pairedAthleteId === session.pairedAthleteId) {
          targetSessions.add(sid);
        }
      }
      targetSessions.add(`mobile_user_${session.pairedAthleteId}`);
    }

    let mobileCount = 0;
    let tvCount = 0;
    for (const sid of targetSessions) {
      const targetSession = tvSessions.get(sid);
      if (targetSession) {
        if (!targetSession.pendingCommands) targetSession.pendingCommands = [];
        targetSession.pendingCommands.push(cmdObj);
        if (targetSession.pendingCommands.length > 30) {
          targetSession.pendingCommands = targetSession.pendingCommands.slice(-30);
        }
        if (!targetSession.pendingTvCommands) targetSession.pendingTvCommands = [];
        targetSession.pendingTvCommands.push(cmdObj);
        if (targetSession.pendingTvCommands.length > 30) {
          targetSession.pendingTvCommands = targetSession.pendingTvCommands.slice(-30);
        }
      }
      const mSet = mobileCommandClients.get(sid);
      if (mSet && mSet.size > 0) mobileCount += mSet.size;
      const tSet = tvStreamClients.get(sid);
      if (tSet && tSet.size > 0) tvCount += tSet.size;

      broadcastSse(mobileCommandClients, sid, 'command', cmdObj);
      broadcastSse(tvStreamClients, sid, 'show_muscle_exercises', {
        sessionId: sid,
        muscleName: cleanMuscle,
        id: cmdObj.id,
        serverNow: now,
      });
    }

    return { sent: true, mobileCount, tvCount };
  }

  static rotateScreen(sessionId: string, orientation?: string): { rotateCount: number; orientation?: string } | null {
    const session = this.getSession(sessionId);
    if (!session || session.expiresAt < Date.now()) return null;

    session.rotateCount = (session.rotateCount || 0) + 1;
    if (typeof orientation === 'string' && orientation.trim() !== '' && orientation.trim().toLowerCase() !== 'null') {
      session.orientation = orientation.trim();
    } else {
      session.orientation = undefined;
    }
    saveSessionsToDisk(true);

    broadcastSse(tvStreamClients, sessionId, 'rotate', {
      rotateCount: session.rotateCount,
      orientation: session.orientation ?? null,
      serverNow: Date.now(),
    });

    return {
      rotateCount: session.rotateCount,
      orientation: session.orientation,
    };
  }

  static setThemeMode(sessionId: string, themeMode: 'light' | 'dark'): { themeMode: 'light' | 'dark' } | null {
    const session = this.getSession(sessionId);
    if (!session || session.expiresAt < Date.now()) return null;

    session.themeMode = themeMode;
    saveSessionsToDisk(true);

    broadcastSse(tvStreamClients, sessionId, 'theme', {
      themeMode,
      uiTheme: session.uiTheme || 'default',
      serverNow: Date.now(),
    });

    if (session.pairedAthleteId) {
      pool
        .query('UPDATE users SET theme_mode = $1, updated_at = NOW() WHERE id = $2 AND deleted_at IS NULL;', [
          themeMode,
          session.pairedAthleteId,
        ])
        .catch(() => { });
    }

    return { themeMode };
  }

  static syncAccountTheme(userId: number, uiTheme: string, themeMode?: 'light' | 'dark'): void {
    const now = Date.now();
    let changed = false;
    for (const session of tvSessions.values()) {
      if (session.isPaired && session.pairedAthleteId === userId) {
        session.uiTheme = uiTheme;
        if (themeMode === 'light' || themeMode === 'dark') {
          session.themeMode = themeMode;
        }
        changed = true;
        broadcastSse(tvStreamClients, session.sessionId, 'theme', {
          themeMode: session.themeMode || themeMode || 'dark',
          uiTheme: session.uiTheme,
          serverNow: now,
        });
      }
    }
    if (changed) {
      saveSessionsToDisk(true);
    }
  }

  static sendMediaControl(
    sessionId: string,
    action: 'PLAY_PAUSE' | 'NEXT' | 'PREVIOUS' | 'VOLUME_UP' | 'VOLUME_DOWN'
  ): { action: string; sent: boolean } | null {
    const session = this.getSession(sessionId);
    if (!session || session.expiresAt < Date.now()) return null;

    broadcastSse(tvStreamClients, sessionId, 'media', {
      action,
      serverNow: Date.now(),
    });

    return { action, sent: true };
  }

  /**
   * Busca la sesión vinculada más reciente con un entrenamiento activo (o la última vinculada)
   * para que asistentes externos como Amazon Alexa puedan controlar el entrenamiento en curso.
   */
  static findActiveWorkoutSession(athleteId?: number): TvSession | null {
    if (tvSessions.size === 0) {
      loadSessionsFromDisk();
    }
    const now = Date.now();
    const allPaired = Array.from(tvSessions.values()).filter((s) => {
      if (!s.isPaired) return false;
      if (athleteId && s.pairedAthleteId && s.pairedAthleteId !== athleteId) return false;
      return true;
    });

    // 1. Priorizar sesiones con entrenamiento activo no finalizado y actualizado recientemente (< 45 min)
    const activeWorkouts = allPaired
      .filter((s) => s.currentState && !s.currentState.isFinished && now - (s.currentState.lastUpdated || 0) < 45 * 60 * 1000)
      .sort((a, b) => (b.currentState?.lastUpdated || 0) - (a.currentState?.lastUpdated || 0));

    if (activeWorkouts.length > 0) {
      return activeWorkouts[0];
    }

    // 2. Respaldo: sesión con cliente SSE o latido reciente (móvil o TV), priorizando el más recientemente activo
    const activeClients = allPaired
      .filter((s) => this.hasActiveMobileClient(s.sessionId) || this.hasActiveTvClient(s.sessionId))
      .sort((a, b) => {
        const aActivity = Math.max(a.lastMobilePollAt || 0, a.lastTvHeartbeatAt || 0, a.createdAt || 0);
        const bActivity = Math.max(b.lastMobilePollAt || 0, b.lastTvHeartbeatAt || 0, b.createdAt || 0);
        return bActivity - aActivity;
      });

    if (activeClients.length > 0) {
      return activeClients[0];
    }

    return allPaired.sort((a, b) => (b.createdAt || 0) - (a.createdAt || 0))[0] || null;
  }

  /**
   * Notifica en tiempo real por SSE (a TV y móvil) cualquier cambio en la sesión de entrenamiento
   * activa del usuario (inicio, finalización o cancelación) para que ambos reflejen el banner
   * "Entrenamiento en curso" al instante y de forma bidireccional.
   */
  static broadcastActiveSessionChange(userId: number, activeSession: any | null, resetState = false): void {
    if (!userId || userId <= 0) return;
    if (tvSessions.size === 0) {
      loadSessionsFromDisk();
    }
    const now = Date.now();
    const virtualId = `mobile_user_${userId}`;
    const notified = new Set<string>();

    const notifySession = (sid: string) => {
      if (notified.has(sid)) return;
      notified.add(sid);
      const s = tvSessions.get(sid);
      if (resetState && s) {
        s.currentState = undefined;
        s.pendingCommands = [];
        s.pendingTvCommands = [];
        void cancelRestTimer(sid);
        broadcastSse(tvStreamClients, sid, 'reset', {
          sessionId: sid,
          reset: true,
          serverNow: now,
        });
      }
      const payload = {
        sessionId: sid,
        hasActiveSession: Boolean(activeSession),
        activeSession: activeSession || null,
        serverNow: now,
      };
      broadcastSse(tvStreamClients, sid, 'active_session', payload);
      broadcastSse(mobileCommandClients, sid, 'active_session', payload);
    };

    for (const [sid, s] of tvSessions.entries()) {
      if (s.pairedAthleteId === userId || sid === virtualId) {
        notifySession(sid);
      }
    }
    notifySession(virtualId);
    if (resetState) {
      saveSessionsToDisk(true);
    }
  }

  /**
   * Notifica en tiempo real por SSE (a TV y móvil) cualquier cambio en la lista o el orden
   * de "Mis Rutinas" para que ambos dispositivos reflejen el nuevo orden automáticamente.
   */
  static broadcastMyRoutinesChange(userId: number, myRoutines: any): void {
    if (!userId || userId <= 0) return;
    if (tvSessions.size === 0) {
      loadSessionsFromDisk();
    }
    const now = Date.now();
    const virtualId = `mobile_user_${userId}`;
    const notified = new Set<string>();

    const notifySession = (sid: string) => {
      if (notified.has(sid)) return;
      notified.add(sid);
      const payload = {
        sessionId: sid,
        myRoutines,
        serverNow: now,
      };
      broadcastSse(tvStreamClients, sid, 'my_routines', payload);
      broadcastSse(mobileCommandClients, sid, 'my_routines', payload);
    };

    for (const [sid, s] of tvSessions.entries()) {
      if (s.pairedAthleteId === userId || sid === virtualId) {
        notifySession(sid);
      }
    }
    notifySession(virtualId);
  }

  static async updateMediaState(
    sessionId: string,
    payload: {
      origin: 'mobile' | 'tv';
      isPlaying: boolean;
      title?: string | null;
      artist?: string | null;
      sourceAppName?: string | null;
      artworkBase64?: string | null;
      artworkUrl?: string | null;
    }
  ): Promise<TvMediaNowPlaying | null> {
    const session = this.getSession(sessionId);
    if (!session || session.expiresAt < Date.now()) return null;

    let resolvedArtworkUrl = payload.artworkUrl?.trim() || null;
    const cleanBase64 = payload.artworkBase64?.trim() || null;
    if (!cleanBase64 && !resolvedArtworkUrl && payload.title?.trim()) {
      resolvedArtworkUrl = await lookupItunesArtworkUrlIpv4(payload.title, payload.artist);
    }

    const entry: TvMediaNowPlaying = {
      origin: payload.origin,
      isPlaying: Boolean(payload.isPlaying),
      title: payload.title?.trim() || null,
      artist: payload.artist?.trim() || null,
      sourceAppName: payload.sourceAppName?.trim() || null,
      artworkBase64: cleanBase64,
      artworkUrl: resolvedArtworkUrl,
      updatedAt: Date.now(),
    };

    if (payload.origin === 'mobile') {
      session.mobileMedia = entry;
    } else {
      session.tvMedia = entry;
    }

    // Elegir la pista activa evitando resucitar estados antiguos (>25s sin latido) al pausar el otro equipo
    const STALE_PLAYING_MS = 25_000;
    const now = Date.now();
    if (payload.origin === 'tv' && session.mobileMedia && now - session.mobileMedia.updatedAt > STALE_PLAYING_MS) {
      session.mobileMedia = { ...session.mobileMedia, isPlaying: false };
    } else if (payload.origin === 'mobile' && session.tvMedia && now - session.tvMedia.updatedAt > STALE_PLAYING_MS) {
      session.tvMedia = { ...session.tvMedia, isPlaying: false };
    }

    const m = session.mobileMedia;
    const t = session.tvMedia;
    const mFreshPlaying = Boolean(m?.isPlaying && now - m.updatedAt <= STALE_PLAYING_MS);
    const tFreshPlaying = Boolean(t?.isPlaying && now - t.updatedAt <= STALE_PLAYING_MS);

    const active: TvMediaNowPlaying = (() => {
      if (mFreshPlaying && !tFreshPlaying && m) return m;
      if (tFreshPlaying && !mFreshPlaying && t) return t;
      if (m && t) {
        if (mFreshPlaying && tFreshPlaying) return m.updatedAt >= t.updatedAt ? m : t;
        const mHasTitle = Boolean(m.title);
        const tHasTitle = Boolean(t.title);
        if (mHasTitle && !tHasTitle) return m;
        if (tHasTitle && !mHasTitle) return t;
        return m.updatedAt >= t.updatedAt ? m : t;
      }
      return entry;
    })();

    session.activeMedia = active;

    // Difundir en tiempo real tanto a la TV como al móvil vinculado
    broadcastSse(tvStreamClients, sessionId, 'media_state', active);
    broadcastSse(mobileCommandClients, sessionId, 'media_state', active);

    return active;
  }
}

// Router
const router = Router();

// 0A. Stream SSE en tiempo real para Android TV (recibe estado, rotación, reset y emparejamiento al instante)
router.get('/stream/:sessionId', (req: Request, res: Response) => {
  const sessionId = req.params.sessionId as string;

  res.setHeader('Content-Type', 'text/event-stream');
  res.setHeader('Cache-Control', 'no-cache, no-transform');
  res.setHeader('Connection', 'keep-alive');
  res.setHeader('X-Accel-Buffering', 'no');
  res.flushHeaders?.();

  let set = tvStreamClients.get(sessionId);
  if (!set) {
    set = new Set();
    tvStreamClients.set(sessionId, set);
  }
  set.add(res);

  // Enviar snapshot inicial inmediatamente al conectar
  const session = TvService.getSession(sessionId);
  const now = Date.now();
  if (session) {
    session.lastTvHeartbeatAt = now;
    const initPayload = {
      sessionId: session.sessionId,
      isPaired: session.isPaired,
      pairedAthleteName: session.pairedAthleteName || null,
      state: session.currentState || null,
      rotateCount: session.rotateCount || 0,
      orientation: session.orientation || null,
      themeMode: session.themeMode || null,
      uiTheme: session.uiTheme || 'default',
      mediaState: session.activeMedia || null,
      serverNow: now,
    };
    res.write(`event: init\ndata: ${JSON.stringify(initPayload)}\n\n`);
    // Entregar cualquier comando de TV que estuviera en cola
    const pendingTv = TvService.popPendingTvCommands(sessionId);
    for (const cmd of pendingTv) {
      res.write(`event: command\ndata: ${JSON.stringify(cmd)}\n\n`);
    }
  } else {
    res.write(`event: not_found\ndata: ${JSON.stringify({ sessionId, serverNow: now })}\n\n`);
  }

  const heartbeat = setInterval(() => {
    try {
      res.write(`: ping ${Date.now()}\n\n`);
    } catch {
      clearInterval(heartbeat);
    }
  }, 15000);

  req.on('close', () => {
    clearInterval(heartbeat);
    const currentSet = tvStreamClients.get(sessionId);
    if (currentSet) {
      currentSet.delete(res);
      if (currentSet.size === 0) {
        tvStreamClients.delete(sessionId);
      }
    }
  });
});

// 0B. Stream SSE en tiempo real para Móvil (recibe comandos del mando de TV al instante)
router.get('/commands/stream/:sessionId', (req: Request, res: Response) => {
  const sessionId = req.params.sessionId as string;

  res.setHeader('Content-Type', 'text/event-stream');
  res.setHeader('Cache-Control', 'no-cache, no-transform');
  res.setHeader('Connection', 'keep-alive');
  res.setHeader('X-Accel-Buffering', 'no');
  res.flushHeaders?.();

  let set = mobileCommandClients.get(sessionId);
  if (!set) {
    set = new Set();
    mobileCommandClients.set(sessionId, set);
  }
  set.add(res);

  res.write(`event: ready\ndata: ${JSON.stringify({ sessionId, serverNow: Date.now() })}\n\n`);

  const existingSession = TvService.getSession(sessionId);
  if (existingSession?.activeMedia) {
    res.write(`event: media_state\ndata: ${JSON.stringify(existingSession.activeMedia)}\n\n`);
  }

  // Entregar inmediatamente cualquier comando que estuviera en cola
  const pending = TvService.popPendingCommands(sessionId);
  for (const cmd of pending) {
    res.write(`event: command\ndata: ${JSON.stringify(cmd)}\n\n`);
  }

  const heartbeat = setInterval(() => {
    try {
      res.write(`: ping ${Date.now()}\n\n`);
    } catch {
      clearInterval(heartbeat);
    }
  }, 15000);

  req.on('close', () => {
    clearInterval(heartbeat);
    const currentSet = mobileCommandClients.get(sessionId);
    if (currentSet) {
      currentSet.delete(res);
      if (currentSet.size === 0) {
        mobileCommandClients.delete(sessionId);
      }
    }
  });
});

// 1. Iniciar sesión de TV (Genera PIN y QR para mostrar en pantalla grande)
router.post('/session', (_req: Request, res: Response) => {
  const session = TvService.createSession();
  sendSuccess(res, {
    sessionId: session.sessionId,
    pinCode: session.pinCode,
    qrPayload: session.qrPayload,
    expiresAt: session.expiresAt,
  }, 'Sesión de Android TV creada exitosamente.', 201);
});

// 2. Vincular desde la app móvil (vía código PIN o QR)
const pairSchema = z.object({
  pinCode: z.string().min(4).max(10).nullable().optional(),
  sessionId: z.string().nullable().optional(),
  athleteName: z.string().nullable().optional(),
  athleteEmail: z.string().nullable().optional(),
  athleteId: z.number().nullable().optional(),
  userRoutines: z.array(z.any()).nullable().optional(),
  themeMode: z.enum(['light', 'dark']).nullable().optional(),
}).refine(data => Boolean(data.pinCode) || Boolean(data.sessionId), {
  message: 'Debes proporcionar pinCode o sessionId para vincular.',
});

router.post('/pair', validateRequest({ body: pairSchema as any }), async (req: Request, res: Response) => {
  const { pinCode, sessionId, athleteName, athleteEmail, athleteId, userRoutines, themeMode } = req.body;

  if (athleteId) {
    const { rows: uRows } = await pool.query(
      'SELECT id, is_active FROM users WHERE id = $1 AND deleted_at IS NULL;',
      [athleteId]
    );
    if (uRows.length > 0 && uRows[0].is_active === false) {
      sendError(res, 'Tu cuenta de usuario ha sido desactivada por el administrador.', 403);
      return;
    }
  }

  let session: TvSession | null = null;

  if (pinCode) {
    session = TvService.pairWithPin(pinCode, athleteName, athleteEmail, athleteId, userRoutines, themeMode);
  } else if (sessionId) {
    session = TvService.pairWithSessionId(sessionId, athleteName, athleteEmail, athleteId, userRoutines, themeMode);
  }

  if (!session) {
    sendError(res, 'Código PIN o sesión inválida o expirada.', 404);
    return;
  }

  sendSuccess(res, {
    sessionId: session.sessionId,
    pinCode: session.pinCode,
    isPaired: session.isPaired,
    pairedAthleteName: session.pairedAthleteName,
    pairedAthleteEmail: session.pairedAthleteEmail,
    userRoutinesCount: session.userRoutines?.length || 0,
  }, 'Vinculación exitosa con la pantalla Android TV.');
});

// Sincronizar rutinas personalizadas del usuario con la TV en cualquier momento
router.post('/sync-routines/:sessionId', (req: Request, res: Response) => {
  const session = TvService.getSession(req.params.sessionId as string);
  if (!session) {
    sendError(res, 'Sesión de TV no encontrada o inactiva.', 404);
    return;
  }
  const { userRoutines } = req.body;
  if (Array.isArray(userRoutines)) {
    session.userRoutines = userRoutines;
    saveSessionsToDisk(true);
  }
  sendSuccess(res, { count: session.userRoutines?.length || 0 }, 'Rutinas sincronizadas con la pantalla TV.');
});

// 3. Emitir estado del entrenamiento desde el móvil a la TV
const updateStateSchema = z.object({
  sessionId: z.string().min(1),
  routineName: z.string(),
  exerciseName: z.string(),
  exerciseNameEn: z.string().nullable().optional(),
  demoImageUrl: z.string().nullable().optional(),
  demoVideoUrl: z.string().nullable().optional(),
  executionInstructions: z.string().nullable().optional(),
  safetyRecommendations: z.string().nullable().optional(),
  equipmentNames: z.array(z.string()).optional(),
  currentExerciseIndex: z.number().int().default(0),
  totalExercises: z.number().int().default(1),
  currentSetNumber: z.number().int().default(1),
  totalSets: z.number().int().default(3),
  completedSetsCount: z.number().int().optional(),
  completedSetNumbers: z.array(z.number().int()).optional(),
  reps: z.number().int().default(10),
  weightKg: z.number().default(0),
  isResting: z.boolean().default(false),
  restSecondsRemaining: z.number().int().default(0),
  restSecondsTotal: z.number().int().default(60),
  elapsedWorkoutSeconds: z.number().int().default(0),
  isPaused: z.boolean().default(false),
  isFinished: z.boolean().default(false),
  controllerSource: z.enum(['mobile', 'tv']).optional(),
  clientSeq: z.number().int().optional(),
  summary: z.object({
    totalDurationSeconds: z.number().int(),
    totalSetsCompleted: z.number().int(),
    totalVolumeKg: z.number(),
  }).nullable().optional(),
});

router.post('/state', validateRequest({ body: updateStateSchema }), (req: Request, res: Response) => {
  const { sessionId, ...state } = req.body;
  const result = TvService.updateState(sessionId, state);
  if (!result.updated && !result.ignoredStale) {
    sendError(res, 'Sesión de TV no encontrada o inactiva.', 404);
    return;
  }

  // Nota: NO duplicar guardado en BD aquí porque la app móvil ya persiste la sesión completa
  // con todas sus series, pesos, repeticiones e imágenes mediante POST /api/v1/workouts/sessions/finish.
  sendSuccess(res, { updated: result.updated, ignoredStale: !!result.ignoredStale }, 'Estado de entrenamiento actualizado en TV.');
});

// 4. Obtener estado en tiempo real (fallback de respaldo y verificación de estado de usuario/catálogo)
router.get('/session/:sessionId', async (req: Request, res: Response) => {
  const session = TvService.getSession(req.params.sessionId as string);
  if (!session) {
    sendError(res, 'Sesión de TV no encontrada o expirada.', 404);
    return;
  }

  let isPairedUserActive = true;
  let subscription: any = null;
  let activeSession: any = null;
  let myRoutineIds: number[] | null = null;
  let accountUiTheme: string = session.uiTheme || 'default';
  let accountThemeMode: string | null = session.themeMode || null;
  let accountAvatarUrl: string | null = null;
  let accountUserType: string = 'atleta';
  let accountIsDeveloper = false;
  let pairedScaleMac: string | null = null;
  let pairedScaleName: string | null = null;
  if (session.pairedAthleteId) {
    const { rows: uRows } = await pool.query(
      'SELECT id, is_active, ui_theme, theme_mode, mobile_session_active, avatar_url, user_type, paired_scale_mac, paired_scale_name FROM users WHERE id = $1 AND deleted_at IS NULL;',
      [session.pairedAthleteId]
    );
    if (uRows.length === 0 || uRows[0].is_active === false) {
      isPairedUserActive = false;
    } else if (session.isPaired && uRows[0].mobile_session_active === false) {
      // Si el usuario cerró sesión en la app móvil mientras la TV estaba apagada o sin SSE,
      // cerrar y desvincular automáticamente la sesión de la TV al volver a consultar.
      TvService.disconnect(session.sessionId);
    } else {
      accountUiTheme = uRows[0].ui_theme || 'default';
      accountThemeMode = uRows[0].theme_mode || accountThemeMode;
      accountAvatarUrl = uRows[0].avatar_url || null;
      accountUserType = uRows[0].user_type || 'atleta';
      accountIsDeveloper = accountUserType === 'desarrollador';
      pairedScaleMac = uRows[0].paired_scale_mac ? String(uRows[0].paired_scale_mac).toUpperCase() : null;
      pairedScaleName = uRows[0].paired_scale_name || null;
      session.uiTheme = accountUiTheme;
      if (accountThemeMode === 'light' || accountThemeMode === 'dark') {
        session.themeMode = accountThemeMode;
      }
    }
    try {
      const { rows: activeRows } = await pool.query(
        `SELECT id, user_id, routine_id, routine_name, status, started_at, duration_seconds, source, notes
         FROM workout_sessions
         WHERE user_id = $1 AND status = 'in_progress'
         ORDER BY started_at DESC
         LIMIT 1;`,
        [session.pairedAthleteId]
      );
      activeSession = activeRows.length > 0 ? activeRows[0] : null;
    } catch (_e) {
      activeSession = null;
    }
    try {
      const { rows: mrRows } = await pool.query(
        `SELECT umr.routine_id
         FROM user_my_routines umr
         JOIN workout_routines wr ON wr.id = umr.routine_id AND wr.deleted_at IS NULL
         WHERE umr.user_id = $1
         ORDER BY umr.sort_order ASC, umr.added_at ASC, umr.id ASC;`,
        [session.pairedAthleteId]
      );
      myRoutineIds = mrRows.map((r: any) => Number(r.routine_id));
    } catch (_e) {
      myRoutineIds = null;
    }
    try {
      subscription = await PlansService.getUserSubscriptionEntitlements(session.pairedAthleteId);
    } catch (_e) {
      subscription = null;
    }
  }

  const versions = syncManager.getVersions();
  const tvCommands = req.query.source === 'tv' ? TvService.popPendingTvCommands(session.sessionId) : [];

  const isSpotifyApiMedia =
    !accountIsDeveloper &&
    Boolean(
      session.activeMedia?.sourceAppName &&
      (/api\s*spotify/i.test(session.activeMedia.sourceAppName) ||
        /^spotify\s*·/i.test(session.activeMedia.sourceAppName))
    );
  const safeMediaState = session.isPaired && !isSpotifyApiMedia ? (session.activeMedia || null) : null;

  sendSuccess(res, {
    sessionId: session.sessionId,
    pinCode: session.pinCode,
    qrPayload: session.qrPayload,
    isPaired: session.isPaired,
    unpairedByMobile: session.unpairedByMobile || false,
    pairedAthleteName: session.pairedAthleteName,
    pairedAthleteEmail: session.pairedAthleteEmail,
    pairedAthleteId: session.pairedAthleteId,
    pairedAthleteAvatarUrl: session.isPaired ? accountAvatarUrl : null,
    pairedAthleteUserType: session.isPaired ? accountUserType : 'atleta',
    pairedAthleteIsDeveloper: session.isPaired ? accountIsDeveloper : false,
    isPairedUserActive,
    subscription,
    activeSession,
    myRoutineIds,
    routinesVersion: versions.routinesVersion,
    exercisesVersion: versions.exercisesVersion,
    bodyProgressVersion: versions.bodyProgressVersion,
    remindersVersion: versions.remindersVersion,
    nutritionVersion: versions.nutritionVersion,
    pairedScaleMac: session.isPaired ? pairedScaleMac : null,
    pairedScaleName: session.isPaired ? pairedScaleName : null,
    userRoutines: session.userRoutines || [],
    state: session.currentState || null,
    pendingCommands: session.pendingCommands || [],
    tvCommands,
    rotateCount: session.rotateCount || 0,
    orientation: session.orientation || null,
    themeMode: accountThemeMode,
    uiTheme: accountUiTheme,
    mediaState: safeMediaState,
    serverNow: Date.now(),
  }, 'Estado actual de la sesión de TV obtenido.');
});

// 5. Enviar comando desde el control remoto de Android TV
const commandSchema = z.object({
  sessionId: z.string().min(1),
  command: z.string().min(1),
});

router.post('/command', validateRequest({ body: commandSchema }), (req: Request, res: Response) => {
  const { sessionId, command } = req.body;
  const ok = TvService.pushCommand(sessionId, command);
  if (!ok) {
    sendError(res, 'Sesión de TV no encontrada o inactiva.', 404);
    return;
  }
  sendSuccess(res, { command, success: true }, 'Comando del control remoto procesado.');
});

// 6. Consumir comandos pendientes desde el móvil (fallback al SSE)
router.post('/commands/consume/:sessionId', (req: Request, res: Response) => {
  const commands = TvService.popPendingCommands(req.params.sessionId as string);
  sendSuccess(res, { commands }, 'Comandos consumidos.');
});

// 7. Girar pantalla de la TV desde el móvil
router.post('/rotate/:sessionId', (req: Request, res: Response) => {
  const sessionId = req.params.sessionId as string;
  const orientation = req.body?.orientation;
  const result = TvService.rotateScreen(sessionId, orientation);
  if (!result) {
    sendError(res, 'Sesión de TV no encontrada o inactiva.', 404);
    return;
  }
  sendSuccess(res, result, 'Solicitud de giro de pantalla enviada a la TV.');
});

// 7B. Sincronizar tema (claro / oscuro) de la app móvil hacia la TV en tiempo real
router.post('/theme/:sessionId', (req: Request, res: Response) => {
  const sessionId = req.params.sessionId as string;
  const themeMode = req.body?.themeMode;
  if (themeMode !== 'light' && themeMode !== 'dark') {
    sendError(res, 'Tema inválido. Usa "light" o "dark".', 400);
    return;
  }
  const result = TvService.setThemeMode(sessionId, themeMode);
  if (!result) {
    sendError(res, 'Sesión de TV no encontrada o inactiva.', 404);
    return;
  }
  sendSuccess(res, result, 'Tema sincronizado con la pantalla TV.');
});

// 7C. Enviar comando de control musical universal desde el móvil hacia la TV vinculada
router.post('/media/:sessionId', (req: Request, res: Response) => {
  const sessionId = req.params.sessionId as string;
  const action = req.body?.action;
  const allowed = ['PLAY_PAUSE', 'NEXT', 'PREVIOUS', 'VOLUME_UP', 'VOLUME_DOWN'];
  if (!allowed.includes(action)) {
    sendError(res, 'Acción musical inválida.', 400);
    return;
  }
  const result = TvService.sendMediaControl(sessionId, action);
  if (!result) {
    sendError(res, 'Sesión de TV no encontrada o inactiva.', 404);
    return;
  }
  sendSuccess(res, result, 'Comando musical enviado a la TV.');
});

// 7D. Publicar estado musical actual (título, artista, carátula y origen mobile/tv) para sincronizarlo en ambos equipos
router.post('/media-state/:sessionId', async (req: Request, res: Response) => {
  const sessionId = req.params.sessionId as string;
  const origin = req.body?.origin === 'tv' ? 'tv' : 'mobile';
  const active = await TvService.updateMediaState(sessionId, {
    origin,
    isPlaying: Boolean(req.body?.isPlaying),
    title: typeof req.body?.title === 'string' ? req.body.title : null,
    artist: typeof req.body?.artist === 'string' ? req.body.artist : null,
    sourceAppName: typeof req.body?.sourceAppName === 'string' ? req.body.sourceAppName : null,
    artworkBase64: typeof req.body?.artworkBase64 === 'string' ? req.body.artworkBase64 : null,
    artworkUrl: typeof req.body?.artworkUrl === 'string' ? req.body.artworkUrl : null,
  });
  if (!active) {
    sendError(res, 'Sesión de TV no encontrada o inactiva.', 404);
    return;
  }
  sendSuccess(res, active, 'Estado musical sincronizado.');
});

// 8. Desconectar / cerrar sesión definitivamente en la pantalla TV
router.post('/disconnect/:sessionId', (req: Request, res: Response) => {
  TvService.disconnect(req.params.sessionId as string);
  sendSuccess(res, { disconnected: true }, 'Sesión de TV finalizada.');
});

// 9. Limpiar entrenamiento activo sin desvincular la cuenta
router.post('/reset-workout/:sessionId', (req: Request, res: Response) => {
  const ok = TvService.resetWorkout(req.params.sessionId as string);
  if (!ok) {
    sendError(res, 'Sesión de TV no encontrada o inactiva.', 404);
    return;
  }
  sendSuccess(res, { reset: true }, 'Estado de entrenamiento finalizado.');
});

export default router;
