import { Router } from 'express';
import { z } from 'zod';
import multer from 'multer';
import path from 'path';
import fs from 'fs';
import { ExercisesController } from './exercises.controller';
import { requireAuth, requirePermission } from '../../middleware/auth';
import { validateRequest } from '../../middleware/validate';

const router = Router();

// Directorio de almacenamiento seguro para videos de ejercicios
const videosDirectory = path.resolve(__dirname, '../../../uploads/videos');
if (!fs.existsSync(videosDirectory)) {
  fs.mkdirSync(videosDirectory, { recursive: true });
}

const videoStorage = multer.diskStorage({
  destination: (_req, _file, cb) => {
    cb(null, videosDirectory);
  },
  filename: (_req, file, cb) => {
    const ext = path.extname(file.originalname).toLowerCase();
    const sanitizedBase = path
      .basename(file.originalname, ext)
      .replace(/[^a-zA-Z0-9_-]/g, '_')
      .toLowerCase();
    const uniqueSuffix = `${Date.now()}-${Math.round(Math.random() * 1e9)}`;
    cb(null, `exercise-${sanitizedBase}-${uniqueSuffix}${ext}`);
  },
});

const uploadVideo = multer({
  storage: videoStorage,
  limits: { fileSize: 100 * 1024 * 1024 }, // 100 MB máximo por video
  fileFilter: (_req, file, cb) => {
    const allowed = ['video/mp4', 'video/webm', 'video/quicktime', 'video/x-matroska', 'video/ogg'];
    if (allowed.includes(file.mimetype) || file.mimetype.startsWith('video/')) {
      cb(null, true);
    } else {
      cb(new Error(`Tipo de archivo no permitido. Solo se aceptan videos (mp4, webm, mov, etc.). Tipo recibido: ${file.mimetype}`));
    }
  },
});

const createExerciseSchema = z.object({
  name: z.string().min(2, 'El nombre debe tener al menos 2 caracteres'),
  nameEn: z.string().max(160).optional().or(z.literal('')),
  description: z.string().optional(),
  executionInstructions: z.string().optional(),
  difficultyLevel: z.enum(['beginner', 'intermediate', 'advanced']),
  exerciseType: z.enum(['strength', 'cardio', 'flexibility', 'hiit', 'plyometric']),
  demoImageUrl: z.string().optional().or(z.literal('')),
  demoVideoUrl: z.string().optional().or(z.literal('')),
  safetyRecommendations: z.string().optional(),
  videoPrompt: z.string().optional(),
  videoPromptGender: z.enum(['hombre', 'mujer']).optional(),
  publicationStatus: z.enum(['draft', 'published', 'archived']).optional(),
  isActive: z.boolean().optional(),
  primaryMuscleGroupId: z.number().int().positive('El grupo muscular primario es obligatorio'),
  secondaryMuscleGroupIds: z.array(z.number().int().positive()).optional(),
  equipmentIds: z.array(z.number().int().positive()).optional(),
});

const updateExerciseSchema = createExerciseSchema.partial();

const toggleActiveSchema = z.object({
  isActive: z.boolean(),
});

const autofillExerciseSchema = z.object({
  name: z.string().trim().min(2, 'Ingresa al menos 2 caracteres en el nombre del ejercicio'),
  primaryMuscleGroupId: z.coerce.number().int().positive().nullable().optional(),
});

const geminiConfigSchema = z.object({
  apiKey: z.string().trim().min(10, 'La API Key de Gemini parece inválida').optional(),
  model: z.string().trim().min(3).optional(),
});

const geminiTestSchema = z.object({
  apiKey: z.string().trim().optional(),
  model: z.string().trim().optional(),
});

const suggestByMuscleSchema = z.object({
  primaryMuscleGroupId: z.coerce.number().int().positive('Selecciona un grupo muscular válido'),
  count: z.coerce.number().int().min(3).max(15).optional().default(8),
  difficultyLevel: z.enum(['beginner', 'intermediate', 'advanced']).nullable().optional(),
  focusNotes: z.string().max(240).nullable().optional(),
});

