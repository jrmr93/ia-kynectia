import https from 'https';
import { pool } from '../../database/pool';

export interface AutofillExerciseRequest {
  name: string;
  primaryMuscleGroupId: number;
}

export interface AutofillExerciseResult {
  difficultyLevel: 'beginner' | 'intermediate' | 'advanced';
  exerciseType: 'strength' | 'cardio' | 'flexibility' | 'hiit' | 'plyometric';
  secondaryMuscleGroupIds: number[];
  equipmentIds: number[];
  description: string;
  executionInstructions: string;
  safetyRecommendations: string;
  source: string;
  matchedName?: string;
}

interface CatalogItem {
  id: number;
  name: string;
}

interface ExternalExerciseEntry {
  id: string;
  name: string;
  force?: string | null;
  level?: string | null;
  mechanic?: string | null;
  equipment?: string | null;
  primaryMuscles?: string[];
  secondaryMuscles?: string[];
  instructions?: string[];
  category?: string | null;
}

const FREE_EXERCISE_DB_URL =
  'https://raw.githubusercontent.com/yuhonas/free-exercise-db/main/dist/exercises.json';
const CACHE_TTL_MS = 24 * 60 * 60 * 1000;

let cachedExerciseDb: ExternalExerciseEntry[] | null = null;
let cachedAt = 0;

function normalizeText(value: string): string {
  return value
    .toLowerCase()
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .replace(/[^a-z0-9\s/-]/g, ' ')
    .replace(/\s+/g, ' ')
    .trim();
}

function tokenize(value: string): string[] {
  const stopWords = new Set([
    'de', 'del', 'la', 'el', 'los', 'las', 'en', 'con', 'para', 'por', 'a', 'al', 'y', 'o', 'un', 'una',
    'the', 'with', 'on', 'in', 'to', 'of', 'and', 'or', 'for', 'a', 'an',
  ]);
  return normalizeText(value)
    .split(/[\s/-]+/)
    .filter((t) => t.length >= 2 && !stopWords.has(t));
}

// Diccionario de frases comunes de fitness Español -> Inglés para mejorar la precisión de búsqueda
const ES_TO_EN_PHRASES: Array<[RegExp, string]> = [
  [/press\s+militar/g, 'overhead press military shoulder press'],
  [/press\s+de\s+hombros?/g, 'shoulder press overhead press'],
  [/press\s+arnold/g, 'arnold dumbbell press'],
  [/press\s+de\s+banca\s+inclinad[oa]/g, 'incline bench press'],
  [/press\s+de\s+banca\s+declinad[oa]/g, 'decline bench press'],
  [/press\s+de\s+banca/g, 'bench press'],
  [/press\s+frances/g, 'ez-bar skullcrusher lying triceps press'],
  [/press\s+cerrad[oa]/g, 'close-grip barbell bench press'],
  [/sentadilla\s+bulgara/g, 'bulgarian split squat single leg squat'],
  [/sentadilla\s+frontal/g, 'front barbell squat'],
  [/sentadilla\s+sumo/g, 'sumo squat'],
  [/sentadilla\s+goblet|sentadilla\s+copa/g, 'goblet squat'],
  [/sentadilla/g, 'squat'],
  [/peso\s+muerto\s+rumano/g, 'romanian deadlift'],
  [/peso\s+muerto\s+sumo/g, 'sumo deadlift'],
  [/peso\s+muerto/g, 'deadlift'],
  [/dominadas?\s+supinas?/g, 'chin-up'],
  [/dominadas?\s+pronas?|dominadas?/g, 'pullups pull-up'],
  [/jalon\s+al\s+pecho|jalon\s+dorsal/g, 'wide-grip lat pulldown'],
  [/remo\s+con\s+barra/g, 'bent over barbell row'],
  [/remo\s+con\s+mancuerna/g, 'one-arm dumbbell row'],
  [/remo\s+en\s+polea|remo\s+sentado|remo\s+gironda/g, 'seated cable rows'],
  [/remo\s+al\s+menton/g, 'upright row'],
  [/remo/g, 'row'],
  [/fondos?\s+en\s+paralelas|fondos?\s+de\s+pecho/g, 'dips chest'],
  [/fondos?\s+de\s+triceps|fondos?\s+en\s+banco/g, 'bench dips'],
  [/fondos?/g, 'dips'],
  [/flexiones?\s+de\s+pecho|flexiones?|lagartijas?/g, 'pushups push-up'],
  [/curl\s+martillo/g, 'hammer curls'],
  [/curl\s+predicador|curl\s+scott/g, 'preacher curl'],
  [/curl\s+concentrado/g, 'concentration curls'],
  [/curl\s+de\s+biceps|curl\s+biceps/g, 'bicep curl'],
  [/curl\s+femoral|curl\s+de\s+piernas?/g, 'lying leg curls'],
  [/extension\s+de\s+cuadriceps|extension\s+de\s+piernas?/g, 'leg extensions'],
  [/extension\s+de\s+triceps|jalon\s+de\s+triceps/g, 'triceps pushdown triceps extension'],
  [/patada\s+de\s+triceps/g, 'tricep dumbbell kickback'],
  [/patada\s+de\s+gluteo/g, 'glute kickback'],
  [/empuje\s+de\s+cadera|hip\s+thrust/g, 'barbell hip thrust barbell glute bridge'],
  [/puente\s+de\s+gluteo/g, 'butt lift bridge glute bridge'],
  [/zancadas?|estocadas?|desplantes?/g, 'lunges lunge'],
  [/prensa\s+de\s+piernas?/g, 'leg press'],
  [/elevacion(es)?\s+lateral(es)?/g, 'side lateral raise'],
  [/elevacion(es)?\s+frontal(es)?/g, 'front raise'],
  [/pajaros?|vuelos?\s+posteriores?/g, 'rear delt fly bent over dumbbell rear delt raise'],
  [/aperturas?\s+con\s+mancuernas|aperturas?/g, 'dumbbell flyes cable crossover'],
  [/cruce\s+de\s+poleas?/g, 'cable crossover'],
  [/face\s+pull/g, 'face pull'],
  [/encogimientos?\s+de\s+hombros?/g, 'shrug'],
  [/elevacion(es)?\s+de\s+talones?|gemelos?|pantorrillas?/g, 'calf raises'],
  [/plancha\s+lateral/g, 'side plank'],
  [/plancha\s+abdominal|plancha/g, 'plank'],
  [/elevacion(es)?\s+de\s+piernas?/g, 'leg raise'],
  [/rueda\s+abdominal/g, 'ab roller'],
  [/giros?\s+rusos?|russian\s+twist/g, 'russian twist'],
  [/escaladores?|mountain\s+climbers?/g, 'mountain climbers'],
  [/salto\s+al\s+cajon|box\s+jump/g, 'box jump'],
  [/saltos?\s+de\s+tijera|jumping\s+jacks?/g, 'jumping jacks'],
  [/burpees?/g, 'burpee'],
  [/crunch|abdominales?/g, 'crunch'],
  [/mancuernas?/g, 'dumbbell'],
  [/barra\s+olimpica|barra\s+z|barra/g, 'barbell'],
  [/polea|cable/g, 'cable'],
  [/bandas?\s+elasticas?|bandas?/g, 'bands'],
  [/maquina/g, 'machine'],
  [/inclinad[oa]/g, 'incline'],
  [/declinad[oa]/g, 'decline'],
  [/sentad[oa]/g, 'seated'],
  [/de\s+pie/g, 'standing'],
  [/acostad[oa]/g, 'lying'],
  [/unilateral|a\s+una\s+mano/g, 'one-arm single'],
];

