import { pool, withTransaction } from '../../database/pool';
import { PaginationMeta } from '../../utils/response';
import { recordAuditLog } from '../../utils/logger';
import { syncManager } from '../../utils/syncManager';
import { PlansService } from '../plans/plans.service';
import { TvService } from '../tv/tv.routes';

export interface WorkoutFilterOptions {
  search?: string;
  difficultyLevel?: string;
  category?: string;
  publicationStatus?: string;
  goal?: string;
  isActive?: boolean;
  page?: number;
  limit?: number;
}

export interface RoutineExerciseItem {
  exerciseId: number;
  sequenceOrder: number;
  sets: number;
  reps: number;
  durationSeconds?: number;
  restSeconds: number;
  recommendedWeightKg?: number;
  specificInstructions?: string;
}

export interface CreateWorkoutDto {
  name: string;
  description?: string;
  coverImageUrl?: string;
  goal: string;
  difficultyLevel: 'beginner' | 'intermediate' | 'advanced';
  category: string;
  estimatedDurationMinutes: number;
  publicationStatus?: 'draft' | 'published' | 'archived';
  isActive?: boolean;
  exercises: RoutineExerciseItem[];
}

export class WorkoutsService {
  static async list(options: WorkoutFilterOptions) {
    const page = Math.max(1, options.page || 1);
    const limit = Math.min(100, Math.max(1, options.limit || 10));
    const offset = (page - 1) * limit;

    const conditions: string[] = ['wr.deleted_at IS NULL', 'wr.owner_user_id IS NULL'];
    const params: any[] = [];

    if (options.search) {
      params.push(`%${options.search.trim().toLowerCase()}%`);
      conditions.push(`(LOWER(wr.name) LIKE $${params.length} OR LOWER(wr.description) LIKE $${params.length})`);
    }

    if (options.difficultyLevel) {
      params.push(options.difficultyLevel);
      conditions.push(`wr.difficulty_level = $${params.length}`);
    }

    if (options.category) {
      params.push(options.category);
      conditions.push(`wr.category = $${params.length}`);
    }

    if (options.publicationStatus) {
      params.push(options.publicationStatus);
      conditions.push(`wr.publication_status = $${params.length}`);
    }

    if (options.goal) {
      params.push(options.goal);
      conditions.push(`wr.goal = $${params.length}`);
    }

    if (options.isActive !== undefined) {
      params.push(options.isActive);
      conditions.push(`wr.is_active = $${params.length}`);
    }

    const whereClause = `WHERE ${conditions.join(' AND ')}`;

    const countQuery = `SELECT COUNT(*)::int as total FROM workout_routines wr ${whereClause};`;
    const { rows: countRows } = await pool.query(countQuery, params);
    const total = countRows[0].total;

    const query = `
      SELECT wr.id, wr.name, wr.description, wr.cover_image_url, wr.goal,
             wr.difficulty_level, wr.category, wr.estimated_duration_minutes,
             wr.publication_status, wr.version, wr.is_active, wr.created_at, wr.updated_at,
             (SELECT COUNT(*)::int FROM routine_exercises re WHERE re.routine_id = wr.id) as exercises_count,
             COALESCE((
               SELECT json_agg(
                 json_build_object(
                   'id', re.id,
                   'sequence_order', re.sequence_order,
                   'sets', re.sets,
                   'reps', re.reps,
                   'duration_seconds', re.duration_seconds,
                   'rest_seconds', re.rest_seconds,
                   'recommended_weight_kg', re.recommended_weight_kg,
                   'specific_instructions', re.specific_instructions,
                   'exercise_id', e.id,
                   'exercise_name', e.name,
                   'exercise_name_en', e.name_en,
                   'difficulty_level', e.difficulty_level,
                   'exercise_type', e.exercise_type,
                   'demo_image_url', e.demo_image_url,
                   'demo_video_url', e.demo_video_url,
                   'execution_instructions', e.execution_instructions,
                   'safety_recommendations', e.safety_recommendations,
                   'equipment_names', COALESCE((
                     SELECT json_agg(eq.name ORDER BY eq.name ASC)
                     FROM exercise_equipment ee
                     JOIN equipment eq ON ee.equipment_id = eq.id
                     WHERE ee.exercise_id = e.id AND eq.deleted_at IS NULL
                   ), '[]'::json)
                 ) ORDER BY re.sequence_order ASC
               )
               FROM routine_exercises re
               JOIN exercises e ON re.exercise_id = e.id
               WHERE re.routine_id = wr.id
             ), '[]'::json) as exercises
      FROM workout_routines wr
      ${whereClause}
      ORDER BY wr.created_at DESC
      LIMIT $${params.length + 1} OFFSET $${params.length + 2};
    `;

    const { rows } = await pool.query(query, [...params, limit, offset]);

    const pagination: PaginationMeta = {
      page,
      limit,
      total,
      totalPages: Math.ceil(total / limit),
    };

    return { routines: rows, pagination };
  }

  static async getById(id: number) {
    const routineQuery = `
      SELECT wr.*
      FROM workout_routines wr
      WHERE wr.id = $1 AND wr.deleted_at IS NULL;
    `;
    const { rows: routineRows } = await pool.query(routineQuery, [id]);
    if (routineRows.length === 0) {
      throw { statusCode: 404, message: 'Rutina no encontrada.' };
    }

    const exercisesQuery = `
      SELECT re.id, re.sequence_order, re.sets, re.reps, re.duration_seconds,
             re.rest_seconds, re.recommended_weight_kg, re.specific_instructions,
             e.id as exercise_id, e.name as exercise_name, e.name_en as exercise_name_en, e.difficulty_level,
             e.exercise_type, e.demo_image_url, e.demo_video_url,
             e.execution_instructions, e.safety_recommendations,
             COALESCE((
               SELECT json_agg(eq.name ORDER BY eq.name ASC)
               FROM exercise_equipment ee
               JOIN equipment eq ON ee.equipment_id = eq.id
               WHERE ee.exercise_id = e.id AND eq.deleted_at IS NULL
             ), '[]'::json) as equipment_names
      FROM routine_exercises re
      JOIN exercises e ON re.exercise_id = e.id
      WHERE re.routine_id = $1
      ORDER BY re.sequence_order ASC;
    `;
    const { rows: exerciseRows } = await pool.query(exercisesQuery, [id]);

    return {
      ...routineRows[0],
      exercises: exerciseRows,
    };
  }

