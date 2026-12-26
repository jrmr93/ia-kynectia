import { pool } from '../../database/pool';
import { recordAuditLog } from '../../utils/logger';

export interface AdDto {
  title: string;
  description?: string;
  mediaUrl: string;
  destinationUrl?: string;
  placement: 'banner_home' | 'interstitial_workout' | 'sidebar' | 'footer';
  priority?: number;
  startsAt: string;
  endsAt: string;
  isActive?: boolean;
}

export interface AdsSettings {
  enabled: boolean;
  intervalSeconds: number;
  minDisplaySeconds: number;
  showOnMobile: boolean;
  showOnTv: boolean;
}

export const DEFAULT_ADS_SETTINGS: AdsSettings = {
  enabled: true,
  intervalSeconds: 300,
  minDisplaySeconds: 5,
  showOnMobile: true,
  showOnTv: true,
};

function normalizeAdsSettings(raw: any): AdsSettings {
  const obj = raw && typeof raw === 'object' ? raw : {};
  const intervalRaw = Number(obj.intervalSeconds);
  const minDisplayRaw = Number(obj.minDisplaySeconds);
  return {
    enabled: obj.enabled !== undefined ? Boolean(obj.enabled) : DEFAULT_ADS_SETTINGS.enabled,
    intervalSeconds: Number.isFinite(intervalRaw)
      ? Math.max(15, Math.min(86400, Math.round(intervalRaw)))
      : DEFAULT_ADS_SETTINGS.intervalSeconds,
    minDisplaySeconds: Number.isFinite(minDisplayRaw)
      ? Math.max(0, Math.min(60, Math.round(minDisplayRaw)))
      : DEFAULT_ADS_SETTINGS.minDisplaySeconds,
    showOnMobile: obj.showOnMobile !== undefined ? Boolean(obj.showOnMobile) : DEFAULT_ADS_SETTINGS.showOnMobile,
    showOnTv: obj.showOnTv !== undefined ? Boolean(obj.showOnTv) : DEFAULT_ADS_SETTINGS.showOnTv,
  };
}

const ADS_CACHE_TTL_MS = 60_000;
let adsSettingsCache: { data: AdsSettings; expiresAt: number } | null = null;
const activeAdsCache = new Map<string, { data: { settings: AdsSettings; ads: any[] }; expiresAt: number }>();

export function invalidateAdsCache(): void {
  adsSettingsCache = null;
  activeAdsCache.clear();
}

export class AdsService {
  static async getSettings(): Promise<AdsSettings> {
    if (adsSettingsCache && adsSettingsCache.expiresAt > Date.now()) {
      return adsSettingsCache.data;
    }
    const { rows } = await pool.query(
      `SELECT setting_value FROM app_settings WHERE setting_key = 'ads_settings' LIMIT 1;`
    );
    let parsed = { ...DEFAULT_ADS_SETTINGS };
    if (rows.length > 0) {
      try {
        parsed = normalizeAdsSettings(JSON.parse(rows[0].setting_value));
      } catch {
        parsed = { ...DEFAULT_ADS_SETTINGS };
      }
    }
    adsSettingsCache = { data: parsed, expiresAt: Date.now() + ADS_CACHE_TTL_MS };
    return parsed;
  }

  static async updateSettings(dto: Partial<AdsSettings>, adminId?: number, adminEmail?: string): Promise<AdsSettings> {
    const current = await this.getSettings();
    const next = normalizeAdsSettings({ ...current, ...dto });
    await pool.query(
      `INSERT INTO app_settings (setting_key, setting_value, updated_at)
       VALUES ('ads_settings', $1, NOW())
       ON CONFLICT (setting_key)
       DO UPDATE SET setting_value = EXCLUDED.setting_value, updated_at = NOW();`,
      [JSON.stringify(next)]
    );
    invalidateAdsCache();
    await recordAuditLog({
      adminId,
      adminEmail,
      action: 'UPDATE',
      entityType: 'app_settings',
      entityId: 'ads_settings',
      oldValues: current,
      newValues: next,
    });
    return next;
  }

  static async listActive(placement?: string) {
    const cacheKey = placement || '__all__';
    const cached = activeAdsCache.get(cacheKey);
    if (cached && cached.expiresAt > Date.now()) {
      return cached.data;
    }
    const settings = await this.getSettings();
    const conditions: string[] = [
      'deleted_at IS NULL',
      'is_active = TRUE',
      'starts_at <= NOW()',
      'ends_at >= NOW()',
    ];
    const params: any[] = [];
    if (placement) {
      params.push(placement);
      conditions.push(`placement = $${params.length}`);
    }
    const { rows } = await pool.query(
      `SELECT id, title, description, media_url, destination_url, placement,
              priority, starts_at, ends_at, is_active, impressions_count, clicks_count
       FROM ads
       WHERE ${conditions.join(' AND ')}
       ORDER BY priority DESC, created_at DESC;`,
      params
    );
    const result = {
      settings,
      ads: settings.enabled ? rows : [],
    };
    activeAdsCache.set(cacheKey, { data: result, expiresAt: Date.now() + ADS_CACHE_TTL_MS });
    return result;
  }

