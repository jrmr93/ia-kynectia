import https from 'https';
import { URL } from 'url';
import { pool } from '../../database/pool';

export interface SpotifyNowPlaying {
  connected: boolean;
  configured: boolean;
  isActive: boolean;
  isPlaying: boolean;
  title: string | null;
  artist: string | null;
  album: string | null;
  artworkUrl: string | null;
  deviceId: string | null;
  deviceName: string | null;
  deviceType: string | null;
  volumePercent: number | null;
  progressMs: number | null;
  durationMs: number | null;
  updatedAt: number;
}

export interface SpotifyDeviceInfo {
  id: string;
  name: string;
  type: string;
  isActive: boolean;
  isRestricted: boolean;
  volumePercent: number | null;
}

export type SpotifyControlAction =
  | 'PLAY_PAUSE'
  | 'PLAY'
  | 'PAUSE'
  | 'NEXT'
  | 'PREVIOUS'
  | 'VOLUME_UP'
  | 'VOLUME_DOWN'
  | 'SET_VOLUME';

interface StoredSpotifyToken {
  user_id: number;
  access_token: string;
  refresh_token: string;
  expires_at: number;
  spotify_display_name: string | null;
  spotify_email: string | null;
}

const SPOTIFY_SCOPES = [
  'user-read-playback-state',
  'user-modify-playback-state',
  'user-read-currently-playing',
].join(' ');

let schemaEnsured = false;

export async function ensureSpotifySchema(): Promise<void> {
  if (schemaEnsured) return;
  await pool.query(`
    CREATE TABLE IF NOT EXISTS spotify_app_config (
      id INTEGER PRIMARY KEY DEFAULT 1 CHECK (id = 1),
      client_id TEXT NOT NULL,
      client_secret TEXT NOT NULL,
      redirect_uri TEXT NOT NULL,
      updated_at TIMESTAMPTZ DEFAULT NOW()
    );
  `);
  await pool.query(`
    CREATE TABLE IF NOT EXISTS spotify_tokens (
      user_id INTEGER PRIMARY KEY,
      access_token TEXT NOT NULL,
      refresh_token TEXT NOT NULL,
      expires_at BIGINT NOT NULL,
      spotify_display_name TEXT,
      spotify_email TEXT,
      updated_at TIMESTAMPTZ DEFAULT NOW()
    );
  `);
  schemaEnsured = true;
}

export async function getSpotifyAppConfig(): Promise<{
  clientId: string;
  clientSecret: string;
  redirectUri: string;
} | null> {
  const envClientId = process.env.SPOTIFY_CLIENT_ID?.trim();
  const envClientSecret = process.env.SPOTIFY_CLIENT_SECRET?.trim();
  const envRedirectUri =
    process.env.SPOTIFY_REDIRECT_URI?.trim() || 'https://kynectia.maldo.uk/api/v1/spotify/callback';

  if (envClientId && envClientSecret) {
    return {
      clientId: envClientId,
      clientSecret: envClientSecret,
      redirectUri: envRedirectUri,
    };
  }

  await ensureSpotifySchema();
  const { rows } = await pool.query(
    `SELECT client_id, client_secret, redirect_uri FROM spotify_app_config WHERE id = 1 LIMIT 1;`
  );
  if (rows.length > 0 && rows[0].client_id && rows[0].client_secret) {
    return {
      clientId: String(rows[0].client_id).trim(),
      clientSecret: String(rows[0].client_secret).trim(),
      redirectUri: String(rows[0].redirect_uri || envRedirectUri).trim(),
    };
  }
  return null;
}

export async function saveSpotifyAppConfig(
  clientId: string,
  clientSecret: string,
  redirectUri = 'https://kynectia.maldo.uk/api/v1/spotify/callback'
): Promise<void> {
  await ensureSpotifySchema();
  await pool.query(
    `
    INSERT INTO spotify_app_config (id, client_id, client_secret, redirect_uri, updated_at)
    VALUES (1, $1, $2, $3, NOW())
    ON CONFLICT (id) DO UPDATE SET
      client_id = EXCLUDED.client_id,
      client_secret = EXCLUDED.client_secret,
      redirect_uri = EXCLUDED.redirect_uri,
      updated_at = NOW();
    `,
    [clientId.trim(), clientSecret.trim(), redirectUri.trim()]
  );
}

