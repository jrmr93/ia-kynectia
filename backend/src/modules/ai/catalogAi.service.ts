import { pool } from '../../database/pool';
import {
  callGemini,
  createEquipmentCache,
  ExerciseAutofillService,
  normalizeExerciseName,
} from '../exercises/exerciseAutofill.service';
import { recordAuditLog } from '../../utils/logger';
import { WorkoutsService } from '../workouts/workouts.service';
import { syncManager } from '../../utils/syncManager';

function parseGeminiJson<T = any>(raw: string): T {
  const cleaned = raw
    .replace(/^```json\s*/i, '')
    .replace(/^```\s*/i, '')
    .replace(/```$/i, '')
    .trim();
  try {
    return JSON.parse(cleaned);
  } catch {
    throw {
      statusCode: 502,
      message: 'Gemini devolvió un formato JSON inválido. Intenta nuevamente.',
    };
  }
}

const VALID_EQUIP_CATEGORIES = new Set([
  'free_weights',
  'machines',
  'bodyweight',
  'accessories',
  'resistance',
]);

const VALID_GOALS = new Set(['hypertrophy', 'strength', 'fat_loss', 'endurance', 'mobility']);
const VALID_DIFFICULTIES = new Set(['beginner', 'intermediate', 'advanced']);
const VALID_ROUTINE_CATEGORIES = new Set(['full_body', 'upper_lower', 'push_pull_legs', 'strength', 'cardio', 'hiit', 'core']);

export class CatalogAiService {
  // =========================================================================
  // GRUPOS MUSCULARES
  // =========================================================================

  static async autofillMuscle(name: string) {
    const cleanName = name.trim();
    if (cleanName.length < 2) {
      throw { statusCode: 400, message: 'Ingresa al menos 2 caracteres en el nombre del grupo muscular.' };
    }

    const prompt = `Eres un experto en anatomía deportiva y biomecánica del ejercicio.
Con base únicamente en el grupo muscular "${cleanName}", devuelve EXCLUSIVAMENTE un objeto JSON válido (sin markdown, sin bloques \`\`\`, sin texto adicional) en español:
{
  "description": "<descripción anatómica clara en 2-3 oraciones: ubicación, función principal y rol en ejercicios de empuje, tracción o estabilización>"
}`;

    const { text, model } = await callGemini(prompt, {
      responseMimeType: 'application/json',
      temperature: 0.25,
    });
    const parsed = parseGeminiJson<any>(text);

    return {
      description: String(parsed?.description || '').trim(),
      source: `Google Gemini (${model})`,
      model,
    };
  }

  static async suggestMuscles(count = 6, focusNotes?: string | null) {
    const safeCount = Math.min(Math.max(Number(count) || 6, 3), 15);
    const { rows: existing } = await pool.query<{ id: number; name: string; description: string | null }>(
      'SELECT id, name, description FROM muscle_groups WHERE deleted_at IS NULL ORDER BY name ASC;'
    );
    const existingNorm = new Set(existing.map((r) => normalizeExerciseName(r.name)));

    const prompt = `Eres un experto en anatomía deportiva.
Sugiere EXACTAMENTE ${safeCount} grupos musculares NUEVOS y útiles para categorizar ejercicios en una app de gimnasio.

PROHIBIDO REPETIR O PARAFRASEAR los grupos musculares que ya existen:
${existing.length > 0 ? existing.map((e) => `- ${e.name}`).join('\n') : '(Ninguno aún)'}
${focusNotes?.trim() ? `\nEnfoque solicitado: "${focusNotes.trim()}"` : ''}

Devuelve EXCLUSIVAMENTE un array JSON válido en español (sin markdown, sin bloques \`\`\`):
[
  {
    "name": "<nombre claro y estándar en español>",
    "description": "<descripción anatómica concisa en 1-2 oraciones>"
  }
]`;

    const { text, model } = await callGemini(prompt, {
      responseMimeType: 'application/json',
      temperature: 0.4,
    });
    const parsed = parseGeminiJson<any>(text);
    const rawItems: any[] = Array.isArray(parsed) ? parsed : (parsed?.muscles || parsed?.suggestions || []);

    const seen = new Set<string>();
    const skippedDuplicates: string[] = [];
    const suggestions: { name: string; description: string }[] = [];

    for (const item of rawItems) {
      const name = String(item?.name || '').trim();
      if (name.length < 2) continue;
      const norm = normalizeExerciseName(name);
      if (existingNorm.has(norm) || seen.has(norm)) {
        skippedDuplicates.push(name);
        continue;
      }
      seen.add(norm);
      suggestions.push({
        name,
        description: String(item?.description || '').trim(),
      });
    }

    return {
      existingItems: existing,
      suggestions,
      skippedDuplicates,
      model,
    };
  }

  static async bulkCreateMuscles(
    items: { name: string; description?: string; isActive?: boolean }[],
    adminId?: number,
    adminEmail?: string
  ) {
    const { rows: existing } = await pool.query<{ name: string }>(
      'SELECT name FROM muscle_groups WHERE deleted_at IS NULL;'
    );
    const existingNorm = new Set(existing.map((r) => normalizeExerciseName(r.name)));

    const created: any[] = [];
    const skipped: string[] = [];

    for (const item of items) {
      const name = String(item?.name || '').trim().slice(0, 100);
      if (name.length < 2) continue;
      const norm = normalizeExerciseName(name);
      if (existingNorm.has(norm)) {
        skipped.push(name);
        continue;
      }
      const { rows } = await pool.query(
        `INSERT INTO muscle_groups (name, description, is_active)
         VALUES ($1, $2, $3)
         ON CONFLICT (name) DO UPDATE SET deleted_at = NULL, is_active = TRUE, updated_at = NOW()
         RETURNING *;`,
        [name, item.description?.trim() || null, item.isActive !== false]
      );
      const row = rows[0];
      existingNorm.add(norm);
      created.push(row);
      await recordAuditLog({
        adminId,
        adminEmail,
        action: 'CREATE',
        entityType: 'muscle_groups',
        entityId: row.id,
        newValues: { ...row, source: 'ai_bulk_suggest' },
      });
    }

    return { created, skipped };
  }

  // =========================================================================
  // IMPLEMENTOS DEPORTIVOS
  // =========================================================================

  static async autofillEquipment(name: string) {
    const cleanName = name.trim();
    if (cleanName.length < 2) {
      throw { statusCode: 400, message: 'Ingresa al menos 2 caracteres en el nombre del implemento.' };
    }

    const prompt = `Eres un experto en equipamiento deportivo y de gimnasio.
Con base únicamente en el implemento "${cleanName}", devuelve EXCLUSIVAMENTE un objeto JSON válido (sin markdown, sin bloques \`\`\`, sin texto adicional) en español:
{
  "category": <una de: "free_weights", "machines", "bodyweight", "accessories", "resistance">,
  "description": "<descripción concisa en 2 oraciones: función, características clave y usos recomendados>"
}`;

    const { text, model } = await callGemini(prompt, {
      responseMimeType: 'application/json',
      temperature: 0.25,
    });
    const parsed = parseGeminiJson<any>(text);

    return {
      category: VALID_EQUIP_CATEGORIES.has(parsed?.category) ? parsed.category : 'accessories',
      description: String(parsed?.description || '').trim(),
      source: `Google Gemini (${model})`,
      model,
    };
  }

  static async suggestEquipment(count = 6, category?: string | null, focusNotes?: string | null) {
    const safeCount = Math.min(Math.max(Number(count) || 6, 3), 15);
    const catFilter = category && VALID_EQUIP_CATEGORIES.has(category) ? category : null;

    const { rows: existing } = await pool.query<{ id: number; name: string; category: string; description: string | null }>(
      'SELECT id, name, category, description FROM equipment WHERE deleted_at IS NULL ORDER BY name ASC;'
    );
    const existingNorm = new Set(existing.map((r) => normalizeExerciseName(r.name)));

    const prompt = `Eres un experto en equipamiento de gimnasio y fitness funcional.
Sugiere EXACTAMENTE ${safeCount} implementos deportivos NUEVOS y prácticos para completar el catálogo de una app de entrenamiento.

PROHIBIDO REPETIR O PARAFRASEAR los implementos que ya existen:
${existing.length > 0 ? existing.map((e) => `- ${e.name} (${e.category})`).join('\n') : '(Ninguno aún)'}
${catFilter ? `\nCategoría obligatoria para todos: "${catFilter}".` : ''}
${focusNotes?.trim() ? `\nEnfoque solicitado: "${focusNotes.trim()}"` : ''}

Categorías permitidas: "free_weights", "machines", "bodyweight", "accessories", "resistance".
Devuelve EXCLUSIVAMENTE un array JSON válido en español (sin markdown, sin bloques \`\`\`):
[
  {
    "name": "<nombre estándar en español>",
    "category": "<una de las categorías permitidas>",
    "description": "<descripción concisa en 1-2 oraciones>"
  }
]`;

    const { text, model } = await callGemini(prompt, {
      responseMimeType: 'application/json',
      temperature: 0.4,
    });
    const parsed = parseGeminiJson<any>(text);
    const rawItems: any[] = Array.isArray(parsed) ? parsed : (parsed?.equipment || parsed?.suggestions || []);

    const seen = new Set<string>();
    const skippedDuplicates: string[] = [];
    const suggestions: { name: string; category: string; description: string }[] = [];

    for (const item of rawItems) {
      const name = String(item?.name || '').trim();
      if (name.length < 2) continue;
      const norm = normalizeExerciseName(name);
      if (existingNorm.has(norm) || seen.has(norm)) {
        skippedDuplicates.push(name);
        continue;
      }
      seen.add(norm);
      suggestions.push({
        name,
        category: catFilter || (VALID_EQUIP_CATEGORIES.has(item?.category) ? item.category : 'accessories'),
        description: String(item?.description || '').trim(),
      });
    }

    return {
      existingItems: existing,
      suggestions,
      skippedDuplicates,
      model,
    };
  }

  static async bulkCreateEquipment(
    items: { name: string; category: string; description?: string; isActive?: boolean }[],
    adminId?: number,
    adminEmail?: string
  ) {
    const { rows: existing } = await pool.query<{ name: string }>(
      'SELECT name FROM equipment WHERE deleted_at IS NULL;'
    );
    const existingNorm = new Set(existing.map((r) => normalizeExerciseName(r.name)));

    const created: any[] = [];
    const skipped: string[] = [];

    for (const item of items) {
      const name = String(item?.name || '').trim().slice(0, 100);
      if (name.length < 2) continue;
      const norm = normalizeExerciseName(name);
      if (existingNorm.has(norm)) {
        skipped.push(name);
        continue;
      }
      const category = VALID_EQUIP_CATEGORIES.has(item?.category) ? item.category : 'accessories';
      const { rows } = await pool.query(
        `INSERT INTO equipment (name, category, description, is_active)
         VALUES ($1, $2, $3, $4)
         ON CONFLICT (name) DO UPDATE SET deleted_at = NULL, is_active = TRUE, updated_at = NOW()
         RETURNING *;`,
        [name, category, item.description?.trim() || null, item.isActive !== false]
      );
      const row = rows[0];
      existingNorm.add(norm);
      created.push(row);
      await recordAuditLog({
        adminId,
        adminEmail,
        action: 'CREATE',
        entityType: 'equipment',
        entityId: row.id,
        newValues: { ...row, source: 'ai_bulk_suggest' },
      });
    }

    return { created, skipped };
  }

  // =========================================================================
  // RUTINAS DE ENTRENAMIENTO
  // =========================================================================

  static async autofillWorkout(
    name: string,
    options?: {
      mode?: 'all' | 'info' | 'exercises';
      description?: string;
      goal?: string;
      difficultyLevel?: string;
      category?: string;
      estimatedDurationMinutes?: number;
    }
  ) {
    const cleanName = name.trim();
    if (cleanName.length < 2) {
      throw { statusCode: 400, message: 'Ingresa al menos 2 caracteres en el nombre de la rutina.' };
    }

    const mode: 'all' | 'info' | 'exercises' =
      options?.mode === 'info' || options?.mode === 'exercises' ? options.mode : 'all';

    // Modo SOLO información de texto / metadatos (no toca ni consulta ejercicios)
    if (mode === 'info') {
      const prompt = `Eres un entrenador profesional experto en programación de rutinas.
Con base únicamente en el nombre de la rutina "${cleanName}", devuelve EXCLUSIVAMENTE un objeto JSON válido en español (sin markdown, sin bloques \`\`\`, sin texto adicional).

Devuelve exactamente estas claves:
{
  "description": "<descripción concisa de la rutina, enfoque y descanso en 2 oraciones>",
  "goal": <uno de: "hypertrophy", "strength", "fat_loss", "endurance", "mobility">,
  "difficultyLevel": <uno de: "beginner", "intermediate", "advanced">,
  "category": <uno de: "full_body", "upper_lower", "push_pull_legs", "strength", "cardio", "hiit", "core">,
  "estimatedDurationMinutes": <número entre 25 y 90>
}`;

      const { text, model } = await callGemini(prompt, {
        responseMimeType: 'application/json',
        temperature: 0.3,
      });
      const parsed = parseGeminiJson<any>(text);

      return {
        description: String(parsed?.description || '').trim(),
        goal: VALID_GOALS.has(parsed?.goal) ? parsed.goal : 'hypertrophy',
        difficultyLevel: VALID_DIFFICULTIES.has(parsed?.difficultyLevel) ? parsed.difficultyLevel : 'intermediate',
        category: VALID_ROUTINE_CATEGORIES.has(parsed?.category) ? parsed.category : 'upper_lower',
        estimatedDurationMinutes: Math.min(Math.max(Number(parsed?.estimatedDurationMinutes) || 45, 15), 180),
        mode: 'info' as const,
        source: `Google Gemini (${model})`,
        model,
      };
    }

    const { rows: exercises } = await pool.query<{
      id: number;
      name: string;
      name_en: string | null;
      demo_image_url: string | null;
      demo_video_url: string | null;
      muscle_name: string | null;
      difficulty_level: string;
    }>(
      `SELECT e.id, e.name, e.name_en, e.demo_image_url, e.demo_video_url, e.difficulty_level,
              (SELECT m.name FROM exercise_muscles em
               JOIN muscle_groups m ON em.muscle_group_id = m.id
               WHERE em.exercise_id = e.id AND em.is_primary = TRUE LIMIT 1) AS muscle_name
       FROM exercises e
       WHERE e.deleted_at IS NULL
       ORDER BY e.id ASC;`
    );

    if (exercises.length === 0) {
      throw { statusCode: 400, message: 'Primero debes tener ejercicios registrados en el catálogo.' };
    }

    const exerciseMap = new Map(exercises.map((e) => [e.id, e]));
    const catalogText = exercises
      .map((e) => `${e.id}: ${e.name}${e.name_en ? ` (${e.name_en})` : ''} [${e.muscle_name || 'General'}, ${e.difficulty_level}]`)
      .join('\n');

    const mapSelectedExercises = (rawList: unknown) => {
      const usedIds = new Set<number>();
      return (Array.isArray(rawList) ? rawList : [])
        .map((item: any) => {
          const id = Number(item?.exerciseId);
          if (!exerciseMap.has(id) || usedIds.has(id)) return null;
          usedIds.add(id);
          const ref = exerciseMap.get(id)!;
          return {
            exercise_id: id,
            exercise_name: ref.name,
            exercise_name_en: ref.name_en || undefined,
            demo_image_url: ref.demo_image_url || undefined,
            demo_video_url: ref.demo_video_url || undefined,
            sequence_order: usedIds.size,
            sets: Math.min(Math.max(Number(item?.sets) || 4, 1), 10),
            reps: Math.min(Math.max(Number(item?.reps) || 10, 1), 50),
            duration_seconds: 0,
            rest_seconds: Math.min(Math.max(Number(item?.restSeconds) || 60, 15), 300),
            recommended_weight_kg: Math.max(Number(item?.recommendedWeightKg) || 0, 0),
            specific_instructions: String(item?.specificInstructions || '').trim(),
          };
        })
        .filter(Boolean);
    };

    // Modo SOLO ejercicios sugeridos para la rutina
    if (mode === 'exercises') {
      const contextLines = [
        `Nombre de la rutina: "${cleanName}"`,
        options?.goal ? `Objetivo: ${options.goal}` : null,
        options?.difficultyLevel ? `Nivel: ${options.difficultyLevel}` : null,
        options?.category ? `Categoría: ${options.category}` : null,
        options?.estimatedDurationMinutes ? `Duración estimada: ${options.estimatedDurationMinutes} min` : null,
        options?.description?.trim() ? `Descripción: ${options.description.trim()}` : null,
      ]
        .filter(Boolean)
        .join('\n');

      const prompt = `Eres un entrenador profesional experto en programación de rutinas.
Selecciona los mejores ejercicios para la siguiente rutina usando EXCLUSIVAMENTE los IDs REALES del catálogo. Devuelve SOLO un objeto JSON válido en español (sin markdown, sin bloques \`\`\`, sin texto adicional).

${contextLines}

Ejercicios REALES disponibles en la base de datos (USA SOLO ESTOS IDs EXACTOS):
${catalogText}

Devuelve exactamente esta estructura JSON:
{
  "exercises": [
    {
      "exerciseId": <ID numérico REAL del catálogo anterior>,
      "sets": <entre 3 y 5>,
      "reps": <entre 6 y 15>,
      "restSeconds": <entre 45 y 120>,
      "recommendedWeightKg": <0 si es peso corporal o sugerencia realista>,
      "specificInstructions": "<nota breve opcional en español>"
    }
  ]
}
Selecciona entre 3 y 6 ejercicios coherentes con la rutina (no repitas exerciseId).`;

      const { text, model } = await callGemini(prompt, {
        responseMimeType: 'application/json',
        temperature: 0.3,
      });
      const parsed = parseGeminiJson<any>(text);

      return {
        exercises: mapSelectedExercises(parsed?.exercises),
        mode: 'exercises' as const,
        source: `Google Gemini (${model})`,
        model,
      };
    }

    const prompt = `Eres un entrenador profesional experto en programación de rutinas.
Con base únicamente en el nombre de la rutina "${cleanName}", devuelve EXCLUSIVAMENTE un objeto JSON válido en español (sin markdown, sin bloques \`\`\`, sin texto adicional).

Ejercicios REALES disponibles en la base de datos (USA SOLO ESTOS IDs EXACTOS):
${catalogText}

Devuelve exactamente estas claves:
{
  "description": "<descripción concisa de la rutina, enfoque y descanso en 2 oraciones>",
  "goal": <uno de: "hypertrophy", "strength", "fat_loss", "endurance", "mobility">,
  "difficultyLevel": <uno de: "beginner", "intermediate", "advanced">,
  "category": <uno de: "full_body", "upper_lower", "push_pull_legs", "strength", "cardio", "hiit", "core">,
  "estimatedDurationMinutes": <número entre 25 y 90>,
  "exercises": [
    {
      "exerciseId": <ID numérico REAL del catálogo anterior>,
      "sets": <entre 3 y 5>,
      "reps": <entre 6 y 15>,
      "restSeconds": <entre 45 y 120>,
      "recommendedWeightKg": <0 si es peso corporal o sugerencia realista>,
      "specificInstructions": "<nota breve opcional en español>"
    }
  ]
}
Selecciona entre 3 y 6 ejercicios coherentes con "${cleanName}" (no repitas exerciseId).`;

    const { text, model } = await callGemini(prompt, {
      responseMimeType: 'application/json',
      temperature: 0.3,
    });
    const parsed = parseGeminiJson<any>(text);

    return {
      description: String(parsed?.description || '').trim(),
      goal: VALID_GOALS.has(parsed?.goal) ? parsed.goal : 'hypertrophy',
      difficultyLevel: VALID_DIFFICULTIES.has(parsed?.difficultyLevel) ? parsed.difficultyLevel : 'intermediate',
      category: VALID_ROUTINE_CATEGORIES.has(parsed?.category) ? parsed.category : 'upper_lower',
      estimatedDurationMinutes: Math.min(Math.max(Number(parsed?.estimatedDurationMinutes) || 45, 15), 180),
      exercises: mapSelectedExercises(parsed?.exercises),
      mode: 'all' as const,
      source: `Google Gemini (${model})`,
      model,
    };
  }

  static async suggestWorkouts(
    count = 1,
    difficultyLevel?: string | null,
    focusNotes?: string | null,
    options?: {
      muscleGroupIds?: number[];
      existingExercisesCount?: number | null;
      newExercisesCount?: number | null;
    }
  ) {
    const safeCount = Math.min(Math.max(Number(count) || 1, 1), 8);
    const diffFilter = difficultyLevel && VALID_DIFFICULTIES.has(difficultyLevel) ? difficultyLevel : null;
    const hasExistingLimit =
      options?.existingExercisesCount !== undefined && options?.existingExercisesCount !== null;
    const hasNewLimit =
      options?.newExercisesCount !== undefined && options?.newExercisesCount !== null;
    const targetExistingCount = hasExistingLimit
      ? Math.min(Math.max(Math.round(Number(options?.existingExercisesCount) || 0), 0), 10)
      : null;
    const targetNewCount = hasNewLimit
      ? Math.min(Math.max(Math.round(Number(options?.newExercisesCount) || 0), 0), 8)
      : null;

    const [existingRes, exercisesRes, musclesRes, equipmentRes] = await Promise.all([
      pool.query<{ id: number; name: string; difficulty_level: string; goal: string }>(
        'SELECT id, name, difficulty_level, goal FROM workout_routines WHERE deleted_at IS NULL AND owner_user_id IS NULL ORDER BY name ASC;'
      ),
      pool.query<{
        id: number;
        name: string;
        name_en: string | null;
        demo_image_url: string | null;
        demo_video_url: string | null;
        muscle_id: number | null;
        muscle_name: string | null;
        difficulty_level: string;
      }>(
        `SELECT e.id, e.name, e.name_en, e.demo_image_url, e.demo_video_url, e.difficulty_level,
                (SELECT m.id FROM exercise_muscles em
                 JOIN muscle_groups m ON em.muscle_group_id = m.id
                 WHERE em.exercise_id = e.id AND em.is_primary = TRUE LIMIT 1) AS muscle_id,
                (SELECT m.name FROM exercise_muscles em
                 JOIN muscle_groups m ON em.muscle_group_id = m.id
                 WHERE em.exercise_id = e.id AND em.is_primary = TRUE LIMIT 1) AS muscle_name
         FROM exercises e
         WHERE e.deleted_at IS NULL
         ORDER BY e.id ASC;`
      ),
      pool.query<{ id: number; name: string }>('SELECT id, name FROM muscle_groups WHERE deleted_at IS NULL ORDER BY id ASC;'),
      pool.query<{ id: number; name: string }>('SELECT id, name FROM equipment WHERE deleted_at IS NULL ORDER BY id ASC;'),
    ]);

    const existing = existingRes.rows;
    const exercises = exercisesRes.rows;
    const musclesCatalog = musclesRes.rows;
    const equipmentCatalog = equipmentRes.rows;

    const existingNorm = new Set(existing.map((r) => normalizeExerciseName(r.name)));
    const exerciseMap = new Map(exercises.map((e) => [e.id, e]));
    const existingExByNorm = new Map(exercises.map((e) => [normalizeExerciseName(e.name), e]));
    const validMuscleIds = new Set(musclesCatalog.map((m) => m.id));
    const validEquipIds = new Set(equipmentCatalog.map((e) => e.id));

    const requestedMuscleIds = Array.isArray(options?.muscleGroupIds)
      ? Array.from(
          new Set(
            options!.muscleGroupIds
              .map((v) => Number(v))
              .filter((n) => Number.isInteger(n) && validMuscleIds.has(n))
          )
        )
      : [];
    const selectedMuscleNames = musclesCatalog
      .filter((m) => requestedMuscleIds.includes(m.id))
      .map((m) => `${m.id}: ${m.name}`);

    // Priorizar arriba los ejercicios existentes que coincidan con los músculos elegidos
    const sortedExercises =
      requestedMuscleIds.length > 0
        ? [...exercises].sort((a, b) => {
            const aMatch = a.muscle_id && requestedMuscleIds.includes(a.muscle_id) ? 0 : 1;
            const bMatch = b.muscle_id && requestedMuscleIds.includes(b.muscle_id) ? 0 : 1;
            return aMatch - bMatch || a.id - b.id;
          })
        : exercises;

    const catalogText = sortedExercises.length > 0
      ? sortedExercises.map((e) => `${e.id}: ${e.name} [${e.muscle_name || 'General'}, ${e.difficulty_level}]`).join('\n')
      : '(Ningún ejercicio registrado aún)';
    const musclesText = musclesCatalog.map((m) => `${m.id}: ${m.name}`).join(', ');
    const equipText = equipmentCatalog.map((e) => `${e.id}: ${e.name}`).join(', ');

    const compositionRules: string[] = [];
    if (selectedMuscleNames.length > 0) {
      compositionRules.push(
        `MÚSCULOS OBJETIVO OBLIGATORIOS (todas las rutinas y ejercicios deben enfocarse principalmente en estos grupos musculares): [${selectedMuscleNames.join(', ')}].`
      );
    }
    if (targetExistingCount !== null && targetNewCount !== null) {
      const totalPerRoutine = targetExistingCount + targetNewCount;
      compositionRules.push(
        `COMPOSICIÓN OBLIGATORIA POR CADA RUTINA (total ${totalPerRoutine} ejercicios, SIN repetir ninguno):`,
        `- EXACTAMENTE ${targetExistingCount} ejercicio(s) YA EXISTENTE(S) de la lista de arriba (con su "exerciseId" numérico real y "newExercise": null).`,
        `- EXACTAMENTE ${targetNewCount} ejercicio(s) NUEVO(S) que NO existan en la lista de arriba (con "exerciseId": null y el objeto "newExercise" completo con análisis técnico, pasos, seguridad e implementos).`
      );
      if (targetExistingCount === 0) {
        compositionRules.push(`NO incluyas ningún ejercicio existente; todos deben ser nuevos ("newExercise").`);
      }
      if (targetNewCount === 0) {
        compositionRules.push(`NO crees ningún ejercicio nuevo; usa exclusivamente ejercicios existentes con su "exerciseId" real.`);
      }
    } else {
      compositionRules.push(
        `Incluye entre 4 y 6 ejercicios por rutina. Prioriza usar ejercicios existentes cuando encajen, y agrega "newExercise" completos para los que falten.`
      );
    }

    const prompt = `Eres un entrenador profesional experto en diseño de rutinas de gimnasio.
Sugiere EXACTAMENTE ${safeCount} rutinas de entrenamiento NUEVAS y completas.
${compositionRules.join('\n')}

PROHIBIDO REPETIR O PARAFRASEAR las rutinas ya existentes:
${existing.length > 0 ? existing.map((r) => `- ${r.name}`).join('\n') : '(Ninguna aún)'}
${diffFilter ? `\nDificultad obligatoria para todas: "${diffFilter}".` : ''}
${focusNotes?.trim() ? `\nEnfoque solicitado: "${focusNotes.trim()}"` : ''}

Ejercicios YA EXISTENTES en la base de datos:
${catalogText}

Grupos musculares disponibles (usa SOLO estos IDs exactos para ejercicios nuevos):
[${musclesText}]

Implementos disponibles (usa IDs en equipmentIds si existen, o descríbelos en newEquipment si faltan):
[${equipText}]

Devuelve EXCLUSIVAMENTE un array JSON válido en español (sin markdown, sin bloques \`\`\`):
[
  {
    "name": "<nombre atractivo y claro en español>",
    "description": "<descripción concisa en 1-2 oraciones>",
    "goal": <"hypertrophy" | "strength" | "fat_loss" | "endurance" | "mobility">,
    "difficultyLevel": <"beginner" | "intermediate" | "advanced">,
    "category": <"full_body" | "upper_lower" | "push_pull_legs" | "strength" | "cardio" | "hiit" | "core">,
    "estimatedDurationMinutes": <entre 25 y 90>,
    "exercises": [
      {
        "exerciseId": <ID numérico REAL si ya existe en la lista de arriba, o null si es NUEVO>,
        "sets": <entre 3 y 5>,
        "reps": <entre 6 y 15>,
        "restSeconds": <entre 45 y 120>,
        "recommendedWeightKg": <número >= 0>,
        "specificInstructions": "<nota breve opcional>",
        "newExercise": <null si usaste un exerciseId existente; si es un ejercicio NUEVO: {
          "name": "<nombre claro en español>",
          "nameEn": "<nombre estándar en inglés estilo título>",
          "primaryMuscleGroupId": <ID numérico REAL del grupo muscular principal>,
          "secondaryMuscleGroupIds": [<IDs secundarios, sin repetir el principal, máx 3>],
          "equipmentIds": [<IDs existentes; [] si es peso corporal o si va en newEquipment>],
          "newEquipment": [{"name": "<implemento nuevo si no existe>", "category": "<free_weights|machines|bodyweight|accessories|resistance>", "description": "<1 oración>"}],
          "difficultyLevel": <"beginner" | "intermediate" | "advanced">,
          "exerciseType": <"strength" | "cardio" | "flexibility" | "hiit" | "plyometric">,
          "description": "<descripción técnica concisa en 1-2 oraciones>",
          "executionInstructions": "<pasos numerados: 1. ...\\n2. ...\\n3. ...>",
          "safetyRecommendations": "<tips de seguridad con viñetas: • ...\\n• ...>"
        }>
      }
    ]
  }
]`;

    const { text, model } = await callGemini(prompt, {
      responseMimeType: 'application/json',
      temperature: 0.45,
    });
    const parsed = parseGeminiJson<any>(text);
    const rawItems: any[] = Array.isArray(parsed) ? parsed : (parsed?.routines || parsed?.suggestions || []);

    const validTypes = new Set(['strength', 'cardio', 'flexibility', 'hiit', 'plyometric']);
    const seen = new Set<string>();
    const skippedDuplicates: string[] = [];
    const suggestions: any[] = [];

    for (const item of rawItems) {
      const name = String(item?.name || '').trim();
      if (name.length < 2) continue;
      const norm = normalizeExerciseName(name);
      if (existingNorm.has(norm) || seen.has(norm)) {
        skippedDuplicates.push(name);
        continue;
      }

      const usedIds = new Set<number>();
      const usedNewNorms = new Set<string>();
      const routineExercises: any[] = [];
      let addedExisting = 0;
      let addedNew = 0;

      for (const ex of Array.isArray(item?.exercises) ? item.exercises : []) {
        const rawId = Number(ex?.exerciseId);
        if (Number.isInteger(rawId) && rawId > 0 && exerciseMap.has(rawId)) {
          if (targetExistingCount !== null && addedExisting >= targetExistingCount) continue;
          if (usedIds.has(rawId)) continue;
          usedIds.add(rawId);
          addedExisting += 1;
          const ref = exerciseMap.get(rawId)!;
          routineExercises.push({
            exerciseId: rawId,
            exerciseName: ref.name,
            exerciseNameEn: ref.name_en || undefined,
            demoImageUrl: ref.demo_image_url || undefined,
            demoVideoUrl: ref.demo_video_url || undefined,
            isNew: false,
            sequenceOrder: routineExercises.length + 1,
            sets: Math.min(Math.max(Number(ex?.sets) || 4, 1), 10),
            reps: Math.min(Math.max(Number(ex?.reps) || 10, 1), 50),
            durationSeconds: 0,
            restSeconds: Math.min(Math.max(Number(ex?.restSeconds) || 60, 15), 300),
            recommendedWeightKg: Math.max(Number(ex?.recommendedWeightKg) || 0, 0),
            specificInstructions: String(ex?.specificInstructions || '').trim(),
            newExercise: null,
          });
          continue;
        }

        // Ejercicio nuevo propuesto por IA
        const ne = ex?.newExercise;
        const neName = String(ne?.name || ex?.exerciseName || '').trim();
        if (neName.length < 2) continue;
        const neNorm = normalizeExerciseName(neName);

        // Si en realidad ya existía por nombre en la BD, enlazarlo directamente
        const matchedExisting = existingExByNorm.get(neNorm);
        if (matchedExisting) {
          if (targetExistingCount !== null && addedExisting >= targetExistingCount) continue;
          if (usedIds.has(matchedExisting.id)) continue;
          usedIds.add(matchedExisting.id);
          addedExisting += 1;
          routineExercises.push({
            exerciseId: matchedExisting.id,
            exerciseName: matchedExisting.name,
            exerciseNameEn: matchedExisting.name_en || undefined,
            demoImageUrl: matchedExisting.demo_image_url || undefined,
            demoVideoUrl: matchedExisting.demo_video_url || undefined,
            isNew: false,
            sequenceOrder: routineExercises.length + 1,
            sets: Math.min(Math.max(Number(ex?.sets) || 4, 1), 10),
            reps: Math.min(Math.max(Number(ex?.reps) || 10, 1), 50),
            durationSeconds: 0,
            restSeconds: Math.min(Math.max(Number(ex?.restSeconds) || 60, 15), 300),
            recommendedWeightKg: Math.max(Number(ex?.recommendedWeightKg) || 0, 0),
            specificInstructions: String(ex?.specificInstructions || '').trim(),
            newExercise: null,
          });
          continue;
        }

        if (targetNewCount !== null && addedNew >= targetNewCount) continue;
        if (usedNewNorms.has(neNorm)) continue;
        usedNewNorms.add(neNorm);
        addedNew += 1;

        const primaryId = Number(ne?.primaryMuscleGroupId);
        const resolvedPrimaryId = validMuscleIds.has(primaryId)
          ? primaryId
          : (musclesCatalog[0]?.id || 0);

        routineExercises.push({
          exerciseId: null,
          exerciseName: neName,
          isNew: true,
          sequenceOrder: routineExercises.length + 1,
          sets: Math.min(Math.max(Number(ex?.sets) || 4, 1), 10),
          reps: Math.min(Math.max(Number(ex?.reps) || 10, 1), 50),
          durationSeconds: 0,
          restSeconds: Math.min(Math.max(Number(ex?.restSeconds) || 60, 15), 300),
          recommendedWeightKg: Math.max(Number(ex?.recommendedWeightKg) || 0, 0),
          specificInstructions: String(ex?.specificInstructions || '').trim(),
          newExercise: {
            name: neName,
            nameEn: String(ne?.nameEn || '').trim().slice(0, 160),
            primaryMuscleGroupId: resolvedPrimaryId,
            secondaryMuscleGroupIds: Array.isArray(ne?.secondaryMuscleGroupIds)
              ? Array.from(new Set(ne.secondaryMuscleGroupIds.map(Number).filter((id: number) => validMuscleIds.has(id) && id !== resolvedPrimaryId))).slice(0, 3)
              : [],
            equipmentIds: Array.isArray(ne?.equipmentIds)
              ? Array.from(new Set(ne.equipmentIds.map(Number).filter((id: number) => validEquipIds.has(id))))
              : [],
            newEquipment: Array.isArray(ne?.newEquipment) ? ne.newEquipment : [],
            difficultyLevel: VALID_DIFFICULTIES.has(ne?.difficultyLevel) ? ne.difficultyLevel : (diffFilter || 'intermediate'),
            exerciseType: validTypes.has(ne?.exerciseType) ? ne.exerciseType : 'strength',
            description: String(ne?.description || '').trim(),
            executionInstructions: String(ne?.executionInstructions || '').trim(),
            safetyRecommendations: String(ne?.safetyRecommendations || '').trim(),
          },
        });
      }

      if (routineExercises.length === 0) continue;
      seen.add(norm);

      suggestions.push({
        name,
        description: String(item?.description || '').trim(),
        goal: VALID_GOALS.has(item?.goal) ? item.goal : 'hypertrophy',
        difficultyLevel: diffFilter || (VALID_DIFFICULTIES.has(item?.difficultyLevel) ? item.difficultyLevel : 'intermediate'),
        category: VALID_ROUTINE_CATEGORIES.has(item?.category) ? item.category : 'upper_lower',
        estimatedDurationMinutes: Math.min(Math.max(Number(item?.estimatedDurationMinutes) || 45, 15), 180),
        newExercisesCount: routineExercises.filter((e) => e.isNew).length,
        exercises: routineExercises,
      });
    }

    return {
      existingItems: existing,
      suggestions,
      skippedDuplicates,
      model,
    };
  }

  static async bulkCreateWorkouts(items: any[], adminId?: number, adminEmail?: string) {
    const [existingRoutinesRes, existingExercisesRes, musclesRes, equipmentRes] = await Promise.all([
      pool.query<{ name: string }>(
        'SELECT name FROM workout_routines WHERE deleted_at IS NULL AND owner_user_id IS NULL;'
      ),
      pool.query<{ id: number; name: string }>(
        'SELECT id, name FROM exercises WHERE deleted_at IS NULL;'
      ),
      pool.query<{ id: number }>('SELECT id FROM muscle_groups WHERE deleted_at IS NULL ORDER BY id ASC;'),
      pool.query<{ id: number }>('SELECT id FROM equipment WHERE deleted_at IS NULL ORDER BY id ASC;'),
    ]);

    const existingNorm = new Set(existingRoutinesRes.rows.map((r) => normalizeExerciseName(r.name)));
    const exById = new Set(existingExercisesRes.rows.map((e) => Number(e.id)));
    const exByNorm = new Map(existingExercisesRes.rows.map((e) => [normalizeExerciseName(e.name), Number(e.id)]));
    const validMuscleIds = new Set(musclesRes.rows.map((m) => Number(m.id)));
    const validEquipIds = new Set(equipmentRes.rows.map((e) => Number(e.id)));
    const fallbackMuscleId = musclesRes.rows[0]?.id ? Number(musclesRes.rows[0].id) : 1;
    const validTypes = new Set(['strength', 'cardio', 'flexibility', 'hiit', 'plyometric']);

    const equipCache = await createEquipmentCache();
    const created: any[] = [];
    const createdExercises: { id: number; name: string }[] = [];
    const skipped: string[] = [];

    for (const item of items) {
      const name = String(item?.name || '').trim();
      if (name.length < 2) continue;
      const norm = normalizeExerciseName(name);
      if (existingNorm.has(norm)) {
        skipped.push(name);
        continue;
      }

      const resolvedRoutineExercises: any[] = [];
      const seenExIds = new Set<number>();

      for (const ex of Array.isArray(item?.exercises) ? item.exercises : []) {
        let exerciseId = Number(ex?.exerciseId);
        const validExisting = Number.isInteger(exerciseId) && exerciseId > 0 && exById.has(exerciseId);

        if (!validExisting) {
          const ne = ex?.newExercise || {};
          const exName = String(ne?.name || ex?.exerciseName || '').trim();
          if (exName.length < 2) continue;
          const exNorm = normalizeExerciseName(exName);

          const alreadyId = exByNorm.get(exNorm);
          if (alreadyId) {
            exerciseId = alreadyId;
          } else {
            // Si falta información esencial, enriquecer automáticamente con Gemini antes de guardar
            let info: any = ne;
            if (!ne?.executionInstructions || !ne?.description || !ne?.primaryMuscleGroupId) {
              try {
                const enriched = await ExerciseAutofillService.autofill(
                  { name: exName, primaryMuscleGroupId: Number(ne?.primaryMuscleGroupId) || null },
                  adminId,
                  adminEmail
                );
                info = {
                  ...ne,
                  name: exName,
                  nameEn: ne?.nameEn || enriched.nameEn || '',
                  primaryMuscleGroupId: enriched.primaryMuscleGroupId,
                  secondaryMuscleGroupIds: ne?.secondaryMuscleGroupIds?.length ? ne.secondaryMuscleGroupIds : enriched.secondaryMuscleGroupIds,
                  equipmentIds: Array.from(new Set([...(ne?.equipmentIds || []), ...(enriched.equipmentIds || [])])),
                  difficultyLevel: enriched.difficultyLevel,
                  exerciseType: enriched.exerciseType,
                  description: ne?.description || enriched.description,
                  executionInstructions: ne?.executionInstructions || enriched.executionInstructions,
                  safetyRecommendations: ne?.safetyRecommendations || enriched.safetyRecommendations,
                };
              } catch {
                // Continuar con los campos provistos por suggestWorkouts si fallara el enriquecimiento
              }
            }

            const ensuredEquip = await equipCache.ensure(info?.newEquipment, adminId, adminEmail);
            const rawPrimary = Number(info?.primaryMuscleGroupId);
            const primaryMuscleGroupId = validMuscleIds.has(rawPrimary) ? rawPrimary : fallbackMuscleId;
            const secondaryIds: number[] = Array.isArray(info?.secondaryMuscleGroupIds)
              ? (Array.from(
                new Set(
                  info.secondaryMuscleGroupIds
                    .map(Number)
                    .filter((id: number) => validMuscleIds.has(id) && id !== primaryMuscleGroupId)
                )
              ).slice(0, 3) as number[])
              : [];
            const equipIds: number[] = Array.from(
              new Set([
                ...(Array.isArray(info?.equipmentIds)
                  ? info.equipmentIds.map(Number).filter((id: number) => validEquipIds.has(id))
                  : []),
                ...ensuredEquip.ids,
              ])
            );

            const difficulty = VALID_DIFFICULTIES.has(info?.difficultyLevel) ? info.difficultyLevel : 'intermediate';
            const exType = validTypes.has(info?.exerciseType) ? info.exerciseType : 'strength';

            const insEx = await pool.query(
              `INSERT INTO exercises (
                 name, name_en, description, execution_instructions, difficulty_level,
                 exercise_type, safety_recommendations, publication_status, is_active
               ) VALUES ($1, $2, $3, $4, $5, $6, $7, 'published', TRUE)
               RETURNING id, name;`,
              [
                exName.slice(0, 150),
                String(info?.nameEn || '').trim().slice(0, 160) || null,
                String(info?.description || '').trim() || null,
                String(info?.executionInstructions || '').trim() || null,
                difficulty,
                exType,
                String(info?.safetyRecommendations || '').trim() || null,
              ]
            );
            exerciseId = Number(insEx.rows[0].id);

            await pool.query(
              'INSERT INTO exercise_muscles (exercise_id, muscle_group_id, is_primary) VALUES ($1, $2, TRUE);',
              [exerciseId, primaryMuscleGroupId]
            );
            for (const smId of secondaryIds) {
              await pool.query(
                'INSERT INTO exercise_muscles (exercise_id, muscle_group_id, is_primary) VALUES ($1, $2, FALSE) ON CONFLICT DO NOTHING;',
                [exerciseId, smId]
              );
            }
            for (const eqId of equipIds) {
              await pool.query(
                'INSERT INTO exercise_equipment (exercise_id, equipment_id) VALUES ($1, $2) ON CONFLICT DO NOTHING;',
                [exerciseId, eqId]
              );
            }

            await recordAuditLog({
              adminId,
              adminEmail,
              action: 'CREATE',
              entityType: 'exercises',
              entityId: exerciseId,
              newValues: { name: exName, source: 'ai_routine_auto_created' },
            });

            exById.add(exerciseId);
            exByNorm.set(exNorm, exerciseId);
            createdExercises.push({ id: exerciseId, name: exName });
          }
        }

        if (seenExIds.has(exerciseId)) continue;
        seenExIds.add(exerciseId);
        resolvedRoutineExercises.push({
          exerciseId,
          sequenceOrder: resolvedRoutineExercises.length + 1,
          sets: Math.max(1, Number(ex?.sets) || 4),
          reps: Math.max(1, Number(ex?.reps) || 10),
          durationSeconds: 0,
          restSeconds: Math.max(0, Number(ex?.restSeconds) || 60),
          recommendedWeightKg: Math.max(0, Number(ex?.recommendedWeightKg) || 0),
          specificInstructions: String(ex?.specificInstructions || '').trim(),
        });
      }

      if (resolvedRoutineExercises.length === 0) {
        skipped.push(name);
        continue;
      }

      const r = await WorkoutsService.create(
        {
          name,
          description: item.description || '',
          coverImageUrl: '',
          goal: VALID_GOALS.has(item.goal) ? item.goal : 'hypertrophy',
          difficultyLevel: VALID_DIFFICULTIES.has(item.difficultyLevel) ? item.difficultyLevel : 'intermediate',
          category: VALID_ROUTINE_CATEGORIES.has(item.category) ? item.category : 'upper_lower',
          estimatedDurationMinutes: Math.min(Math.max(Number(item.estimatedDurationMinutes) || 45, 15), 180),
          publicationStatus: 'published',
          isActive: true,
          exercises: resolvedRoutineExercises,
        },
        adminId,
        adminEmail
      );
      existingNorm.add(norm);
      created.push(r);
    }

    if (createdExercises.length > 0) syncManager.bumpExercises();
    if (created.length > 0) syncManager.bumpRoutines();

    return {
      created,
      createdExercises,
      createdEquipment: equipCache.createdEquipment,
      skipped,
    };
  }
}