async function fetchWithTimeout(url: string, options: RequestInit = {}, timeoutMs = 8000): Promise<Response> {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  try {
    return await fetch(url, {
      ...options,
      signal: controller.signal,
      headers: {
        'User-Agent': 'KynectiaAdmin/1.0 (+http://192.168.20.8)',
        ...(options.headers || {}),
      },
    });
  } finally {
    clearTimeout(timer);
  }
}

function httpsGetIpv4(urlString: string, timeoutMs = 6000): Promise<{ status: number; body: string }> {
  return new Promise((resolve, reject) => {
    const parsed = new URL(urlString);
    const req = https.request(
      {
        hostname: parsed.hostname,
        port: parsed.port || 443,
        path: `${parsed.pathname}${parsed.search}`,
        method: 'GET',
        family: 4,
        headers: {
          'User-Agent': 'Mozilla/5.0 (compatible; KynectiaAdmin/1.0)',
          Accept: 'application/json,text/plain,*/*',
        },
      },
      (res) => {
        const chunks: Buffer[] = [];
        res.on('data', (chunk) => chunks.push(Buffer.isBuffer(chunk) ? chunk : Buffer.from(chunk)));
        res.on('end', () => {
          resolve({
            status: res.statusCode || 0,
            body: Buffer.concat(chunks).toString('utf8'),
          });
        });
      }
    );
    req.setTimeout(timeoutMs, () => {
      req.destroy(new Error('Timeout HTTPS IPv4'));
    });
    req.on('error', reject);
    req.end();
  });
}

async function translateChunkIpv4(text: string, sl: 'es' | 'en', tl: 'es' | 'en'): Promise<string | null> {
  if (!text.trim()) return null;

  // Proveedor 1: Google Translate gtx (IPv4)
  try {
    const url = `https://translate.googleapis.com/translate_a/single?client=gtx&sl=${sl}&tl=${tl}&dt=t&q=${encodeURIComponent(text)}`;
    const res = await httpsGetIpv4(url, 5000);
    if (res.status === 200) {
      const json: any = JSON.parse(res.body);
      if (Array.isArray(json) && Array.isArray(json[0])) {
        const translated = json[0]
          .map((chunk: any) => (Array.isArray(chunk) ? String(chunk[0] || '') : ''))
          .join('')
          .trim();
        if (translated) return translated;
      }
    }
  } catch {
    // probar siguiente proveedor
  }

  // Proveedor 2: clients5.google.com (IPv4)
  try {
    const url = `https://clients5.google.com/translate_a/t?client=dict-chrome-ex&sl=${sl}&tl=${tl}&q=${encodeURIComponent(text)}`;
    const res = await httpsGetIpv4(url, 5000);
    if (res.status === 200) {
      const json: any = JSON.parse(res.body);
      if (Array.isArray(json) && typeof json[0] === 'string' && json[0].trim()) {
        return json[0].trim();
      }
      if (Array.isArray(json) && Array.isArray(json[0]) && typeof json[0][0] === 'string') {
        return json[0][0].trim();
      }
    }
  } catch {
    // probar siguiente proveedor
  }

  // Proveedor 3: MyMemory (IPv4, hasta 480 chars por fragmento)
  try {
    const clipped = text.length > 480 ? text.slice(0, 480) : text;
    const url = `https://api.mymemory.translated.net/get?q=${encodeURIComponent(clipped)}&langpair=${sl}%7C${tl}`;
    const res = await httpsGetIpv4(url, 6000);
    if (res.status === 200) {
      const json: any = JSON.parse(res.body);
      const translated = json?.responseData?.translatedText;
      if (typeof translated === 'string' && translated.trim() && !translated.includes('MYMEMORY WARNING')) {
        return translated.trim();
      }
    }
  } catch {
    // sin traducción disponible
  }

  return null;
}

