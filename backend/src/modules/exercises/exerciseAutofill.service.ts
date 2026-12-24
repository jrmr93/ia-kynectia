import https from 'https';
import { pool } from '../../database/pool';
import { recordAuditLog } from '../../utils/logger';

export interface AutofillExerciseRequest {
  name: string;
  primaryMuscleGroupId?: number | null;
}

export interface AutofillExerciseResult {
  name?: string;
  nameEn?: string;
  translatedFromEnglish?: boolean;
  primaryMuscleGroupId: number;
  primaryMuscleName: string;
  difficultyLevel: 'beginner' | 'intermediate' | 'advanced';
  exerciseType: 'strength' | 'cardio' | 'flexibility' | 'hiit' | 'plyometric';
  secondaryMuscleGroupIds: number[];
  equipmentIds: number[];
  createdEquipment?: CreatedEquipmentInfo[];
  description: string;
  executionInstructions: string;
  safetyRecommendations: string;
  source: string;
  model: string;
  matchedName?: string;
}

export interface CreatedEquipmentInfo {
  id: number;
  name: string;
  category: string;
}

interface RawNewEquipment {
  name?: string;
  category?: string;
  description?: string;
}

export interface GenerateVideoPromptRequest {
  exerciseId?: number | null;
  name: string;
  gender: 'hombre' | 'mujer';
  primaryMuscleGroupId?: number | null;
  primaryMuscleName?: string | null;
  secondaryMuscleGroupIds?: number[];
  equipmentIds?: number[];
  difficultyLevel?: string | null;
  exerciseType?: string | null;
  executionInstructions?: string | null;
  safetyRecommendations?: string | null;
}

export interface GenerateVideoPromptResult {
  videoPrompt: string;
  gender: 'hombre' | 'mujer';
  model: string;
  savedToExercise: boolean;
  logoUrl: string;
}

export interface GeminiConfigStatus {
  configured: boolean;
  source: 'env' | 'db' | null;
  maskedKey: string | null;
  model: string;
}

export interface GeminiTestResult {
  ok: boolean;
  model: string;
  latencyMs: number;
  reply: string;
  source: 'input' | 'db' | 'env';
  availableModels: string[];
}

export interface ExistingMuscleExercise {
  id: number;
  name: string;
  name_en?: string | null;
  demo_image_url?: string | null;
  demo_video_url?: string | null;
  difficulty_level: string;
  exercise_type: string;
  equipment_names: string[];
  secondary_muscle_names: string[];
}

export interface SuggestByMuscleRequest {
  primaryMuscleGroupId: number;
  count?: number;
  difficultyLevel?: string | null;
  focusNotes?: string | null;
}

export interface SuggestedExerciseItem {
  name: string;
  nameEn?: string;
  primaryMuscleGroupId: number;
  primaryMuscleName: string;
  secondaryMuscleGroupIds: number[];
  secondaryMuscleNames: string[];
  equipmentIds: number[];
  equipmentNames: string[];
  newEquipmentNames: string[];
  difficultyLevel: 'beginner' | 'intermediate' | 'advanced';
  exerciseType: 'strength' | 'cardio' | 'flexibility' | 'hiit' | 'plyometric';
  description: string;
  executionInstructions: string;
  safetyRecommendations: string;
}

export interface SuggestByMuscleResult {
  primaryMuscleGroupId: number;
  primaryMuscleName: string;
  existingExercises: ExistingMuscleExercise[];
  suggestions: SuggestedExerciseItem[];
  skippedDuplicates: string[];
  createdEquipment: CreatedEquipmentInfo[];
  model: string;
}

const VALID_EQUIPMENT_CATEGORIES = new Set([
  'free_weights',
  'machines',
  'bodyweight',
  'accessories',
  'resistance',
]);

const BODYWEIGHT_TOKENS = new Set([
  'peso corporal',
  'sin equipo',
  'sin implemento',
  'sin implementos',
  'ninguno',
  'ninguna',
  'bodyweight',
  'none',
]);

function normalizeEquipmentCategory(raw?: string): string {
  const c = String(raw || '').trim().toLowerCase();
  if (VALID_EQUIPMENT_CATEGORIES.has(c)) return c;
  return 'accessories';
}

/**
 * Busca cada implemento propuesto por su nombre normalizado en la BD.
 * Si no existe, lo crea automáticamente (o lo restaura si estaba en soft-delete)
 * y registra la acción en auditoría.
 */
