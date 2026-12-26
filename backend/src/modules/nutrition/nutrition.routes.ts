import fs from 'fs';
import path from 'path';
import https from 'https';
import multer from 'multer';
import { Router, Request, Response } from 'express';
import { z } from 'zod';
import { pool } from '../../database/pool';
import { sendError, sendSuccess } from '../../utils/response';
import { syncManager } from '../../utils/syncManager';
import { optimizeUploadedFileToWebp } from '../../utils/imageOptimizer';
import { PlansService } from '../plans/plans.service';
import { resolveGeminiCredentials } from '../exercises/exerciseAutofill.service';
import { TvService } from '../tv/tv.routes';

const NUTRITION_ORPHAN_MAX_AGE_MS = 24 * 60 * 60 * 1000;
let lastOrphanCleanupAt = 0;

async function safeUnlinkNutritionFile(photoUrl: string | null | undefined): Promise<void> {
  if (!photoUrl) return;
  try {
    const cleanPath = photoUrl.startsWith('http') ? new URL(photoUrl).pathname : photoUrl;
    if (!cleanPath.startsWith('/uploads/nutrition/')) return;
    const [logRef, foodRef] = await Promise.all([
      pool.query(`SELECT 1 FROM nutrition_logs WHERE photo_url = $1 LIMIT 1;`, [photoUrl]),
      pool.query(`SELECT 1 FROM foods_catalog WHERE image_url = $1 LIMIT 1;`, [photoUrl]),
    ]);
    if (logRef.rows.length > 0 || foodRef.rows.length > 0) return;
    const filename = path.basename(cleanPath);
    const fullPath = path.join(nutritionUploadsDir, filename);
    await fs.promises.unlink(fullPath).catch(() => {});
  } catch {
    // ignore cleanup errors
  }
}

function scheduleOrphanNutritionCleanup(): void {
  const now = Date.now();
  if (now - lastOrphanCleanupAt < 6 * 60 * 60 * 1000) return;
  lastOrphanCleanupAt = now;
  setImmediate(async () => {
    try {
      const files = await fs.promises.readdir(nutritionUploadsDir);
      if (files.length === 0) return;
      const [logRows, foodRows] = await Promise.all([
        pool.query(`SELECT DISTINCT photo_url AS url FROM nutrition_logs WHERE photo_url IS NOT NULL;`),
        pool.query(`SELECT DISTINCT image_url AS url FROM foods_catalog WHERE image_url IS NOT NULL;`),
      ]);
      const referenced = new Set(
        [...logRows.rows, ...foodRows.rows].map((r: any) => path.basename(String(r.url || '')))
      );
      const cutoff = Date.now() - NUTRITION_ORPHAN_MAX_AGE_MS;
      for (const f of files) {
        if (referenced.has(f)) continue;
        const full = path.join(nutritionUploadsDir, f);
        try {
          const stat = await fs.promises.stat(full);
          if (stat.isFile() && stat.mtimeMs < cutoff) {
            await fs.promises.unlink(full).catch(() => {});
          }
        } catch {}
      }
    } catch {}
  });
}

const GLOBAL_FOODS_TTL_MS = 60_000;
let globalFoodsCache: { rows: any[]; expiresAt: number } | null = null;

const router = Router();

const nutritionUploadsDir = path.resolve(__dirname, '../../../uploads/nutrition');
if (!fs.existsSync(nutritionUploadsDir)) {
  fs.mkdirSync(nutritionUploadsDir, { recursive: true });
}

const uploadMealPhoto = multer({
  storage: multer.diskStorage({
    destination: (_req, _file, cb) => {
      if (!fs.existsSync(nutritionUploadsDir)) fs.mkdirSync(nutritionUploadsDir, { recursive: true });
      cb(null, nutritionUploadsDir);
    },
    filename: (_req, file, cb) => {
      const ext = path.extname(file.originalname || '.jpg').toLowerCase() || '.jpg';
      const safeExt = ['.jpg', '.jpeg', '.png', '.webp'].includes(ext) ? ext : '.jpg';
      cb(null, `meal-${Date.now()}-${Math.round(Math.random() * 1e9)}${safeExt}`);
    },
  }),
  limits: { fileSize: 12 * 1024 * 1024 },
  fileFilter: (_req, file, cb) => {
    if (file.mimetype && file.mimetype.startsWith('image/')) cb(null, true);
    else cb(new Error('Solo se permiten imágenes.'));
  },
});

function resolveUserId(req: Request, explicit?: any): number {
  const fromAuth = req.user?.id;
  if (fromAuth && fromAuth > 0) return fromAuth;
  const candidate = Number(explicit ?? req.query?.userId ?? req.query?.user_id ?? req.body?.user_id ?? req.body?.userId);
  return Number.isInteger(candidate) && candidate > 0 ? candidate : 0;
}

function todayGuayaquil(): string {
  return new Intl.DateTimeFormat('en-CA', {
    timeZone: 'America/Guayaquil',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
  }).format(new Date());
}

function normalizeDateParam(raw?: any): string {
  const s = String(raw || '').trim();
  if (/^\d{4}-\d{2}-\d{2}$/.test(s)) return s;
  return todayGuayaquil();
}

function toNum(v: any, decimals = 1): number {
  const n = Number(v);
  if (!Number.isFinite(n)) return 0;
  const f = Math.pow(10, decimals);
  return Math.round(n * f) / f;
}

const DEFAULT_MEAL_SLOTS = ['Desayuno', 'Almuerzo', 'Cena', 'Snacks'];

