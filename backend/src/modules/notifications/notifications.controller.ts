import { Request, Response, NextFunction } from 'express';
import { NotificationsService, NotificationCategory, NotificationSegment } from './notifications.service';
import { sendError, sendSuccess } from '../../utils/response';

export class NotificationsController {
  static async registerToken(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const userId = req.user?.id || Number(req.body?.userId);
      if (!userId || !Number.isInteger(userId) || userId <= 0) {
        sendError(res, 'Usuario no autenticado.', 401);
        return;
      }
      const { token, platform, deviceName, appVersion } = req.body;
      const result = await NotificationsService.registerToken(
        userId,
        String(token),
        platform || 'mobile',
        deviceName,
        appVersion
      );
      sendSuccess(res, result, 'Token FCM registrado correctamente.');
    } catch (error) {
      next(error);
    }
  }

  static async removeToken(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const userId = req.user?.id || Number(req.body?.userId || req.query?.userId);
      if (!userId || !Number.isInteger(userId) || userId <= 0) {
        sendError(res, 'Usuario no autenticado.', 401);
        return;
      }
      const token = (req.body?.token || req.query?.token) as string | undefined;
      const result = await NotificationsService.removeToken(userId, token);
      sendSuccess(res, result, 'Token FCM eliminado.');
    } catch (error) {
      next(error);
    }
  }

  static async getPreferences(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const userId = req.user?.id || Number(req.query?.userId);
      if (!userId || !Number.isInteger(userId) || userId <= 0) {
        sendError(res, 'Usuario no autenticado.', 401);
        return;
      }
      const prefs = await NotificationsService.getPreferences(userId);
      sendSuccess(res, prefs, 'Preferencias de notificaciones obtenidas.');
    } catch (error) {
      next(error);
    }
  }

  static async updatePreferences(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const userId = req.user?.id || Number(req.body?.userId);
      if (!userId || !Number.isInteger(userId) || userId <= 0) {
        sendError(res, 'Usuario no autenticado.', 401);
        return;
      }
      const prefs = await NotificationsService.updatePreferences(userId, req.body);
      sendSuccess(res, prefs, 'Preferencias de notificaciones guardadas.');
    } catch (error) {
      next(error);
    }
  }

  static async getInbox(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const userId = req.user?.id || Number(req.query?.userId);
      if (!userId || !Number.isInteger(userId) || userId <= 0) {
        sendError(res, 'Usuario no autenticado.', 401);
        return;
      }
      const limit = req.query.limit ? parseInt(String(req.query.limit), 10) : 30;
      const data = await NotificationsService.getInbox(userId, limit);
      sendSuccess(res, data, 'Bandeja de notificaciones obtenida.');
    } catch (error) {
      next(error);
    }
  }

  static async markRead(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const userId = req.user?.id || Number(req.body?.userId);
      if (!userId || !Number.isInteger(userId) || userId <= 0) {
        sendError(res, 'Usuario no autenticado.', 401);
        return;
      }
      const ids = Array.isArray(req.body?.ids) ? req.body.ids.map((x: any) => Number(x)) : [];
      const result = await NotificationsService.markRead(userId, ids);
      sendSuccess(res, result, 'Notificaciones marcadas como leídas.');
    } catch (error) {
      next(error);
    }
  }

  static async adminStatus(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      if (!req.admin) {
        sendError(res, 'Acceso restringido a administradores.', 403);
        return;
      }
      const status = NotificationsService.getStatus();
      const stats = await NotificationsService.getOverviewStats();
      sendSuccess(res, { ...status, stats }, 'Estado de notificaciones FCM obtenido.');
    } catch (error) {
      next(error);
    }
  }

  static async adminPreview(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      if (!req.admin) {
        sendError(res, 'Acceso restringido a administradores.', 403);
        return;
      }
      const segment = (req.query.segment as NotificationSegment) || 'all';
      const category = (req.query.category as NotificationCategory) || 'announcement';
      const targetUserId = req.query.targetUserId ? parseInt(String(req.query.targetUserId), 10) : null;
      const data = await NotificationsService.previewTarget(segment, category, targetUserId);
      sendSuccess(res, data, 'Vista previa de audiencia obtenida.');
    } catch (error) {
      next(error);
    }
  }

  static async adminSend(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      if (!req.admin) {
        sendError(res, 'Acceso restringido a administradores.', 403);
        return;
      }
      const result = await NotificationsService.sendNotification(
        req.body,
        req.admin.id,
        req.admin.email
      );
      sendSuccess(
        res,
        result,
        result.totalTargetedTokens === 0
          ? 'Notificación registrada (no había dispositivos móviles registrados para esta audiencia).'
          : `Notificación enviada: ${result.sentCount} entregada(s), ${result.failedCount} fallida(s).`,
        201
      );
    } catch (error) {
      next(error);
    }
  }

  static async adminHistory(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      if (!req.admin) {
        sendError(res, 'Acceso restringido a administradores.', 403);
        return;
      }
      const limit = req.query.limit ? parseInt(String(req.query.limit), 10) : 50;
      const rows = await NotificationsService.listHistory(limit);
      sendSuccess(res, rows, 'Historial de notificaciones obtenido.');
    } catch (error) {
      next(error);
    }
  }

  static async adminDeleteHistory(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      if (!req.admin) {
        sendError(res, 'Acceso restringido a administradores.', 403);
        return;
      }
      const singleId = req.params?.id ? parseInt(String(req.params.id), 10) : NaN;
      const bodyIds: number[] = Array.isArray(req.body?.ids) ? req.body.ids.map((x: any) => Number(x)) : [];
      const ids = Number.isInteger(singleId) && singleId > 0 ? [singleId] : bodyIds;
      const result = await NotificationsService.deleteHistory(ids, req.admin.id, req.admin.email);
      if (result.deletedCount === 0) {
        sendError(res, 'No se encontraron registros para eliminar.', 404);
        return;
      }
      sendSuccess(
        res,
        result,
        result.deletedCount === 1
          ? 'Notificación eliminada del historial.'
          : `${result.deletedCount} notificaciones eliminadas del historial.`
      );
    } catch (error) {
      next(error);
    }
  }
}
