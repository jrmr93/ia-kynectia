import bcrypt from 'bcrypt';
import jwt from 'jsonwebtoken';
import { pool } from '../../database/pool';
import { env } from '../../config/env';
import { recordAuditLog } from '../../utils/logger';
import { syncManager } from '../../utils/syncManager';
import { PlansService } from '../plans/plans.service';
import { GoogleAuthService } from './googleAuth.service';
import { TvService } from '../tv/tv.routes';

export interface OnboardingPayload {
  fullName?: string;
  phone?: string | null;
  birthDate?: string | null;
  gender?: 'male' | 'female' | 'other' | 'unspecified';
  heightCm?: number | null;
  weightKg?: number | null;
  targetWeightKg?: number | null;
  fitnessGoal?: string | null;
  fitnessLevel?: 'beginner' | 'intermediate' | 'advanced';
  activityLevel?: 'sedentary' | 'light' | 'moderate' | 'high';
  trainingDaysPerWeek?: number | null;
  preferredSessionMinutes?: number | null;
  trainingLocation?: 'gym' | 'home' | 'outdoor' | 'mixed';
  injuriesNotes?: string | null;
  healthNotes?: string | null;
}

function mapAthleteResponse(user: any, subscription: any) {
  return {
    id: user.id,
    fullName: user.full_name,
    email: user.email,
    phone: user.phone || null,
    avatarUrl: user.avatar_url || null,
    birthDate: user.birth_date || null,
    gender: user.gender || 'unspecified',
    fitnessGoal: user.fitness_goal || null,
    fitnessLevel: user.fitness_level || null,
    activityLevel: user.activity_level || null,
    heightCm: user.height_cm != null ? parseFloat(user.height_cm) : null,
    weightKg: user.weight_kg != null ? parseFloat(user.weight_kg) : null,
    targetWeightKg: user.target_weight_kg != null ? parseFloat(user.target_weight_kg) : null,
    trainingDaysPerWeek: user.training_days_per_week != null ? Number(user.training_days_per_week) : null,
    preferredSessionMinutes: user.preferred_session_minutes != null ? Number(user.preferred_session_minutes) : null,
    trainingLocation: user.training_location || null,
    injuriesNotes: user.injuries_notes || null,
    healthNotes: user.health_notes || null,
    authProvider: user.auth_provider || 'manual',
    onboardingCompleted: Boolean(user.onboarding_completed),
    userType: user.user_type || 'atleta',
    isDeveloper: (user.user_type || 'atleta') === 'desarrollador',
    planName: subscription.planName,
    billingCycle: subscription.billingCycle,
    badgeTier: subscription.badgeTier,
    subscription,
  };
}

export class AuthService {
  static async login(email: string, password: string, ipAddress?: string, userAgent?: string) {
    const query = `
      SELECT a.id, a.full_name, a.email, a.password_hash, a.role_id, a.is_active,
             r.name as role_name,
             COALESCE(array_agg(p.code) FILTER (WHERE p.code IS NOT NULL), '{}') as permissions
      FROM admin_users a
      JOIN roles r ON a.role_id = r.id
      LEFT JOIN role_permissions rp ON r.id = rp.role_id
      LEFT JOIN permissions p ON rp.permission_id = p.id
      WHERE LOWER(a.email) = LOWER($1) AND a.deleted_at IS NULL
      GROUP BY a.id, r.name;
    `;

    const { rows } = await pool.query(query, [email]);
    if (rows.length === 0) {
      // Login exclusivo por correo para usuarios desarrolladores creados desde el panel web
      const { rows: userRows } = await pool.query(
        `SELECT u.*
         FROM users u
         WHERE LOWER(u.email) = LOWER($1) AND u.deleted_at IS NULL;`,
        [email]
      );
      if (userRows.length > 0) {
        const user = userRows[0];
        if (!user.is_active) {
          throw { statusCode: 403, message: 'Tu cuenta de usuario está inactiva. Contacta a soporte.' };
        }
        if ((user.user_type || 'atleta') !== 'desarrollador') {
          throw {
            statusCode: 403,
            message: 'Los atletas deben registrarse e iniciar sesión exclusivamente con su cuenta de Google.',
          };
        }
        if (user.password_hash) {
          const isMatch = await bcrypt.compare(password, user.password_hash);
          if (!isMatch) {
            throw { statusCode: 401, message: 'Credenciales inválidas. Verifica tu usuario/correo y contraseña.' };
          }
        }

        await pool.query('UPDATE users SET last_login_at = NOW(), mobile_session_active = TRUE WHERE id = $1;', [user.id]);

        const token = jwt.sign(
          { userId: user.id, email: user.email, role: 'athlete' },
          env.JWT_SECRET,
          { expiresIn: env.JWT_EXPIRES_IN as any }
        );
        const subscription = await PlansService.getUserSubscriptionEntitlements(user.id);
        return {
          token,
          user: mapAthleteResponse(user, subscription),
          isNewUser: false,
        };
      }

      throw { statusCode: 401, message: 'Credenciales inválidas. Verifica tu correo y contraseña.' };
    }

    const admin = rows[0];
    if (!admin.is_active) {
      throw { statusCode: 403, message: 'Tu cuenta administrativa está inactiva. Contacta a un superadministrador.' };
    }

    const isMatch = await bcrypt.compare(password, admin.password_hash);
    if (!isMatch) {
      throw { statusCode: 401, message: 'Credenciales inválidas. Verifica tu correo y contraseña.' };
    }

    await pool.query('UPDATE admin_users SET last_login_at = NOW() WHERE id = $1', [admin.id]);

    const token = jwt.sign(
      { adminId: admin.id, role: admin.role_name },
      env.JWT_SECRET,
      { expiresIn: env.JWT_EXPIRES_IN as any }
    );

    await recordAuditLog({
      adminId: admin.id,
      adminEmail: admin.email,
      action: 'LOGIN',
      entityType: 'admin_users',
      entityId: admin.id,
      ipAddress,
      userAgent,
    });

    return {
      token,
      admin: {
        id: admin.id,
        fullName: admin.full_name,
        email: admin.email,
        roleId: admin.role_id,
        roleName: admin.role_name,
        permissions: admin.permissions || [],
      },
    };
  }

