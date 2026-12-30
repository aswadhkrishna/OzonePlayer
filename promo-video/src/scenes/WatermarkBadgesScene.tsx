import React from 'react';
import { AbsoluteFill, interpolate, spring, useCurrentFrame, useVideoConfig } from 'remotion';
import { AmbientDepthOrbs } from '../components/AmbientDepthOrbs';
import { LimeOrbBackdrop } from '../components/LimeOrbBackdrop';
import { TwoLineHeadline } from '../components/TwoLineHeadline';
import { COLORS, FONTS } from '../theme';

interface BadgeSpec {
  label: string;
  /** Viewport percentage positions (all >= 72px safe margin from borders) */
  x: string;
  y: string;
  size: number;
  blur: number;
  opacity: number;
  phase: number;
  /** Studio glass coin color accents */
  accentHex: string;
  tintCenter: string;
  tintMid: string;
  border: string;
  glow: string;
  textColor: string;
}

const BADGE_THEMES = {
  lime: {
    accentHex: COLORS.lime,
    tintCenter: 'rgba(184, 247, 38, 0.30)',
    tintMid: 'rgba(95, 166, 18, 0.14)',
    border: 'rgba(184, 247, 38, 0.62)',
    glow: 'rgba(184, 247, 38, 0.24)',
    textColor: COLORS.limePeak,
  },
  gold: {
    accentHex: COLORS.gold,
    tintCenter: 'rgba(245, 196, 83, 0.32)',
    tintMid: 'rgba(196, 126, 24, 0.14)',
    border: 'rgba(245, 196, 83, 0.64)',
    glow: 'rgba(245, 196, 83, 0.24)',
    textColor: '#FFE8AD',
  },
  cyan: {
    accentHex: COLORS.cyan,
    tintCenter: 'rgba(69, 217, 255, 0.30)',
    tintMid: 'rgba(26, 128, 178, 0.14)',
    border: 'rgba(69, 217, 255, 0.62)',
    glow: 'rgba(69, 217, 255, 0.24)',
    textColor: '#B8F2FF',
  },
  coral: {
    accentHex: COLORS.coral,
    tintCenter: 'rgba(240, 132, 74, 0.30)',
    tintMid: 'rgba(168, 66, 36, 0.14)',
    border: 'rgba(240, 132, 74, 0.60)',
    glow: 'rgba(240, 132, 74, 0.22)',
    textColor: '#FFD2B8',
  },
  stereo: {
    accentHex: COLORS.cyan,
    tintCenter: 'rgba(184, 247, 38, 0.24)',
    tintMid: 'rgba(69, 217, 255, 0.18)',
    border: 'rgba(140, 238, 224, 0.60)',
    glow: 'rgba(69, 217, 255, 0.22)',
    textColor: COLORS.ivoryBright,
  },
  lavender: {
    accentHex: COLORS.lavender,
    tintCenter: 'rgba(199, 184, 255, 0.28)',
    tintMid: 'rgba(94, 114, 235, 0.14)',
    border: 'rgba(199, 184, 255, 0.58)',
    glow: 'rgba(138, 102, 224, 0.22)',
    textColor: '#EAE4FF',
  },
} as const;

// Staggered order: ↓, FLAC, L/R, 15-EQ, 3D, TTML — all >= 72px safe margin from borders
const BADGES_LANDSCAPE: BadgeSpec[] = [
  { label: '↓', x: '9%', y: '17%', size: 132, blur: 0, opacity: 0.96, phase: 0.2, ...BADGE_THEMES.lime },
  { label: 'FLAC', x: '80%', y: '16%', size: 146, blur: 0, opacity: 0.98, phase: 1.1, ...BADGE_THEMES.gold },
  { label: 'L/R', x: '45%', y: '12%', size: 108, blur: 0.8, opacity: 0.86, phase: 0.7, ...BADGE_THEMES.stereo },
  { label: '15-EQ', x: '12%', y: '67%', size: 152, blur: 0.6, opacity: 0.92, phase: 2.0, ...BADGE_THEMES.cyan },
  { label: '3D', x: '77%', y: '66%', size: 136, blur: 0, opacity: 0.96, phase: 2.8, ...BADGE_THEMES.coral },
  { label: 'TTML', x: '46%', y: '74%', size: 112, blur: 0.6, opacity: 0.88, phase: 1.6, ...BADGE_THEMES.lavender },
];

const BADGES_PORTRAIT: BadgeSpec[] = [
  { label: '↓', x: '10%', y: '16%', size: 138, blur: 0, opacity: 0.96, phase: 0.2, ...BADGE_THEMES.lime },
  { label: 'FLAC', x: '72%', y: '17%', size: 150, blur: 0, opacity: 0.98, phase: 1.1, ...BADGE_THEMES.gold },
  { label: 'L/R', x: '42%', y: '11%', size: 114, blur: 0.8, opacity: 0.86, phase: 0.7, ...BADGE_THEMES.stereo },
  { label: '15-EQ', x: '10%', y: '70%', size: 150, blur: 0.5, opacity: 0.92, phase: 2.0, ...BADGE_THEMES.cyan },
  { label: '3D', x: '73%', y: '72%', size: 140, blur: 0, opacity: 0.96, phase: 2.8, ...BADGE_THEMES.coral },
  { label: 'TTML', x: '41%', y: '78%', size: 116, blur: 0.6, opacity: 0.88, phase: 1.6, ...BADGE_THEMES.lavender },
];

// Tuned for crisp spring overshoot: scale 0.6 -> ~1.06 -> 1.0
const SPRING_BADGE_POP = {
  damping: 10,
  stiffness: 210,
  mass: 0.72,
} as const;