function normalizeMealSlots(raw: any): string[] {
  if (!Array.isArray(raw)) return [...DEFAULT_MEAL_SLOTS];
  const seen = new Set<string>();
  const cleaned: string[] = [];
  for (const item of raw) {
    const label = String(item || '').trim().slice(0, 60);
    const key = label.toLowerCase();
    if (label && !seen.has(key)) {
      seen.add(key);
      cleaned.push(label);
    }
  }
  return cleaned.length > 0 ? cleaned.slice(0, 20) : [...DEFAULT_MEAL_SLOTS];
}

function normalizeMealTypeLabel(raw: any): string {
  const s = String(raw || '').trim();
  const lower = s.toLowerCase();
  if (lower === 'breakfast') return 'Desayuno';
  if (lower === 'lunch') return 'Almuerzo';
  if (lower === 'dinner') return 'Cena';
  if (lower === 'snack' || lower === 'snacks') return 'Snacks';
  return s.slice(0, 60) || 'Comida 1';
}

type CalcFormula = 'mifflin_st_jeor' | 'harris_benedict' | 'harris_benedict_1919' | 'katch_mcardle';

function normalizeCalcFormula(raw: any): CalcFormula {
  const s = String(raw || '').trim().toLowerCase();
  if (s === 'harris_benedict' || s === 'harris_benedict_1984') return 'harris_benedict';
  if (s === 'harris_benedict_1919') return 'harris_benedict_1919';
  if (s === 'katch_mcardle') return 'katch_mcardle';
  return 'mifflin_st_jeor';
}

function computeAutoGoals(user: any, formulaRaw: any = 'mifflin_st_jeor', bodyFatPct?: number | null) {
  const formula = normalizeCalcFormula(formulaRaw);
  const weightKg = Number(user?.weight_kg) > 20 ? Number(user.weight_kg) : 72;
  const heightCm = Number(user?.height_cm) > 100 ? Number(user.height_cm) : 172;
  let age = 28;
  if (user?.birth_date) {
    const birth = new Date(user.birth_date);
    if (!Number.isNaN(birth.getTime())) {
      const diff = Date.now() - birth.getTime();
      age = Math.max(15, Math.min(85, Math.floor(diff / (365.25 * 86400_000))));
    }
  }
  const gender = String(user?.gender || 'unspecified').toLowerCase();
  const isFemale = gender === 'female' || gender === 'femenino' || gender === 'mujer';

  let bmr: number;
  switch (formula) {
    case 'harris_benedict':
      // Revisada por Roza & Shizgal (1984)
      bmr = isFemale
        ? 447.593 + 9.247 * weightKg + 3.098 * heightCm - 4.330 * age
        : 88.362 + 13.397 * weightKg + 4.799 * heightCm - 5.677 * age;
      break;
    case 'harris_benedict_1919':
      // Ecuación clásica original (1919)
      bmr = isFemale
        ? 655.1 + 9.563 * weightKg + 1.850 * heightCm - 4.676 * age
        : 66.47 + 13.75 * weightKg + 5.003 * heightCm - 6.755 * age;
      break;
    case 'katch_mcardle': {
      const bf = Number.isFinite(Number(bodyFatPct)) && Number(bodyFatPct) >= 4 && Number(bodyFatPct) <= 60
        ? Number(bodyFatPct)
        : isFemale ? 25 : 18;
      const leanMassKg = weightKg * (1 - bf / 100);
      bmr = 370 + 21.6 * leanMassKg;
      break;
    }
    case 'mifflin_st_jeor':
    default:
      bmr = isFemale
        ? 10 * weightKg + 6.25 * heightCm - 5 * age - 161
        : 10 * weightKg + 6.25 * heightCm - 5 * age + 5;
      break;
  }

  const activityFactor: Record<string, number> = {
    sedentary: 1.25,
    light: 1.38,
    moderate: 1.55,
    high: 1.72,
  };
  const tdee = bmr * (activityFactor[String(user?.activity_level || 'moderate').toLowerCase()] || 1.55);

  const goalStr = String(user?.fitness_goal || 'hypertrophy').toLowerCase();
  let targetCal = tdee;
  let proteinPerKg = 1.9;
  if (goalStr.includes('loss') || goalStr.includes('cut') || goalStr.includes('bajar') || goalStr.includes('defin')) {
    targetCal = tdee * 0.85;
    proteinPerKg = 2.0;
  } else if (goalStr.includes('hyper') || goalStr.includes('gain') || goalStr.includes('muscle') || goalStr.includes('ganar') || goalStr.includes('masa')) {
    targetCal = tdee * 1.1;
    proteinPerKg = 1.9;
  }

  const dailyCalories = Math.max(1200, Math.min(5500, Math.round(targetCal / 10) * 10));
  const proteinG = Math.round(weightKg * proteinPerKg);
  const fatG = Math.round((dailyCalories * 0.25) / 9);
  const carbsG = Math.max(50, Math.round((dailyCalories - proteinG * 4 - fatG * 9) / 4));
  const fiberG = Math.max(22, Math.round((dailyCalories / 1000) * 14));
  const waterMl = Math.max(2000, Math.min(4500, Math.round((weightKg * 35) / 100) * 100));

  return {
    daily_calories: dailyCalories,
    protein_g: proteinG,
    carbs_g: carbsG,
    fat_g: fatG,
    fiber_g: fiberG,
    water_ml: waterMl,
    meal_slots: [...DEFAULT_MEAL_SLOTS],
    calc_formula: formula,
    is_auto_calculated: true,
  };
}

