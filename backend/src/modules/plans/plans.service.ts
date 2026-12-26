import { pool, withTransaction } from '../../database/pool';
import { recordAuditLog } from '../../utils/logger';
import { syncManager } from '../../utils/syncManager';

export interface PlanFeaturesConfig {
  // Contenido y guía de ejercicios
  allowVideoPlayback: boolean;
  allowHdOfflineMedia: boolean;
  allowInstructions: boolean;
  allowSafetyRecommendations: boolean;
  allowExerciseCatalogFilter: boolean;
  // Rutinas y entrenamiento
  allowCustomRoutines: boolean;
  allowCyclicRoutines: boolean;
  allowProgressiveOverload: boolean;
  allowRestTimerCustomization: boolean;
  allowAiRoutineSuggestions: boolean;
  // Progreso corporal y salud
  allowWorkoutHistory: boolean;
  allowBodyMeasurements: boolean;
  allowBleScale: boolean;
  allowProgressPhotos: boolean;
  allowBodyProgressCharts: boolean;
  allowNutritionModule: boolean;
  allowReminders: boolean;
  // TV, música y experiencia
  allowTvMonitor: boolean;
  allowTvRemoteMapping: boolean;
  allowMusicPlayer: boolean;
  allowSpotifyIntegration: boolean;
  allowCustomThemes: boolean;
  allowAdFreeExperience: boolean;
  allowPrioritySupport: boolean;
  // Límites numéricos (null = ilimitado)
  maxCustomRoutines: number | null;
  maxWeeklyWorkouts: number | null;
  maxBodyMeasurementsPerMonth: number | null;
  maxProgressPhotosPerMonth: number | null;
  maxTvDevices: number | null;
  maxReminders: number | null;
}

export const DEFAULT_PLAN_FEATURES: PlanFeaturesConfig = {
  allowVideoPlayback: true,
  allowHdOfflineMedia: true,
  allowInstructions: true,
  allowSafetyRecommendations: true,
  allowExerciseCatalogFilter: true,
  allowCustomRoutines: true,
  allowCyclicRoutines: true,
  allowProgressiveOverload: true,
  allowRestTimerCustomization: true,
  allowAiRoutineSuggestions: false,
  allowWorkoutHistory: true,
  allowBodyMeasurements: true,
  allowBleScale: true,
  allowProgressPhotos: true,
  allowBodyProgressCharts: true,
  allowNutritionModule: true,
  allowReminders: true,
  allowTvMonitor: true,
  allowTvRemoteMapping: true,
  allowMusicPlayer: true,
  allowSpotifyIntegration: false,
  allowCustomThemes: true,
  allowAdFreeExperience: true,
  allowPrioritySupport: false,
  maxCustomRoutines: null,
  maxWeeklyWorkouts: null,
  maxBodyMeasurementsPerMonth: null,
  maxProgressPhotosPerMonth: null,
  maxTvDevices: null,
  maxReminders: null,
};