export async function createEquipmentCache() {
  const { rows } = await pool.query<{
    id: number;
    name: string;
    category: string;
    deleted_at: Date | null;
  }>('SELECT id, name, category, deleted_at FROM equipment;');

  const byNorm = new Map<string, { id: number; name: string; category: string; deleted_at: Date | null }>();
  for (const r of rows) {
    byNorm.set(normalizeExerciseName(r.name), r);
  }

  const createdEquipment: CreatedEquipmentInfo[] = [];
  const createdIds = new Set<number>();

  async function ensure(
    rawList: unknown,
    adminId?: number,
    adminEmail?: string
  ): Promise<{ ids: number[]; names: string[]; newNames: string[] }> {
    if (!Array.isArray(rawList) || rawList.length === 0) {
      return { ids: [], names: [], newNames: [] };
    }

    const ids: number[] = [];
    const names: string[] = [];
    const newNames: string[] = [];

    for (const entry of rawList) {
      const obj: RawNewEquipment =
        typeof entry === 'string' ? { name: entry } : (entry as RawNewEquipment) || {};
      const cleanName = String(obj.name || '').trim().slice(0, 100);
      if (cleanName.length < 2) continue;

      const norm = normalizeExerciseName(cleanName);
      if (!norm || BODYWEIGHT_TOKENS.has(norm)) continue;

      const existing = byNorm.get(norm);
      if (existing) {
        if (existing.deleted_at) {
          await pool.query(
            'UPDATE equipment SET deleted_at = NULL, is_active = TRUE, updated_at = NOW() WHERE id = $1;',
            [existing.id]
          );
          existing.deleted_at = null;
          if (!createdIds.has(existing.id)) {
            createdIds.add(existing.id);
            createdEquipment.push({ id: existing.id, name: existing.name, category: existing.category });
          }
          newNames.push(existing.name);
        }
        if (!ids.includes(existing.id)) {
          ids.push(existing.id);
          names.push(existing.name);
        }
        if (createdIds.has(existing.id) && !newNames.includes(existing.name)) {
          newNames.push(existing.name);
        }
        continue;
      }

      const category = normalizeEquipmentCategory(obj.category);
      const description = String(obj.description || '').trim() || null;

      const insertRes = await pool.query<{ id: number; name: string; category: string }>(
        `INSERT INTO equipment (name, description, category, is_active)
         VALUES ($1, $2, $3, TRUE)
         ON CONFLICT (name) DO UPDATE
           SET deleted_at = NULL, is_active = TRUE, updated_at = NOW()
         RETURNING id, name, category;`,
        [cleanName, description, category]
      );
      const created = insertRes.rows[0];
      byNorm.set(norm, { ...created, deleted_at: null });

      if (!createdIds.has(created.id)) {
        createdIds.add(created.id);
        createdEquipment.push(created);
        await recordAuditLog({
          adminId,
          adminEmail,
          action: 'CREATE',
          entityType: 'equipment',
          entityId: created.id,
          newValues: { ...created, description, source: 'ai_auto_created' },
        });
      }

      if (!ids.includes(created.id)) {
        ids.push(created.id);
        names.push(created.name);
      }
      if (!newNames.includes(created.name)) {
        newNames.push(created.name);
      }
    }

    return { ids, names, newNames };
  }

  return { ensure, createdEquipment };
}

export function normalizeExerciseName(name: string): string {
  return name
    .toLowerCase()
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .replace(/[^a-z0-9\s]/g, ' ')
    .replace(/\s+/g, ' ')
    .trim();
}

interface CatalogItem {
  id: number;
  name: string;
}

const DEFAULT_GEMINI_MODEL = 'gemini-3.5-flash-lite';
const SETTING_KEY_API = 'gemini_api_key';
const SETTING_KEY_MODEL = 'gemini_model';

function maskApiKey(key: string): string {
  const clean = key.trim();
  if (clean.length <= 8) return '••••••••';
  return `${clean.slice(0, 4)}••••${clean.slice(-4)}`;
}

/**
 * Ejecuta una petición POST JSON por HTTPS forzando IPv4 para evitar retrasos/timeouts en contenedores Linux.
 */
export function postJsonIpv4(
  urlString: string,
  payload: unknown,
  timeoutMs = 25000
): Promise<{ status: number; body: string }> {
  return new Promise((resolve, reject) => {
    const parsed = new URL(urlString);
    const bodyStr = JSON.stringify(payload);
    const req = https.request(
      {
        hostname: parsed.hostname,
        port: parsed.port ? Number(parsed.port) : 443,
        path: `${parsed.pathname}${parsed.search}`,
        method: 'POST',
        family: 4,
        headers: {
          'Content-Type': 'application/json',
          'Content-Length': Buffer.byteLength(bodyStr),
        },
        timeout: timeoutMs,
      },
      (res) => {
        const chunks: Buffer[] = [];
        res.on('data', (chunk) => chunks.push(Buffer.isBuffer(chunk) ? chunk : Buffer.from(chunk)));
        res.on('end', () => {
          resolve({
            status: res.statusCode || 0,
            body: Buffer.concat(chunks).toString('utf8'),
          });
        });
      }
    );

    req.on('timeout', () => {
      req.destroy(new Error('Tiempo de espera agotado al conectar con Gemini AI.'));
    });
    req.on('error', (err) => reject(err));
    req.write(bodyStr);
    req.end();
  });
}

export async function resolveGeminiCredentials(): Promise<{
  apiKey: string | null;
  model: string;
  source: 'env' | 'db' | null;
}> {
  const envKey = process.env.GEMINI_API_KEY?.trim();
  const envModel = process.env.GEMINI_MODEL?.trim();

  let dbKey: string | null = null;
  let dbModel: string | null = null;
  try {
    const { rows } = await pool.query<{ setting_key: string; setting_value: string }>(
      `SELECT setting_key, setting_value
       FROM app_settings
       WHERE setting_key IN ($1, $2);`,
      [SETTING_KEY_API, SETTING_KEY_MODEL]
    );
    for (const r of rows) {
      if (r.setting_key === SETTING_KEY_API && r.setting_value?.trim()) {
        dbKey = r.setting_value.trim();
      } else if (r.setting_key === SETTING_KEY_MODEL && r.setting_value?.trim()) {
        dbModel = r.setting_value.trim();
      }
    }
  } catch {
    // Si aún no existe la tabla o falla la consulta, continuar con .env
  }

  const model = dbModel || envModel || DEFAULT_GEMINI_MODEL;
  if (dbKey) {
    return { apiKey: dbKey, model, source: 'db' };
  }
  if (envKey) {
    return { apiKey: envKey, model, source: 'env' };
  }
  return { apiKey: null, model, source: null };
}

