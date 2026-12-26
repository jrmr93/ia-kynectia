import { pool } from '../../database/pool';
import { recordAuditLog } from '../../utils/logger';
import { getFirebaseMessaging, getFirebaseStatus } from './firebase';

export type NotificationCategory =
  | 'new_routine'
  | 'new_exercise'
  | 'promotion'
  | 'plan_alert'
  | 'announcement';

export type NotificationSegment =
  | 'all'
  | 'plan_free'
  | 'plan_pro'
  | 'plan_vip'
  | 'user';

export type NotificationActionType =
  | 'none'
  | 'routine'
  | 'exercise'
  | 'exercises'
  | 'workouts'
  | 'progress'
  | 'settings'
  | 'url';

export interface NotificationPreferences {
  new_routines: boolean;
  new_exercises: boolean;
  promotions: boolean;
  plan_alerts: boolean;
}

export interface SendNotificationDto {
  title: string;
  body: string;
  imageUrl?: string | null;
  category: NotificationCategory;
  targetSegment: NotificationSegment;
  targetUserId?: number | null;
  actionType?: NotificationActionType;
  actionTarget?: string | null;
}

const DEFAULT_PREFS: NotificationPreferences = {
  new_routines: true,
  new_exercises: true,
  promotions: true,
  plan_alerts: true,
};

