import React from 'react';
import { Dumbbell, Play } from 'lucide-react';
import { getMediaUrl } from '../api/client';
import { useExerciseVideoPreview } from '../context/ExerciseVideoPreviewContext';

interface ExerciseThumbnailProps {
  exerciseId?: number | null;
  name: string;
  nameEn?: string | null;
  imageUrl?: string | null;
  videoUrl?: string | null;
  width?: number;
  height?: number;
  borderRadius?: number;
  showPlayBadge?: boolean;
}

/**
 * Miniatura clicable de ejercicio reutilizable en todas las tablas y modales del panel.
 * Al hacer clic abre el visor modal compacto con el video reproduciéndose en bucle.
 */
export const ExerciseThumbnail: React.FC<ExerciseThumbnailProps> = ({
  exerciseId,
  name,
  nameEn,
  imageUrl,
  videoUrl,
  width = 40,
  height = 50,
  borderRadius = 7,
  showPlayBadge = true,
}) => {
  const { openVideoPreview } = useExerciseVideoPreview();
  const resolvedImg = imageUrl && imageUrl.trim().length > 0 ? getMediaUrl(imageUrl) : '';
  const hasVideo = !!(videoUrl && videoUrl.trim().length > 0);

  const handleClick = (e: React.MouseEvent) => {
    e.preventDefault();
    e.stopPropagation();
    openVideoPreview({
      exerciseId,
      name,
      nameEn,
      imageUrl,
      videoUrl,
    });
  };

  return (
    <button
      type="button"
      onClick={handleClick}
      title={hasVideo ? `Ver video en bucle: ${name}` : `Vista previa: ${name}`}
      style={{
        position: 'relative',
        width: `${width}px`,
        height: `${height}px`,
        padding: 0,
        borderRadius: `${borderRadius}px`,
        overflow: 'hidden',
        flexShrink: 0,
        border: hasVideo ? '1px solid rgba(0, 224, 255, 0.35)' : '1px solid rgba(255, 255, 255, 0.12)',
        background: '#0b1220',
        display: 'flex',
        alignItems: 'center',
        justifyContent: 'center',
        cursor: 'pointer',
        transition: 'transform 0.14s ease, border-color 0.14s ease',
      }}
      onMouseEnter={(e) => {
        e.currentTarget.style.transform = 'scale(1.06)';
        e.currentTarget.style.borderColor = '#00E0FF';
      }}
      onMouseLeave={(e) => {
        e.currentTarget.style.transform = 'scale(1)';
        e.currentTarget.style.borderColor = hasVideo ? 'rgba(0, 224, 255, 0.35)' : 'rgba(255, 255, 255, 0.12)';
      }}
    >
      {resolvedImg ? (
        <img
          src={resolvedImg}
          alt={name}
          loading="lazy"
          decoding="async"
          style={{
            width: '100%',
            height: '100%',
            objectFit: 'cover',
            objectPosition: 'center',
            display: 'block',
          }}
        />
      ) : (
        <Dumbbell size={Math.max(12, Math.round(width * 0.4))} color="rgba(0, 224, 255, 0.65)" />
      )}

      {showPlayBadge && hasVideo && (
        <span
          style={{
            position: 'absolute',
            right: '2px',
            bottom: '2px',
            width: width <= 32 ? '13px' : '16px',
            height: width <= 32 ? '13px' : '16px',
            borderRadius: '999px',
            background: 'rgba(0, 0, 0, 0.72)',
            border: '1px solid rgba(0, 224, 255, 0.6)',
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
            pointerEvents: 'none',
          }}
        >
          <Play size={width <= 32 ? 7 : 8} fill="#00E0FF" color="#00E0FF" />
        </span>
      )}
    </button>
  );
};
