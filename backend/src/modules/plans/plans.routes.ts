import { Router } from 'express';
import { z } from 'zod';
import { PlansController } from './plans.controller';
import { requireAuth, requirePermission } from '../../middleware/auth';
import { validateRequest } from '../../middleware/validate';

const router = Router();

const featuresConfigSchema = z.object({
  allowVideoPlayback: z.boolean().optional(),
  allowHdOfflineMedia: z.boolean().optional(),
  allowInstructions: z.boolean().optional(),
  allowSafetyRecommendations: z.boolean().optional(),
  allowExerciseCatalogFilter: z.boolean().optional(),
  allowCustomRoutines: z.boolean().optional(),
  allowCyclicRoutines: z.boolean().optional(),
  allowProgressiveOverload: z.boolean().optional(),
  allowRestTimerCustomization: z.boolean().optional(),
  allowAiRoutineSuggestions: z.boolean().optional(),
  allowWorkoutHistory: z.boolean().optional(),
  allowBodyMeasurements: z.boolean().optional(),
  allowBleScale: z.boolean().optional(),
  allowProgressPhotos: z.boolean().optional(),
  allowBodyProgressCharts: z.boolean().optional(),
  allowNutritionModule: z.boolean().optional(),
  allowReminders: z.boolean().optional(),
  allowTvMonitor: z.boolean().optional(),
  allowTvRemoteMapping: z.boolean().optional(),
  allowMusicPlayer: z.boolean().optional(),
  allowSpotifyIntegration: z.boolean().optional(),
  allowCustomThemes: z.boolean().optional(),
  allowAdFreeExperience: z.boolean().optional(),
  allowPrioritySupport: z.boolean().optional(),
  maxCustomRoutines: z.number().int().min(1).nullable().optional(),
  maxWeeklyWorkouts: z.number().int().min(1).nullable().optional(),
  maxBodyMeasurementsPerMonth: z.number().int().min(0).nullable().optional(),
  maxProgressPhotosPerMonth: z.number().int().min(0).nullable().optional(),
  maxTvDevices: z.number().int().min(1).nullable().optional(),
  maxReminders: z.number().int().min(0).nullable().optional(),
});

const planSchema = z.object({
  name: z.string().min(2, 'El nombre debe tener al menos 2 caracteres'),
  description: z.string().optional(),
  billingCycle: z.enum(['monthly', 'quarterly', 'biannual', 'annual', 'free']),
  price: z.number().min(0, 'El precio no puede ser negativo'),
  currency: z.string().length(3).optional(),
  benefits: z.array(z.string()).optional(),
  featuresConfig: featuresConfigSchema.optional(),
  isActive: z.boolean().optional(),
  discountPercent: z.number().min(0).max(100).optional(),
  promoEndDate: z.string().optional(),
});

const assignSubscriptionSchema = z.object({
  userId: z.coerce.number().int().positive(),
  planId: z.coerce.number().int().positive(),
});

const toggleActiveSchema = z.object({
  isActive: z.boolean(),
});

const updateSubscriptionSchema = z.object({
  planId: z.coerce.number().int().positive().optional(),
  startDate: z.string().min(4).optional(),
  endDate: z.string().min(4).optional(),
  status: z.enum(['active', 'expired', 'canceled']).optional(),
  notes: z.string().nullable().optional(),
});

router.use(requireAuth);

router.get('/subscriptions', PlansController.listSubscriptions);
router.put(
  '/subscriptions/:id',
  requirePermission('plans:manage'),
  validateRequest({ body: updateSubscriptionSchema }),
  PlansController.updateSubscription
);
router.post(
  '/subscriptions/assign',
  requirePermission('plans:manage'),
  validateRequest({ body: assignSubscriptionSchema }),
  PlansController.assignUserPlan
);
router.get('/', PlansController.list);
router.get('/:id', PlansController.getById);
router.post('/', requirePermission('plans:manage'), validateRequest({ body: planSchema }), PlansController.create);
router.put('/:id', requirePermission('plans:manage'), validateRequest({ body: planSchema.partial() }), PlansController.update);
router.patch('/:id/toggle-active', requirePermission('plans:manage'), validateRequest({ body: toggleActiveSchema }), PlansController.toggleActive);
router.delete('/:id', requirePermission('plans:manage'), PlansController.delete);

export default router;