export function normalizePlanFeaturesConfig(raw: any): PlanFeaturesConfig {
  const obj = raw && typeof raw === 'object' ? raw : {};
  const toBool = (val: any, fallback: boolean): boolean =>
    val !== undefined ? Boolean(val) : fallback;
  const toNullablePositiveInt = (val: any): number | null => {
    if (val === null || val === undefined || val === '') return null;
    const n = Number(val);
    if (!Number.isFinite(n) || n <= 0) return null;
    return Math.floor(n);
  };
  const toNullableNonNegativeInt = (val: any): number | null => {
    if (val === null || val === undefined || val === '') return null;
    const n = Number(val);
    if (!Number.isFinite(n) || n < 0) return null;
    return Math.floor(n);
  };
  return {
    allowVideoPlayback: toBool(obj.allowVideoPlayback, true),
    allowHdOfflineMedia: toBool(obj.allowHdOfflineMedia, true),
    allowInstructions: toBool(obj.allowInstructions, true),
    allowSafetyRecommendations: toBool(obj.allowSafetyRecommendations, true),
    allowExerciseCatalogFilter: toBool(obj.allowExerciseCatalogFilter, true),
    allowCustomRoutines: toBool(obj.allowCustomRoutines, true),
    allowCyclicRoutines: toBool(obj.allowCyclicRoutines, true),
    allowProgressiveOverload: toBool(obj.allowProgressiveOverload, true),
    allowRestTimerCustomization: toBool(obj.allowRestTimerCustomization, true),
    allowAiRoutineSuggestions: toBool(obj.allowAiRoutineSuggestions, false),
    allowWorkoutHistory: toBool(obj.allowWorkoutHistory, true),
    allowBodyMeasurements: toBool(obj.allowBodyMeasurements, true),
    allowBleScale: toBool(obj.allowBleScale, true),
    allowProgressPhotos: toBool(obj.allowProgressPhotos, true),
    allowBodyProgressCharts: toBool(obj.allowBodyProgressCharts, true),
    allowNutritionModule: toBool(obj.allowNutritionModule, true),
    allowReminders: toBool(obj.allowReminders, true),
    allowTvMonitor: toBool(obj.allowTvMonitor, true),
    allowTvRemoteMapping: toBool(obj.allowTvRemoteMapping, true),
    allowMusicPlayer: toBool(obj.allowMusicPlayer, true),
    allowSpotifyIntegration: toBool(obj.allowSpotifyIntegration, false),
    allowCustomThemes: toBool(obj.allowCustomThemes, true),
    allowAdFreeExperience: toBool(obj.allowAdFreeExperience, true),
    allowPrioritySupport: toBool(obj.allowPrioritySupport, false),
    maxCustomRoutines: toNullablePositiveInt(obj.maxCustomRoutines),
    maxWeeklyWorkouts: toNullablePositiveInt(obj.maxWeeklyWorkouts),
    maxBodyMeasurementsPerMonth: toNullableNonNegativeInt(obj.maxBodyMeasurementsPerMonth),
    maxProgressPhotosPerMonth: toNullableNonNegativeInt(obj.maxProgressPhotosPerMonth),
    maxTvDevices: toNullablePositiveInt(obj.maxTvDevices),
    maxReminders: toNullableNonNegativeInt(obj.maxReminders),
  };
}

export function resolvePlanBadgeTier(planName: string, billingCycle?: string): 'free' | 'pro' | 'vip' {
  const n = (planName || '').toLowerCase();
  const c = (billingCycle || '').toLowerCase();
  if (c === 'annual' || n.includes('vip') || n.includes('elite') || n.includes('élite') || n.includes('anual')) {
    return 'vip';
  }
  if (c === 'free' || n.includes('gratuito') || n.includes('starter') || n.includes('básico') || n.includes('basico')) {
    return 'free';
  }
  return 'pro';
}

export interface PlanDto {
  name: string;
  description?: string;
  billingCycle: 'monthly' | 'quarterly' | 'biannual' | 'annual' | 'free';
  price: number;
  currency?: string;
  benefits?: string[];
  featuresConfig?: Partial<PlanFeaturesConfig>;
  isActive?: boolean;
  discountPercent?: number;
  promoEndDate?: string;
}

const ENTITLEMENTS_CACHE_TTL_MS = 60_000;
const EXPIRE_GLOBAL_INTERVAL_MS = 60_000;
const EXPIRE_USER_INTERVAL_MS = 30_000;
const entitlementsCache = new Map<number, { data: any; expiresAt: number; usersVersion: number }>();
let lastGlobalExpireCheckAt = 0;
const lastUserExpireCheckAt = new Map<number, number>();

export function invalidateEntitlementsCache(userId?: number): void {
  if (userId !== undefined) {
    entitlementsCache.delete(userId);
    lastUserExpireCheckAt.delete(userId);
  } else {
    entitlementsCache.clear();
    lastUserExpireCheckAt.clear();
    lastGlobalExpireCheckAt = 0;
  }
}

