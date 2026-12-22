-- Migración 015: Autenticación exclusiva con Google para atletas y perfil de estado físico / onboarding

ALTER TABLE users
  ADD COLUMN IF NOT EXISTS auth_provider VARCHAR(20) NOT NULL DEFAULT 'manual',
  ADD COLUMN IF NOT EXISTS google_sub VARCHAR(255),
  ADD COLUMN IF NOT EXISTS registered_platform VARCHAR(40),
  ADD COLUMN IF NOT EXISTS last_login_at TIMESTAMPTZ,
  ADD COLUMN IF NOT EXISTS onboarding_completed BOOLEAN NOT NULL DEFAULT FALSE,
  ADD COLUMN IF NOT EXISTS onboarding_completed_at TIMESTAMPTZ,
  ADD COLUMN IF NOT EXISTS terms_accepted_at TIMESTAMPTZ,
  ADD COLUMN IF NOT EXISTS fitness_level VARCHAR(20),
  ADD COLUMN IF NOT EXISTS activity_level VARCHAR(30),
  ADD COLUMN IF NOT EXISTS target_weight_kg NUMERIC(5,2),
  ADD COLUMN IF NOT EXISTS training_days_per_week SMALLINT,
  ADD COLUMN IF NOT EXISTS preferred_session_minutes SMALLINT,
  ADD COLUMN IF NOT EXISTS training_location VARCHAR(30),
  ADD COLUMN IF NOT EXISTS injuries_notes TEXT,
  ADD COLUMN IF NOT EXISTS health_notes TEXT;

CREATE UNIQUE INDEX IF NOT EXISTS idx_users_google_sub_unique
  ON users (google_sub)
  WHERE google_sub IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_users_auth_provider
  ON users (auth_provider);

-- Marcar desarrolladores existentes como onboarding completado para no bloquear su flujo actual
UPDATE users
SET onboarding_completed = TRUE,
    onboarding_completed_at = COALESCE(onboarding_completed_at, NOW()),
    auth_provider = 'manual'
WHERE user_type = 'desarrollador';
