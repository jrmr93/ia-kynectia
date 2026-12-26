import { Router } from 'express';
import { z } from 'zod';
import { NotificationsController } from './notifications.controller';
import { requireAuth, requireUserAuthAllowExpired } from '../../middleware/auth';
import { validateRequest } from '../../middleware/validate';

const router = Router();

const tokenSchema = z.object({
  token: z.string().min(20, 'Token FCM inválido'),
  platform: z.enum(['mobile', 'tv']).optional().default('mobile'),
  deviceName: z.string().max(160).optional().nullable(),
  appVersion: z.string().max(40).optional().nullable(),
});

const prefsSchema = z.object({
  new_routines: z.boolean().optional(),
  new_exercises: z.boolean().optional(),
  promotions: z.boolean().optional(),
  plan_alerts: z.boolean().optional(),
});

const sendSchema = z.object({
  title: z.string().min(2, 'El título es obligatorio').max(180),
  body: z.string().min(2, 'El mensaje es obligatorio').max(1000),
  imageUrl: z.string().max(500).optional().nullable(),
  category: z.enum(['new_routine', 'new_exercise', 'promotion', 'plan_alert', 'announcement']).default('announcement'),
  targetSegment: z.enum(['all', 'plan_free', 'plan_pro', 'plan_vip', 'user']).default('all'),
  targetUserId: z.coerce.number().int().positive().optional().nullable(),
  actionType: z.enum(['none', 'routine', 'exercise', 'exercises', 'workouts', 'progress', 'settings', 'url']).optional().default('none'),
  actionTarget: z.string().max(500).optional().nullable(),
});

const deleteHistorySchema = z.object({
  ids: z.array(z.coerce.number().int().positive()).min(1, 'Selecciona al menos una notificación.').max(500),
});

// Rutas de app móvil (firma JWT verificada; acepta JWT expirado igual que mobile-logout para no perder el token FCM)
router.post('/token', requireUserAuthAllowExpired, validateRequest({ body: tokenSchema }), NotificationsController.registerToken);
router.delete('/token', requireUserAuthAllowExpired, NotificationsController.removeToken);
router.get('/preferences', requireUserAuthAllowExpired, NotificationsController.getPreferences);
router.put('/preferences', requireUserAuthAllowExpired, validateRequest({ body: prefsSchema }), NotificationsController.updatePreferences);
router.get('/inbox', requireUserAuthAllowExpired, NotificationsController.getInbox);
router.post('/read', requireUserAuthAllowExpired, NotificationsController.markRead);

// Rutas de panel web administrador (requieren JWT administrativo vigente)
router.get('/admin/status', requireAuth, NotificationsController.adminStatus);
router.get('/admin/preview', requireAuth, NotificationsController.adminPreview);
router.get('/admin/history', requireAuth, NotificationsController.adminHistory);
router.delete('/admin/history/:id', requireAuth, NotificationsController.adminDeleteHistory);
router.post('/admin/history/delete-bulk', requireAuth, validateRequest({ body: deleteHistorySchema }), NotificationsController.adminDeleteHistory);
router.post('/admin/send', requireAuth, validateRequest({ body: sendSchema }), NotificationsController.adminSend);

export default router;