  static async create(dto: CreateWorkoutDto, adminId?: number, adminEmail?: string) {
    return await withTransaction(async (client) => {
      const insertQuery = `
        INSERT INTO workout_routines (
          name, description, cover_image_url, goal, difficulty_level,
          category, estimated_duration_minutes, publication_status, version, is_active
        ) VALUES ($1, $2, $3, $4, $5, $6, $7, $8, 1, $9)
        RETURNING *;
      `;
      const values = [
        dto.name.trim(),
        dto.description || null,
        dto.coverImageUrl || null,
        dto.goal,
        dto.difficultyLevel,
        dto.category,
        dto.estimatedDurationMinutes,
        dto.publicationStatus || 'published',
        dto.isActive !== undefined ? dto.isActive : true,
      ];

      const { rows } = await client.query(insertQuery, values);
      const createdRoutine = rows[0];
      const routineId = createdRoutine.id;

      if (dto.exercises && dto.exercises.length > 0) {
        const seenIds = new Set<number>();
        for (const item of dto.exercises) {
          const exId = Number(item.exerciseId);
          if (seenIds.has(exId)) {
            throw { statusCode: 400, message: 'No se permiten ejercicios repetidos dentro de la misma rutina.' };
          }
          seenIds.add(exId);
        }
        for (let i = 0; i < dto.exercises.length; i++) {
          const item = dto.exercises[i];
          await client.query(
            `INSERT INTO routine_exercises (
              routine_id, exercise_id, sequence_order, sets, reps, duration_seconds, rest_seconds, recommended_weight_kg, specific_instructions
            ) VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9);`,
            [
              routineId,
              item.exerciseId,
              item.sequenceOrder || i + 1,
              item.sets || 3,
              item.reps || 10,
              item.durationSeconds || 0,
              item.restSeconds || 60,
              item.recommendedWeightKg || null,
              item.specificInstructions || null,
            ]
          );
        }
      }

      await recordAuditLog({
        adminId,
        adminEmail,
        action: 'CREATE',
        entityType: 'workout_routines',
        entityId: routineId,
        newValues: dto,
      });

      syncManager.bumpRoutines();
      return createdRoutine;
    });
  }

  static async update(id: number, dto: Partial<CreateWorkoutDto>, adminId?: number, adminEmail?: string) {
    const existing = await this.getById(id);

    return await withTransaction(async (client) => {
      // Incrementar versión si ya estaba publicada para asegurar versionado
      const newVersion = existing.publication_status === 'published' ? existing.version + 1 : existing.version;

      const updateQuery = `
        UPDATE workout_routines
        SET name = COALESCE($1, name),
            description = COALESCE($2, description),
            cover_image_url = COALESCE($3, cover_image_url),
            goal = COALESCE($4, goal),
            difficulty_level = COALESCE($5, difficulty_level),
            category = COALESCE($6, category),
            estimated_duration_minutes = COALESCE($7, estimated_duration_minutes),
            publication_status = COALESCE($8, publication_status),
            is_active = COALESCE($9, is_active),
            version = $10
        WHERE id = $11 AND deleted_at IS NULL
        RETURNING *;
      `;
      const values = [
        dto.name ? dto.name.trim() : null,
        dto.description,
        dto.coverImageUrl,
        dto.goal,
        dto.difficultyLevel,
        dto.category,
        dto.estimatedDurationMinutes,
        dto.publicationStatus,
        dto.isActive,
        newVersion,
        id,
      ];

      const { rows } = await client.query(updateQuery, values);
      const updatedRoutine = rows[0];

      if (dto.exercises !== undefined) {
        const seenIds = new Set<number>();
        for (const item of dto.exercises) {
          const exId = Number(item.exerciseId);
          if (seenIds.has(exId)) {
            throw { statusCode: 400, message: 'No se permiten ejercicios repetidos dentro de la misma rutina.' };
          }
          seenIds.add(exId);
        }
        await client.query('DELETE FROM routine_exercises WHERE routine_id = $1;', [id]);
        for (let i = 0; i < dto.exercises.length; i++) {
          const item = dto.exercises[i];
          await client.query(
            `INSERT INTO routine_exercises (
              routine_id, exercise_id, sequence_order, sets, reps, duration_seconds, rest_seconds, recommended_weight_kg, specific_instructions
            ) VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9);`,
            [
              id,
              item.exerciseId,
              item.sequenceOrder || i + 1,
              item.sets || 3,
              item.reps || 10,
              item.durationSeconds || 0,
              item.restSeconds || 60,
              item.recommendedWeightKg || null,
              item.specificInstructions || null,
            ]
          );
        }
      }

      await recordAuditLog({
        adminId,
        adminEmail,
        action: 'UPDATE',
        entityType: 'workout_routines',
        entityId: id,
        oldValues: existing,
        newValues: { ...dto, version: newVersion },
      });

      syncManager.bumpRoutines();
      return updatedRoutine;
    });
  }

  static async setPublicationStatus(id: number, status: 'draft' | 'published' | 'archived', adminId?: number, adminEmail?: string) {
    const existing = await this.getById(id);
    const { rows } = await pool.query(
      'UPDATE workout_routines SET publication_status = $1 WHERE id = $2 AND deleted_at IS NULL RETURNING id, name, publication_status, version;',
      [status, id]
    );

    await recordAuditLog({
      adminId,
      adminEmail,
      action: 'PUBLISH',
      entityType: 'workout_routines',
      entityId: id,
      oldValues: { publicationStatus: existing.publication_status },
      newValues: { publicationStatus: status },
    });

    syncManager.bumpRoutines();
    return rows[0];
  }

  static async delete(id: number, adminId?: number, adminEmail?: string) {
    const existing = await this.getById(id);

    await pool.query('UPDATE workout_routines SET deleted_at = NOW(), is_active = FALSE WHERE id = $1;', [id]);

    await recordAuditLog({
      adminId,
      adminEmail,
      action: 'DELETE',
      entityType: 'workout_routines',
      entityId: id,
      oldValues: existing,
      newValues: { deleted_at: new Date() },
    });

    syncManager.bumpRoutines();
    return { message: 'Rutina eliminada exitosamente (soft-delete).' };
  }

  // --------------------------------------------------------------------------
  // SESIONES DE ENTRENAMIENTO EN VIVO, HISTORIAL Y SOBRECARGA PROGRESIVA
  // --------------------------------------------------------------------------

