import React from 'react';
import { AbsoluteFill, useCurrentFrame, useVideoConfig } from 'remotion';

export type StudioTheme =
  | 'limeGrid'
  | 'limeWall'
  | 'limeLanguage'
  | 'amberGlow'
  | 'indigoLyrics'
  | 'tealDual'
  | 'tealTogether'
  | 'limeWatermark'
  | 'limeBurst';

interface GraphicCircle {
  /** Edge/corner anchor in % (left/top) */
  x: string;
  y: string;
  /** Crisp diameter on 1080p (320px to 680px) */
  size: number;
  /** Optional subtle blur (0px..6px max — NEVER muddy fog!) */
  blur: number;
  /** Luminous fill gradient */
  fill: string;
  /** Crisp thin rim stroke */
  rim: string;
  /** Base opacity */
  opacity: number;
  driftX: number;
  driftY: number;
  phase: number;
  /** Hollow ring vs filled translucent circle */
  hollow?: boolean;
}

interface StudioPreset {
  baseCss: string;
  glowCss: string;
  circles: GraphicCircle[];
}

const STUDIO_PRESETS: Record<StudioTheme, StudioPreset> = {
  // Scene 1: Luminous green-lime studio canvas + visible graph-paper grid
  limeGrid: {
    baseCss: 'linear-gradient(155deg, #0D1807 0%, #060B04 62%, #040703 100%)',
    glowCss:
      'radial-gradient(ellipse 68% 62% at 50% 50%, rgba(190, 255, 50, 0.24) 0%, rgba(92, 168, 18, 0.12) 44%, transparent 76%)',
    circles: [
      {
        x: '-12%',
        y: '-18%',
        size: 520,
        blur: 2,
        fill: 'radial-gradient(circle at 38% 36%, rgba(200, 255, 61, 0.34) 0%, rgba(118, 198, 22, 0.18) 64%, rgba(118, 198, 22, 0.04) 100%)',
        rim: 'rgba(220, 255, 118, 0.28)',
        opacity: 0.9,
        driftX: 18,
        driftY: 14,
        phase: 0.2,
      },
      {
        x: '78%',
        y: '62%',
        size: 620,
        blur: 4,
        fill: 'radial-gradient(circle at 42% 40%, rgba(200, 255, 61, 0.30) 0%, rgba(94, 168, 16, 0.16) 66%, transparent 100%)',
        rim: 'rgba(200, 255, 61, 0.25)',
        opacity: 0.85,
        driftX: -22,
        driftY: -16,
        phase: 1.5,
      },
      {
        x: '82%',
        y: '-14%',
        size: 360,
        blur: 0,
        hollow: true,
        fill: 'transparent',
        rim: 'rgba(200, 255, 61, 0.26)',
        opacity: 0.72,
        driftX: -14,
        driftY: 16,
        phase: 2.3,
      },
    ],
  },
  // Scene 2: Deep luminous lime studio + crisp edge bokeh circles framing frameless cover wall
  limeWall: {
    baseCss: 'linear-gradient(140deg, #0D1807 0%, #070C05 58%, #040703 100%)',
    glowCss:
      'radial-gradient(ellipse 62% 68% at 24% 48%, rgba(200, 255, 61, 0.22) 0%, transparent 66%), radial-gradient(ellipse 52% 64% at 84% 46%, rgba(240, 142, 68, 0.20) 0%, transparent 68%)',
    circles: [
      {
        x: '-11%',
        y: '-16%',
        size: 560,
        blur: 1,
        fill: 'radial-gradient(circle at 38% 36%, rgba(200, 255, 61, 0.36) 0%, rgba(124, 212, 28, 0.18) 68%, rgba(84, 150, 12, 0.06) 100%)',
        rim: 'rgba(220, 255, 118, 0.30)',
        opacity: 0.92,
        driftX: 20,
        driftY: 14,
        phase: 0.4,
      },
      {
        x: '-6%',
        y: '72%',
        size: 480,
        blur: 2,
        fill: 'radial-gradient(circle at 42% 38%, rgba(240, 142, 68, 0.32) 0%, rgba(190, 92, 32, 0.14) 68%, transparent 100%)',
        rim: 'rgba(255, 198, 132, 0.26)',
        opacity: 0.86,
        driftX: 16,
        driftY: -18,
        phase: 1.7,
      },
      {
        x: '82%',
        y: '-18%',
        size: 420,
        blur: 4,
        fill: 'radial-gradient(circle at 40% 42%, rgba(142, 108, 232, 0.30) 0%, rgba(88, 62, 178, 0.12) 70%, transparent 100%)',
        rim: 'rgba(196, 176, 255, 0.25)',
        opacity: 0.84,
        driftX: -18,
        driftY: 16,
        phase: 2.5,
      },
      {
        x: '76%',
        y: '70%',
        size: 380,
        blur: 0,
        hollow: true,
        fill: 'transparent',
        rim: 'rgba(200, 255, 61, 0.28)',
        opacity: 0.72,
        driftX: -16,
        driftY: -12,
        phase: 0.9,
      },
    ],
  },
  // Scene 3: Luminous lime-emerald studio + crisp overlapping graphic circles
  limeLanguage: {
    baseCss: 'linear-gradient(150deg, #071614 0%, #06110C 56%, #040705 100%)',
    glowCss:
      'radial-gradient(ellipse 64% 64% at 72% 48%, rgba(42, 212, 190, 0.26) 0%, transparent 66%), radial-gradient(ellipse 52% 58% at 18% 42%, rgba(200, 255, 61, 0.20) 0%, transparent 66%)',
    circles: [
      {
        x: '74%',
        y: '-20%',
        size: 620,
        blur: 2,
        fill: 'radial-gradient(circle at 40% 40%, rgba(200, 255, 61, 0.30) 0%, rgba(42, 212, 190, 0.18) 66%, transparent 100%)',
        rim: 'rgba(180, 255, 198, 0.28)',
        opacity: 0.92,
        driftX: -20,
        driftY: 16,
        phase: 0.6,
      },
      {
        x: '-12%',
        y: '62%',
        size: 560,
        blur: 1,
        fill: 'radial-gradient(circle at 40% 38%, rgba(42, 212, 190, 0.34) 0%, rgba(16, 128, 114, 0.16) 68%, transparent 100%)',
        rim: 'rgba(128, 244, 232, 0.26)',
        opacity: 0.88,
        driftX: 22,
        driftY: -18,
        phase: 1.9,
      },
      {
        x: '-6%',
        y: '-12%',
        size: 340,
        blur: 0,
        hollow: true,
        fill: 'transparent',
        rim: 'rgba(200, 255, 61, 0.26)',
        opacity: 0.78,
        driftX: 12,
        driftY: 14,
        phase: 2.8,
      },
      {
        x: '80%',
        y: '74%',
        size: 360,
        blur: 3,
        fill: 'radial-gradient(circle at 38% 36%, rgba(245, 196, 83, 0.28) 0%, rgba(196, 126, 24, 0.12) 70%, transparent 100%)',
        rim: 'rgba(255, 224, 148, 0.26)',
        opacity: 0.82,
        driftX: -14,
        driftY: -14,
        phase: 1.1,
      },
    ],
  },
  // Scene 4A: Warm deep amber (#1B1005) matching Aeroplane living glow!
  amberGlow: {
    baseCss: 'linear-gradient(145deg, #1B1005 0%, #100904 58%, #070503 100%)',
    glowCss:
      'radial-gradient(ellipse 64% 68% at 72% 48%, rgba(245, 166, 35, 0.34) 0%, rgba(196, 94, 26, 0.18) 46%, transparent 74%), radial-gradient(ellipse 46% 52% at 22% 52%, rgba(200, 255, 61, 0.12) 0%, transparent 66%)',
    circles: [
      {
        x: '72%',
        y: '-18%',
        size: 640,
        blur: 2,
        fill: 'radial-gradient(circle at 42% 38%, rgba(255, 196, 68, 0.36) 0%, rgba(214, 108, 28, 0.20) 64%, transparent 100%)',
        rim: 'rgba(255, 218, 128, 0.30)',
        opacity: 0.92,
        driftX: -22,
        driftY: 16,
        phase: 0.3,
      },
      {
        x: '-12%',
        y: '60%',
        size: 560,
        blur: 3,
        fill: 'radial-gradient(circle at 38% 36%, rgba(245, 148, 36, 0.32) 0%, rgba(164, 68, 16, 0.16) 68%, transparent 100%)',
        rim: 'rgba(255, 198, 108, 0.26)',
        opacity: 0.86,
        driftX: 20,
        driftY: -16,
        phase: 1.8,
      },
      {
        x: '-5%',
        y: '-14%',
        size: 350,
        blur: 0,
        hollow: true,
        fill: 'transparent',
        rim: 'rgba(255, 204, 96, 0.28)',
        opacity: 0.72,
        driftX: 14,
        driftY: 12,
        phase: 2.6,
      },
      {
        x: '82%',
        y: '72%',
        size: 380,
        blur: 2,
        fill: 'radial-gradient(circle, rgba(200, 255, 61, 0.24) 0%, transparent 74%)',
        rim: 'rgba(200, 255, 61, 0.22)',
        opacity: 0.76,
        driftX: -14,
        driftY: -12,
        phase: 1.0,
      },
    ],
  },
  // Scene 4B: Deep Indigo-Lime luminous glow for kinetic lyrics
  indigoLyrics: {
    baseCss: 'linear-gradient(145deg, #0D1022 0%, #090C14 58%, #050806 100%)',
    glowCss:
      'radial-gradient(ellipse 62% 68% at 28% 48%, rgba(102, 118, 245, 0.30) 0%, transparent 66%), radial-gradient(ellipse 58% 62% at 78% 54%, rgba(200, 255, 61, 0.22) 0%, transparent 68%)',
    circles: [
      {
        x: '-12%',
        y: '-14%',
        size: 620,
        blur: 2,
        fill: 'radial-gradient(circle at 40% 40%, rgba(114, 130, 255, 0.34) 0%, rgba(62, 74, 188, 0.18) 66%, transparent 100%)',
        rim: 'rgba(182, 192, 255, 0.28)',
        opacity: 0.9,
        driftX: 22,
        driftY: 16,
        phase: 0.5,
      },
      {
        x: '74%',
        y: '58%',
        size: 580,
        blur: 2,
        fill: 'radial-gradient(circle at 38% 36%, rgba(200, 255, 61, 0.30) 0%, rgba(118, 196, 22, 0.16) 66%, transparent 100%)',
        rim: 'rgba(218, 255, 118, 0.26)',
        opacity: 0.88,
        driftX: -20,
        driftY: -18,
        phase: 2.0,
      },
      {
        x: '78%',
        y: '-16%',
        size: 360,
        blur: 0,
        hollow: true,
        fill: 'transparent',
        rim: 'rgba(200, 255, 61, 0.28)',
        opacity: 0.74,
        driftX: -14,
        driftY: 14,
        phase: 1.2,
      },
      {
        x: '-6%',
        y: '74%',
        size: 360,
        blur: 3,
        fill: 'radial-gradient(circle, rgba(245, 166, 35, 0.28) 0%, transparent 72%)',
        rim: 'rgba(255, 214, 128, 0.24)',
        opacity: 0.78,
        driftX: 16,
        driftY: -14,
        phase: 2.8,
      },
    ],
  },
  // Scene 5A: Deep teal (#061518) + bold Lime (L) / Cyan (R) stereo circles
  tealDual: {
    baseCss: 'linear-gradient(140deg, #091808 0%, #061518 56%, #040C0F 100%)',
    glowCss:
      'radial-gradient(ellipse 56% 72% at 18% 50%, rgba(200, 255, 61, 0.26) 0%, transparent 66%), radial-gradient(ellipse 56% 72% at 84% 50%, rgba(69, 217, 255, 0.28) 0%, transparent 66%)',
    circles: [
      {
        x: '-12%',
        y: '-16%',
        size: 580,
        blur: 1,
        fill: 'radial-gradient(circle at 38% 36%, rgba(200, 255, 61, 0.36) 0%, rgba(112, 198, 22, 0.16) 66%, transparent 100%)',
        rim: 'rgba(218, 255, 118, 0.30)',
        opacity: 0.92,
        driftX: 20,
        driftY: 16,
        phase: 0.4,
      },
      {
        x: '76%',
        y: '54%',
        size: 620,
        blur: 2,
        fill: 'radial-gradient(circle at 42% 40%, rgba(69, 217, 255, 0.36) 0%, rgba(22, 128, 178, 0.18) 66%, transparent 100%)',
        rim: 'rgba(154, 238, 255, 0.30)',
        opacity: 0.92,
        driftX: -22,
        driftY: -16,
        phase: 2.1,
      },
      {
        x: '-6%',
        y: '72%',
        size: 360,
        blur: 0,
        hollow: true,
        fill: 'transparent',
        rim: 'rgba(200, 255, 61, 0.28)',
        opacity: 0.74,
        driftX: 14,
        driftY: -14,
        phase: 1.5,
      },
      {
        x: '80%',
        y: '-14%',
        size: 360,
        blur: 0,
        hollow: true,
        fill: 'transparent',
        rim: 'rgba(69, 217, 255, 0.28)',
        opacity: 0.76,
        driftX: -14,
        driftY: 14,
        phase: 2.9,
      },
    ],
  },
  // Scene 5B: Deep teal LAN Radar studio
  tealTogether: {
    baseCss: 'linear-gradient(150deg, #061518 0%, #07121E 60%, #04090D 100%)',
    glowCss:
      'radial-gradient(ellipse 62% 68% at 74% 50%, rgba(42, 212, 190, 0.30) 0%, transparent 66%), radial-gradient(ellipse 52% 62% at 22% 52%, rgba(94, 114, 235, 0.24) 0%, transparent 68%)',
    circles: [
      {
        x: '-12%',
        y: '58%',
        size: 560,
        blur: 2,
        fill: 'radial-gradient(circle at 38% 36%, rgba(42, 212, 190, 0.34) 0%, rgba(16, 128, 118, 0.16) 68%, transparent 100%)',
        rim: 'rgba(148, 248, 234, 0.28)',
        opacity: 0.9,
        driftX: 18,
        driftY: -14,
        phase: 0.8,
      },
      {
        x: '76%',
        y: '-16%',
        size: 580,
        blur: 2,
        fill: 'radial-gradient(circle at 42% 40%, rgba(94, 114, 235, 0.32) 0%, rgba(48, 62, 168, 0.14) 68%, transparent 100%)',
        rim: 'rgba(176, 188, 255, 0.28)',
        opacity: 0.88,
        driftX: -20,
        driftY: 16,
        phase: 2.3,
      },
      {
        x: '78%',
        y: '72%',
        size: 380,
        blur: 0,
        hollow: true,
        fill: 'transparent',
        rim: 'rgba(200, 255, 61, 0.30)',
        opacity: 0.78,
        driftX: -14,
        driftY: -12,
        phase: 1.4,
      },
    ],
  },
  // Scene 6: Rich luminous lime watermark backdrop + subtle corner circles
  limeWatermark: {
    baseCss: 'linear-gradient(155deg, #0E1807 0%, #070C04 58%, #040703 100%)',
    glowCss:
      'radial-gradient(ellipse 68% 64% at 50% 50%, rgba(200, 255, 61, 0.22) 0%, rgba(98, 174, 20, 0.10) 48%, transparent 76%)',
    circles: [
      {
        x: '-12%',
        y: '-18%',
        size: 460,
        blur: 2,
        fill: 'radial-gradient(circle, rgba(200, 255, 61, 0.26) 0%, rgba(112, 198, 22, 0.10) 70%, transparent 100%)',
        rim: 'rgba(200, 255, 61, 0.24)',
        opacity: 0.78,
        driftX: 14,
        driftY: 12,
        phase: 0.2,
      },
      {
        x: '82%',
        y: '68%',
        size: 520,
        blur: 2,
        fill: 'radial-gradient(circle, rgba(200, 255, 61, 0.24) 0%, rgba(112, 198, 22, 0.10) 70%, transparent 100%)',
        rim: 'rgba(200, 255, 61, 0.22)',
        opacity: 0.76,
        driftX: -16,
        driftY: -14,
        phase: 1.8,
      },
    ],
  },
  // Scene 7: Luminous Lime finale canvas
  limeBurst: {
    baseCss: 'radial-gradient(circle at 50% 50%, #162908 0%, #0A1305 50%, #040703 100%)',
    glowCss:
      'radial-gradient(ellipse 64% 62% at 50% 50%, rgba(200, 255, 61, 0.28) 0%, rgba(112, 198, 22, 0.14) 45%, transparent 76%)',
    circles: [
      {
        x: '-10%',
        y: '-16%',
        size: 480,
        blur: 2,
        fill: 'radial-gradient(circle, rgba(200, 255, 61, 0.28) 0%, rgba(108, 192, 20, 0.10) 70%, transparent 100%)',
        rim: 'rgba(218, 255, 118, 0.25)',
        opacity: 0.78,
        driftX: 16,
        driftY: 12,
        phase: 0.4,
      },
      {
        x: '78%',
        y: '64%',
        size: 540,
        blur: 3,
        fill: 'radial-gradient(circle, rgba(200, 255, 61, 0.26) 0%, rgba(108, 192, 20, 0.10) 70%, transparent 100%)',
        rim: 'rgba(200, 255, 61, 0.24)',
        opacity: 0.76,
        driftX: -18,
        driftY: -14,
        phase: 1.9,
      },
    ],
  },
};

