import fs from 'fs';
import path from 'path';
import { pool, withTransaction } from '../../database/pool';
import { PaginationMeta } from '../../utils/response';
import { recordAuditLog } from '../../utils/logger';
import { syncManager } from '../../utils/syncManager';
import { invalidateEntitlementsCache } from '../plans/plans.service';
import { TvService } from '../tv/tv.routes';

const PROGRESS_UPLOADS_DIR = path.resolve(__dirname, '../../../uploads/progress');

function removeProgressPhotoIfExists(url?: string | null): boolean {
  if (!url) return false;
  const clean = url.trim().split('?')[0];
  if (!clean.startsWith('/uploads/progress/')) return false;
  const fileName = path.basename(clean);
  if (!fileName || fileName.includes('..')) return false;
  const fullPath = path.join(PROGRESS_UPLOADS_DIR, fileName);
  try {
    if (fs.existsSync(fullPath)) {
      fs.unlinkSync(fullPath);
      return true;
    }
  } catch {
    // Ignorar errores de archivo individual
  }
  return false;
}

export interface UserFilterOptions {
  search?: string;
  isActive?: boolean;
  fitnessGoal?: string;
  authProvider?: string;
  userType?: string;
  onboardingCompleted?: boolean;
  page?: number;
  limit?: number;
}

const USER_SELECT_FIELDS = `
  u.id, u.full_name, u.email, u.phone, u.avatar_url, u.birth_date,
  u.gender, u.height_cm, u.weight_kg, u.target_weight_kg, u.fitness_goal,
  u.fitness_level, u.activity_level, u.training_days_per_week,
  u.preferred_session_minutes, u.training_location, u.injuries_notes,
  u.health_notes, u.user_type, u.auth_provider, u.google_sub,
  u.registered_platform, u.last_login_at, u.onboarding_completed,
  u.onboarding_completed_at, u.terms_accepted_at, u.is_active,
  u.email_verified, u.created_at, u.updated_at
`;

export class UsersService {
  static async list(options: UserFilterOptions) {
    const page = Math.max(1, options.page || 1);
    const limit = Math.min(100, Math.max(1, options.limit || 10));
    const offset = (page - 1) * limit;

    const conditions: string[] = ['deleted_at IS NULL'];
    const params: any[] = [];

    if (options.search) {
      params.push(`%${options.search.trim().toLowerCase()}%`);
      conditions.push(`(LOWER(full_name) LIKE $${params.length} OR LOWER(email) LIKE $${params.length} OR phone LIKE $${params.length})`);
    }

    if (options.isActive !== undefined) {
      params.push(options.isActive);
      conditions.push(`is_active = $${params.length}`);
    }

    if (options.fitnessGoal) {
      params.push(options.fitnessGoal);
      conditions.push(`fitness_goal = $${params.length}`);
    }

    if (options.authProvider) {
      params.push(options.authProvider);
      conditions.push(`auth_provider = $${params.length}`);
    }

    if (options.userType) {
      params.push(options.userType);
      conditions.push(`user_type = $${params.length}`);
    }

    if (options.onboardingCompleted !== undefined) {
      params.push(options.onboardingCompleted);
      conditions.push(`onboarding_completed = $${params.length}`);
    }

    const whereClause = conditions.length > 0 ? `WHERE ${conditions.join(' AND ')}` : '';

    const countQuery = `SELECT COUNT(*)::int as total FROM users ${whereClause};`;
    const { rows: countRows } = await pool.query(countQuery, params);
    const total = countRows[0].total;

    const query = `
      SELECT ${USER_SELECT_FIELDS},
             (SELECT p.name FROM user_subscriptions s
              JOIN plans p ON s.plan_id = p.id
              WHERE s.user_id = u.id AND s.status = 'active' AND s.end_date >= NOW()
              ORDER BY s.end_date DESC LIMIT 1) as active_plan_name
      FROM users u
      ${whereClause}
      ORDER BY u.created_at DESC
      LIMIT $${params.length + 1} OFFSET $${params.length + 2};
    `;

    const { rows } = await pool.query(query, [...params, limit, offset]);

    const pagination: PaginationMeta = {
      page,
      limit,
      total,
      totalPages: Math.ceil(total / limit),
    };

    return { users: rows, pagination };
  }