export const WatermarkBadgesScene: React.FC<{ audioPulse: number }> = ({ audioPulse }) => {
  const frame = useCurrentFrame();
  const { fps, width, height, durationInFrames } = useVideoConfig();
  const isPortrait = height > width;
  const t = frame / fps;

  // Continuous horizontal glide for hollow-stroke background watermarks
  const driftA = interpolate(frame, [0, durationInFrames], [-90, 140], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });
  const driftB = interpolate(frame, [0, durationInFrames], [120, -130], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });

  const badges = isPortrait ? BADGES_PORTRAIT : BADGES_LANDSCAPE;

  return (
    <LimeOrbBackdrop preset="watermark" audioPulse={audioPulse}>
      <AmbientDepthOrbs palette="watermark" audioPulse={audioPulse} />
      <AbsoluteFill
        style={{
          justifyContent: 'center',
          alignItems: 'center',
          overflow: 'hidden',
          zIndex: 2,
        }}
      >
        {/* Faint huge hollow-stroke background watermark scrolling horizontally */}
        <div
          style={{
            position: 'absolute',
            top: isPortrait ? '24%' : '12%',
            left: '50%',
            transform: `translate3d(calc(-50% + ${driftA.toFixed(1)}px), 0, 0)`,
            fontFamily: FONTS.display,
            fontSize: isPortrait ? 230 : 270,
            fontWeight: 900,
            letterSpacing: '0.1em',
            color: 'transparent',
            WebkitTextStroke: '2px rgba(184, 247, 38, 0.14)',
            whiteSpace: 'nowrap',
            pointerEvents: 'none',
            userSelect: 'none',
          }}
        >
          LOSSLESS &nbsp; LOSSLESS &nbsp; LOSSLESS
        </div>

        <div
          style={{
            position: 'absolute',
            bottom: isPortrait ? '22%' : '10%',
            left: '50%',
            transform: `translate3d(calc(-50% + ${driftB.toFixed(1)}px), 0, 0)`,
            fontFamily: FONTS.display,
            fontSize: isPortrait ? 210 : 250,
            fontWeight: 900,
            letterSpacing: '0.1em',
            color: 'transparent',
            WebkitTextStroke: '2px rgba(245, 241, 235, 0.09)',
            whiteSpace: 'nowrap',
            pointerEvents: 'none',
            userSelect: 'none',
          }}
        >
          DOWNLOAD &nbsp; DOWNLOAD &nbsp; DOWNLOAD
        </div>

        {/* 6 Multi-Tone Studio Glass Coin Badges with staggered spring overshoot */}
        {badges.map((b, idx) => {
          const delaySec = idx * 0.075;
          const localFrame = Math.max(0, frame - Math.round(delaySec * fps));
          const pop = spring({
            frame: localFrame,
            fps,
            config: SPRING_BADGE_POP,
          });
          const popScale = 0.6 + pop * 0.4; // overshoots cleanly past 1.0 (~1.06) then settles at 1.0
          const floatY = Math.sin(t * 2.3 + b.phase) * 11;
          const floatX = Math.cos(t * 1.65 + b.phase) * 7;
          const pulse = 1 + audioPulse * 0.045;

          return (
            <div
              key={b.label}
              style={{
                position: 'absolute',
                left: b.x,
                top: b.y,
                width: b.size,
                height: b.size,
                borderRadius: '50%',
                background: `radial-gradient(circle at 32% 28%, ${b.tintCenter} 0%, ${b.tintMid} 54%, rgba(7, 7, 9, 0.80) 100%)`,
                border: `1.5px solid ${b.border}`,
                boxShadow: `inset 0 1.5px 0 rgba(255,255,255,0.28), inset 0 0 0 11px rgba(255,255,255,0.035), 0 18px 44px rgba(0, 0, 0, 0.58), 0 0 34px ${b.glow}`,
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
                opacity: Math.min(1, pop * 1.2) * b.opacity,
                filter: b.blur > 0 ? `blur(${b.blur}px)` : 'none',
                transform: `translate3d(${floatX.toFixed(1)}px, ${((1 - Math.min(1, pop)) * 24 + floatY).toFixed(1)}px, 0) scale(${(popScale * pulse).toFixed(4)})`,
                zIndex: b.blur > 0 ? 1 : 2,
              }}
            >
              {/* Inner concentric glass ring */}
              <div
                style={{
                  position: 'absolute',
                  inset: 13,
                  borderRadius: '50%',
                  border: '1px solid rgba(255, 255, 255, 0.18)',
                  pointerEvents: 'none',
                }}
              />
              <span
                style={{
                  fontFamily: b.label === '↓' ? FONTS.display : FONTS.mono,
                  fontSize: b.label === '↓' ? b.size * 0.44 : Math.round(b.size * 0.205),
                  fontWeight: 800,
                  letterSpacing: b.label === '↓' ? 0 : '0.08em',
                  color: b.textColor,
                  textShadow: `0 0 18px ${b.glow}`,
                }}
              >
                {b.label}
              </span>
            </div>
          );
        })}

        {/* Center Foreground Text */}
        <div style={{ zIndex: 5 }}>
          <TwoLineHeadline
            line1="Offline &"
            line2="LOSSLESS"
            badge="Zero Ads · Zero Telemetry"
            align="center"
            delaySec={0.05}
            line1Size={isPortrait ? 64 : 68}
            line2Size={isPortrait ? 106 : 118}
            maxWidth={isPortrait ? 920 : 1080}
            line1Gradient="linear-gradient(92deg, #B8F726 0%, #F5C453 52%, #45D9FF 100%)"
            badgeDotColor={COLORS.gold}
            badgeBorderColor="rgba(245, 196, 83, 0.46)"
          />
        </div>
      </AbsoluteFill>
    </LimeOrbBackdrop>
  );
};