  static async getActiveSession(userId: number) {
    const query = `
      SELECT ws.id, ws.user_id, ws.routine_id, ws.routine_name, ws.status,
             ws.started_at, ws.duration_seconds, ws.source, ws.notes,
             ws.created_at, ws.updated_at
      FROM workout_sessions ws
      WHERE ws.user_id = $1 AND ws.status = 'in_progress'
      ORDER BY ws.started_at DESC
      LIMIT 1;
    `;
    const { rows } = await pool.query(query, [userId]);
    if (rows.length === 0) {
      return { hasActiveSession: false, session: null };
    }
    return { hasActiveSession: true, session: rows[0] };
  }

  static async startSession(
    userId: number,
    dto: { routineId?: number; routineName: string; coverImageUrl?: string; source?: string; notes?: string }
  ) {
    const active = await this.getActiveSession(userId);
    if (active.hasActiveSession && active.session) {
      return {
        session: active.session,
        isNew: false,
        message: `Ya tienes una sesión de entrenamiento activa ('${active.session.routine_name}').`,
      };
    }

    // Validar límite semanal de entrenamientos configurado en el plan del usuario
    const entitlements = await PlansService.getUserSubscriptionEntitlements(userId);
    const maxWeekly = entitlements.features.maxWeeklyWorkouts;
    if (maxWeekly !== null && entitlements.usage.weeklyWorkoutsUsed >= maxWeekly) {
      throw {
        statusCode: 403,
        message: `Has alcanzado el límite semanal de ${maxWeekly} entrenamiento(s) de tu plan "${entitlements.planName}". Actualiza tu suscripción para continuar entrenando esta semana.`,
      };
    }

    let coverImage = dto.coverImageUrl || null;
    if (!coverImage && dto.routineId) {
      const { rows: rRows } = await pool.query(
        'SELECT cover_image_url FROM workout_routines WHERE id = $1;',
        [dto.routineId]
      );
      if (rRows.length > 0 && rRows[0].cover_image_url) {
        coverImage = rRows[0].cover_image_url;
      }
    }

    const insertQuery = `
      INSERT INTO workout_sessions (
        user_id, routine_id, routine_name, cover_image_url, status, started_at, source, notes
      ) VALUES ($1, $2, $3, $4, 'in_progress', NOW(), $5, $6)
      RETURNING *;
    `;
    const { rows } = await pool.query(insertQuery, [
      userId,
      dto.routineId || null,
      dto.routineName,
      coverImage,
      dto.source || 'mobile',
      dto.notes || null,
    ]);

    try {
      TvService.broadcastActiveSessionChange(userId, rows[0], false);
    } catch (_e) {}

    return {
      session: rows[0],
      isNew: true,
      message: 'Sesión de entrenamiento iniciada correctamente.',
    };
  }

  static async finishSession(userId: number, dto: any) {
    const completedSession = await withTransaction(async (client) => {
      let sessionRecord: any = null;
      if (dto.sessionId) {
        const { rows } = await client.query(
          `SELECT * FROM workout_sessions WHERE id = $1 AND user_id = $2;`,
          [dto.sessionId, userId]
        );
        if (rows.length > 0) {
          sessionRecord = rows[0];
        }
      }
      if (!sessionRecord) {
        const { rows: openRows } = await client.query(
          `SELECT * FROM workout_sessions
           WHERE user_id = $1 AND status = 'in_progress'
           ORDER BY started_at DESC
           LIMIT 1;`,
          [userId]
        );
        if (openRows.length > 0) {
          sessionRecord = openRows[0];
        }
      }

      const totalSets = dto.totalSetsCompleted || (Array.isArray(dto.sets) ? dto.sets.length : 0);
      const totalVolume = dto.totalVolumeKg || 0;
      const uniqueExercises = new Set(
        (dto.sets || []).map((s: any) => s.exerciseName || String(s.exerciseId || ''))
      );
      const totalExercises = uniqueExercises.size;

      let coverImage = dto.coverImageUrl || (sessionRecord?.cover_image_url ?? null);
      if (!coverImage && (dto.routineId || sessionRecord?.routine_id)) {
        const rid = dto.routineId || sessionRecord?.routine_id;
        const { rows: rRows } = await client.query(
          'SELECT cover_image_url FROM workout_routines WHERE id = $1;',
          [rid]
        );
        if (rRows.length > 0 && rRows[0].cover_image_url) {
          coverImage = rRows[0].cover_image_url;
        }
      }

      if (sessionRecord) {
        const updateQuery = `
          UPDATE workout_sessions
          SET status = 'completed',
              ended_at = NOW(),
              duration_seconds = $1,
              total_volume_kg = $2,
              total_sets_completed = $3,
              total_exercises_completed = $4,
              cover_image_url = COALESCE($5, cover_image_url),
              routine_name = COALESCE($6, routine_name),
              routine_id = COALESCE($7, routine_id),
              source = COALESCE($8, source),
              notes = COALESCE($9, notes),
              updated_at = NOW()
          WHERE id = $10
          RETURNING *;
        `;
        const { rows } = await client.query(updateQuery, [
          dto.durationSeconds || 0,
          totalVolume,
          totalSets,
          totalExercises,
          coverImage,
          dto.routineName || sessionRecord.routine_name,
          dto.routineId || sessionRecord.routine_id,
          dto.source || sessionRecord.source,
          dto.notes || sessionRecord.notes,
          sessionRecord.id,
        ]);
        sessionRecord = rows[0];
      } else {
        const startedAt = new Date(Date.now() - (dto.durationSeconds || 0) * 1000);
        const insertQuery = `
          INSERT INTO workout_sessions (
            user_id, routine_id, routine_name, cover_image_url, status, started_at, ended_at,
            duration_seconds, total_volume_kg, total_sets_completed, total_exercises_completed, source, notes
          ) VALUES ($1, $2, $3, $4, 'completed', $5, NOW(), $6, $7, $8, $9, $10, $11)
          RETURNING *;
        `;
        const { rows } = await client.query(insertQuery, [
          userId,
          dto.routineId || null,
          dto.routineName || 'Rutina de Entrenamiento',
          coverImage,
          startedAt,
          dto.durationSeconds || 0,
          totalVolume,
          totalSets,
          totalExercises,
          dto.source || 'mobile',
          dto.notes || null,
        ]);
        sessionRecord = rows[0];
      }

      if (dto.sets && Array.isArray(dto.sets) && dto.sets.length > 0) {
        for (const s of dto.sets) {
          await client.query(
            `INSERT INTO workout_session_sets (
              session_id, user_id, exercise_id, exercise_name, exercise_image_url, set_number, reps, weight_kg, rest_seconds, is_completed, completed_at
            ) VALUES (
              $1, $2, $3, $4,
              COALESCE($5, (SELECT demo_image_url FROM exercises WHERE id = $3)),
              $6, $7, $8, $9, $10, NOW()
            );`,
            [
              sessionRecord.id,
              userId,
              s.exerciseId || null,
              s.exerciseName || 'Ejercicio',
              s.exerciseImageUrl || null,
              s.setNumber || 1,
              s.reps || 10,
              s.weightKg || 0,
              s.restSeconds || 60,
              s.isCompleted !== undefined ? s.isCompleted : true,
            ]
          );
        }
      }

      // Recordar última rutina terminada y registrada para la sugerencia de Rutinas Cíclicas
      const completedRoutineId = sessionRecord.routine_id ?? dto.routineId ?? null;
      const completedRoutineName = sessionRecord.routine_name ?? dto.routineName ?? null;
      if (completedRoutineId || completedRoutineName) {
        await client.query(
          `UPDATE users
           SET last_completed_routine_id = COALESCE($1, last_completed_routine_id),
               last_completed_routine_name = COALESCE($2, last_completed_routine_name),
               updated_at = NOW()
           WHERE id = $3;`,
          [completedRoutineId, completedRoutineName, userId]
        );
      }

      return sessionRecord;
    });

    try {
      const remaining = await this.getActiveSession(userId);
      TvService.broadcastActiveSessionChange(userId, remaining.session || null, false);
    } catch (_e) {}

    return completedSession;
  }

