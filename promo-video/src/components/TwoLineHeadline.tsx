import React from 'react';
import { interpolate, spring, useCurrentFrame, useVideoConfig } from 'remotion';
import { COLORS, EASE_OUT_EXPO, FONTS, SPRING_SNAPPY } from '../theme';

interface MorphWordSpec {
  text: string;
  /** Local scene time (s) when this word becomes active */
  atSec: number;
}

interface TwoLineHeadlineProps {
  /** Line 1 — bold clean sans */
  line1: string;
  /** Line 2 static — crisp Warm Ivory tracked uppercase */
  line2?: string;
  /** Optional kinetic word morph list for Line 2 (overrides static line2) */
  morphWords?: MorphWordSpec[];
  /** Optional high-contrast micro-pill underneath */
  badge?: string;
  align?: 'left' | 'center';
  delaySec?: number;
  line1Size?: number;
  line2Size?: number;
  maxWidth?: number;
  /** Optional scene-adaptive accent overrides */
  line1Color?: string;
  line1Gradient?: string;
  line1Shadow?: string;
  badgeDotColor?: string;
  badgeBorderColor?: string;
}

const CHAR_STAGGER_SEC = 0.038; // ~1.1-1.5 frames at 30fps / snappy cascade at 60fps
const CHAR_MORPH_DUR = 0.28;
const EXIT_MORPH_DUR = 0.22;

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
  line1Color = COLORS.lime,
  line1Gradient,
  line1Shadow = '0 8px 34px rgba(184, 247, 38, 0.24)',
  badgeDotColor = COLORS.lime,
  badgeBorderColor = 'rgba(255, 255, 255, 0.22)',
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

  // Determine active & previous kinetic morph word for seamless blur-swap overlap
  let activeIdx = 0;
  if (morphWords && morphWords.length > 0) {
    for (let i = 0; i < morphWords.length; i++) {
      if (t >= morphWords[i].atSec) {
        activeIdx = i;
      }
    }
  }

  const activeWordSpec = morphWords?.[activeIdx];
  const prevWordSpec = morphWords && activeIdx > 0 ? morphWords[activeIdx - 1] : undefined;
  const elapsedSinceSwitch = activeWordSpec ? t - activeWordSpec.atSec : 99;
  const showPrevExit =
    Boolean(prevWordSpec) && elapsedSinceSwitch >= 0 && elapsedSinceSwitch < EXIT_MORPH_DUR + 0.18;

  const isCenter = align === 'center';

  const line1Style: React.CSSProperties = line1Gradient
    ? {
        backgroundImage: line1Gradient,
        WebkitBackgroundClip: 'text',
        WebkitTextFillColor: 'transparent',
        color: 'transparent',
      }
    : {
        color: line1Color,
        textShadow: line1Shadow,
      };

  const renderMorphWord = (word: string, startSec: number, isExiting: boolean) => {
    const chars = word.split('');
    return (
      <div
        style={{
          display: 'inline-flex',
          fontFamily: FONTS.display,
          fontSize: line2Size,
          fontWeight: 800,
          lineHeight: 1.0,
          letterSpacing: '0.11em',
          color: COLORS.ivoryBright,
          textTransform: 'uppercase',
          textShadow: '0 8px 36px rgba(0, 0, 0, 0.44)',
          position: isExiting ? 'absolute' : 'relative',
          left: isExiting && !isCenter ? 0 : undefined,
          pointerEvents: 'none',
          whiteSpace: 'nowrap',
        }}
      >
        {chars.map((ch, idx) => {
          if (isExiting) {
            const local = t - startSec - idx * (CHAR_STAGGER_SEC * 0.55);
            const p = interpolate(local, [0, EXIT_MORPH_DUR], [0, 1], {
              extrapolateLeft: 'clamp',
              extrapolateRight: 'clamp',
              easing: EASE_OUT_EXPO,
            });
            const blur = p * 14;
            const y = -p * 42;
            const scaleY = 1 - p * 0.34;
            return (
              <span
                key={`exit-${word}-${idx}`}
                style={{
                  display: 'inline-block',
                  whiteSpace: 'pre',
                  opacity: Math.max(0, 1 - p * 1.15),
                  transformOrigin: '50% 40%',
                  transform: `translateY(${y.toFixed(1)}px) scaleY(${scaleY.toFixed(3)})`,
                  filter: blur > 0.3 ? `blur(${blur.toFixed(1)}px)` : 'none',
                }}
              >
                {ch}
              </span>
            );
          }

          const local = t - startSec - idx * CHAR_STAGGER_SEC;
          const p = interpolate(local, [0, CHAR_MORPH_DUR], [0, 1], {
            extrapolateLeft: 'clamp',
            extrapolateRight: 'clamp',
            easing: EASE_OUT_EXPO,
          });
          const blur = (1 - p) * 14;
          const y = (1 - p) * 44;
          const scaleY = 0.64 + p * 0.36;
          const scaleX = 0.92 + p * 0.08;
          return (
            <span
              key={`in-${word}-${idx}`}
              style={{
                display: 'inline-block',
                whiteSpace: 'pre',
                opacity: p,
                transformOrigin: '50% 60%',
                transform: `translateY(${y.toFixed(1)}px) scale(${scaleX.toFixed(3)}, ${scaleY.toFixed(3)})`,
                filter: blur > 0.3 ? `blur(${blur.toFixed(1)}px)` : 'none',
              }}
            >
              {ch}
            </span>
          );
        })}
      </div>
    );
  };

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
      {/* Line 1: Bold clean sans with scene-adaptive accent */}
      <div
        style={{
          fontFamily: FONTS.display,
          fontSize: line1Size,
          fontWeight: 700,
          lineHeight: 1.06,
          letterSpacing: '-0.03em',
          opacity: line1Spring,
          transform: `translateY(${(1 - line1Spring) * 24}px)`,
          whiteSpace: 'nowrap',
          ...line1Style,
        }}
      >
        {line1}
      </div>

      {/* Line 2: Wide-tracked Warm Ivory uppercase punch word (with staggered vertical blur-morph) */}
      <div
        style={{
          marginTop: 6,
          overflow: 'visible',
          minHeight: line2Size * 1.1,
          display: 'flex',
          justifyContent: isCenter ? 'center' : 'flex-start',
          alignItems: 'center',
          position: 'relative',
          whiteSpace: 'nowrap',
        }}
      >
        {morphWords && morphWords.length > 0 && activeWordSpec ? (
          <>
            {showPrevExit && prevWordSpec
              ? renderMorphWord(prevWordSpec.text, activeWordSpec.atSec, true)
              : null}
            {renderMorphWord(activeWordSpec.text, activeWordSpec.atSec, false)}
          </>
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
                color: COLORS.ivoryBright,
                textTransform: 'uppercase',
                textShadow: '0 8px 36px rgba(0, 0, 0, 0.42)',
                transform: `translateY(${(1 - line2Progress) * 106}%)`,
                opacity: line2Progress > 0.02 ? 1 : 0,
              }}
            >
              {line2}
            </h2>
          </div>
        )}
      </div>

      {/* High-contrast readable micro-pill tag */}
      {badge ? (
        <div
          style={{
            marginTop: 22,
            display: 'inline-flex',
            alignItems: 'center',
            gap: 11,
            padding: '11px 22px',
            borderRadius: 999,
            backgroundColor: 'rgba(10, 11, 15, 0.84)',
            border: `1.5px solid ${badgeBorderColor}`,
            boxShadow: 'inset 0 1px 0 rgba(255, 255, 255, 0.12), 0 12px 30px rgba(0, 0, 0, 0.48)',
            fontFamily: FONTS.mono,
            fontSize: 17.5,
            fontWeight: 700,
            letterSpacing: '0.07em',
            color: COLORS.ivoryBright,
            opacity: badgeProgress,
            transform: `translateY(${(1 - badgeProgress) * 12}px)`,
            whiteSpace: 'nowrap',
          }}
        >
          <span
            style={{
              width: 9,
              height: 9,
              borderRadius: '50%',
              backgroundColor: badgeDotColor,
              boxShadow: `0 0 12px ${badgeDotColor}`,
              flexShrink: 0,
            }}
          />
          <span>{badge}</span>
        </div>
      ) : null}
    </div>
  );
};