  static async loginWithGoogle(idToken: string) {
    const identity = await GoogleAuthService.verifyIdToken(idToken);

    const { rows: existingRows } = await pool.query(
      `SELECT *
       FROM users
       WHERE google_sub = $1 OR LOWER(email) = LOWER($2)
       ORDER BY CASE WHEN google_sub = $1 THEN 0 ELSE 1 END
       LIMIT 1;`,
      [identity.sub, identity.email]
    );

    let user: any;
    let isNewUser = false;

    if (existingRows.length > 0) {
      const existing = existingRows[0];
      if (existing.deleted_at) {
        throw { statusCode: 403, message: 'Esta cuenta fue dada de baja. Contacta al administrador.' };
      }
      if (!existing.is_active) {
        throw { statusCode: 403, message: 'Tu cuenta de usuario está inactiva. Contacta a soporte.' };
      }

      const nextProvider =
        existing.user_type === 'desarrollador' && existing.auth_provider === 'manual'
          ? 'both'
          : 'google';

      const { rows: updatedRows } = await pool.query(
        `UPDATE users
         SET google_sub = $1,
             auth_provider = $2,
             avatar_url = COALESCE($3, avatar_url),
             email_verified = TRUE,
             mobile_session_active = TRUE,
             last_login_at = NOW(),
             updated_at = NOW()
         WHERE id = $4
         RETURNING *;`,
        [identity.sub, nextProvider, identity.avatarUrl, existing.id]
      );
      user = updatedRows[0];
    } else {
      isNewUser = true;
      const { rows: createdRows } = await pool.query(
        `INSERT INTO users (
           full_name, email, avatar_url, gender, user_type, is_active, email_verified,
           auth_provider, google_sub, registered_platform, onboarding_completed,
           terms_accepted_at, last_login_at
         ) VALUES ($1, $2, $3, 'unspecified', 'atleta', TRUE, TRUE, 'google', $4, 'android_mobile', FALSE, NOW(), NOW())
         RETURNING *;`,
        [identity.fullName, identity.email, identity.avatarUrl, identity.sub]
      );
      user = createdRows[0];

      // Asignar plan gratuito por defecto si existe en catálogo
      try {
        const { rows: freePlans } = await pool.query(
          `SELECT id, price, currency, billing_cycle
           FROM plans
           WHERE is_active = TRUE AND (price = 0 OR LOWER(name) LIKE '%free%' OR LOWER(name) LIKE '%grat%')
           ORDER BY price ASC, id ASC
           LIMIT 1;`
        );
        if (freePlans.length > 0) {
          const p = freePlans[0];
          await pool.query(
            `INSERT INTO user_subscriptions (user_id, plan_id, status, start_date, end_date, price_paid, currency)
             VALUES ($1, $2, 'active', NOW(), NOW() + INTERVAL '10 years', 0, COALESCE($3, 'USD'));`,
            [user.id, p.id, p.currency]
          );
        }
      } catch {
        // No bloquear el registro si aún no existe un plan gratuito configurado
      }

      await recordAuditLog({
        action: 'CREATE',
        entityType: 'users',
        entityId: user.id,
        newValues: {
          email: user.email,
          full_name: user.full_name,
          auth_provider: 'google',
          registered_platform: 'android_mobile',
        },
      });
      syncManager.bumpUsers();
    }

    const token = jwt.sign(
      { userId: user.id, email: user.email, role: 'athlete' },
      env.JWT_SECRET,
      { expiresIn: env.JWT_EXPIRES_IN as any }
    );
    const subscription = await PlansService.getUserSubscriptionEntitlements(user.id);

    return {
      token,
      user: mapAthleteResponse(user, subscription),
      isNewUser,
    };
  }