async function getLatestBodyFatPct(userId: number): Promise<number | null> {
  try {
    const { rows } = await pool.query(
      `SELECT body_fat_pct FROM body_measurements
       WHERE user_id = $1 AND body_fat_pct IS NOT NULL
       ORDER BY measured_at DESC, id DESC LIMIT 1;`,
      [userId]
    );
    const v = Number(rows[0]?.body_fat_pct);
    return Number.isFinite(v) && v >= 4 && v <= 60 ? v : null;
  } catch {
    return null;
  }
}

async function getOrCreateGoals(userId: number) {
  const { rows } = await pool.query(`SELECT * FROM nutrition_goals WHERE user_id = $1 LIMIT 1;`, [userId]);
  if (rows.length > 0) {
    return {
      user_id: Number(rows[0].user_id),
      daily_calories: Number(rows[0].daily_calories),
      protein_g: toNum(rows[0].protein_g),
      carbs_g: toNum(rows[0].carbs_g),
      fat_g: toNum(rows[0].fat_g),
      fiber_g: toNum(rows[0].fiber_g),
      water_ml: Number(rows[0].water_ml),
      meal_slots: normalizeMealSlots(rows[0].meal_slots),
      calc_formula: normalizeCalcFormula(rows[0].calc_formula),
      is_auto_calculated: Boolean(rows[0].is_auto_calculated),
    };
  }
  const [uRes, bf] = await Promise.all([
    pool.query(
      `SELECT birth_date, gender, height_cm, weight_kg, activity_level, fitness_goal FROM users WHERE id = $1 LIMIT 1;`,
      [userId]
    ),
    getLatestBodyFatPct(userId),
  ]);
  const calc = computeAutoGoals(uRes.rows[0] || {}, 'mifflin_st_jeor', bf);
  await pool.query(
    `INSERT INTO nutrition_goals (user_id, daily_calories, protein_g, carbs_g, fat_g, fiber_g, water_ml, meal_slots, calc_formula, is_auto_calculated, updated_at)
     VALUES ($1,$2,$3,$4,$5,$6,$7,$8::jsonb,$9,TRUE,NOW())
     ON CONFLICT (user_id) DO NOTHING;`,
    [userId, calc.daily_calories, calc.protein_g, calc.carbs_g, calc.fat_g, calc.fiber_g, calc.water_ml, JSON.stringify(calc.meal_slots), calc.calc_formula]
  );
  return { user_id: userId, ...calc };
}

async function checkNutritionAccess(userId: number): Promise<{ allowed: boolean; planName: string }> {
  const ent = await PlansService.getUserSubscriptionEntitlements(userId);
  return { allowed: Boolean(ent.features.allowNutritionModule), planName: ent.planName };
}

function callGeminiVision(
  prompt: string,
  imageBase64?: string | null,
  mimeType = 'image/webp'
): Promise<{ text: string; model: string }> {
  return new Promise(async (resolve, reject) => {
    try {
      const creds = await resolveGeminiCredentials();
      if (!creds.apiKey) {
        reject({ statusCode: 503, message: 'No hay API Key de Gemini configurada en el panel web (sección IA).' });
        return;
      }
      const model = creds.model || 'gemini-2.5-flash';
      const parts: any[] = [{ text: prompt }];
      if (imageBase64) {
        parts.push({
          inline_data: {
            mime_type: mimeType,
            data: imageBase64,
          },
        });
      }
      const bodyStr = JSON.stringify({
        contents: [{ parts }],
        generationConfig: {
          temperature: 0.2,
          responseMimeType: 'application/json',
        },
      });
      const req = https.request(
        {
          hostname: 'generativelanguage.googleapis.com',
          port: 443,
          path: `/v1beta/models/${encodeURIComponent(model)}:generateContent?key=${encodeURIComponent(creds.apiKey)}`,
          method: 'POST',
          headers: {
            'Content-Type': 'application/json',
            'Content-Length': String(Buffer.byteLength(bodyStr)),
          },
          family: 4,
          timeout: 30000,
        },
        (res) => {
          const chunks: Buffer[] = [];
          res.on('data', (c) => chunks.push(Buffer.isBuffer(c) ? c : Buffer.from(c)));
          res.on('end', () => {
            const raw = Buffer.concat(chunks).toString('utf8');
            if ((res.statusCode || 500) >= 400) {
              reject({ statusCode: 502, message: `Error de Gemini (HTTP ${res.statusCode}): ${raw.slice(0, 260)}` });
              return;
            }
            try {
              const parsed = JSON.parse(raw);
              const text = parsed?.candidates?.[0]?.content?.parts?.[0]?.text || '';
              if (!text) {
                reject({ statusCode: 502, message: 'Gemini no devolvió contenido analizable.' });
                return;
              }
              resolve({ text, model });
            } catch {
              reject({ statusCode: 502, message: 'Respuesta inválida de Gemini.' });
            }
          });
        }
      );
      req.on('timeout', () => {
        req.destroy();
        reject({ statusCode: 504, message: 'Tiempo de espera agotado analizando la comida con Gemini.' });
      });
      req.on('error', (err) => reject({ statusCode: 502, message: `Error de red con Gemini: ${err.message}` }));
      req.write(bodyStr);
      req.end();
    } catch (e) {
      reject(e);
    }
  });
}

