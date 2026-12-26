import fs from 'fs';
import path from 'path';
import multer from 'multer';
import { Router, Request, Response } from 'express';
import { z } from 'zod';
import { pool } from '../../database/pool';
import { sendError, sendSuccess } from '../../utils/response';
import { syncManager } from '../../utils/syncManager';
import { optimizeUploadedFileToWebp } from '../../utils/imageOptimizer';
import { TvService } from '../tv/tv.routes';
import { PlansService } from '../plans/plans.service';

const router = Router();

const progressUploadsDir = path.resolve(__dirname, '../../../uploads/progress');
if (!fs.existsSync(progressUploadsDir)) {
  fs.mkdirSync(progressUploadsDir, { recursive: true });
}

const storage = multer.diskStorage({
  destination: (_req, _file, cb) => {
    if (!fs.existsSync(progressUploadsDir)) {
      fs.mkdirSync(progressUploadsDir, { recursive: true });
    }
    cb(null, progressUploadsDir);
  },
  filename: (_req, file, cb) => {
    const ext = path.extname(file.originalname || '.jpg').toLowerCase() || '.jpg';
    const safeExt = ['.jpg', '.jpeg', '.png', '.webp'].includes(ext) ? ext : '.jpg';
    const unique = `${Date.now()}-${Math.round(Math.random() * 1e9)}`;
    cb(null, `progress-${unique}${safeExt}`);
  },
});

const uploadPhoto = multer({
  storage,
  limits: { fileSize: 12 * 1024 * 1024 },
  fileFilter: (_req, file, cb) => {
    if (file.mimetype && file.mimetype.startsWith('image/')) {
      cb(null, true);
    } else {
      cb(new Error('Solo se permiten archivos de imagen.'));
    }
  },
});

const optNum = (min: number, max: number) =>
  z.preprocess(
    (v) => (v === '' || v === null || v === undefined ? null : Number(v)),
    z.number().min(min).max(max).nullable().optional()
  );

const createMeasurementSchema = z.object({
  user_id: z.coerce.number().int().positive().optional(),
  userId: z.coerce.number().int().positive().optional(),
  weight_kg: optNum(1, 350),
  body_fat_pct: optNum(1, 80),
  muscle_mass_kg: optNum(1, 200),
  neck_cm: optNum(10, 100),
  shoulders_cm: optNum(30, 220),
  chest_cm: optNum(30, 220),
  waist_cm: optNum(30, 220),
  abdomen_cm: optNum(30, 220),
  hips_cm: optNum(30, 220),
  left_arm_cm: optNum(10, 100),
  right_arm_cm: optNum(10, 100),
  left_thigh_cm: optNum(20, 150),
  right_thigh_cm: optNum(20, 150),
  left_calf_cm: optNum(15, 100),
  right_calf_cm: optNum(15, 100),
  source: z.enum(['manual', 'ble_scale']).optional().default('manual'),
  scale_name: z.string().trim().max(120).nullable().optional(),
  scale_mac: z.string().trim().max(40).nullable().optional(),
  notes: z.string().trim().max(1000).nullable().optional(),
  photo_front_url: z.string().trim().max(500).nullable().optional(),
  photo_side_url: z.string().trim().max(500).nullable().optional(),
  photo_side_right_url: z.string().trim().max(500).nullable().optional(),
  photo_back_url: z.string().trim().max(500).nullable().optional(),
  measured_at: z.string().trim().nullable().optional(),
});

function toNullableFloat(v: any): number | null {
  if (v === null || v === undefined) return null;
  const n = parseFloat(String(v));
  return Number.isFinite(n) ? Math.round(n * 100) / 100 : null;
}