function httpsRequestIpv4(
  rawUrl: string,
  options: {
    method?: string;
    headers?: Record<string, string>;
    body?: string;
    timeoutMs?: number;
  } = {}
): Promise<{ status: number; body: string }> {
  return new Promise((resolve, reject) => {
    const parsed = new URL(rawUrl);
    const req = https.request(
      {
        hostname: parsed.hostname,
        port: parsed.port || 443,
        path: parsed.pathname + parsed.search,
        method: options.method || 'GET',
        headers: options.headers || {},
        family: 4,
      },
      (res) => {
        const chunks: Buffer[] = [];
        res.on('data', (c) => chunks.push(Buffer.isBuffer(c) ? c : Buffer.from(c)));
        res.on('end', () => {
          resolve({
            status: res.statusCode || 0,
            body: Buffer.concat(chunks).toString('utf8'),
          });
        });
      }
    );
    req.setTimeout(options.timeoutMs || 6000, () => {
      req.destroy(new Error('Timeout conectando con Spotify API'));
    });
    req.on('error', reject);
    if (options.body) {
      req.write(options.body);
    }
    req.end();
  });
}

async function getStoredToken(userId: number): Promise<StoredSpotifyToken | null> {
  await ensureSpotifySchema();
  const { rows } = await pool.query(
    `SELECT user_id, access_token, refresh_token, expires_at, spotify_display_name, spotify_email
     FROM spotify_tokens WHERE user_id = $1 LIMIT 1;`,
    [userId]
  );
  if (rows.length > 0) {
    return {
      user_id: Number(rows[0].user_id),
      access_token: String(rows[0].access_token),
      refresh_token: String(rows[0].refresh_token),
      expires_at: Number(rows[0].expires_at),
      spotify_display_name: rows[0].spotify_display_name || null,
      spotify_email: rows[0].spotify_email || null,
    };
  }

  // Si el usuario es desarrollador y aún no vinculó su propia cuenta de Spotify,
  // reutilizar la conexión compartida de desarrolladores (priorizando la cuenta principal user_id = 1).
  const { rows: callerRows } = await pool.query(
    `SELECT user_type FROM users WHERE id = $1 AND deleted_at IS NULL LIMIT 1;`,
    [userId]
  );
  if (callerRows.length === 0 || callerRows[0].user_type !== 'desarrollador') {
    return null;
  }

  const { rows: sharedRows } = await pool.query(
    `SELECT st.user_id, st.access_token, st.refresh_token, st.expires_at, st.spotify_display_name, st.spotify_email
     FROM spotify_tokens st
     JOIN users u ON u.id = st.user_id AND u.deleted_at IS NULL
     WHERE u.user_type = 'desarrollador'
     ORDER BY (st.user_id = 1) DESC, st.updated_at DESC
     LIMIT 1;`
  );
  if (sharedRows.length === 0) return null;
  return {
    user_id: Number(sharedRows[0].user_id),
    access_token: String(sharedRows[0].access_token),
    refresh_token: String(sharedRows[0].refresh_token),
    expires_at: Number(sharedRows[0].expires_at),
    spotify_display_name: sharedRows[0].spotify_display_name || null,
    spotify_email: sharedRows[0].spotify_email || null,
  };
}

export async function buildAuthorizeUrl(userId: number): Promise<string | null> {
  const cfg = await getSpotifyAppConfig();
  if (!cfg) return null;
  const params = new URLSearchParams({
    client_id: cfg.clientId,
    response_type: 'code',
    redirect_uri: cfg.redirectUri,
    scope: SPOTIFY_SCOPES,
    state: `u_${userId}`,
    show_dialog: 'true',
  });
  return `https://accounts.spotify.com/authorize?${params.toString()}`;
}

