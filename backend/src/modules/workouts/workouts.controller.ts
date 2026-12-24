import { Request, Response, NextFunction } from 'express';
import { WorkoutsService } from './workouts.service';
import { CatalogAiService } from '../ai/catalogAi.service';
import { RoutineCoverAiService } from '../ai/routineCoverAi.service';
import { sendSuccess, parseIdParam } from '../../utils/response';

function resolveUserId(req: Request): number {
  if (req.user?.id) return req.user.id;
  if (req.body?.userId) return Number(req.body.userId);
  if (req.query?.userId) return Number(req.query.userId);
  if (req.admin?.id) return req.admin.id;
  return 2; // Atleta por defecto
}

export class WorkoutsController {
  static async getActiveSession(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const userId = resolveUserId(req);
      const result = await WorkoutsService.getActiveSession(userId);
      sendSuccess(res, result, 'Estado de sesión activa obtenido.');
    } catch (error) {
      next(error);
    }
  }

  static async startSession(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const userId = resolveUserId(req);
      const result = await WorkoutsService.startSession(userId, req.body);
      sendSuccess(res, result.session, result.message, result.isNew ? 201 : 200);
    } catch (error) {
      next(error);
    }
  }

  static async finishSession(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const userId = resolveUserId(req);
      const session = await WorkoutsService.finishSession(userId, req.body);
      sendSuccess(res, session, 'Sesión de entrenamiento finalizada y registrada correctamente.', 200);
    } catch (error) {
      next(error);
    }
  }

  static async cancelSession(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const userId = resolveUserId(req);
      const sessionId = req.body?.sessionId ? Number(req.body.sessionId) : undefined;
      const result = await WorkoutsService.cancelSession(userId, sessionId);
      sendSuccess(res, result, 'Sesión de entrenamiento cancelada/descartada.', 200);
    } catch (error) {
      next(error);
    }
  }

  static async getLastExerciseLogs(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const userId = resolveUserId(req);
      const logs = await WorkoutsService.getLastExerciseLogs(userId);
      sendSuccess(res, logs, 'Últimos registros de rendimiento por ejercicio obtenidos.');
    } catch (error) {
      next(error);
    }
  }

  static async getUserHistory(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const userId = resolveUserId(req);
      const page = req.query.page ? parseInt(req.query.page as string, 10) : 1;
      const limit = req.query.limit ? parseInt(req.query.limit as string, 10) : 200;
      const date = req.query.date as string | undefined;
      const month = req.query.month as string | undefined;
      const result = await WorkoutsService.getUserHistory(userId, page, limit, date, month);
      sendSuccess(res, result.data, 'Historial de entrenamientos obtenido.', 200, result.pagination);
    } catch (error) {
      next(error);
    }
  }

  static async getMyRoutines(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const userId = resolveUserId(req);
      const result = await WorkoutsService.getMyRoutines(userId);
      sendSuccess(res, result, 'Lista ordenada de Mis Rutinas obtenida.');
    } catch (error) {
      next(error);
    }
  }

  static async addMyRoutine(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const userId = resolveUserId(req);
      const routineId = Number(req.body?.routineId);
      if (!routineId || Number.isNaN(routineId) || routineId <= 0) {
        throw { statusCode: 400, message: 'routineId válido requerido.' };
      }
      const result = await WorkoutsService.addMyRoutine(userId, routineId);
      sendSuccess(res, result, 'Rutina agregada a Mis Rutinas.', 201);
    } catch (error) {
      next(error);
    }
  }

  static async removeMyRoutine(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const userId = resolveUserId(req);
      const routineId = parseIdParam(req.params.routineId);
      const result = await WorkoutsService.removeMyRoutine(userId, routineId);
      sendSuccess(res, result, 'Rutina quitada de Mis Rutinas.');
    } catch (error) {
      next(error);
    }
  }

  static async updateMyRoutineExercises(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const userId = resolveUserId(req);
      const routineId = parseIdParam(req.params.routineId);
      const result = await WorkoutsService.updateMyRoutineExercises(userId, routineId, {
        name: req.body?.name,
        exercises: req.body?.exercises || [],
      });
      sendSuccess(res, result, 'Rutina de Mis Rutinas actualizada correctamente.');
    } catch (error) {
      next(error);
    }
  }

  static async reorderMyRoutines(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const userId = resolveUserId(req);
      const routineIds: number[] = Array.isArray(req.body?.routineIds)
        ? req.body.routineIds.map((x: any) => Number(x)).filter((n: number) => Number.isInteger(n) && n > 0)
        : [];
      const result = await WorkoutsService.reorderMyRoutines(userId, routineIds);
      sendSuccess(res, result, 'Orden de Mis Rutinas actualizado.');
    } catch (error) {
      next(error);
    }
  }

  static async setCyclicRoutinesSetting(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const userId = resolveUserId(req);
      const enabled = Boolean(req.body?.enabled);
      const result = await WorkoutsService.setCyclicRoutinesSetting(userId, enabled);
      sendSuccess(res, result, 'Configuración de rutinas cíclicas actualizada.');
    } catch (error) {
      next(error);
    }
  }

  static async getAllSessionsAdmin(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const { page, limit, userId, status, source, search, date, month } = req.query;
      const result = await WorkoutsService.getAllSessionsAdmin({
        page: page ? parseInt(page as string, 10) : 1,
        limit: limit ? parseInt(limit as string, 10) : 20,
        userId: userId ? parseInt(userId as string, 10) : undefined,
        status: status as string,
        source: source as string | undefined,
        search: search as string,
        date: date as string | undefined,
        month: month as string | undefined,
      });
      sendSuccess(res, result.data, 'Listado administrativo de sesiones de entrenamiento.', 200, result.pagination);
    } catch (error) {
      next(error);
    }
  }

  static async bulkDeleteSessionsAdmin(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const { ids, deleteAllFiltered, filters } = req.body || {};
      const result = await WorkoutsService.bulkDeleteSessionsAdmin(
        {
          ids: Array.isArray(ids) ? ids : undefined,
          deleteAllFiltered: Boolean(deleteAllFiltered),
          filters: filters && typeof filters === 'object' ? filters : undefined,
        },
        req.admin?.id,
        req.admin?.email
      );
      sendSuccess(
        res,
        result,
        result.deletedCount === 1
          ? 'Se eliminó 1 sesión del historial.'
          : `Se eliminaron ${result.deletedCount} sesiones del historial.`,
        200
      );
    } catch (error) {
      next(error);
    }
  }

  static async deleteSession(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const sessionId = parseIdParam(req.params.id);
      const userId = resolveUserId(req);
      const isAdmin = Boolean(req.admin?.id);
      const result = await WorkoutsService.deleteSession(sessionId, userId, isAdmin);
      sendSuccess(res, result, 'Sesión de entrenamiento eliminada del historial correctamente.', 200);
    } catch (error) {
      next(error);
    }
  }

  static async list(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const { search, difficultyLevel, category, publicationStatus, goal, isActive, page, limit } = req.query;
      const result = await WorkoutsService.list({
        search: search as string,
        difficultyLevel: difficultyLevel as string,
        category: category as string,
        publicationStatus: publicationStatus as string,
        goal: goal as string,
        isActive: isActive !== undefined ? isActive === 'true' : undefined,
        page: page ? parseInt(page as string, 10) : 1,
        limit: limit ? parseInt(limit as string, 10) : 10,
      });
      sendSuccess(res, result.routines, 'Rutinas de entrenamiento obtenidas.', 200, result.pagination);
    } catch (error) {
      next(error);
    }
  }

  static async getById(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const id = parseIdParam(req.params.id);
      const routine = await WorkoutsService.getById(id);
      sendSuccess(res, routine, 'Detalle de la rutina obtenido.');
    } catch (error) {
      next(error);
    }
  }

  static async create(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const routine = await WorkoutsService.create(req.body, req.admin?.id, req.admin?.email);
      sendSuccess(res, routine, 'Rutina creada exitosamente.', 201);
    } catch (error) {
      next(error);
    }
  }

  static async update(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const id = parseIdParam(req.params.id);
      const routine = await WorkoutsService.update(id, req.body, req.admin?.id, req.admin?.email);
      sendSuccess(res, routine, 'Rutina actualizada.');
    } catch (error) {
      next(error);
    }
  }

  static async setStatus(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const id = parseIdParam(req.params.id);
      const { status } = req.body;
      const routine = await WorkoutsService.setPublicationStatus(id, status, req.admin?.id, req.admin?.email);
      sendSuccess(res, routine, `Estado de la rutina actualizado a ${status}.`);
    } catch (error) {
      next(error);
    }
  }

  static async delete(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const id = parseIdParam(req.params.id);
      const result = await WorkoutsService.delete(id, req.admin?.id, req.admin?.email);
      sendSuccess(res, result, result.message);
    } catch (error) {
      next(error);
    }
  }

  static async autofill(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const mode = req.body?.mode === 'info' || req.body?.mode === 'exercises' ? req.body.mode : 'all';
      const result = await CatalogAiService.autofillWorkout(String(req.body?.name || ''), {
        mode,
        description: req.body?.description ? String(req.body.description) : undefined,
        goal: req.body?.goal ? String(req.body.goal) : undefined,
        difficultyLevel: req.body?.difficultyLevel ? String(req.body.difficultyLevel) : undefined,
        category: req.body?.category ? String(req.body.category) : undefined,
        estimatedDurationMinutes: req.body?.estimatedDurationMinutes
          ? Number(req.body.estimatedDurationMinutes)
          : undefined,
      });
      const msg =
        mode === 'info'
          ? 'Datos de la rutina autocompletados con Gemini AI.'
          : mode === 'exercises'
            ? 'Ejercicios de la rutina autocompletados con Gemini AI.'
            : 'Rutina autocompletada con Gemini AI.';
      sendSuccess(res, result, msg);
    } catch (error) {
      next(error);
    }
  }

  static async suggest(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const muscleGroupIds = Array.isArray(req.body?.muscleGroupIds)
        ? req.body.muscleGroupIds.map((v: any) => Number(v)).filter((n: number) => Number.isInteger(n) && n > 0)
        : undefined;
      const existingExercisesCount =
        req.body?.existingExercisesCount !== undefined && req.body?.existingExercisesCount !== null && req.body?.existingExercisesCount !== ''
          ? Number(req.body.existingExercisesCount)
          : null;
      const newExercisesCount =
        req.body?.newExercisesCount !== undefined && req.body?.newExercisesCount !== null && req.body?.newExercisesCount !== ''
          ? Number(req.body.newExercisesCount)
          : null;

      const result = await CatalogAiService.suggestWorkouts(
        req.body?.count,
        req.body?.difficultyLevel,
        req.body?.focusNotes,
        {
          muscleGroupIds,
          existingExercisesCount,
          newExercisesCount,
        }
      );
      sendSuccess(res, result, `Se sugirieron ${result.suggestions.length} rutinas nuevas.`);
    } catch (error) {
      next(error);
    }
  }

  static async bulkCreate(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const result = await CatalogAiService.bulkCreateWorkouts(
        Array.isArray(req.body?.items) ? req.body.items : [],
        req.admin?.id,
        req.admin?.email
      );
      sendSuccess(res, result, `Se añadieron ${result.created.length} rutina(s) nuevas.`, 201);
    } catch (error) {
      next(error);
    }
  }

  static async listCoverReferences(_req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const items = await RoutineCoverAiService.listAvailableReferences();
      sendSuccess(res, items, 'Portadas de referencia obtenidas.');
    } catch (error) {
      next(error);
    }
  }

  static async generateCover(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const result = await RoutineCoverAiService.generateCover({
        name: req.body?.name,
        description: req.body?.description,
        goal: req.body?.goal,
        difficultyLevel: req.body?.difficultyLevel,
        estimatedDurationMinutes: req.body?.estimatedDurationMinutes,
        exerciseNames: Array.isArray(req.body?.exerciseNames) ? req.body.exerciseNames : [],
        referenceRoutineIds: Array.isArray(req.body?.referenceRoutineIds) ? req.body.referenceRoutineIds : undefined,
        athleteGender: req.body?.athleteGender,
        includeText: req.body?.includeText !== false,
        extraNotes: req.body?.extraNotes,
      });
      sendSuccess(res, result, 'Portada generada automáticamente con IA.', 201);
    } catch (error) {
      next(error);
    }
  }
}
