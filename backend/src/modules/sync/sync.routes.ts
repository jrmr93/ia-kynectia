import { Router, Request, Response } from 'express';
import jwt from 'jsonwebtoken';
import { env } from '../../config/env';
import { pool } from '../../database/pool';
import { sendSuccess } from '../../utils/response';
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

    // 3. Consultar estado y suscripción/permisos del plan en tiempo real en PostgreSQL
    let subscription: any = null;
    if (checkedUserId && !isNaN(checkedUserId)) {
      const { rows } = await pool.query(
        'SELECT id, is_active FROM users WHERE id = $1 AND deleted_at IS NULL;',
        [checkedUserId]
      );
      if (rows.length === 0 || rows[0].is_active === false) {
        isUserActive = false;
      } else {
        isUserActive = true;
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
        serverTime: Date.now(),
      },
      'Estado devuelto con valores por defecto.'
    );
  }
});

export default router;
