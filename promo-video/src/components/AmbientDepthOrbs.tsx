import React from 'react';
import { useCurrentFrame, useVideoConfig } from 'remotion';

export type BokehPalette =
  | 'discovery'
  | 'language'
  | 'aeroplane'
  | 'lyrics'
  | 'dualPlay'
  | 'together'
  | 'watermark';

interface BokehOrb {
  x: string;
  y: string;
  size: number;
  blur: number;
  opacity: number;
  color: string;
  driftX: number;
  driftY: number;
  phase: number;
}

const BOKEH_PALETTES: Record<BokehPalette, BokehOrb[]> = {
  // Scene 2: Amber-Coral + Soft Violet corner bokeh
  discovery: [
    { x: '-8%', y: '-12%', size: 420, blur: 42, opacity: 0.34, color: 'rgba(245, 166, 35, 0.56)', driftX: 26, driftY: 18, phase: 0.2 },
    { x: '78%', y: '-14%', size: 340, blur: 36, opacity: 0.26, color: 'rgba(240, 132, 74, 0.48)', driftX: -20, driftY: 22, phase: 1.5 },
    { x: '76%', y: '68%', size: 460, blur: 46, opacity: 0.32, color: 'rgba(138, 102, 224, 0.52)', driftX: -24, driftY: -18, phase: 2.4 },
    { x: '-6%', y: '74%', size: 300, blur: 34, opacity: 0.22, color: 'rgba(240, 132, 74, 0.42)', driftX: 18, driftY: -16, phase: 3.1 },
  ],
  // Scene 3: Emerald-Cyan + warm gold hint
  language: [
    { x: '74%', y: '-14%', size: 440, blur: 42, opacity: 0.34, color: 'rgba(42, 212, 190, 0.56)', driftX: -22, driftY: 20, phase: 0.4 },
    { x: '-9%', y: '64%', size: 400, blur: 44, opacity: 0.28, color: 'rgba(69, 217, 255, 0.44)', driftX: 24, driftY: -18, phase: 1.8 },
    { x: '80%', y: '72%', size: 310, blur: 36, opacity: 0.24, color: 'rgba(245, 196, 83, 0.42)', driftX: -16, driftY: -14, phase: 2.7 },
  ],
  // Scene 4A: Sunset Gold / Burnt Amber
  aeroplane: [
    { x: '74%', y: '-12%', size: 480, blur: 44, opacity: 0.38, color: 'rgba(245, 166, 35, 0.58)', driftX: -24, driftY: 20, phase: 0.3 },
    { x: '-8%', y: '64%', size: 420, blur: 44, opacity: 0.30, color: 'rgba(196, 94, 26, 0.54)', driftX: 22, driftY: -18, phase: 1.9 },
    { x: '18%', y: '-14%', size: 320, blur: 38, opacity: 0.20, color: 'rgba(255, 217, 125, 0.40)', driftX: 14, driftY: 16, phase: 2.8 },
  ],
  // Scene 4B: Deep Indigo + Warm Gold
  lyrics: [
    { x: '-9%', y: '-10%', size: 480, blur: 46, opacity: 0.38, color: 'rgba(94, 114, 235, 0.58)', driftX: 24, driftY: 18, phase: 0.5 },
    { x: '76%', y: '62%', size: 440, blur: 44, opacity: 0.34, color: 'rgba(245, 166, 35, 0.52)', driftX: -22, driftY: -18, phase: 2.0 },
    { x: '72%', y: '-14%', size: 300, blur: 36, opacity: 0.22, color: 'rgba(184, 247, 38, 0.32)', driftX: -16, driftY: 14, phase: 1.1 },
  ],
  // Scene 5A: Stereo Split — Lime (L) + Cyan (R)
  dualPlay: [
    { x: '-10%', y: '-8%', size: 460, blur: 44, opacity: 0.34, color: 'rgba(184, 247, 38, 0.52)', driftX: 22, driftY: 16, phase: 0.6 },
    { x: '-8%', y: '70%', size: 340, blur: 38, opacity: 0.24, color: 'rgba(184, 247, 38, 0.40)', driftX: 16, driftY: -14, phase: 1.7 },
    { x: '76%', y: '56%', size: 470, blur: 44, opacity: 0.36, color: 'rgba(69, 217, 255, 0.54)', driftX: -24, driftY: -18, phase: 2.3 },
    { x: '78%', y: '-14%', size: 320, blur: 36, opacity: 0.24, color: 'rgba(69, 217, 255, 0.42)', driftX: -16, driftY: 18, phase: 3.0 },
  ],
  // Scene 5B: Calm Teal-Indigo
  together: [
    { x: '-9%', y: '58%', size: 460, blur: 46, opacity: 0.34, color: 'rgba(42, 212, 190, 0.52)', driftX: 22, driftY: -16, phase: 0.8 },
    { x: '74%', y: '-12%', size: 440, blur: 44, opacity: 0.34, color: 'rgba(94, 114, 235, 0.52)', driftX: -20, driftY: 18, phase: 2.2 },
    { x: '78%', y: '72%', size: 320, blur: 36, opacity: 0.22, color: 'rgba(184, 247, 38, 0.34)', driftX: -16, driftY: -14, phase: 1.4 },
  ],
  // Scene 6: Subtle Lime + Gold + Cyan corner depth glow
  watermark: [
    { x: '-8%', y: '-10%', size: 380, blur: 42, opacity: 0.26, color: 'rgba(184, 247, 38, 0.44)', driftX: 18, driftY: 14, phase: 0.2 },
    { x: '78%', y: '-12%', size: 390, blur: 42, opacity: 0.26, color: 'rgba(245, 196, 83, 0.44)', driftX: -20, driftY: 16, phase: 1.3 },
    { x: '-6%', y: '72%', size: 380, blur: 42, opacity: 0.26, color: 'rgba(69, 217, 255, 0.42)', driftX: 18, driftY: -16, phase: 2.1 },
    { x: '76%', y: '70%', size: 360, blur: 40, opacity: 0.24, color: 'rgba(240, 132, 74, 0.38)', driftX: -18, driftY: -14, phase: 2.9 },
  ],
};

