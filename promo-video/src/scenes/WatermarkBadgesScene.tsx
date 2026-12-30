import React from 'react';
import { AbsoluteFill, interpolate, spring, useCurrentFrame, useVideoConfig } from 'remotion';
import { BlindvfxBackdrop } from '../components/BlindvfxBackdrop';
import { AnimatedDownloadBadge, OdometerCounter } from '../components/KineticStats';
import { TwoLineHeadline } from '../components/TwoLineHeadline';
import { EASE_OUT_EXPO, FONTS, TIMELINE } from '../theme';

interface LuminousOrbBadge {
  label: string;
  x: string;
  y: string;
  size: number;
  phase: number;
  coreA: string;
  coreB: string;
  halo: string;
  textColor: string;
}

// Surrounding accent coins (all >= 72px safe margins!)
const STATIC_COINS_LANDSCAPE: LuminousOrbBadge[] = [
  { label: 'FLAC', x: '80%', y: '14%', size: 124, phase: 1.1, coreA: '#FFE494', coreB: '#D98F1C', halo: 'rgba(245, 196, 83, 0.38)', textColor: '#1B1102' },
  { label: 'L/R', x: '56%', y: '9%', size: 98, phase: 0.7, coreA: '#A6F4FF', coreB: '#1FA6C9', halo: 'rgba(69, 217, 255, 0.38)', textColor: '#041218' },
  { label: '15-EQ', x: '11%', y: '68%', size: 128, phase: 1.9, coreA: '#C8FF3D', coreB: '#48A812', halo: 'rgba(200, 255, 61, 0.36)', textColor: '#060B03' },
];

