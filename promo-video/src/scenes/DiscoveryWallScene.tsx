import React from 'react';
import { AbsoluteFill, interpolate, spring, useCurrentFrame, useVideoConfig } from 'remotion';
import { CameraMotionBlur } from '@remotion/motion-blur';
import { AmbientDepthOrbs } from '../components/AmbientDepthOrbs';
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

  // Receive the push-in momentum seamlessly from Scene 1 (zero fade-to-black!)
  const whipIn = interpolate(t, [0, 0.38], [1, 0], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_OUT_EXPO,
  });

  // Continuous 3D camera dolly drift so zero frames sit frozen
  const dollyScale = interpolate(frame, [0, durationInFrames], [0.98, 1.045], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });
  const dollyYaw = interpolate(frame, [0, durationInFrames], [2.4, -2.0], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });

  const rotateY = interpolate(frame, [0, durationInFrames], [-22, -7], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_OUT_EXPO,
  });
  const rotateX = interpolate(frame, [0, durationInFrames], [9, 2.5], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_OUT_EXPO,
  });
  const rotateZ = interpolate(frame, [0, durationInFrames], [-4.5, 1.8], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_OUT_EXPO,
  });

  const floatY = Math.sin(t * 2.15) * 11;

  return (
    <LimeOrbBackdrop preset="discovery" audioPulse={audioPulse}>
      <AmbientDepthOrbs palette="discovery" audioPulse={audioPulse} />
      <CameraMotionBlur shutterAngle={115} samples={5}>
        <AbsoluteFill
          style={{
            display: 'flex',
            flexDirection: isPortrait ? 'column' : 'row',
            alignItems: 'center',
            justifyContent: isPortrait ? 'center' : 'space-between',
            gap: isPortrait ? 64 : 72,
            padding: isPortrait ? '110px 68px' : '0 132px',
            perspective: 1800,
            transform: `scale(${(dollyScale + whipIn * 0.12).toFixed(4)}) rotateY(${dollyYaw.toFixed(2)}deg) translateX(${(whipIn * 40).toFixed(1)}px)`,
            zIndex: 2,
          }}
        >
          <div style={{ flex: isPortrait ? 'none' : 1, zIndex: 4 }}>
            <TwoLineHeadline
              line1="Discover"
              line2="YOUR WORLD"
              badge="8-Row Album Wall · OLED Obsidian"
              align={isPortrait ? 'center' : 'left'}
              delaySec={0.06}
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
              transform: `translateY(${((1 - enter) * 68 + floatY).toFixed(1)}px)`,
              opacity: Math.min(1, 0.35 + enter * 0.8),
              zIndex: 3,
            }}
          >
            <PhoneMediaFrame
              slot="onboarding"
              width={isPortrait ? 470 : 398}
              height={isPortrait ? 980 : 830}
              glowColor="rgba(240, 132, 74, 0.28)"
              style={{
                border: '1.5px solid rgba(240, 132, 74, 0.44)',
                transform: `rotateY(${rotateY.toFixed(2)}deg) rotateX(${rotateX.toFixed(2)}deg) rotateZ(${rotateZ.toFixed(2)}deg)`,
              }}
            />
          </div>
        </AbsoluteFill>
      </CameraMotionBlur>
    </LimeOrbBackdrop>
  );
};