export async function exchangeCodeAndSave(code: string, userId: number): Promise<{
  displayName: string | null;
  email: string | null;
}> {
  const cfg = await getSpotifyAppConfig();
  if (!cfg) {
    throw new Error('Spotify Client ID / Client Secret no configurados en el servidor.');
  }

  const basicAuth = Buffer.from(`${cfg.clientId}:${cfg.clientSecret}`).toString('base64');
  const formBody = new URLSearchParams({
    grant_type: 'authorization_code',
    code,
    redirect_uri: cfg.redirectUri,
  }).toString();

  const tokenRes = await httpsRequestIpv4('https://accounts.spotify.com/api/token', {
    method: 'POST',
    headers: {
      Authorization: `Basic ${basicAuth}`,
      'Content-Type': 'application/x-www-form-urlencoded',
      'Content-Length': String(Buffer.byteLength(formBody)),
    },
    body: formBody,
  });

  if (tokenRes.status < 200 || tokenRes.status >= 300) {
    throw new Error(`Error autorizando Spotify (HTTP ${tokenRes.status}): ${tokenRes.body}`);
  }

  const tokenJson = JSON.parse(tokenRes.body);
  const accessToken = String(tokenJson.access_token || '');
  const refreshToken = String(tokenJson.refresh_token || '');
  const expiresIn = Number(tokenJson.expires_in || 3600);
  const expiresAt = Date.now() + Math.max(60, expiresIn - 90) * 1000;

  let displayName: string | null = null;
  let email: string | null = null;
  try {
    const meRes = await httpsRequestIpv4('https://api.spotify.com/v1/me', {
      headers: { Authorization: `Bearer ${accessToken}` },
    });
    if (meRes.status === 200) {
      const meJson = JSON.parse(meRes.body);
      displayName = meJson.display_name || meJson.id || null;
      email = meJson.email || null;
    }
  } catch {
    // opcional
  }

  await ensureSpotifySchema();
  await pool.query(
    `
    INSERT INTO spotify_tokens (user_id, access_token, refresh_token, expires_at, spotify_display_name, spotify_email, updated_at)
    VALUES ($1, $2, $3, $4, $5, $6, NOW())
    ON CONFLICT (user_id) DO UPDATE SET
      access_token = EXCLUDED.access_token,
      refresh_token = CASE WHEN EXCLUDED.refresh_token <> '' THEN EXCLUDED.refresh_token ELSE spotify_tokens.refresh_token END,
      expires_at = EXCLUDED.expires_at,
      spotify_display_name = COALESCE(EXCLUDED.spotify_display_name, spotify_tokens.spotify_display_name),
      spotify_email = COALESCE(EXCLUDED.spotify_email, spotify_tokens.spotify_email),
      updated_at = NOW();
    `,
    [userId, accessToken, refreshToken, expiresAt, displayName, email]
  );

  return { displayName, email };
}

async function getValidAccessToken(userId: number): Promise<string | null> {
  const stored = await getStoredToken(userId);
  if (!stored) return null;

  if (Date.now() < stored.expires_at && stored.access_token) {
    return stored.access_token;
  }

  const cfg = await getSpotifyAppConfig();
  if (!cfg || !stored.refresh_token) return null;

  const basicAuth = Buffer.from(`${cfg.clientId}:${cfg.clientSecret}`).toString('base64');
  const formBody = new URLSearchParams({
    grant_type: 'refresh_token',
    refresh_token: stored.refresh_token,
  }).toString();

  const refreshRes = await httpsRequestIpv4('https://accounts.spotify.com/api/token', {
    method: 'POST',
    headers: {
      Authorization: `Basic ${basicAuth}`,
      'Content-Type': 'application/x-www-form-urlencoded',
      'Content-Length': String(Buffer.byteLength(formBody)),
    },
    body: formBody,
  });

  if (refreshRes.status < 200 || refreshRes.status >= 300) {
    console.warn(`⚠️ No se pudo renovar token Spotify para user ${userId}: HTTP ${refreshRes.status}`);
    return null;
  }

  const json = JSON.parse(refreshRes.body);
  const newAccess = String(json.access_token || '');
  const newRefresh = String(json.refresh_token || stored.refresh_token);
  const expiresIn = Number(json.expires_in || 3600);
  const expiresAt = Date.now() + Math.max(60, expiresIn - 90) * 1000;

  await pool.query(
    `UPDATE spotify_tokens SET access_token = $1, refresh_token = $2, expires_at = $3, updated_at = NOW() WHERE user_id = $4;`,
    [newAccess, newRefresh, expiresAt, stored.user_id]
  );

  return newAccess;
}

export async function disconnectSpotify(userId: number): Promise<void> {
  await ensureSpotifySchema();
  await pool.query(`DELETE FROM spotify_tokens WHERE user_id = $1;`, [userId]);
}

export async function getSpotifyStatus(userId: number): Promise<{
  configured: boolean;
  connected: boolean;
  displayName: string | null;
  redirectUri: string;
  connectUrl: string;
}> {
  const cfg = await getSpotifyAppConfig();
  const stored = await getStoredToken(userId);
  const redirectUri = cfg?.redirectUri || 'https://kynectia.maldo.uk/api/v1/spotify/callback';
  return {
    configured: Boolean(cfg),
    connected: Boolean(cfg && stored && stored.refresh_token),
    displayName: stored?.spotify_display_name || null,
    redirectUri,
    connectUrl: `https://kynectia.maldo.uk/api/v1/spotify/connect?userId=${userId}`,
  };
}