async function translateText(text: string, sl: 'es' | 'en', tl: 'es' | 'en'): Promise<string | null> {
  return translateChunkIpv4(text, sl, tl);
}

async function translateStepsToSpanish(steps: string[]): Promise<string | null> {
  if (!steps.length) return null;
  // Intentar primero en un solo bloque si es corto (< 1400 chars), si falla traducir paso a paso en paralelo
  const joined = steps.map((s, i) => `${i + 1}. ${s.trim()}`).join('\n');
  if (joined.length <= 1400) {
    const bulk = await translateChunkIpv4(joined, 'en', 'es');
    if (bulk) {
      const lines = bulk
        .split(/\r?\n/)
        .map((l) => l.trim())
        .filter(Boolean);
      if (lines.length >= Math.min(2, steps.length)) {
        return lines
          .map((line, idx) => (/^\d+[\.\)]\s*/.test(line) ? line : `${idx + 1}. ${line}`))
          .join('\n');
      }
    }
  }

  const translatedList = await Promise.all(
    steps.slice(0, 8).map((step) => translateChunkIpv4(step.trim(), 'en', 'es'))
  );
  const valid = translatedList.filter((s): s is string => Boolean(s && s.trim()));
  if (valid.length === 0) return null;
  return valid.map((step, idx) => `${idx + 1}. ${step.replace(/^\d+[\.\)]\s*/, '')}`).join('\n');
}

async function loadFreeExerciseDb(): Promise<ExternalExerciseEntry[]> {
  const now = Date.now();
  if (cachedExerciseDb && now - cachedAt < CACHE_TTL_MS) {
    return cachedExerciseDb;
  }
  const res = await fetchWithTimeout(FREE_EXERCISE_DB_URL, {}, 10000);
  if (!res.ok) {
    throw new Error(`No se pudo descargar el catálogo de ejercicios (${res.status})`);
  }
  const data = (await res.json()) as ExternalExerciseEntry[];
  cachedExerciseDb = data;
  cachedAt = now;
  return data;
}

// Mapeo entre el nombre del grupo muscular de Kynectia (ES) y los tags en inglés de free-exercise-db
function getExpectedExternalMuscles(kynectiaMuscleName: string): string[] {
  const norm = normalizeText(kynectiaMuscleName);
  if (norm.includes('pectoral') || norm.includes('pecho')) return ['chest'];
  if (norm.includes('dorsal') || norm.includes('espalda')) return ['lats', 'middle back', 'lower back', 'traps'];
  if (norm.includes('cuadricep')) return ['quadriceps'];
  if (norm.includes('isquio') || norm.includes('femoral')) return ['hamstrings'];
  if (norm.includes('deltoid') || norm.includes('hombro')) return ['shoulders', 'traps'];
  if (norm.includes('bicep')) return ['biceps', 'forearms'];
  if (norm.includes('tricep')) return ['triceps'];
  if (norm.includes('glute')) return ['glutes', 'abductors', 'adductors'];
  if (norm.includes('abdom') || norm.includes('core')) return ['abdominals', 'lower back'];
  if (norm.includes('pantorrill') || norm.includes('gemelo')) return ['calves'];
  return [];
}

function mapExternalMuscleToKynectiaId(extMuscle: string, musclesCatalog: CatalogItem[]): number | null {
  const m = normalizeText(extMuscle);
  const findByKeywords = (keywords: string[]): number | null => {
    const found = musclesCatalog.find((item) => {
      const n = normalizeText(item.name);
      return keywords.some((k) => n.includes(k));
    });
    return found ? found.id : null;
  };

  if (m === 'chest') return findByKeywords(['pectoral', 'pecho']);
  if (m === 'lats' || m === 'middle back' || m === 'lower back' || m === 'traps') {
    return findByKeywords(['dorsal', 'espalda']);
  }
  if (m === 'quadriceps') return findByKeywords(['cuadricep']);
  if (m === 'hamstrings') return findByKeywords(['isquio', 'femoral']);
  if (m === 'shoulders' || m === 'neck') return findByKeywords(['deltoid', 'hombro']);
  if (m === 'biceps' || m === 'forearms') return findByKeywords(['bicep']);
  if (m === 'triceps') return findByKeywords(['tricep']);
  if (m === 'glutes' || m === 'abductors' || m === 'adductors') return findByKeywords(['glute']);
  if (m === 'abdominals') return findByKeywords(['abdom', 'core']);
  if (m === 'calves') return findByKeywords(['pantorrill', 'gemelo']);
  return null;
}