function mapLogRow(r: any) {
  return {
    id: Number(r.id),
    user_id: Number(r.user_id),
    log_date: typeof r.log_date === 'string' ? r.log_date.slice(0, 10) : new Date(r.log_date).toISOString().slice(0, 10),
    meal_type: normalizeMealTypeLabel(r.meal_type),
    food_id: r.food_id != null ? Number(r.food_id) : null,
    food_name: String(r.food_name),
    quantity: toNum(r.quantity, 2),
    unit: String(r.unit || 'porción'),
    calories: toNum(r.calories, 1),
    protein_g: toNum(r.protein_g, 1),
    carbs_g: toNum(r.carbs_g, 1),
    fat_g: toNum(r.fat_g, 1),
    fiber_g: toNum(r.fiber_g, 1),
    source: String(r.source || 'manual'),
    photo_url: r.photo_url || null,
    notes: r.notes || null,
    created_at: r.created_at,
  };
}

/**
 * GET /api/v1/nutrition/goals?userId=13
 */
router.get('/goals', async (req: Request, res: Response) => {
  try {
    const userId = resolveUserId(req);
    if (!userId) { sendError(res, 'userId es obligatorio.', 400); return; }
    const goal = await getOrCreateGoals(userId);
    sendSuccess(res, goal, 'Meta nutricional obtenida.');
  } catch (err: any) {
    sendError(res, err?.message || 'Error obteniendo meta nutricional.', 500);
  }
});

/**
 * PUT /api/v1/nutrition/goals
 */
const goalsSchema = z.object({
  user_id: z.coerce.number().int().positive().optional(),
  userId: z.coerce.number().int().positive().optional(),
  recalculate: z.boolean().optional(),
  daily_calories: z.coerce.number().min(800).max(8000).optional(),
  protein_g: z.coerce.number().min(10).max(500).optional(),
  carbs_g: z.coerce.number().min(0).max(1200).optional(),
  fat_g: z.coerce.number().min(10).max(300).optional(),
  fiber_g: z.coerce.number().min(0).max(150).optional(),
  water_ml: z.coerce.number().min(500).max(8000).optional(),
  meal_slots: z.array(z.string().trim().min(1).max(60)).min(1).max(20).optional(),
  calc_formula: z.enum(['mifflin_st_jeor', 'harris_benedict', 'harris_benedict_1919', 'katch_mcardle']).optional(),
});

router.put('/goals', async (req: Request, res: Response) => {
  try {
    const parsed = goalsSchema.safeParse(req.body);
    if (!parsed.success) { sendError(res, 'Datos de meta inválidos.', 400); return; }
    const d = parsed.data;
    const userId = resolveUserId(req, d.user_id ?? d.userId);
    if (!userId) { sendError(res, 'userId es obligatorio.', 400); return; }
    const access = await checkNutritionAccess(userId);
    if (!access.allowed) { sendError(res, `Tu plan "${access.planName}" no incluye el módulo de alimentación.`, 403); return; }

    let next: any;
    const current = await getOrCreateGoals(userId);
    const chosenFormula = normalizeCalcFormula(d.calc_formula ?? current.calc_formula);
    if (d.recalculate) {
      const [uRes, bf] = await Promise.all([
        pool.query(
          `SELECT birth_date, gender, height_cm, weight_kg, activity_level, fitness_goal FROM users WHERE id = $1 LIMIT 1;`,
          [userId]
        ),
        getLatestBodyFatPct(userId),
      ]);
      next = {
        ...computeAutoGoals(uRes.rows[0] || {}, chosenFormula, bf),
        meal_slots: d.meal_slots ? normalizeMealSlots(d.meal_slots) : current.meal_slots,
      };
    } else {
      next = {
        daily_calories: Math.round(d.daily_calories ?? current.daily_calories),
        protein_g: toNum(d.protein_g ?? current.protein_g),
        carbs_g: toNum(d.carbs_g ?? current.carbs_g),
        fat_g: toNum(d.fat_g ?? current.fat_g),
        fiber_g: toNum(d.fiber_g ?? current.fiber_g),
        water_ml: Math.round(d.water_ml ?? current.water_ml),
        meal_slots: d.meal_slots ? normalizeMealSlots(d.meal_slots) : current.meal_slots,
        calc_formula: chosenFormula,
        is_auto_calculated: d.meal_slots && d.daily_calories == null ? current.is_auto_calculated : false,
      };
    }

    await pool.query(
      `INSERT INTO nutrition_goals (user_id, daily_calories, protein_g, carbs_g, fat_g, fiber_g, water_ml, meal_slots, calc_formula, is_auto_calculated, updated_at)
       VALUES ($1,$2,$3,$4,$5,$6,$7,$8::jsonb,$9,$10,NOW())
       ON CONFLICT (user_id) DO UPDATE SET
         daily_calories = EXCLUDED.daily_calories,
         protein_g = EXCLUDED.protein_g,
         carbs_g = EXCLUDED.carbs_g,
         fat_g = EXCLUDED.fat_g,
         fiber_g = EXCLUDED.fiber_g,
         water_ml = EXCLUDED.water_ml,
         meal_slots = EXCLUDED.meal_slots,
         calc_formula = EXCLUDED.calc_formula,
         is_auto_calculated = EXCLUDED.is_auto_calculated,
         updated_at = NOW();`,
      [
        userId,
        next.daily_calories,
        next.protein_g,
        next.carbs_g,
        next.fat_g,
        next.fiber_g,
        next.water_ml,
        JSON.stringify(next.meal_slots),
        next.calc_formula,
        next.is_auto_calculated,
      ]
    );
    const nutritionVersion = syncManager.bumpNutrition();
    TvService.notifyUserEvent(userId, 'nutrition', { action: 'goals', nutritionVersion });
    sendSuccess(res, { user_id: userId, ...next }, 'Meta nutricional actualizada.');
  } catch (err: any) {
    sendError(res, err?.message || 'Error guardando meta nutricional.', 500);
  }
});