export class PlansService {
  static async list(isActive?: boolean) {
    const conditions: string[] = ['deleted_at IS NULL'];
    const params: any[] = [];

    if (isActive !== undefined) {
      params.push(isActive);
      conditions.push(`is_active = $${params.length}`);
    }

    const whereClause = `WHERE ${conditions.join(' AND ')}`;
    const query = `
      SELECT p.id, p.name, p.description, p.billing_cycle, p.price, p.currency,
             p.benefits, p.features_config, p.is_active, p.discount_percent, p.promo_end_date,
             p.created_at, p.updated_at,
             (SELECT COUNT(*)::int FROM user_subscriptions s WHERE s.plan_id = p.id AND s.status = 'active') as active_subscriptions_count
      FROM plans p
      ${whereClause}
      ORDER BY p.price ASC;
    `;

    const { rows } = await pool.query(query, params);
    return rows.map((row: any) => ({
      ...row,
      features_config: normalizePlanFeaturesConfig(row.features_config),
    }));
  }

  static async getById(id: number) {
    const query = `
      SELECT p.*,
             COALESCE((
               SELECT json_agg(json_build_object(
                 'id', s.id,
                 'userId', u.id,
                 'userName', u.full_name,
                 'userEmail', u.email,
                 'status', s.status,
                 'startDate', s.start_date,
                 'endDate', s.end_date,
                 'pricePaid', s.price_paid
               ))
               FROM user_subscriptions s
               JOIN users u ON s.user_id = u.id
               WHERE s.plan_id = p.id
               LIMIT 20
             ), '[]'::json) as recent_subscriptions
      FROM plans p
      WHERE p.id = $1 AND p.deleted_at IS NULL;
    `;

    const { rows } = await pool.query(query, [id]);
    if (rows.length === 0) {
      throw { statusCode: 404, message: 'Plan no encontrado.' };
    }
    return rows[0];
  }

  static async create(dto: PlanDto, adminId?: number, adminEmail?: string) {
    const normalizedFeatures = normalizePlanFeaturesConfig(dto.featuresConfig);
    const query = `
      INSERT INTO plans (
        name, description, billing_cycle, price, currency, benefits, features_config, is_active, discount_percent, promo_end_date
      ) VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10)
      RETURNING *;
    `;
    const values = [
      dto.name.trim(),
      dto.description || null,
      dto.billingCycle,
      dto.price,
      dto.currency || 'USD',
      JSON.stringify(dto.benefits || []),
      JSON.stringify(normalizedFeatures),
      dto.isActive !== undefined ? dto.isActive : true,
      dto.discountPercent || 0.0,
      dto.promoEndDate || null,
    ];

    const { rows } = await pool.query(query, values);
    const created = rows[0];

    await recordAuditLog({
      adminId,
      adminEmail,
      action: 'CREATE',
      entityType: 'plans',
      entityId: created.id,
      newValues: created,
    });

    syncManager.bumpUsers();
    return {
      ...created,
      features_config: normalizePlanFeaturesConfig(created.features_config),
    };
  }

  static async update(id: number, dto: Partial<PlanDto>, adminId?: number, adminEmail?: string) {
    const existing = await this.getById(id);
    const mergedFeatures = dto.featuresConfig
      ? normalizePlanFeaturesConfig({
        ...normalizePlanFeaturesConfig(existing.features_config),
        ...dto.featuresConfig,
      })
      : null;

    const query = `
      UPDATE plans
      SET name = COALESCE($1, name),
          description = COALESCE($2, description),
          billing_cycle = COALESCE($3, billing_cycle),
          price = COALESCE($4, price),
          currency = COALESCE($5, currency),
          benefits = COALESCE($6, benefits),
          features_config = COALESCE($7, features_config),
          is_active = COALESCE($8, is_active),
          discount_percent = COALESCE($9, discount_percent),
          promo_end_date = COALESCE($10, promo_end_date)
      WHERE id = $11 AND deleted_at IS NULL
      RETURNING *;
    `;
    const values = [
      dto.name ? dto.name.trim() : null,
      dto.description,
      dto.billingCycle,
      dto.price,
      dto.currency,
      dto.benefits ? JSON.stringify(dto.benefits) : null,
      mergedFeatures ? JSON.stringify(mergedFeatures) : null,
      dto.isActive,
      dto.discountPercent,
      dto.promoEndDate,
      id,
    ];

    const { rows } = await pool.query(query, values);
    const updated = rows[0];

    await recordAuditLog({
      adminId,
      adminEmail,
      action: 'UPDATE',
      entityType: 'plans',
      entityId: id,
      oldValues: existing,
      newValues: updated,
    });

    syncManager.bumpUsers();
    return {
      ...updated,
      features_config: normalizePlanFeaturesConfig(updated.features_config),
    };
  }