export async function getSpotifyNowPlaying(userId: number): Promise<SpotifyNowPlaying> {
  const cfg = await getSpotifyAppConfig();
  const baseEmpty: SpotifyNowPlaying = {
    connected: false,
    configured: Boolean(cfg),
    isActive: false,
    isPlaying: false,
    title: null,
    artist: null,
    album: null,
    artworkUrl: null,
    deviceId: null,
    deviceName: null,
    deviceType: null,
    volumePercent: null,
    progressMs: null,
    durationMs: null,
    updatedAt: Date.now(),
  };

  if (!cfg) return baseEmpty;
  const token = await getValidAccessToken(userId);
  if (!token) return baseEmpty;

  const res = await httpsRequestIpv4('https://api.spotify.com/v1/me/player', {
    headers: { Authorization: `Bearer ${token}` },
  });

  if (res.status === 204 || !res.body.trim()) {
    return { ...baseEmpty, connected: true };
  }

  if (res.status < 200 || res.status >= 300) {
    return { ...baseEmpty, connected: true };
  }

  const data = JSON.parse(res.body);
  const item = data?.item;
  const device = data?.device;
  const artists = Array.isArray(item?.artists)
    ? item.artists.map((a: any) => a?.name).filter(Boolean).join(', ')
    : null;
  const images = Array.isArray(item?.album?.images) ? item.album.images : [];
  const artworkUrl =
    images.find((i: any) => i?.width >= 200 && i?.width <= 400)?.url ||
    images[0]?.url ||
    null;

  return {
    connected: true,
    configured: true,
    isActive: Boolean(device || item),
    isPlaying: Boolean(data?.is_playing),
    title: item?.name || null,
    artist: artists || null,
    album: item?.album?.name || null,
    artworkUrl,
    deviceId: device?.id || null,
    deviceName: device?.name || null,
    deviceType: device?.type || null,
    volumePercent: typeof device?.volume_percent === 'number' ? device.volume_percent : null,
    progressMs: typeof data?.progress_ms === 'number' ? data.progress_ms : null,
    durationMs: typeof item?.duration_ms === 'number' ? item.duration_ms : null,
    updatedAt: Date.now(),
  };
}

export async function getSpotifyDevices(userId: number): Promise<SpotifyDeviceInfo[]> {
  const token = await getValidAccessToken(userId);
  if (!token) return [];
  const res = await httpsRequestIpv4('https://api.spotify.com/v1/me/player/devices', {
    headers: { Authorization: `Bearer ${token}` },
  });
  if (res.status !== 200 || !res.body.trim()) return [];
  const data = JSON.parse(res.body);
  const list = Array.isArray(data?.devices) ? data.devices : [];
  return list
    .filter((d: any) => d && d.id)
    .map((d: any) => ({
      id: String(d.id),
      name: String(d.name || 'Dispositivo Spotify'),
      type: String(d.type || 'Speaker'),
      isActive: Boolean(d.is_active),
      isRestricted: Boolean(d.is_restricted),
      volumePercent: typeof d.volume_percent === 'number' ? d.volume_percent : null,
    }));
}

export async function transferSpotifyPlayback(userId: number, deviceId: string): Promise<boolean> {
  const token = await getValidAccessToken(userId);
  if (!token) return false;
  const payload = JSON.stringify({ device_ids: [deviceId], play: true });
  const res = await httpsRequestIpv4('https://api.spotify.com/v1/me/player', {
    method: 'PUT',
    headers: {
      Authorization: `Bearer ${token}`,
      'Content-Type': 'application/json',
      'Content-Length': String(Buffer.byteLength(payload)),
    },
    body: payload,
  });
  return res.status >= 200 && res.status < 300;
}

