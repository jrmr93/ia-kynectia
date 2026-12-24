import { Request, Response, NextFunction } from 'express';
import { AdsService } from './ads.service';
import { RoutineCoverAiService } from '../ai/routineCoverAi.service';
import { sendSuccess, parseIdParam } from '../../utils/response';

export class AdsController {
  static async listActive(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const placement = req.query.placement ? String(req.query.placement) : undefined;
      const result = await AdsService.listActive(placement);
      sendSuccess(res, result, 'Publicidad activa obtenida.');
    } catch (error) {
      next(error);
    }
  }

  static async recordImpression(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const id = parseIdParam(req.params.id);
      const result = await AdsService.recordImpression(id);
      sendSuccess(res, result, 'Impresión registrada.');
    } catch (error) {
      next(error);
    }
  }

  static async recordClick(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const id = parseIdParam(req.params.id);
      const result = await AdsService.recordClick(id);
      sendSuccess(res, result, 'Clic registrado.');
    } catch (error) {
      next(error);
    }
  }

  static async getSettings(_req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const settings = await AdsService.getSettings();
      sendSuccess(res, settings, 'Configuración de publicidad obtenida.');
    } catch (error) {
      next(error);
    }
  }

  static async updateSettings(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const settings = await AdsService.updateSettings(req.body, req.admin?.id, req.admin?.email);
      sendSuccess(res, settings, 'Configuración de publicidad guardada.');
    } catch (error) {
      next(error);
    }
  }

  static async list(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const { placement, isActive } = req.query;
      const ads = await AdsService.list(
        placement as string,
        isActive !== undefined ? isActive === 'true' : undefined
      );
      sendSuccess(res, ads, 'Anuncios publicitarios obtenidos.');
    } catch (error) {
      next(error);
    }
  }

  static async getById(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const id = parseIdParam(req.params.id);
      const ad = await AdsService.getById(id);
      sendSuccess(res, ad, 'Detalle del anuncio obtenido.');
    } catch (error) {
      next(error);
    }
  }

  static async create(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const ad = await AdsService.create(req.body, req.admin?.id, req.admin?.email);
      sendSuccess(res, ad, 'Anuncio publicitario creado.', 201);
    } catch (error) {
      next(error);
    }
  }

  static async update(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const id = parseIdParam(req.params.id);
      const ad = await AdsService.update(id, req.body, req.admin?.id, req.admin?.email);
      sendSuccess(res, ad, 'Anuncio actualizado.');
    } catch (error) {
      next(error);
    }
  }

  static async toggleActive(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const id = parseIdParam(req.params.id);
      const { isActive } = req.body;
      const ad = await AdsService.toggleActive(id, isActive, req.admin?.id, req.admin?.email);
      sendSuccess(res, ad, `Anuncio ${isActive ? 'activado' : 'desactivado'}.`);
    } catch (error) {
      next(error);
    }
  }

  static async delete(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const id = parseIdParam(req.params.id);
      const result = await AdsService.delete(id, req.admin?.id, req.admin?.email);
      sendSuccess(res, result, result.message);
    } catch (error) {
      next(error);
    }
  }

  static async generateCover(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const result = await RoutineCoverAiService.generateAdCover({
        title: String(req.body?.title || ''),
        description: req.body?.description ? String(req.body.description) : undefined,
        placement: req.body?.placement ? String(req.body.placement) : undefined,
        includeText: Boolean(req.body?.includeText),
        extraNotes: req.body?.extraNotes ? String(req.body.extraNotes) : undefined,
      });
      sendSuccess(res, result, `Imagen publicitaria generada con ${result.model}.`);
    } catch (error) {
      next(error);
    }
  }
}