  // =========================================================================
  // MIS RUTINAS (LISTA ORDENADA DEL USUARIO) Y RUTINAS CÍCLICAS
  // =========================================================================

  static async getMyRoutines(userId: number) {
    const { rows: userRows } = await pool.query(
      `SELECT cyclic_routines_enabled, last_completed_routine_id, last_completed_routine_name
       FROM users WHERE id = $1 AND deleted_at IS NULL;`,
      [userId]
    );
    const userRow = userRows[0] || {};
    const cyclicRoutinesEnabled = Boolean(userRow.cyclic_routines_enabled);
    const lastCompletedRoutineId: number | null = userRow.last_completed_routine_id ?? null;
    const lastCompletedRoutineName: string | null = userRow.last_completed_routine_name ?? null;

    const { rows: myRows } = await pool.query(
      `SELECT umr.routine_id, umr.sort_order, umr.added_at,
              wr.name AS routine_name,
              wr.owner_user_id,
              wr.base_routine_id
       FROM user_my_routines umr
       JOIN workout_routines wr ON wr.id = umr.routine_id AND wr.deleted_at IS NULL
       WHERE umr.user_id = $1
       ORDER BY umr.sort_order ASC, umr.added_at ASC, umr.id ASC;`,
      [userId]
    );

    const routineIds: number[] = myRows.map((r: any) => Number(r.routine_id));
    const baseRoutineIds: number[] = Array.from(
      new Set(
        myRows
          .map((r: any) => (r.base_routine_id != null ? Number(r.base_routine_id) : Number(r.routine_id)))
          .filter((n: number) => Number.isInteger(n) && n > 0)
      )
    );
    const items = myRows.map((r: any, idx: number) => ({
      routineId: Number(r.routine_id),
      baseRoutineId: r.base_routine_id != null ? Number(r.base_routine_id) : null,
      isCustomCopy: r.owner_user_id != null,
      routineName: r.routine_name,
      sortOrder: idx,
      addedAt: r.added_at,
    }));

    // Devolver también las rutinas completas (incluyendo copias personales privadas con sus ejercicios)
    const { rows: myFullRows } = routineIds.length > 0
      ? await pool.query(
          `SELECT wr.id, wr.name, wr.description, wr.cover_image_url, wr.goal,
                  wr.difficulty_level, wr.category, wr.estimated_duration_minutes,
                  wr.publication_status, wr.version, wr.is_active,
                  wr.owner_user_id, wr.base_routine_id,
                  (wr.owner_user_id IS NOT NULL) AS is_custom,
                  COALESCE((
                    SELECT json_agg(
                      json_build_object(
                        'id', re.id,
                        'sequence_order', re.sequence_order,
                        'sets', re.sets,
                        'reps', re.reps,
                        'duration_seconds', re.duration_seconds,
                        'rest_seconds', re.rest_seconds,
                        'recommended_weight_kg', re.recommended_weight_kg,
                        'specific_instructions', re.specific_instructions,
                        'exercise_id', e.id,
                        'exercise_name', e.name,
                        'exercise_name_en', e.name_en,
                        'difficulty_level', e.difficulty_level,
                        'exercise_type', e.exercise_type,
                        'demo_image_url', e.demo_image_url,
                        'demo_video_url', e.demo_video_url,
                        'execution_instructions', e.execution_instructions,
                        'safety_recommendations', e.safety_recommendations,
                        'equipment_names', COALESCE((
                          SELECT json_agg(eq.name ORDER BY eq.name ASC)
                          FROM exercise_equipment ee
                          JOIN equipment eq ON ee.equipment_id = eq.id
                          WHERE ee.exercise_id = e.id AND eq.deleted_at IS NULL
                        ), '[]'::json)
                      ) ORDER BY re.sequence_order ASC
                    )
                    FROM routine_exercises re
                    JOIN exercises e ON re.exercise_id = e.id
                    WHERE re.routine_id = wr.id
                  ), '[]'::json) AS exercises
           FROM workout_routines wr
           WHERE wr.id = ANY($1::int[]) AND wr.deleted_at IS NULL;`,
          [routineIds]
        )
      : { rows: [] };
    const fullById = new Map<number, any>();
    for (const r of myFullRows) fullById.set(Number(r.id), r);
    const myRoutines = routineIds.map((id) => fullById.get(id)).filter(Boolean);

    let suggestedNextRoutineId: number | null = null;
    let suggestedNextRoutineName: string | null = null;
    let suggestedNextPosition: number | null = null;

    if (items.length > 0) {
      let nextIdx = 0;
      if (lastCompletedRoutineId !== null) {
        const lastIdx = items.findIndex((it: any) => it.routineId === lastCompletedRoutineId);
        if (lastIdx >= 0) {
          nextIdx = (lastIdx + 1) % items.length;
        }
      } else if (lastCompletedRoutineName) {
        const lastIdx = items.findIndex(
          (it: any) => it.routineName.toLowerCase() === lastCompletedRoutineName.toLowerCase()
        );
        if (lastIdx >= 0) {
          nextIdx = (lastIdx + 1) % items.length;
        }
      }
      suggestedNextRoutineId = items[nextIdx].routineId;
      suggestedNextRoutineName = items[nextIdx].routineName;
      suggestedNextPosition = nextIdx + 1;
    }

    const { rows: lastSessionRows } = await pool.query(
      `SELECT
         COALESCE(ended_at, started_at, created_at) AS last_completed_at,
         to_char(COALESCE(started_at, ended_at, created_at) AT TIME ZONE 'America/Guayaquil', 'YYYY-MM-DD') AS last_completed_date
       FROM workout_sessions
       WHERE user_id = $1 AND status = 'completed'
       ORDER BY COALESCE(ended_at, started_at, created_at) DESC, id DESC
       LIMIT 1;`,
      [userId]
    );
    const lastCompletedAt: string | null = lastSessionRows[0]?.last_completed_at
      ? new Date(lastSessionRows[0].last_completed_at).toISOString()
      : null;
    const lastCompletedDate: string | null = lastSessionRows[0]?.last_completed_date ?? null;

    return {
      routineIds,
      baseRoutineIds,
      items,
      myRoutines,
      cyclicRoutinesEnabled,
      lastCompletedRoutineId,
      lastCompletedRoutineName,
      lastCompletedAt,
      lastCompletedDate,
      suggestedNextRoutineId,
      suggestedNextRoutineName,
      suggestedNextPosition,
    };
  }

