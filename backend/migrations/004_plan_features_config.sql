-- Migración 004: Configuración granular de características y límites por plan de suscripción
ALTER TABLE plans
ADD COLUMN IF NOT EXISTS features_config JSONB NOT NULL DEFAULT '{
  "allowVideoPlayback": true,
  "allowInstructions": true,
  "allowSafetyRecommendations": true,
  "allowWorkoutHistory": true,
  "allowTvMonitor": true,
  "allowCustomRoutines": true,
  "maxCustomRoutines": null,
  "maxWeeklyWorkouts": null
}'::jsonb;

-- Valores iniciales diferenciados según ciclo del plan
UPDATE plans
SET features_config = '{
  "allowVideoPlayback": false,
  "allowInstructions": true,
  "allowSafetyRecommendations": false,
  "allowWorkoutHistory": true,
  "allowTvMonitor": false,
  "allowCustomRoutines": true,
  "maxCustomRoutines": 2,
  "maxWeeklyWorkouts": 3
}'::jsonb
WHERE billing_cycle = 'free';

UPDATE plans
SET features_config = '{
  "allowVideoPlayback": true,
  "allowInstructions": true,
  "allowSafetyRecommendations": true,
  "allowWorkoutHistory": true,
  "allowTvMonitor": true,
  "allowCustomRoutines": true,
  "maxCustomRoutines": 10,
  "maxWeeklyWorkouts": null
}'::jsonb
WHERE billing_cycle IN ('monthly', 'quarterly', 'biannual');

UPDATE plans
SET features_config = '{
  "allowVideoPlayback": true,
  "allowInstructions": true,
  "allowSafetyRecommendations": true,
  "allowWorkoutHistory": true,
  "allowTvMonitor": true,
  "allowCustomRoutines": true,
  "maxCustomRoutines": null,
  "maxWeeklyWorkouts": null
}'::jsonb
WHERE billing_cycle = 'annual';