function mapEquipmentToKynectiaIds(
  exerciseNameEs: string,
  extEquipment: string | null | undefined,
  extExerciseName: string | undefined,
  equipmentCatalog: CatalogItem[]
): number[] {
  const combined = normalizeText(`${exerciseNameEs} ${extEquipment || ''} ${extExerciseName || ''}`);
  const ids = new Set<number>();

  const addByKeywords = (keywords: string[]) => {
    const found = equipmentCatalog.find((eq) => {
      const n = normalizeText(eq.name);
      return keywords.some((k) => n.includes(k));
    });
    if (found) ids.add(found.id);
  };

  if (/\b(mancuerna|mancuernas|dumbbell|dumbbells|kettlebell)\b/.test(combined)) {
    addByKeywords(['mancuerna']);
  }
  if (/\b(barra|barbell|olimpica|ez-bar|e-z curl bar|ez bar)\b/.test(combined) && !/\bbarra de dominadas\b/.test(combined)) {
    addByKeywords(['barra olimpica', 'barra']);
  }
  if (/\b(banco|bench|inclinad|declinad|incline|decline|banca|predicador|preacher)\b/.test(combined)) {
    addByKeywords(['banco']);
  }
  if (/\b(polea|cable|crossover|jalon|pulldown|pushdown|face pull)\b/.test(combined)) {
    addByKeywords(['polea', 'crossover']);
  }
  if (/\b(banda|bandas|elastica|bands|liga|resistencia)\b/.test(combined)) {
    addByKeywords(['banda', 'resistencia']);
  }
  if (/\b(dominada|dominadas|pullup|pull-up|chin-up|chinup|barra fija|barra de dominadas)\b/.test(combined)) {
    addByKeywords(['dominada']);
  }
  if (/\b(prensa|leg press)\b/.test(combined)) {
    addByKeywords(['prensa']);
  }
  if (/\b(colchoneta|mat|plancha|plank|crunch|sit-up|situp|puente|bridge|abdominales en suelo|suelo|floor|stretching|estiramiento)\b/.test(combined)) {
    addByKeywords(['colchoneta']);
  }

  return Array.from(ids);
}

function mapDifficulty(extLevel?: string | null, exerciseNameEs?: string): 'beginner' | 'intermediate' | 'advanced' {
  const level = normalizeText(extLevel || '');
  if (level === 'beginner') return 'beginner';
  if (level === 'expert' || level === 'advanced') return 'advanced';
  if (level === 'intermediate') return 'intermediate';

  const nameNorm = normalizeText(exerciseNameEs || '');
  if (/\b(olimpic|arrancada|snatch|clean|muscle up|pistol|bulgara|dominada con lastre|peso muerto)\b/.test(nameNorm)) {
    return 'advanced';
  }
  if (/\b(plancha|puente|crunch|maquina|prensa|extension|curl|estiramiento|caminata)\b/.test(nameNorm)) {
    return 'beginner';
  }
  return 'intermediate';
}

function mapExerciseType(
  extCategory?: string | null,
  exerciseNameEs?: string
): 'strength' | 'cardio' | 'flexibility' | 'hiit' | 'plyometric' {
  const cat = normalizeText(extCategory || '');
  const nameNorm = normalizeText(exerciseNameEs || '');

  if (/\b(hiit|tabata|burpees?|mountain climber|escalador|sprint|battle rope)\b/.test(nameNorm)) {
    return 'hiit';
  }
  if (cat === 'plyometrics' || /\b(salto|jump|pliometr|explosiv)\b/.test(nameNorm)) {
    return 'plyometric';
  }
  if (cat === 'cardio' || /\b(correr|trote|cinta|eliptica|bicicleta|spinning|saltar la cuerda|jumping jack|cardio)\b/.test(nameNorm)) {
    return 'cardio';
  }
  if (cat === 'stretching' || /\b(estiramiento|movilidad|yoga|pilates|flexibilidad|plancha|plank)\b/.test(nameNorm)) {
    return 'flexibility';
  }
  return 'strength';
}

function inferDefaultSecondaryMuscles(
  primaryMuscleName: string,
  primaryMuscleId: number,
  exerciseNameEs: string,
  musclesCatalog: CatalogItem[]
): number[] {
  const pNorm = normalizeText(primaryMuscleName);
  const nameNorm = normalizeText(exerciseNameEs);
  const result = new Set<number>();

  const addMuscle = (keywords: string[]) => {
    const found = musclesCatalog.find((m) => {
      if (m.id === primaryMuscleId) return false;
      const n = normalizeText(m.name);
      return keywords.some((k) => n.includes(k));
    });
    if (found) result.add(found.id);
  };

  if (pNorm.includes('pectoral')) {
    addMuscle(['tricep']);
    addMuscle(['deltoid', 'hombro']);
  } else if (pNorm.includes('dorsal') || pNorm.includes('espalda')) {
    addMuscle(['bicep']);
    if (/\b(peso muerto|deadlift|hiperextension)\b/.test(nameNorm)) {
      addMuscle(['glute']);
      addMuscle(['isquio']);
    } else {
      addMuscle(['deltoid', 'hombro']);
      addMuscle(['abdom', 'core']);
    }
  } else if (pNorm.includes('cuadricep')) {
    addMuscle(['glute']);
    addMuscle(['isquio']);
    addMuscle(['abdom', 'core']);
  } else if (pNorm.includes('isquio')) {
    addMuscle(['glute']);
    addMuscle(['dorsal', 'espalda']);
    addMuscle(['pantorrill']);
  } else if (pNorm.includes('deltoid') || pNorm.includes('hombro')) {
    addMuscle(['tricep']);
    if (/\b(remo|pajaro|posterior|face pull)\b/.test(nameNorm)) {
      addMuscle(['dorsal', 'espalda']);
    } else {
      addMuscle(['abdom', 'core']);
    }
  } else if (pNorm.includes('bicep')) {
    addMuscle(['dorsal', 'espalda']);
    addMuscle(['deltoid', 'hombro']);
  } else if (pNorm.includes('tricep')) {
    addMuscle(['pectoral']);
    addMuscle(['deltoid', 'hombro']);
  } else if (pNorm.includes('glute')) {
    addMuscle(['isquio']);
    addMuscle(['cuadricep']);
    addMuscle(['abdom', 'core']);
  } else if (pNorm.includes('abdom') || pNorm.includes('core')) {
    addMuscle(['dorsal', 'espalda']);
    addMuscle(['glute']);
  } else if (pNorm.includes('pantorrill')) {
    addMuscle(['isquio']);
    addMuscle(['cuadricep']);
  }

  return Array.from(result).slice(0, 3);
}