/**
 * GET /api/v1/nutrition/foods?userId=13&search=...
 */
router.get('/foods', async (req: Request, res: Response) => {
  try {
    const userId = resolveUserId(req);
    const search = String(req.query.search || '').trim().toLowerCase();
    let globalRows: any[];
    if (globalFoodsCache && globalFoodsCache.expiresAt > Date.now()) {
      globalRows = globalFoodsCache.rows;
    } else {
      const { rows } = await pool.query(
        `SELECT * FROM foods_catalog WHERE owner_user_id IS NULL ORDER BY name ASC;`
      );
      globalRows = rows;
      globalFoodsCache = { rows, expiresAt: Date.now() + GLOBAL_FOODS_TTL_MS };
    }
    const ownRes = userId
      ? await pool.query(`SELECT * FROM foods_catalog WHERE owner_user_id = $1 ORDER BY name ASC;`, [userId])
      : { rows: [] as any[] };
    const combined = [...ownRes.rows, ...globalRows];
    const filtered = search
      ? combined.filter((r: any) => String(r.name || '').toLowerCase().includes(search))
      : combined;
    sendSuccess(
      res,
      filtered.slice(0, 120).map((r: any) => ({
        id: Number(r.id),
        name: String(r.name),
        brand: r.brand || null,
        owner_user_id: r.owner_user_id != null ? Number(r.owner_user_id) : null,
        serving_size: toNum(r.serving_size, 2),
        serving_unit: String(r.serving_unit || 'g'),
        calories: toNum(r.calories, 1),
        protein_g: toNum(r.protein_g, 1),
        carbs_g: toNum(r.carbs_g, 1),
        fat_g: toNum(r.fat_g, 1),
        fiber_g: toNum(r.fiber_g, 1),
        image_url: r.image_url || null,
      })),
      'Catálogo de alimentos obtenido.'
    );
  } catch (err: any) {
    sendError(res, err?.message || 'Error consultando alimentos.', 500);
  }
});

/**
 * POST /api/v1/nutrition/foods/upload-image
 * Sube y optimiza una imagen de referencia para un alimento del catálogo o comida manual.
 */
router.post('/foods/upload-image', uploadMealPhoto.single('photo'), async (req: Request, res: Response) => {
  try {
    if (!req.file) {
      sendError(res, 'No se adjuntó ninguna imagen.', 400);
      return;
    }
    const processed = await optimizeUploadedFileToWebp(req.file, 800, 82);
    const relPath = `/uploads/nutrition/${processed.filename}`;
    scheduleOrphanNutritionCleanup();
    sendSuccess(
      res,
      { file_path: relPath, filename: processed.filename, size: processed.size },
      'Imagen de alimento subida correctamente.',
      201
    );
  } catch (err: any) {
    sendError(res, err?.message || 'Error subiendo imagen del alimento.', 500);
  }
});

/**
 * POST /api/v1/nutrition/foods (alimento propio del usuario)
 */
const foodSchema = z.object({
  user_id: z.coerce.number().int().positive().optional(),
  userId: z.coerce.number().int().positive().optional(),
  name: z.string().trim().min(2).max(160),
  serving_size: z.coerce.number().positive().default(100),
  serving_unit: z.string().trim().min(1).max(30).default('g'),
  calories: z.coerce.number().min(0).max(5000),
  protein_g: z.coerce.number().min(0).max(500).default(0),
  carbs_g: z.coerce.number().min(0).max(500).default(0),
  fat_g: z.coerce.number().min(0).max(500).default(0),
  fiber_g: z.coerce.number().min(0).max(200).default(0),
  image_url: z.string().max(500).nullable().optional(),
});

router.post('/foods', async (req: Request, res: Response) => {
  try {
    const parsed = foodSchema.safeParse(req.body);
    if (!parsed.success) { sendError(res, 'Datos de alimento inválidos.', 400); return; }
    const d = parsed.data;
    const userId = resolveUserId(req, d.user_id ?? d.userId);
    if (!userId) { sendError(res, 'userId es obligatorio.', 400); return; }
    const { rows } = await pool.query(
      `INSERT INTO foods_catalog (name, owner_user_id, serving_size, serving_unit, calories, protein_g, carbs_g, fat_g, fiber_g, image_url)
       VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9,$10) RETURNING *;`,
      [d.name, userId, d.serving_size, d.serving_unit, d.calories, d.protein_g, d.carbs_g, d.fat_g, d.fiber_g, d.image_url || null]
    );
    sendSuccess(
      res,
      {
        id: Number(rows[0].id),
        name: String(rows[0].name),
        brand: rows[0].brand || null,
        owner_user_id: rows[0].owner_user_id != null ? Number(rows[0].owner_user_id) : null,
        serving_size: toNum(rows[0].serving_size, 2),
        serving_unit: String(rows[0].serving_unit || 'g'),
        calories: toNum(rows[0].calories, 1),
        protein_g: toNum(rows[0].protein_g, 1),
        carbs_g: toNum(rows[0].carbs_g, 1),
        fat_g: toNum(rows[0].fat_g, 1),
        fiber_g: toNum(rows[0].fiber_g, 1),
        image_url: rows[0].image_url || null,
      },
      'Alimento guardado en tu lista.',
      201
    );
  } catch (err: any) {
    sendError(res, err?.message || 'Error guardando alimento.', 500);
  }
});

/**
 * GET /api/v1/nutrition/daily?userId=13&date=YYYY-MM-DD
 */
