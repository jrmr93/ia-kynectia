-- Agregar nombre en inglés de cada ejercicio
ALTER TABLE exercises
  ADD COLUMN IF NOT EXISTS name_en VARCHAR(160) NULL;
