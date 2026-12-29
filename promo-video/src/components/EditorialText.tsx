import React from 'react';
import { interpolate, spring, useCurrentFrame, useVideoConfig } from 'remotion';
import { COLORS, EASE_OUT_EXPO, FONTS, SPRING_SNAPPY } from '../theme';

interface EditorialTextProps {
  eyebrow: string;
  headline: string;
  subline?: string;
  align?: 'left' | 'center';
  delayFrames?: number;
  headlineSize?: number;
  maxWidth?: number;
}

export const EditorialText: React.FC<EditorialTextProps> = ({
  eyebrow,
  headline,
  subline,
  align = 'left',
  delayFrames = 0,
  headlineSize = 72,
  maxWidth = 680,
}) => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();
  const scale = fps / 60;

  const f0 = Math.round(delayFrames * scale);
  const f1 = f0 + Math.round(6 * scale);
  const f2 = f1 + Math.round(6 * scale);

  const eyebrowProgress = spring({
    frame: frame - f0,
    fps,
    config: SPRING_SNAPPY,
  });

  const headlineProgress = interpolate(frame - f1, [0, Math.round(28 * scale)], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_OUT_EXPO,
  });

  const subProgress = interpolate(frame - f2, [0, Math.round(24 * scale)], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_OUT_EXPO,
  });

  const isCenter = align === 'center';

  return (
    <div
      style={{
        maxWidth,
        textAlign: isCenter ? 'center' : 'left',
        display: 'flex',
        flexDirection: 'column',
        alignItems: isCenter ? 'center' : 'flex-start',
      }}
    >
      {/* Eyebrow pill */}
      <div
        style={{
          display: 'inline-flex',
          alignItems: 'center',
          gap: 10,
          padding: '8px 16px',
          borderRadius: 999,
          backgroundColor: 'rgba(255,255,255,0.045)',
          border: `1px solid ${COLORS.rimLight}`,
          fontFamily: FONTS.mono,
          fontSize: 15,
          fontWeight: 600,
          letterSpacing: '0.16em',
          color: COLORS.stone,
          textTransform: 'uppercase',
          marginBottom: 22,
          opacity: eyebrowProgress,
          transform: `translateY(${(1 - eyebrowProgress) * 14}px)`,
        }}
      >
        <span
          style={{
            width: 8,
            height: 8,
            borderRadius: '50%',
            backgroundColor: COLORS.lime,
            boxShadow: `0 0 12px ${COLORS.lime}`,
          }}
        />
        <span>{eyebrow}</span>
      </div>

      {/* Masked Headline */}
      <div style={{ overflow: 'hidden', paddingBottom: 6 }}>
        <h2
          style={{
            margin: 0,
            fontFamily: FONTS.display,
            fontSize: headlineSize,
            fontWeight: 700,
            lineHeight: 1.02,
            letterSpacing: '-0.04em',
            color: COLORS.ivory,
            transform: `translateY(${(1 - headlineProgress) * 105}%)`,
            opacity: headlineProgress > 0.02 ? 1 : 0,
          }}
        >
          {headline}
        </h2>
      </div>

      {/* Optional Subline */}
      {subline ? (
        <p
          style={{
            margin: '18px 0 0',
            fontFamily: FONTS.mono,
            fontSize: 18,
            fontWeight: 500,
            letterSpacing: '0.08em',
            color: COLORS.stone,
            opacity: subProgress,
            transform: `translateY(${(1 - subProgress) * 12}px)`,
          }}
        >
          {subline}
        </p>
      ) : null}
    </div>
  );
};
