import React from 'react';
import { AbsoluteFill, useCurrentFrame, useVideoConfig } from 'remotion';
import { COLORS } from '../theme';

export type BackdropPreset =
  | 'search'
  | 'discovery'
  | 'language'
  | 'aeroplane'
  | 'lyrics'
  | 'pingpong'
  | 'dualPlay'
  | 'together'
  | 'engine'
  | 'watermark'
  | 'bloom';

interface OrbSpec {
  x: string;
  y: string;
  size: number;
  opacity?: number;
  variant?: 'solid' | 'soft' | 'ring';
  /** Primary & edge tint colors for the orb */
  colorA: string;
  colorB: string;
  glow: string;
  driftX?: number;
  driftY?: number;
  phase?: number;
}

interface PresetConfig {
  /** Base radial ambient wash layer (16%-28% alpha over Warm Obsidian #070709) */
  washCss: string;
  orbs: OrbSpec[];
}

const PRESETS: Record<BackdropPreset, PresetConfig> = {
  // Scene 1: True sampled Ozone Lime glow over crisp obsidian
  search: {
    washCss:
      'radial-gradient(ellipse 68% 58% at 50% 48%, rgba(184, 247, 38, 0.16) 0%, rgba(74, 130, 14, 0.10) 42%, rgba(7, 7, 9, 0) 76%)',
    orbs: [
      {
        x: '2%',
        y: '6%',
        size: 460,
        opacity: 0.22,
        variant: 'soft',
        colorA: 'rgba(184, 247, 38, 0.42)',
        colorB: 'rgba(95, 166, 18, 0.12)',
        glow: 'rgba(184, 247, 38, 0.22)',
        driftX: 16,
        driftY: 12,
        phase: 0.3,
      },
      {
        x: '76%',
        y: '66%',
        size: 520,
        opacity: 0.20,
        variant: 'soft',
        colorA: 'rgba(184, 247, 38, 0.38)',
        colorB: 'rgba(70, 128, 12, 0.12)',
        glow: 'rgba(184, 247, 38, 0.18)',
        driftX: -18,
        driftY: -14,
        phase: 1.7,
      },
    ],
  },
  // Scene 2: Warm Amber-Coral + Soft Violet gallery wash
  discovery: {
    washCss:
      'radial-gradient(ellipse 56% 58% at 22% 28%, rgba(240, 132, 74, 0.22) 0%, transparent 66%), radial-gradient(ellipse 58% 60% at 80% 70%, rgba(138, 102, 224, 0.20) 0%, transparent 68%)',
    orbs: [
      {
        x: '-14%',
        y: '-18%',
        size: 580,
        opacity: 0.34,
        variant: 'soft',
        colorA: 'rgba(245, 166, 35, 0.54)',
        colorB: 'rgba(240, 108, 72, 0.22)',
        glow: 'rgba(240, 132, 74, 0.22)',
        driftX: 20,
        driftY: 16,
        phase: 0.2,
      },
      {
        x: '74%',
        y: '54%',
        size: 640,
        opacity: 0.32,
        variant: 'soft',
        colorA: 'rgba(138, 102, 224, 0.52)',
        colorB: 'rgba(84, 58, 168, 0.20)',
        glow: 'rgba(138, 102, 224, 0.24)',
        driftX: -22,
        driftY: -16,
        phase: 1.4,
      },
      {
        x: '56%',
        y: '-24%',
        size: 500,
        opacity: 0.22,
        variant: 'soft',
        colorA: 'rgba(240, 132, 74, 0.38)',
        colorB: 'rgba(138, 102, 224, 0.14)',
        glow: 'none',
        driftX: 14,
        driftY: 18,
        phase: 2.3,
      },
      {
        x: '-6%',
        y: '74%',
        size: 300,
        opacity: 0.28,
        variant: 'ring',
        colorA: 'rgba(240, 132, 74, 0.42)',
        colorB: 'rgba(138, 102, 224, 0.20)',
        glow: 'rgba(240, 132, 74, 0.08)',
        driftX: 12,
        driftY: -10,
        phase: 0.8,
      },
    ],
  },
  // Scene 3: Cool Emerald-Teal wash with subtle warm gold corner hint
  language: {
    washCss:
      'radial-gradient(ellipse 60% 62% at 72% 46%, rgba(42, 212, 190, 0.22) 0%, transparent 66%), radial-gradient(ellipse 52% 52% at 18% 82%, rgba(245, 196, 83, 0.14) 0%, transparent 66%)',
    orbs: [
      {
        x: '-12%',
        y: '62%',
        size: 560,
        opacity: 0.30,
        variant: 'soft',
        colorA: 'rgba(245, 196, 83, 0.42)',
        colorB: 'rgba(18, 125, 114, 0.20)',
        glow: 'rgba(245, 196, 83, 0.18)',
        driftX: 20,
        driftY: -16,
        phase: 0.6,
      },
      {
        x: '76%',
        y: '-18%',
        size: 580,
        opacity: 0.36,
        variant: 'soft',
        colorA: 'rgba(42, 212, 190, 0.56)',
        colorB: 'rgba(16, 118, 108, 0.22)',
        glow: 'rgba(42, 212, 190, 0.24)',
        driftX: -16,
        driftY: 18,
        phase: 1.9,
      },
      {
        x: '16%',
        y: '-16%',
        size: 270,
        opacity: 0.26,
        variant: 'ring',
        colorA: 'rgba(42, 212, 190, 0.42)',
        colorB: 'rgba(184, 247, 38, 0.16)',
        glow: 'rgba(42, 212, 190, 0.08)',
        driftX: 10,
        driftY: 14,
        phase: 1.1,
      },
    ],
  },
  // Scene 4A (Aeroplane): Rich Warm Sunset Amber / Gold studio wash
  aeroplane: {
    washCss:
      'radial-gradient(ellipse 62% 66% at 72% 48%, rgba(245, 166, 35, 0.26) 0%, rgba(196, 94, 26, 0.14) 44%, transparent 74%), radial-gradient(ellipse 48% 52% at 16% 74%, rgba(196, 94, 26, 0.18) 0%, transparent 66%)',
    orbs: [
      {
        x: '70%',
        y: '-14%',
        size: 620,
        opacity: 0.36,
        variant: 'soft',
        colorA: 'rgba(245, 166, 35, 0.56)',
        colorB: 'rgba(196, 94, 26, 0.20)',
        glow: 'rgba(245, 166, 35, 0.24)',
        driftX: -22,
        driftY: 16,
        phase: 0.5,
      },
      {
        x: '-10%',
        y: '58%',
        size: 540,
        opacity: 0.28,
        variant: 'soft',
        colorA: 'rgba(196, 94, 26, 0.48)',
        colorB: 'rgba(120, 48, 12, 0.16)',
        glow: 'rgba(196, 94, 26, 0.18)',
        driftX: 18,
        driftY: -14,
        phase: 2.0,
      },
    ],
  },
  // Scene 4B (Lyrics): Deep Indigo-Amber dual glow
  lyrics: {
    washCss:
      'radial-gradient(ellipse 58% 64% at 24% 38%, rgba(94, 114, 235, 0.25) 0%, transparent 68%), radial-gradient(ellipse 54% 58% at 78% 72%, rgba(245, 166, 35, 0.20) 0%, transparent 66%)',
    orbs: [
      {
        x: '-12%',
        y: '-10%',
        size: 620,
        opacity: 0.34,
        variant: 'soft',
        colorA: 'rgba(94, 114, 235, 0.54)',
        colorB: 'rgba(48, 56, 148, 0.18)',
        glow: 'rgba(94, 114, 235, 0.22)',
        driftX: 20,
        driftY: 14,
        phase: 0.4,
      },
      {
        x: '68%',
        y: '54%',
        size: 560,
        opacity: 0.30,
        variant: 'soft',
        colorA: 'rgba(245, 166, 35, 0.48)',
        colorB: 'rgba(184, 247, 38, 0.14)',
        glow: 'rgba(245, 166, 35, 0.18)',
        driftX: -18,
        driftY: -16,
        phase: 2.1,
      },
    ],
  },
  pingpong: {
    washCss:
      'radial-gradient(ellipse 58% 62% at 68% 42%, rgba(245, 166, 35, 0.22) 0%, transparent 66%), radial-gradient(ellipse 50% 56% at 18% 70%, rgba(94, 114, 235, 0.18) 0%, transparent 66%)',
    orbs: [
      {
        x: '72%',
        y: '-14%',
        size: 600,
        opacity: 0.32,
        variant: 'soft',
        colorA: 'rgba(245, 166, 35, 0.50)',
        colorB: 'rgba(196, 94, 26, 0.18)',
        glow: 'none',
        driftX: -24,
        driftY: 16,
        phase: 0.5,
      },
      {
        x: '-12%',
        y: '62%',
        size: 560,
        opacity: 0.28,
        variant: 'soft',
        colorA: 'rgba(94, 114, 235, 0.48)',
        colorB: 'rgba(54, 62, 160, 0.14)',
        glow: 'none',
        driftX: 22,
        driftY: -18,
        phase: 2.0,
      },
    ],
  },
  // Scene 5A (Dual Play): Authentic Stereo Split — Lime (L) + Ice Cyan (R)
  dualPlay: {
    washCss:
      'radial-gradient(ellipse 52% 68% at 16% 52%, rgba(184, 247, 38, 0.22) 0%, transparent 66%), radial-gradient(ellipse 52% 68% at 84% 52%, rgba(69, 217, 255, 0.24) 0%, transparent 66%)',
    orbs: [
      {
        x: '-14%',
        y: '-12%',
        size: 560,
        opacity: 0.34,
        variant: 'soft',
        colorA: 'rgba(184, 247, 38, 0.52)',
        colorB: 'rgba(95, 166, 18, 0.14)',
        glow: 'rgba(184, 247, 38, 0.20)',
        driftX: 18,
        driftY: 16,
        phase: 0.8,
      },
      {
        x: '76%',
        y: '54%',
        size: 620,
        opacity: 0.36,
        variant: 'soft',
        colorA: 'rgba(69, 217, 255, 0.54)',
        colorB: 'rgba(24, 118, 178, 0.18)',
        glow: 'rgba(69, 217, 255, 0.22)',
        driftX: -20,
        driftY: -14,
        phase: 2.4,
      },
    ],
  },
  // Scene 5B (Together): Calm Teal-Indigo atmospheric wash
  together: {
    washCss:
      'radial-gradient(ellipse 58% 64% at 32% 62%, rgba(42, 212, 190, 0.22) 0%, transparent 66%), radial-gradient(ellipse 54% 62% at 78% 34%, rgba(94, 114, 235, 0.22) 0%, transparent 68%)',
    orbs: [
      {
        x: '-10%',
        y: '54%',
        size: 580,
        opacity: 0.32,
        variant: 'soft',
        colorA: 'rgba(42, 212, 190, 0.50)',
        colorB: 'rgba(18, 125, 114, 0.16)',
        glow: 'rgba(42, 212, 190, 0.18)',
        driftX: 18,
        driftY: -12,
        phase: 1.0,
      },
      {
        x: '72%',
        y: '-12%',
        size: 560,
        opacity: 0.32,
        variant: 'soft',
        colorA: 'rgba(94, 114, 235, 0.50)',
        colorB: 'rgba(42, 54, 148, 0.16)',
        glow: 'rgba(94, 114, 235, 0.18)',
        driftX: -16,
        driftY: 16,
        phase: 2.5,
      },
    ],
  },
  engine: {
    washCss:
      'radial-gradient(ellipse 52% 68% at 18% 52%, rgba(184, 247, 38, 0.20) 0%, transparent 66%), radial-gradient(ellipse 52% 68% at 84% 52%, rgba(69, 217, 255, 0.20) 0%, transparent 66%)',
    orbs: [
      {
        x: '-15%',
        y: '-20%',
        size: 520,
        opacity: 0.28,
        variant: 'soft',
        colorA: 'rgba(184, 247, 38, 0.44)',
        colorB: 'rgba(95, 166, 18, 0.12)',
        glow: 'none',
        driftX: 22,
        driftY: 18,
        phase: 1.0,
      },
      {
        x: '80%',
        y: '60%',
        size: 560,
        opacity: 0.30,
        variant: 'soft',
        colorA: 'rgba(69, 217, 255, 0.46)',
        colorB: 'rgba(24, 118, 178, 0.14)',
        glow: 'none',
        driftX: -20,
        driftY: -16,
        phase: 2.4,
      },
    ],
  },
  // Scene 6: Obsidian base with subtle multi-tone studio hints (Lime + Gold + Cyan)
  watermark: {
    washCss:
      'radial-gradient(ellipse 46% 48% at 18% 24%, rgba(184, 247, 38, 0.16) 0%, transparent 66%), radial-gradient(ellipse 44% 48% at 84% 24%, rgba(245, 196, 83, 0.16) 0%, transparent 66%), radial-gradient(ellipse 48% 48% at 22% 82%, rgba(69, 217, 255, 0.16) 0%, transparent 66%)',
    orbs: [
      {
        x: '4%',
        y: '10%',
        size: 420,
        opacity: 0.20,
        variant: 'soft',
        colorA: 'rgba(184, 247, 38, 0.36)',
        colorB: 'rgba(95, 166, 18, 0.08)',
        glow: 'none',
        driftX: 14,
        driftY: 12,
        phase: 0.3,
      },
      {
        x: '74%',
        y: '68%',
        size: 480,
        opacity: 0.22,
        variant: 'soft',
        colorA: 'rgba(69, 217, 255, 0.34)',
        colorB: 'rgba(245, 196, 83, 0.12)',
        glow: 'none',
        driftX: -16,
        driftY: -12,
        phase: 1.8,
      },
    ],
  },
  // Scene 7: True sampled Ozone Lime finale over deep obsidian
  bloom: {
    washCss:
      'radial-gradient(ellipse 62% 58% at 50% 48%, rgba(184, 247, 38, 0.22) 0%, rgba(95, 166, 18, 0.10) 44%, transparent 74%)',
    orbs: [
      {
        x: '50%',
        y: '48%',
        size: 780,
        opacity: 0.28,
        variant: 'soft',
        colorA: 'rgba(184, 247, 38, 0.44)',
        colorB: 'rgba(95, 166, 18, 0.12)',
        glow: 'none',
        driftX: 0,
        driftY: 0,
        phase: 0,
      },
    ],
  },
};

