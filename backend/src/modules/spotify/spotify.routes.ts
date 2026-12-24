import { Router, Request, Response } from 'express';
import { pool } from '../../database/pool';
import { sendError, sendSuccess } from '../../utils/response';
import { PlansService } from '../plans/plans.service';
import {
  buildAuthorizeUrl,
  controlSpotifyPlayback,
  disconnectSpotify,
  exchangeCodeAndSave,
  getSpotifyDevices,
  getSpotifyNowPlaying,
  getSpotifyStatus,
  saveSpotifyAppConfig,
  SpotifyControlAction,
  transferSpotifyPlayback,
} from './spotify.service';

const router = Router();

function parseUserId(val: any): number {
  const n = parseInt(String(val ?? '1'), 10);
  return Number.isFinite(n) && n > 0 ? n : 1;
}

async function hasSpotifyPlanFeature(userId: number): Promise<{ allowed: boolean; planName: string }> {
  try {
    const entitlements = await PlansService.getUserSubscriptionEntitlements(userId);
    return {
      allowed: Boolean(entitlements.features.allowSpotifyIntegration),
      planName: entitlements.planName,
    };
  } catch {
    return { allowed: false, planName: 'tu plan actual' };
  }
}

/**
 * GET /api/v1/spotify/status?userId=1
 */
router.get('/status', async (req: Request, res: Response) => {
  try {
    const userId = parseUserId(req.query.userId);
    const status = await getSpotifyStatus(userId);
    sendSuccess(res, status, 'Estado de Spotify Connect obtenido.');
  } catch (err: any) {
    sendError(res, err?.message || 'Error consultando estado de Spotify.', 500);
  }
});

/**
 * POST /api/v1/spotify/config
 * Guarda Client ID y Client Secret de Spotify Developer App en PostgreSQL.
 */
router.post('/config', async (req: Request, res: Response) => {
  try {
    const clientId = String(req.body?.clientId || '').trim();
    const clientSecret = String(req.body?.clientSecret || '').trim();
    const redirectUri = String(
      req.body?.redirectUri || 'https://kynectia.maldo.uk/api/v1/spotify/callback'
    ).trim();

    if (!clientId || !clientSecret) {
      sendError(res, 'Debes enviar clientId y clientSecret.', 400);
      return;
    }

    await saveSpotifyAppConfig(clientId, clientSecret, redirectUri);
    sendSuccess(
      res,
      {
        configured: true,
        redirectUri,
        connectUrl: 'https://kynectia.maldo.uk/api/v1/spotify/connect?userId=1',
      },
      'Credenciales de Spotify Connect guardadas correctamente.'
    );
  } catch (err: any) {
    sendError(res, err?.message || 'Error guardando configuración de Spotify.', 500);
  }
});

/**
 * GET /api/v1/spotify/connect?userId=1
 * Redirige al inicio de sesión oficial de Spotify OAuth para autorizar Spotify Connect.
 */
router.get('/connect', async (req: Request, res: Response) => {
  try {
    const userId = parseUserId(req.query.userId);
    const authUrl = await buildAuthorizeUrl(userId);
    if (!authUrl) {
      res.status(400).send(`
        <!doctype html>
        <html lang="es">
          <head><meta charset="utf-8"><title>Kynectia · Spotify Connect</title></head>
          <body style="font-family:sans-serif;background:#0b1220;color:#fff;padding:40px;text-align:center;">
            <h2>Falta configurar Client ID y Client Secret de Spotify</h2>
            <p>Primero guarda tus credenciales de Spotify Developer en el servidor Kynectia.</p>
          </body>
        </html>
      `);
      return;
    }
    res.redirect(authUrl);
  } catch (err: any) {
    res.status(500).send(`Error iniciando autorización de Spotify: ${err?.message || 'desconocido'}`);
  }
});

/**
 * GET /api/v1/spotify/callback
 * Callback oficial de Spotify OAuth (https://kynectia.maldo.uk/api/v1/spotify/callback).
 */
router.get('/callback', async (req: Request, res: Response) => {
  const errParam = req.query.error;
  if (errParam) {
    res.status(400).send(`
      <!doctype html>
      <html lang="es">
        <head><meta charset="utf-8"><title>Kynectia · Spotify Connect</title></head>
        <body style="font-family:sans-serif;background:#0b1220;color:#fff;padding:40px;text-align:center;">
          <h2>Autorización cancelada</h2>
          <p>Spotify devolvió: ${String(errParam)}</p>
        </body>
      </html>
    `);
    return;
  }

  const code = String(req.query.code || '').trim();
  const stateRaw = String(req.query.state || 'u_1');
  const userId = parseUserId(stateRaw.replace(/^u_/, ''));

  if (!code) {
    res.status(400).send('Falta el código de autorización de Spotify.');
    return;
  }

  try {
    const profile = await exchangeCodeAndSave(code, userId);
    const nameLabel = profile.displayName ? ` (${profile.displayName})` : '';
    res.status(200).send(`
      <!doctype html>
      <html lang="es">
        <head>
          <meta charset="utf-8">
          <meta name="viewport" content="width=device-width,initial-scale=1">
          <title>Kynectia · Spotify Connect Vinculado</title>
        </head>
        <body style="font-family:system-ui,sans-serif;background:#0b1220;color:#f8fafc;display:flex;align-items:center;justify-content:center;min-height:100vh;margin:0;padding:20px;">
          <div style="max-width:460px;background:#131f33;border:1px solid #1db954;border-radius:16px;padding:32px;text-align:center;box-shadow:0 12px 32px rgba(0,0,0,0.4);">
            <div style="font-size:48px;margin-bottom:12px;">✅</div>
            <h1 style="margin:0 0 12px;font-size:22px;color:#1db954;">¡Spotify Connect vinculado!</h1>
            <p style="margin:0 0 16px;line-height:1.5;color:#cbd5e1;">
              Tu cuenta de Spotify${nameLabel} quedó conectada a <strong>Kynectia</strong>.
              Ahora los botones de reproducción de tu <strong>Android TV</strong> y <strong>celular</strong> controlarán cualquier parlante Spotify Connect (TV, Echo Spot, PC o bocina Wi-Fi).
            </p>
            <p style="margin:0;font-size:13px;color:#94a3b8;">Ya puedes cerrar esta ventana.</p>
          </div>
        </body>
      </html>
    `);
  } catch (err: any) {
    res.status(500).send(`
      <!doctype html>
      <html lang="es">
        <head><meta charset="utf-8"><title>Error Spotify Connect</title></head>
        <body style="font-family:sans-serif;background:#0b1220;color:#fff;padding:40px;text-align:center;">
          <h2>Error vinculando Spotify</h2>
          <p>${String(err?.message || 'Error inesperado')}</p>
        </body>
      </html>
    `);
  }
});