  static async toggleActive(id: number, isActive: boolean, adminId?: number, adminEmail?: string) {
    const existing = await this.getById(id);
    const { rows } = await pool.query(
      'UPDATE plans SET is_active = $1 WHERE id = $2 AND deleted_at IS NULL RETURNING id, name, is_active;',
      [isActive, id]
    );

    await recordAuditLog({
      adminId,
      adminEmail,
      action: 'STATUS_CHANGE',
      entityType: 'plans',
      entityId: id,
      oldValues: { isActive: existing.is_active },
      newValues: { isActive },
    });

    return rows[0];
  }

  static async delete(id: number, adminId?: number, adminEmail?: string) {
    const existing = await this.getById(id);

    // Verificar si hay suscripciones activas vinculadas
    const checkQuery = `SELECT COUNT(*)::int as count FROM user_subscriptions WHERE plan_id = $1 AND status = 'active';`;
    const { rows } = await pool.query(checkQuery, [id]);

    if (rows[0].count > 0) {
      throw {
        statusCode: 400,
        message: `El plan "${existing.name}" tiene ${rows[0].count} suscripción(es) activa(s). Desactívalo para evitar nuevas contrataciones sin romper el histórico.`,
      };
    }

    await pool.query('UPDATE plans SET deleted_at = NOW(), is_active = FALSE WHERE id = $1;', [id]);

    await recordAuditLog({
      adminId,
      adminEmail,
      action: 'DELETE',
      entityType: 'plans',
      entityId: id,
      oldValues: existing,
      newValues: { deleted_at: new Date() },
    });

    return { message: 'Plan eliminado exitosamente (soft-delete).' };
  }

  static async expireOverdueSubscriptions(userId?: number, force = false): Promise<number> {
    const now = Date.now();
    if (!force) {
      if (userId !== undefined) {
        const last = lastUserExpireCheckAt.get(userId) || 0;
        if (now - last < EXPIRE_USER_INTERVAL_MS) return 0;
        lastUserExpireCheckAt.set(userId, now);
      } else {
        if (now - lastGlobalExpireCheckAt < EXPIRE_GLOBAL_INTERVAL_MS) return 0;
        lastGlobalExpireCheckAt = now;
      }
    } else if (userId !== undefined) {
      lastUserExpireCheckAt.set(userId, now);
    } else {
      lastGlobalExpireCheckAt = now;
    }

    const params: any[] = [];
    let where = `status = 'active' AND end_date < NOW()`;
    if (userId !== undefined) {
      params.push(userId);
      where += ` AND user_id = $1`;
    }
    const res = await pool.query(
      `UPDATE user_subscriptions
       SET status = 'expired', updated_at = NOW()
       WHERE ${where}
       RETURNING user_id;`,
      params
    );
    if (res.rows.length > 0) {
      const affectedUserIds = Array.from(new Set(res.rows.map((r: any) => Number(r.user_id))));
      for (const uid of affectedUserIds) {
        invalidateEntitlementsCache(uid);
      }
      syncManager.bumpUsers();
    }
    return res.rows.length;
  }