  static async getById(id: number) {
    const userQuery = `
      SELECT ${USER_SELECT_FIELDS},
             (SELECT p.name FROM user_subscriptions s
              JOIN plans p ON s.plan_id = p.id
              WHERE s.user_id = u.id AND s.status = 'active' AND s.end_date >= NOW()
              ORDER BY s.end_date DESC LIMIT 1) as active_plan_name
      FROM users u
      WHERE u.id = $1 AND u.deleted_at IS NULL;
    `;
    const { rows: userRows } = await pool.query(userQuery, [id]);
    if (userRows.length === 0) {
      throw { statusCode: 404, message: 'Usuario no encontrado.' };
    }

    const subsQuery = `
      SELECT s.id, s.status, s.start_date, s.end_date, s.price_paid, s.currency,
             p.name as plan_name, p.billing_cycle
      FROM user_subscriptions s
      JOIN plans p ON s.plan_id = p.id
      WHERE s.user_id = $1
      ORDER BY s.created_at DESC;
    `;
    const { rows: subsRows } = await pool.query(subsQuery, [id]);

    return {
      ...userRows[0],
      subscriptions: subsRows,
    };
  }

  static async create(data: any, adminId?: number, adminEmail?: string) {
    // Regla del proyecto: desde el panel web SOLO se crean usuarios desarrolladores.
    // Los atletas se registran exclusivamente mediante su cuenta Google desde la app móvil.
    if (data.userType && data.userType !== 'desarrollador') {
      throw {
        statusCode: 400,
        message:
          'Desde el panel web solo se pueden crear usuarios de tipo Desarrollador. Los atletas se registran exclusivamente con Google desde la app móvil.',
      };
    }

    const query = `
      INSERT INTO users (
        full_name, email, phone, birth_date, gender, height_cm, weight_kg, target_weight_kg,
        fitness_goal, fitness_level, activity_level, training_days_per_week,
        preferred_session_minutes, training_location, injuries_notes, health_notes,
        user_type, auth_provider, registered_platform, onboarding_completed,
        onboarding_completed_at, is_active, email_verified
      ) VALUES (
        $1, $2, $3, $4, $5, $6, $7, $8,
        $9, $10, $11, $12,
        $13, $14, $15, $16,
        'desarrollador', 'manual', 'web_admin', TRUE,
        NOW(), $17, $18
      )
      RETURNING *;
    `;
    const values = [
      data.fullName,
      data.email.toLowerCase().trim(),
      data.phone || null,
      data.birthDate || null,
      data.gender || 'unspecified',
      data.heightCm ?? null,
      data.weightKg ?? null,
      data.targetWeightKg ?? null,
      data.fitnessGoal || null,
      data.fitnessLevel || null,
      data.activityLevel || null,
      data.trainingDaysPerWeek ?? null,
      data.preferredSessionMinutes ?? null,
      data.trainingLocation || null,
      data.injuriesNotes || null,
      data.healthNotes || null,
      data.isActive !== undefined ? data.isActive : true,
      data.emailVerified !== undefined ? data.emailVerified : true,
    ];

    const { rows } = await pool.query(query, values);
    const createdUser = rows[0];

    await recordAuditLog({
      adminId,
      adminEmail,
      action: 'CREATE',
      entityType: 'users',
      entityId: createdUser.id,
      newValues: createdUser,
    });

    syncManager.bumpUsers();
    return createdUser;
  }

  static async update(id: number, data: any, adminId?: number, adminEmail?: string) {
    const existing = await this.getById(id);

    const query = `
      UPDATE users
      SET full_name = COALESCE($1, full_name),
          email = COALESCE($2, email),
          phone = COALESCE($3, phone),
          birth_date = COALESCE($4, birth_date),
          gender = COALESCE($5, gender),
          height_cm = COALESCE($6, height_cm),
          weight_kg = COALESCE($7, weight_kg),
          target_weight_kg = COALESCE($8, target_weight_kg),
          fitness_goal = COALESCE($9, fitness_goal),
          fitness_level = COALESCE($10, fitness_level),
          activity_level = COALESCE($11, activity_level),
          training_days_per_week = COALESCE($12, training_days_per_week),
          preferred_session_minutes = COALESCE($13, preferred_session_minutes),
          training_location = COALESCE($14, training_location),
          injuries_notes = CASE WHEN $15::boolean THEN $16 ELSE injuries_notes END,
          health_notes = CASE WHEN $17::boolean THEN $18 ELSE health_notes END,
          user_type = COALESCE($19, user_type),
          is_active = COALESCE($20, is_active),
          email_verified = COALESCE($21, email_verified),
          updated_at = NOW()
      WHERE id = $22 AND deleted_at IS NULL
      RETURNING *;
    `;
    const values = [
      data.fullName ?? null,
      data.email ? data.email.toLowerCase().trim() : null,
      data.phone ?? null,
      data.birthDate || null,
      data.gender ?? null,
      data.heightCm ?? null,
      data.weightKg ?? null,
      data.targetWeightKg ?? null,
      data.fitnessGoal ?? null,
      data.fitnessLevel ?? null,
      data.activityLevel ?? null,
      data.trainingDaysPerWeek ?? null,
      data.preferredSessionMinutes ?? null,
      data.trainingLocation ?? null,
      data.injuriesNotes !== undefined,
      data.injuriesNotes?.trim() || null,
      data.healthNotes !== undefined,
      data.healthNotes?.trim() || null,
      data.userType ?? null,
      data.isActive ?? null,
      data.emailVerified ?? null,
      id,
    ];

    const { rows } = await pool.query(query, values);
    const updatedUser = rows[0];

    await recordAuditLog({
      adminId,
      adminEmail,
      action: 'UPDATE',
      entityType: 'users',
      entityId: id,
      oldValues: existing,
      newValues: updatedUser,
    });

    syncManager.bumpUsers();
    return updatedUser;
  }

