-- Agrega soporte de contraseña con hash bcrypt para usuarios desarrolladores en la tabla users.
-- Los usuarios que inician sesión con Google mantienen password_hash = NULL.
ALTER TABLE users
  ADD COLUMN IF NOT EXISTS password_hash TEXT;