  static async addMyRoutine(userId: number, routineId: number) {
    const { rows: exists } = await pool.query(
      'SELECT id FROM workout_routines WHERE id = $1 AND deleted_at IS NULL;',
      [routineId]
    );
    if (exists.length === 0) {
      throw { statusCode: 404, message: 'Rutina no encontrada.' };
    }

    // Verificar que ni esta rutina ni una copia suya basada en ella estén ya en Mis Rutinas
    const { rows: already } = await pool.query(
      `SELECT umr.routine_id
       FROM user_my_routines umr
       JOIN workout_routines wr ON wr.id = umr.routine_id AND wr.deleted_at IS NULL
       WHERE umr.user_id = $1 AND (wr.id = $2 OR wr.base_routine_id = $2)
       LIMIT 1;`,
      [userId, routineId]
    );
    if (already.length > 0) {
      const updated = await this.getMyRoutines(userId);
      return updated;
    }

    const { rows: maxRows } = await pool.query(
      'SELECT COALESCE(MAX(sort_order), -1)::int AS max_order FROM user_my_routines WHERE user_id = $1;',
      [userId]
    );
    const nextOrder = (maxRows[0]?.max_order ?? -1) + 1;

    await pool.query(
      `INSERT INTO user_my_routines (user_id, routine_id, sort_order, added_at)
       VALUES ($1, $2, $3, NOW())
       ON CONFLICT (user_id, routine_id) DO NOTHING;`,
      [userId, routineId, nextOrder]
    );

    const updated = await this.getMyRoutines(userId);
    try { TvService.broadcastMyRoutinesChange(userId, updated); } catch (_e) {}
    return updated;
  }

  /**
   * Permite modificar una rutina DENTRO de "Mis Rutinas" (añadir, quitar, reordenar ejercicios,
   * cambiar series/reps/descanso o nombre) SIN tocar jamás la rutina predefinida/base.
   * Si la rutina aún era predefinida (owner_user_id IS NULL), crea una copia privada del usuario
   * y actualiza el enlace en user_my_routines conservando su posición exacta.
   */
  static async updateMyRoutineExercises(
    userId: number,
    routineId: number,
    payload: {
      name?: string;
      exercises: Array<{
        exerciseId: number;
        sequenceOrder?: number;
        sets?: number;
        reps?: number;
        durationSeconds?: number;
        restSeconds?: number;
        recommendedWeightKg?: number;
        specificInstructions?: string;
      }>;
    }
  ) {
    const cleanExercises = Array.isArray(payload.exercises)
      ? payload.exercises.filter((e) => Number.isInteger(Number(e.exerciseId)) && Number(e.exerciseId) > 0)
      : [];

    if (cleanExercises.length === 0) {
      throw { statusCode: 400, message: 'La rutina debe tener al menos un ejercicio.' };
    }

    const targetRoutineId = await withTransaction(async (client) => {
      // Buscar la entrada en Mis Rutinas (por id directo o por base_routine_id)
      const { rows: linkRows } = await client.query(
        `SELECT umr.id AS link_id, umr.routine_id, umr.sort_order,
                wr.id, wr.name, wr.description, wr.cover_image_url, wr.goal,
                wr.difficulty_level, wr.category, wr.estimated_duration_minutes,
                wr.owner_user_id, wr.base_routine_id
         FROM user_my_routines umr
         JOIN workout_routines wr ON wr.id = umr.routine_id AND wr.deleted_at IS NULL
         WHERE umr.user_id = $1 AND (wr.id = $2 OR wr.base_routine_id = $2)
         LIMIT 1;`,
        [userId, routineId]
      );

      if (linkRows.length === 0) {
        throw {
          statusCode: 403,
          message: 'Solo puedes modificar rutinas que estén dentro de "Mis Rutinas".',
        };
      }

      const current = linkRows[0];
      let editableId = Number(current.id);
      const isOwnedByUser = current.owner_user_id != null && Number(current.owner_user_id) === Number(userId);

      // Si es una rutina predefinida/base, clonarla a una copia privada del usuario
      if (!isOwnedByUser) {
        const cloneRes = await client.query(
          `INSERT INTO workout_routines (
             name, description, cover_image_url, goal, difficulty_level,
             category, estimated_duration_minutes, publication_status,
             version, is_active, owner_user_id, base_routine_id
           ) VALUES ($1, $2, $3, $4, $5, $6, $7, 'published', 1, TRUE, $8, $9)
           RETURNING id;`,
          [
            payload.name?.trim() || current.name,
            current.description,
            current.cover_image_url,
            current.goal || 'Personalizada',
            current.difficulty_level || 'intermediate',
            current.category || 'Fuerza',
            current.estimated_duration_minutes || 45,
            userId,
            Number(current.id),
          ]
        );
        editableId = Number(cloneRes.rows[0].id);

        // Sustituir el enlace en user_my_routines manteniendo sort_order y added_at
        await client.query(
          'UPDATE user_my_routines SET routine_id = $1 WHERE id = $2;',
          [editableId, current.link_id]
        );
      } else if (payload.name && payload.name.trim().length >= 2) {
        await client.query(
          'UPDATE workout_routines SET name = $1, version = version + 1, updated_at = NOW() WHERE id = $2;',
          [payload.name.trim(), editableId]
        );
      } else {
        await client.query(
          'UPDATE workout_routines SET version = version + 1, updated_at = NOW() WHERE id = $1;',
          [editableId]
        );
      }

      // Reemplazar ejercicios SOLO en la copia privada del usuario
      await client.query('DELETE FROM routine_exercises WHERE routine_id = $1;', [editableId]);

      for (let i = 0; i < cleanExercises.length; i++) {
        const ex = cleanExercises[i];
        await client.query(
          `INSERT INTO routine_exercises (
             routine_id, exercise_id, sequence_order, sets, reps,
             duration_seconds, rest_seconds, recommended_weight_kg, specific_instructions
           ) VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9);`,
          [
            editableId,
            Number(ex.exerciseId),
            i + 1,
            Math.max(1, Number(ex.sets) || 3),
            Math.max(1, Number(ex.reps) || 10),
            Math.max(0, Number(ex.durationSeconds) || 0),
            Math.max(0, Number(ex.restSeconds ?? 60)),
            Math.max(0, Number(ex.recommendedWeightKg) || 0),
            ex.specificInstructions?.trim() || null,
          ]
        );
      }

      return editableId;
    });

    syncManager.bumpRoutines();
    const updatedRoutine = await this.getById(targetRoutineId);
    const updatedMyRoutines = await this.getMyRoutines(userId);
    try { TvService.broadcastMyRoutinesChange(userId, updatedMyRoutines); } catch (_e) {}
    return { routine: updatedRoutine, myRoutines: updatedMyRoutines };
  }