router.get('/daily', async (req: Request, res: Response) => {
  try {
    const userId = resolveUserId(req);
    if (!userId) { sendError(res, 'userId es obligatorio.', 400); return; }
    const date = normalizeDateParam(req.query.date);
    const goal = await getOrCreateGoals(userId);
    const [logsRes, waterRes] = await Promise.all([
      pool.query(
        `SELECT * FROM nutrition_logs WHERE user_id = $1 AND log_date = $2::date ORDER BY created_at DESC, id DESC;`,
        [userId, date]
      ),
      pool.query(
        `SELECT * FROM nutrition_water_logs WHERE user_id = $1 AND log_date = $2::date ORDER BY created_at DESC, id DESC;`,
        [userId, date]
      ),
    ]);

    const logs = logsRes.rows.map(mapLogRow);
    const waterLogs = waterRes.rows.map((w: any) => ({
      id: Number(w.id),
      amount_ml: Number(w.amount_ml),
      created_at: w.created_at,
    }));

    const totals = logs.reduce(
      (acc, x) => ({
        calories: toNum(acc.calories + x.calories, 1),
        protein_g: toNum(acc.protein_g + x.protein_g, 1),
        carbs_g: toNum(acc.carbs_g + x.carbs_g, 1),
        fat_g: toNum(acc.fat_g + x.fat_g, 1),
        fiber_g: toNum(acc.fiber_g + x.fiber_g, 1),
      }),
      { calories: 0, protein_g: 0, carbs_g: 0, fat_g: 0, fiber_g: 0 }
    );
    const waterMl = waterLogs.reduce((sum: number, w: any) => sum + w.amount_ml, 0);

    sendSuccess(
      res,
      {
        date,
        goal,
        totals: { ...totals, water_ml: waterMl },
        logs,
        water_logs: waterLogs,
        nutrition_version: syncManager.getVersions().nutritionVersion,
      },
      'Resumen diario de alimentación obtenido.'
    );
  } catch (err: any) {
    sendError(res, err?.message || 'Error cargando alimentación del día.', 500);
  }
});

/**
 * POST /api/v1/nutrition/logs
 */
const createLogSchema = z.object({
  user_id: z.coerce.number().int().positive().optional(),
  userId: z.coerce.number().int().positive().optional(),
  log_date: z.string().optional(),
  meal_type: z.string().trim().min(1).max(60).default('Almuerzo'),
  food_id: z.coerce.number().int().positive().nullable().optional(),
  food_name: z.string().trim().min(1).max(200),
  quantity: z.coerce.number().positive().default(1),
  unit: z.string().trim().max(40).default('porción'),
  calories: z.coerce.number().min(0).max(8000),
  protein_g: z.coerce.number().min(0).max(600).default(0),
  carbs_g: z.coerce.number().min(0).max(1000).default(0),
  fat_g: z.coerce.number().min(0).max(600).default(0),
  fiber_g: z.coerce.number().min(0).max(200).default(0),
  source: z.enum(['manual', 'catalog', 'ai_text', 'ai_photo']).default('manual'),
  photo_url: z.string().max(500).nullable().optional(),
  notes: z.string().max(400).nullable().optional(),
});

router.post('/logs', async (req: Request, res: Response) => {
  try {
    const parsed = createLogSchema.safeParse(req.body);
    if (!parsed.success) { sendError(res, 'Datos de comida inválidos.', 400, parsed.error.flatten().fieldErrors); return; }
    const d = parsed.data;
    const userId = resolveUserId(req, d.user_id ?? d.userId);
    if (!userId) { sendError(res, 'userId es obligatorio.', 400); return; }
    const access = await checkNutritionAccess(userId);
    if (!access.allowed) { sendError(res, `Tu plan "${access.planName}" no incluye el módulo de alimentación.`, 403); return; }

    const date = normalizeDateParam(d.log_date);
    const mealType = normalizeMealTypeLabel(d.meal_type);
    const { rows } = await pool.query(
      `INSERT INTO nutrition_logs (
         user_id, log_date, meal_type, food_id, food_name, quantity, unit,
         calories, protein_g, carbs_g, fat_g, fiber_g, source, photo_url, notes
       ) VALUES ($1,$2::date,$3,$4,$5,$6,$7,$8,$9,$10,$11,$12,$13,$14,$15)
       RETURNING *;`,
      [
        userId,
        date,
        mealType,
        d.food_id || null,
        d.food_name,
        d.quantity,
        d.unit,
        d.calories,
        d.protein_g,
        d.carbs_g,
        d.fat_g,
        d.fiber_g,
        d.source,
        d.photo_url || null,
        d.notes || null,
      ]
    );
    const nutritionVersion = syncManager.bumpNutrition();
    TvService.notifyUserEvent(userId, 'nutrition', { action: 'create_log', date, nutritionVersion });
    sendSuccess(res, mapLogRow(rows[0]), 'Comida registrada.', 201);
  } catch (err: any) {
    sendError(res, err?.message || 'Error registrando comida.', 500);
  }
});

/**
 * DELETE /api/v1/nutrition/logs/:id?userId=13
 */
