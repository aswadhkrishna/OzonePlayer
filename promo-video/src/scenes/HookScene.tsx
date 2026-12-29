import React from 'react';
import { AbsoluteFill, interpolate, spring, useCurrentFrame, useVideoConfig } from 'remotion';
import { COLORS, EASE_OUT_EXPO, FONTS, SPRING_SNAPPY } from '../theme';

export const HookScene: React.FC<{ audioPulse: number }> = ({ audioPulse }) => {
  const frame = useCurrentFrame();
  const { fps, width, height, durationInFrames } = useVideoConfig();
  const isPortrait = height > width;
  const t = frame / fps;
  const s = fps / 60;

  const badgeSpring = spring({
    frame,
    fps,
    config: SPRING_SNAPPY,
  });

  const drawProgress = interpolate(frame, [0, Math.round(48 * s)], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_OUT_EXPO,
  });

  const titleReveal = interpolate(frame - Math.round(22 * s), [0, Math.round(32 * s)], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_OUT_EXPO,
  });

  const subReveal = interpolate(frame - Math.round(42 * s), [0, Math.round(28 * s)], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_OUT_EXPO,
  });

  // Gentle camera drift so no frame ever feels frozen
  const driftScale = interpolate(frame, [0, durationInFrames], [1.0, 1.04], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });

  const waveMorph = interpolate(frame, [Math.round(42 * s), Math.round(68 * s)], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });

  const emblemSize = isPortrait ? 170 : 156;
  const titleSize = isPortrait ? 86 : 112;
  const pulseGlow = 0.2 + audioPulse * 0.16;

  return (
    <AbsoluteFill
      style={{
        background: `radial-gradient(circle at 50% 44%, rgba(200,255,61,${pulseGlow.toFixed(3)}) 0%, ${COLORS.obsidianWarm} 42%, ${COLORS.obsidian} 76%)`,
        justifyContent: 'center',
        alignItems: 'center',
        transform: `scale(${driftScale})`,
      }}
    >
      {/* Subtle concentric acoustic rings */}
      {[1, 2, 3].map((idx) => (
        <div
          key={idx}
          style={{
            position: 'absolute',
            width: emblemSize + idx * (isPortrait ? 200 : 240),
            height: emblemSize + idx * (isPortrait ? 200 : 240),
            borderRadius: '50%',
            border: `1px solid rgba(245, 241, 235, ${0.075 - idx * 0.018})`,
            transform: `scale(${1 + Math.sin(t * 2.1 + idx) * 0.02 + audioPulse * 0.04})`,
          }}
        />
      ))}

      <div
        style={{
          display: 'flex',
          flexDirection: 'column',
          alignItems: 'center',
          textAlign: 'center',
          padding: isPortrait ? '0 64px' : '0 120px',
        }}
      >
        {/* Ozone Lime Squircle Emblem with stroke-dashoffset -> live bouncing wave */}
        <div
          style={{
            width: emblemSize,
            height: emblemSize,
            borderRadius: Math.round(emblemSize * 0.27),
            background: 'linear-gradient(155deg, #D9FF6D 0%, #C8FF3D 55%, #A6E019 100%)',
            boxShadow: `inset 0 2px 0 rgba(255,255,255,0.4), 0 24px 80px rgba(200,255,61,${(0.28 + audioPulse * 0.18).toFixed(3)})`,
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
            transform: `scale(${0.72 + badgeSpring * 0.28})`,
            opacity: badgeSpring,
            marginBottom: isPortrait ? 52 : 44,
            position: 'relative',
          }}
        >
          {/* Drawn waveform path (fades as bars bounce in) */}
          <svg
            width={emblemSize * 0.66}
            height={emblemSize * 0.66}
            viewBox="0 0 100 100"
            fill="none"
            style={{ position: 'absolute', opacity: 1 - waveMorph }}
          >
            <path
              d="M8 52 L24 52 L34 26 L46 78 L58 18 L70 70 L80 42 L92 52"
              stroke={COLORS.obsidian}
              strokeWidth="7.5"
              strokeLinecap="round"
              strokeLinejoin="round"
              strokeDasharray="240"
              strokeDashoffset={(1 - drawProgress) * 240}
            />
          </svg>

          {/* Live bouncing equalizer bars */}
          <div
            style={{
              display: 'flex',
              alignItems: 'center',
              gap: emblemSize * 0.065,
              opacity: waveMorph,
            }}
          >
            {[0.56, 0.92, 1.0, 0.84, 0.52].map((base, i) => {
              const dynamic = base * (0.62 + 0.38 * Math.abs(Math.sin(t * 5.2 + i * 0.95)) + audioPulse * 0.28);
              return (
                <div
                  key={i}
                  style={{
                    width: emblemSize * 0.075,
                    height: Math.min(emblemSize * 0.62, emblemSize * 0.56 * dynamic),
                    borderRadius: 999,
                    backgroundColor: COLORS.obsidian,
                  }}
                />
              );
            })}
          </div>
        </div>

        {/* Masked Title Reveal */}
        <div style={{ overflow: 'hidden', paddingBottom: 8 }}>
          <h1
            style={{
              margin: 0,
              fontFamily: FONTS.display,
              fontSize: titleSize,
              fontWeight: 800,
              letterSpacing: isPortrait ? '0.08em' : '0.12em',
              lineHeight: 1.02,
              color: COLORS.ivory,
              transform: `translateY(${(1 - titleReveal) * 108}%)`,
            }}
          >
            OZONE PLAYER
          </h1>
        </div>

        {/* Subtitle */}
        <p
          style={{
            margin: '18px 0 0',
            fontFamily: FONTS.display,
            fontSize: isPortrait ? 36 : 34,
            fontWeight: 500,
            letterSpacing: '-0.02em',
            color: COLORS.stone,
            opacity: subReveal,
            transform: `translateY(${(1 - subReveal) * 16}px)`,
          }}
        >
          Your music, untamed.
        </p>
      </div>
    </AbsoluteFill>
  );
};