interface LimeOrbBackdropProps {
  preset?: BackdropPreset;
  /** Optional secondary preset to smoothly crossfade into via mix (0..1) */
  secondaryPreset?: BackdropPreset;
  /** Crossfade factor between preset (0) and secondaryPreset (1) */
  mix?: number;
  audioPulse?: number;
  showGrid?: boolean;
  children?: React.ReactNode;
}

const BackdropLayer: React.FC<{
  preset: BackdropPreset;
  layerOpacity: number;
  audioPulse: number;
  isPortrait: boolean;
  t: number;
}> = ({ preset, layerOpacity, audioPulse, isPortrait, t }) => {
  if (layerOpacity <= 0.005) return null;
  const config = PRESETS[preset];
  const scaleFactor = isPortrait ? 0.84 : 1;

  return (
    <div
      style={{
        position: 'absolute',
        inset: 0,
        opacity: layerOpacity,
        pointerEvents: 'none',
      }}
    >
      {/* Color-graded ambient studio wash */}
      <div
        style={{
          position: 'absolute',
          inset: 0,
          backgroundImage: config.washCss,
          transform: `scale(${(1 + audioPulse * 0.035).toFixed(4)})`,
        }}
      />

      {/* Soft matching edge-cropped drifting orbs */}
      {config.orbs.map((orb, idx) => {
        const s = orb.size * scaleFactor;
        const dx = Math.sin(t * 0.85 + (orb.phase ?? 0)) * (orb.driftX ?? 12);
        const dy = Math.cos(t * 0.72 + (orb.phase ?? 0)) * (orb.driftY ?? 10);
        const breathe = 1 + Math.sin(t * 1.4 + (orb.phase ?? 0)) * 0.028 + audioPulse * 0.038;

        const isCenterBloom = preset === 'bloom';
        const stylePos: React.CSSProperties = isCenterBloom
          ? { left: '50%', top: '50%', marginLeft: -s / 2, marginTop: -s / 2 }
          : { left: orb.x, top: orb.y };

        let bg = `radial-gradient(circle, ${orb.colorA} 0%, ${orb.colorB} 46%, transparent 74%)`;
        let border = 'none';
        let boxShadow = orb.glow !== 'none' ? `0 0 110px ${orb.glow}` : 'none';

        if (orb.variant === 'ring') {
          bg = 'transparent';
          border = `2px solid ${orb.colorA}`;
          boxShadow = orb.glow !== 'none' ? `inset 0 0 60px ${orb.glow}` : 'none';
        } else if (orb.variant === 'soft') {
          boxShadow = 'none';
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
              opacity: orb.opacity ?? 0.3,
              transform: `translate3d(${dx.toFixed(1)}px, ${dy.toFixed(1)}px, 0) scale(${breathe.toFixed(4)})`,
              pointerEvents: 'none',
            }}
          />
        );
      })}
    </div>
  );
};

