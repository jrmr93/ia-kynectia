import { Request, Response, NextFunction } from 'express';
import { AuthService } from './auth.service';
import { GoogleAuthService } from './googleAuth.service';
import { sendSuccess } from '../../utils/response';
import { recordAuditLog } from '../../utils/logger';

export class AuthController {
  static async login(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const { email, password } = req.body;
      const ipAddress = req.ip || req.socket.remoteAddress;
      const userAgent = req.headers['user-agent'];

      const result = await AuthService.login(email, password, ipAddress, userAgent);
      sendSuccess(res, result, 'Inicio de sesión exitoso.');
    } catch (error) {
      next(error);
    }
  }

  static async googleConfig(_req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const config = await GoogleAuthService.getGoogleConfig();
      sendSuccess(res, config, 'Configuración pública de Google Sign-In.');
    } catch (error) {
      next(error);
    }
  }

  static async saveGoogleConfig(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const config = await GoogleAuthService.saveGoogleConfig(
        req.body?.webClientId || '',
        req.admin?.id,
        req.admin?.email
      );
      sendSuccess(res, config, 'Client ID Web de Google actualizado.');
    } catch (error) {
      next(error);
    }
  }

  static async googleLogin(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const result = await AuthService.loginWithGoogle(req.body?.idToken || '');
      sendSuccess(
        res,
        result,
        result.isNewUser ? 'Cuenta creada con Google exitosamente.' : 'Inicio de sesión con Google exitoso.',
        result.isNewUser ? 201 : 200
      );
    } catch (error) {
      next(error);
    }
  }

  static async onboarding(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      if (!req.user?.id) {
        throw { statusCode: 403, message: 'Esta operación es exclusiva para usuarios de la app móvil.' };
      }
      const user = await AuthService.completeOnboarding(req.user.id, req.body);
      sendSuccess(res, user, 'Perfil físico y objetivos guardados exitosamente.');
    } catch (error) {
      next(error);
    }
  }

  static async me(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      if (req.user?.id) {
        const user = await AuthService.getUserMe(req.user.id);
        sendSuccess(res, user, 'Perfil de atleta obtenido.');
        return;
      }
      sendSuccess(res, req.admin, 'Perfil administrativo obtenido.');
    } catch (error) {
      next(error);
    }
  }

  static async changePassword(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const { oldPassword, newPassword } = req.body;
      const result = await AuthService.changePassword(req.admin!.id, oldPassword, newPassword);
      sendSuccess(res, result, 'Contraseña cambiada exitosamente.');
    } catch (error) {
      next(error);
    }
  }

  static async logout(req: Request, res: Response): Promise<void> {
    if (req.admin) {
      await recordAuditLog({
        adminId: req.admin.id,
        adminEmail: req.admin.email,
        action: 'LOGOUT',
        entityType: 'admin_users',
        entityId: req.admin.id,
        ipAddress: req.ip || req.socket.remoteAddress,
        userAgent: req.headers['user-agent'],
      });
    }
    sendSuccess(res, null, 'Sesión finalizada correctamente.');
  }

  static async mobileLogout(req: Request, res: Response, next: NextFunction): Promise<void> {
    try {
      const userId = req.user?.id || (req.body?.userId ? Number(req.body.userId) : 0);
      if (!userId || Number.isNaN(userId)) {
        sendSuccess(res, { loggedOut: true, disconnectedTvs: 0 }, 'Sesión móvil finalizada.');
        return;
      }
      const result = await AuthService.mobileLogout(userId);
      sendSuccess(res, result, 'Sesión móvil y TVs vinculadas cerradas correctamente.');
    } catch (error) {
      next(error);
    }
  }
}