interface AmbientDepthOrbsProps {
  palette: BokehPalette;
  /** Optional secondary palette to crossfade smoothly into */
  secondaryPalette?: BokehPalette;
  /** Crossfade factor 0..1 */
  mix?: number;
  /** Beat-synced audio pulse 0..1 (scales orbs gently 1.0 -> 1.045) */
  audioPulse?: number;
}

const OrbSet: React.FC<{
  palette: BokehPalette;
  layerOpacity: number;
  t: number;
  pulseScale: number;
  scaleFactor: number;
}> = ({ palette, layerOpacity, t, pulseScale, scaleFactor }) => {
  if (layerOpacity <= 0.005) return null;
  const orbs = BOKEH_PALETTES[palette];
  return (
    <div
      style={{
        position: 'absolute',
        inset: 0,
        opacity: layerOpacity,
        pointerEvents: 'none',
        zIndex: 1,
        overflow: 'hidden',
      }}
    >
      {orbs.map((orb, idx) => {
        const s = orb.size * scaleFactor;
        const dx = Math.sin(t * 0.72 + orb.phase) * orb.driftX;
        const dy = Math.cos(t * 0.61 + orb.phase) * orb.driftY;
        const breath = 1 + Math.sin(t * 1.15 + orb.phase) * 0.025;
        return (
          <div
            key={idx}
            style={{
              position: 'absolute',
              left: orb.x,
              top: orb.y,
              width: s,
              height: s,
              borderRadius: '50%',
              background: `radial-gradient(circle, ${orb.color} 0%, transparent 72%)`,
              filter: `blur(${orb.blur}px)`,
              opacity: orb.opacity,
              transform: `translate3d(${dx.toFixed(1)}px, ${dy.toFixed(1)}px, 0) scale(${(breath * pulseScale).toFixed(4)})`,
              pointerEvents: 'none',
            }}
          />
        );
      })}
    </div>
  );
};

export const AmbientDepthOrbs: React.FC<AmbientDepthOrbsProps> = ({
  palette,
  secondaryPalette,
  mix = 0,
  audioPulse = 0,
}) => {
  const frame = useCurrentFrame();
  const { fps, width, height } = useVideoConfig();
  const t = frame / fps;
  const scaleFactor = height > width ? 0.82 : 1;
  const pulseScale = 1 + Math.min(1, Math.max(0, audioPulse)) * 0.045;
  const clampedMix = Math.max(0, Math.min(1, mix));

  return (
    <>
      <OrbSet
        palette={palette}
        layerOpacity={secondaryPalette ? 1 - clampedMix : 1}
        t={t}
        pulseScale={pulseScale}
        scaleFactor={scaleFactor}
      />
      {secondaryPalette ? (
        <OrbSet
          palette={secondaryPalette}
          layerOpacity={clampedMix}
          t={t}
          pulseScale={pulseScale}
          scaleFactor={scaleFactor}
        />
      ) : null}
    </>
  );
};