export const LimeOrbBackdrop: React.FC<LimeOrbBackdropProps> = ({
  preset = 'discovery',
  secondaryPreset,
  mix = 0,
  audioPulse = 0,
  showGrid = false,
  children,
}) => {
  const frame = useCurrentFrame();
  const { fps, width, height } = useVideoConfig();
  const isPortrait = height > width;
  const t = frame / fps;

  const clampedMix = Math.max(0, Math.min(1, mix));
  const primaryOpacity = secondaryPreset ? 1 - clampedMix : 1;
  const secondaryOpacity = secondaryPreset ? clampedMix : 0;

  return (
    <AbsoluteFill
      style={{
        backgroundColor: COLORS.obsidian,
        overflow: 'hidden',
      }}
    >
      {/* Primary ambient wash & edge orbs */}
      <BackdropLayer
        preset={preset}
        layerOpacity={primaryOpacity}
        audioPulse={audioPulse}
        isPortrait={isPortrait}
        t={t}
      />

      {/* Optional smoothly crossfaded secondary wash (used in ping-pong flips) */}
      {secondaryPreset ? (
        <BackdropLayer
          preset={secondaryPreset}
          layerOpacity={secondaryOpacity}
          audioPulse={audioPulse}
          isPortrait={isPortrait}
          t={t}
        />
      ) : null}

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

      {/* Soft Warm Obsidian studio vignette so foreground phones & type always pop */}
      <div
        style={{
          position: 'absolute',
          inset: 0,
          background:
            'radial-gradient(circle at 50% 50%, transparent 46%, rgba(4, 4, 6, 0.62) 100%)',
          pointerEvents: 'none',
        }}
      />

      {children}
    </AbsoluteFill>
  );
};