function buildSafetyRecommendations(params: {
  exerciseName: string;
  primaryMuscleName: string;
  difficulty: 'beginner' | 'intermediate' | 'advanced';
  mechanic?: string | null;
  equipmentNames: string[];
}): string {
  const tips: string[] = [];
  const pNorm = normalizeText(params.primaryMuscleName);
  const nameNorm = normalizeText(params.exerciseName);

  // Recomendación específica por grupo muscular / patrón biomecánico
  if (pNorm.includes('pectoral')) {
    tips.push('Mantén retracción escapular firme contra el banco y los codos en un ángulo aproximado de 45° respecto al torso para proteger los hombros.');
    tips.push('Evita rebotar el peso sobre el pecho y controla la fase de descenso durante 2 a 3 segundos.');
  } else if (pNorm.includes('dorsal') || pNorm.includes('espalda')) {
    tips.push('Mantén la columna vertebral neutra durante todo el recorrido, evitando redondear la zona lumbar.');
    tips.push('Inicia la tracción retrayendo los omóplatos y evita impulsarte con balanceos bruscos del torso.');
  } else if (pNorm.includes('cuadricep')) {
    tips.push('Alinea las rodillas en dirección a las puntas de los pies evitando que colapsen hacia adentro (valgo).');
    tips.push('Mantén los talones firmemente apoyados, el pecho erguido y el core activo para proteger la zona lumbar.');
  } else if (pNorm.includes('isquio') || pNorm.includes('glute')) {
    tips.push('Ejecuta la bisagra desde la cadera manteniendo la espalda completamente neutra y el abdomen contraído.');
    tips.push('Evita hiperextender la zona lumbar al finalizar la subida; concentra la contracción en glúteos e isquiotibiales.');
  } else if (pNorm.includes('deltoid') || pNorm.includes('hombro')) {
    tips.push('Activa el core y los glúteos para evitar arquear en exceso la espalda baja durante el levantamiento.');
    tips.push('Evita encoger los trapecios hacia las orejas y trabaja en el plano escapular con cargas controladas.');
  } else if (pNorm.includes('bicep') || pNorm.includes('tricep')) {
    tips.push('Mantén los codos estables y pegados al eje del movimiento para evitar compensar con impulso de espalda u hombros.');
    tips.push('Mantén las muñecas firmes en posición neutra y evita bloquear bruscamente las articulaciones al extender.');
  } else if (pNorm.includes('abdom') || pNorm.includes('core')) {
    tips.push('Mantén la zona lumbar protegida (pelvis neutra o ligera retroversión) y evita tirar del cuello o la cabeza con las manos.');
    tips.push('Acompaña cada repetición con respiración controlada, exhalando durante la fase de mayor contracción.');
  } else if (pNorm.includes('pantorrill')) {
    tips.push('Realiza el rango completo de movimiento con una breve pausa en la parte superior e inferior sin rebotes bruscos.');
    tips.push('Mantén los tobillos alineados sin girar el peso hacia el borde externo del pie.');
  } else {
    tips.push('Mantén la columna neutra, el core activado y ejecuta cada repetición con control técnico antes de incrementar el peso.');
  }

  // Tip adicional según implemento o dificultad
  const eqNorm = normalizeText(params.equipmentNames.join(' '));
  if (eqNorm.includes('barra olimpica')) {
    tips.push('Utiliza siempre seguros/collarines en la barra olímpica y solicita supervisión (spotter) al trabajar con cargas altas.');
  } else if (eqNorm.includes('mancuerna')) {
    tips.push('Controla la simetría entre ambos brazos y deposita las mancuernas de forma segura al concluir la serie.');
  } else if (eqNorm.includes('polea')) {
    tips.push('Verifica el pasador de carga en la torre de poleas y mantén tensión constante sin dejar caer los bloques.');
  } else if (eqNorm.includes('dominada')) {
    tips.push('Evita el balanceo descontrolado (kipping) y desciende hasta una extensión controlada sin colgar pasivamente los hombros.');
  } else if (/\b(salto|pliometr|burpee)\b/.test(nameNorm)) {
    tips.push('Amortigua cada aterrizaje flexionando suavemente tobillos, rodillas y cadera sobre una superficie estable.');
  } else if (params.difficulty === 'advanced' || params.mechanic === 'compound') {
    tips.push('Realiza 1 o 2 series de aproximación con carga ligera para calentar articulaciones y afinar la técnica.');
  }

  return tips.map((t) => `• ${t}`).join('\n');
}

function buildFallbackInstructions(exerciseName: string, primaryMuscleName: string, equipmentNames: string[]): string {
  const equipText =
    equipmentNames.length > 0
      ? `utilizando ${equipmentNames.join(' y ').toLowerCase()}`
      : 'con tu propio peso corporal en una superficie estable';

  return [
    `1. Posición inicial: Adopta una postura estable ${equipText}, alineando la columna vertebral en posición neutra y activando el abdomen antes de iniciar "${exerciseName}".`,
    `2. Fase excéntrica (control): Inicia el movimiento de forma controlada (2 a 3 segundos) manteniendo la tensión continua sobre ${primaryMuscleName.toLowerCase()} sin perder la postura.`,
    `3. Punto de máxima tensión: Llega a un rango de movimiento completo y cómodo sin provocar dolor articular ni compensaciones con otros segmentos.`,
    `4. Fase concéntrica: Exhala mientras ejecutas la contracción principal de forma firme y fluida hasta regresar a la posición inicial.`,
    `5. Continuidad: Realiza una breve pausa de control y repite el movimiento durante las repeticiones planificadas manteniendo siempre la técnica.`,
  ].join('\n');
}

