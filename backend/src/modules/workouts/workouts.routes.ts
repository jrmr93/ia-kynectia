import { Router } from 'express';
import { z } from 'zod';
import { WorkoutsController } from './workouts.controller';
import { requireAuth, requirePermission } from '../../middleware/auth';
import { validateRequest } from '../../middleware/validate';

const router = Router();

const routineExerciseItemSchema = z.object({
  exerciseId: z.coerce.number().int().positive(),
  sequenceOrder: z.coerce.number().int().positive(),
  sets: z.coerce.number().int().positive(),
  reps: z.coerce.number().int().positive(),
  durationSeconds: z.coerce.number().int().nonnegative().nullable().optional().transform((v) => v ?? 0),
  restSeconds: z.coerce.number().int().nonnegative().nullable().optional().transform((v) => v ?? 60),
  recommendedWeightKg: z.coerce.number().nonnegative().nullable().optional().transform((v) => v ?? 0),
  specificInstructions: z.string().nullable().optional().transform((v) => v ?? ''),
});

const createWorkoutSchema = z.object({
  name: z.string().trim().min(2, 'El nombre debe tener al menos 2 caracteres'),
  description: z.string().nullable().optional().transform((v) => v ?? ''),
  coverImageUrl: z.string().trim().nullable().optional().transform((v) => v ?? ''),
  goal: z.string().trim().min(2, 'El objetivo es obligatorio'),
  difficultyLevel: z.enum(['beginner', 'intermediate', 'advanced']),
  category: z.string().trim().min(2, 'La categoría es obligatoria'),
  estimatedDurationMinutes: z.coerce.number().int().positive(),
  publicationStatus: z.enum(['draft', 'published', 'archived']).optional(),
  isActive: z.boolean().optional(),
  exercises: z.array(routineExerciseItemSchema).default([]),
});

const updateWorkoutSchema = createWorkoutSchema.partial();

const statusSchema = z.object({
  status: z.enum(['draft', 'published', 'archived']),
});

router.get('/', WorkoutsController.list);

// Rutas de Sesiones de Entrenamiento e Historial (deben ir antes de /:id)
router.get('/sessions/active', WorkoutsController.getActiveSession);
router.post('/sessions/start', WorkoutsController.startSession);
router.post('/sessions/finish', WorkoutsController.finishSession);
router.post('/sessions/cancel', WorkoutsController.cancelSession);
router.delete('/sessions/:id', WorkoutsController.deleteSession);
router.get('/user/last-performance', WorkoutsController.getLastExerciseLogs);
router.get('/user/history', WorkoutsController.getUserHistory);
router.get('/user/my-routines', WorkoutsController.getMyRoutines);
router.post('/user/my-routines', WorkoutsController.addMyRoutine);
router.put('/user/my-routines/reorder', WorkoutsController.reorderMyRoutines);
router.put('/user/my-routines/:routineId/exercises', WorkoutsController.updateMyRoutineExercises);
router.delete('/user/my-routines/:routineId', WorkoutsController.removeMyRoutine);
router.post('/user/cyclic-setting', WorkoutsController.setCyclicRoutinesSetting);
router.get('/admin/sessions', WorkoutsController.getAllSessionsAdmin);
router.post('/admin/sessions/bulk-delete', requireAuth, WorkoutsController.bulkDeleteSessionsAdmin);

router.post('/autofill', requireAuth, requirePermission('routines:manage'), WorkoutsController.autofill);
router.post('/suggest', requireAuth, requirePermission('routines:manage'), WorkoutsController.suggest);
router.post('/bulk-create', requireAuth, requirePermission('routines:manage'), WorkoutsController.bulkCreate);
router.get('/cover-references', requireAuth, requirePermission('routines:manage'), WorkoutsController.listCoverReferences);
router.post('/generate-cover', requireAuth, requirePermission('routines:manage'), WorkoutsController.generateCover);

router.get('/:id', WorkoutsController.getById);
router.post('/', requireAuth, requirePermission('routines:manage'), validateRequest({ body: createWorkoutSchema }), WorkoutsController.create);
router.put('/:id', requireAuth, requirePermission('routines:manage'), validateRequest({ body: updateWorkoutSchema }), WorkoutsController.update);
router.patch('/:id/status', requireAuth, requirePermission('routines:manage'), validateRequest({ body: statusSchema }), WorkoutsController.setStatus);
router.delete('/:id', requireAuth, requirePermission('routines:manage'), WorkoutsController.delete);

export default router;
