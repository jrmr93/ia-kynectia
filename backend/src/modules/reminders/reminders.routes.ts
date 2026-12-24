import { Router, Request, Response } from 'express';
import { z } from 'zod';
import { pool } from '../../database/pool';
import { sendError, sendSuccess } from '../../utils/response';
import { syncManager } from '../../utils/syncManager';
import { PlansService } from '../plans/plans.service';
import { TvService } from '../tv/tv.routes';

const router = Router();

const reminderSchema = z.object({
  user_id: z.coerce.number().int().positive().optional(),
  userId: z.coerce.number().int().positive().optional(),
  title: z.string().trim().min(1, 'El título es obligatorio').max(140),
  description: z.string().trim().max(400).nullable().optional(),
  category: z.enum(['weight', 'workout', 'nutrition', 'water', 'supplement', 'custom']).default('custom'),
  hour: z.coerce.number().int().min(0).max(23),
  minute: z.coerce.number().int().min(0).max(59),
  days_of_week: z.array(z.coerce.number().int().min(1).max(7)).max(7).optional().default([1, 2, 3, 4, 5, 6, 7]),
  interval_minutes: z.coerce.number().int().min(15).max(720).nullable().optional(),
  end_hour: z.coerce.number().int().min(0).max(23).nullable().optional(),
  end_minute: z.coerce.number().int().min(0).max(59).nullable().optional(),
  sound_enabled: z.boolean().optional().default(true),
  vibration_enabled: z.boolean().optional().default(true),
  is_alarm_style: z.boolean().optional().default(false),
  notify_on_tv: z.boolean().optional().default(false),
  linked_routine_id: z.coerce.number().int().positive().nullable().optional(),
  is_enabled: z.boolean().optional().default(true),
});

function resolveUserId(req: Request, explicit?: any): number {
  const fromAuth = req.user?.id;
  if (fromAuth && fromAuth > 0) return fromAuth;
  const candidate = Number(explicit ?? req.query?.userId ?? req.query?.user_id ?? req.body?.user_id ?? req.body?.userId);
  return Number.isInteger(candidate) && candidate > 0 ? candidate : 0;
}

function mapRow(row: any) {
  return {
    id: Number(row.id),
    user_id: Number(row.user_id),
    title: String(row.title),
    description: row.description || null,
    category: String(row.category || 'custom'),
    hour: Number(row.hour),
    minute: Number(row.minute),
    days_of_week: Array.isArray(row.days_of_week) ? row.days_of_week.map((n: any) => Number(n)) : [],
    interval_minutes: row.interval_minutes !== null && row.interval_minutes !== undefined ? Number(row.interval_minutes) : null,
    end_hour: row.end_hour !== null && row.end_hour !== undefined ? Number(row.end_hour) : null,
    end_minute: row.end_minute !== null && row.end_minute !== undefined ? Number(row.end_minute) : null,
    sound_enabled: Boolean(row.sound_enabled),
    vibration_enabled: Boolean(row.vibration_enabled),
    is_alarm_style: Boolean(row.is_alarm_style),
    notify_on_tv: Boolean(row.notify_on_tv),
    linked_routine_id: row.linked_routine_id !== null && row.linked_routine_id !== undefined ? Number(row.linked_routine_id) : null,
    linked_routine_name: row.linked_routine_name || null,
    is_enabled: Boolean(row.is_enabled),
    created_at: row.created_at,
    updated_at: row.updated_at,
  };
}

function validateInterval(hour: number, minute: number, interval?: number | null, endHour?: number | null, endMinute?: number | null): string | null {
  if (!interval) return null;
  if (endHour === null || endHour === undefined || endMinute === null || endMinute === undefined) {
    return 'Debes indicar la hora final para un recordatorio por intervalo.';
  }
  const startTotal = hour * 60 + minute;
  const endTotal = endHour * 60 + endMinute;
  if (endTotal <= startTotal) {
    return 'La hora final debe ser posterior a la hora inicial.';
  }
  return null;
}

/**
 * GET /api/v1/reminders?userId=13
 */
