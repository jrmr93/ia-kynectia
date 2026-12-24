import { Request, Response, NextFunction } from 'express';
import { EquipmentService } from './equipment.service';
import { CatalogAiService } from '../ai/catalogAi.service';
import { RoutineCoverAiService } from '../ai/routineCoverAi.service';
import { sendSuccess, parseIdParam } from '../../utils/response';

export class EquipmentController {
  static async list(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const { search, category, isActive } = req.query;
      const items = await EquipmentService.list(
        search as string,
        category as string,
        isActive !== undefined ? isActive === 'true' : undefined
      );
      sendSuccess(res, items, 'Implementos deportivos obtenidos correctamente.');
    } catch (error) {
      next(error);
    }
  }

  static async getById(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const id = parseIdParam(req.params.id);
      const item = await EquipmentService.getById(id);
      sendSuccess(res, item, 'Detalle del implemento obtenido.');
    } catch (error) {
      next(error);
    }
  }

  static async create(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const item = await EquipmentService.create(req.body, req.admin?.id, req.admin?.email);
      sendSuccess(res, item, 'Implemento registrado con éxito.', 201);
    } catch (error) {
      next(error);
    }
  }

  static async update(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const id = parseIdParam(req.params.id);
      const item = await EquipmentService.update(id, req.body, req.admin?.id, req.admin?.email);
      sendSuccess(res, item, 'Implemento actualizado correctamente.');
    } catch (error) {
      next(error);
    }
  }

  static async toggleActive(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const id = parseIdParam(req.params.id);
      const { isActive } = req.body;
      const item = await EquipmentService.toggleActive(id, isActive, req.admin?.id, req.admin?.email);
      sendSuccess(res, item, `Implemento ${isActive ? 'activado' : 'desactivado'}.`);
    } catch (error) {
      next(error);
    }
  }

  static async delete(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const id = parseIdParam(req.params.id);
      const result = await EquipmentService.delete(id, req.admin?.id, req.admin?.email);
      sendSuccess(res, result, result.message);
    } catch (error) {
      next(error);
    }
  }

  static async autofill(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const result = await CatalogAiService.autofillEquipment(String(req.body?.name || ''));
      sendSuccess(res, result, 'Información del implemento generada con Gemini AI.');
    } catch (error) {
      next(error);
    }
  }

  static async suggest(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const result = await CatalogAiService.suggestEquipment(
        req.body?.count,
        req.body?.category,
        req.body?.focusNotes
      );
      sendSuccess(res, result, `Se sugirieron ${result.suggestions.length} implementos nuevos.`);
    } catch (error) {
      next(error);
    }
  }

  static async bulkCreate(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const result = await CatalogAiService.bulkCreateEquipment(
        Array.isArray(req.body?.items) ? req.body.items : [],
        req.admin?.id,
        req.admin?.email
      );
      sendSuccess(res, result, `Se añadieron ${result.created.length} implemento(s).`, 201);
    } catch (error) {
      next(error);
    }
  }

  static async generateCover(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const result = await RoutineCoverAiService.generateEquipmentCover({
        name: String(req.body?.name || ''),
        category: req.body?.category ? String(req.body.category) : undefined,
        description: req.body?.description ? String(req.body.description) : undefined,
        extraNotes: req.body?.extraNotes ? String(req.body.extraNotes) : undefined,
      });
      sendSuccess(res, result, `Portada de implemento generada con ${result.model}.`);
    } catch (error) {
      next(error);
    }
  }
}
