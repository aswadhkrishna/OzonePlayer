import React from 'react';
import { AbsoluteFill, interpolate, spring, useCurrentFrame, useVideoConfig } from 'remotion';
import { LimeOrbBackdrop } from '../components/LimeOrbBackdrop';
import { TwoLineHeadline } from '../components/TwoLineHeadline';
import { COLORS, FONTS, SPRING_SILKY } from '../theme';

interface BadgeSpec {
  label: string;
  /** Viewport percentage positions */
  x: string;
  y: string;
  size: number;
  blur: number;
  opacity: number;
  phase: number;
}

const BADGES_LANDSCAPE: BadgeSpec[] = [
  { label: '↓', x: '9%', y: '18%', size: 132, blur: 0, opacity: 0.96, phase: 0.2 },
  { label: 'FLAC', x: '81%', y: '16%', size: 148, blur: 0, opacity: 0.98, phase: 1.1 },
  { label: '15-EQ', x: '13%', y: '70%', size: 156, blur: 1, opacity: 0.88, phase: 2.0 },
  { label: '3D', x: '77%', y: '68%', size: 138, blur: 0, opacity: 0.94, phase: 2.8 },
  { label: 'L/R', x: '43%', y: '10%', size: 108, blur: 2, opacity: 0.68, phase: 0.7 },
  { label: 'TTML', x: '48%', y: '80%', size: 112, blur: 1.5, opacity: 0.72, phase: 1.6 },
];

const BADGES_PORTRAIT: BadgeSpec[] = [
  { label: '↓', x: '10%', y: '16%', size: 140, blur: 0, opacity: 0.96, phase: 0.2 },
  { label: 'FLAC', x: '72%', y: '18%', size: 152, blur: 0, opacity: 0.98, phase: 1.1 },
  { label: '15-EQ', x: '10%', y: '72%', size: 154, blur: 0.8, opacity: 0.9, phase: 2.0 },
  { label: '3D', x: '74%', y: '74%', size: 142, blur: 0, opacity: 0.94, phase: 2.8 },
  { label: 'L/R', x: '42%', y: '10%', size: 116, blur: 1.5, opacity: 0.72, phase: 0.7 },
  { label: 'TTML', x: '41%', y: '83%', size: 118, blur: 1.5, opacity: 0.74, phase: 1.6 },
];

export const WatermarkBadgesScene: React.FC<{ audioPulse: number }> = ({ audioPulse }) => {
  const frame = useCurrentFrame();
  const { fps, width, height, durationInFrames } = useVideoConfig();
  const isPortrait = height > width;
  const t = frame / fps;

  const driftA = interpolate(frame, [0, durationInFrames], [-60, 120], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });
  const driftB = interpolate(frame, [0, durationInFrames], [90, -110], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });

  const badges = isPortrait ? BADGES_PORTRAIT : BADGES_LANDSCAPE;

  return (
    <LimeOrbBackdrop preset="watermark" audioPulse={audioPulse}>
      <AbsoluteFill
        style={{
          justifyContent: 'center',
          alignItems: 'center',
          overflow: 'hidden',
        }}
      >
        {/* Faint huge hollow-stroke background watermark scrolling horizontally */}
        <div
          style={{
            position: 'absolute',
            top: isPortrait ? '24%' : '11%',
            left: '50%',
            transform: `translate3d(calc(-50% + ${driftA.toFixed(1)}px), 0, 0)`,
            fontFamily: FONTS.display,
            fontSize: isPortrait ? 230 : 270,
            fontWeight: 900,
            letterSpacing: '0.1em',
            color: 'transparent',
            WebkitTextStroke: '2px rgba(152, 244, 70, 0.16)',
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
            WebkitTextStroke: '2px rgba(245, 241, 235, 0.1)',
            whiteSpace: 'nowrap',
            pointerEvents: 'none',
            userSelect: 'none',
          }}
        >
          DOWNLOAD &nbsp; DOWNLOAD &nbsp; DOWNLOAD
        </div>

        {/* 6 Concentric Circular Ozone Lime Depth Badges */}
        {badges.map((b, idx) => {
          const pop = spring({
            frame: Math.max(0, frame - idx * 3),
            fps,
            config: SPRING_SILKY,
          });
          const floatY = Math.sin(t * 2.2 + b.phase) * 12;
          const floatX = Math.cos(t * 1.6 + b.phase) * 8;
          const pulse = 1 + audioPulse * 0.05;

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
                background:
                  'radial-gradient(circle at 35% 30%, rgba(152, 244, 70, 0.28) 0%, rgba(86, 166, 31, 0.12) 55%, rgba(7, 9, 4, 0.72) 100%)',
                border: `1.5px solid rgba(152, 244, 70, 0.56)`,
                boxShadow: `inset 0 0 0 12px rgba(152, 244, 70, 0.06), 0 18px 46px rgba(0, 0, 0, 0.55), 0 0 36px rgba(152, 244, 70, 0.2)`,
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
                opacity: pop * b.opacity,
                filter: b.blur > 0 ? `blur(${b.blur}px)` : 'none',
                transform: `translate3d(${floatX.toFixed(1)}px, ${((1 - pop) * 26 + floatY).toFixed(1)}px, 0) scale(${(0.76 + pop * 0.24) * pulse})`,
                zIndex: b.blur > 0 ? 1 : 2,
              }}
            >
              {/* Inner concentric ring */}
              <div
                style={{
                  position: 'absolute',
                  inset: 14,
                  borderRadius: '50%',
                  border: '1px solid rgba(203, 254, 150, 0.26)',
                  pointerEvents: 'none',
                }}
              />
              <span
                style={{
                  fontFamily: b.label === '↓' ? FONTS.display : FONTS.mono,
                  fontSize: b.label === '↓' ? b.size * 0.44 : Math.round(b.size * 0.2),
                  fontWeight: 800,
                  letterSpacing: b.label === '↓' ? 0 : '0.08em',
                  color: COLORS.limePeak,
                  textShadow: `0 0 18px rgba(152,244,70,0.45)`,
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
          />
        </div>
      </AbsoluteFill>
    </LimeOrbBackdrop>
  );
};