router.get('/', async (req: Request, res: Response) => {
  try {
    const userId = resolveUserId(req);
    if (!userId) {
      sendError(res, 'userId es obligatorio.', 400);
      return;
    }
    const { rows } = await pool.query(
      `SELECT r.*, wr.name AS linked_routine_name
       FROM user_reminders r
       LEFT JOIN workout_routines wr ON wr.id = r.linked_routine_id AND wr.deleted_at IS NULL
       WHERE r.user_id = $1
       ORDER BY r.hour ASC, r.minute ASC, r.id ASC;`,
      [userId]
    );
    const entitlements = await PlansService.getUserSubscriptionEntitlements(userId);
    sendSuccess(
      res,
      {
        items: rows.map(mapRow),
        reminders_version: syncManager.getVersions().remindersVersion,
        allow_reminders: entitlements.features.allowReminders,
        max_reminders: entitlements.features.maxReminders,
      },
      'Recordatorios obtenidos.'
    );
  } catch (err: any) {
    sendError(res, err?.message || 'Error obteniendo recordatorios.', 500);
  }
});

/**
 * POST /api/v1/reminders
 */
router.post('/', async (req: Request, res: Response) => {
  try {
    const parsed = reminderSchema.safeParse(req.body);
    if (!parsed.success) {
      sendError(res, 'Datos de recordatorio inválidos.', 400, parsed.error.flatten().fieldErrors);
      return;
    }
    const d = parsed.data;
    const userId = resolveUserId(req, d.user_id ?? d.userId);
    if (!userId) {
      sendError(res, 'userId es obligatorio.', 400);
      return;
    }

    const entitlements = await PlansService.getUserSubscriptionEntitlements(userId);
    if (!entitlements.features.allowReminders) {
      sendError(res, `Tu plan "${entitlements.planName}" no incluye recordatorios y alarmas.`, 403);
      return;
    }
    if (entitlements.features.maxReminders !== null) {
      const countRes = await pool.query(
        'SELECT COUNT(*)::int AS total FROM user_reminders WHERE user_id = $1;',
        [userId]
      );
      const count = countRes.rows[0]?.total || 0;
      if (count >= entitlements.features.maxReminders) {
        sendError(
          res,
          `Alcanzaste el límite de ${entitlements.features.maxReminders} recordatorio(s) en tu plan "${entitlements.planName}".`,
          403
        );
        return;
      }
    }

    const intervalError = validateInterval(d.hour, d.minute, d.interval_minutes, d.end_hour, d.end_minute);
    if (intervalError) {
      sendError(res, intervalError, 400);
      return;
    }

    const cleanDays = Array.from(new Set(d.days_of_week || [])).sort((a, b) => a - b);
    const { rows } = await pool.query(
      `INSERT INTO user_reminders (
         user_id, title, description, category, hour, minute, days_of_week,
         interval_minutes, end_hour, end_minute,
         sound_enabled, vibration_enabled, is_alarm_style, notify_on_tv,
         linked_routine_id, is_enabled, updated_at
       ) VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11,$12,$13,$14,$15,$16,NOW())
       RETURNING *;`,
      [
        userId,
        d.title,
        d.description || null,
        d.category,
        d.hour,
        d.minute,
        cleanDays,
        d.interval_minutes || null,
        d.interval_minutes ? (d.end_hour ?? null) : null,
        d.interval_minutes ? (d.end_minute ?? null) : null,
        d.sound_enabled,
        d.vibration_enabled,
        d.is_alarm_style,
        d.notify_on_tv,
        d.linked_routine_id || null,
        d.is_enabled,
      ]
    );

    const remindersVersion = syncManager.bumpReminders();
    TvService.notifyUserEvent(userId, 'reminders', { action: 'create', id: rows[0].id, remindersVersion });
    sendSuccess(res, mapRow(rows[0]), 'Recordatorio creado.', 201);
  } catch (err: any) {
    sendError(res, err?.message || 'Error creando recordatorio.', 500);
  }
});

/**
 * PUT /api/v1/reminders/:id
 */
