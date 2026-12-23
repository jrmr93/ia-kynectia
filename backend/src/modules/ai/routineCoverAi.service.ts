import fs from 'fs';
import path from 'path';
import { pool } from '../../database/pool';
import { optimizeImageBufferToWebp } from '../../utils/imageOptimizer';
import { postJsonIpv4, resolveGeminiCredentials } from '../exercises/exerciseAutofill.service';

export interface CoverReferenceItem {
  id: number;
  name: string;
  coverImageUrl: string;
  isLocal: boolean;
}

export interface GenerateRoutineCoverInput {
  name: string;
  description?: string | null;
  goal?: string | null;
  difficultyLevel?: string | null;
  estimatedDurationMinutes?: number | null;
  exerciseNames?: string[];
  referenceRoutineIds?: number[];
  athleteGender?: 'auto' | 'hombre' | 'mujer';
  includeText?: boolean;
  extraNotes?: string | null;
}

export interface GenerateRoutineCoverResult {
  coverImageUrl: string;
  model: string;
  referenceCount: number;
  referencesUsed: CoverReferenceItem[];
  assetId: number | null;
}

const IMAGE_MODEL_CANDIDATES = [
  'gemini-2.5-flash-image',
  'gemini-3.1-flash-image',
  'gemini-3.1-flash-lite-image',
  'gemini-3-pro-image',
];

const UPLOADS_DIR = path.resolve(__dirname, '../../../uploads');
const MAX_REFERENCES = 3;
const MAX_REF_BYTES = 8 * 1024 * 1024;

const GOAL_LABELS: Record<string, string> = {
  hypertrophy: 'HIPERTROFIA',
  strength: 'FUERZA',
  fat_loss: 'QUEMA DE GRASA',
  endurance: 'RESISTENCIA',
  mobility: 'MOVILIDAD',
};

const DIFFICULTY_LABELS: Record<string, string> = {
  beginner: 'PRINCIPIANTE',
  intermediate: 'INTERMEDIO',
  advanced: 'AVANZADO',
};

function mimeFromExt(filePath: string): string {
  const ext = path.extname(filePath).toLowerCase();
  if (ext === '.png') return 'image/png';
  if (ext === '.webp') return 'image/webp';
  if (ext === '.gif') return 'image/gif';
  return 'image/jpeg';
}

function extFromMime(mime: string): string {
  const lower = mime.toLowerCase();
  if (lower.includes('jpeg') || lower.includes('jpg')) return '.jpg';
  if (lower.includes('webp')) return '.webp';
  return '.png';
}

function slugify(value: string): string {
  return value
    .toLowerCase()
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .replace(/[^a-z0-9]+/g, '_')
    .replace(/^_+|_+$/g, '')
    .slice(0, 40) || 'rutina';
}

async function loadImageAsInlineData(
  urlOrPath: string
): Promise<{ mimeType: string; data: string } | null> {
  if (!urlOrPath) return null;

  // Archivo local en /uploads/
  if (urlOrPath.includes('/uploads/')) {
    const idx = urlOrPath.indexOf('/uploads/');
    const filename = path.basename(urlOrPath.slice(idx + 9).split('?')[0]);
    if (!filename) return null;
    const fullPath = path.resolve(UPLOADS_DIR, filename);
    if (!fullPath.startsWith(UPLOADS_DIR) || !fs.existsSync(fullPath)) return null;
    const stat = fs.statSync(fullPath);
    if (stat.size <= 0 || stat.size > MAX_REF_BYTES) return null;
    const buf = fs.readFileSync(fullPath);
    return { mimeType: mimeFromExt(filename), data: buf.toString('base64') };
  }

  // URL externa HTTP(S)
  if (/^https?:\/\//i.test(urlOrPath)) {
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), 15000);
    try {
      const res = await fetch(urlOrPath, { signal: controller.signal });
      if (!res.ok) return null;
      const contentType = (res.headers.get('content-type') || '').toLowerCase();
      if (!contentType.startsWith('image/')) return null;
      const arr = await res.arrayBuffer();
      if (arr.byteLength <= 0 || arr.byteLength > MAX_REF_BYTES) return null;
      return {
        mimeType: contentType.split(';')[0].trim() || 'image/jpeg',
        data: Buffer.from(arr).toString('base64'),
      };
    } catch {
      return null;
    } finally {
      clearTimeout(timer);
    }
  }

  return null;
}

