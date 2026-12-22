import { OAuth2Client } from 'google-auth-library';
import { pool } from '../../database/pool';
import { recordAuditLog } from '../../utils/logger';

const SETTING_KEY_GOOGLE_CLIENT_ID = 'google_web_client_id';

export interface GoogleConfigInfo {
  configured: boolean;
  webClientId: string;
  source: 'db' | 'env' | null;
}

export interface VerifiedGoogleIdentity {
  sub: string;
  email: string;
  fullName: string;
  avatarUrl: string | null;
  emailVerified: boolean;
}

export class GoogleAuthService {
  static async getGoogleConfig(): Promise<GoogleConfigInfo> {
    let dbValue = '';
    try {
      const { rows } = await pool.query<{ setting_value: string }>(
        'SELECT setting_value FROM app_settings WHERE setting_key = $1 LIMIT 1;',
        [SETTING_KEY_GOOGLE_CLIENT_ID]
      );
      dbValue = String(rows[0]?.setting_value || '').trim();
    } catch {
      // Fallback a variable de entorno si la tabla no está disponible
    }

    if (dbValue) {
      return { configured: true, webClientId: dbValue, source: 'db' };
    }

    const envValue = String(process.env.GOOGLE_WEB_CLIENT_ID || '').trim();
    if (envValue) {
      return { configured: true, webClientId: envValue, source: 'env' };
    }

    return { configured: false, webClientId: '', source: null };
  }

  static async saveGoogleConfig(
    rawClientId: string,
    adminId?: number,
    adminEmail?: string
  ): Promise<GoogleConfigInfo> {
    const clean = String(rawClientId || '').trim();
    if (clean && !/^[a-zA-Z0-9._-]+\.apps\.googleusercontent\.com$/i.test(clean)) {
      throw {
        statusCode: 400,
        message: 'El Client ID Web de Google debe terminar en .apps.googleusercontent.com.',
      };
    }

    await pool.query(
      `INSERT INTO app_settings (setting_key, setting_value, updated_at)
       VALUES ($1, $2, NOW())
       ON CONFLICT (setting_key) DO UPDATE
         SET setting_value = EXCLUDED.setting_value,
             updated_at = NOW();`,
      [SETTING_KEY_GOOGLE_CLIENT_ID, clean]
    );

    await recordAuditLog({
      adminId,
      adminEmail,
      action: 'UPDATE',
      entityType: 'app_settings',
      entityId: 0,
      newValues: { setting_key: SETTING_KEY_GOOGLE_CLIENT_ID, configured: Boolean(clean) },
    });

    return this.getGoogleConfig();
  }

  static async verifyIdToken(idToken: string): Promise<VerifiedGoogleIdentity> {
    const cleanToken = String(idToken || '').trim();
    if (!cleanToken) {
      throw { statusCode: 400, message: 'Token de Google no proporcionado.' };
    }

    const config = await this.getGoogleConfig();
    if (!config.configured || !config.webClientId) {
      throw {
        statusCode: 503,
        message:
          'Google Sign-In aún no está configurado en el servidor. Configura el Client ID Web de Google en Conexión Apps del panel web.',
      };
    }

    const client = new OAuth2Client(config.webClientId);
    let payload: any;
    try {
      const ticket = await client.verifyIdToken({
        idToken: cleanToken,
        audience: config.webClientId,
      });
      payload = ticket.getPayload();
    } catch (err: any) {
      throw {
        statusCode: 401,
        message: `Token de Google inválido o expirado: ${err?.message || 'verificación fallida'}.`,
      };
    }

    if (!payload || !payload.sub || !payload.email) {
      throw { statusCode: 401, message: 'El token de Google no contiene información de cuenta válida.' };
    }

    if (!payload.email_verified) {
      throw {
        statusCode: 403,
        message: 'Tu cuenta de Google debe tener el correo electrónico verificado.',
      };
    }

    return {
      sub: String(payload.sub),
      email: String(payload.email).toLowerCase().trim(),
      fullName: String(payload.name || payload.email.split('@')[0] || 'Atleta Kynectia').trim(),
      avatarUrl: payload.picture ? String(payload.picture) : null,
      emailVerified: Boolean(payload.email_verified),
    };
  }
}
