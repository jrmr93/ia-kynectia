---
description: Arquitectura de despliegue en contenedor Proxmox (192.168.20.8), base de datos PostgreSQL remota y flujo obligatorio de trabajo para Kynectia.
---

# Reglas de Despliegue y Entorno — Kynectia

## 1. Servidor de Producción / Contenedor Proxmox (`192.168.20.8`)
Todo el backend, la base de datos PostgreSQL y el panel web admin viven y se ejecutan en el contenedor LXC Proxmox:

- **Host / IP**: `192.168.20.8` (Debian 13)
- **Acceso SSH**: `ssh root@192.168.20.8` (autenticación por clave pública `~/.ssh/id_ed25519` ya configurada; NO requiere contraseña).
- **Base de Datos PostgreSQL (puerto `5432`)**:
  - Motor: PostgreSQL 17 local dentro del contenedor.
  - Base de datos: `kynectia_db`
  - Usuario propietario: `kynectia`
  - Conexión rápida desde SSH: `su - postgres -c "psql -d kynectia_db"`
- **Backend API (puerto `4000`)**:
  - Ruta en servidor: `/opt/kynectia/backend`
  - Servicio systemd: `kynectia-backend.service` (`systemctl restart kynectia-backend`, `journalctl -u kynectia-backend -f`)
  - URL API: `http://192.168.20.8:4000/api/v1`
  - Healthcheck: `http://192.168.20.8:4000/api/health`
  - Nota: mantener `hsts: false` y `contentSecurityPolicy: false` en `helmet()` porque el servidor opera por HTTP en red LAN.
- **Panel Web Admin (puerto `80`)**:
  - Ruta en servidor: `/opt/kynectia/frontend`
  - Servidor web: Apache2 (`/etc/apache2/sites-available/000-default.conf`, con `FallbackResource /index.html` y `Cache-Control: no-cache` en `index.html`).
  - URL Web: `http://192.168.20.8`

## 2. Flujo Obligatorio ante Cualquier Cambio
El código fuente se edita y versiona localmente en este repositorio, pero **siempre debe desplegarse y verificarse contra `192.168.20.8`** (nunca apuntar las apps a `localhost`, `10.0.2.2` ni `192.168.0.24`):

1. **Cambios en Backend (`backend/`)**:
   - Compilar localmente con `npm run build` en `backend/`.
   - Desplegar a `/opt/kynectia/backend` en `192.168.20.8` (se puede usar `powershell -ExecutionPolicy Bypass -File scripts/deploy-backend.ps1`) y reiniciar `kynectia-backend.service`.
   - Verificar `http://192.168.20.8:4000/api/health`.
2. **Cambios en Base de Datos / Migraciones (`backend/migrations/`)**:
   - Ejecutar los cambios SQL directamente sobre `kynectia_db` en `192.168.20.8` vía SSH (`ssh root@192.168.20.8`).
3. **Cambios en Panel Web (`frontend/`)**:
   - Compilar con `npm run build` en `frontend/` (asegurando que `frontend/src/api/client.ts` apunte a `http://192.168.20.8:4000/api/v1`).
   - Publicar `frontend/dist` en `/opt/kynectia/frontend` de `192.168.20.8` (se puede usar `powershell -ExecutionPolicy Bypass -File scripts/deploy-frontend.ps1`).
4. **Cambios y Pruebas en Apps Android (`android-mobile/` y `android-tv/`)**:
   - Mantener todas las URLs apuntando a `http://192.168.20.8:4000/api/v1/`.
   - **Android Mobile** (`com.kynectia.app`): ejecutar siempre las instalaciones y pruebas en el emulador **`Pixel_8a`** (usando `android-mobile/install-pixel8a.ps1` o el serial `emulator-*` cuyo `emu avd name` sea `Pixel_8a`).
   - **Android TV** (`com.kynectia.tv`): ejecutar siempre las instalaciones y pruebas en **`192.168.0.47:5555`** (si falla por espacio al hacer `install -r`, usar `pm uninstall -k com.kynectia.tv` seguido de `adb install` para conservar la sesión vinculada).

## 3. Convenciones del Proyecto
- Todo el texto visible para el usuario (UI y respuestas) debe estar en **español**.
- Todos los mensajes de commit de Git deben escribirse en **español** siguiendo Conventional Commits (ej. `feat: ...`, `fix: ...`, `refactor: ...`).
- La navegación en Android TV debe funcionar con control remoto D-Pad (sin atajos ocultos).
- La sincronización en Modo Monitor entre móvil y TV usa **SSE en tiempo real** (`/api/v1/tv/stream/:sessionId` y `/api/v1/tv/commands/stream/:sessionId`) con polling HTTP como respaldo.
