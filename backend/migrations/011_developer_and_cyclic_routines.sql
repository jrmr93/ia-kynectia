-- Migración 011: Tipo de usuario (atleta/desarrollador), modo de conexión global de apps (internet/lan),
-- lista ordenada "Mis Rutinas" (user_my_routines) y rutinas cíclicas con memoria de última rutina completada.

ALTER TABLE users
  ADD COLUMN IF NOT EXISTS user_type VARCHAR(32) NOT NULL DEFAULT 'atleta',
  ADD COLUMN IF NOT EXISTS cyclic_routines_enabled BOOLEAN NOT NULL DEFAULT FALSE,
  ADD COLUMN IF NOT EXISTS last_completed_routine_id INT NULL,
  ADD COLUMN IF NOT EXISTS last_completed_routine_name VARCHAR(200) NULL;

-- Asignar usuario actual (id = 1, Carlos Mendoza) como desarrollador para pruebas del sistema
UPDATE users SET user_type = 'desarrollador' WHERE id = 1;

CREATE TABLE IF NOT EXISTS app_settings (
  setting_key VARCHAR(64) PRIMARY KEY,
  setting_value TEXT NOT NULL,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

INSERT INTO app_settings (setting_key, setting_value)
VALUES ('app_connection_mode', 'internet')
ON CONFLICT (setting_key) DO NOTHING;

CREATE TABLE IF NOT EXISTS user_my_routines (
  id SERIAL PRIMARY KEY,
  user_id INT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  routine_id INT NOT NULL REFERENCES workout_routines(id) ON DELETE CASCADE,
  sort_order INT NOT NULL DEFAULT 0,
  added_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  UNIQUE (user_id, routine_id)
);

CREATE INDEX IF NOT EXISTS idx_user_my_routines_user_order
  ON user_my_routines (user_id, sort_order ASC, added_at ASC);

ALTER TABLE app_settings OWNER TO kynectia;
ALTER TABLE user_my_routines OWNER TO kynectia;
ALTER SEQUENCE IF EXISTS user_my_routines_id_seq OWNER TO kynectia;