function buildCoverPrompt(input: GenerateRoutineCoverInput, referenceCount: number): string {
  const goalLabel = GOAL_LABELS[String(input.goal || 'hypertrophy')] || String(input.goal || 'HIPERTROFIA').toUpperCase();
  const difficultyLabel =
    DIFFICULTY_LABELS[String(input.difficultyLevel || 'intermediate')] || 'INTERMEDIO';
  const durationMin = Math.max(10, Number(input.estimatedDurationMinutes) || 45);
  const exercisesList = (input.exerciseNames || [])
    .map((e) => String(e || '').trim())
    .filter(Boolean)
    .slice(0, 6);

  const genderLine =
    input.athleteGender === 'hombre'
      ? 'Subject: an athletic male fitness athlete.'
      : input.athleteGender === 'mujer'
        ? 'Subject: an athletic female fitness athlete.'
        : 'Subject: an athletic fitness athlete (choose naturally to match the style of the reference images).';

  const exerciseScene =
    exercisesList.length > 0
      ? `The athlete is positioned on the RIGHT side of the frame actively performing one signature exercise from this routine (choose the most visually iconic from: ${exercisesList.join(', ')}), showing proper form and clearly highlighting the target muscles.`
      : `The athlete is positioned on the RIGHT side of the frame actively performing an iconic gym exercise that directly represents "${input.name.trim()}", showing proper form and target muscles.`;

  const styleBlock =
    referenceCount > 0
      ? `Strictly match the visual style, photography quality, dark concrete modern gym environment, geometric linear white LED ceiling lights, color grading, dark blue-charcoal gradient vignette on the left, framing, and brand look of the provided reference cover image(s). Keep the small neat blue/cyan "K Kynectia" logo printed naturally on the chest of the athlete's fitted black athletic shirt, matching the reference clothing logo placement.`
      : `Style: high-end commercial fitness photography in a modern dark concrete gym with geometric linear white LED ceiling lights, black gym machines and dumbbells in soft bokeh background, crisp rim lighting, dramatic dark blue-charcoal gradient vignette on the left side. Athlete wears a fitted black athletic shirt with a small neat blue/cyan "K Kynectia" logo on the chest.`;

  const textBlock =
    input.includeText === false
      ? `IMPORTANT: Do NOT render any text, titles, badges, watermarks, or overlays anywhere in the image (only keep the small subtle Kynectia logo printed on the athlete's shirt fabric). Leave the left side cleanly darkened with smooth negative space.`
      : `On the LEFT side (over the clean dark blue-charcoal gradient), place sharp, legible, perfectly spelled Spanish typography strictly matching the visual hierarchy of the reference cover(s):
- Small subtle pill badge near the top or bottom: "NIVEL: ${difficultyLabel}"
- Small pill badge or subtitle line: "${durationMin} MIN • ${goalLabel}"
- Main bold condensed uppercase white title: "${input.name.trim().toUpperCase()}"
Do NOT copy the old routine title from the reference image(s). Spell every Spanish word and accent accurately. Do NOT add random extra words, garbled characters, or watermarks.`;

  const extra = String(input.extraNotes || '').trim();
  const extraBlock = extra ? `Additional creative direction from admin: ${extra}` : '';

  return [
    `Create a brand-new 16:9 horizontal workout routine cover image for a fitness app called Kynectia.`,
    `Routine name: "${input.name.trim()}".`,
    input.description ? `Routine description: ${String(input.description).trim().slice(0, 260)}` : '',
    styleBlock,
    genderLine,
    exerciseScene,
    textBlock,
    extraBlock,
  ]
    .filter(Boolean)
    .join('\n\n');
}

export class RoutineCoverAiService {
  static async listAvailableReferences(): Promise<CoverReferenceItem[]> {
    const { rows } = await pool.query<{
      id: number;
      name: string;
      cover_image_url: string;
    }>(`
      SELECT id, name, cover_image_url
      FROM workout_routines
      WHERE owner_user_id IS NULL
        AND deleted_at IS NULL
        AND cover_image_url IS NOT NULL
        AND TRIM(cover_image_url) <> ''
      ORDER BY
        CASE WHEN cover_image_url LIKE '%/uploads/%' THEN 0 ELSE 1 END,
        id DESC;
    `);

    const seen = new Set<string>();
    const items: CoverReferenceItem[] = [];
    for (const r of rows) {
      const url = String(r.cover_image_url || '').trim();
      if (!url || seen.has(url)) continue;
      seen.add(url);
      items.push({
        id: Number(r.id),
        name: r.name,
        coverImageUrl: url,
        isLocal: url.includes('/uploads/'),
      });
    }
    return items;
  }