router.put('/:id', async (req: Request, res: Response) => {
  try {
    const id = parseInt(String(req.params.id), 10);
    if (!Number.isInteger(id) || id <= 0) {
      sendError(res, 'ID inválido.', 400);
      return;
    }
    const parsed = reminderSchema.safeParse(req.body);
    if (!parsed.success) {
      sendError(res, 'Datos de recordatorio inválidos.', 400, parsed.error.flatten().fieldErrors);
      return;
    }
    const d = parsed.data;
    const userId = resolveUserId(req, d.user_id ?? d.userId);
    if (!userId) {
      sendError(res, 'userId es obligatorio.', 400);
      return;
    }

    const entitlements = await PlansService.getUserSubscriptionEntitlements(userId);
    if (!entitlements.features.allowReminders) {
      sendError(res, `Tu plan "${entitlements.planName}" no incluye recordatorios y alarmas.`, 403);
      return;
    }

    const intervalError = validateInterval(d.hour, d.minute, d.interval_minutes, d.end_hour, d.end_minute);
    if (intervalError) {
      sendError(res, intervalError, 400);
      return;
    }

    const cleanDays = Array.from(new Set(d.days_of_week || [])).sort((a, b) => a - b);
    const { rows } = await pool.query(
      `UPDATE user_reminders
       SET title = $1,
           description = $2,
           category = $3,
           hour = $4,
           minute = $5,
           days_of_week = $6,
           interval_minutes = $7,
           end_hour = $8,
           end_minute = $9,
           sound_enabled = $10,
           vibration_enabled = $11,
           is_alarm_style = $12,
           notify_on_tv = $13,
           linked_routine_id = $14,
           is_enabled = $15,
           updated_at = NOW()
       WHERE id = $16 AND user_id = $17
       RETURNING *;`,
      [
        d.title,
        d.description || null,
        d.category,
        d.hour,
        d.minute,
        cleanDays,
        d.interval_minutes || null,
        d.interval_minutes ? (d.end_hour ?? null) : null,
        d.interval_minutes ? (d.end_minute ?? null) : null,
        d.sound_enabled,
        d.vibration_enabled,
        d.is_alarm_style,
        d.notify_on_tv,
        d.linked_routine_id || null,
        d.is_enabled,
        id,
        userId,
      ]
    );
    if (rows.length === 0) {
      sendError(res, 'Recordatorio no encontrado.', 404);
      return;
    }

    const remindersVersion = syncManager.bumpReminders();
    TvService.notifyUserEvent(userId, 'reminders', { action: 'update', id, remindersVersion });
    sendSuccess(res, mapRow(rows[0]), 'Recordatorio actualizado.');
  } catch (err: any) {
    sendError(res, err?.message || 'Error actualizando recordatorio.', 500);
  }
});

/**
 * PATCH /api/v1/reminders/:id/toggle
 */
router.patch('/:id/toggle', async (req: Request, res: Response) => {
  try {
    const id = parseInt(String(req.params.id), 10);
    const userId = resolveUserId(req, req.body?.user_id ?? req.body?.userId);
    const isEnabled = Boolean(req.body?.is_enabled);
    if (!Number.isInteger(id) || id <= 0 || !userId) {
      sendError(res, 'Parámetros inválidos.', 400);
      return;
    }
    if (isEnabled) {
      const entitlements = await PlansService.getUserSubscriptionEntitlements(userId);
      if (!entitlements.features.allowReminders) {
        sendError(res, `Tu plan "${entitlements.planName}" no incluye recordatorios y alarmas.`, 403);
        return;
      }
    }
    const { rows } = await pool.query(
      `UPDATE user_reminders SET is_enabled = $1, updated_at = NOW() WHERE id = $2 AND user_id = $3 RETURNING *;`,
      [isEnabled, id, userId]
    );
    if (rows.length === 0) {
      sendError(res, 'Recordatorio no encontrado.', 404);
      return;
    }
    const remindersVersion = syncManager.bumpReminders();
    TvService.notifyUserEvent(userId, 'reminders', { action: 'toggle', id, isEnabled, remindersVersion });
    sendSuccess(res, mapRow(rows[0]), isEnabled ? 'Recordatorio activado.' : 'Recordatorio desactivado.');
  } catch (err: any) {
    sendError(res, err?.message || 'Error actualizando estado del recordatorio.', 500);
  }
});

/**
 * DELETE /api/v1/reminders/:id?userId=13
 */
router.delete('/:id', async (req: Request, res: Response) => {
  try {
    const id = parseInt(String(req.params.id), 10);
    const userId = resolveUserId(req);
    if (!Number.isInteger(id) || id <= 0 || !userId) {
      sendError(res, 'Parámetros inválidos.', 400);
      return;
    }
    const { rows } = await pool.query(
      `DELETE FROM user_reminders WHERE id = $1 AND user_id = $2 RETURNING id;`,
      [id, userId]
    );
    if (rows.length === 0) {
      sendError(res, 'Recordatorio no encontrado.', 404);
      return;
    }
    const remindersVersion = syncManager.bumpReminders();
    TvService.notifyUserEvent(userId, 'reminders', { action: 'delete', id, remindersVersion });
    sendSuccess(res, { deletedId: id }, 'Recordatorio eliminado.');
  } catch (err: any) {
    sendError(res, err?.message || 'Error eliminando recordatorio.', 500);
  }
});

export default router;
