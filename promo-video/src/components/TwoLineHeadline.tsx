import React from 'react';
import { interpolate, spring, useCurrentFrame, useVideoConfig } from 'remotion';
import { EASE_OUT_EXPO, FONTS, SPRING_SNAPPY } from '../theme';

interface MorphWordSpec {
  text: string;
  /** Local scene time (s) when this word becomes active */
  atSec: number;
}

interface TwoLineHeadlineProps {
  /** Line 1 — bold clean sans in Ozone Lime (78px 16:9 / 68px 9:16) */
  line1: string;
  /** Line 2 static — pure crisp White ExtraBold tracked uppercase (108px 16:9 / 86px 9:16) */
  line2?: string;
  /** Optional stretched motion-blur kinetic word morph list for Line 2 */
  morphWords?: MorphWordSpec[];
  align?: 'left' | 'center';
  /** Local scene time (s) */
  timeSec?: number;
  delaySec?: number;
  line1Size?: number;
  line2Size?: number;
  maxWidth?: number;
  line1Color?: string;
  line1Gradient?: string;
  /** Kept optional for backwards-compat with standalone OzoneLyricsShowcase (unused in main ad) */
  badge?: string;
}

// 1.5-frame per-character stagger at 30fps (0.05s) for snappy liquid Blindvfx snap
const CHAR_STAGGER_SEC = 0.045;
const IN_DUR = 0.30;
const OUT_DUR = 0.24;

export const TwoLineHeadline: React.FC<TwoLineHeadlineProps> = ({
  line1,
  line2 = '',
  morphWords,
  align = 'left',
  timeSec,
  delaySec = 0,
  line1Size,
  line2Size,
  maxWidth = 860,
  line1Color = '#C8FF3D',
  line1Gradient,
}) => {
  const frame = useCurrentFrame();
  const { fps, width, height } = useVideoConfig();
  const isPortrait = height > width;
  const t = timeSec !== undefined ? timeSec : frame / fps;

  const fs1 = line1Size ?? (isPortrait ? 68 : 78);
  const fs2 = line2Size ?? (isPortrait ? 86 : 108);

  const line1Spring = spring({
    frame: Math.max(0, Math.round((t - delaySec) * fps)),
    fps,
    config: SPRING_SNAPPY,
  });

  const line2Progress = interpolate(t - (delaySec + 0.07), [0, 0.38], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_OUT_EXPO,
  });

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
    Boolean(prevWordSpec) && elapsedSinceSwitch >= 0 && elapsedSinceSwitch < OUT_DUR + 0.2;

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
        textShadow: '0 10px 38px rgba(200, 255, 61, 0.28)',
      };

  // Liquid stretched motion-blur morph (TUNE -> MUSIC snap!)
  // scaleY: 1 -> 1.55 -> 0.5 -> 1, translateY: 0 -> -50 / +50 -> 0, blur peak 14px
  const renderMorphWord = (word: string, startSec: number, isExiting: boolean) => {
    const chars = word.split('');
    return (
      <div
        style={{
          display: 'inline-flex',
          fontFamily: FONTS.display,
          fontSize: fs2,
          fontWeight: 800,
          lineHeight: 0.95,
          letterSpacing: '0.06em',
          color: '#FFFFFF',
          textTransform: 'uppercase',
          textShadow: '0 12px 42px rgba(0, 0, 0, 0.45)',
          position: isExiting ? 'absolute' : 'relative',
          left: isExiting && !isCenter ? 0 : undefined,
          pointerEvents: 'none',
          whiteSpace: 'nowrap',
        }}
      >
        {chars.map((ch, idx) => {
          if (isExiting) {
            const local = t - startSec - idx * (CHAR_STAGGER_SEC * 0.65);
            const p = interpolate(local, [0, OUT_DUR], [0, 1], {
              extrapolateLeft: 'clamp',
              extrapolateRight: 'clamp',
              easing: EASE_OUT_EXPO,
            });
            // Stretch vertically on launch then compress out upward with 14px blur
            const scaleY = p < 0.45 ? 1 + (p / 0.45) * 0.55 : 1.55 - ((p - 0.45) / 0.55) * 1.05;
            const y = -p * 52;
            const blur = Math.sin(p * Math.PI * 0.85) * 14;
            return (
              <span
                key={`exit-${word}-${idx}`}
                style={{
                  display: 'inline-block',
                  whiteSpace: 'pre',
                  opacity: Math.max(0, 1 - p * 1.25),
                  transformOrigin: '50% 45%',
                  transform: `translateY(${y.toFixed(1)}px) scaleY(${scaleY.toFixed(3)})`,
                  filter: blur > 0.3 ? `blur(${blur.toFixed(1)}px)` : 'none',
                }}
              >
                {ch}
              </span>
            );
          }

          const local = t - startSec - idx * CHAR_STAGGER_SEC;
          const p = interpolate(local, [0, IN_DUR], [0, 1], {
            extrapolateLeft: 'clamp',
            extrapolateRight: 'clamp',
            easing: EASE_OUT_EXPO,
          });
          // Enter stretched tall -> whip down to 0.82 bounce -> snap crisp 1.0!
          const scaleY =
            p < 0.4
              ? 0.5 + (p / 0.4) * 1.05
              : p < 0.78
                ? 1.55 - ((p - 0.4) / 0.38) * 0.7
                : 0.85 + ((p - 0.78) / 0.22) * 0.15;
          const y = (1 - p) * 52;
          const blur = (1 - p) * 14;
          return (
            <span
              key={`in-${word}-${idx}`}
              style={{
                display: 'inline-block',
                whiteSpace: 'pre',
                opacity: Math.min(1, p * 1.4),
                transformOrigin: '50% 55%',
                transform: `translateY(${y.toFixed(1)}px) scaleY(${scaleY.toFixed(3)})`,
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
      {/* Massive Line 1: Bold/Medium Ozone Lime */}
      <div
        style={{
          fontFamily: FONTS.display,
          fontSize: fs1,
          fontWeight: 700,
          lineHeight: 1.0,
          letterSpacing: '-0.03em',
          opacity: line1Spring,
          transform: `translateY(${(1 - line1Spring) * 28}px)`,
          whiteSpace: 'nowrap',
          ...line1Style,
        }}
      >
        {line1}
      </div>

      {/* Massive Line 2: Pure Crisp White ExtraBold uppercase (0.06em tracked, ZERO pill clutter) */}
      <div
        style={{
          marginTop: 10,
          overflow: 'visible',
          minHeight: fs2 * 1.02,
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
                fontSize: fs2,
                fontWeight: 800,
                lineHeight: 0.95,
                letterSpacing: '0.06em',
                color: '#FFFFFF',
                textTransform: 'uppercase',
                textShadow: '0 12px 42px rgba(0, 0, 0, 0.45)',
                transform: `translateY(${(1 - line2Progress) * 108}%)`,
                opacity: line2Progress > 0.02 ? 1 : 0,
              }}
            >
              {line2}
            </h2>
          </div>
        )}
      </div>

    </div>
  );
};