const STATIC_COINS_PORTRAIT: LuminousOrbBadge[] = [
  { label: 'FLAC', x: '74%', y: '14%', size: 126, phase: 1.1, coreA: '#FFE494', coreB: '#D98F1C', halo: 'rgba(245, 196, 83, 0.38)', textColor: '#1B1102' },
  { label: 'L/R', x: '50%', y: '8%', size: 102, phase: 0.7, coreA: '#A6F4FF', coreB: '#1FA6C9', halo: 'rgba(69, 217, 255, 0.38)', textColor: '#041218' },
  { label: '15-EQ', x: '9%', y: '75%', size: 128, phase: 1.9, coreA: '#C8FF3D', coreB: '#48A812', halo: 'rgba(200, 255, 61, 0.36)', textColor: '#060B03' },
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

  const sceneStart = TIMELINE.conceptAd.scenes.watermarkBadges.start; // 21.8s
  const ev = TIMELINE.conceptAd.scenes.watermarkBadges.events;
  const dlStartLocal = ev.downloadStart - sceneStart; // 0.35s
  const dlEndLocal = ev.downloadComplete - sceneStart; // 1.15s (0.8s = 24f @ 30fps)
  const dlSecondStartLocal = ev.downloadSecondStart - sceneStart; // 0.55s (+6f @ 30fps!)

  const driftTop = interpolate(frame, [0, durationInFrames], [-140, 190], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });
  const driftBot = interpolate(frame, [0, durationInFrames], [170, -170], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });

  const staticCoins = isPortrait ? STATIC_COINS_PORTRAIT : STATIC_COINS_LANDSCAPE;

  // Hero metric pill entrance right underneath Download & / PLAY OFFLINE
  const pillEnter = spring({
    frame: Math.max(0, Math.round(Math.max(0, t - 0.18) * fps)),
    fps,
    config: { damping: 14, stiffness: 190, mass: 0.8 },
  });

  // Top-left & bottom-right animated download rings pop with spring overshoot
  const dl1Pop = spring({
    frame: Math.max(0, Math.round(Math.max(0, t) * fps)),
    fps,
    config: SPRING_COIN,
  });
  const dl2Pop = spring({
    frame: Math.max(0, Math.round(Math.max(0, t - 0.16) * fps)),
    fps,
    config: SPRING_COIN,
  });

  const isMetricLanded = t >= dlEndLocal;
  const metricBorderGlow = interpolate(t, [dlEndLocal - 0.05, dlEndLocal + 0.18, dlEndLocal + 0.8], [0, 1, 0.35], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_OUT_EXPO,
  });

  return (
    <BlindvfxBackdrop theme="limeWatermark" audioPulse={audioPulse}>
      <AbsoluteFill
        style={{
          justifyContent: 'center',
          alignItems: 'center',
          overflow: 'hidden',
        }}
      >
        {/* Giant 280px opposite-scrolling hollow watermarks */}
        <div
          style={{
            position: 'absolute',
            top: isPortrait ? '21%' : '9%',
            left: '50%',
            transform: `translate3d(calc(-50% + ${driftTop.toFixed(1)}px), 0, 0)`,
            fontFamily: FONTS.display,
            fontSize: isPortrait ? 210 : 270,
            fontWeight: 900,
            letterSpacing: '0.09em',
            color: 'transparent',
            WebkitTextStroke: '2px rgba(200, 255, 61, 0.20)',
            whiteSpace: 'nowrap',
            pointerEvents: 'none',
            userSelect: 'none',
          }}
        >
          DOWNLOAD &nbsp; OFFLINE &nbsp; DOWNLOAD &nbsp; OFFLINE
        </div>

        <div
          style={{
            position: 'absolute',
            bottom: isPortrait ? '19%' : '7%',
            left: '50%',
            transform: `translate3d(calc(-50% + ${driftBot.toFixed(1)}px), 0, 0)`,
            fontFamily: FONTS.display,
            fontSize: isPortrait ? 200 : 265,
            fontWeight: 900,
            letterSpacing: '0.09em',
            color: 'transparent',
            WebkitTextStroke: '2px rgba(200, 255, 61, 0.20)',
            whiteSpace: 'nowrap',
            pointerEvents: 'none',
            userSelect: 'none',
          }}
        >
          OVER 1M+ &nbsp; LOSSLESS &nbsp; OVER 1M+ &nbsp; LOSSLESS
        </div>

        {/* Staggered Animated Download Badge 1 (Top-Left, >= 72px margin) */}
        <div
          style={{
            position: 'absolute',
            left: isPortrait ? '8%' : '8%',
            top: isPortrait ? '14%' : '14%',
            transform: `translate3d(${(Math.cos(t * 1.6 + 0.2) * 7).toFixed(1)}px, ${(Math.sin(t * 2.2 + 0.2) * 10).toFixed(1)}px, 0) scale(${((0.55 + dl1Pop * 0.45) * (1 + audioPulse * 0.045)).toFixed(4)})`,
            opacity: Math.min(1, dl1Pop * 1.25),
            zIndex: 3,
          }}
        >
          <AnimatedDownloadBadge
            size={isPortrait ? 122 : 122}
            timeSec={t}
            startSec={dlStartLocal}
            fillDurationSec={0.8}
            showHalos
          />
        </div>

        {/* Staggered Animated Download Badge 2 (Bottom-Right, +6 frames apart!) */}
        <div
          style={{
            position: 'absolute',
            left: isPortrait ? '74%' : '81%',
            top: isPortrait ? '74%' : '66%',
            transform: `translate3d(${(Math.cos(t * 1.7 + 2.7) * 7).toFixed(1)}px, ${(Math.sin(t * 2.3 + 2.7) * 10).toFixed(1)}px, 0) scale(${((0.55 + dl2Pop * 0.45) * (1 + audioPulse * 0.045)).toFixed(4)})`,
            opacity: Math.min(1, dl2Pop * 1.25),
            zIndex: 3,
          }}
        >
          <AnimatedDownloadBadge
            size={isPortrait ? 124 : 124}
            timeSec={t}
            startSec={dlSecondStartLocal}
            fillDurationSec={0.8}
            showHalos
          />
        </div>

        {/* Luminous FLAC, L/R, and 15-EQ accent circles */}
        {staticCoins.map((b, idx) => {
          const delaySec = (idx + 1) * 0.09;
          const localFrame = Math.max(0, Math.round(Math.max(0, t - delaySec) * fps));
          const pop = spring({ frame: localFrame, fps, config: SPRING_COIN });
          const popScale = 0.55 + pop * 0.45;
          const floatY = Math.sin(t * 2.3 + b.phase) * 11;
          const floatX = Math.cos(t * 1.65 + b.phase) * 8;
          const beat = 1 + audioPulse * 0.05;

          return (
            <div
              key={b.label}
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
              <div
                style={{
                  position: 'absolute',
                  inset: -26,
                  borderRadius: '50%',
                  backgroundColor: b.halo,
                  opacity: 0.22,
                  pointerEvents: 'none',
                }}
              />
              <div
                style={{
                  position: 'absolute',
                  inset: -12,
                  borderRadius: '50%',
                  backgroundColor: b.halo,
                  opacity: 0.36,
                  border: '1px solid rgba(255,255,255,0.2)',
                  pointerEvents: 'none',
                }}
              />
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
                    fontFamily: FONTS.mono,
                    fontSize: Math.round(b.size * 0.23),
                    fontWeight: 900,
                    letterSpacing: '0.06em',
                    color: b.textColor,
                  }}
                >
                  {b.label}
                </span>
              </div>
            </div>
          );
        })}

        {/* Center Hero Lockup: Download & / PLAY OFFLINE + Frosted-Glass OVER 1M+ SONGS Metric Pill */}
        <div
          style={{
            display: 'flex',
            flexDirection: 'column',
            alignItems: 'center',
            gap: 24,
            zIndex: 5,
            padding: '0 40px',
          }}
        >
          <TwoLineHeadline
            line1="Download &"
            line2="PLAY OFFLINE"
            align="center"
            timeSec={t}
            delaySec={0.04}
            line1Size={isPortrait ? 68 : 80}
            line2Size={isPortrait ? 84 : 112}
            maxWidth={isPortrait ? 960 : 1240}
          />

          {/* Hero Frosted-Glass Metric Pill: inline AnimatedDownloadBadge + rolling OVER 1M+ SONGS */}
          <div
            style={{
              display: 'inline-flex',
              alignItems: 'center',
              gap: isPortrait ? 16 : 20,
              padding: isPortrait ? '12px 26px 12px 14px' : '13px 32px 13px 16px',
              borderRadius: 999,
              backgroundColor: 'rgba(12, 22, 9, 0.86)',
              border: `2px solid rgba(200, 255, 61, ${(0.45 + metricBorderGlow * 0.5).toFixed(2)})`,
              boxShadow: `inset 0 1.5px 0 rgba(255,255,255,0.22), 0 22px 54px rgba(0,0,0,0.58), 0 0 ${Math.round(28 + metricBorderGlow * 34)}px rgba(200,255,61,${(0.2 + metricBorderGlow * 0.34).toFixed(2)})`,
              opacity: Math.min(1, pillEnter * 1.2),
              transform: `translateY(${((1 - pillEnter) * 26).toFixed(1)}px) scale(${(0.92 + pillEnter * 0.08).toFixed(4)})`,
              whiteSpace: 'nowrap',
            }}
          >
            <AnimatedDownloadBadge
              size={isPortrait ? 44 : 48}
              timeSec={t}
              startSec={dlStartLocal}
              fillDurationSec={0.8}
            />

            <div style={{ display: 'flex', alignItems: 'baseline', gap: isPortrait ? 10 : 12 }}>
              <OdometerCounter
                timeSec={t}
                startSec={dlStartLocal}
                endSec={dlEndLocal}
                from={0}
                to={1}
                prefix="OVER "
                suffix="M+"
                decimals={isMetricLanded ? 0 : 1}
                useGrouping={false}
                fontSize={isPortrait ? 28 : 34}
                color="#C8FF3D"
                fontWeight={900}
                letterSpacing="-0.02em"
                style={{ transformOrigin: 'center center' }}
              />
              <span
                style={{
                  fontFamily: FONTS.display,
                  fontSize: isPortrait ? 26 : 30,
                  fontWeight: 800,
                  letterSpacing: '0.04em',
                  color: '#FFFFFF',
                }}
              >
                SONGS
              </span>
              <span
                style={{
                  fontFamily: FONTS.mono,
                  fontSize: isPortrait ? 16 : 19,
                  fontWeight: 600,
                  color: 'rgba(255, 255, 255, 0.72)',
                  letterSpacing: '0.03em',
                }}
              >
                &middot; FLAC &amp; 320kbps
              </span>
            </div>
          </div>
        </div>
      </AbsoluteFill>
    </BlindvfxBackdrop>
  );
};