function mapRow(row: any) {
  return {
    id: Number(row.id),
    user_id: Number(row.user_id),
    weight_kg: toNullableFloat(row.weight_kg),
    body_fat_pct: toNullableFloat(row.body_fat_pct),
    muscle_mass_kg: toNullableFloat(row.muscle_mass_kg),
    neck_cm: toNullableFloat(row.neck_cm),
    shoulders_cm: toNullableFloat(row.shoulders_cm),
    chest_cm: toNullableFloat(row.chest_cm),
    waist_cm: toNullableFloat(row.waist_cm),
    abdomen_cm: toNullableFloat(row.abdomen_cm),
    hips_cm: toNullableFloat(row.hips_cm),
    left_arm_cm: toNullableFloat(row.left_arm_cm),
    right_arm_cm: toNullableFloat(row.right_arm_cm),
    left_thigh_cm: toNullableFloat(row.left_thigh_cm),
    right_thigh_cm: toNullableFloat(row.right_thigh_cm),
    left_calf_cm: toNullableFloat(row.left_calf_cm),
    right_calf_cm: toNullableFloat(row.right_calf_cm),
    source: String(row.source || 'manual'),
    scale_name: row.scale_name || null,
    scale_mac: row.scale_mac || null,
    notes: row.notes || null,
    photo_front_url: row.photo_front_url || null,
    photo_side_url: row.photo_side_url || null,
    photo_side_right_url: row.photo_side_right_url || null,
    photo_back_url: row.photo_back_url || null,
    measured_at: row.measured_at instanceof Date ? row.measured_at.toISOString() : String(row.measured_at),
    created_at: row.created_at instanceof Date ? row.created_at.toISOString() : String(row.created_at),
  };
}

function safeUnlinkProgressFile(urlOrPath: string | null | undefined): void {
  if (!urlOrPath) return;
  try {
    const cleanPath = urlOrPath.startsWith('http') ? new URL(urlOrPath).pathname : urlOrPath;
    if (!cleanPath.startsWith('/uploads/progress/')) return;
    const filename = path.basename(cleanPath);
    const full = path.join(progressUploadsDir, filename);
    if (fs.existsSync(full)) {
      fs.unlinkSync(full);
    }
  } catch {
    // ignore cleanup errors
  }
}

function resolveUserId(req: Request, bodyUserId?: number): number {
  const fromReq = req.user?.id;
  if (fromReq && fromReq > 0) return fromReq;
  const raw = bodyUserId ?? req.query.userId ?? req.query.user_id;
  const parsed = parseInt(String(raw ?? '0'), 10);
  return Number.isFinite(parsed) && parsed > 0 ? parsed : 0;
}

let tableEnsured = false;
async function ensureTable(): Promise<void> {
  if (tableEnsured) return;
  await pool.query(`
    ALTER TABLE users
      ADD COLUMN IF NOT EXISTS paired_scale_mac VARCHAR(40),
      ADD COLUMN IF NOT EXISTS paired_scale_name VARCHAR(120);
    CREATE TABLE IF NOT EXISTS body_measurements (
      id SERIAL PRIMARY KEY,
      user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
      weight_kg NUMERIC(6,2),
      body_fat_pct NUMERIC(5,2),
      muscle_mass_kg NUMERIC(6,2),
      neck_cm NUMERIC(5,2),
      shoulders_cm NUMERIC(5,2),
      chest_cm NUMERIC(5,2),
      waist_cm NUMERIC(5,2),
      abdomen_cm NUMERIC(5,2),
      hips_cm NUMERIC(5,2),
      left_arm_cm NUMERIC(5,2),
      right_arm_cm NUMERIC(5,2),
      left_thigh_cm NUMERIC(5,2),
      right_thigh_cm NUMERIC(5,2),
      left_calf_cm NUMERIC(5,2),
      right_calf_cm NUMERIC(5,2),
      source VARCHAR(30) NOT NULL DEFAULT 'manual',
      scale_name VARCHAR(120),
      scale_mac VARCHAR(40),
      notes TEXT,
      photo_front_url TEXT,
      photo_side_url TEXT,
      photo_back_url TEXT,
      measured_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
      created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
    );
    CREATE INDEX IF NOT EXISTS idx_body_measurements_user_measured
      ON body_measurements (user_id, measured_at DESC, id DESC);
  `);
  tableEnsured = true;
}

/**
 * GET /api/v1/body-progress?userId=1&limit=100
 */