export async function controlSpotifyPlayback(
  userId: number,
  action: SpotifyControlAction,
  explicitDeviceId?: string,
  explicitVolumePercent?: number
): Promise<{ ok: boolean; isPlaying?: boolean; volumePercent?: number; deviceName?: string | null; error?: string }> {
  const token = await getValidAccessToken(userId);
  if (!token) {
    return { ok: false, error: 'Spotify Connect no está vinculado.' };
  }

  // Ruta ultrarrápida para SET_VOLUME cuando ya tenemos deviceId y porcentaje objetivo (sin GET previo)
  if (action === 'SET_VOLUME' && typeof explicitVolumePercent === 'number' && Number.isFinite(explicitVolumePercent)) {
    const clampedVol = Math.max(0, Math.min(100, Math.round(explicitVolumePercent)));
    const devId = explicitDeviceId || (await getSpotifyNowPlaying(userId)).deviceId || undefined;
    const query = devId
      ? `?device_id=${encodeURIComponent(devId)}&volume_percent=${clampedVol}`
      : `?volume_percent=${clampedVol}`;
    const volRes = await httpsRequestIpv4(`https://api.spotify.com/v1/me/player/volume${query}`, {
      method: 'PUT',
      headers: {
        Authorization: `Bearer ${token}`,
        'Content-Length': '0',
      },
    });
    if (volRes.status >= 200 && volRes.status < 300) {
      return { ok: true, volumePercent: clampedVol };
    }
    let errMsg = `HTTP ${volRes.status}`;
    try {
      const parsed = JSON.parse(volRes.body);
      if (parsed?.error?.message) errMsg = parsed.error.message;
    } catch { }
    return { ok: false, error: errMsg };
  }

  const nowPlaying = await getSpotifyNowPlaying(userId);
  const deviceId = explicitDeviceId || nowPlaying.deviceId || undefined;
  const deviceQuery = deviceId ? `?device_id=${encodeURIComponent(deviceId)}` : '';

  const callSpotify = async (method: string, path: string, bodyObj?: any) => {
    const bodyStr = bodyObj ? JSON.stringify(bodyObj) : undefined;
    const headers: Record<string, string> = {
      Authorization: `Bearer ${token}`,
    };
    if (bodyStr) {
      headers['Content-Type'] = 'application/json';
      headers['Content-Length'] = String(Buffer.byteLength(bodyStr));
    } else if (method === 'PUT' || method === 'POST') {
      headers['Content-Length'] = '0';
    }
    return httpsRequestIpv4(`https://api.spotify.com/v1/me/player${path}`, {
      method,
      headers,
      body: bodyStr,
    });
  };

  let res: { status: number; body: string };
  let nextPlaying = nowPlaying.isPlaying;
  let resultVol: number | undefined = nowPlaying.volumePercent ?? undefined;

  switch (action) {
    case 'PLAY_PAUSE':
      if (nowPlaying.isPlaying) {
        res = await callSpotify('PUT', `/pause${deviceQuery}`);
        nextPlaying = false;
      } else {
        res = await callSpotify('PUT', `/play${deviceQuery}`);
        nextPlaying = true;
      }
      break;
    case 'PLAY':
      res = await callSpotify('PUT', `/play${deviceQuery}`);
      nextPlaying = true;
      break;
    case 'PAUSE':
      res = await callSpotify('PUT', `/pause${deviceQuery}`);
      nextPlaying = false;
      break;
    case 'NEXT':
      res = await callSpotify('POST', `/next${deviceQuery}`);
      nextPlaying = true;
      break;
    case 'PREVIOUS':
      res = await callSpotify('POST', `/previous${deviceQuery}`);
      nextPlaying = true;
      break;
    case 'VOLUME_UP':
    case 'VOLUME_DOWN': {
      const currentVol = nowPlaying.volumePercent ?? 50;
      const targetVol = Math.max(0, Math.min(100, currentVol + (action === 'VOLUME_UP' ? 6 : -6)));
      resultVol = targetVol;
      const sep = deviceQuery ? '&' : '?';
      res = await callSpotify('PUT', `/volume${deviceQuery}${sep}volume_percent=${targetVol}`);
      break;
    }
    case 'SET_VOLUME': {
      const targetVol = Math.max(0, Math.min(100, Math.round(explicitVolumePercent ?? nowPlaying.volumePercent ?? 50)));
      resultVol = targetVol;
      const sep = deviceQuery ? '&' : '?';
      res = await callSpotify('PUT', `/volume${deviceQuery}${sep}volume_percent=${targetVol}`);
      break;
    }
  }

  if (res.status >= 200 && res.status < 300) {
    return {
      ok: true,
      isPlaying: nextPlaying,
      volumePercent: resultVol,
      deviceName: nowPlaying.deviceName,
    };
  }

  let errMsg = `HTTP ${res.status}`;
  try {
    const parsed = JSON.parse(res.body);
    if (parsed?.error?.message) errMsg = parsed.error.message;
  } catch {
    // ignore
  }
  return { ok: false, error: errMsg };
}
