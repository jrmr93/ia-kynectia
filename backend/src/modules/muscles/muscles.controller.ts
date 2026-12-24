import { Request, Response, NextFunction } from 'express';
import { MusclesService } from './muscles.service';
import { CatalogAiService } from '../ai/catalogAi.service';
import { RoutineCoverAiService } from '../ai/routineCoverAi.service';
import { sendSuccess, parseIdParam } from '../../utils/response';

export class MusclesController {
  static async list(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const { search, isActive } = req.query;
      const muscles = await MusclesService.list(
        search as string,
        isActive !== undefined ? isActive === 'true' : undefined
      );
      sendSuccess(res, muscles, 'Grupos musculares obtenidos correctamente.');
    } catch (error) {
      next(error);
    }
  }

  static async getById(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const id = parseIdParam(req.params.id);
      const muscle = await MusclesService.getById(id);
      sendSuccess(res, muscle, 'Detalle de grupo muscular obtenido.');
    } catch (error) {
      next(error);
    }
  }

  static async create(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const muscle = await MusclesService.create(req.body, req.admin?.id, req.admin?.email);
      sendSuccess(res, muscle, 'Grupo muscular creado exitosamente.', 201);
    } catch (error) {
      next(error);
    }
  }

  static async update(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const id = parseIdParam(req.params.id);
      const muscle = await MusclesService.update(id, req.body, req.admin?.id, req.admin?.email);
      sendSuccess(res, muscle, 'Grupo muscular actualizado.');
    } catch (error) {
      next(error);
    }
  }

  static async toggleActive(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const id = parseIdParam(req.params.id);
      const { isActive } = req.body;
      const muscle = await MusclesService.toggleActive(id, isActive, req.admin?.id, req.admin?.email);
      sendSuccess(res, muscle, `Grupo muscular ${isActive ? 'activado' : 'desactivado'}.`);
    } catch (error) {
      next(error);
    }
  }

  static async delete(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const id = parseIdParam(req.params.id);
      const result = await MusclesService.delete(id, req.admin?.id, req.admin?.email);
      sendSuccess(res, result, result.message);
    } catch (error) {
      next(error);
    }
  }

  static async autofill(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const result = await CatalogAiService.autofillMuscle(String(req.body?.name || ''));
      sendSuccess(res, result, 'Descripción muscular generada con Gemini AI.');
    } catch (error) {
      next(error);
    }
  }

  static async suggest(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const result = await CatalogAiService.suggestMuscles(req.body?.count, req.body?.focusNotes);
      sendSuccess(res, result, `Se sugirieron ${result.suggestions.length} grupos musculares nuevos.`);
    } catch (error) {
      next(error);
    }
  }

  static async bulkCreate(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const result = await CatalogAiService.bulkCreateMuscles(
        Array.isArray(req.body?.items) ? req.body.items : [],
        req.admin?.id,
        req.admin?.email
      );
      sendSuccess(res, result, `Se añadieron ${result.created.length} grupo(s) musculares.`, 201);
    } catch (error) {
      next(error);
    }
  }

  static async generateCover(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const result = await RoutineCoverAiService.generateMuscleCover({
        name: String(req.body?.name || ''),
        description: req.body?.description ? String(req.body.description) : undefined,
        extraNotes: req.body?.extraNotes ? String(req.body.extraNotes) : undefined,
      });
      sendSuccess(res, result, `Portada de grupo muscular generada con ${result.model}.`);
    } catch (error) {
      next(error);
    }
  }
}