  static async toggleActive(id: number, isActive: boolean, adminId?: number, adminEmail?: string) {
    const existing = await this.getById(id);
    const { rows } = await pool.query(
      'UPDATE users SET is_active = $1, updated_at = NOW() WHERE id = $2 AND deleted_at IS NULL RETURNING id, full_name, email, is_active;',
      [isActive, id]
    );

    await recordAuditLog({
      adminId,
      adminEmail,
      action: 'STATUS_CHANGE',
      entityType: 'users',
      entityId: id,
      oldValues: { isActive: existing.is_active },
      newValues: { isActive },
    });

    syncManager.bumpUsers();
    return rows[0];
  }

  static async softDeleteOrAnonymize(id: number, anonymize: boolean = false, adminId?: number, adminEmail?: string) {
    const existing = await this.getById(id);

    const deletedSubsCount = await withTransaction(async (client) => {
      const subsDel = await client.query(`DELETE FROM user_subscriptions WHERE user_id = $1;`, [id]);

      if (anonymize) {
        const anonEmail = `anon_${id}_${Date.now()}@kynectia.deleted`;
        await client.query(
          `UPDATE users
           SET full_name = 'Usuario Anonimizado',
               email = $1,
               phone = NULL,
               avatar_url = NULL,
               google_sub = NULL,
               injuries_notes = NULL,
               health_notes = NULL,
               deleted_at = NOW(),
               is_active = FALSE
           WHERE id = $2;`,
          [anonEmail, id]
        );
      } else {
        await client.query(
          `UPDATE users
           SET deleted_at = NOW(),
               is_active = FALSE
           WHERE id = $1;`,
          [id]
        );
      }

      return subsDel.rowCount || 0;
    });

    await recordAuditLog({
      adminId,
      adminEmail,
      action: 'DELETE',
      entityType: 'users',
      entityId: id,
      oldValues: existing,
      newValues: { deleted_at: new Date(), anonymized: anonymize, deletedSubscriptions: deletedSubsCount },
    });

    invalidateEntitlementsCache(id);
    syncManager.bumpUsers();
    return {
      message: anonymize
        ? `Usuario anonimizado y dado de baja (${deletedSubsCount} suscripción(es) eliminada(s)).`
        : `Usuario eliminado (${deletedSubsCount} suscripción(es) eliminada(s)).`,
    };
  }

  static async getResetPreview(id: number) {
    const user = await this.getById(id);
    const { rows } = await pool.query(
      `SELECT
         (SELECT COUNT(*)::int FROM workout_sessions WHERE user_id = $1) AS workout_sessions,
         (SELECT COUNT(*)::int FROM workout_session_sets WHERE user_id = $1) AS workout_sets,
         (SELECT COUNT(*)::int FROM user_my_routines WHERE user_id = $1) AS my_routines,
         (SELECT COUNT(*)::int FROM workout_routines WHERE owner_user_id = $1) AS owned_routines,
         (SELECT COUNT(*)::int FROM body_measurements WHERE user_id = $1) AS body_measurements,
         (SELECT COUNT(*)::int FROM body_measurements
          WHERE user_id = $1 AND (
            NULLIF(TRIM(COALESCE(photo_front_url, '')), '') IS NOT NULL OR
            NULLIF(TRIM(COALESCE(photo_side_url, '')), '') IS NOT NULL OR
            NULLIF(TRIM(COALESCE(photo_back_url, '')), '') IS NOT NULL
          )) AS progress_photo_entries,
         (SELECT COUNT(*)::int FROM spotify_tokens WHERE user_id = $1) AS spotify_tokens,
         (SELECT COUNT(*)::int FROM user_subscriptions WHERE user_id = $1) AS subscriptions;`,
      [id]
    );
    return {
      user: {
        id: user.id,
        full_name: user.full_name,
        email: user.email,
        user_type: user.user_type,
      },
      counts: rows[0],
    };
  }