const ThemeLayer: React.FC<{
  theme: StudioTheme;
  opacity: number;
  audioPulse: number;
  isPortrait: boolean;
  t: number;
}> = ({ theme, opacity, audioPulse, isPortrait, t }) => {
  if (opacity <= 0.004) return null;
  const preset = STUDIO_PRESETS[theme];
  const sizeScale = isPortrait ? 0.8 : 1;

  return (
    <div style={{ position: 'absolute', inset: 0, opacity, pointerEvents: 'none' }}>
      {/* Rich luminous studio base */}
      <div style={{ position: 'absolute', inset: 0, background: preset.baseCss }} />
      {/* Directional studio glow wash */}
      <div
        style={{
          position: 'absolute',
          inset: 0,
          backgroundImage: preset.glowCss,
          transform: `scale(${(1 + audioPulse * 0.04).toFixed(4)})`,
        }}
      />
      {/* Crisp floating translucent graphic circles (blur 0-6px max!) */}
      {preset.circles.map((c, idx) => {
        const d = c.size * sizeScale;
        const dx = Math.sin(t * 0.78 + c.phase) * c.driftX;
        const dy = Math.cos(t * 0.66 + c.phase) * c.driftY;
        const pulse = 1 + Math.sin(t * 1.45 + c.phase) * 0.025 + audioPulse * 0.04;
        return (
          <div
            key={idx}
            style={{
              position: 'absolute',
              left: c.x,
              top: c.y,
              width: d,
              height: d,
              borderRadius: '50%',
              background: c.hollow ? 'transparent' : c.fill,
              border: `1.5px solid ${c.rim}`,
              boxShadow: c.hollow ? 'none' : 'inset 0 1px 0 rgba(255,255,255,0.18)',
              filter: c.blur > 0 ? `blur(${c.blur}px)` : 'none',
              opacity: c.opacity,
              transform: `translate3d(${dx.toFixed(1)}px, ${dy.toFixed(1)}px, 0) scale(${pulse.toFixed(4)})`,
              pointerEvents: 'none',
            }}
          />
        );
      })}
    </div>
  );
};