function resolvePublicImageUrl(url?: string | null): string | undefined {
  const clean = url?.trim();
  if (!clean) return undefined;
  if (/^https?:\/\//i.test(clean)) return clean;
  if (clean.startsWith('/')) {
    const publicBase = (process.env.PUBLIC_API_BASE_URL || 'https://kynectia.maldo.uk').replace(/\/+$/, '');
    return `${publicBase}${clean}`;
  }
  return undefined;
}

function preferenceColumnForCategory(category: NotificationCategory): keyof NotificationPreferences | null {
  switch (category) {
    case 'new_routine':
      return 'new_routines';
    case 'new_exercise':
      return 'new_exercises';
    case 'promotion':
      return 'promotions';
    case 'plan_alert':
      return 'plan_alerts';
    default:
      return null;
  }
}

function androidChannelForCategory(category: NotificationCategory): string {
  switch (category) {
    case 'new_routine':
    case 'new_exercise':
      return 'kynectia_routines';
    case 'promotion':
      return 'kynectia_promotions';
    case 'plan_alert':
      return 'kynectia_plan_alerts';
    default:
      return 'kynectia_general';
  }
}

function buildTargetQuery(
  segment: NotificationSegment,
  category: NotificationCategory,
  targetUserId?: number | null
): { sql: string; params: any[] } {
  const conditions: string[] = [
    `u.deleted_at IS NULL`,
    `u.is_active = TRUE`,
    `t.platform = 'mobile'`,
  ];
  const params: any[] = [];

  const prefCol = preferenceColumnForCategory(category);
  if (prefCol) {
    conditions.push(`COALESCE(pref.${prefCol}, TRUE) = TRUE`);
  }

  if (segment === 'user') {
    params.push(Number(targetUserId || 0));
    conditions.push(`u.id = $${params.length}`);
  } else if (segment === 'plan_free') {
    conditions.push(`(
      NOT EXISTS (
        SELECT 1 FROM user_subscriptions s
        JOIN plans p ON p.id = s.plan_id
        WHERE s.user_id = u.id AND s.status = 'active' AND s.start_date <= NOW() AND s.end_date >= NOW() AND p.deleted_at IS NULL
      )
      OR EXISTS (
        SELECT 1 FROM user_subscriptions s
        JOIN plans p ON p.id = s.plan_id
        WHERE s.user_id = u.id AND s.status = 'active' AND s.start_date <= NOW() AND s.end_date >= NOW() AND p.deleted_at IS NULL
          AND p.billing_cycle = 'free'
      )
    )`);
  } else if (segment === 'plan_pro') {
    conditions.push(`EXISTS (
      SELECT 1 FROM user_subscriptions s
      JOIN plans p ON p.id = s.plan_id
      WHERE s.user_id = u.id AND s.status = 'active' AND s.start_date <= NOW() AND s.end_date >= NOW() AND p.deleted_at IS NULL
        AND p.billing_cycle <> 'free'
        AND LOWER(p.name) LIKE '%pro%'
    )`);
  } else if (segment === 'plan_vip') {
    conditions.push(`EXISTS (
      SELECT 1 FROM user_subscriptions s
      JOIN plans p ON p.id = s.plan_id
      WHERE s.user_id = u.id AND s.status = 'active' AND s.start_date <= NOW() AND s.end_date >= NOW() AND p.deleted_at IS NULL
        AND (LOWER(p.name) LIKE '%vip%' OR LOWER(p.name) LIKE '%elite%' OR p.billing_cycle = 'annual')
    )`);
  }

  const sql = `
    SELECT t.fcm_token, t.user_id
    FROM user_device_tokens t
    JOIN users u ON u.id = t.user_id
    LEFT JOIN user_notification_preferences pref ON pref.user_id = u.id
    WHERE ${conditions.join(' AND ')};
  `;
  return { sql, params };
}

export class NotificationsService {
  static getStatus() {
    return getFirebaseStatus();
  }

  static async registerToken(
    userId: number,
    fcmToken: string,
    platform = 'mobile',
    deviceName?: string | null,
    appVersion?: string | null
  ) {
    const cleanToken = fcmToken.trim();
    await pool.query(
      `INSERT INTO user_device_tokens (user_id, fcm_token, platform, device_name, app_version, updated_at)
       VALUES ($1, $2, $3, $4, $5, NOW())
       ON CONFLICT (fcm_token) DO UPDATE SET
         user_id = EXCLUDED.user_id,
         platform = EXCLUDED.platform,
         device_name = COALESCE(EXCLUDED.device_name, user_device_tokens.device_name),
         app_version = COALESCE(EXCLUDED.app_version, user_device_tokens.app_version),
         updated_at = NOW();`,
      [userId, cleanToken, platform, deviceName?.trim() || null, appVersion?.trim() || null]
    );
    await pool.query(
      `INSERT INTO user_notification_preferences (user_id) VALUES ($1) ON CONFLICT (user_id) DO NOTHING;`,
      [userId]
    );
    return { registered: true };
  }

  static async removeToken(userId: number, fcmToken?: string | null) {
    if (fcmToken?.trim()) {
      await pool.query(
        `DELETE FROM user_device_tokens WHERE user_id = $1 AND fcm_token = $2;`,
        [userId, fcmToken.trim()]
      );
    } else {
      await pool.query(`DELETE FROM user_device_tokens WHERE user_id = $1;`, [userId]);
    }
    return { removed: true };
  }

  static async getPreferences(userId: number): Promise<NotificationPreferences> {
    const { rows } = await pool.query(
      `SELECT new_routines, new_exercises, promotions, plan_alerts
       FROM user_notification_preferences
       WHERE user_id = $1 LIMIT 1;`,
      [userId]
    );
    if (rows.length === 0) return { ...DEFAULT_PREFS };
    return {
      new_routines: Boolean(rows[0].new_routines),
      new_exercises: Boolean(rows[0].new_exercises),
      promotions: Boolean(rows[0].promotions),
      plan_alerts: Boolean(rows[0].plan_alerts),
    };
  }

  static async updatePreferences(
    userId: number,
    dto: Partial<NotificationPreferences>
  ): Promise<NotificationPreferences> {
    const current = await this.getPreferences(userId);
    const next: NotificationPreferences = {
      new_routines: dto.new_routines !== undefined ? Boolean(dto.new_routines) : current.new_routines,
      new_exercises: dto.new_exercises !== undefined ? Boolean(dto.new_exercises) : current.new_exercises,
      promotions: dto.promotions !== undefined ? Boolean(dto.promotions) : current.promotions,
      plan_alerts: dto.plan_alerts !== undefined ? Boolean(dto.plan_alerts) : current.plan_alerts,
    };
    await pool.query(
      `INSERT INTO user_notification_preferences (user_id, new_routines, new_exercises, promotions, plan_alerts, updated_at)
       VALUES ($1, $2, $3, $4, $5, NOW())
       ON CONFLICT (user_id) DO UPDATE SET
         new_routines = EXCLUDED.new_routines,
         new_exercises = EXCLUDED.new_exercises,
         promotions = EXCLUDED.promotions,
         plan_alerts = EXCLUDED.plan_alerts,
         updated_at = NOW();`,
      [userId, next.new_routines, next.new_exercises, next.promotions, next.plan_alerts]
    );
    return next;
  }

  static async getInbox(userId: number, limit = 30) {
    const safeLimit = Math.min(100, Math.max(1, limit));
    const { rows } = await pool.query(
      `SELECT n.id, n.title, n.body, n.image_url, n.category, n.action_type, n.action_target, n.sent_at,
              (r.read_at IS NOT NULL) AS is_read
       FROM notifications_log n
       LEFT JOIN notification_reads r ON r.notification_id = n.id AND r.user_id = $1
       WHERE n.target_segment IN ('all', 'plan_free', 'plan_pro', 'plan_vip')
          OR n.target_user_id = $1
       ORDER BY n.sent_at DESC
       LIMIT $2;`,
      [userId, safeLimit]
    );
    const unreadCount = rows.filter((x: any) => !x.is_read).length;
    return { items: rows, unreadCount };
  }

  static async markRead(userId: number, notificationIds: number[]) {
    const ids = Array.from(new Set(notificationIds.filter((n) => Number.isInteger(n) && n > 0)));
    if (ids.length === 0) return { marked: 0 };
    await pool.query(
      `INSERT INTO notification_reads (notification_id, user_id, read_at)
       SELECT nid, $1, NOW()
       FROM unnest($2::int[]) AS nid
       ON CONFLICT (notification_id, user_id) DO NOTHING;`,
      [userId, ids]
    );
    return { marked: ids.length };
  }

  static async previewTarget(
    segment: NotificationSegment,
    category: NotificationCategory,
    targetUserId?: number | null
  ) {
    const { sql, params } = buildTargetQuery(segment, category, targetUserId);
    const { rows } = await pool.query(sql, params);
    const uniqueUsers = new Set(rows.map((r: any) => Number(r.user_id)));
    return {
      segment,
      category,
      usersCount: uniqueUsers.size,
      tokensCount: rows.length,
    };
  }

  static async sendNotification(
    dto: SendNotificationDto,
    adminId?: number,
    adminEmail?: string
  ) {
    const messaging = getFirebaseMessaging();
    if (!messaging) {
      throw {
        statusCode: 503,
        message: 'Firebase Cloud Messaging no está configurado en el servidor.',
      };
    }

    if (dto.targetSegment === 'user' && !dto.targetUserId) {
      throw { statusCode: 400, message: 'Debes seleccionar un usuario destino.' };
    }

    const { sql, params } = buildTargetQuery(dto.targetSegment, dto.category, dto.targetUserId);
    const { rows: targetRows } = await pool.query(sql, params);
    const tokens: string[] = Array.from(new Set(targetRows.map((r: any) => String(r.fcm_token)).filter(Boolean)));

    const publicImageUrl = resolvePublicImageUrl(dto.imageUrl);
    const channelId = androidChannelForCategory(dto.category);
    const actionType = dto.actionType || 'none';
    const actionTarget = dto.actionTarget?.trim() || '';

    let sentCount = 0;
    let failedCount = 0;
    const deadTokens: string[] = [];

    for (let i = 0; i < tokens.length; i += 500) {
      const chunk = tokens.slice(i, i + 500);
      const response = await messaging.sendEachForMulticast({
        tokens: chunk,
        notification: {
          title: dto.title.trim(),
          body: dto.body.trim(),
          ...(publicImageUrl ? { imageUrl: publicImageUrl } : {}),
        },
        data: {
          category: dto.category,
          action_type: actionType,
          action_target: actionTarget,
          image_url: publicImageUrl || '',
          title: dto.title.trim(),
          body: dto.body.trim(),
        },
        android: {
          priority: 'high',
          notification: {
            channelId,
            sound: 'default',
            ...(publicImageUrl ? { imageUrl: publicImageUrl } : {}),
          },
        },
      });
      sentCount += response.successCount;
      failedCount += response.failureCount;
      response.responses.forEach((resp: { success: boolean; error?: { code?: string } }, idx: number) => {
        if (!resp.success) {
          const code = resp.error?.code || '';
          if (
            code === 'messaging/registration-token-not-registered' ||
            code === 'messaging/invalid-registration-token'
          ) {
            deadTokens.push(chunk[idx]);
          }
        }
      });
    }

    if (deadTokens.length > 0) {
      await pool.query(`DELETE FROM user_device_tokens WHERE fcm_token = ANY($1::text[]);`, [deadTokens]);
    }

    const { rows: logRows } = await pool.query(
      `INSERT INTO notifications_log (
         title, body, image_url, category, target_segment, target_user_id,
         action_type, action_target, sent_count, failed_count, created_by, created_by_email, sent_at
       ) VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11,$12,NOW())
       RETURNING *;`,
      [
        dto.title.trim(),
        dto.body.trim(),
        publicImageUrl || null,
        dto.category,
        dto.targetSegment,
        dto.targetSegment === 'user' ? dto.targetUserId : null,
        actionType,
        actionTarget || null,
        sentCount,
        failedCount,
        adminId || null,
        adminEmail || null,
      ]
    );

    await recordAuditLog({
      adminId,
      adminEmail,
      action: 'CREATE',
      entityType: 'notifications_log',
      entityId: logRows[0].id,
      newValues: {
        title: dto.title.trim(),
        category: dto.category,
        targetSegment: dto.targetSegment,
        sentCount,
        failedCount,
        cleanedTokens: deadTokens.length,
      },
    });

    return {
      notification: logRows[0],
      sentCount,
      failedCount,
      cleanedTokens: deadTokens.length,
      totalTargetedTokens: tokens.length,
    };
  }

  static async listHistory(limit = 50) {
    const safeLimit = Math.min(200, Math.max(1, limit));
    const { rows } = await pool.query(
      `SELECT n.*, u.full_name AS target_user_name, u.email AS target_user_email
       FROM notifications_log n
       LEFT JOIN users u ON u.id = n.target_user_id
       ORDER BY n.sent_at DESC
       LIMIT $1;`,
      [safeLimit]
    );
    return rows;
  }

  static async deleteHistory(ids: number[], adminId?: number, adminEmail?: string) {
    const cleanIds = Array.from(new Set(ids.map((n) => Number(n)).filter((n) => Number.isInteger(n) && n > 0)));
    if (cleanIds.length === 0) {
      throw { statusCode: 400, message: 'Debes indicar al menos una notificación válida para eliminar.' };
    }
    const { rows } = await pool.query(
      `DELETE FROM notifications_log
       WHERE id = ANY($1::int[])
       RETURNING id, title;`,
      [cleanIds]
    );
    const deletedIds = rows.map((r: any) => Number(r.id));
    if (deletedIds.length > 0) {
      await recordAuditLog({
        adminId,
        adminEmail,
        action: 'DELETE',
        entityType: 'notifications_log',
        entityId: deletedIds.length === 1 ? deletedIds[0] : undefined,
        oldValues: {
          deletedCount: deletedIds.length,
          deletedIds,
          titles: rows.map((r: any) => r.title),
        },
      });
    }
    return {
      deletedCount: deletedIds.length,
      deletedIds,
    };
  }

  static async getOverviewStats() {
    const { rows } = await pool.query(`
      SELECT
        (SELECT COUNT(DISTINCT user_id)::int FROM user_device_tokens WHERE platform = 'mobile') AS registered_users,
        (SELECT COUNT(*)::int FROM user_device_tokens WHERE platform = 'mobile') AS registered_devices,
        (SELECT COUNT(*)::int FROM notifications_log) AS total_campaigns,
        (SELECT COALESCE(SUM(sent_count), 0)::int FROM notifications_log) AS total_sent;
    `);
    return rows[0];
  }
}