  static async removeMyRoutine(userId: number, routineId: number) {
    // Detectar si era una copia privada del usuario o un enlace a rutina base
    const { rows: matched } = await pool.query(
      `SELECT umr.routine_id, wr.owner_user_id
       FROM user_my_routines umr
       JOIN workout_routines wr ON wr.id = umr.routine_id
       WHERE umr.user_id = $1 AND (wr.id = $2 OR wr.base_routine_id = $2);`,
      [userId, routineId]
    );

    await pool.query(
      `DELETE FROM user_my_routines umr
       USING workout_routines wr
       WHERE umr.routine_id = wr.id
         AND umr.user_id = $1
         AND (wr.id = $2 OR wr.base_routine_id = $2);`,
      [userId, routineId]
    );

    // Si era una copia privada, marcarla como soft-delete para no dejar basura
    for (const m of matched) {
      if (m.owner_user_id != null && Number(m.owner_user_id) === Number(userId)) {
        await pool.query(
          'UPDATE workout_routines SET deleted_at = NOW(), is_active = FALSE WHERE id = $1 AND owner_user_id = $2;',
          [m.routine_id, userId]
        );
      }
    }

    // Re-normalizar sort_order contiguo
    const { rows } = await pool.query(
      'SELECT id FROM user_my_routines WHERE user_id = $1 ORDER BY sort_order ASC, added_at ASC, id ASC;',
      [userId]
    );
    for (let i = 0; i < rows.length; i++) {
      await pool.query('UPDATE user_my_routines SET sort_order = $1 WHERE id = $2;', [i, rows[i].id]);
    }
    const updated = await this.getMyRoutines(userId);
    try { TvService.broadcastMyRoutinesChange(userId, updated); } catch (_e) {}
    return updated;
  }

  static async reorderMyRoutines(userId: number, routineIds: number[]) {
    await withTransaction(async (client) => {
      for (let i = 0; i < routineIds.length; i++) {
        await client.query(
          `INSERT INTO user_my_routines (user_id, routine_id, sort_order, added_at)
           VALUES ($1, $2, $3, NOW())
           ON CONFLICT (user_id, routine_id) DO UPDATE SET sort_order = EXCLUDED.sort_order;`,
          [userId, routineIds[i], i]
        );
      }
    });
    const updated = await this.getMyRoutines(userId);
    try { TvService.broadcastMyRoutinesChange(userId, updated); } catch (_e) {}
    return updated;
  }

  static async setCyclicRoutinesSetting(userId: number, enabled: boolean) {
    if (enabled) {
      const entitlements = await PlansService.getUserSubscriptionEntitlements(userId);
      if (!entitlements.features.allowCyclicRoutines) {
        throw {
          statusCode: 403,
          message: `Tu plan "${entitlements.planName}" no incluye rutinas cíclicas automáticas. Actualiza tu plan para activarlas.`,
        };
      }
    }
    await pool.query(
      'UPDATE users SET cyclic_routines_enabled = $1, updated_at = NOW() WHERE id = $2 AND deleted_at IS NULL;',
      [enabled, userId]
    );
    const updated = await this.getMyRoutines(userId);
    try { TvService.broadcastMyRoutinesChange(userId, updated); } catch (_e) {}
    return updated;
  }

  static async deleteSession(sessionId: number, userId: number, isAdmin: boolean = false) {
    const query = isAdmin
      ? `DELETE FROM workout_sessions WHERE id = $1 RETURNING *;`
      : `DELETE FROM workout_sessions WHERE id = $1 AND user_id = $2 RETURNING *;`;
    const params = isAdmin ? [sessionId] : [sessionId, userId];
    const { rows } = await pool.query(query, params);
    if (rows.length === 0) {
      throw { statusCode: 404, message: 'Sesión no encontrada o no tienes permisos para eliminarla.' };
    }
    return rows[0];
  }