interface BlindvfxBackdropProps {
  theme: StudioTheme;
  secondaryTheme?: StudioTheme;
  mix?: number;
  audioPulse?: number;
  showGrid?: boolean;
  children?: React.ReactNode;
}

export const BlindvfxBackdrop: React.FC<BlindvfxBackdropProps> = ({
  theme,
  secondaryTheme,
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

  return (
    <AbsoluteFill style={{ backgroundColor: '#050903', overflow: 'hidden' }}>
      <ThemeLayer
        theme={theme}
        opacity={secondaryTheme ? 1 - clampedMix : 1}
        audioPulse={audioPulse}
        isPortrait={isPortrait}
        t={t}
      />
      {secondaryTheme ? (
        <ThemeLayer
          theme={secondaryTheme}
          opacity={clampedMix}
          audioPulse={audioPulse}
          isPortrait={isPortrait}
          t={t}
        />
      ) : null}

      {/* Bright crisp graph-paper grid for Scene 1 */}
      {showGrid ? (
        <div
          style={{
            position: 'absolute',
            inset: 0,
            backgroundImage:
              'linear-gradient(to right, rgba(200, 255, 61, 0.16) 1px, transparent 1px), linear-gradient(to bottom, rgba(200, 255, 61, 0.16) 1px, transparent 1px)',
            backgroundSize: '48px 48px',
            backgroundPosition: `${(t * 16) % 48}px ${(t * 8) % 48}px`,
            maskImage: 'radial-gradient(ellipse 84% 78% at 50% 50%, #000 32%, transparent 86%)',
            WebkitMaskImage:
              'radial-gradient(ellipse 84% 78% at 50% 50%, #000 32%, transparent 86%)',
            pointerEvents: 'none',
          }}
        />
      ) : null}

      {children}
    </AbsoluteFill>
  );
};
