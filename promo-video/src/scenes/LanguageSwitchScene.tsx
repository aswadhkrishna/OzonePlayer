import React from 'react';
import { AbsoluteFill, interpolate, spring, useCurrentFrame, useVideoConfig } from 'remotion';
import { EditorialText } from '../components/EditorialText';
import { PhoneMediaFrame } from '../components/PhoneMediaFrame';
import { COLORS, FONTS, SPRING_SILKY, SPRING_SNAPPY } from '../theme';

const LANGUAGES = [
  { code: 'TE', name: 'Telugu' },
  { code: 'ML', name: 'Malayalam' },
  { code: 'TA', name: 'Tamil' },
  { code: 'HI', name: 'Hindi' },
  { code: 'KN', name: 'Kannada' },
];

export const LanguageSwitchScene: React.FC<{ audioPulse: number }> = ({ audioPulse }) => {
  const frame = useCurrentFrame();
  const { fps, width, height, durationInFrames } = useVideoConfig();
  const isPortrait = height > width;
  const t = frame / fps;

  const phoneSpring = spring({ frame, fps, config: SPRING_SILKY });
  const activeIdx = Math.min(LANGUAGES.length - 1, Math.floor(t * 1.45));
  const localFrame = frame - Math.round((activeIdx / 1.45) * fps);
  const pillBounce = spring({
    frame: Math.max(0, localFrame),
    fps,
    config: SPRING_SNAPPY,
  });

  const driftScale = interpolate(frame, [0, durationInFrames], [1.0, 1.04], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });

  const active = LANGUAGES[activeIdx];
  const prev = LANGUAGES[Math.max(0, activeIdx - 1)];

  return (
    <AbsoluteFill
      style={{
        background: `radial-gradient(circle at ${isPortrait ? '50% 56%' : '65% 50%'}, rgba(200,255,61,${(0.14 + audioPulse * 0.08).toFixed(3)}) 0%, ${COLORS.obsidianWarm} 46%, ${COLORS.obsidian} 80%)`,
        display: 'flex',
        flexDirection: isPortrait ? 'column' : 'row',
        alignItems: 'center',
        justifyContent: isPortrait ? 'center' : 'space-between',
        gap: isPortrait ? 58 : 72,
        padding: isPortrait ? '100px 64px' : '0 130px',
        transform: `scale(${driftScale})`,
      }}
    >
      <div style={{ flex: isPortrait ? 'none' : 1, display: 'flex', flexDirection: 'column', alignItems: isPortrait ? 'center' : 'flex-start' }}>
        <EditorialText
          eyebrow="1-CLICK SWITCHER"
          headline="Switch language mid-beat."
          subline="Exact Timestamp · Clean Studio Routing"
          align={isPortrait ? 'center' : 'left'}
          delayFrames={4}
          headlineSize={isPortrait ? 72 : 76}
          maxWidth={isPortrait ? 860 : 620}
        />

        {/* Floating Liquid Glass Language Pill + Timestamp Continuity */}
        <div
          style={{
            marginTop: 40,
            padding: '18px 24px',
            borderRadius: 24,
            backgroundColor: COLORS.surfaceGlass,
            border: `1px solid ${COLORS.rimBright}`,
            boxShadow: 'inset 0 1px 0 rgba(255,255,255,0.22), 0 24px 60px rgba(0,0,0,0.55)',
            display: 'flex',
            flexDirection: 'column',
            gap: 14,
            minWidth: isPortrait ? 440 : 410,
          }}
        >
          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 18 }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
              <span
                style={{
                  fontFamily: FONTS.mono,
                  fontSize: 16,
                  color: COLORS.stone,
                  padding: '6px 12px',
                  borderRadius: 10,
                  backgroundColor: 'rgba(255,255,255,0.05)',
                }}
              >
                {prev.code} ▾
              </span>
              <span style={{ fontFamily: FONTS.mono, color: COLORS.lime, fontSize: 18 }}>→</span>
              <span
                style={{
                  fontFamily: FONTS.mono,
                  fontSize: 18,
                  fontWeight: 700,
                  color: COLORS.obsidian,
                  padding: '7px 15px',
                  borderRadius: 10,
                  backgroundColor: COLORS.lime,
                  transform: `scale(${0.86 + pillBounce * 0.14})`,
                }}
              >
                {active.code} ▾
              </span>
            </div>

            <span style={{ fontFamily: FONTS.display, fontSize: 20, fontWeight: 700, color: COLORS.ivory }}>
              {active.name}
            </span>
          </div>

          {/* Seek-bar continuity line */}
          <div>
            <div style={{ display: 'flex', justifyContent: 'space-between', fontFamily: FONTS.mono, fontSize: 13, color: COLORS.lime, marginBottom: 8 }}>
              <span>01:24 → 01:24</span>
              <span>ZERO-GAP LOCK</span>
            </div>
            <div style={{ height: 5, borderRadius: 999, backgroundColor: 'rgba(255,255,255,0.12)', overflow: 'hidden' }}>
              <div style={{ width: '58%', height: '100%', backgroundColor: COLORS.lime }} />
            </div>
          </div>
        </div>
      </div>

      {/* Macro Close-Up Phone */}
      <div
        style={{
          perspective: 1400,
          transform: `translateY(${(1 - phoneSpring) * 65}px) scale(${0.92 + phoneSpring * 0.08})`,
          opacity: Math.min(1, phoneSpring * 1.2),
        }}
      >
        <PhoneMediaFrame
          slot="language-switch"
          width={isPortrait ? 470 : 410}
          height={isPortrait ? 960 : 850}
          accent
          glowColor="rgba(200, 255, 61, 0.24)"
          style={{ transform: 'rotateY(-6deg)' }}
        />
      </div>
    </AbsoluteFill>
  );
};