const bulkCreateExercisesSchema = z.object({
  exercises: z.array(createExerciseSchema).min(1, 'Selecciona al menos un ejercicio para añadir').max(20),
});

const generateVideoPromptSchema = z.object({
  exerciseId: z.coerce.number().int().positive().nullable().optional(),
  name: z.string().trim().min(2, 'Ingresa al menos 2 caracteres en el nombre del ejercicio'),
  gender: z.enum(['hombre', 'mujer']).default('hombre'),
  primaryMuscleGroupId: z.coerce.number().int().positive().nullable().optional(),
  primaryMuscleName: z.string().nullable().optional(),
  secondaryMuscleGroupIds: z.array(z.coerce.number().int().positive()).optional(),
  equipmentIds: z.array(z.coerce.number().int().positive()).optional(),
  difficultyLevel: z.string().nullable().optional(),
  exerciseType: z.string().nullable().optional(),
  executionInstructions: z.string().nullable().optional(),
  safetyRecommendations: z.string().nullable().optional(),
});

const saveThumbnailSchema = z.object({
  imageBase64: z.string().min(100, 'La captura en base64 es obligatoria'),
});

router.get('/', ExercisesController.list);

// Configuración de Gemini AI (API Key y modelo) — debe ir antes de /:id
router.get('/gemini-config', requireAuth, requirePermission('exercises:manage'), ExercisesController.getGeminiConfig);
router.put('/gemini-config', requireAuth, requirePermission('exercises:manage'), validateRequest({ body: geminiConfigSchema }), ExercisesController.saveGeminiConfig);
router.post('/gemini-test', requireAuth, requirePermission('exercises:manage'), validateRequest({ body: geminiTestSchema }), ExercisesController.testGeminiConfig);

// Búsqueda y autocompletado inteligente exclusivamente con Gemini AI
router.post('/autofill', requireAuth, requirePermission('exercises:manage'), validateRequest({ body: autofillExerciseSchema }), ExercisesController.autofill);

// Generación y almacenamiento del prompt para Google Flow (video con logo Kynectia)
router.post('/generate-video-prompt', requireAuth, requirePermission('exercises:manage'), validateRequest({ body: generateVideoPromptSchema }), ExercisesController.generateVideoPrompt);

// Sugerencias IA por músculo (excluyendo existentes) y creación múltiple rápida
router.get('/by-muscle-existing/:muscleId', requireAuth, requirePermission('exercises:manage'), ExercisesController.getExistingByMuscle);
router.post('/suggest-by-muscle', requireAuth, requirePermission('exercises:manage'), validateRequest({ body: suggestByMuscleSchema }), ExercisesController.suggestByMuscle);
router.post('/bulk-create', requireAuth, requirePermission('exercises:manage'), validateRequest({ body: bulkCreateExercisesSchema }), ExercisesController.bulkCreate);

// Gestión y carga de videos (rutas estáticas antes de /:id)
router.post('/upload-video', requireAuth, requirePermission('exercises:manage'), uploadVideo.single('video'), ExercisesController.uploadVideo);
router.post('/delete-video-file', requireAuth, requirePermission('exercises:manage'), ExercisesController.deleteVideoFile);

router.get('/:id', ExercisesController.getById);

// Guardar captura de video como imagen demostrativa desde App Móvil o Android TV (si no tiene imagen)
router.post('/:id/thumbnail', validateRequest({ body: saveThumbnailSchema }), ExercisesController.saveThumbnail);
router.delete('/:id/video', requireAuth, requirePermission('exercises:manage'), ExercisesController.deleteExerciseVideo);

router.post('/', requireAuth, requirePermission('exercises:manage'), validateRequest({ body: createExerciseSchema }), ExercisesController.create);
router.put('/:id', requireAuth, requirePermission('exercises:manage'), validateRequest({ body: updateExerciseSchema }), ExercisesController.update);
router.patch('/:id/toggle-active', requireAuth, requirePermission('exercises:manage'), validateRequest({ body: toggleActiveSchema }), ExercisesController.toggleActive);
router.delete('/:id', requireAuth, requirePermission('exercises:manage'), ExercisesController.delete);

export default router;
