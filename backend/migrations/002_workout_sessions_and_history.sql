-- ============================================================================
-- KYNECTIA DATABASE MIGRATION: 002_workout_sessions_and_history.sql
-- Sesiones de entrenamiento en vivo, historial detallado de series y sobrecarga progresiva
-- ============================================================================

CREATE TABLE IF NOT EXISTS workout_sessions (
    id SERIAL PRIMARY KEY,
    user_id INT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    routine_id INT REFERENCES workout_routines(id) ON DELETE SET NULL,
    routine_name VARCHAR(150) NOT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'in_progress', -- 'in_progress', 'completed', 'cancelled'
    started_at TIMESTAMP WITH TIME ZONE DEFAULT NOW(),
    ended_at TIMESTAMP WITH TIME ZONE,
    duration_seconds INT DEFAULT 0,
    total_volume_kg NUMERIC(10,2) DEFAULT 0,
    total_sets_completed INT DEFAULT 0,
    source VARCHAR(30) DEFAULT 'mobile', -- 'mobile', 'tv_standalone', 'tv_companion'
    notes TEXT,
    created_at TIMESTAMP WITH TIME ZONE DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE DEFAULT NOW()
);

CREATE TRIGGER trg_workout_sessions_updated_at
BEFORE UPDATE ON workout_sessions
FOR EACH ROW EXECUTE FUNCTION set_updated_at_timestamp();

CREATE INDEX IF NOT EXISTS idx_workout_sessions_user_status ON workout_sessions(user_id, status);
CREATE INDEX IF NOT EXISTS idx_workout_sessions_created ON workout_sessions(created_at DESC);
CREATE INDEX IF NOT EXISTS idx_workout_sessions_routine ON workout_sessions(routine_id);

CREATE TABLE IF NOT EXISTS workout_session_sets (
    id SERIAL PRIMARY KEY,
    session_id INT NOT NULL REFERENCES workout_sessions(id) ON DELETE CASCADE,
    user_id INT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    exercise_id INT REFERENCES exercises(id) ON DELETE SET NULL,
    exercise_name VARCHAR(150) NOT NULL,
    set_number INT NOT NULL,
    reps INT NOT NULL DEFAULT 10,
    weight_kg NUMERIC(6,2) NOT NULL DEFAULT 0,
    rest_seconds INT DEFAULT 60,
    is_completed BOOLEAN DEFAULT TRUE,
    completed_at TIMESTAMP WITH TIME ZONE DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_workout_session_sets_session ON workout_session_sets(session_id);
CREATE INDEX IF NOT EXISTS idx_workout_session_sets_user_exercise ON workout_session_sets(user_id, exercise_id, completed_at DESC);
