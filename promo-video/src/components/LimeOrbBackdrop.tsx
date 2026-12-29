import React from 'react';
import { AbsoluteFill, useCurrentFrame, useVideoConfig } from 'remotion';
import { COLORS } from '../theme';

interface OrbSpec {
  /** Percentage positions */
  x: string;
  y: string;
  /** Size in px */
  size: number;
  /** Opacity 0..1 */
  opacity?: number;
  /** Flat saturated vs radial soft glow */
  variant?: 'solid' | 'soft' | 'ring';
  /** Parallax drift amplitude in px */
  driftX?: number;
  driftY?: number;
  /** Phase offset radians */
  phase?: number;
}

interface LimeOrbBackdropProps {
  /** Preset orb arrangement matched to each storyboard scene */
  preset?: 'discovery' | 'language' | 'pingpong' | 'engine' | 'watermark' | 'bloom';
  audioPulse?: number;
  showGrid?: boolean;
  children?: React.ReactNode;
}

const PRESETS: Record<NonNullable<LimeOrbBackdropProps['preset']>, OrbSpec[]> = {
  discovery: [
    { x: '-14%', y: '-18%', size: 580, opacity: 0.92, variant: 'solid', driftX: 18, driftY: 14, phase: 0.2 },
    { x: '84%', y: '68%', size: 640, opacity: 0.85, variant: 'solid', driftX: -22, driftY: -16, phase: 1.4 },
    { x: '56%', y: '-24%', size: 520, opacity: 0.34, variant: 'soft', driftX: 14, driftY: 18, phase: 2.3 },
    { x: '-8%', y: '78%', size: 320, opacity: 0.24, variant: 'ring', driftX: 12, driftY: -10, phase: 0.8 },
  ],
  language: [
    { x: '-16%', y: '66%', size: 620, opacity: 0.9, variant: 'solid', driftX: 20, driftY: -18, phase: 0.6 },
    { x: '86%', y: '-22%', size: 540, opacity: 0.82, variant: 'solid', driftX: -16, driftY: 18, phase: 1.9 },
    { x: '68%', y: '72%', size: 460, opacity: 0.3, variant: 'soft', driftX: -14, driftY: -12, phase: 3.1 },
    { x: '18%', y: '-18%', size: 280, opacity: 0.22, variant: 'ring', driftX: 10, driftY: 14, phase: 1.1 },
  ],
  pingpong: [
    { x: '82%', y: '-16%', size: 620, opacity: 0.88, variant: 'solid', driftX: -24, driftY: 16, phase: 0.5 },
    { x: '-14%', y: '68%', size: 580, opacity: 0.84, variant: 'solid', driftX: 22, driftY: -18, phase: 2.0 },
    { x: '48%', y: '48%', size: 780, opacity: 0.26, variant: 'soft', driftX: 12, driftY: -10, phase: 0.1 },
  ],
  engine: [
    { x: '-15%', y: '-20%', size: 520, opacity: 0.85, variant: 'solid', driftX: 22, driftY: 18, phase: 1.0 },
    { x: '85%', y: '66%', size: 580, opacity: 0.88, variant: 'solid', driftX: -20, driftY: -16, phase: 2.4 },
    { x: '50%', y: '42%', size: 720, opacity: 0.24, variant: 'soft', driftX: 0, driftY: 12, phase: 0.4 },
  ],
  watermark: [
    { x: '4%', y: '8%', size: 420, opacity: 0.16, variant: 'soft', driftX: 14, driftY: 12, phase: 0.3 },
    { x: '78%', y: '72%', size: 480, opacity: 0.18, variant: 'soft', driftX: -16, driftY: -12, phase: 1.8 },
  ],
  bloom: [
    { x: '50%', y: '48%', size: 780, opacity: 0.3, variant: 'soft', driftX: 0, driftY: 0, phase: 0 },
  ],
};

