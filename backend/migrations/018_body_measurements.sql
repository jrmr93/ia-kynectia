-- Historial de peso, báscula BLE, medidas corporales y fotos de progreso por atleta
CREATE TABLE IF NOT EXISTS body_measurements (
  id SERIAL PRIMARY KEY,
  user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  weight_kg NUMERIC(6,2),
  body_fat_pct NUMERIC(5,2),
  muscle_mass_kg NUMERIC(6,2),
  neck_cm NUMERIC(5,2),
  shoulders_cm NUMERIC(5,2),
  chest_cm NUMERIC(5,2),
  waist_cm NUMERIC(5,2),
  abdomen_cm NUMERIC(5,2),
  hips_cm NUMERIC(5,2),
  left_arm_cm NUMERIC(5,2),
  right_arm_cm NUMERIC(5,2),
  left_thigh_cm NUMERIC(5,2),
  right_thigh_cm NUMERIC(5,2),
  left_calf_cm NUMERIC(5,2),
  right_calf_cm NUMERIC(5,2),
  source VARCHAR(30) NOT NULL DEFAULT 'manual',
  scale_name VARCHAR(120),
  scale_mac VARCHAR(40),
  notes TEXT,
  photo_front_url TEXT,
  photo_side_url TEXT,
  photo_back_url TEXT,
  measured_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_body_measurements_user_measured
  ON body_measurements (user_id, measured_at DESC, id DESC);