/**
 * GET /api/v1/spotify/now-playing?userId=1
 */
router.get('/now-playing', async (req: Request, res: Response) => {
  try {
    const userId = parseUserId(req.query.userId);
    const access = await hasSpotifyPlanFeature(userId);
    if (!access.allowed) {
      sendSuccess(
        res,
        { connected: false, isPlaying: false, restrictedByPlan: true },
        `La integración API Spotify no está incluida en ${access.planName}.`
      );
      return;
    }
    const data = await getSpotifyNowPlaying(userId);
    sendSuccess(res, data, 'Estado de Spotify Connect obtenido.');
  } catch (err: any) {
    sendError(res, err?.message || 'Error consultando reproducción de Spotify.', 500);
  }
});

/**
 * GET /api/v1/spotify/devices?userId=1
 */
router.get('/devices', async (req: Request, res: Response) => {
  try {
    const userId = parseUserId(req.query.userId);
    const access = await hasSpotifyPlanFeature(userId);
    if (!access.allowed) {
      sendSuccess(res, { devices: [] }, `La integración API Spotify no está incluida en ${access.planName}.`);
      return;
    }
    const devices = await getSpotifyDevices(userId);
    sendSuccess(res, { devices }, 'Dispositivos Spotify Connect obtenidos.');
  } catch (err: any) {
    sendError(res, err?.message || 'Error listando dispositivos Spotify.', 500);
  }
});

/**
 * POST /api/v1/spotify/control
 */
router.post('/control', async (req: Request, res: Response) => {
  try {
    const userId = parseUserId(req.body?.userId);
    const access = await hasSpotifyPlanFeature(userId);
    if (!access.allowed) {
      sendError(res, `La integración API Spotify no está incluida en ${access.planName}. Actualiza tu plan para usarla.`, 403);
      return;
    }
    const action = String(req.body?.action || '').toUpperCase() as SpotifyControlAction;
    const allowed: SpotifyControlAction[] = [
      'PLAY_PAUSE',
      'PLAY',
      'PAUSE',
      'NEXT',
      'PREVIOUS',
      'VOLUME_UP',
      'VOLUME_DOWN',
      'SET_VOLUME',
    ];
    if (!allowed.includes(action)) {
      sendError(res, 'Acción de Spotify inválida.', 400);
      return;
    }

    const deviceId = typeof req.body?.deviceId === 'string' ? req.body.deviceId : undefined;
    const volumePercent = typeof req.body?.volumePercent === 'number' ? req.body.volumePercent : undefined;
    const result = await controlSpotifyPlayback(userId, action, deviceId, volumePercent);
    if (!result.ok) {
      sendError(res, result.error || 'No se pudo controlar Spotify Connect.', 400);
      return;
    }
    sendSuccess(res, result, 'Comando de Spotify Connect ejecutado.');
  } catch (err: any) {
    sendError(res, err?.message || 'Error controlando Spotify Connect.', 500);
  }
});

/**
 * POST /api/v1/spotify/transfer
 */
router.post('/transfer', async (req: Request, res: Response) => {
  try {
    const userId = parseUserId(req.body?.userId);
    const access = await hasSpotifyPlanFeature(userId);
    if (!access.allowed) {
      sendError(res, `La integración API Spotify no está incluida en ${access.planName}. Actualiza tu plan para usarla.`, 403);
      return;
    }
    const deviceId = String(req.body?.deviceId || '').trim();
    if (!deviceId) {
      sendError(res, 'deviceId requerido.', 400);
      return;
    }
    const ok = await transferSpotifyPlayback(userId, deviceId);
    if (!ok) {
      sendError(res, 'No se pudo transferir la reproducción al dispositivo.', 400);
      return;
    }
    sendSuccess(res, { transferred: true, deviceId }, 'Reproducción transferida.');
  } catch (err: any) {
    sendError(res, err?.message || 'Error transfiriendo reproducción.', 500);
  }
});

/**
 * POST /api/v1/spotify/disconnect
 */
router.post('/disconnect', async (req: Request, res: Response) => {
  try {
    const userId = parseUserId(req.body?.userId);
    await disconnectSpotify(userId);
    sendSuccess(res, { disconnected: true }, 'Spotify Connect desvinculado.');
  } catch (err: any) {
    sendError(res, err?.message || 'Error desvinculando Spotify.', 500);
  }
});

export default router;