  static async bulkDeleteSessionsAdmin(
    options: {
      ids?: number[];
      deleteAllFiltered?: boolean;
      filters?: {
        userId?: number;
        status?: string;
        source?: string;
        search?: string;
        date?: string;
        month?: string;
      };
    },
    adminId?: number,
    adminEmail?: string
  ) {
    let deletedRows: { id: number; user_id: number }[] = [];

    if (options.deleteAllFiltered) {
      const f = options.filters || {};
      const conditions: string[] = ['1=1'];
      const params: any[] = [];

      if (f.userId) {
        params.push(Number(f.userId));
        conditions.push(`ws.user_id = $${params.length}`);
      }
      if (f.status && f.status !== 'all') {
        params.push(f.status);
        conditions.push(`ws.status = $${params.length}`);
      }
      if (f.source && f.source !== 'all') {
        params.push(f.source);
        conditions.push(`ws.source = $${params.length}`);
      }
      if (f.search && f.search.trim()) {
        params.push(`%${f.search.trim().toLowerCase()}%`);
        conditions.push(
          `(LOWER(ws.routine_name) LIKE $${params.length} OR LOWER(u.full_name) LIKE $${params.length} OR LOWER(u.email) LIKE $${params.length})`
        );
      }
      if (f.date && /^\d{4}-\d{2}-\d{2}$/.test(f.date.trim())) {
        params.push(f.date.trim());
        conditions.push(
          `to_char(COALESCE(ws.started_at, ws.ended_at, ws.created_at) AT TIME ZONE 'America/Guayaquil', 'YYYY-MM-DD') = $${params.length}`
        );
      } else if (f.month && /^\d{4}-\d{2}$/.test(f.month.trim())) {
        params.push(f.month.trim());
        conditions.push(
          `to_char(COALESCE(ws.started_at, ws.ended_at, ws.created_at) AT TIME ZONE 'America/Guayaquil', 'YYYY-MM') = $${params.length}`
        );
      }

      const whereClause = `WHERE ${conditions.join(' AND ')}`;
      const query = `
        DELETE FROM workout_sessions target
        USING (
          SELECT ws.id
          FROM workout_sessions ws
          LEFT JOIN users u ON u.id = ws.user_id
          ${whereClause}
        ) matched
        WHERE target.id = matched.id
        RETURNING target.id, target.user_id;
      `;
      const { rows } = await pool.query(query, params);
      deletedRows = rows;
    } else {
      const cleanIds = Array.from(
        new Set(
          (options.ids || [])
            .map((x) => Number(x))
            .filter((n) => Number.isInteger(n) && n > 0)
        )
      );
      if (cleanIds.length === 0) {
        throw { statusCode: 400, message: 'Debes seleccionar al menos una sesión para eliminar.' };
      }
      const { rows } = await pool.query(
        `DELETE FROM workout_sessions WHERE id = ANY($1::int[]) RETURNING id, user_id;`,
        [cleanIds]
      );
      deletedRows = rows;
    }

    const affectedUsers = Array.from(new Set(deletedRows.map((r) => r.user_id).filter(Boolean)));
    for (const uid of affectedUsers) {
      try {
        const remaining = await this.getActiveSession(uid);
        TvService.broadcastActiveSessionChange(uid, remaining.session || null, !remaining.hasActiveSession);
      } catch (_e) {}
    }

    await recordAuditLog({
      adminId,
      adminEmail,
      action: 'DELETE',
      entityType: 'workout_sessions',
      entityId: options.deleteAllFiltered ? 'ALL_FILTERED' : deletedRows.map((r) => r.id).slice(0, 50).join(','),
      newValues: {
        deletedCount: deletedRows.length,
        deleteAllFiltered: Boolean(options.deleteAllFiltered),
        filters: options.filters || null,
      },
    });

    return { deletedCount: deletedRows.length };
  }

  static async cancelSession(userId: number, sessionId?: number) {
    const query = sessionId
      ? `UPDATE workout_sessions SET status = 'cancelled', ended_at = NOW() WHERE id = $1 AND user_id = $2 RETURNING *;`
      : `UPDATE workout_sessions SET status = 'cancelled', ended_at = NOW() WHERE user_id = $1 AND status = 'in_progress' RETURNING *;`;
    const params = sessionId ? [sessionId, userId] : [userId];
    const { rows } = await pool.query(query, params);
    try {
      const remaining = await this.getActiveSession(userId);
      TvService.broadcastActiveSessionChange(userId, remaining.session || null, !remaining.hasActiveSession);
    } catch (_e) {}
    return { cancelledCount: rows.length, sessions: rows };
  }

  static async getLastExerciseLogs(userId: number) {
    const query = `
      WITH latest_per_ex AS (
        SELECT DISTINCT ON (exercise_name)
          session_id,
          exercise_id,
          exercise_name,
          weight_kg AS last_weight_kg,
          reps AS last_reps,
          rest_seconds AS last_rest_seconds,
          completed_at
        FROM workout_session_sets
        WHERE user_id = $1 AND is_completed = true
        ORDER BY exercise_name, completed_at DESC, id DESC
      )
      SELECT
        l.exercise_id,
        l.exercise_name,
        l.last_weight_kg,
        l.last_reps,
        l.last_rest_seconds,
        l.completed_at,
        COALESCE((
          SELECT json_agg(
            json_build_object(
              'set_number', s.set_number,
              'weight_kg', s.weight_kg,
              'reps', s.reps,
              'rest_seconds', s.rest_seconds
            ) ORDER BY s.set_number ASC, s.id DESC
          )
          FROM (
            SELECT DISTINCT ON (set_number)
              set_number, weight_kg, reps, rest_seconds, id
            FROM workout_session_sets
            WHERE session_id = l.session_id
              AND user_id = $1
              AND exercise_name = l.exercise_name
              AND is_completed = true
            ORDER BY set_number ASC, id DESC
          ) s
        ), '[]'::json) AS last_sets
      FROM latest_per_ex l;
    `;
    const { rows } = await pool.query(query, [userId]);
    return rows;
  }