  static async getUserMe(userId: number) {
    const { rows } = await pool.query('SELECT * FROM users WHERE id = $1 AND deleted_at IS NULL;', [userId]);
    if (rows.length === 0) {
      throw { statusCode: 404, message: 'Usuario no encontrado.' };
    }
    const subscription = await PlansService.getUserSubscriptionEntitlements(userId);
    return mapAthleteResponse(rows[0], subscription);
  }

  static async completeOnboarding(userId: number, data: OnboardingPayload) {
    const { rows: existingRows } = await pool.query(
      'SELECT * FROM users WHERE id = $1 AND deleted_at IS NULL;',
      [userId]
    );
    if (existingRows.length === 0) {
      throw { statusCode: 404, message: 'Usuario no encontrado.' };
    }
    const existing = existingRows[0];

    const { rows } = await pool.query(
      `UPDATE users
       SET full_name = COALESCE($1, full_name),
           phone = COALESCE($2, phone),
           birth_date = COALESCE($3, birth_date),
           gender = COALESCE($4, gender),
           height_cm = COALESCE($5, height_cm),
           weight_kg = COALESCE($6, weight_kg),
           target_weight_kg = COALESCE($7, target_weight_kg),
           fitness_goal = COALESCE($8, fitness_goal),
           fitness_level = COALESCE($9, fitness_level),
           activity_level = COALESCE($10, activity_level),
           training_days_per_week = COALESCE($11, training_days_per_week),
           preferred_session_minutes = COALESCE($12, preferred_session_minutes),
           training_location = COALESCE($13, training_location),
           injuries_notes = $14,
           health_notes = $15,
           onboarding_completed = TRUE,
           onboarding_completed_at = COALESCE(onboarding_completed_at, NOW()),
           updated_at = NOW()
       WHERE id = $16 AND deleted_at IS NULL
       RETURNING *;`,
      [
        data.fullName?.trim() || null,
        data.phone !== undefined ? (data.phone?.trim() || null) : null,
        data.birthDate || null,
        data.gender || null,
        data.heightCm ?? null,
        data.weightKg ?? null,
        data.targetWeightKg ?? null,
        data.fitnessGoal || null,
        data.fitnessLevel || null,
        data.activityLevel || null,
        data.trainingDaysPerWeek ?? null,
        data.preferredSessionMinutes ?? null,
        data.trainingLocation || null,
        data.injuriesNotes !== undefined ? (data.injuriesNotes?.trim() || null) : existing.injuries_notes,
        data.healthNotes !== undefined ? (data.healthNotes?.trim() || null) : existing.health_notes,
        userId,
      ]
    );

    syncManager.bumpUsers();
    const subscription = await PlansService.getUserSubscriptionEntitlements(userId);
    return mapAthleteResponse(rows[0], subscription);
  }

  static async changePassword(adminId: number, oldPassword: string, newPassword: string) {
    const { rows } = await pool.query('SELECT password_hash FROM admin_users WHERE id = $1', [adminId]);
    if (rows.length === 0) {
      throw { statusCode: 404, message: 'Administrador no encontrado.' };
    }

    const isMatch = await bcrypt.compare(oldPassword, rows[0].password_hash);
    if (!isMatch) {
      throw { statusCode: 400, message: 'La contraseña actual no es correcta.' };
    }

    const newHash = await bcrypt.hash(newPassword, env.BCRYPT_SALT_ROUNDS);
    await pool.query('UPDATE admin_users SET password_hash = $1 WHERE id = $2', [newHash, adminId]);

    await recordAuditLog({
      adminId,
      action: 'UPDATE',
      entityType: 'admin_users',
      entityId: adminId,
      newValues: { passwordChanged: true },
    });

    return { message: 'Contraseña actualizada exitosamente.' };
  }

  static async mobileLogout(userId: number) {
    await pool.query(
      'UPDATE users SET mobile_session_active = FALSE, updated_at = NOW() WHERE id = $1;',
      [userId]
    );
    const disconnectedTvs = TvService.disconnectAllForUser(userId);
    syncManager.bumpUsers();
    return { loggedOut: true, disconnectedTvs };
  }
}