async function fetchWikipediaSummaryEs(exerciseName: string): Promise<string | null> {
  try {
    const searchUrl = `https://es.wikipedia.org/w/api.php?action=query&list=search&srsearch=${encodeURIComponent(
      `${exerciseName} ejercicio entrenamiento`
    )}&format=json&srlimit=2`;
    const searchRes = await fetchWithTimeout(searchUrl, {}, 5000);
    if (!searchRes.ok) return null;
    const searchJson: any = await searchRes.json();
    const firstHit = searchJson?.query?.search?.[0];
    if (!firstHit?.title) return null;

    // Verificar mínima relevancia entre el título encontrado y el ejercicio
    const queryTokens = tokenize(exerciseName);
    const titleTokens = tokenize(firstHit.title);
    const overlap = queryTokens.filter((t) => titleTokens.some((tt) => tt.includes(t) || t.includes(tt)));
    if (overlap.length === 0) return null;

    const extractUrl = `https://es.wikipedia.org/w/api.php?action=query&prop=extracts&exintro&explaintext&titles=${encodeURIComponent(
      firstHit.title
    )}&format=json`;
    const extractRes = await fetchWithTimeout(extractUrl, {}, 5000);
    if (!extractRes.ok) return null;
    const extractJson: any = await extractRes.json();
    const pages = extractJson?.query?.pages;
    if (!pages) return null;
    const page = Object.values(pages)[0] as any;
    const extract = typeof page?.extract === 'string' ? page.extract.trim() : '';
    if (!extract || extract.length < 40) return null;
    return extract.length > 420 ? `${extract.slice(0, 417).trim()}...` : extract;
  } catch {
    return null;
  }
}

// Tier 1 opcional: si el servidor tiene GEMINI_API_KEY o OPENAI_API_KEY en .env, consulta la IA directamente
async function tryLlmAutofill(
  exerciseName: string,
  primaryMuscle: CatalogItem,
  musclesCatalog: CatalogItem[],
  equipmentCatalog: CatalogItem[]
): Promise<AutofillExerciseResult | null> {
  const geminiKey = process.env.GEMINI_API_KEY?.trim();
  const openaiKey = process.env.OPENAI_API_KEY?.trim();
  if (!geminiKey && !openaiKey) return null;

  const secondaryOptions = musclesCatalog
    .filter((m) => m.id !== primaryMuscle.id)
    .map((m) => `${m.id}: ${m.name}`)
    .join(', ');
  const equipmentOptions = equipmentCatalog.map((e) => `${e.id}: ${e.name}`).join(', ');

  const prompt = `Eres un entrenador profesional de fuerza y biomecánica. Devuelve ÚNICAMENTE un JSON válido (sin markdown ni texto extra) en español para el ejercicio "${exerciseName}" cuyo músculo principal es "${primaryMuscle.name}".
Usa exactamente estas claves:
- "difficultyLevel": uno de "beginner", "intermediate", "advanced"
- "exerciseType": uno de "strength", "cardio", "flexibility", "hiit", "plyometric"
- "secondaryMuscleGroupIds": array de IDs numéricos elegidos SOLO de [${secondaryOptions}] (máximo 3, puede ser vacío)
- "equipmentIds": array de IDs numéricos elegidos SOLO de [${equipmentOptions}] (puede ser vacío si es solo peso corporal)
- "description": descripción breve en 1-2 oraciones en español
- "executionInstructions": instrucciones paso a paso numeradas (1. ... 2. ... 3. ... 4. ...) separadas por salto de línea en español
- "safetyRecommendations": 2-3 recomendaciones clave de seguridad y tips posturales en español con viñetas (• ...)`;

  try {
    let rawText = '';
    if (geminiKey) {
      const model = process.env.GEMINI_MODEL || 'gemini-2.0-flash';
      const res = await fetchWithTimeout(
        `https://generativelanguage.googleapis.com/v1beta/models/${model}:generateContent?key=${encodeURIComponent(geminiKey)}`,
        {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({
            contents: [{ parts: [{ text: prompt }] }],
            generationConfig: { responseMimeType: 'application/json', temperature: 0.3 },
          }),
        },
        12000
      );
      if (!res.ok) return null;
      const json: any = await res.json();
      rawText = json?.candidates?.[0]?.content?.parts?.[0]?.text || '';
    } else if (openaiKey) {
      const model = process.env.OPENAI_MODEL || 'gpt-4o-mini';
      const res = await fetchWithTimeout(
        'https://api.openai.com/v1/chat/completions',
        {
          method: 'POST',
          headers: {
            'Content-Type': 'application/json',
            Authorization: `Bearer ${openaiKey}`,
          },
          body: JSON.stringify({
            model,
            response_format: { type: 'json_object' },
            temperature: 0.3,
            messages: [{ role: 'user', content: prompt }],
          }),
        },
        12000
      );
      if (!res.ok) return null;
      const json: any = await res.json();
      rawText = json?.choices?.[0]?.message?.content || '';
    }

    const cleaned = rawText.replace(/^```json\s*/i, '').replace(/```$/i, '').trim();
    const parsed = JSON.parse(cleaned);

    const validDifficulties = new Set(['beginner', 'intermediate', 'advanced']);
    const validTypes = new Set(['strength', 'cardio', 'flexibility', 'hiit', 'plyometric']);
    const validMuscleIds = new Set(musclesCatalog.filter((m) => m.id !== primaryMuscle.id).map((m) => m.id));
    const validEquipIds = new Set(equipmentCatalog.map((e) => e.id));

    return {
      difficultyLevel: validDifficulties.has(parsed.difficultyLevel) ? parsed.difficultyLevel : 'intermediate',
      exerciseType: validTypes.has(parsed.exerciseType) ? parsed.exerciseType : 'strength',
      secondaryMuscleGroupIds: Array.isArray(parsed.secondaryMuscleGroupIds)
        ? parsed.secondaryMuscleGroupIds.map(Number).filter((id: number) => validMuscleIds.has(id))
        : [],
      equipmentIds: Array.isArray(parsed.equipmentIds)
        ? parsed.equipmentIds.map(Number).filter((id: number) => validEquipIds.has(id))
        : [],
      description: String(parsed.description || '').trim(),
      executionInstructions: String(parsed.executionInstructions || '').trim(),
      safetyRecommendations: String(parsed.safetyRecommendations || '').trim(),
      source: geminiKey ? 'IA (Gemini)' : 'IA (OpenAI)',
      matchedName: exerciseName,
    };
  } catch {
    return null;
  }
}

