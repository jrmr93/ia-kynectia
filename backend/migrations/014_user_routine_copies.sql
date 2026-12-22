-- Soportar copias personales editables de rutinas en "Mis Rutinas"
-- sin modificar jamás las rutinas predefinidas (owner_user_id IS NULL).
ALTER TABLE workout_routines
  ADD COLUMN IF NOT EXISTS owner_user_id INT NULL REFERENCES users(id) ON DELETE CASCADE,
  ADD COLUMN IF NOT EXISTS base_routine_id INT NULL REFERENCES workout_routines(id) ON DELETE SET NULL;

CREATE INDEX IF NOT EXISTS idx_workout_routines_owner_user_id
  ON workout_routines (owner_user_id)
  WHERE owner_user_id IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_workout_routines_base_routine_id
  ON workout_routines (base_routine_id)
  WHERE base_routine_id IS NOT NULL;