router.delete('/logs/:id', async (req: Request, res: Response) => {
  try {
    const id = parseInt(String(req.params.id), 10);
    const userId = resolveUserId(req);
    if (!Number.isInteger(id) || id <= 0 || !userId) { sendError(res, 'Parámetros inválidos.', 400); return; }
    const { rows } = await pool.query(
      `DELETE FROM nutrition_logs WHERE id = $1 AND user_id = $2 RETURNING id, log_date, photo_url;`,
      [id, userId]
    );
    if (rows.length === 0) { sendError(res, 'Registro no encontrado.', 404); return; }
    if (rows[0].photo_url) {
      safeUnlinkNutritionFile(rows[0].photo_url).catch(() => {});
    }
    const nutritionVersion = syncManager.bumpNutrition();
    TvService.notifyUserEvent(userId, 'nutrition', { action: 'delete_log', id, nutritionVersion });
    sendSuccess(res, { deletedId: id }, 'Comida eliminada.');
  } catch (err: any) {
    sendError(res, err?.message || 'Error eliminando comida.', 500);
  }
});

/**
 * POST /api/v1/nutrition/water
 */
router.post('/water', async (req: Request, res: Response) => {
  try {
    const userId = resolveUserId(req, req.body?.user_id ?? req.body?.userId);
    const amountMl = Math.round(Number(req.body?.amount_ml ?? req.body?.amountMl ?? 250));
    const date = normalizeDateParam(req.body?.log_date ?? req.body?.date);
    if (!userId || !Number.isFinite(amountMl) || amountMl <= 0 || amountMl > 5000) {
      sendError(res, 'Cantidad de agua inválida (1–5000 ml).', 400);
      return;
    }
    const access = await checkNutritionAccess(userId);
    if (!access.allowed) { sendError(res, `Tu plan "${access.planName}" no incluye el módulo de alimentación.`, 403); return; }

    const { rows } = await pool.query(
      `INSERT INTO nutrition_water_logs (user_id, log_date, amount_ml) VALUES ($1, $2::date, $3) RETURNING *;`,
      [userId, date, amountMl]
    );
    const nutritionVersion = syncManager.bumpNutrition();
    TvService.notifyUserEvent(userId, 'nutrition', { action: 'water', date, amountMl, nutritionVersion });
    sendSuccess(res, { id: Number(rows[0].id), amount_ml: Number(rows[0].amount_ml), log_date: date }, 'Agua registrada.', 201);
  } catch (err: any) {
    sendError(res, err?.message || 'Error registrando agua.', 500);
  }
});

/**
 * DELETE /api/v1/nutrition/water/:id?userId=13
 */
router.delete('/water/:id', async (req: Request, res: Response) => {
  try {
    const id = parseInt(String(req.params.id), 10);
    const userId = resolveUserId(req);
    if (!Number.isInteger(id) || id <= 0 || !userId) { sendError(res, 'Parámetros inválidos.', 400); return; }
    await pool.query(`DELETE FROM nutrition_water_logs WHERE id = $1 AND user_id = $2;`, [id, userId]);
    const nutritionVersion = syncManager.bumpNutrition();
    TvService.notifyUserEvent(userId, 'nutrition', { action: 'delete_water', id, nutritionVersion });
    sendSuccess(res, { deletedId: id }, 'Registro de agua eliminado.');
  } catch (err: any) {
    sendError(res, err?.message || 'Error eliminando agua.', 500);
  }
});

/**
 * GET /api/v1/nutrition/stats?userId=13&range=7d|30d|90d
 */
router.get('/stats', async (req: Request, res: Response) => {
  try {
    const userId = resolveUserId(req);
    if (!userId) { sendError(res, 'userId es obligatorio.', 400); return; }
    const range = String(req.query.range || '7d');
    const days = range === '90d' ? 90 : range === '30d' ? 30 : 7;
    const goal = await getOrCreateGoals(userId);

    const { rows } = await pool.query(
      `WITH dates AS (
         SELECT generate_series(
           (NOW() AT TIME ZONE 'America/Guayaquil')::date - ($2::int - 1),
           (NOW() AT TIME ZONE 'America/Guayaquil')::date,
           interval '1 day'
         )::date AS d
       ),
       meals AS (
         SELECT log_date,
                COALESCE(SUM(calories), 0) AS calories,
                COALESCE(SUM(protein_g), 0) AS protein_g,
                COALESCE(SUM(carbs_g), 0) AS carbs_g,
                COALESCE(SUM(fat_g), 0) AS fat_g,
                COALESCE(SUM(fiber_g), 0) AS fiber_g
         FROM nutrition_logs
         WHERE user_id = $1
         GROUP BY log_date
       ),
       water AS (
         SELECT log_date, COALESCE(SUM(amount_ml), 0) AS water_ml
         FROM nutrition_water_logs
         WHERE user_id = $1
         GROUP BY log_date
       )
       SELECT d::text AS date,
              COALESCE(m.calories, 0) AS calories,
              COALESCE(m.protein_g, 0) AS protein_g,
              COALESCE(m.carbs_g, 0) AS carbs_g,
              COALESCE(m.fat_g, 0) AS fat_g,
              COALESCE(m.fiber_g, 0) AS fiber_g,
              COALESCE(w.water_ml, 0)::int AS water_ml
       FROM dates
       LEFT JOIN meals m ON m.log_date = dates.d
       LEFT JOIN water w ON w.log_date = dates.d
       ORDER BY dates.d ASC;`,
      [userId, days]
    );

    const series = rows.map((r: any) => ({
      date: String(r.date).slice(0, 10),
      calories: toNum(r.calories, 1),
      protein_g: toNum(r.protein_g, 1),
      carbs_g: toNum(r.carbs_g, 1),
      fat_g: toNum(r.fat_g, 1),
      fiber_g: toNum(r.fiber_g, 1),
      water_ml: Number(r.water_ml || 0),
    }));

    const logged = series.filter((x) => x.calories > 0);
    const divisor = Math.max(1, logged.length);
    const avgCalories = toNum(logged.reduce((s, x) => s + x.calories, 0) / divisor, 0);
    const avgProtein = toNum(logged.reduce((s, x) => s + x.protein_g, 0) / divisor, 1);
    const avgCarbs = toNum(logged.reduce((s, x) => s + x.carbs_g, 0) / divisor, 1);
    const avgFat = toNum(logged.reduce((s, x) => s + x.fat_g, 0) / divisor, 1);
    const waterDays = series.filter((x) => x.water_ml > 0);
    const avgWater = waterDays.length > 0 ? Math.round(waterDays.reduce((s, x) => s + x.water_ml, 0) / waterDays.length) : 0;
    const daysOnTarget = logged.filter((x) => Math.abs(x.calories - goal.daily_calories) <= goal.daily_calories * 0.15).length;

    const totalMacroKcal = Math.max(1, avgProtein * 4 + avgCarbs * 4 + avgFat * 9);
    const proteinPct = Math.round(((avgProtein * 4) / totalMacroKcal) * 100);
    const carbsPct = Math.round(((avgCarbs * 4) / totalMacroKcal) * 100);
    const fatPct = Math.max(0, 100 - proteinPct - carbsPct);

    sendSuccess(
      res,
      {
        range,
        days,
        goal,
        series,
        summary: {
          days_logged: logged.length,
          days_on_target: daysOnTarget,
          avg_calories: avgCalories,
          avg_protein_g: avgProtein,
          avg_carbs_g: avgCarbs,
          avg_fat_g: avgFat,
          avg_water_ml: avgWater,
          protein_pct: proteinPct,
          carbs_pct: carbsPct,
          fat_pct: fatPct,
        },
      },
      'Estadísticas de alimentación obtenidas.'
    );
  } catch (err: any) {
    sendError(res, err?.message || 'Error obteniendo estadísticas de alimentación.', 500);
  }
});

