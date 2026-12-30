import React from 'react';
import { AbsoluteFill, interpolate, spring, useCurrentFrame, useVideoConfig } from 'remotion';
import { BlindvfxBackdrop } from '../components/BlindvfxBackdrop';
import { TwoLineHeadline } from '../components/TwoLineHeadline';
import { FONTS } from '../theme';

interface LuminousOrbBadge {
  label: string;
  x: string;
  y: string;
  size: number;
  phase: number;
  /** Core color (bright luminous Ozone Lime / Gold / Cyan) */
  coreA: string;
  coreB: string;
  halo: string;
  textColor: string;
}

// 5 Bold Luminous Concentric Circles (Blindvfx green ↓ coin energy!) — all >= 72px safe edge margins!
const BADGES_LANDSCAPE: LuminousOrbBadge[] = [
  { label: '↓', x: '8%', y: '14%', size: 122, phase: 0.2, coreA: '#DCFF7A', coreB: '#76C912', halo: 'rgba(200, 255, 61, 0.42)', textColor: '#060B03' },
  { label: 'FLAC', x: '80%', y: '15%', size: 128, phase: 1.1, coreA: '#FFE494', coreB: '#D98F1C', halo: 'rgba(245, 196, 83, 0.38)', textColor: '#1B1102' },
  { label: 'L/R', x: '58%', y: '10%', size: 102, phase: 0.7, coreA: '#A6F4FF', coreB: '#1FA6C9', halo: 'rgba(69, 217, 255, 0.38)', textColor: '#041218' },
  { label: '15-EQ', x: '11%', y: '68%', size: 132, phase: 1.9, coreA: '#C8FF3D', coreB: '#48A812', halo: 'rgba(200, 255, 61, 0.36)', textColor: '#060B03' },
  { label: '↓', x: '81%', y: '66%', size: 124, phase: 2.7, coreA: '#DCFF7A', coreB: '#76C912', halo: 'rgba(200, 255, 61, 0.44)', textColor: '#060B03' },
];

const BADGES_PORTRAIT: LuminousOrbBadge[] = [
  { label: '↓', x: '8%', y: '14%', size: 126, phase: 0.2, coreA: '#DCFF7A', coreB: '#76C912', halo: 'rgba(200, 255, 61, 0.42)', textColor: '#060B03' },
  { label: 'FLAC', x: '74%', y: '15%', size: 130, phase: 1.1, coreA: '#FFE494', coreB: '#D98F1C', halo: 'rgba(245, 196, 83, 0.38)', textColor: '#1B1102' },
  { label: 'L/R', x: '52%', y: '8%', size: 106, phase: 0.7, coreA: '#A6F4FF', coreB: '#1FA6C9', halo: 'rgba(69, 217, 255, 0.38)', textColor: '#041218' },
  { label: '15-EQ', x: '9%', y: '74%', size: 134, phase: 1.9, coreA: '#C8FF3D', coreB: '#48A812', halo: 'rgba(200, 255, 61, 0.36)', textColor: '#060B03' },
  { label: '↓', x: '74%', y: '74%', size: 126, phase: 2.7, coreA: '#DCFF7A', coreB: '#76C912', halo: 'rgba(200, 255, 61, 0.44)', textColor: '#060B03' },
];

const SPRING_COIN = {
  damping: 9.5,
  stiffness: 210,
  mass: 0.72,
} as const;