  static async listSubscriptions(options: {
    status?: string;
    search?: string;
    dateField?: 'start_date' | 'end_date' | 'created_at';
    dateFrom?: string;
    dateTo?: string;
    page?: number;
    limit?: number;
  } = {}) {
    // Asegurar que cualquier suscripción cuya fecha de vencimiento ya pasó quede marcada como expirada
    await this.expireOverdueSubscriptions();

    const page = Math.max(1, options.page || 1);
    const limit = Math.min(200, Math.max(1, options.limit || 20));
    const offset = (page - 1) * limit;
    const conditions: string[] = ['u.deleted_at IS NULL'];
    const params: any[] = [];

    if (options.status && options.status !== 'all') {
      params.push(options.status);
      conditions.push(`s.status = $${params.length}`);
    }

    if (options.search && options.search.trim()) {
      params.push(`%${options.search.trim().toLowerCase()}%`);
      conditions.push(`(LOWER(u.full_name) LIKE $${params.length} OR LOWER(u.email) LIKE $${params.length})`);
    }

    const allowedDateFields: Record<string, string> = {
      start_date: 's.start_date',
      end_date: 's.end_date',
      created_at: 's.created_at',
    };
    const dateCol = allowedDateFields[options.dateField || 'end_date'] || 's.end_date';

    if (options.dateFrom && /^\d{4}-\d{2}-\d{2}$/.test(options.dateFrom.trim())) {
      params.push(options.dateFrom.trim());
      conditions.push(`(${dateCol} AT TIME ZONE 'America/Guayaquil')::date >= $${params.length}::date`);
    }
    if (options.dateTo && /^\d{4}-\d{2}-\d{2}$/.test(options.dateTo.trim())) {
      params.push(options.dateTo.trim());
      conditions.push(`(${dateCol} AT TIME ZONE 'America/Guayaquil')::date <= $${params.length}::date`);
    }

    const whereClause = conditions.length > 0 ? `WHERE ${conditions.join(' AND ')}` : '';

    const countQuery = `
      SELECT COUNT(*)::int as total
      FROM user_subscriptions s
      JOIN users u ON s.user_id = u.id
      ${whereClause};
    `;
    const { rows: countRows } = await pool.query(countQuery, params);
    const total = countRows[0].total;

    const query = `
      SELECT s.id, s.status, s.start_date, s.end_date, s.auto_renew, s.price_paid, s.currency, s.notes, s.created_at,
             (s.end_date < NOW()) AS is_date_expired,
             ((s.end_date AT TIME ZONE 'America/Guayaquil')::date - (NOW() AT TIME ZONE 'America/Guayaquil')::date) AS days_remaining,
             u.id as user_id, u.full_name as user_name, u.email as user_email,
             p.id as plan_id, p.name as plan_name, p.billing_cycle
      FROM user_subscriptions s
      JOIN users u ON s.user_id = u.id
      JOIN plans p ON s.plan_id = p.id
      ${whereClause}
      ORDER BY s.created_at DESC, s.id DESC
      LIMIT $${params.length + 1} OFFSET $${params.length + 2};
    `;

    const { rows } = await pool.query(query, [...params, limit, offset]);

    return {
      subscriptions: rows,
      pagination: {
        page,
        limit,
        total,
        totalPages: Math.max(1, Math.ceil(total / limit)),
      },
    };
  }

