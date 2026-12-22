import React from 'react';

interface KynectiaLogoProps {
  size?: number;
  showText?: boolean;
  showTagline?: boolean;
  subtitle?: string;
  className?: string;
  horizontal?: boolean;
  variant?: 'dark' | 'light';
}

export const KynectiaLogo: React.FC<KynectiaLogoProps> = ({
  size = 40,
  showText = true,
  showTagline = false,
  subtitle,
  className = '',
  horizontal = true,
  variant = 'dark',
}) => {
  const logoSrc = variant === 'light' ? '/kynectia-logo-light.png' : '/kynectia-logo-dark.png';

  return (
    <div
      className={className}
      style={{
        display: 'inline-flex',
        flexDirection: 'column',
        alignItems: horizontal ? 'flex-start' : 'center',
        gap: `${Math.max(4, Math.round(size * 0.14))}px`,
        textDecoration: 'none',
        userSelect: 'none',
      }}
    >
      {showText ? (
        <img
          src={logoSrc}
          alt="Kynectia"
          style={{
            height: `${Math.round(size * 0.92)}px`,
            width: 'auto',
            maxWidth: '100%',
            objectFit: 'contain',
            display: 'block',
            filter: variant === 'dark' ? 'drop-shadow(0 0 12px rgba(0, 224, 255, 0.22))' : 'none',
          }}
        />
      ) : (
        <img
          src="/kynectia-icon.png"
          alt="Kynectia"
          style={{
            width: `${size}px`,
            height: `${size}px`,
            objectFit: 'contain',
            display: 'block',
            flexShrink: 0,
            filter: variant === 'dark' ? 'drop-shadow(0 0 12px rgba(0, 224, 255, 0.30))' : 'none',
          }}
        />
      )}

      {showTagline && (
        <span
          style={{
            fontFamily: "'Exo 2', sans-serif",
            fontSize: `${Math.max(9, Math.round(size * 0.22))}px`,
            fontWeight: 700,
            letterSpacing: '0.14em',
            color: 'var(--accent-cyan)',
            textTransform: 'uppercase',
            textAlign: horizontal ? 'left' : 'center',
          }}
        >
          ENTRENA • EVOLUCIONA • CONECTA
        </span>
      )}
      {subtitle && (
        <span
          style={{
            fontFamily: "'Exo 2', sans-serif",
            fontSize: `${Math.max(12, Math.round(size * 0.24))}px`,
            fontWeight: 500,
            color: 'var(--text-secondary)',
            textAlign: horizontal ? 'left' : 'center',
          }}
        >
          {subtitle}
        </span>
      )}
    </div>
  );
};