/**
 * POST /api/v1/nutrition/ai-estimate
 * Recibe foto (multipart 'photo') y/o descripción en texto y estima calorías/macros usando Gemini Vision.
 */
router.post('/ai-estimate', uploadMealPhoto.single('photo'), async (req: Request, res: Response) => {
  try {
    const userId = resolveUserId(req, req.body?.user_id ?? req.body?.userId);
    if (!userId) { sendError(res, 'userId es obligatorio.', 400); return; }
    const access = await checkNutritionAccess(userId);
    if (!access.allowed) {
      if (req.file?.path) { try { fs.unlinkSync(req.file.path); } catch { } }
      sendError(res, `Tu plan "${access.planName}" no incluye el módulo de alimentación.`, 403);
      return;
    }

    const description = String(req.body?.description || '').trim();
    if (!req.file && !description) {
      sendError(res, 'Envía una foto del plato o describe la comida en texto.', 400);
      return;
    }

    let photoUrl: string | null = null;
    let imageBase64: string | null = null;
    let mimeType = 'image/webp';

    if (req.file) {
      const processed = await optimizeUploadedFileToWebp(req.file, 896, 80);
      photoUrl = `/uploads/nutrition/${processed.filename}`;
      const fullPath = path.join(nutritionUploadsDir, processed.filename);
      const buf = await fs.promises.readFile(fullPath);
      imageBase64 = buf.toString('base64');
      mimeType = processed.mimetype || 'image/webp';
      scheduleOrphanNutritionCleanup();
    }

    const prompt = `Eres un nutricionista experto en gastronomía latinoamericana y mundial.
Analiza ${imageBase64 ? 'la fotografía de la comida adjunta' : 'la comida descrita'}${description ? ` junto con esta nota del usuario: "${description}"` : ''}.
Estima de forma realista las calorías y macronutrientes totales de la porción mostrada/descrita.
Responde ÚNICAMENTE con un objeto JSON válido con esta estructura exacta (sin texto adicional):
{
  "food_name": "Nombre claro y conciso en español",
  "serving_description": "Ej: 1 plato mediano (~380 g)",
  "calories": 520,
  "protein_g": 34,
  "carbs_g": 52,
  "fat_g": 18,
  "fiber_g": 6,
  "confidence": "alta",
  "notes": "Breve desglose de ingredientes detectados y estimación"
}
Reglas: valores numéricos >= 0, confidence debe ser "alta", "media" o "baja".`;

    const { text, model } = await callGeminiVision(prompt, imageBase64, mimeType);
    const cleaned = text.replace(/^```json\s*/i, '').replace(/^```\s*/i, '').replace(/```$/i, '').trim();
    const parsed = JSON.parse(cleaned);

    sendSuccess(
      res,
      {
        food_name: String(parsed.food_name || 'Comida analizada'),
        serving_description: String(parsed.serving_description || '1 porción'),
        calories: toNum(parsed.calories, 0),
        protein_g: toNum(parsed.protein_g, 1),
        carbs_g: toNum(parsed.carbs_g, 1),
        fat_g: toNum(parsed.fat_g, 1),
        fiber_g: toNum(parsed.fiber_g, 1),
        confidence: String(parsed.confidence || 'media'),
        notes: String(parsed.notes || ''),
        photo_url: photoUrl,
        source: imageBase64 ? 'ai_photo' : 'ai_text',
        model,
      },
      'Estimación nutricional generada con Gemini IA.'
    );
  } catch (err: any) {
    const code = err?.statusCode || 500;
    sendError(res, err?.message || 'Error analizando comida con IA Gemini.', code);
  }
});

export default router;
