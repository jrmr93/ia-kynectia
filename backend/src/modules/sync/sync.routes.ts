import { Router, Request, Response } from 'express';
import jwt from 'jsonwebtoken';
import { env } from '../../config/env';
import { pool } from '../../database/pool';
import { sendError, sendSuccess } from '../../utils/response';
import { syncManager } from '../../utils/syncManager';
import { TvService } from '../tv/tv.routes';
import { PlansService } from '../plans/plans.service';

const router = Router();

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

    // 3. Consultar estado, suscripción/permisos y tema visual de la cuenta en tiempo real en PostgreSQL
    let subscription: any = null;
    let uiTheme = 'default';
    let themeMode = 'dark';
    if (checkedUserId && !isNaN(checkedUserId)) {
      const { rows } = await pool.query(
        'SELECT id, is_active, ui_theme, theme_mode FROM users WHERE id = $1 AND deleted_at IS NULL;',
        [checkedUserId]
      );
      if (rows.length === 0 || rows[0].is_active === false) {
        isUserActive = false;
      } else {
        isUserActive = true;
        uiTheme = rows[0].ui_theme || 'default';
        themeMode = rows[0].theme_mode || 'dark';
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
        serverTime: Date.now(),
      },
      'Estado devuelto con valores por defecto.'
    );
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
