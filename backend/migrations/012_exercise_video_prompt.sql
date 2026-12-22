-- Migración 012: Almacenar prompt de generación de video para Google Flow y género del atleta en ejercicios
ALTER TABLE exercises
  ADD COLUMN IF NOT EXISTS video_prompt TEXT NULL,
  ADD COLUMN IF NOT EXISTS video_prompt_gender VARCHAR(10) NOT NULL DEFAULT 'hombre';

ALTER TABLE exercises
  DROP CONSTRAINT IF EXISTS chk_exercises_video_prompt_gender;

ALTER TABLE exercises
  ADD CONSTRAINT chk_exercises_video_prompt_gender
  CHECK (video_prompt_gender IN ('hombre', 'mujer'));