function getJsonIpv4(
  urlString: string,
  timeoutMs = 12000
): Promise<{ status: number; body: string }> {
  return new Promise((resolve, reject) => {
    const parsed = new URL(urlString);
    const req = https.request(
      {
        hostname: parsed.hostname,
        port: parsed.port ? Number(parsed.port) : 443,
        path: `${parsed.pathname}${parsed.search}`,
        method: 'GET',
        family: 4,
        timeout: timeoutMs,
      },
      (res) => {
        const chunks: Buffer[] = [];
        res.on('data', (chunk) => chunks.push(Buffer.isBuffer(chunk) ? chunk : Buffer.from(chunk)));
        res.on('end', () => {
          resolve({
            status: res.statusCode || 0,
            body: Buffer.concat(chunks).toString('utf8'),
          });
        });
      }
    );

    req.on('timeout', () => {
      req.destroy(new Error('Tiempo de espera agotado al consultar modelos de Gemini AI.'));
    });
    req.on('error', (err) => reject(err));
    req.end();
  });
}

async function fetchAvailableGeminiTextModels(apiKey: string): Promise<string[]> {
  try {
    const url = `https://generativelanguage.googleapis.com/v1beta/models?pageSize=100&key=${encodeURIComponent(
      apiKey
    )}`;
    const res = await getJsonIpv4(url, 12000);
    if (res.status < 200 || res.status >= 300) return [];
    const json: any = JSON.parse(res.body);
    if (!Array.isArray(json?.models)) return [];
    return json.models
      .filter((m: any) => {
        const name = String(m?.name || '');
        const methods: string[] = Array.isArray(m?.supportedGenerationMethods)
          ? m.supportedGenerationMethods
          : [];
        return (
          methods.includes('generateContent') &&
          /gemini/i.test(name) &&
          !/(image|tts|transcribe|robotics|computer-use|banana|embedding|2\.0|2\.5-flash$)/i.test(name)
        );
      })
      .map((m: any) => String(m.name).replace(/^models\//, ''))
      .filter(Boolean);
  } catch {
    return [];
  }
}

export async function callGemini(
  prompt: string,
  options: {
    responseMimeType?: 'application/json' | 'text/plain';
    temperature?: number;
    overrideApiKey?: string | null;
    overrideModel?: string | null;
  } = {}
): Promise<{ text: string; model: string; source: 'input' | 'db' | 'env' }> {
  const creds = await resolveGeminiCredentials();
  const cleanOverrideKey = options.overrideApiKey?.trim() || null;
  const apiKey = cleanOverrideKey || creds.apiKey;
  const source: 'input' | 'db' | 'env' = cleanOverrideKey
    ? 'input'
    : (creds.source || 'db');

  if (!apiKey) {
    throw {
      statusCode: 400,
      message:
        'No hay una API Key de Gemini configurada. Ve a la sección "IA" del menú lateral e ingresa tu clave para usar esta función.',
      code: 'GEMINI_KEY_MISSING',
    };
  }

  const primaryModel = options.overrideModel?.trim() || creds.model;
  const candidateModels = Array.from(
    new Set([
      primaryModel,
      'gemini-3.5-flash-lite',
      'gemini-3.5-flash',
      'gemini-flash-lite-latest',
      'gemini-flash-latest',
    ].filter(Boolean))
  );

  let lastErrorMsg = 'Error al comunicarse con la API de Gemini.';
  let lastStatus = 502;

  for (const model of candidateModels) {
    const endpoint = `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(
      model
    )}:generateContent?key=${encodeURIComponent(apiKey)}`;

    const payload = {
      contents: [{ parts: [{ text: prompt }] }],
      generationConfig: {
        temperature: options.temperature ?? 0.3,
        ...(options.responseMimeType ? { responseMimeType: options.responseMimeType } : {}),
      },
    };

    try {
      const res = await postJsonIpv4(endpoint, payload, 28000);
      if (res.status >= 200 && res.status < 300) {
        const json: any = JSON.parse(res.body);
        const text = json?.candidates?.[0]?.content?.parts
          ?.map((p: any) => p?.text || '')
          .join('')
          .trim();

        if (!text) {
          throw new Error('Gemini devolvió una respuesta vacía.');
        }
        return { text, model, source };
      }

      let apiMsg = '';
      try {
        const errJson = JSON.parse(res.body);
        apiMsg = errJson?.error?.message || '';
      } catch {
        apiMsg = res.body.slice(0, 220);
      }

      // Si el modelo no existe o fue retirado (404), probar el siguiente modelo de Gemini
      if (res.status === 404) {
        lastStatus = 404;
        lastErrorMsg = `Modelo Gemini no disponible (${model}): ${apiMsg}`;
        continue;
      }

      // Si la clave no es válida o cuota agotada, devolver inmediatamente un error claro
      if (res.status === 400 || res.status === 401 || res.status === 403) {
        throw {
          statusCode: 400,
          message: `Error de autenticación con Gemini API: ${apiMsg || 'verifica tu API Key de Gemini.'}`,
        };
      }
      if (res.status === 429) {
        throw {
          statusCode: 429,
          message: `Límite de cuota alcanzado en Gemini API: ${apiMsg || 'intenta nuevamente en unos segundos.'}`,
        };
      }

      lastStatus = 502;
      lastErrorMsg = `Gemini API respondió HTTP ${res.status}: ${apiMsg}`;
      break;
    } catch (err: any) {
      if (err?.statusCode) throw err;
      lastStatus = 502;
      lastErrorMsg = err?.message || 'Error de red al conectar con Gemini AI.';
    }
  }

  throw { statusCode: lastStatus, message: lastErrorMsg };
}

export class ExerciseAutofillService {
  static async getGeminiConfigStatus(): Promise<GeminiConfigStatus> {
    const creds = await resolveGeminiCredentials();
    return {
      configured: Boolean(creds.apiKey),
      source: creds.source,
      maskedKey: creds.apiKey ? maskApiKey(creds.apiKey) : null,
      model: creds.model,
    };
  }

  static async saveGeminiConfig(apiKey?: string, model?: string): Promise<GeminiConfigStatus> {
    const cleanKey = apiKey?.trim();
    const cleanModel = model?.trim() || DEFAULT_GEMINI_MODEL;

    if (cleanKey) {
      await pool.query(
        `INSERT INTO app_settings (setting_key, setting_value, updated_at)
         VALUES ($1, $2, NOW())
         ON CONFLICT (setting_key) DO UPDATE
         SET setting_value = EXCLUDED.setting_value, updated_at = NOW();`,
        [SETTING_KEY_API, cleanKey]
      );
    }

    await pool.query(
      `INSERT INTO app_settings (setting_key, setting_value, updated_at)
       VALUES ($1, $2, NOW())
       ON CONFLICT (setting_key) DO UPDATE
       SET setting_value = EXCLUDED.setting_value, updated_at = NOW();`,
      [SETTING_KEY_MODEL, cleanModel]
    );

    return this.getGeminiConfigStatus();
  }

  static async testGeminiConnection(
    apiKey?: string,
    model?: string
  ): Promise<GeminiTestResult> {
    const creds = await resolveGeminiCredentials();
    const cleanKey = apiKey?.trim() || null;
    const effectiveKey = cleanKey || creds.apiKey;
    if (!effectiveKey) {
      throw {
        statusCode: 400,
        message: 'No hay ninguna API Key de Gemini para probar. Ingresa una clave primero.',
        code: 'GEMINI_KEY_MISSING',
      };
    }

    const start = Date.now();
    const { text, model: usedModel, source } = await callGemini(
      'Responde únicamente en español con la frase exacta: Conexión exitosa con Kynectia.',
      {
        responseMimeType: 'text/plain',
        temperature: 0,
        overrideApiKey: cleanKey,
        overrideModel: model?.trim() || null,
      }
    );
    const latencyMs = Date.now() - start;
    const availableModels = await fetchAvailableGeminiTextModels(effectiveKey);

    return {
      ok: true,
      model: usedModel,
      latencyMs,
      reply: text.slice(0, 140),
      source,
      availableModels,
    };
  }

  /**
   * Autocompleta TODA la información del ejercicio (incluido el músculo principal)
   * usando EXCLUSIVAMENTE la IA de Google Gemini.
   */
  static async autofill(
    req: AutofillExerciseRequest,
    adminId?: number,
    adminEmail?: string
  ): Promise<AutofillExerciseResult> {
    const cleanName = req.name.trim();
    if (cleanName.length < 2) {
      throw { statusCode: 400, message: 'Ingresa al menos 2 caracteres en el nombre del ejercicio.' };
    }

    const [musclesRes, equipmentRes] = await Promise.all([
      pool.query<CatalogItem>('SELECT id, name FROM muscle_groups WHERE deleted_at IS NULL ORDER BY id ASC;').catch(() =>
        pool.query<CatalogItem>('SELECT id, name FROM muscle_groups ORDER BY id ASC;')
      ),
      pool.query<CatalogItem>('SELECT id, name FROM equipment WHERE deleted_at IS NULL ORDER BY id ASC;').catch(() =>
        pool.query<CatalogItem>('SELECT id, name FROM equipment ORDER BY id ASC;')
      ),
    ]);

    const musclesCatalog = musclesRes.rows;
    const equipmentCatalog = equipmentRes.rows;

    if (musclesCatalog.length === 0) {
      throw { statusCode: 400, message: 'No existen grupos musculares registrados en la base de datos.' };
    }

    const musclesListText = musclesCatalog.map((m) => `${m.id}: ${m.name}`).join(', ');
    const equipmentListText = equipmentCatalog.map((e) => `${e.id}: ${e.name}`).join(', ');

    const prompt = `Eres un entrenador profesional experto en fuerza, hipertrofia y biomecánica.
Con base únicamente en el nombre del ejercicio "${cleanName}", devuelve EXCLUSIVAMENTE un objeto JSON válido (sin markdown, sin bloques \`\`\`, sin texto adicional) en español.

Catálogo de grupos musculares disponibles en la base de datos (usa SOLO estos IDs exactos):
[${musclesListText}]

Catálogo de implementos disponibles en la base de datos (usa estos IDs exactos si coinciden):
[${equipmentListText}]

Devuelve exactamente estas claves JSON:
{
  "nameEs": "<nombre estándar y más conocido de este ejercicio en español. IMPORTANTE: si el nombre ingresado '${cleanName}' está en inglés (ej: 'Barbell Bench Press', 'Hammer Curl', 'Lat Pulldown'), tradúcelo y adáptalo al nombre común correcto en español (ej: 'Press de banca con barra', 'Curl martillo', 'Jalón al pecho'). Si ya está en español, consérvalo bien escrito en español>",
  "nameEn": "<nombre estándar y más conocido de este ejercicio en inglés, estilo título, ej: Barbell Bench Press>",
  "primaryMuscleGroupId": <número ID del músculo PRINCIPAL elegido obligatoriamente del catálogo anterior>,
  "secondaryMuscleGroupIds": [<array de IDs numéricos de músculos secundarios/sinérgicos del catálogo, SIN repetir el principal, máximo 3, puede ser []>],
  "equipmentIds": [<array de IDs numéricos de implementos requeridos QUE YA EXISTAN en el catálogo; [] si es peso corporal o si no existe aún>],
  "newEquipment": [<array de implementos que el ejercicio necesita y NO EXISTEN en el catálogo anterior; cada objeto: {"name": "<nombre estándar en español>", "category": "<free_weights|machines|bodyweight|accessories|resistance>", "description": "<1 oración en español>"}; [] si todos ya existen o es peso corporal>],
  "difficultyLevel": <uno de "beginner", "intermediate", "advanced">,
  "exerciseType": <uno de "strength", "cardio", "flexibility", "hiit", "plyometric">,
  "description": "<descripción técnica concisa en 1-2 oraciones en español>",
  "executionInstructions": "<instrucciones paso a paso claras y precisas en español numeradas: 1. ...\\n2. ...\\n3. ...\\n4. ...>",
  "safetyRecommendations": "<2 a 4 recomendaciones clave de seguridad y postura en español con viñetas: • ...\\n• ...>"
}`;

    const { text, model } = await callGemini(prompt, {
      responseMimeType: 'application/json',
      temperature: 0.25,
    });

    const cleaned = text.replace(/^```json\s*/i, '').replace(/^```\s*/i, '').replace(/```$/i, '').trim();
    let parsed: any;
    try {
      parsed = JSON.parse(cleaned);
    } catch {
      throw {
        statusCode: 502,
        message: 'Gemini devolvió un formato JSON inválido. Intenta nuevamente.',
      };
    }

    const validMuscleIds = new Set(musclesCatalog.map((m) => m.id));
    const validEquipIds = new Set(equipmentCatalog.map((e) => e.id));
    const validDifficulties = new Set(['beginner', 'intermediate', 'advanced']);
    const validTypes = new Set(['strength', 'cardio', 'flexibility', 'hiit', 'plyometric']);

    const suggestedPrimaryId = Number(parsed.primaryMuscleGroupId);
    const resolvedPrimaryId = validMuscleIds.has(suggestedPrimaryId)
      ? suggestedPrimaryId
      : (req.primaryMuscleGroupId && validMuscleIds.has(req.primaryMuscleGroupId)
          ? req.primaryMuscleGroupId
          : musclesCatalog[0].id);

    const primaryMuscleObj = musclesCatalog.find((m) => m.id === resolvedPrimaryId) || musclesCatalog[0];

    const secondaryIds: number[] = Array.isArray(parsed.secondaryMuscleGroupIds)
      ? Array.from(
          new Set(
            parsed.secondaryMuscleGroupIds
              .map(Number)
              .filter((id: number) => validMuscleIds.has(id) && id !== resolvedPrimaryId)
          )
        ).slice(0, 4) as number[]
      : [];

    const equipCache = await createEquipmentCache();
    const ensuredAutofillEquip = await equipCache.ensure(parsed.newEquipment, adminId, adminEmail);
    const equipmentIds: number[] = Array.from(
      new Set([
        ...(Array.isArray(parsed.equipmentIds)
          ? parsed.equipmentIds.map(Number).filter((id: number) => validEquipIds.has(id))
          : []),
        ...ensuredAutofillEquip.ids,
      ])
    );

    const resolvedNameEs = String(parsed.nameEs || '').trim().slice(0, 160) || cleanName;
    const resolvedNameEn = String(parsed.nameEn || '').trim().slice(0, 160);
    const translatedFromEnglish =
      normalizeExerciseName(resolvedNameEs) !== normalizeExerciseName(cleanName);

    return {
      name: resolvedNameEs,
      nameEn: resolvedNameEn,
      translatedFromEnglish,
      primaryMuscleGroupId: resolvedPrimaryId,
      primaryMuscleName: primaryMuscleObj.name,
      difficultyLevel: validDifficulties.has(parsed.difficultyLevel) ? parsed.difficultyLevel : 'intermediate',
      exerciseType: validTypes.has(parsed.exerciseType) ? parsed.exerciseType : 'strength',
      secondaryMuscleGroupIds: secondaryIds,
      equipmentIds,
      createdEquipment: equipCache.createdEquipment,
      description: String(parsed.description || '').trim(),
      executionInstructions: String(parsed.executionInstructions || '').trim(),
      safetyRecommendations: String(parsed.safetyRecommendations || '').trim(),
      source: `Google Gemini (${model})`,
      model,
      matchedName: resolvedNameEs,
    };
  }

  /**
   * Genera (y opcionalmente almacena en BD) un prompt listo para pegar en Google Flow
   * junto con el logo oficial de Kynectia para producir el video demostrativo del ejercicio.
   */
  static async generateGoogleFlowVideoPrompt(
    req: GenerateVideoPromptRequest
  ): Promise<GenerateVideoPromptResult> {
    const cleanName = req.name.trim();
    if (cleanName.length < 2) {
      throw { statusCode: 400, message: 'Ingresa primero el nombre del ejercicio.' };
    }

    const gender: 'hombre' | 'mujer' = req.gender === 'mujer' ? 'mujer' : 'hombre';
    const genderLabelEs =
      gender === 'mujer'
        ? 'una mujer atleta en forma de unos 28 años vistiendo un top/camiseta deportiva ajustada color negro mate y leggings/shorts deportivos ajustados color negro mate'
        : 'un hombre atleta en forma de unos 28 años vistiendo una camiseta deportiva ajustada color negro mate y shorts deportivos oscuros';

    let primaryMuscleName = req.primaryMuscleName?.trim() || '';
    let equipmentNames: string[] = [];

    if (!primaryMuscleName && req.primaryMuscleGroupId) {
      const mRes = await pool.query<CatalogItem>('SELECT id, name FROM muscle_groups WHERE id = $1;', [
        req.primaryMuscleGroupId,
      ]);
      primaryMuscleName = mRes.rows[0]?.name || '';
    }

    if (Array.isArray(req.equipmentIds) && req.equipmentIds.length > 0) {
      const eRes = await pool.query<CatalogItem>(
        'SELECT id, name FROM equipment WHERE id = ANY($1::int[]);',
        [req.equipmentIds]
      );
      equipmentNames = eRes.rows.map((r) => r.name);
    }

    const instructionsContext = req.executionInstructions?.trim()
      ? req.executionInstructions.trim()
      : `Realizar el ejercicio "${cleanName}" con técnica estricta y control total del movimiento.`;
    const safetyContext = req.safetyRecommendations?.trim() || '';
    const equipContext = equipmentNames.length > 0 ? equipmentNames.join(', ') : 'únicamente peso corporal (sin implementos)';

    const metaPrompt = `Eres un experto ingeniero de prompts para Google Flow (generación de video con Veo).
Escribe UN SOLO prompt de generación de video listo para producción, EXCLUSIVAMENTE EN ESPAÑOL (entre 110 y 190 palabras), que el usuario pueda pegar directamente en Google Flow junto con la imagen adjunta del logo oficial de la marca Kynectia.

Detalles del ejercicio:
- Nombre del ejercicio: ${cleanName}
- Grupo muscular principal: ${primaryMuscleName || 'acondicionamiento general'}
- Implementos requeridos: ${equipContext}
- Dificultad / tipo: ${req.difficultyLevel || 'intermedio'} / ${req.exerciseType || 'fuerza'}
- Instrucciones de ejecución:
${instructionsContext}
${safetyContext ? `- Indicaciones posturales y de seguridad:\n${safetyContext}` : ''}

Requisitos obligatorios para el prompt final que debes redactar:
1. Idioma: 100% en español natural, claro y cinematográfico (no mezcles frases en inglés).
2. Sujeto: Describe a ${genderLabelEs}.
3. Logo de la marca Kynectia (SOLO EN LA PRENDA, NUNCA SOBRE EL VIDEO): Indica de forma MUY estricta que la imagen de referencia del logo de Kynectia (la "K" estilizada en degradado cian a azul eléctrico y la palabra blanca "Kynectia") debe aparecer ÚNICAMENTE como un pequeño estampado discreto (aproximadamente 10 a 13 cm de ancho, tamaño realista de ropa deportiva) físicamente impreso en la tela del pecho de la camiseta/top negro mate del atleta, siguiendo la perspectiva, los pliegues, el movimiento corporal y la iluminación real de la prenda. PROHIBIDO explícitamente mostrar el logo grande, flotando, superpuesto sobre el video, en las esquinas, como marca de agua, como intro/cierre, como gráfico digital, en las paredes, en el suelo o en el equipo. El logo NO debe aparecer en ninguna otra parte de la escena fuera de la tela de la vestimenta.
4. Ejecución exacta del ejercicio: Convierte las instrucciones de ejecución en una secuencia visual precisa y continua (posición inicial, fase excéntrica controlada, breve pausa de estabilidad, fase concéntrica fluida y regreso a la posición inicial) mostrando 2 a 3 repeticiones anatómicamente correctas y fluidas en un bucle continuo.
5. Encuadre y cámara: Cámara fija en trípode en el ángulo biomecánico ideal (vista tres cuartos lateral o perfil completo según el ejercicio), manteniendo todo el cuerpo y los implementos completamente dentro del encuadre con margen cómodo arriba y abajo.
6. Entorno y estilo: Cinematografía fotorrealista de estudio fitness en 4K, gimnasio moderno minimalista en tonos oscuros y paredes completamente lisas sin letreros ni logotipos, con iluminación de recorte sutil y luz principal nítida que resalte la activación muscular y la técnica. Cierra el prompt reforzando las restricciones negativas: sin logos flotantes ni superpuestos, sin marcas de agua, sin texto ni gráficos en pantalla, sin subtítulos, sin interfaces, sin intro ni outro, sin extremidades deformadas, sin personas adicionales y sin música ni voz en off.

Devuelve ÚNICAMENTE el texto final del prompt en español — sin títulos, sin comillas, sin introducción ni explicaciones.`;

    const { text, model } = await callGemini(metaPrompt, {
      responseMimeType: 'text/plain',
      temperature: 0.4,
    });

    const finalPrompt = text.replace(/^["'`]+|["'`]+$/g, '').trim();

    let savedToExercise = false;
    if (req.exerciseId && Number.isInteger(req.exerciseId) && req.exerciseId > 0) {
      const upd = await pool.query(
        `UPDATE exercises
         SET video_prompt = $1,
             video_prompt_gender = $2,
             updated_at = NOW()
         WHERE id = $3 AND deleted_at IS NULL
         RETURNING id;`,
        [finalPrompt, gender, req.exerciseId]
      );
      savedToExercise = upd.rows.length > 0;
    }

    return {
      videoPrompt: finalPrompt,
      gender,
      model,
      savedToExercise,
      logoUrl: '/kynectia-logo-dark.png',
    };
  }

  /**
   * Lista rápidamente los ejercicios ya existentes cuyo músculo principal es el indicado.
   */
  static async listExistingByMuscle(
    primaryMuscleGroupId: number
  ): Promise<{ primaryMuscleGroupId: number; primaryMuscleName: string; exercises: ExistingMuscleExercise[] }> {
    const mRes = await pool.query<CatalogItem>(
      'SELECT id, name FROM muscle_groups WHERE id = $1;',
      [primaryMuscleGroupId]
    );
    if (mRes.rows.length === 0) {
      throw { statusCode: 404, message: 'Grupo muscular no encontrado.' };
    }

    const { rows } = await pool.query<ExistingMuscleExercise>(
      `SELECT e.id,
              e.name,
              e.name_en,
              e.demo_image_url,
              e.demo_video_url,
              e.difficulty_level,
              e.exercise_type,
              COALESCE((
                SELECT array_agg(eq.name ORDER BY eq.name)
                FROM exercise_equipment ee
                JOIN equipment eq ON ee.equipment_id = eq.id
                WHERE ee.exercise_id = e.id
              ), ARRAY[]::text[]) AS equipment_names,
              COALESCE((
                SELECT array_agg(mg.name ORDER BY mg.name)
                FROM exercise_muscles em2
                JOIN muscle_groups mg ON em2.muscle_group_id = mg.id
                WHERE em2.exercise_id = e.id AND em2.is_primary = FALSE
              ), ARRAY[]::text[]) AS secondary_muscle_names
       FROM exercises e
       JOIN exercise_muscles em ON em.exercise_id = e.id AND em.is_primary = TRUE
       WHERE em.muscle_group_id = $1 AND e.deleted_at IS NULL
       ORDER BY e.name ASC;`,
      [primaryMuscleGroupId]
    );

    return {
      primaryMuscleGroupId: mRes.rows[0].id,
      primaryMuscleName: mRes.rows[0].name,
      exercises: rows,
    };
  }

  /**
   * Solicita a Google Gemini una lista de ejercicios NUEVOS para un músculo específico,
   * excluyendo estrictamente los ejercicios que ya existen en el catálogo.
   */
  static async suggestByMuscle(
    req: SuggestByMuscleRequest,
    adminId?: number,
    adminEmail?: string
  ): Promise<SuggestByMuscleResult> {
    const count = Math.min(Math.max(Number(req.count) || 8, 3), 15);
    const difficultyFilter =
      req.difficultyLevel && ['beginner', 'intermediate', 'advanced'].includes(req.difficultyLevel)
        ? req.difficultyLevel
        : null;
    const focusNotes = req.focusNotes?.trim() || '';

    const [existingInfo, allNamesRes, musclesRes, equipmentRes] = await Promise.all([
      this.listExistingByMuscle(req.primaryMuscleGroupId),
      pool.query<{ name: string }>('SELECT name FROM exercises WHERE deleted_at IS NULL;'),
      pool.query<CatalogItem>('SELECT id, name FROM muscle_groups WHERE deleted_at IS NULL ORDER BY id ASC;').catch(() =>
        pool.query<CatalogItem>('SELECT id, name FROM muscle_groups ORDER BY id ASC;')
      ),
      pool.query<CatalogItem>('SELECT id, name FROM equipment WHERE deleted_at IS NULL ORDER BY id ASC;').catch(() =>
        pool.query<CatalogItem>('SELECT id, name FROM equipment ORDER BY id ASC;')
      ),
    ]);

    const musclesCatalog = musclesRes.rows;
    const equipmentCatalog = equipmentRes.rows;
    const muscleMap = new Map(musclesCatalog.map((m) => [m.id, m.name]));
    const equipMap = new Map(equipmentCatalog.map((e) => [e.id, e.name]));

    const existingNormalized = new Set(allNamesRes.rows.map((r) => normalizeExerciseName(r.name)));
    const existingNamesList = existingInfo.exercises.map((e) => e.name);
    const allExistingList = allNamesRes.rows.map((r) => r.name);

    const musclesListText = musclesCatalog.map((m) => `${m.id}: ${m.name}`).join(', ');
    const equipmentListText = equipmentCatalog.map((e) => `${e.id}: ${e.name}`).join(', ');

    const difficultyRule = difficultyFilter
      ? `- Nivel de dificultad deseado: "${difficultyFilter}".`
      : '- Varía los niveles de dificultad (beginner, intermediate, advanced) de forma útil.';
    const focusRule = focusNotes
      ? `- Enfoque o restricción solicitada por el administrador: "${focusNotes}".`
      : '- Incluye variedad práctica de ángulos y equipamiento (mancuernas, barra, polea, máquinas o peso corporal según aplique).';

    const prompt = `Eres un entrenador profesional experto en fuerza, hipertrofia y biomecánica.
Genera EXACTAMENTE ${count} ejercicios NUEVOS y DISTINTOS cuyo músculo PRINCIPAL sea "${existingInfo.primaryMuscleName}" (ID: ${existingInfo.primaryMuscleGroupId}).

PROHIBIDO REPETIR O PARAFRASEAR ejercicios que ya existen en el catálogo.
Ejercicios ya registrados para "${existingInfo.primaryMuscleName}":
${existingNamesList.length > 0 ? existingNamesList.map((n) => `- ${n}`).join('\n') : '(Ninguno aún para este músculo)'}

Otros ejercicios ya registrados en la base de datos (evita también duplicarlos):
${allExistingList.length > 0 ? allExistingList.map((n) => `- ${n}`).join('\n') : '(Ninguno)'}

Catálogo de grupos musculares (usa SOLO estos IDs exactos):
[${musclesListText}]

Catálogo de implementos disponibles en la base de datos (usa estos IDs exactos si coinciden):
[${equipmentListText}]

Reglas:
${difficultyRule}
${focusRule}
- Si un ejercicio usa un implemento que YA existe en el catálogo anterior, coloca su ID en "equipmentIds".
- Si un ejercicio requiere un implemento que NO existe aún en el catálogo (ej: "Barra Z", "Banco Scott", "Cuerda de Tríceps", "Kettlebell", "Rueda Abdominal", "Máquina de Gemelos", etc.), NO lo omitas ni lo sustituyas por otro incorrecto: descríbelo en "newEquipment" para crearlo automáticamente en la base de datos.
- Si el ejercicio es exclusivamente con peso corporal, deja tanto "equipmentIds": [] como "newEquipment": [].
- Todo el texto debe estar en español natural y profesional.
- Devuelve EXCLUSIVAMENTE un array JSON válido (sin markdown, sin bloques \`\`\`, sin texto adicional).

Cada elemento del array JSON debe tener exactamente estas claves:
{
  "name": "<nombre claro y conciso en español, distinto a los ya registrados>",
  "nameEn": "<nombre estándar en inglés con el que se conoce este ejercicio, estilo título>",
  "secondaryMuscleGroupIds": [<IDs numéricos de músculos secundarios, SIN repetir ${existingInfo.primaryMuscleGroupId}, máx 3>],
  "equipmentIds": [<IDs numéricos de implementos existentes requeridos; [] si es peso corporal o si el implemento va en newEquipment>],
  "newEquipment": [<array de implementos nuevos que NO existan en el catálogo: {"name": "<nombre estándar en español>", "category": "<free_weights|machines|bodyweight|accessories|resistance>", "description": "<1 oración en español>"}; [] si no hace falta crear ninguno>],
  "difficultyLevel": <"beginner" | "intermediate" | "advanced">,
  "exerciseType": <"strength" | "cardio" | "flexibility" | "hiit" | "plyometric">,
  "description": "<descripción técnica concisa en 1-2 oraciones>",
  "executionInstructions": "<instrucciones paso a paso numeradas: 1. ...\\n2. ...\\n3. ...>",
  "safetyRecommendations": "<2 a 3 tips clave de seguridad con viñetas: • ...\\n• ...>"
}`;

    const { text, model } = await callGemini(prompt, {
      responseMimeType: 'application/json',
      temperature: 0.45,
    });

    const cleaned = text.replace(/^```json\s*/i, '').replace(/^```\s*/i, '').replace(/```$/i, '').trim();
    let parsed: any;
    try {
      parsed = JSON.parse(cleaned);
    } catch {
      throw {
        statusCode: 502,
        message: 'Gemini devolvió un formato JSON inválido al sugerir ejercicios. Intenta nuevamente.',
      };
    }

    const rawItems: any[] = Array.isArray(parsed)
      ? parsed
      : Array.isArray(parsed?.exercises)
      ? parsed.exercises
      : Array.isArray(parsed?.suggestions)
      ? parsed.suggestions
      : [];

    const validMuscleIds = new Set(musclesCatalog.map((m) => m.id));
    const validEquipIds = new Set(equipmentCatalog.map((e) => e.id));
    const validDifficulties = new Set(['beginner', 'intermediate', 'advanced']);
    const validTypes = new Set(['strength', 'cardio', 'flexibility', 'hiit', 'plyometric']);

    const seenInBatch = new Set<string>();
    const skippedDuplicates: string[] = [];
    const suggestions: SuggestedExerciseItem[] = [];
    const equipCache = await createEquipmentCache();

    for (const item of rawItems) {
      const name = String(item?.name || '').trim();
      if (name.length < 2) continue;

      const norm = normalizeExerciseName(name);
      if (existingNormalized.has(norm) || seenInBatch.has(norm)) {
        skippedDuplicates.push(name);
        continue;
      }
      seenInBatch.add(norm);

      const secondaryIds: number[] = Array.isArray(item?.secondaryMuscleGroupIds)
        ? (Array.from(
            new Set(
              item.secondaryMuscleGroupIds
                .map(Number)
                .filter((id: number) => validMuscleIds.has(id) && id !== existingInfo.primaryMuscleGroupId)
            )
          ).slice(0, 3) as number[])
        : [];

      const existingEquipIds: number[] = Array.isArray(item?.equipmentIds)
        ? (Array.from(
            new Set(
              item.equipmentIds
                .map(Number)
                .filter((id: number) => validEquipIds.has(id))
            )
          ) as number[])
        : [];

      // Crear automáticamente cualquier implemento nuevo que aún no exista en la BD
      const ensuredEquip = await equipCache.ensure(item?.newEquipment, adminId, adminEmail);
      const mergedEquipIds = Array.from(new Set([...existingEquipIds, ...ensuredEquip.ids]));
      const mergedEquipNames = mergedEquipIds
        .map((id) => equipMap.get(id) || ensuredEquip.names[ensuredEquip.ids.indexOf(id)] || '')
        .filter(Boolean);

      suggestions.push({
        name,
        nameEn: String(item?.nameEn || '').trim().slice(0, 160),
        primaryMuscleGroupId: existingInfo.primaryMuscleGroupId,
        primaryMuscleName: existingInfo.primaryMuscleName,
        secondaryMuscleGroupIds: secondaryIds,
        secondaryMuscleNames: secondaryIds.map((id) => muscleMap.get(id) || '').filter(Boolean),
        equipmentIds: mergedEquipIds,
        equipmentNames: mergedEquipNames,
        newEquipmentNames: ensuredEquip.newNames,
        difficultyLevel: validDifficulties.has(item?.difficultyLevel)
          ? item.difficultyLevel
          : (difficultyFilter as any) || 'intermediate',
        exerciseType: validTypes.has(item?.exerciseType) ? item.exerciseType : 'strength',
        description: String(item?.description || '').trim(),
        executionInstructions: String(item?.executionInstructions || '').trim(),
        safetyRecommendations: String(item?.safetyRecommendations || '').trim(),
      });
    }

    return {
      primaryMuscleGroupId: existingInfo.primaryMuscleGroupId,
      primaryMuscleName: existingInfo.primaryMuscleName,
      existingExercises: existingInfo.exercises,
      suggestions,
      skippedDuplicates,
      createdEquipment: equipCache.createdEquipment,
      model,
    };
  }
}