function findBestExternalExercise(
  db: ExternalExerciseEntry[],
  englishCandidates: string[],
  expectedExtMuscles: string[]
): { entry: ExternalExerciseEntry; score: number } | null {
  const candidateTokenSets = englishCandidates
    .map((c) => tokenize(c))
    .filter((tokens) => tokens.length > 0);
  const allQueryTokens = Array.from(new Set(candidateTokenSets.flat()));

  if (allQueryTokens.length === 0) return null;

  let bestEntry: ExternalExerciseEntry | null = null;
  let bestScore = 0;

  for (const entry of db) {
    const entryNameNorm = normalizeText(entry.name);
    const entryTokens = tokenize(entry.name);
    if (entryTokens.length === 0) continue;

    let score = 0;

    // Coincidencia exacta o por frase contenida
    for (const cand of englishCandidates) {
      const candNorm = normalizeText(cand);
      if (!candNorm) continue;
      if (entryNameNorm === candNorm) score += 60;
      else if (entryNameNorm.includes(candNorm) || candNorm.includes(entryNameNorm)) score += 22;
    }

    // Coincidencia por tokens (exacta y prefijo)
    let matchedCount = 0;
    for (const qt of allQueryTokens) {
      const exact = entryTokens.includes(qt);
      const partial = !exact && entryTokens.some((et) => (qt.length >= 4 && (et.startsWith(qt) || qt.startsWith(et))));
      if (exact) {
        score += 14;
        matchedCount++;
      } else if (partial) {
        score += 8;
        matchedCount++;
      }
    }

    if (matchedCount === 0) continue;

    // Precisión relativa respecto al largo del nombre del candidato
    const precision = matchedCount / Math.max(entryTokens.length, 1);
    score += precision * 15;

    // Bonus fuerte si el músculo principal coincide con el seleccionado por el usuario
    const entryPrimary = (entry.primaryMuscles || []).map((m) => normalizeText(m));
    const entrySecondary = (entry.secondaryMuscles || []).map((m) => normalizeText(m));
    if (expectedExtMuscles.length > 0) {
      if (entryPrimary.some((m) => expectedExtMuscles.includes(m))) {
        score += 18;
      } else if (entrySecondary.some((m) => expectedExtMuscles.includes(m))) {
        score += 6;
      } else {
        score -= 8;
      }
    }

    // Bonus adicional por modificadores específicos (inclinado, declinado, sentado, de pie, mancuerna, barra, polea)
    const keyModifiers = ['incline', 'decline', 'seated', 'standing', 'dumbbell', 'barbell', 'cable', 'romanian', 'bulgarian', 'sumo', 'front', 'hammer', 'preacher', 'side', 'lateral', 'rear'];
    for (const mod of keyModifiers) {
      if (allQueryTokens.includes(mod) && entryTokens.includes(mod)) {
        score += 12;
      }
    }

    // Bonus si coincide el implemento mencionado en la búsqueda
    if (entry.equipment) {
      const eqNorm = normalizeText(entry.equipment);
      if (allQueryTokens.some((t) => eqNorm.includes(t))) {
        score += 10;
      }
    }

    // Penalizar variantes demasiado largas o nicho si hay opciones más directas
    if (entryTokens.length > 5) {
      score -= (entryTokens.length - 5) * 1.5;
    }

    if (score > bestScore) {
      bestScore = score;
      bestEntry = entry;
    }
  }

  if (!bestEntry || bestScore < 20) return null;
  return { entry: bestEntry, score: bestScore };
}