router.get('/', async (req: Request, res: Response) => {
  try {
    await ensureTable();
    const userId = resolveUserId(req);
    if (!userId) {
      sendError(res, 'userId es obligatorio.', 400);
      return;
    }
    const rawLimit = parseInt(String(req.query.limit ?? '100'), 10);
    const limit = Number.isFinite(rawLimit) ? Math.min(Math.max(rawLimit, 1), 300) : 100;

    const { rows } = await pool.query(
      `SELECT * FROM body_measurements
       WHERE user_id = $1
       ORDER BY measured_at DESC, id DESC
       LIMIT $2;`,
      [userId, limit]
    );
    const items = rows.map(mapRow);
    const weightEntries = items.filter((i) => i.weight_kg !== null);
    const latestWeightKg = weightEntries.length > 0 ? weightEntries[0].weight_kg : null;
    const prevWeightKg = weightEntries.length > 1 ? weightEntries[1].weight_kg : null;
    const weightDeltaKg =
      latestWeightKg !== null && prevWeightKg !== null
        ? Math.round((latestWeightKg - prevWeightKg) * 100) / 100
        : null;

    const { rows: uRows } = await pool.query(
      `SELECT weight_kg, target_weight_kg, height_cm, paired_scale_mac, paired_scale_name
       FROM users WHERE id = $1 AND deleted_at IS NULL LIMIT 1;`,
      [userId]
    );
    const userWeightKg = uRows.length > 0 ? toNullableFloat(uRows[0].weight_kg) : null;
    const targetWeightKg = uRows.length > 0 ? toNullableFloat(uRows[0].target_weight_kg) : null;
    const heightCm = uRows.length > 0 ? toNullableFloat(uRows[0].height_cm) : null;
    const pairedScaleMac = uRows.length > 0 ? (uRows[0].paired_scale_mac || null) : null;
    const pairedScaleName = uRows.length > 0 ? (uRows[0].paired_scale_name || null) : null;

    sendSuccess(
      res,
      {
        items,
        summary: {
          total_entries: items.length,
          latest_weight_kg: latestWeightKg ?? userWeightKg,
          previous_weight_kg: prevWeightKg,
          weight_delta_kg: weightDeltaKg,
          target_weight_kg: targetWeightKg,
          height_cm: heightCm,
        },
        paired_scale: pairedScaleMac
          ? { mac_address: String(pairedScaleMac).toUpperCase(), name: pairedScaleName || 'Báscula Bluetooth' }
          : null,
        body_progress_version: syncManager.getVersions().bodyProgressVersion,
      },
      'Historial de peso y medidas obtenido.'
    );
  } catch (err: any) {
    sendError(res, err?.message || 'Error obteniendo medidas corporales.', 500);
  }
});

/**
 * GET /api/v1/body-progress/scale?userId=1
 */
router.get('/scale', async (req: Request, res: Response) => {
  try {
    await ensureTable();
    const userId = resolveUserId(req);
    if (!userId) {
      sendError(res, 'userId es obligatorio.', 400);
      return;
    }
    const { rows } = await pool.query(
      `SELECT paired_scale_mac, paired_scale_name FROM users WHERE id = $1 AND deleted_at IS NULL LIMIT 1;`,
      [userId]
    );
    const mac = rows[0]?.paired_scale_mac || null;
    const name = rows[0]?.paired_scale_name || null;
    sendSuccess(
      res,
      mac ? { mac_address: String(mac).toUpperCase(), name: name || 'Báscula Bluetooth' } : null,
      'Báscula vinculada obtenida.'
    );
  } catch (err: any) {
    sendError(res, err?.message || 'Error obteniendo báscula vinculada.', 500);
  }
});

/**
 * PUT /api/v1/body-progress/scale
 */
const scaleSchema = z.object({
  user_id: z.coerce.number().int().positive().optional(),
  userId: z.coerce.number().int().positive().optional(),
  mac_address: z.string().trim().max(40).nullable().optional(),
  name: z.string().trim().max(120).nullable().optional(),
});

router.put('/scale', async (req: Request, res: Response) => {
  try {
    await ensureTable();
    const parsed = scaleSchema.safeParse(req.body);
    if (!parsed.success) {
      sendError(res, 'Datos de báscula inválidos.', 400);
      return;
    }
    const userId = resolveUserId(req, parsed.data.user_id ?? parsed.data.userId);
    if (!userId) {
      sendError(res, 'userId es obligatorio.', 400);
      return;
    }
    const macRaw = parsed.data.mac_address?.trim() || null;
    const mac = macRaw ? macRaw.toUpperCase() : null;
    const name = mac ? (parsed.data.name?.trim() || 'Báscula Bluetooth') : null;

    if (mac) {
      const entitlements = await PlansService.getUserSubscriptionEntitlements(userId);
      if (!entitlements.features.allowBleScale) {
        sendError(
          res,
          `Tu plan "${entitlements.planName}" no incluye vinculación de báscula Bluetooth. Actualiza tu plan para usarla.`,
          403
        );
        return;
      }
    }

    await pool.query(
      `UPDATE users SET paired_scale_mac = $1, paired_scale_name = $2, updated_at = NOW()
       WHERE id = $3 AND deleted_at IS NULL;`,
      [mac, name, userId]
    );

    const bodyProgressVersion = syncManager.bumpBodyProgress();
    syncManager.bumpUsers();
    TvService.notifyUserEvent(userId, 'ble_scale', {
      mac_address: mac,
      name,
      bodyProgressVersion,
    });

    sendSuccess(
      res,
      mac ? { mac_address: mac, name } : null,
      mac ? 'Báscula Bluetooth guardada y sincronizada.' : 'Báscula Bluetooth desvinculada.'
    );
  } catch (err: any) {
    sendError(res, err?.message || 'Error guardando báscula vinculada.', 500);
  }
});

