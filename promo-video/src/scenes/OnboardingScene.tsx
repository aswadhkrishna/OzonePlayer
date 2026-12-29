import React from 'react';
import { AbsoluteFill, interpolate, spring, useCurrentFrame, useVideoConfig } from 'remotion';
import { CameraMotionBlur } from '@remotion/motion-blur';
import { EditorialText } from '../components/EditorialText';
import { PhoneMediaFrame } from '../components/PhoneMediaFrame';
import { COLORS, EASE_OUT_EXPO, SPRING_SILKY } from '../theme';

export const OnboardingScene: React.FC<{ audioPulse: number }> = ({ audioPulse }) => {
  const frame = useCurrentFrame();
  const { fps, width, height, durationInFrames } = useVideoConfig();
  const isPortrait = height > width;
  const s = fps / 60;

  const enter = spring({
    frame,
    fps,
    config: SPRING_SILKY,
  });

  const rotateY = interpolate(frame, [0, Math.round(72 * s), durationInFrames], [-18, -3, 4], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_OUT_EXPO,
  });

  const rotateX = interpolate(frame, [0, Math.round(72 * s), durationInFrames], [6, 1.5, 0], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_OUT_EXPO,
  });

  const driftScale = interpolate(frame, [0, durationInFrames], [0.98, 1.035], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });

  return (
    <CameraMotionBlur shutterAngle={120} samples={6}>
      <AbsoluteFill
        style={{
          background: `radial-gradient(circle at ${isPortrait ? '50% 62%' : '68% 50%'}, rgba(200,255,61,${(0.11 + audioPulse * 0.08).toFixed(3)}) 0%, ${COLORS.obsidianWarm} 46%, ${COLORS.obsidian} 78%)`,
          display: 'flex',
          flexDirection: isPortrait ? 'column' : 'row',
          alignItems: 'center',
          justifyContent: isPortrait ? 'center' : 'space-between',
          gap: isPortrait ? 64 : 80,
          padding: isPortrait ? '110px 72px' : '0 130px',
          transform: `scale(${driftScale})`,
        }}
      >
        <div style={{ flex: isPortrait ? 'none' : 1 }}>
          <EditorialText
            eyebrow="CINEMATIC ENTRY"
            headline="Built for focus."
            subline="Liquid Glass · OLED Obsidian · 8-Row Discovery Wall"
            align={isPortrait ? 'center' : 'left'}
            delayFrames={6}
            headlineSize={isPortrait ? 78 : 84}
            maxWidth={isPortrait ? 860 : 620}
          />
        </div>

        <div
          style={{
            perspective: 1500,
            display: 'flex',
            justifyContent: 'center',
            alignItems: 'center',
            transform: `translateY(${(1 - enter) * 60}px)`,
            opacity: Math.min(1, enter * 1.15),
          }}
        >
          <PhoneMediaFrame
            slot="onboarding"
            width={isPortrait ? 470 : 390}
            height={isPortrait ? 990 : 820}
            accent
            glowColor="rgba(200, 255, 61, 0.2)"
            style={{
              transform: `rotateY(${rotateY}deg) rotateX(${rotateX}deg)`,
            }}
          />
        </div>
      </AbsoluteFill>
    </CameraMotionBlur>
  );
};
