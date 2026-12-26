import { Router, Request, Response } from 'express';
import jwt from 'jsonwebtoken';
import { env } from '../../config/env';
import { pool } from '../../database/pool';
import { sendError, sendSuccess } from '../../utils/response';
import { syncManager } from '../../utils/syncManager';
import { TvService } from '../tv/tv.routes';
import { PlansService } from '../plans/plans.service';
import { requireAuth } from '../../middleware/auth';

const router = Router();

const CONNECTION_MODE_TTL_MS = 30_000;
let connectionModeCache: { mode: 'internet' | 'lan'; expiresAt: number } | null = null;

async function getGlobalAppConnectionMode(): Promise<'internet' | 'lan'> {
  if (connectionModeCache && connectionModeCache.expiresAt > Date.now()) {
    return connectionModeCache.mode;
  }
  try {
    const { rows } = await pool.query(
      "SELECT setting_value FROM app_settings WHERE setting_key = 'app_connection_mode' LIMIT 1;"
    );
    const val = rows[0]?.setting_value?.toLowerCase();
    const mode: 'internet' | 'lan' = val === 'lan' ? 'lan' : 'internet';
    connectionModeCache = { mode, expiresAt: Date.now() + CONNECTION_MODE_TTL_MS };
    return mode;
  } catch {
    return connectionModeCache?.mode || 'internet';
  }
}

router.get('/status', async (req: Request, res: Response) => {
  try {
    const versions = syncManager.getVersions();
    let isUserActive = true;
    let checkedUserId: number | null = null;

    // 1. Extraer ID de usuario desde query o token Bearer
    if (req.query.userId) {
      checkedUserId = parseInt(req.query.userId as string, 10);
    } else if (req.headers.authorization && req.headers.authorization.startsWith('Bearer ')) {
      try {
        const token = req.headers.authorization.split(' ')[1];
        const decoded = jwt.verify(token, env.JWT_SECRET) as { userId?: number };
        if (decoded && decoded.userId) {
          checkedUserId = decoded.userId;
        }
      } catch (_e) {
        // Token inválido o expirado
      }
    }

    // 2. Si no hay userId pero hay sessionId de TV, verificar el atleta vinculado a la sesión de TV
    if (!checkedUserId && req.query.sessionId) {
      const session = TvService.getSession(req.query.sessionId as string);
      if (session && session.pairedAthleteId) {
        checkedUserId = session.pairedAthleteId;
      }
    }

    // 3. Consultar estado, suscripción/permisos, rol desarrollador, tema visual y rutinas cíclicas en PostgreSQL
    let subscription: any = null;
    let uiTheme = 'default';
    let themeMode = 'dark';
    let userType = 'atleta';
    let avatarUrl: string | null = null;
    let mobileSessionActive = true;
    let cyclicRoutinesEnabled = false;
    let lastCompletedRoutineId: number | null = null;
    let lastCompletedRoutineName: string | null = null;
    let myRoutineIds: number[] | null = null;
    let pairedScaleMac: string | null = null;
    let pairedScaleName: string | null = null;
    const appConnectionMode = await getGlobalAppConnectionMode();

    if (checkedUserId && !isNaN(checkedUserId)) {
      const { rows } = await pool.query(
        `SELECT id, is_active, ui_theme, theme_mode, user_type, avatar_url, mobile_session_active,
                cyclic_routines_enabled, last_completed_routine_id, last_completed_routine_name,
                paired_scale_mac, paired_scale_name
         FROM users WHERE id = $1 AND deleted_at IS NULL;`,
        [checkedUserId]
      );
      if (rows.length === 0 || rows[0].is_active === false) {
        isUserActive = false;
      } else {
        isUserActive = true;
        uiTheme = rows[0].ui_theme || 'default';
        themeMode = rows[0].theme_mode || 'dark';
        userType = rows[0].user_type || 'atleta';
        avatarUrl = rows[0].avatar_url || null;
        mobileSessionActive = rows[0].mobile_session_active !== false;
        cyclicRoutinesEnabled = Boolean(rows[0].cyclic_routines_enabled);
        lastCompletedRoutineId = rows[0].last_completed_routine_id ?? null;
        lastCompletedRoutineName = rows[0].last_completed_routine_name ?? null;
        pairedScaleMac = rows[0].paired_scale_mac ? String(rows[0].paired_scale_mac).toUpperCase() : null;
        pairedScaleName = rows[0].paired_scale_name || null;
      }
      try {
        const { rows: mrRows } = await pool.query(
          `SELECT umr.routine_id
           FROM user_my_routines umr
           JOIN workout_routines wr ON wr.id = umr.routine_id AND wr.deleted_at IS NULL
           WHERE umr.user_id = $1
           ORDER BY umr.sort_order ASC, umr.added_at ASC, umr.id ASC;`,
          [checkedUserId]
        );
        myRoutineIds = mrRows.map((r: any) => Number(r.routine_id));
      } catch (_e) {
        myRoutineIds = null;
      }
      subscription = await PlansService.getUserSubscriptionEntitlements(checkedUserId);
    }

    sendSuccess(
      res,
      {
        ...versions,
        isUserActive,
        checkedUserId,
        subscription,
        uiTheme,
        themeMode,
        userType,
        isDeveloper: userType === 'desarrollador',
        avatarUrl,
        mobileSessionActive,
        appConnectionMode,
        cyclicRoutinesEnabled,
        lastCompletedRoutineId,
        lastCompletedRoutineName,
        myRoutineIds,
        pairedScaleMac,
        pairedScaleName,
        serverTime: Date.now(),
      },
      'Estado de sincronización y usuario obtenido.'
    );
  } catch (error: any) {
    sendSuccess(
      res,
      {
        ...syncManager.getVersions(),
        isUserActive: true,
        uiTheme: 'default',
        themeMode: 'dark',
        userType: 'atleta',
        isDeveloper: false,
        appConnectionMode: 'internet',
        cyclicRoutinesEnabled: false,
        lastCompletedRoutineId: null,
        lastCompletedRoutineName: null,
        serverTime: Date.now(),
      },
      'Estado devuelto con valores por defecto.'
    );
  }
});