  static async generateCover(input: GenerateRoutineCoverInput): Promise<GenerateRoutineCoverResult> {
    const cleanName = String(input.name || '').trim();
    if (cleanName.length < 2) {
      throw { statusCode: 400, message: 'Escribe primero el nombre de la rutina antes de generar la portada.' };
    }

    const { apiKey } = await resolveGeminiCredentials();
    if (!apiKey) {
      throw {
        statusCode: 503,
        message: 'No hay una API Key de Gemini configurada. Configúrala en el apartado IA del panel.',
      };
    }

    const allRefs = await this.listAvailableReferences();
    let selectedRefs: CoverReferenceItem[] = [];

    if (Array.isArray(input.referenceRoutineIds) && input.referenceRoutineIds.length > 0) {
      const wanted = new Set(
        input.referenceRoutineIds.map((id) => Number(id)).filter((n) => Number.isInteger(n) && n > 0)
      );
      selectedRefs = allRefs.filter((r) => wanted.has(r.id)).slice(0, MAX_REFERENCES);
    } else {
      // Automático: prioriza hasta 3 portadas locales existentes (/uploads/), o las más recientes disponibles
      const locals = allRefs.filter((r) => r.isLocal);
      selectedRefs = (locals.length > 0 ? locals : allRefs).slice(0, MAX_REFERENCES);
    }

    const parts: Array<Record<string, unknown>> = [];
    const loadedRefs: CoverReferenceItem[] = [];
    for (const ref of selectedRefs) {
      const inline = await loadImageAsInlineData(ref.coverImageUrl);
      if (inline) {
        parts.push({ inlineData: inline });
        loadedRefs.push(ref);
      }
    }

    const promptText = buildCoverPrompt(input, loadedRefs.length);
    parts.push({ text: promptText });

    const payload = {
      contents: [{ parts }],
      generationConfig: {
        responseModalities: ['IMAGE'],
        imageConfig: {
          aspectRatio: '16:9',
        },
      },
    };

    let lastError = 'No se pudo generar la portada con Gemini.';
    let usedModel = IMAGE_MODEL_CANDIDATES[0];
    let imgBuffer: Buffer | null = null;
    let imgMime = 'image/png';

    for (const candidate of IMAGE_MODEL_CANDIDATES) {
      usedModel = candidate;
      const url = `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(
        candidate
      )}:generateContent?key=${encodeURIComponent(apiKey)}`;

      try {
        const res = await postJsonIpv4(url, payload, 90000);
        if (res.status < 200 || res.status >= 300) {
          let errMsg = `HTTP ${res.status}`;
          try {
            const parsedErr: any = JSON.parse(res.body);
            errMsg = parsedErr?.error?.message || errMsg;
          } catch {
            // conservar errMsg
          }
          lastError = `${candidate}: ${errMsg}`;
          if (res.status === 404 || res.status === 400 || res.status === 429 || res.status >= 500) {
            continue;
          }
          throw { statusCode: 502, message: `Error de Gemini AI al generar la portada: ${errMsg}` };
        }

        const json: any = JSON.parse(res.body);
        const outParts: any[] = json?.candidates?.[0]?.content?.parts || [];
        const imgPart = outParts.find((p) => p?.inlineData?.data || p?.inline_data?.data);
        if (!imgPart) {
          const textHint = outParts.find((p) => p?.text)?.text || 'Respuesta sin imagen.';
          lastError = `${candidate}: ${String(textHint).slice(0, 180)}`;
          continue;
        }

        const rawData = imgPart.inlineData?.data || imgPart.inline_data?.data;
        imgMime = imgPart.inlineData?.mimeType || imgPart.inline_data?.mime_type || 'image/png';
        imgBuffer = Buffer.from(rawData, 'base64');
        break;
      } catch (err: any) {
        if (err?.statusCode) throw err;
        lastError = `${candidate}: ${err?.message || 'Error de conexión'}`;
      }
    }

    if (!imgBuffer || imgBuffer.length === 0) {
      throw {
        statusCode: 502,
        message: `No se pudo generar la portada con IA (${lastError}).`,
      };
    }

    if (!fs.existsSync(UPLOADS_DIR)) {
      fs.mkdirSync(UPLOADS_DIR, { recursive: true });
    }

    const rawExt = extFromMime(imgMime);
    const optimized = await optimizeImageBufferToWebp(imgBuffer, imgMime, rawExt, 1280, 82);
    const ext = optimized.ext;
    const finalMime = optimized.mimeType;
    const finalBuffer = optimized.buffer;
    const filename = `portada_ia_${slugify(cleanName)}-${Date.now()}-${Math.round(Math.random() * 1e6)}${ext}`;
    const targetPath = path.resolve(UPLOADS_DIR, filename);
    fs.writeFileSync(targetPath, finalBuffer);

    const relativePath = `/uploads/${filename}`;
    let assetId: number | null = null;
    try {
      const assetRes = await pool.query<{ id: number }>(
        `INSERT INTO media_assets (
           original_name, stored_filename, file_path, mime_type, file_size_bytes, asset_type
         ) VALUES ($1, $2, $3, $4, $5, 'image')
         RETURNING id;`,
        [`portada_ia_${slugify(cleanName)}${ext}`, filename, relativePath, finalMime, finalBuffer.length]
      );
      assetId = assetRes.rows[0]?.id ?? null;
    } catch {
      // No bloquear la entrega si falla el registro en media_assets
    }

    return {
      coverImageUrl: relativePath,
      model: usedModel,
      referenceCount: loadedRefs.length,
      referencesUsed: loadedRefs,
      assetId,
    };
  }
}
