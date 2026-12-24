import React, { createContext, useCallback, useContext, useEffect, useRef, useState } from 'react';
import { X, RefreshCw, Film, Dumbbell } from 'lucide-react';
import { apiRequest, getMediaUrl } from '../api/client';
import type { Exercise } from '../types';

export interface ExerciseVideoPreviewTarget {
  exerciseId?: number | null;
  name: string;
  nameEn?: string | null;
  imageUrl?: string | null;
  videoUrl?: string | null;
}

interface ExerciseVideoPreviewContextValue {
  openVideoPreview: (target: ExerciseVideoPreviewTarget) => void;
  closeVideoPreview: () => void;
}

const ExerciseVideoPreviewContext = createContext<ExerciseVideoPreviewContextValue | null>(null);

export const useExerciseVideoPreview = () => {
  const ctx = useContext(ExerciseVideoPreviewContext);
  if (!ctx) {
    throw new Error('useExerciseVideoPreview debe usarse dentro de ExerciseVideoPreviewProvider');
  }
  return ctx;
};

export const ExerciseVideoPreviewProvider: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const [target, setTarget] = useState<ExerciseVideoPreviewTarget | null>(null);
  const [resolvedVideoUrl, setResolvedVideoUrl] = useState<string>('');
  const [resolvedImageUrl, setResolvedImageUrl] = useState<string>('');
  const [resolvedNameEn, setResolvedNameEn] = useState<string>('');
  const [loadingMeta, setLoadingMeta] = useState(false);
  const [videoReady, setVideoReady] = useState(false);
  const [videoError, setVideoError] = useState(false);

  const videoRef = useRef<HTMLVideoElement | null>(null);
  const metaCacheRef = useRef<Map<number, { videoUrl?: string; imageUrl?: string; nameEn?: string }>>(new Map());

  const closeVideoPreview = useCallback(() => {
    const v = videoRef.current;
    if (v) {
      try {
        v.pause();
        v.removeAttribute('src');
        v.load();
      } catch {
        // Ignorar errores de limpieza de video
      }
    }
    setTarget(null);
    setResolvedVideoUrl('');
    setResolvedImageUrl('');
    setResolvedNameEn('');
    setLoadingMeta(false);
    setVideoReady(false);
    setVideoError(false);
  }, []);

  const openVideoPreview = useCallback((next: ExerciseVideoPreviewTarget) => {
    setTarget(next);
    setVideoReady(false);
    setVideoError(false);

    const directVideo = next.videoUrl?.trim() || '';
    const directImage = next.imageUrl?.trim() || '';
    const directNameEn = next.nameEn?.trim() || '';

    setResolvedVideoUrl(directVideo);
    setResolvedImageUrl(directImage);
    setResolvedNameEn(directNameEn);

    // Si ya tenemos el video o no hay ID para consultar, no hacemos petición extra
    if (directVideo || !next.exerciseId || next.exerciseId <= 0) {
      setLoadingMeta(false);
      return;
    }

    const cached = metaCacheRef.current.get(next.exerciseId);
    if (cached) {
      if (cached.videoUrl) setResolvedVideoUrl(cached.videoUrl);
      if (!directImage && cached.imageUrl) setResolvedImageUrl(cached.imageUrl);
      if (!directNameEn && cached.nameEn) setResolvedNameEn(cached.nameEn);
      setLoadingMeta(false);
      return;
    }

    const requestExerciseId = next.exerciseId;
    setLoadingMeta(true);
    apiRequest<Exercise>(`/exercises/${requestExerciseId}`)
      .then((res) => {
        const data = res.data;
        const entry = {
          videoUrl: data?.demo_video_url || '',
          imageUrl: data?.demo_image_url || '',
          nameEn: data?.name_en || '',
        };
        metaCacheRef.current.set(requestExerciseId, entry);
        setTarget((curr) => {
          if (!curr || curr.exerciseId !== requestExerciseId) return curr;
          if (entry.videoUrl) setResolvedVideoUrl(entry.videoUrl);
          if (!directImage && entry.imageUrl) setResolvedImageUrl(entry.imageUrl);
          if (!directNameEn && entry.nameEn) setResolvedNameEn(entry.nameEn);
          return curr;
        });
      })
      .catch(() => {
        // Si falla la consulta, se muestra la portada disponible
      })
      .finally(() => {
        setLoadingMeta(false);
      });
  }, []);

  useEffect(() => {
    if (!target) return;
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        e.stopPropagation();
        closeVideoPreview();
      }
    };
    window.addEventListener('keydown', onKeyDown, true);
    return () => window.removeEventListener('keydown', onKeyDown, true);
  }, [target, closeVideoPreview]);

  const videoSrc = resolvedVideoUrl ? getMediaUrl(resolvedVideoUrl) : '';
  const posterSrc = resolvedImageUrl ? getMediaUrl(resolvedImageUrl) : '';

  return (
    <ExerciseVideoPreviewContext.Provider value={{ openVideoPreview, closeVideoPreview }}>
      {children}

      {target && (
        <div
          onMouseDown={(e) => {
            if (e.target === e.currentTarget) {
              e.stopPropagation();
              closeVideoPreview();
            }
          }}
          style={{
            position: 'fixed',
            inset: 0,
            zIndex: 1400,
            background: 'rgba(3, 6, 12, 0.78)',
            backdropFilter: 'blur(6px)',
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
            padding: '16px',
          }}
        >
          <div
            onClick={(e) => e.stopPropagation()}
            style={{
              width: '100%',
              maxWidth: '340px',
              background: '#0f1623',
              border: '1px solid rgba(0, 224, 255, 0.35)',
              borderRadius: '16px',
              boxShadow: '0 24px 60px rgba(0, 0, 0, 0.65)',
              overflow: 'hidden',
              display: 'flex',
              flexDirection: 'column',
            }}
          >
            {/* Cabecera compacta */}
            <div
              style={{
                display: 'flex',
                alignItems: 'flex-start',
                justifyContent: 'space-between',
                gap: '10px',
                padding: '12px 14px',
                borderBottom: '1px solid rgba(255,255,255,0.08)',
              }}
            >
              <div style={{ minWidth: 0 }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: '6px' }}>
                  <Film size={14} color="#00E0FF" style={{ flexShrink: 0 }} />
                  <h4
                    style={{
                      margin: 0,
                      fontSize: '0.92rem',
                      fontWeight: 700,
                      color: '#ffffff',
                      lineHeight: 1.25,
                    }}
                  >
                    {target.name}
                  </h4>
                </div>
                {resolvedNameEn && (
                  <p
                    style={{
                      margin: '2px 0 0',
                      fontSize: '0.73rem',
                      color: 'var(--accent-cyan)',
                      fontStyle: 'italic',
                    }}
                  >
                    {resolvedNameEn}
                  </p>
                )}
              </div>
              <button
                type="button"
                onClick={closeVideoPreview}
                title="Cerrar vista previa"
                style={{
                  background: 'rgba(255,255,255,0.06)',
                  border: 'none',
                  color: '#cbd5e1',
                  cursor: 'pointer',
                  padding: '5px',
                  borderRadius: '8px',
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'center',
                  flexShrink: 0,
                }}
              >
                <X size={16} />
              </button>
            </div>

            {/* Área vertical 9:16 optimizada para reproducción en bucle */}
            <div
              style={{
                position: 'relative',
                width: '100%',
                aspectRatio: '9 / 16',
                maxHeight: '72vh',
                background: '#05080f',
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
                overflow: 'hidden',
              }}
            >
              {loadingMeta ? (
                <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', gap: '10px', color: 'var(--text-muted)' }}>
                  <RefreshCw size={24} className="spin-animation" color="#00E0FF" />
                  <span style={{ fontSize: '0.8rem' }}>Cargando video...</span>
                </div>
              ) : videoSrc && !videoError ? (
                <>
                  {!videoReady && (
                    <div
                      style={{
                        position: 'absolute',
                        inset: 0,
                        display: 'flex',
                        alignItems: 'center',
                        justifyContent: 'center',
                        background: posterSrc ? `url(${posterSrc}) center/cover` : '#05080f',
                        zIndex: 1,
                      }}
                    >
                      <div
                        style={{
                          padding: '10px',
                          borderRadius: '999px',
                          background: 'rgba(0,0,0,0.65)',
                          display: 'flex',
                        }}
                      >
                        <RefreshCw size={20} className="spin-animation" color="#00E0FF" />
                      </div>
                    </div>
                  )}
                  <video
                    ref={videoRef}
                    src={videoSrc}
                    poster={posterSrc || undefined}
                    autoPlay
                    loop
                    muted
                    playsInline
                    controls
                    preload="auto"
                    onLoadedData={() => setVideoReady(true)}
                    onCanPlay={() => setVideoReady(true)}
                    onError={() => setVideoError(true)}
                    style={{
                      width: '100%',
                      height: '100%',
                      objectFit: 'contain',
                      background: '#000000',
                    }}
                  />
                </>
              ) : posterSrc ? (
                <div style={{ position: 'relative', width: '100%', height: '100%' }}>
                  <img
                    src={posterSrc}
                    alt={target.name}
                    style={{ width: '100%', height: '100%', objectFit: 'contain', background: '#05080f' }}
                  />
                  <div
                    style={{
                      position: 'absolute',
                      left: '12px',
                      right: '12px',
                      bottom: '12px',
                      padding: '8px 10px',
                      borderRadius: '8px',
                      background: 'rgba(10, 14, 22, 0.85)',
                      border: '1px solid rgba(255,255,255,0.1)',
                      color: '#cbd5e1',
                      fontSize: '0.75rem',
                      textAlign: 'center',
                    }}
                  >
                    {videoError
                      ? 'No se pudo reproducir el video de este ejercicio.'
                      : 'Este ejercicio aún no tiene video asignado.'}
                  </div>
                </div>
              ) : (
                <div
                  style={{
                    display: 'flex',
                    flexDirection: 'column',
                    alignItems: 'center',
                    gap: '10px',
                    padding: '24px',
                    color: 'var(--text-muted)',
                    textAlign: 'center',
                  }}
                >
                  <Dumbbell size={32} color="rgba(0, 224, 255, 0.5)" />
                  <span style={{ fontSize: '0.82rem' }}>
                    {videoError
                      ? 'No se pudo reproducir el video de este ejercicio.'
                      : 'Este ejercicio aún no tiene portada ni video asignado.'}
                  </span>
                </div>
              )}
            </div>
          </div>
        </div>
      )}
    </ExerciseVideoPreviewContext.Provider>
  );
};