  static async getUserHistory(
    userId: number,
    page: number = 1,
    limit: number = 200,
    date?: string,
    month?: string
  ) {
    const safeLimit = Math.min(500, Math.max(1, limit));
    const offset = (Math.max(1, page) - 1) * safeLimit;

    const conditions: string[] = [`user_id = $1`, `status = 'completed'`];
    const params: any[] = [userId];

    if (date && /^\d{4}-\d{2}-\d{2}$/.test(date.trim())) {
      params.push(date.trim());
      conditions.push(`to_char(COALESCE(ended_at, started_at, created_at) AT TIME ZONE 'America/Guayaquil', 'YYYY-MM-DD') = $${params.length}`);
    } else if (month && /^\d{4}-\d{2}$/.test(month.trim())) {
      params.push(month.trim());
      conditions.push(`to_char(COALESCE(ended_at, started_at, created_at) AT TIME ZONE 'America/Guayaquil', 'YYYY-MM') = $${params.length}`);
    }

    const whereClause = `WHERE ${conditions.join(' AND ')}`;
    const countQuery = `SELECT COUNT(*)::int as total FROM workout_sessions ${whereClause};`;
    const { rows: countRows } = await pool.query(countQuery, params);
    const total = countRows[0].total;

    const sessionsQuery = `
      SELECT id, user_id, routine_id, routine_name, cover_image_url, status, started_at, ended_at,
             duration_seconds, total_volume_kg, total_sets_completed, total_exercises_completed, source, notes, created_at
      FROM workout_sessions
      ${whereClause}
      ORDER BY created_at DESC
      LIMIT $${params.length + 1} OFFSET $${params.length + 2};
    `;
    const { rows: sessions } = await pool.query(sessionsQuery, [...params, safeLimit, offset]);

    const sessionIds = sessions.map((s) => s.id);
    let setsBySession: Record<number, any[]> = {};
    if (sessionIds.length > 0) {
      const setsQuery = `
        SELECT id, session_id, exercise_id, exercise_name, exercise_image_url, set_number, reps, weight_kg, rest_seconds, is_completed, completed_at
        FROM workout_session_sets
        WHERE session_id = ANY($1::int[])
        ORDER BY session_id, id ASC;
      `;
      const { rows: sets } = await pool.query(setsQuery, [sessionIds]);
      for (const s of sets) {
        if (!setsBySession[s.session_id]) setsBySession[s.session_id] = [];
        setsBySession[s.session_id].push(s);
      }
    }

    const data = sessions.map((s) => {
      const rawSets = setsBySession[s.id] || [];
      const exercisesMap = new Map<string, {
        exerciseId?: number;
        exerciseName: string;
        exerciseImageUrl?: string;
        setsCount: number;
        sets: any[];
      }>();

      for (const st of rawSets) {
        const key = `${st.exercise_id || ''}_${st.exercise_name}`;
        if (!exercisesMap.has(key)) {
          exercisesMap.set(key, {
            exerciseId: st.exercise_id,
            exerciseName: st.exercise_name,
            exerciseImageUrl: st.exercise_image_url,
            setsCount: 0,
            sets: [],
          });
        }
        const exGroup = exercisesMap.get(key)!;
        exGroup.setsCount++;
        exGroup.sets.push(st);
      }

      return {
        ...s,
        exercises: Array.from(exercisesMap.values()),
        sets: rawSets,
      };
    });

    return {
      data,
      pagination: {
        page,
        limit: safeLimit,
        total,
        totalPages: Math.ceil(total / safeLimit),
      },
    };
  }

  static async getAllSessionsAdmin(options: {
    page?: number;
    limit?: number;
    userId?: number;
    status?: string;
    source?: string;
    search?: string;
    date?: string;
    month?: string;
  }) {
    const page = Math.max(1, options.page || 1);
    const limit = Math.min(500, Math.max(1, options.limit || 20));
    const offset = (page - 1) * limit;

    const conditions: string[] = ['1=1'];
    const params: any[] = [];

    if (options.userId) {
      params.push(options.userId);
      conditions.push(`ws.user_id = $${params.length}`);
    }

    if (options.status) {
      params.push(options.status);
      conditions.push(`ws.status = $${params.length}`);
    }

    if ((options as any).source && (options as any).source !== 'all') {
      params.push((options as any).source);
      conditions.push(`ws.source = $${params.length}`);
    }

    if (options.search) {
      params.push(`%${options.search.trim().toLowerCase()}%`);
      conditions.push(
        `(LOWER(ws.routine_name) LIKE $${params.length} OR LOWER(u.full_name) LIKE $${params.length} OR LOWER(u.email) LIKE $${params.length})`
      );
    }

    if (options.date && /^\d{4}-\d{2}-\d{2}$/.test(options.date.trim())) {
      params.push(options.date.trim());
      conditions.push(
        `to_char(COALESCE(ws.started_at, ws.ended_at, ws.created_at) AT TIME ZONE 'America/Guayaquil', 'YYYY-MM-DD') = $${params.length}`
      );
    } else if (options.month && /^\d{4}-\d{2}$/.test(options.month.trim())) {
      params.push(options.month.trim());
      conditions.push(
        `to_char(COALESCE(ws.started_at, ws.ended_at, ws.created_at) AT TIME ZONE 'America/Guayaquil', 'YYYY-MM') = $${params.length}`
      );
    }

    const whereClause = `WHERE ${conditions.join(' AND ')}`;

    const countQuery = `
      SELECT COUNT(*)::int as total
      FROM workout_sessions ws
      LEFT JOIN users u ON u.id = ws.user_id
      ${whereClause};
    `;
    const { rows: countRows } = await pool.query(countQuery, params);
    const total = countRows[0].total;

    const query = `
      SELECT ws.id, ws.user_id, u.full_name as user_name, u.email as user_email,
             ws.routine_id, ws.routine_name, ws.cover_image_url, ws.status, ws.started_at, ws.ended_at,
             ws.duration_seconds, ws.total_volume_kg, ws.total_sets_completed, ws.total_exercises_completed, ws.source, ws.notes, ws.created_at
      FROM workout_sessions ws
      LEFT JOIN users u ON u.id = ws.user_id
      ${whereClause}
      ORDER BY ws.created_at DESC
      LIMIT $${params.length + 1} OFFSET $${params.length + 2};
    `;

    const { rows: sessions } = await pool.query(query, [...params, limit, offset]);

    const sessionIds = sessions.map((s) => s.id);
    let setsBySession: Record<number, any[]> = {};
    if (sessionIds.length > 0) {
      const setsQuery = `
        SELECT id, session_id, exercise_id, exercise_name, exercise_image_url, set_number, reps, weight_kg, rest_seconds, is_completed, completed_at
        FROM workout_session_sets
        WHERE session_id = ANY($1::int[])
        ORDER BY session_id, id ASC;
      `;
      const { rows: sets } = await pool.query(setsQuery, [sessionIds]);
      for (const s of sets) {
        if (!setsBySession[s.session_id]) setsBySession[s.session_id] = [];
        setsBySession[s.session_id].push(s);
      }
    }

    const data = sessions.map((s) => {
      const rawSets = setsBySession[s.id] || [];
      const exercisesMap = new Map<string, {
        exerciseId?: number;
        exerciseName: string;
        exerciseImageUrl?: string;
        setsCount: number;
        sets: any[];
      }>();

      for (const st of rawSets) {
        const key = `${st.exercise_id || ''}_${st.exercise_name}`;
        if (!exercisesMap.has(key)) {
          exercisesMap.set(key, {
            exerciseId: st.exercise_id,
            exerciseName: st.exercise_name,
            exerciseImageUrl: st.exercise_image_url,
            setsCount: 0,
            sets: [],
          });
        }
        const exGroup = exercisesMap.get(key)!;
        exGroup.setsCount++;
        exGroup.sets.push(st);
      }

      return {
        ...s,
        exercises: Array.from(exercisesMap.values()),
        sets: rawSets,
      };
    });

    return {
      data,
      pagination: {
        page,
        limit,
        total,
        totalPages: Math.ceil(total / limit),
      },
    };
  }
}
