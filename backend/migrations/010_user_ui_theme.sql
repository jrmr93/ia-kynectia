-- Migración 010: Tema visual y modo claro/oscuro persistido por cuenta de usuario
ALTER TABLE users
  ADD COLUMN IF NOT EXISTS ui_theme VARCHAR(64) NOT NULL DEFAULT 'default';

ALTER TABLE users
  ADD COLUMN IF NOT EXISTS theme_mode VARCHAR(16) NOT NULL DEFAULT 'dark';