  static async recordImpression(id: number) {
    const { rows } = await pool.query(
      `UPDATE ads
       SET impressions_count = impressions_count + 1
       WHERE id = $1 AND deleted_at IS NULL
       RETURNING id, impressions_count;`,
      [id]
    );
    if (rows.length === 0) {
      throw { statusCode: 404, message: 'Anuncio no encontrado.' };
    }
    return rows[0];
  }

  static async recordClick(id: number) {
    const { rows } = await pool.query(
      `UPDATE ads
       SET clicks_count = clicks_count + 1
       WHERE id = $1 AND deleted_at IS NULL
       RETURNING id, clicks_count, destination_url;`,
      [id]
    );
    if (rows.length === 0) {
      throw { statusCode: 404, message: 'Anuncio no encontrado.' };
    }
    return rows[0];
  }

  static async list(placement?: string, isActive?: boolean) {
    const conditions: string[] = ['deleted_at IS NULL'];
    const params: any[] = [];

    if (placement) {
      params.push(placement);
      conditions.push(`placement = $${params.length}`);
    }

    if (isActive !== undefined) {
      params.push(isActive);
      conditions.push(`is_active = $${params.length}`);
    }

    const whereClause = `WHERE ${conditions.join(' AND ')}`;
    const query = `
      SELECT id, title, description, media_url, destination_url, placement,
             priority, starts_at, ends_at, is_active, impressions_count, clicks_count,
             created_at, updated_at
      FROM ads
      ${whereClause}
      ORDER BY priority DESC, created_at DESC;
    `;

    const { rows } = await pool.query(query, params);
    return rows;
  }

  static async getById(id: number) {
    const { rows } = await pool.query('SELECT * FROM ads WHERE id = $1 AND deleted_at IS NULL', [id]);
    if (rows.length === 0) {
      throw { statusCode: 404, message: 'Anuncio no encontrado.' };
    }
    return rows[0];
  }

  static async create(dto: AdDto, adminId?: number, adminEmail?: string) {
    const query = `
      INSERT INTO ads (
        title, description, media_url, destination_url, placement, priority, starts_at, ends_at, is_active
      ) VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9)
      RETURNING *;
    `;
    const values = [
      dto.title.trim(),
      dto.description || null,
      dto.mediaUrl,
      dto.destinationUrl || null,
      dto.placement,
      dto.priority || 1,
      dto.startsAt,
      dto.endsAt,
      dto.isActive !== undefined ? dto.isActive : true,
    ];

    const { rows } = await pool.query(query, values);
    const created = rows[0];
    invalidateAdsCache();

    await recordAuditLog({
      adminId,
      adminEmail,
      action: 'CREATE',
      entityType: 'ads',
      entityId: created.id,
      newValues: created,
    });

    return created;
  }

  static async update(id: number, dto: Partial<AdDto>, adminId?: number, adminEmail?: string) {
    const existing = await this.getById(id);

    const query = `
      UPDATE ads
      SET title = COALESCE($1, title),
          description = COALESCE($2, description),
          media_url = COALESCE($3, media_url),
          destination_url = COALESCE($4, destination_url),
          placement = COALESCE($5, placement),
          priority = COALESCE($6, priority),
          starts_at = COALESCE($7, starts_at),
          ends_at = COALESCE($8, ends_at),
          is_active = COALESCE($9, is_active)
      WHERE id = $10 AND deleted_at IS NULL
      RETURNING *;
    `;
    const values = [
      dto.title ? dto.title.trim() : null,
      dto.description,
      dto.mediaUrl,
      dto.destinationUrl,
      dto.placement,
      dto.priority,
      dto.startsAt,
      dto.endsAt,
      dto.isActive,
      id,
    ];

    const { rows } = await pool.query(query, values);
    const updated = rows[0];
    invalidateAdsCache();

    await recordAuditLog({
      adminId,
      adminEmail,
      action: 'UPDATE',
      entityType: 'ads',
      entityId: id,
      oldValues: existing,
      newValues: updated,
    });

    return updated;
  }

  static async toggleActive(id: number, isActive: boolean, adminId?: number, adminEmail?: string) {
    const existing = await this.getById(id);
    const { rows } = await pool.query(
      'UPDATE ads SET is_active = $1 WHERE id = $2 AND deleted_at IS NULL RETURNING id, title, is_active;',
      [isActive, id]
    );
    invalidateAdsCache();

    await recordAuditLog({
      adminId,
      adminEmail,
      action: 'STATUS_CHANGE',
      entityType: 'ads',
      entityId: id,
      oldValues: { isActive: existing.is_active },
      newValues: { isActive },
    });

    return rows[0];
  }

  static async delete(id: number, adminId?: number, adminEmail?: string) {
    const existing = await this.getById(id);

    await pool.query('UPDATE ads SET deleted_at = NOW(), is_active = FALSE WHERE id = $1;', [id]);
    invalidateAdsCache();

    await recordAuditLog({
      adminId,
      adminEmail,
      action: 'DELETE',
      entityType: 'ads',
      entityId: id,
      oldValues: existing,
      newValues: { deleted_at: new Date() },
    });

    return { message: 'Anuncio eliminado exitosamente.' };
  }
}