/**
 * GET /api/v1/sync/connection-mode
 * Obtiene el modo de conexión global configurado para las apps móviles y TV ('internet' | 'lan').
 */
router.get('/connection-mode', async (_req: Request, res: Response) => {
  try {
    const mode = await getGlobalAppConnectionMode();
    sendSuccess(res, { mode }, 'Modo de conexión global obtenido.');
  } catch (err: any) {
    sendError(res, err?.message || 'Error consultando modo de conexión.', 500);
  }
});

/**
 * PUT /api/v1/sync/connection-mode
 * Actualiza el modo de conexión global de las apps desde el panel web administrador ('internet' | 'lan').
 */
router.put('/connection-mode', requireAuth, async (req: Request, res: Response) => {
  try {
    const raw = String(req.body?.mode || '').trim().toLowerCase();
    if (raw !== 'internet' && raw !== 'lan') {
      sendError(res, "El modo debe ser 'internet' o 'lan'.", 400);
      return;
    }
    await pool.query(
      `INSERT INTO app_settings (setting_key, setting_value, updated_at)
       VALUES ('app_connection_mode', $1, NOW())
       ON CONFLICT (setting_key) DO UPDATE SET setting_value = EXCLUDED.setting_value, updated_at = NOW();`,
      [raw]
    );
    connectionModeCache = { mode: raw as 'internet' | 'lan', expiresAt: Date.now() + CONNECTION_MODE_TTL_MS };
    sendSuccess(
      res,
      { mode: raw },
      `Modo de conexión de las apps actualizado a ${raw === 'internet' ? 'Internet (HTTPS)' : 'Red Local (LAN)'}.`
    );
  } catch (err: any) {
    sendError(res, err?.message || 'Error guardando modo de conexión.', 500);
  }
});

/**
 * POST /api/v1/sync/user-theme
 * Persiste el tema visual (`uiTheme`) y/o modo claro/oscuro (`themeMode`) por cuenta en PostgreSQL
 * y lo sincroniza al instante con todas las sesiones TV vinculadas de ese usuario.
 */
router.post('/user-theme', async (req: Request, res: Response) => {
  try {
    let userId: number | null = req.body?.userId ? parseInt(String(req.body.userId), 10) : null;
    if ((!userId || Number.isNaN(userId)) && req.headers.authorization?.startsWith('Bearer ')) {
      try {
        const token = req.headers.authorization.split(' ')[1];
        const decoded = jwt.verify(token, env.JWT_SECRET) as { userId?: number };
        if (decoded?.userId) userId = decoded.userId;
      } catch (_e) { }
    }
    if (!userId || Number.isNaN(userId) || userId <= 0) {
      sendError(res, 'userId válido requerido para actualizar el tema de la cuenta.', 400);
      return;
    }

    const uiTheme = typeof req.body?.uiTheme === 'string' && req.body.uiTheme.trim()
      ? req.body.uiTheme.trim().slice(0, 64)
      : null;
    const themeMode = req.body?.themeMode === 'light' || req.body?.themeMode === 'dark'
      ? req.body.themeMode
      : null;

    if (!uiTheme && !themeMode) {
      sendError(res, 'Debes enviar uiTheme o themeMode.', 400);
      return;
    }

    const { rows } = await pool.query(
      `UPDATE users
       SET ui_theme = COALESCE($1, ui_theme),
           theme_mode = COALESCE($2, theme_mode),
           updated_at = NOW()
       WHERE id = $3 AND deleted_at IS NULL
       RETURNING id, ui_theme, theme_mode;`,
      [uiTheme, themeMode, userId]
    );

    if (rows.length === 0) {
      sendError(res, 'Usuario no encontrado.', 404);
      return;
    }

    const savedUiTheme = rows[0].ui_theme || 'default';
    const savedThemeMode = rows[0].theme_mode || 'dark';

    // Sincronizar al instante con cualquier pantalla TV vinculada a esta cuenta
    TvService.syncAccountTheme(userId, savedUiTheme, savedThemeMode as 'light' | 'dark');

    sendSuccess(
      res,
      {
        userId,
        uiTheme: savedUiTheme,
        themeMode: savedThemeMode,
      },
      'Tema visual de la cuenta actualizado y sincronizado.'
    );
  } catch (err: any) {
    sendError(res, err?.message || 'Error guardando tema visual de la cuenta.', 500);
  }
});

export default router;