  static async resetUserData(
    id: number,
    options: { resetSubscriptions?: boolean } = {},
    adminId?: number,
    adminEmail?: string
  ) {
    const existing = await this.getById(id);
    const resetSubscriptions = Boolean(options.resetSubscriptions);

    const txResult = await withTransaction(async (client) => {
      const photosRes = await client.query(
        `SELECT photo_front_url, photo_side_url, photo_back_url
         FROM body_measurements
         WHERE user_id = $1;`,
        [id]
      );
      const photoUrls: string[] = [];
      for (const row of photosRes.rows) {
        if (row.photo_front_url) photoUrls.push(row.photo_front_url);
        if (row.photo_side_url) photoUrls.push(row.photo_side_url);
        if (row.photo_back_url) photoUrls.push(row.photo_back_url);
      }

      const setsDel = await client.query(`DELETE FROM workout_session_sets WHERE user_id = $1;`, [id]);
      const sessionsDel = await client.query(`DELETE FROM workout_sessions WHERE user_id = $1;`, [id]);
      const myRoutinesDel = await client.query(`DELETE FROM user_my_routines WHERE user_id = $1;`, [id]);
      const ownedRoutinesDel = await client.query(`DELETE FROM workout_routines WHERE owner_user_id = $1;`, [id]);
      const measurementsDel = await client.query(`DELETE FROM body_measurements WHERE user_id = $1;`, [id]);
      const spotifyDel = await client.query(`DELETE FROM spotify_tokens WHERE user_id = $1;`, [id]);
      const subsDel = resetSubscriptions
        ? await client.query(`DELETE FROM user_subscriptions WHERE user_id = $1;`, [id])
        : { rowCount: 0 };

      await client.query(
        `UPDATE users
         SET phone = NULL,
             birth_date = NULL,
             gender = 'unspecified',
             height_cm = NULL,
             weight_kg = NULL,
             target_weight_kg = NULL,
             fitness_goal = NULL,
             fitness_level = NULL,
             activity_level = NULL,
             training_days_per_week = NULL,
             preferred_session_minutes = NULL,
             training_location = NULL,
             injuries_notes = NULL,
             health_notes = NULL,
             ui_theme = 'default',
             theme_mode = 'dark',
             cyclic_routines_enabled = FALSE,
             last_completed_routine_id = NULL,
             last_completed_routine_name = NULL,
             paired_scale_mac = NULL,
             paired_scale_name = NULL,
             onboarding_completed = FALSE,
             onboarding_completed_at = NULL,
             terms_accepted_at = NULL,
             mobile_session_active = FALSE,
             updated_at = NOW()
         WHERE id = $1 AND deleted_at IS NULL;`,
        [id]
      );

      return {
        photoUrls,
        summary: {
          deletedWorkoutSets: setsDel.rowCount || 0,
          deletedWorkoutSessions: sessionsDel.rowCount || 0,
          deletedMyRoutines: myRoutinesDel.rowCount || 0,
          deletedOwnedRoutines: ownedRoutinesDel.rowCount || 0,
          deletedBodyMeasurements: measurementsDel.rowCount || 0,
          deletedSpotifyTokens: spotifyDel.rowCount || 0,
          deletedSubscriptions: subsDel.rowCount || 0,
          deletedPhotoFiles: 0,
          resetSubscriptions,
        },
      };
    });

    let deletedPhotoFiles = 0;
    for (const url of txResult.photoUrls) {
      if (removeProgressPhotoIfExists(url)) deletedPhotoFiles += 1;
    }
    txResult.summary.deletedPhotoFiles = deletedPhotoFiles;

    invalidateEntitlementsCache(id);
    syncManager.bumpUsers();
    try {
      TvService.broadcastActiveSessionChange(id, null, true);
    } catch (_e) {}

    await recordAuditLog({
      adminId,
      adminEmail,
      action: 'DELETE',
      entityType: 'users',
      entityId: id,
      oldValues: {
        full_name: existing.full_name,
        email: existing.email,
        onboarding_completed: existing.onboarding_completed,
      },
      newValues: {
        resetUserData: true,
        ...txResult.summary,
      },
    });

    return {
      message: `Datos de "${existing.full_name}" restablecidos como cuenta nueva.`,
      ...txResult.summary,
    };
  }
}
