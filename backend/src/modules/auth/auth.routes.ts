import { Router } from 'express';
import { z } from 'zod';
import { AuthController } from './auth.controller';
import { requireAuth, requirePermission, requireUserAuthAllowExpired } from '../../middleware/auth';
import { validateRequest } from '../../middleware/validate';

const router = Router();

const loginSchema = z.object({
  email: z.string().trim().min(1, 'El usuario o correo es obligatorio'),
  password: z.string().min(1, 'La contraseña es obligatoria'),
});

const googleLoginSchema = z.object({
  idToken: z.string().min(10, 'Token de Google inválido'),
});

const googleConfigSchema = z.object({
  webClientId: z.string().trim().max(300).optional().default(''),
});

const onboardingSchema = z.object({
  fullName: z.string().trim().min(2).max(150).optional(),
  phone: z.string().trim().max(40).nullable().optional(),
  birthDate: z.string().trim().nullable().optional(),
  gender: z.enum(['male', 'female', 'other', 'unspecified']).optional(),
  heightCm: z.coerce.number().positive().max(260).nullable().optional(),
  weightKg: z.coerce.number().positive().max(350).nullable().optional(),
  targetWeightKg: z.coerce.number().positive().max(350).nullable().optional(),
  fitnessGoal: z.string().trim().max(50).nullable().optional(),
  fitnessLevel: z.enum(['beginner', 'intermediate', 'advanced']).optional(),
  activityLevel: z.enum(['sedentary', 'light', 'moderate', 'high']).optional(),
  trainingDaysPerWeek: z.coerce.number().int().min(1).max(7).nullable().optional(),
  preferredSessionMinutes: z.coerce.number().int().min(10).max(240).nullable().optional(),
  trainingLocation: z.enum(['gym', 'home', 'outdoor', 'mixed']).optional(),
  injuriesNotes: z.string().trim().max(1000).nullable().optional(),
  healthNotes: z.string().trim().max(1000).nullable().optional(),
});

const changePasswordSchema = z.object({
  oldPassword: z.string().min(1, 'La contraseña anterior es obligatoria'),
  newPassword: z.string().min(8, 'La nueva contraseña debe tener al menos 8 caracteres'),
});

router.post('/login', validateRequest({ body: loginSchema }), AuthController.login);
router.get('/google-config', AuthController.googleConfig);
router.put('/google-config', requireAuth, requirePermission('users:manage'), validateRequest({ body: googleConfigSchema }), AuthController.saveGoogleConfig);
router.post('/google', validateRequest({ body: googleLoginSchema }), AuthController.googleLogin);
router.put('/onboarding', requireUserAuthAllowExpired, validateRequest({ body: onboardingSchema }), AuthController.onboarding);
router.get('/me', requireAuth, AuthController.me);
router.post('/change-password', requireAuth, validateRequest({ body: changePasswordSchema }), AuthController.changePassword);
router.post('/mobile-logout', requireUserAuthAllowExpired, AuthController.mobileLogout);
router.post('/logout', requireAuth, AuthController.logout);

export default router;
