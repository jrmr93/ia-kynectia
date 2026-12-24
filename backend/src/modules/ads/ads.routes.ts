import { Router } from 'express';
import { z } from 'zod';
import { AdsController } from './ads.controller';
import { requireAuth, requirePermission } from '../../middleware/auth';
import { validateRequest } from '../../middleware/validate';

const router = Router();

const adSchema = z.object({
  title: z.string().min(2, 'El título debe tener al menos 2 caracteres'),
  description: z.string().optional(),
  mediaUrl: z.string().min(1, 'La imagen multimedia es obligatoria'),
  destinationUrl: z.string().url('Debe ser una URL de destino válida').optional().or(z.literal('')),
  placement: z.enum(['banner_home', 'interstitial_workout', 'sidebar', 'footer']),
  priority: z.number().int().min(1).default(1),
  startsAt: z.string(),
  endsAt: z.string(),
  isActive: z.boolean().optional(),
});

const toggleActiveSchema = z.object({
  isActive: z.boolean(),
});

const adsSettingsSchema = z.object({
  enabled: z.boolean().optional(),
  intervalSeconds: z.coerce.number().int().min(15).max(86400).optional(),
  minDisplaySeconds: z.coerce.number().int().min(0).max(60).optional(),
  showOnMobile: z.boolean().optional(),
  showOnTv: z.boolean().optional(),
});

// Rutas públicas para apps móvil y TV (solo lectura de activos + contadores)
router.get('/active', AdsController.listActive);
router.post('/:id/impression', AdsController.recordImpression);
router.post('/:id/click', AdsController.recordClick);

router.use(requireAuth);

router.get('/settings', AdsController.getSettings);
router.put('/settings', requirePermission('ads:manage'), validateRequest({ body: adsSettingsSchema }), AdsController.updateSettings);
router.get('/', AdsController.list);
router.post('/generate-cover', requirePermission('ads:manage'), AdsController.generateCover);
router.get('/:id', AdsController.getById);
router.post('/', requirePermission('ads:manage'), validateRequest({ body: adSchema }), AdsController.create);
router.put('/:id', requirePermission('ads:manage'), validateRequest({ body: adSchema.partial() }), AdsController.update);
router.patch('/:id/toggle-active', requirePermission('ads:manage'), validateRequest({ body: toggleActiveSchema }), AdsController.toggleActive);
router.delete('/:id', requirePermission('ads:manage'), AdsController.delete);

export default router;
