-- Báscula Bluetooth vinculada por usuario (compartida bidireccionalmente entre Mobile y TV)
ALTER TABLE users
  ADD COLUMN IF NOT EXISTS paired_scale_mac VARCHAR(40),
  ADD COLUMN IF NOT EXISTS paired_scale_name VARCHAR(120);