/**
 * POST /api/v1/body-progress/upload-photo
 */
router.post('/upload-photo', uploadPhoto.single('photo'), async (req: Request, res: Response) => {
  try {
    if (!req.file) {
      sendError(res, 'No se adjuntó ninguna fotografía.', 400);
      return;
    }
    const userId = resolveUserId(req, req.body?.user_id ?? req.body?.userId ?? req.query?.userId);
    if (userId) {
      const entitlements = await PlansService.getUserSubscriptionEntitlements(userId);
      if (!entitlements.features.allowProgressPhotos) {
        try { fs.unlinkSync(req.file.path); } catch {}
        sendError(
          res,
          `Tu plan "${entitlements.planName}" no incluye fotografías de progreso. Actualiza tu plan para subir fotos.`,
          403
        );
        return;
      }
      const maxPhotos = entitlements.features.maxProgressPhotosPerMonth;
      if (maxPhotos !== null) {
        const photoCountRes = await pool.query(
          `SELECT COALESCE(SUM(
              (CASE WHEN photo_front_url IS NOT NULL AND photo_front_url <> '' THEN 1 ELSE 0 END) +
              (CASE WHEN photo_side_url IS NOT NULL AND photo_side_url <> '' THEN 1 ELSE 0 END) +
              (CASE WHEN photo_side_right_url IS NOT NULL AND photo_side_right_url <> '' THEN 1 ELSE 0 END) +
              (CASE WHEN photo_back_url IS NOT NULL AND photo_back_url <> '' THEN 1 ELSE 0 END)
            ), 0)::int AS total
           FROM body_measurements
           WHERE user_id = $1
             AND (measured_at AT TIME ZONE 'America/Guayaquil') >= date_trunc('month', NOW() AT TIME ZONE 'America/Guayaquil');`,
          [userId]
        );
        const usedPhotos = photoCountRes.rows[0]?.total || 0;
        if (usedPhotos >= maxPhotos) {
          try { fs.unlinkSync(req.file.path); } catch {}
          sendError(
            res,
            `Alcanzaste el límite de ${maxPhotos} foto(s) de progreso este mes en tu plan "${entitlements.planName}".`,
            403
          );
          return;
        }
      }
    }
    const processed = await optimizeUploadedFileToWebp(req.file, 1280, 82);
    const relPath = `/uploads/progress/${processed.filename}`;
    sendSuccess(
      res,
      {
        file_path: relPath,
        filename: processed.filename,
        size: processed.size,
        mime_type: processed.mimetype,
      },
      'Fotografía de progreso subida correctamente.',
      201
    );
  } catch (err: any) {
    sendError(res, err?.message || 'Error subiendo fotografía.', 500);
  }
});

/**
 * POST /api/v1/body-progress
 */
