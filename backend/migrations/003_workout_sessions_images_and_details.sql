-- ============================================================================
-- KYNECTIA DATABASE MIGRATION: 003_workout_sessions_images_and_details.sql
-- Añadir URLs de imágenes y conteo de ejercicios para historial visual
-- ============================================================================

ALTER TABLE workout_sessions ADD COLUMN IF NOT EXISTS cover_image_url VARCHAR(500);
ALTER TABLE workout_sessions ADD COLUMN IF NOT EXISTS total_exercises_completed INT DEFAULT 0;
ALTER TABLE workout_session_sets ADD COLUMN IF NOT EXISTS exercise_image_url VARCHAR(500);

