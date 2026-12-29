import React from 'react';
import { interpolate, spring, useCurrentFrame, useVideoConfig } from 'remotion';
import { COLORS, EASE_OUT_EXPO, FONTS, SPRING_SNAPPY } from '../theme';

interface MorphWordSpec {
  text: string;
  /** Local scene time (s) when this word becomes active */
  atSec: number;
}

interface TwoLineHeadlineProps {
  /** Line 1 — bold clean sans in Ozone Lime */
  line1: string;
  /** Line 2 static — crisp Warm Ivory tracked uppercase */
  line2?: string;
  /** Optional kinetic word morph list for Line 2 (overrides static line2) */
  morphWords?: MorphWordSpec[];
  /** Optional muted pill underneath */
  badge?: string;
  align?: 'left' | 'center';
  delaySec?: number;
  line1Size?: number;
  line2Size?: number;
  maxWidth?: number;
}

export const TwoLineHeadline: React.FC<TwoLineHeadlineProps> = ({
  line1,
  line2 = '',
  morphWords,
  badge,
  align = 'left',
  delaySec = 0,
  line1Size = 54,
  line2Size = 86,
  maxWidth = 720,
}) => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();
  const t = frame / fps;

  const line1Spring = spring({
    frame: Math.max(0, Math.round((t - delaySec) * fps)),
    fps,
    config: SPRING_SNAPPY,
  });

  const line2Progress = interpolate(t - (delaySec + 0.08), [0, 0.42], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_OUT_EXPO,
  });

  const badgeProgress = interpolate(t - (delaySec + 0.28), [0, 0.36], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_OUT_EXPO,
  });

  // Determine active kinetic morph word
  let activeWord = line2;
  let activeStart = delaySec + 0.08;
  if (morphWords && morphWords.length > 0) {
    activeWord = morphWords[0].text;
    activeStart = morphWords[0].atSec;
    for (const mw of morphWords) {
      if (t >= mw.atSec) {
        activeWord = mw.text;
        activeStart = mw.atSec;
      }
    }
  }

  const isCenter = align === 'center';
  const letters = activeWord.split('');

  return (
    <div
      style={{
        display: 'flex',
        flexDirection: 'column',
        alignItems: isCenter ? 'center' : 'flex-start',
        textAlign: isCenter ? 'center' : 'left',
        maxWidth,
      }}
    >
      {/* Line 1: Bold clean sans in Ozone Lime */}
      <div
        style={{
          fontFamily: FONTS.display,
          fontSize: line1Size,
          fontWeight: 700,
          lineHeight: 1.06,
          letterSpacing: '-0.03em',
          color: COLORS.lime,
          opacity: line1Spring,
          transform: `translateY(${(1 - line1Spring) * 24}px)`,
          whiteSpace: 'nowrap',
          textShadow: '0 8px 34px rgba(152, 244, 70, 0.28)',
        }}
      >
        {line1}
      </div>

      {/* Line 2: Wide-tracked Warm Ivory uppercase punch word (with optional per-letter morph) */}
      <div
        style={{
          marginTop: 6,
          overflow: 'visible',
          minHeight: line2Size * 1.08,
          display: 'flex',
          justifyContent: isCenter ? 'center' : 'flex-start',
          alignItems: 'center',
          whiteSpace: 'nowrap',
        }}
      >
        {morphWords && morphWords.length > 0 ? (
          <div
            style={{
              display: 'inline-flex',
              fontFamily: FONTS.display,
              fontSize: line2Size,
              fontWeight: 800,
              lineHeight: 1.0,
              letterSpacing: '0.11em',
              color: COLORS.ivory,
              textTransform: 'uppercase',
            }}
          >
            {letters.map((ch, idx) => {
              const local = t - activeStart - idx * 0.022;
              const p = interpolate(local, [0, 0.24], [0, 1], {
                extrapolateLeft: 'clamp',
                extrapolateRight: 'clamp',
                easing: EASE_OUT_EXPO,
              });
              const blur = (1 - p) * 10;
              const y = (1 - p) * 34;
              const scale = 0.84 + p * 0.16;
              return (
                <span
                  key={`${activeWord}-${idx}`}
                  style={{
                    display: 'inline-block',
                    whiteSpace: 'pre',
                    opacity: p,
                    transform: `translateY(${y.toFixed(1)}px) scale(${scale.toFixed(3)})`,
                    filter: blur > 0.3 ? `blur(${blur.toFixed(1)}px)` : 'none',
                  }}
                >
                  {ch}
                </span>
              );
            })}
          </div>
        ) : (
          <div style={{ overflow: 'hidden', paddingBottom: 6 }}>
            <h2
              style={{
                margin: 0,
                fontFamily: FONTS.display,
                fontSize: line2Size,
                fontWeight: 800,
                lineHeight: 1.0,
                letterSpacing: '0.11em',
                color: COLORS.ivory,
                textTransform: 'uppercase',
                transform: `translateY(${(1 - line2Progress) * 106}%)`,
                opacity: line2Progress > 0.02 ? 1 : 0,
              }}
            >
              {line2}
            </h2>
          </div>
        )}
      </div>

      {/* Optional compact muted badge */}
      {badge ? (
        <div
          style={{
            marginTop: 22,
            display: 'inline-flex',
            alignItems: 'center',
            gap: 10,
            padding: '9px 18px',
            borderRadius: 999,
            backgroundColor: 'rgba(12, 17, 8, 0.68)',
            border: `1px solid ${COLORS.limeBorder}`,
            fontFamily: FONTS.mono,
            fontSize: 15,
            fontWeight: 600,
            letterSpacing: '0.09em',
            color: COLORS.ivorySoft,
            opacity: badgeProgress,
            transform: `translateY(${(1 - badgeProgress) * 12}px)`,
            whiteSpace: 'nowrap',
          }}
        >
          <span
            style={{
              width: 8,
              height: 8,
              borderRadius: '50%',
              backgroundColor: COLORS.lime,
              boxShadow: `0 0 10px ${COLORS.lime}`,
              flexShrink: 0,
            }}
          />
          <span>{badge}</span>
        </div>
      ) : null}
    </div>
  );
};