router.post('/', async (req: Request, res: Response) => {
  try {
    await ensureTable();
    const parsed = createMeasurementSchema.safeParse(req.body);
    if (!parsed.success) {
      sendError(res, 'Datos de medición inválidos.', 400, parsed.error.flatten().fieldErrors);
      return;
    }
    const d = parsed.data;
    const userId = resolveUserId(req, d.user_id ?? d.userId);
    if (!userId) {
      sendError(res, 'userId es obligatorio.', 400);
      return;
    }

    const hasAnyMetric =
      d.weight_kg != null ||
      d.body_fat_pct != null ||
      d.muscle_mass_kg != null ||
      d.neck_cm != null ||
      d.shoulders_cm != null ||
      d.chest_cm != null ||
      d.waist_cm != null ||
      d.abdomen_cm != null ||
      d.hips_cm != null ||
      d.left_arm_cm != null ||
      d.right_arm_cm != null ||
      d.left_thigh_cm != null ||
      d.right_thigh_cm != null ||
      d.left_calf_cm != null ||
      d.right_calf_cm != null ||
      Boolean(d.photo_front_url) ||
      Boolean(d.photo_side_url) ||
      Boolean(d.photo_side_right_url) ||
      Boolean(d.photo_back_url);

    if (!hasAnyMetric) {
      sendError(res, 'Debes ingresar al menos un peso, medida o fotografía.', 400);
      return;
    }

    const entitlements = await PlansService.getUserSubscriptionEntitlements(userId);
    const f = entitlements.features;
    const incomingPhotosCount = [d.photo_front_url, d.photo_side_url, d.photo_side_right_url, d.photo_back_url].filter((u) => Boolean(u && u.trim())).length;

    if (!f.allowBodyMeasurements) {
      sendError(
        res,
        `Tu plan "${entitlements.planName}" no incluye registro de peso y medidas corporales. Actualiza tu plan para continuar.`,
        403
      );
      return;
    }
    if (d.source === 'ble_scale' && !f.allowBleScale) {
      sendError(
        res,
        `Tu plan "${entitlements.planName}" no incluye pesaje con báscula Bluetooth. Puedes registrar tu peso manualmente o actualizar tu plan.`,
        403
      );
      return;
    }
    if (incomingPhotosCount > 0 && !f.allowProgressPhotos) {
      sendError(
        res,
        `Tu plan "${entitlements.planName}" no incluye fotografías de progreso. Actualiza tu plan para guardar fotos.`,
        403
      );
      return;
    }
    if (f.maxBodyMeasurementsPerMonth !== null) {
      const mCountRes = await pool.query(
        `SELECT COUNT(*)::int AS total
         FROM body_measurements
         WHERE user_id = $1
           AND (measured_at AT TIME ZONE 'America/Guayaquil') >= date_trunc('month', NOW() AT TIME ZONE 'America/Guayaquil');`,
        [userId]
      );
      const usedMeasurements = mCountRes.rows[0]?.total || 0;
      if (usedMeasurements >= f.maxBodyMeasurementsPerMonth) {
        sendError(
          res,
          `Alcanzaste el límite de ${f.maxBodyMeasurementsPerMonth} registro(s) de peso y medidas este mes en tu plan "${entitlements.planName}".`,
          403
        );
        return;
      }
    }
    if (incomingPhotosCount > 0 && f.maxProgressPhotosPerMonth !== null) {
      const photoCountRes = await pool.query(
        `SELECT COALESCE(SUM(
            (CASE WHEN photo_front_url IS NOT NULL AND photo_front_url <> '' THEN 1 ELSE 0 END) +
            (CASE WHEN photo_side_url IS NOT NULL AND photo_side_url <> '' THEN 1 ELSE 0 END) +
            (CASE WHEN photo_side_right_url IS NOT NULL AND photo_side_right_url <> '' THEN 1 ELSE 0 END) +
            (CASE WHEN photo_back_url IS NOT NULL AND photo_back_url <> '' THEN 1 ELSE 0 END)
          ), 0)::int AS total
         FROM body_measurements
         WHERE user_id = $1
           AND (measured_at AT TIME ZONE 'America/Guayaquil') >= date_trunc('month', NOW() AT TIME ZONE 'America/Guayaquil');`,
        [userId]
      );
      const usedPhotos = photoCountRes.rows[0]?.total || 0;
      if (usedPhotos + incomingPhotosCount > f.maxProgressPhotosPerMonth) {
        sendError(
          res,
          `Este registro supera tu límite mensual de ${f.maxProgressPhotosPerMonth} foto(s) de progreso en tu plan "${entitlements.planName}".`,
          403
        );
        return;
      }
    }

    let measuredAt: Date = new Date();
    if (d.measured_at) {
      const candidate = new Date(d.measured_at);
      if (!Number.isNaN(candidate.getTime())) {
        measuredAt = candidate;
      }
    }

    const { rows } = await pool.query(
      `INSERT INTO body_measurements (
        user_id, weight_kg, body_fat_pct, muscle_mass_kg,
        neck_cm, shoulders_cm, chest_cm, waist_cm, abdomen_cm, hips_cm,
        left_arm_cm, right_arm_cm, left_thigh_cm, right_thigh_cm, left_calf_cm, right_calf_cm,
        source, scale_name, scale_mac, notes,
        photo_front_url, photo_side_url, photo_side_right_url, photo_back_url, measured_at
      ) VALUES (
        $1, $2, $3, $4,
        $5, $6, $7, $8, $9, $10,
        $11, $12, $13, $14, $15, $16,
        $17, $18, $19, $20,
        $21, $22, $23, $24, $25
      ) RETURNING *;`,
      [
        userId,
        d.weight_kg ?? null,
        d.body_fat_pct ?? null,
        d.muscle_mass_kg ?? null,
        d.neck_cm ?? null,
        d.shoulders_cm ?? null,
        d.chest_cm ?? null,
        d.waist_cm ?? null,
        d.abdomen_cm ?? null,
        d.hips_cm ?? null,
        d.left_arm_cm ?? null,
        d.right_arm_cm ?? null,
        d.left_thigh_cm ?? null,
        d.right_thigh_cm ?? null,
        d.left_calf_cm ?? null,
        d.right_calf_cm ?? null,
        d.source || 'manual',
        d.scale_name || null,
        d.scale_mac || null,
        d.notes || null,
        d.photo_front_url || null,
        d.photo_side_url || null,
        d.photo_side_right_url || null,
        d.photo_back_url || null,
        measuredAt.toISOString(),
      ]
    );

    if (d.weight_kg != null && d.weight_kg > 0) {
      await pool.query(
        `UPDATE users SET weight_kg = $1, updated_at = NOW() WHERE id = $2 AND deleted_at IS NULL;`,
        [d.weight_kg, userId]
      );
    }
    const bodyProgressVersion = syncManager.bumpBodyProgress();
    syncManager.bumpUsers();
    TvService.notifyUserEvent(userId, 'body_progress', {
      action: 'created',
      id: Number(rows[0].id),
      bodyProgressVersion,
    });

    sendSuccess(res, mapRow(rows[0]), 'Registro de peso y medidas guardado.', 201);
  } catch (err: any) {
    sendError(res, err?.message || 'Error guardando registro de peso y medidas.', 500);
  }
});

