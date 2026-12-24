import { Request, Response, NextFunction } from 'express';
import { ExercisesService } from './exercises.service';
import { ExerciseAutofillService } from './exerciseAutofill.service';
import { sendSuccess, parseIdParam } from '../../utils/response';

export class ExercisesController {
  static async list(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const { search, difficultyLevel, exerciseType, publicationStatus, muscleGroupId, equipmentId, isActive, sortBy, routineLink, page, limit } = req.query;
      const result = await ExercisesService.list({
        search: search as string,
        difficultyLevel: difficultyLevel as string,
        exerciseType: exerciseType as string,
        publicationStatus: publicationStatus as string,
        muscleGroupId: muscleGroupId ? parseInt(muscleGroupId as string, 10) : undefined,
        equipmentId: equipmentId ? parseInt(equipmentId as string, 10) : undefined,
        isActive: isActive !== undefined ? isActive === 'true' : undefined,
        sortBy: sortBy as string,
        routineLink: routineLink as string,
        page: page ? parseInt(page as string, 10) : 1,
        limit: limit ? parseInt(limit as string, 10) : 10,
      });
      sendSuccess(res, result.exercises, 'Catálogo de ejercicios obtenido.', 200, result.pagination);
    } catch (error) {
      next(error);
    }
  }

  static async getById(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const id = parseIdParam(req.params.id);
      const exercise = await ExercisesService.getById(id);
      sendSuccess(res, exercise, 'Detalle de ejercicio obtenido.');
    } catch (error) {
      next(error);
    }
  }

  static async create(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const exercise = await ExercisesService.create(req.body, req.admin?.id, req.admin?.email);
      sendSuccess(res, exercise, 'Ejercicio creado y publicado con éxito.', 201);
    } catch (error) {
      next(error);
    }
  }

  static async update(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const id = parseIdParam(req.params.id);
      const exercise = await ExercisesService.update(id, req.body, req.admin?.id, req.admin?.email);
      sendSuccess(res, exercise, 'Ejercicio actualizado.');
    } catch (error) {
      next(error);
    }
  }

  static async toggleActive(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const id = parseIdParam(req.params.id);
      const { isActive } = req.body;
      const exercise = await ExercisesService.toggleActive(id, isActive, req.admin?.id, req.admin?.email);
      sendSuccess(res, exercise, `Ejercicio ${isActive ? 'activado' : 'desactivado'}.`);
    } catch (error) {
      next(error);
    }
  }

  static async delete(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const id = parseIdParam(req.params.id);
      const result = await ExercisesService.delete(id, req.admin?.id, req.admin?.email);
      sendSuccess(res, result, result.message);
    } catch (error) {
      next(error);
    }
  }

  static async uploadVideo(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      if (!req.file) {
        throw { statusCode: 400, message: 'No se ha subido ningún archivo de video.' };
      }
      const videoUrl = `/uploads/videos/${req.file.filename}`;
      sendSuccess(res, {
        videoUrl,
        filename: req.file.filename,
        originalName: req.file.originalname,
        sizeBytes: req.file.size,
        mimeType: req.file.mimetype,
      }, 'Video subido exitosamente al servidor.', 201);
    } catch (error) {
      next(error);
    }
  }

  static async deleteExerciseVideo(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const id = parseIdParam(req.params.id);
      const result = await ExercisesService.deleteExerciseVideo(id, req.admin?.id, req.admin?.email);
      sendSuccess(res, result, result.message);
    } catch (error) {
      next(error);
    }
  }

  static async deleteVideoFile(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const { videoUrl } = req.body;
      if (!videoUrl) {
        throw { statusCode: 400, message: 'La URL o ruta del video es requerida.' };
      }
      const result = await ExercisesService.deleteVideoFile(videoUrl);
      sendSuccess(res, result, result.message);
    } catch (error) {
      next(error);
    }
  }

  static async getGeminiConfig(_req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const status = await ExerciseAutofillService.getGeminiConfigStatus();
      sendSuccess(res, status, 'Estado de configuración de Gemini AI obtenido.');
    } catch (error) {
      next(error);
    }
  }

  static async saveGeminiConfig(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const { apiKey, model } = req.body;
      const status = await ExerciseAutofillService.saveGeminiConfig(apiKey, model);
      sendSuccess(res, status, 'Configuración de Gemini AI guardada correctamente.');
    } catch (error) {
      next(error);
    }
  }

  static async testGeminiConfig(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const { apiKey, model } = req.body || {};
      const result = await ExerciseAutofillService.testGeminiConnection(apiKey, model);
      sendSuccess(res, result, `Conexión exitosa con Google Gemini (${result.model}) en ${result.latencyMs} ms.`);
    } catch (error) {
      next(error);
    }
  }

  static async autofill(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const { name, primaryMuscleGroupId } = req.body;
      const result = await ExerciseAutofillService.autofill(
        {
          name,
          primaryMuscleGroupId: primaryMuscleGroupId ?? null,
        },
        req.admin?.id,
        req.admin?.email
      );
      sendSuccess(res, result, 'Información del ejercicio generada con Gemini AI.');
    } catch (error) {
      next(error);
    }
  }

  static async generateVideoPrompt(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const result = await ExerciseAutofillService.generateGoogleFlowVideoPrompt(req.body);
      sendSuccess(
        res,
        result,
        result.savedToExercise
          ? 'Prompt para Google Flow generado y guardado en el ejercicio.'
          : 'Prompt para Google Flow generado. Guarda el ejercicio para almacenarlo en la base de datos.'
      );
    } catch (error) {
      next(error);
    }
  }

  static async getExistingByMuscle(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const muscleGroupId = parseIdParam(req.params.muscleId);
      const result = await ExerciseAutofillService.listExistingByMuscle(muscleGroupId);
      sendSuccess(res, result, 'Ejercicios existentes por grupo muscular obtenidos.');
    } catch (error) {
      next(error);
    }
  }

  static async suggestByMuscle(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const result = await ExerciseAutofillService.suggestByMuscle(
        req.body,
        req.admin?.id,
        req.admin?.email
      );
      const extraEquip =
        result.createdEquipment.length > 0
          ? ` Se crearon ${result.createdEquipment.length} implemento(s) nuevos.`
          : '';
      sendSuccess(
        res,
        result,
        `Se encontraron ${result.suggestions.length} ejercicios nuevos sugeridos por Gemini (${result.model}).${extraEquip}`
      );
    } catch (error) {
      next(error);
    }
  }

  static async bulkCreate(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const { exercises } = req.body;
      const result = await ExercisesService.bulkCreate(exercises, req.admin?.id, req.admin?.email);
      sendSuccess(
        res,
        result,
        result.created.length > 0
          ? `Se añadieron ${result.created.length} ejercicio(s) nuevos al catálogo.`
          : 'No se añadieron ejercicios nuevos (ya existían en el catálogo).',
        201
      );
    } catch (error) {
      next(error);
    }
  }

  static async saveThumbnail(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const id = parseIdParam(req.params.id);
      const { imageBase64 } = req.body;
      const result = await ExercisesService.saveThumbnailFromBase64(id, imageBase64);
      sendSuccess(
        res,
        result,
        result.saved
          ? 'Captura del video guardada como imagen demostrativa del ejercicio.'
          : 'El ejercicio ya contaba con una imagen demostrativa.'
      );
    } catch (error) {
      next(error);
    }
  }
}
