import React from 'react';
import { AbsoluteFill, interpolate, spring, useCurrentFrame, useVideoConfig } from 'remotion';
import { CameraMotionBlur } from '@remotion/motion-blur';
import { LimeOrbBackdrop } from '../components/LimeOrbBackdrop';
import { PhoneMediaFrame } from '../components/PhoneMediaFrame';
import { TwoLineHeadline } from '../components/TwoLineHeadline';
import { EASE_OUT_EXPO, SPRING_SILKY } from '../theme';

export const DiscoveryWallScene: React.FC<{ audioPulse: number }> = ({ audioPulse }) => {
  const frame = useCurrentFrame();
  const { fps, width, height, durationInFrames } = useVideoConfig();
  const isPortrait = height > width;
  const t = frame / fps;

  const enter = spring({
    frame,
    fps,
    config: SPRING_SILKY,
  });

  const whipIn = interpolate(t, [0, 0.42], [1, 0], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_OUT_EXPO,
  });

  const rotateY = interpolate(frame, [0, durationInFrames], [-22, -8], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_OUT_EXPO,
  });

  const rotateX = interpolate(frame, [0, durationInFrames], [9, 3], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_OUT_EXPO,
  });

  const rotateZ = interpolate(frame, [0, durationInFrames], [-4, 1.5], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_OUT_EXPO,
  });

  const floatY = Math.sin(t * 2.1) * 10;

  return (
    <LimeOrbBackdrop preset="discovery" audioPulse={audioPulse}>
      <CameraMotionBlur shutterAngle={110} samples={5}>
        <AbsoluteFill
          style={{
            display: 'flex',
            flexDirection: isPortrait ? 'column' : 'row',
            alignItems: 'center',
            justifyContent: isPortrait ? 'center' : 'space-between',
            gap: isPortrait ? 64 : 72,
            padding: isPortrait ? '110px 68px' : '0 132px',
            transform: `scale(${1 + whipIn * 0.08}) translateX(${whipIn * 44}px)`,
          }}
        >
          <div style={{ flex: isPortrait ? 'none' : 1, zIndex: 4 }}>
            <TwoLineHeadline
              line1="Discover"
              line2="YOUR WORLD"
              badge="8-Row Album Wall · OLED Obsidian"
              align={isPortrait ? 'center' : 'left'}
              delaySec={0.08}
              line1Size={isPortrait ? 58 : 60}
              line2Size={isPortrait ? 84 : 88}
              maxWidth={isPortrait ? 900 : 720}
              line1Gradient="linear-gradient(92deg, #F5A623 0%, #F0844A 52%, #C7B8FF 100%)"
              badgeDotColor="#F0844A"
              badgeBorderColor="rgba(240, 132, 74, 0.48)"
            />
          </div>

          <div
            style={{
              perspective: 1600,
              display: 'flex',
              justifyContent: 'center',
              alignItems: 'center',
              transform: `translateY(${(1 - enter) * 76 + floatY}px)`,
              opacity: Math.min(1, enter * 1.15),
              zIndex: 3,
            }}
          >
            <PhoneMediaFrame
              slot="onboarding"
              width={isPortrait ? 470 : 398}
              height={isPortrait ? 980 : 830}
              glowColor="rgba(240, 132, 74, 0.28)"
              style={{
                border: '1.5px solid rgba(240, 132, 74, 0.42)',
                transform: `rotateY(${rotateY}deg) rotateX(${rotateX}deg) rotateZ(${rotateZ}deg)`,
              }}
            />
          </div>
        </AbsoluteFill>
      </CameraMotionBlur>
    </LimeOrbBackdrop>
  );
};
