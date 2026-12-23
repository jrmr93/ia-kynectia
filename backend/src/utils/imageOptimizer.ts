import fs from 'fs';
import path from 'path';
import sharp from 'sharp';

const DEFAULT_MAX_WIDTH = 1280;
const DEFAULT_QUALITY = 82;

export interface OptimizedImageBuffer {
  buffer: Buffer;
  mimeType: string;
  ext: string;
  converted: boolean;
}

/**
 * Optimiza un Buffer de imagen (PNG/JPEG/WebP) a WebP ligero (máx. 1280px, calidad 82).
 * Si sharp falla con algún formato inesperado, devuelve el Buffer original sin romper el flujo.
 */
export async function optimizeImageBufferToWebp(
  inputBuffer: Buffer,
  originalMime: string,
  originalExt: string,
  maxWidth: number = DEFAULT_MAX_WIDTH,
  quality: number = DEFAULT_QUALITY
): Promise<OptimizedImageBuffer> {
  const lowerMime = (originalMime || '').toLowerCase();
  if (lowerMime === 'image/gif' || lowerMime === 'image/svg+xml') {
    return { buffer: inputBuffer, mimeType: originalMime, ext: originalExt, converted: false };
  }

  try {
    const webpBuffer = await sharp(inputBuffer)
      .rotate()
      .resize({ width: maxWidth, withoutEnlargement: true })
      .webp({ quality })
      .toBuffer();

    if (webpBuffer.length > 0 && webpBuffer.length < inputBuffer.length) {
      return {
        buffer: webpBuffer,
        mimeType: 'image/webp',
        ext: '.webp',
        converted: true,
      };
    }
    return { buffer: inputBuffer, mimeType: originalMime, ext: originalExt, converted: false };
  } catch (err) {
    console.warn('[imageOptimizer] Fallback al formato original:', (err as Error).message);
    return { buffer: inputBuffer, mimeType: originalMime, ext: originalExt, converted: false };
  }
}

/**
 * Convierte un archivo subido en disco (JPEG/PNG) a un archivo .webp en el mismo directorio
 * y actualiza el objeto Express.Multer.File. Elimina el original solo si el WebP quedó válido y más liviano.
 */
export async function optimizeUploadedFileToWebp(
  file: Express.Multer.File,
  maxWidth: number = DEFAULT_MAX_WIDTH,
  quality: number = DEFAULT_QUALITY
): Promise<Express.Multer.File> {
  const mime = (file.mimetype || '').toLowerCase();
  if (!['image/jpeg', 'image/jpg', 'image/png', 'image/webp'].includes(mime)) {
    return file;
  }

  try {
    const originalPath = file.path;
    const origBuffer = fs.readFileSync(originalPath);
    const dir = path.dirname(originalPath);
    const baseName = path.basename(file.filename, path.extname(file.filename));
    const webpFilename = `${baseName}.webp`;
    const webpPath = path.join(dir, webpFilename);

    const webpBuffer = await sharp(origBuffer)
      .rotate()
      .resize({ width: maxWidth, withoutEnlargement: true })
      .webp({ quality })
      .toBuffer();

    if (webpBuffer.length > 0 && webpBuffer.length < origBuffer.length) {
      fs.writeFileSync(webpPath, webpBuffer);
      if (webpPath !== originalPath && fs.existsSync(originalPath)) {
        fs.unlinkSync(originalPath);
      }
      const origBase = path.basename(file.originalname, path.extname(file.originalname));
      return {
        ...file,
        originalname: `${origBase}.webp`,
        filename: webpFilename,
        path: webpPath,
        mimetype: 'image/webp',
        size: webpBuffer.length,
      };
    }
    return file;
  } catch (err) {
    console.warn('[imageOptimizer] Subida conservada en formato original:', (err as Error).message);
    return file;
  }
}
