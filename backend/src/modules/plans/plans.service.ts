import { pool } from '../../database/pool';
import { recordAuditLog } from '../../utils/logger';
import { syncManager } from '../../utils/syncManager';

export interface PlanFeaturesConfig {
  allowVideoPlayback: boolean;
  allowInstructions: boolean;
  allowSafetyRecommendations: boolean;
  allowWorkoutHistory: boolean;
  allowTvMonitor: boolean;
  allowCustomRoutines: boolean;
  maxCustomRoutines: number | null;
  maxWeeklyWorkouts: number | null;
}

export const DEFAULT_PLAN_FEATURES: PlanFeaturesConfig = {
  allowVideoPlayback: true,
  allowInstructions: true,
  allowSafetyRecommendations: true,
  allowWorkoutHistory: true,
  allowTvMonitor: true,
  allowCustomRoutines: true,
  maxCustomRoutines: null,
  maxWeeklyWorkouts: null,
};

export function normalizePlanFeaturesConfig(raw: any): PlanFeaturesConfig {
  const obj = raw && typeof raw === 'object' ? raw : {};
  const toNullablePositiveInt = (val: any): number | null => {
    if (val === null || val === undefined || val === '') return null;
    const n = Number(val);
    if (!Number.isFinite(n) || n <= 0) return null;
    return Math.floor(n);
  };
  return {
    allowVideoPlayback: obj.allowVideoPlayback !== undefined ? Boolean(obj.allowVideoPlayback) : true,
    allowInstructions: obj.allowInstructions !== undefined ? Boolean(obj.allowInstructions) : true,
    allowSafetyRecommendations: obj.allowSafetyRecommendations !== undefined ? Boolean(obj.allowSafetyRecommendations) : true,
    allowWorkoutHistory: obj.allowWorkoutHistory !== undefined ? Boolean(obj.allowWorkoutHistory) : true,
    allowTvMonitor: obj.allowTvMonitor !== undefined ? Boolean(obj.allowTvMonitor) : true,
    allowCustomRoutines: obj.allowCustomRoutines !== undefined ? Boolean(obj.allowCustomRoutines) : true,
    maxCustomRoutines: toNullablePositiveInt(obj.maxCustomRoutines),
    maxWeeklyWorkouts: toNullablePositiveInt(obj.maxWeeklyWorkouts),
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

const ENTITLEMENTS_CACHE_TTL_MS = 15_000;
const entitlementsCache = new Map<number, { data: any; expiresAt: number; usersVersion: number }>();

export function invalidateEntitlementsCache(userId?: number): void {
  if (userId !== undefined) {
    entitlementsCache.delete(userId);
  } else {
    entitlementsCache.clear();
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

  static async listSubscriptions(status?: string, page: number = 1, limit: number = 10) {
    const offset = (page - 1) * limit;
    const conditions: string[] = [];
    const params: any[] = [];

    if (status) {
      params.push(status);
      conditions.push(`s.status = $${params.length}`);
    }

    const whereClause = conditions.length > 0 ? `WHERE ${conditions.join(' AND ')}` : '';

    const countQuery = `SELECT COUNT(*)::int as total FROM user_subscriptions s ${whereClause};`;
    const { rows: countRows } = await pool.query(countQuery, params);
    const total = countRows[0].total;

    const query = `
      SELECT s.id, s.status, s.start_date, s.end_date, s.auto_renew, s.price_paid, s.currency, s.notes, s.created_at,
             u.id as user_id, u.full_name as user_name, u.email as user_email,
             p.id as plan_id, p.name as plan_name, p.billing_cycle
      FROM user_subscriptions s
      JOIN users u ON s.user_id = u.id
      JOIN plans p ON s.plan_id = p.id
      ${whereClause}
      ORDER BY s.created_at DESC
      LIMIT $${params.length + 1} OFFSET $${params.length + 2};
    `;

    const { rows } = await pool.query(query, [...params, limit, offset]);

    return {
      subscriptions: rows,
      pagination: {
        page,
        limit,
        total,
        totalPages: Math.ceil(total / limit),
      },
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

    // Marcar suscripciones activas anteriores como reemplazadas para que el usuario tenga una única suscripción activa clara
    await pool.query(
      `UPDATE user_subscriptions SET status = 'expired', updated_at = NOW() WHERE user_id = $1 AND status = 'active';`,
      [userId]
    );

    const daysDuration =
      plan.billing_cycle === 'annual' ? 365 : plan.billing_cycle === 'biannual' ? 180 : plan.billing_cycle === 'quarterly' ? 90 : 30;

    const insertRes = await pool.query(
      `INSERT INTO user_subscriptions (user_id, plan_id, status, start_date, end_date, auto_renew, price_paid, currency, notes)
       VALUES ($1, $2, 'active', NOW(), NOW() + ($3 || ' days')::interval, FALSE, $4, $5, 'Asignado desde Panel Web Admin')
       RETURNING *;`,
      [userId, planId, String(daysDuration), plan.price, plan.currency || 'USD']
    );

    await recordAuditLog({
      adminId,
      adminEmail,
      action: 'UPDATE',
      entityType: 'user_subscriptions',
      entityId: userId,
      newValues: { userId, planId, planName: plan.name },
    });

    syncManager.bumpUsers();
    return {
      subscription: insertRes.rows[0],
      planName: plan.name,
    };
  }

  static async getUserSubscriptionEntitlements(userId: number) {
    const currentUsersVersion = syncManager.getVersions().usersVersion;
    const cached = entitlementsCache.get(userId);
    if (cached && cached.usersVersion === currentUsersVersion && cached.expiresAt > Date.now()) {
      return cached.data;
    }

    // 1. Buscar la suscripción activa más reciente del usuario
    const subRes = await pool.query(
      `SELECT p.id as plan_id, p.name as plan_name, p.billing_cycle, p.features_config
       FROM user_subscriptions s
       JOIN plans p ON s.plan_id = p.id
       WHERE s.user_id = $1 AND s.status = 'active' AND p.deleted_at IS NULL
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
    entitlementsCache.set(userId, {
      data: result,
      expiresAt: Date.now() + ENTITLEMENTS_CACHE_TTL_MS,
      usersVersion: currentUsersVersion,
    });
    return result;
  }
}
