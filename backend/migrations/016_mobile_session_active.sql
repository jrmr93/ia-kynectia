-- Migración 016: Control persistente de sesión móvil para cerrar sesión automáticamente en TV vinculada

ALTER TABLE users
  ADD COLUMN IF NOT EXISTS mobile_session_active BOOLEAN NOT NULL DEFAULT TRUE;

UPDATE users SET mobile_session_active = TRUE WHERE mobile_session_active IS NULL;