export class ExerciseAutofillService {
  static async autofill(req: AutofillExerciseRequest): Promise<AutofillExerciseResult> {
    const cleanName = req.name.trim();

    // Cargar catálogos actuales de PostgreSQL para mapear siempre a IDs reales
    const [musclesRes, equipmentRes] = await Promise.all([
      pool.query<CatalogItem>('SELECT id, name FROM muscle_groups ORDER BY id ASC;'),
      pool.query<CatalogItem>('SELECT id, name FROM equipment ORDER BY id ASC;'),
    ]);

    const musclesCatalog = musclesRes.rows;
    const equipmentCatalog = equipmentRes.rows;

    const primaryMuscle = musclesCatalog.find((m) => m.id === req.primaryMuscleGroupId);
    if (!primaryMuscle) {
      throw { statusCode: 400, message: 'El grupo muscular principal seleccionado no existe.' };
    }

    // Tier 1: Si existe clave de IA (Gemini / OpenAI) configurada en el servidor
    const llmResult = await tryLlmAutofill(cleanName, primaryMuscle, musclesCatalog, equipmentCatalog);
    if (llmResult) {
      return llmResult;
    }

    // Tier 2: Búsqueda real en Internet (Free Exercise DB + Traducción ES<->EN + Wikipedia ES)
    let dictTranslated = normalizeText(cleanName);
    for (const [regex, replacement] of ES_TO_EN_PHRASES) {
      dictTranslated = dictTranslated.replace(regex, replacement);
    }

    const [googleEnName, dbResult, wikiSummaryEs] = await Promise.all([
      translateText(cleanName, 'es', 'en'),
      loadFreeExerciseDb().catch(() => [] as ExternalExerciseEntry[]),
      fetchWikipediaSummaryEs(cleanName),
    ]);

    const englishCandidates = [cleanName, dictTranslated, googleEnName || ''].filter((s) => s.trim().length > 0);
    const expectedExtMuscles = getExpectedExternalMuscles(primaryMuscle.name);
    const bestMatch = findBestExternalExercise(dbResult, englishCandidates, expectedExtMuscles);

    if (bestMatch) {
      const entry = bestMatch.entry;

      const difficultyLevel = mapDifficulty(entry.level, cleanName);
      const exerciseType = mapExerciseType(entry.category, cleanName);

      // Músculos secundarios desde la ficha real + respaldo biomecánico si viene vacío
      const secondarySet = new Set<number>();
      for (const extMuscle of [...(entry.secondaryMuscles || []), ...(entry.primaryMuscles || [])]) {
        const mappedId = mapExternalMuscleToKynectiaId(extMuscle, musclesCatalog);
        if (mappedId && mappedId !== primaryMuscle.id) {
          secondarySet.add(mappedId);
        }
      }
      if (secondarySet.size === 0) {
        for (const id of inferDefaultSecondaryMuscles(primaryMuscle.name, primaryMuscle.id, cleanName, musclesCatalog)) {
          secondarySet.add(id);
        }
      }
      const secondaryMuscleGroupIds = Array.from(secondarySet).slice(0, 4);

      const equipmentIds = mapEquipmentToKynectiaIds(cleanName, entry.equipment, entry.name, equipmentCatalog);
      const equipmentNames = equipmentCatalog
        .filter((eq) => equipmentIds.includes(eq.id))
        .map((eq) => eq.name);

      // Traducir instrucciones paso a paso reales al español por IPv4
      let executionInstructions = '';
      if (entry.instructions && entry.instructions.length > 0) {
        const translatedInstructions = await translateStepsToSpanish(entry.instructions);
        if (translatedInstructions) {
          executionInstructions = translatedInstructions;
        }
      }
      if (!executionInstructions) {
        executionInstructions = buildFallbackInstructions(cleanName, primaryMuscle.name, equipmentNames);
      }

      const safetyRecommendations = buildSafetyRecommendations({
        exerciseName: cleanName,
        primaryMuscleName: primaryMuscle.name,
        difficulty: difficultyLevel,
        mechanic: entry.mechanic,
        equipmentNames,
      });

      const description =
        wikiSummaryEs ||
        `Ejercicio de ${
          exerciseType === 'strength'
            ? 'fuerza e hipertrofia'
            : exerciseType === 'cardio'
              ? 'resistencia cardiovascular'
              : exerciseType === 'hiit'
                ? 'acondicionamiento HIIT'
                : exerciseType === 'plyometric'
                  ? 'potencia pliométrica'
                  : 'flexibilidad y control corporal'
        } enfocado en ${primaryMuscle.name.toLowerCase()}${
          equipmentNames.length > 0 ? ` con ${equipmentNames.join(', ').toLowerCase()}` : ' con peso corporal'
        }.`;

      return {
        difficultyLevel,
        exerciseType,
        secondaryMuscleGroupIds,
        equipmentIds,
        description,
        executionInstructions,
        safetyRecommendations,
        source: 'Internet (Base Global de Ejercicios + Traducción ES)',
        matchedName: entry.name,
      };
    }

    // Respaldo inteligente cuando el ejercicio es muy personalizado o no coincide directamente
    const difficultyLevel = mapDifficulty(null, cleanName);
    const exerciseType = mapExerciseType(null, cleanName);
    const secondaryMuscleGroupIds = inferDefaultSecondaryMuscles(
      primaryMuscle.name,
      primaryMuscle.id,
      cleanName,
      musclesCatalog
    );
    const equipmentIds = mapEquipmentToKynectiaIds(cleanName, null, undefined, equipmentCatalog);
    const equipmentNames = equipmentCatalog
      .filter((eq) => equipmentIds.includes(eq.id))
      .map((eq) => eq.name);

    return {
      difficultyLevel,
      exerciseType,
      secondaryMuscleGroupIds,
      equipmentIds,
      description:
        wikiSummaryEs ||
        `Ejercicio enfocado en el desarrollo de ${primaryMuscle.name.toLowerCase()}${
          equipmentNames.length > 0 ? ` utilizando ${equipmentNames.join(', ').toLowerCase()}` : ''
        }.`,
      executionInstructions: buildFallbackInstructions(cleanName, primaryMuscle.name, equipmentNames),
      safetyRecommendations: buildSafetyRecommendations({
        exerciseName: cleanName,
        primaryMuscleName: primaryMuscle.name,
        difficulty: difficultyLevel,
        equipmentNames,
      }),
      source: wikiSummaryEs
        ? 'Internet (Wikipedia ES + Motor Biomecánico)'
        : 'Motor Biomecánico Kynectia',
    };
  }
}
