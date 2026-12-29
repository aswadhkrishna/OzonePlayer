import React from 'react';
import { AbsoluteFill, interpolate, spring, useCurrentFrame, useVideoConfig } from 'remotion';
import { CameraMotionBlur } from '@remotion/motion-blur';
import { EditorialText } from '../components/EditorialText';
import { PhoneMediaFrame } from '../components/PhoneMediaFrame';
import { COLORS, EASE_OUT_EXPO, SPRING_SILKY } from '../theme';

export const LyricsScene: React.FC<{ audioPulse: number }> = ({ audioPulse }) => {
  const frame = useCurrentFrame();
  const { fps, width, height, durationInFrames } = useVideoConfig();
  const isPortrait = height > width;
  const s = fps / 60;

  const punchIn = interpolate(frame, [0, Math.round(36 * s)], [0.88, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_OUT_EXPO,
  });

  const leftEnter = spring({
    frame: frame - Math.round(4 * s),
    fps,
    config: SPRING_SILKY,
  });

  const rightEnter = spring({
    frame: frame - Math.round(12 * s),
    fps,
    config: SPRING_SILKY,
  });

  const driftY = interpolate(frame, [0, durationInFrames], [10, -14], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });

  return (
    <CameraMotionBlur shutterAngle={130} samples={6}>
      <AbsoluteFill
        style={{
          background: `radial-gradient(circle at ${isPortrait ? '50% 60%' : '36% 52%'}, rgba(245,165,74,${(0.24 + audioPulse * 0.1).toFixed(3)}) 0%, rgba(20,16,12,0.92) 48%, ${COLORS.obsidian} 82%)`,
          display: 'flex',
          flexDirection: isPortrait ? 'column' : 'row',
          alignItems: 'center',
          justifyContent: isPortrait ? 'center' : 'space-between',
          gap: isPortrait ? 56 : 70,
          padding: isPortrait ? '100px 60px' : '0 120px',
          transform: `scale(${punchIn})`,
        }}
      >
        {isPortrait ? (
          <EditorialText
            eyebrow="KINETIC LYRICS"
            headline="Every word, on beat."
            subline="TTML Millisecond Sync · Word Highlight"
            align="center"
            delayFrames={4}
            headlineSize={74}
            maxWidth={860}
          />
        ) : null}

        {/* Dual depth-of-field devices */}
        <div
          style={{
            position: 'relative',
            width: isPortrait ? 780 : 760,
            height: isPortrait ? 1040 : 860,
            perspective: 1500,
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
          }}
        >
          {/* Back/left Now Playing device */}
          <div
            style={{
              position: 'absolute',
              left: isPortrait ? 20 : 10,
              top: isPortrait ? 50 : 60,
              transform: `translateY(${(1 - leftEnter) * 50 + driftY * 0.6}px) rotateY(14deg) rotateZ(-5deg) scale(0.92)`,
              opacity: leftEnter * 0.82,
              filter: 'brightness(0.84)',
              zIndex: 1,
            }}
          >
            <PhoneMediaFrame
              slot="now-playing"
              width={isPortrait ? 400 : 350}
              height={isPortrait ? 840 : 730}
              glowColor="rgba(245, 165, 74, 0.28)"
            />
          </div>

          {/* Front/right hero-sharp Lyrics device */}
          <div
            style={{
              position: 'absolute',
              right: isPortrait ? 20 : 24,
              bottom: isPortrait ? 30 : 36,
              transform: `translateY(${(1 - rightEnter) * 70 - driftY * 0.5}px) rotateY(-8deg) rotateZ(2deg)`,
              opacity: rightEnter,
              zIndex: 2,
            }}
          >
            <PhoneMediaFrame
              slot="lyrics"
              width={isPortrait ? 430 : 372}
              height={isPortrait ? 900 : 780}
              accent
              glowColor="rgba(200, 255, 61, 0.22)"
            />
          </div>
        </div>

        {!isPortrait ? (
          <div style={{ flex: 1 }}>
            <EditorialText
              eyebrow="KINETIC LYRICS"
              headline="Every word, on beat."
              subline="TTML Millisecond Sync · TypeGarden · Word Highlight"
              align="left"
              delayFrames={10}
              headlineSize={78}
              maxWidth={560}
            />
          </div>
        ) : null}
      </AbsoluteFill>
    </CameraMotionBlur>
  );
};