export const LimeOrbBackdrop: React.FC<LimeOrbBackdropProps> = ({
  preset = 'discovery',
  audioPulse = 0,
  showGrid = false,
  children,
}) => {
  const frame = useCurrentFrame();
  const { fps, width, height } = useVideoConfig();
  const isPortrait = height > width;
  const t = frame / fps;
  const scaleFactor = isPortrait ? 0.84 : 1;
  const orbs = PRESETS[preset];

  return (
    <AbsoluteFill
      style={{
        backgroundColor: COLORS.obsidian,
        backgroundImage: `radial-gradient(ellipse at 50% 42%, rgba(28, 48, 12, ${(0.74 + audioPulse * 0.12).toFixed(3)}) 0%, ${COLORS.forestWash} 44%, ${COLORS.obsidian} 78%)`,
        overflow: 'hidden',
      }}
    >
      {/* Optional subtle graph-paper grid with radial vignette mask */}
      {showGrid ? (
        <div
          style={{
            position: 'absolute',
            inset: 0,
            backgroundImage: `linear-gradient(to right, ${COLORS.limeGrid} 1px, transparent 1px), linear-gradient(to bottom, ${COLORS.limeGrid} 1px, transparent 1px)`,
            backgroundSize: isPortrait ? '56px 56px' : '64px 64px',
            backgroundPosition: `${(t * 14) % 64}px ${(t * 6) % 64}px`,
            maskImage: 'radial-gradient(ellipse 76% 68% at 50% 50%, #000 18%, transparent 78%)',
            WebkitMaskImage:
              'radial-gradient(ellipse 76% 68% at 50% 50%, #000 18%, transparent 78%)',
            pointerEvents: 'none',
          }}
        />
      ) : null}

      {/* Floating Edge-Cropped Ozone Lime Orbs */}
      {orbs.map((orb, idx) => {
        const s = orb.size * scaleFactor;
        const dx = Math.sin(t * 0.85 + (orb.phase ?? 0)) * (orb.driftX ?? 12);
        const dy = Math.cos(t * 0.72 + (orb.phase ?? 0)) * (orb.driftY ?? 10);
        const breathe = 1 + Math.sin(t * 1.4 + (orb.phase ?? 0)) * 0.025 + audioPulse * 0.035;

        const isCenterBloom = preset === 'bloom';
        const stylePos: React.CSSProperties = isCenterBloom
          ? { left: '50%', top: '50%', marginLeft: -s / 2, marginTop: -s / 2 }
          : { left: orb.x, top: orb.y };

        let bg = `radial-gradient(circle at 38% 35%, ${COLORS.lime} 0%, ${COLORS.limeOrb} 58%, ${COLORS.limeDeep} 100%)`;
        let border = 'none';
        let boxShadow = `0 0 110px rgba(152, 244, 70, 0.24)`;

        if (orb.variant === 'soft') {
          bg = `radial-gradient(circle, rgba(152, 244, 70, 0.42) 0%, rgba(86, 166, 31, 0.14) 48%, transparent 74%)`;
          boxShadow = 'none';
        } else if (orb.variant === 'ring') {
          bg = 'transparent';
          border = `2px solid rgba(152, 244, 70, 0.36)`;
          boxShadow = `inset 0 0 60px rgba(152, 244, 70, 0.08)`;
        }

        return (
          <div
            key={idx}
            style={{
              position: 'absolute',
              ...stylePos,
              width: s,
              height: s,
              borderRadius: '50%',
              background: bg,
              border,
              boxShadow,
              opacity: orb.opacity ?? 0.85,
              transform: `translate3d(${dx.toFixed(1)}px, ${dy.toFixed(1)}px, 0) scale(${breathe.toFixed(4)})`,
              pointerEvents: 'none',
            }}
          />
        );
      })}

      {/* Soft dark vignette edge polish so foreground text & phones always pop */}
      <div
        style={{
          position: 'absolute',
          inset: 0,
          background:
            'radial-gradient(circle at 50% 50%, transparent 48%, rgba(5, 7, 3, 0.56) 100%)',
          pointerEvents: 'none',
        }}
      />

      {children}
    </AbsoluteFill>
  );
};