  static async updateSubscription(
    id: number,
    dto: {
      planId?: number;
      startDate?: string;
      endDate?: string;
      status?: 'active' | 'expired' | 'canceled';
      notes?: string | null;
    },
    adminId?: number,
    adminEmail?: string
  ) {
    const existingRes = await pool.query(
      `SELECT s.*, u.full_name as user_name, u.email as user_email
       FROM user_subscriptions s
       JOIN users u ON u.id = s.user_id
       WHERE s.id = $1;`,
      [id]
    );
    if (existingRes.rows.length === 0) {
      throw { statusCode: 404, message: 'Suscripción no encontrada.' };
    }
    const existing = existingRes.rows[0];

    const nextStatus = dto.status || existing.status;
    const nextPlanId = dto.planId ? Number(dto.planId) : existing.plan_id;
    const nextStartDate = dto.startDate ? new Date(dto.startDate) : new Date(existing.start_date);
    const nextEndDate = dto.endDate ? new Date(dto.endDate) : new Date(existing.end_date);

    if (Number.isNaN(nextStartDate.getTime()) || Number.isNaN(nextEndDate.getTime())) {
      throw { statusCode: 400, message: 'Las fechas de inicio o vencimiento no son válidas.' };
    }
    if (nextEndDate.getTime() <= nextStartDate.getTime()) {
      throw { statusCode: 400, message: 'La fecha de vencimiento debe ser posterior a la fecha de inicio.' };
    }
    if (nextStatus === 'active' && nextEndDate.getTime() < Date.now()) {
      throw {
        statusCode: 400,
        message: 'No puedes mantener la suscripción como Activa porque la fecha de vencimiento ya pasó. Ajusta la fecha de vencimiento o cambia el estado a Expirada.',
      };
    }

    const planRes = await pool.query(
      'SELECT id, name, price, currency FROM plans WHERE id = $1 AND deleted_at IS NULL;',
      [nextPlanId]
    );
    if (planRes.rows.length === 0) {
      throw { statusCode: 404, message: 'El plan seleccionado no existe.' };
    }
    const plan = planRes.rows[0];

    const updated = await withTransaction(async (client) => {
      if (nextStatus === 'active') {
        const dupRes = await client.query(
          `SELECT s.id, p.name as plan_name
           FROM user_subscriptions s
           JOIN plans p ON p.id = s.plan_id
           WHERE s.user_id = $1 AND s.status = 'active' AND s.id <> $2
           LIMIT 1;`,
          [existing.user_id, id]
        );
        if (dupRes.rows.length > 0) {
          throw {
            statusCode: 409,
            message: `Esta cuenta ya tiene otro plan activo ("${dupRes.rows[0].plan_name}", suscripción #${dupRes.rows[0].id}). Expíralo o cancélalo antes de activar este.`,
          };
        }
      }

      const res = await client.query(
        `UPDATE user_subscriptions
         SET plan_id = $1,
             start_date = $2,
             end_date = $3,
             status = $4,
             notes = CASE WHEN $5::boolean THEN $6 ELSE notes END,
             price_paid = CASE WHEN $1 <> plan_id THEN $7 ELSE price_paid END,
             currency = CASE WHEN $1 <> plan_id THEN $8 ELSE currency END,
             updated_at = NOW()
         WHERE id = $9
         RETURNING *;`,
        [
          nextPlanId,
          nextStartDate.toISOString(),
          nextEndDate.toISOString(),
          nextStatus,
          dto.notes !== undefined,
          dto.notes?.trim() || null,
          plan.price,
          plan.currency || 'USD',
          id,
        ]
      );
      return res.rows[0];
    });

    await recordAuditLog({
      adminId,
      adminEmail,
      action: 'UPDATE',
      entityType: 'user_subscriptions',
      entityId: id,
      oldValues: existing,
      newValues: updated,
    });

    invalidateEntitlementsCache(existing.user_id);
    syncManager.bumpUsers();
    return {
      subscription: updated,
      planName: plan.name,
    };
  }

  static async assignUserPlan(userId: number, planId: number, adminId?: number, adminEmail?: string) {
    const planRes = await pool.query(
      'SELECT id, name, billing_cycle, price, currency FROM plans WHERE id = $1 AND deleted_at IS NULL;',
      [planId]
    );
    if (planRes.rows.length === 0) {
      throw { statusCode: 404, message: 'Plan comercial no encontrado.' };
    }
    const plan = planRes.rows[0];

    const userRes = await pool.query('SELECT id, full_name FROM users WHERE id = $1 AND deleted_at IS NULL;', [userId]);
    if (userRes.rows.length === 0) {
      throw { statusCode: 404, message: 'Usuario no encontrado.' };
    }

    const daysDuration =
      plan.billing_cycle === 'annual' ? 365 : plan.billing_cycle === 'biannual' ? 180 : plan.billing_cycle === 'quarterly' ? 90 : 30;

    // Transacción atómica: expira cualquier suscripción activa previa antes de crear la nueva
    const createdSub = await withTransaction(async (client) => {
      await client.query(
        `UPDATE user_subscriptions SET status = 'expired', updated_at = NOW() WHERE user_id = $1 AND status = 'active';`,
        [userId]
      );
      const insertRes = await client.query(
        `INSERT INTO user_subscriptions (user_id, plan_id, status, start_date, end_date, auto_renew, price_paid, currency, notes)
         VALUES ($1, $2, 'active', NOW(), NOW() + ($3 || ' days')::interval, FALSE, $4, $5, 'Asignado desde Panel Web Admin')
         RETURNING *;`,
        [userId, planId, String(daysDuration), plan.price, plan.currency || 'USD']
      );
      return insertRes.rows[0];
    });

    await recordAuditLog({
      adminId,
      adminEmail,
      action: 'UPDATE',
      entityType: 'user_subscriptions',
      entityId: userId,
      newValues: { userId, planId, planName: plan.name },
    });

    invalidateEntitlementsCache(userId);
    syncManager.bumpUsers();
    return {
      subscription: createdSub,
      planName: plan.name,
    };
  }