/**
 * DELETE /api/v1/body-progress/:id?userId=1
 */
router.delete('/:id', async (req: Request, res: Response) => {
  try {
    await ensureTable();
    const id = parseInt(String(req.params.id), 10);
    if (!Number.isFinite(id) || id <= 0) {
      sendError(res, 'ID de registro inválido.', 400);
      return;
    }
    const userId = resolveUserId(req);
    if (!userId) {
      sendError(res, 'userId es obligatorio.', 400);
      return;
    }

    const { rows } = await pool.query(
      `DELETE FROM body_measurements WHERE id = $1 AND user_id = $2 RETURNING *;`,
      [id, userId]
    );
    if (rows.length === 0) {
      sendError(res, 'Registro no encontrado.', 404);
      return;
    }

    const deleted = rows[0];
    safeUnlinkProgressFile(deleted.photo_front_url);
    safeUnlinkProgressFile(deleted.photo_side_url);
    safeUnlinkProgressFile(deleted.photo_side_right_url);
    safeUnlinkProgressFile(deleted.photo_back_url);

    // Recalcular peso actual del usuario al último registro con peso
    const { rows: latestRows } = await pool.query(
      `SELECT weight_kg FROM body_measurements
       WHERE user_id = $1 AND weight_kg IS NOT NULL
       ORDER BY measured_at DESC, id DESC LIMIT 1;`,
      [userId]
    );
    if (latestRows.length > 0) {
      await pool.query(
        `UPDATE users SET weight_kg = $1, updated_at = NOW() WHERE id = $2 AND deleted_at IS NULL;`,
        [latestRows[0].weight_kg, userId]
      );
    }
    const bodyProgressVersion = syncManager.bumpBodyProgress();
    syncManager.bumpUsers();
    TvService.notifyUserEvent(userId, 'body_progress', {
      action: 'deleted',
      id,
      bodyProgressVersion,
    });

    sendSuccess(res, { deleted: true, id }, 'Registro eliminado correctamente.');
  } catch (err: any) {
    sendError(res, err?.message || 'Error eliminando registro.', 500);
  }
});

export default router;
