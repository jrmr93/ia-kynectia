import express, { Application, Request, Response } from 'express';
import compression from 'compression';
import cors from 'cors';
import helmet from 'helmet';
import morgan from 'morgan';
import path from 'path';
import rateLimit from 'express-rate-limit';

import { env } from './config/env';
import { errorHandler } from './middleware/errorHandler';
import { sendError, sendSuccess } from './utils/response';

import authRoutes from './modules/auth/auth.routes';
import dashboardRoutes from './modules/dashboard/dashboard.routes';
import usersRoutes from './modules/users/users.routes';
import musclesRoutes from './modules/muscles/muscles.routes';
import equipmentRoutes from './modules/equipment/equipment.routes';
import exercisesRoutes from './modules/exercises/exercises.routes';
import workoutsRoutes from './modules/workouts/workouts.routes';
import plansRoutes from './modules/plans/plans.routes';
import adsRoutes from './modules/ads/ads.routes';
import mediaRoutes from './modules/media/media.routes';
import auditRoutes from './modules/audit/audit.routes';
import tvRoutes from './modules/tv/tv.routes';
import syncRoutes from './modules/sync/sync.routes';
import alexaRoutes from './modules/alexa/alexa.routes';
import spotifyRoutes from './modules/spotify/spotify.routes';
import bodyProgressRoutes from './modules/bodyProgress/bodyProgress.routes';
import notificationsRoutes from './modules/notifications/notifications.routes';
import remindersRoutes from './modules/reminders/reminders.routes';
import nutritionRoutes from './modules/nutrition/nutrition.routes';

export const createApp = (): Application => {
  const app = express();
  app.set('trust proxy', 1);

  // 1. Seguridad HTTP y CORS (sin HSTS para servidores HTTP en red local LAN)
  app.use(
    helmet({
      crossOriginResourcePolicy: { policy: 'cross-origin' },
      hsts: false,
      contentSecurityPolicy: false,
    })
  );

  app.use(
    cors({
      origin: (origin, callback) => {
        const allowed = [
          env.CLIENT_URL,
          'http://localhost:5173',
          'http://127.0.0.1:5173',
          'http://localhost:3000',
          'http://192.168.20.8',
          'http://192.168.20.8:5173',
        ];
        if (!origin || allowed.includes(origin) || /^https?:\/\/(192\.168\.|10\.|172\.(1[6-9]|2\d|3[01])\.|localhost|127\.0\.0\.1)/.test(origin)) {
          callback(null, true);
        } else {
          callback(null, false);
        }
      },
      credentials: true,
      methods: ['GET', 'POST', 'PUT', 'PATCH', 'DELETE', 'OPTIONS'],
      allowedHeaders: ['Content-Type', 'Authorization', 'X-Requested-With'],
    })
  );

  // 2. Rate Limiting general para la API (las rutas /tv/ de sincronización en tiempo real están exentas)
  const limiter = rateLimit({
    windowMs: 15 * 60 * 1000,
    max: 10000,
    standardHeaders: true,
    legacyHeaders: false,
    skip: (req) => req.originalUrl.includes('/tv/') || req.originalUrl.includes('/sync/') || req.originalUrl.includes('/alexa') || req.originalUrl.includes('/spotify/'),
    message: { success: false, message: 'Demasiadas solicitudes desde esta IP, por favor intenta más tarde.' },
  });
  app.use(limiter);

  // 3. Compresión HTTP (gzip) para JSON/respuestas grandes, EXCLUYENDO SSE en tiempo real
  app.use(
    compression({
      filter: (req, res) => {
        const accept = req.headers.accept || '';
        if (accept.includes('text/event-stream') || req.originalUrl.includes('/stream/')) {
          return false;
        }
        return compression.filter(req, res);
      },
    })
  );

  // 4. Middlewares de parseo y logging (guardando rawBody para validar firma criptográfica de Amazon Alexa)
  app.use(
    express.json({
      limit: '10mb',
      verify: (req, _res, buf) => {
        (req as any).rawBody = buf;
      },
    })
  );
  app.use(express.urlencoded({ extended: true, limit: '10mb' }));

  if (env.NODE_ENV === 'development') {
    app.use(morgan('dev'));
  } else if (env.NODE_ENV !== 'test') {
    // En producción registrar solo errores HTTP (>= 400) y peticiones lentas (> 400 ms) para evitar I/O innecesario en HDD
    app.use(
      morgan('combined', {
        skip: (_req, res) => res.statusCode < 400,
      })
    );
    app.use((req, res, next) => {
      if (req.originalUrl.includes('/stream/')) return next();
      const start = Date.now();
      res.on('finish', () => {
        const duration = Date.now() - start;
        if (duration > 400) {
          console.warn(`[Slow Request ${duration}ms] ${req.method} ${req.originalUrl} -> ${res.statusCode}`);
        }
      });
      next();
    });
  }

  // 5. Servir archivos subidos estáticos con caché HTTP largo (los nombres llevan timestamp/hash único)
  const uploadsPath = path.resolve(__dirname, '../uploads');
  app.use(
    '/uploads',
    express.static(uploadsPath, {
      maxAge: '30d',
      immutable: true,
    })
  );

  // 5. Healthcheck
  app.get('/api/health', (_req: Request, res: Response) => {
    sendSuccess(res, { status: 'healthy', timestamp: new Date().toISOString() }, 'Kynectia Admin API activa.');
  });

  // 6. Rutas de la API v1
  const apiV1 = express.Router();
  apiV1.use('/auth', authRoutes);
  apiV1.use('/dashboard', dashboardRoutes);
  apiV1.use('/users', usersRoutes);
  apiV1.use('/muscles', musclesRoutes);
  apiV1.use('/equipment', equipmentRoutes);
  apiV1.use('/exercises', exercisesRoutes);
  apiV1.use('/workouts', workoutsRoutes);
  apiV1.use('/plans', plansRoutes);
  apiV1.use('/ads', adsRoutes);
  apiV1.use('/media', mediaRoutes);
  apiV1.use('/audit', auditRoutes);
  apiV1.use('/tv', tvRoutes);
  apiV1.use('/sync', syncRoutes);
  apiV1.use('/alexa', alexaRoutes);
  apiV1.use('/spotify', spotifyRoutes);
  apiV1.use('/body-progress', bodyProgressRoutes);
  apiV1.use('/notifications', notificationsRoutes);
  apiV1.use('/reminders', remindersRoutes);
  apiV1.use('/nutrition', nutritionRoutes);

  app.use('/api/v1', apiV1);

  // 7. Ruta 404
  app.use((req: Request, res: Response) => {
    sendError(res, `Recurso no encontrado: ${req.method} ${req.originalUrl}`, 404);
  });

  // 8. Manejador de errores
  app.use(errorHandler);

  return app;
};