  static async getUserSubscriptionEntitlements(userId: number) {
    const currentUsersVersion = syncManager.getVersions().usersVersion;
    const cached = entitlementsCache.get(userId);
    if (cached && cached.usersVersion === currentUsersVersion && cached.expiresAt > Date.now()) {
      return cached.data;
    }

    // 1. Auto-expirar suscripciones vencidas de este usuario antes de consultar permisos
    await this.expireOverdueSubscriptions(userId);

    // 2. Buscar la suscripción activa y vigente por fecha (inicio <= ahora <= fin)
    const subRes = await pool.query(
      `SELECT p.id as plan_id, p.name as plan_name, p.billing_cycle, p.features_config,
              s.start_date, s.end_date
       FROM user_subscriptions s
       JOIN plans p ON s.plan_id = p.id
       WHERE s.user_id = $1
         AND s.status = 'active'
         AND s.start_date <= NOW()
         AND s.end_date >= NOW()
         AND p.deleted_at IS NULL
       ORDER BY s.created_at DESC, s.id DESC
       LIMIT 1;`,
      [userId]
    );

    let planRow = subRes.rows[0];
    if (!planRow) {
      // Fallback al plan gratuito si el usuario no tiene suscripción activa
      const freeRes = await pool.query(
        `SELECT id as plan_id, name as plan_name, billing_cycle, features_config
         FROM plans
         WHERE deleted_at IS NULL AND billing_cycle = 'free'
         ORDER BY id ASC LIMIT 1;`
      );
      planRow = freeRes.rows[0];
    }

    const planName: string = planRow?.plan_name || 'Plan Gratuito Starter';
    const billingCycle: string = planRow?.billing_cycle || 'free';
    const features = normalizePlanFeaturesConfig(planRow?.features_config);
    const badgeTier = resolvePlanBadgeTier(planName, billingCycle);

    // 2. Contar entrenamientos registrados en la semana actual (Lunes a Domingo en zona horaria America/Guayaquil)
    const weeklyRes = await pool.query(
      `SELECT COUNT(*)::int as total
       FROM workout_sessions
       WHERE user_id = $1
         AND status IN ('completed', 'active')
         AND (COALESCE(ended_at, started_at, created_at) AT TIME ZONE 'America/Guayaquil')
             >= date_trunc('week', NOW() AT TIME ZONE 'America/Guayaquil');`,
      [userId]
    );
    const weeklyWorkoutsUsed = weeklyRes.rows[0]?.total || 0;

    const result = {
      planId: planRow?.plan_id || null,
      planName,
      billingCycle,
      badgeTier,
      features,
      usage: {
        weeklyWorkoutsUsed,
      },
    };
    const subEndMs = planRow?.end_date ? new Date(planRow.end_date).getTime() : NaN;
    const defaultTtl = Date.now() + ENTITLEMENTS_CACHE_TTL_MS;
    const cacheExpiresAt = Number.isFinite(subEndMs) ? Math.min(defaultTtl, subEndMs) : defaultTtl;
    entitlementsCache.set(userId, {
      data: result,
      expiresAt: Math.max(Date.now(), cacheExpiresAt),
      usersVersion: currentUsersVersion,
    });
    return result;
  }
}