export const WatermarkBadgesScene: React.FC<{ audioPulse: number; leadInSec?: number }> = ({
  audioPulse,
  leadInSec = 0,
}) => {
  const frame = useCurrentFrame();
  const { fps, width, height, durationInFrames } = useVideoConfig();
  const isPortrait = height > width;
  const t = frame / fps - leadInSec;

  const driftTop = interpolate(frame, [0, durationInFrames], [-120, 180], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });
  const driftBot = interpolate(frame, [0, durationInFrames], [160, -160], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });

  const badges = isPortrait ? BADGES_PORTRAIT : BADGES_LANDSCAPE;

  return (
    <BlindvfxBackdrop theme="limeWatermark" audioPulse={audioPulse}>
      <AbsoluteFill
        style={{
          justifyContent: 'center',
          alignItems: 'center',
          overflow: 'hidden',
        }}
      >
        {/* Giant 280px hollow-stroke scrolling watermarks */}
        <div
          style={{
            position: 'absolute',
            top: isPortrait ? '22%' : '10%',
            left: '50%',
            transform: `translate3d(calc(-50% + ${driftTop.toFixed(1)}px), 0, 0)`,
            fontFamily: FONTS.display,
            fontSize: isPortrait ? 230 : 280,
            fontWeight: 900,
            letterSpacing: '0.09em',
            color: 'transparent',
            WebkitTextStroke: '2px rgba(200, 255, 61, 0.20)',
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
            bottom: isPortrait ? '20%' : '8%',
            left: '50%',
            transform: `translate3d(calc(-50% + ${driftBot.toFixed(1)}px), 0, 0)`,
            fontFamily: FONTS.display,
            fontSize: isPortrait ? 220 : 280,
            fontWeight: 900,
            letterSpacing: '0.09em',
            color: 'transparent',
            WebkitTextStroke: '2px rgba(200, 255, 61, 0.20)',
            whiteSpace: 'nowrap',
            pointerEvents: 'none',
            userSelect: 'none',
          }}
        >
          DOWNLOAD &nbsp; DOWNLOAD &nbsp; DOWNLOAD
        </div>

        {/* 5 Bold Luminous Concentric Circles (bright glowing core + 2 outer halo rings!) */}
        {badges.map((b, idx) => {
          const delaySec = idx * 0.08;
          const localFrame = Math.max(0, Math.round(Math.max(0, t - delaySec) * fps));
          const pop = spring({
            frame: localFrame,
            fps,
            config: SPRING_COIN,
          });
          const popScale = 0.55 + pop * 0.45;
          const floatY = Math.sin(t * 2.3 + b.phase) * 11;
          const floatX = Math.cos(t * 1.65 + b.phase) * 8;
          const beat = 1 + audioPulse * 0.055;

          return (
            <div
              key={`${b.label}-${idx}`}
              style={{
                position: 'absolute',
                left: b.x,
                top: b.y,
                width: b.size,
                height: b.size,
                transform: `translate3d(${floatX.toFixed(1)}px, ${floatY.toFixed(1)}px, 0) scale(${(popScale * beat).toFixed(4)})`,
                opacity: Math.min(1, pop * 1.25),
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
                zIndex: 3,
              }}
            >
              {/* Outer translucent halo ring 2 */}
              <div
                style={{
                  position: 'absolute',
                  inset: -28,
                  borderRadius: '50%',
                  backgroundColor: b.halo,
                  opacity: 0.22,
                  pointerEvents: 'none',
                }}
              />
              {/* Outer translucent halo ring 1 */}
              <div
                style={{
                  position: 'absolute',
                  inset: -13,
                  borderRadius: '50%',
                  backgroundColor: b.halo,
                  opacity: 0.38,
                  border: '1px solid rgba(255,255,255,0.2)',
                  pointerEvents: 'none',
                }}
              />
              {/* Solid bright glowing core coin */}
              <div
                style={{
                  position: 'relative',
                  width: '100%',
                  height: '100%',
                  borderRadius: '50%',
                  background: `radial-gradient(circle at 34% 28%, ${b.coreA} 0%, ${b.coreB} 100%)`,
                  boxShadow: `inset 0 2px 0 rgba(255,255,255,0.58), 0 18px 46px rgba(0,0,0,0.54), 0 0 42px ${b.halo}`,
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'center',
                }}
              >
                <span
                  style={{
                    fontFamily: b.label === '↓' ? FONTS.display : FONTS.mono,
                    fontSize: b.label === '↓' ? Math.round(b.size * 0.5) : Math.round(b.size * 0.23),
                    fontWeight: 900,
                    letterSpacing: b.label === '↓' ? 0 : '0.06em',
                    color: b.textColor,
                  }}
                >
                  {b.label}
                </span>
              </div>
            </div>
          );
        })}

        {/* Centerpiece: HUGE clean "Offline & / LOSSLESS" (ZERO tiny pill!) */}
        <div style={{ zIndex: 5 }}>
          <TwoLineHeadline
            line1="Offline &"
            line2="LOSSLESS"
            align="center"
            timeSec={t}
            delaySec={0.04}
            line1Size={isPortrait ? 74 : 84}
            line2Size={isPortrait ? 104 : 124}
            maxWidth={isPortrait ? 940 : 1140}
          />
        </div>
      </AbsoluteFill>
    </BlindvfxBackdrop>
  );
};
