import React from 'react';
import { AbsoluteFill, interpolate, useCurrentFrame, useVideoConfig } from 'remotion';
import { CameraMotionBlur } from '@remotion/motion-blur';
import { LimeOrbBackdrop } from '../components/LimeOrbBackdrop';
import { PhoneMediaFrame } from '../components/PhoneMediaFrame';
import { TwoLineHeadline } from '../components/TwoLineHeadline';
import {
  ASSETS_MANIFEST,
  EASE_IN_OUT_QUART,
  EASE_OUT_EXPO,
  LyricsClipSlot,
  TIMELINE,
} from '../theme';

const REAL_LYRICS_CANDIDATES: LyricsClipSlot[] = [
  'lyrics-01',
  'lyrics-02',
  'lyrics-05',
  'lyrics-06',
  'lyrics-08',
  'lyrics-10',
  'lyrics-03',
  'lyrics-04',
  'lyrics-07',
  'lyrics-09',
];

export const PingPongPhoneScene: React.FC<{ audioPulse: number }> = ({ audioPulse }) => {
  const frame = useCurrentFrame();
  const { fps, width, height } = useVideoConfig();
  const isPortrait = height > width;
  const t = frame / fps;

  const sceneStart = TIMELINE.conceptAd.scenes.pingPongPhone.start; // 11.4s
  const ev = TIMELINE.conceptAd.scenes.pingPongPhone.events;
  const flipAt = ev.beatASwitch - sceneStart; // 2.2s local (13.6s global)
  const morphClassicLocal = ev.morphClassic - sceneStart; // 3.35s local
  const morphKineticLocal = ev.morphKinetic - sceneStart; // 4.45s local

  // Horizontal ping-pong sweep progress (0 = Beat A phone RIGHT, 1 = Beat B phone LEFT)
  const flipP = interpolate(t, [flipAt - 0.14, flipAt + 0.38], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_IN_OUT_QUART,
  });

  // Dramatic 3D yaw flip mid-swap so phone physically swings across
  const phoneShiftX = isPortrait
    ? Math.sin(flipP * Math.PI) * 90
    : interpolate(flipP, [0, 1], [width * 0.23, -width * 0.23]);

  const phoneShiftY = isPortrait ? 130 : 0;
  const rotateY = interpolate(flipP, [0, 0.5, 1], [-14, 0, 14]);
  const rotateZ = interpolate(flipP, [0, 1], [3, -3]);
  const swapScale = 1 - Math.sin(flipP * Math.PI) * 0.14;

  const showLyricsSide = flipP >= 0.5;

  // If individual real lyrics-01..10 clips exist, rapid-cut 3 crisp snippets during Beat B
  const availableClips = REAL_LYRICS_CANDIDATES.filter(
    (c) => ASSETS_MANIFEST.lyricsClips?.[c]?.type !== 'fallback',
  );
  let activeClip: LyricsClipSlot | undefined;
  if (showLyricsSide && availableClips.length > 0) {
    const beatBElapsed = Math.max(0, t - flipAt);
    const snippetIdx = Math.min(2, Math.floor(beatBElapsed / 1.13));
    activeClip = availableClips[snippetIdx % availableClips.length];
  }

  // Beat A text fades quickly right before flip
  const beatAOpacity = interpolate(t, [0, 0.18, flipAt - 0.22, flipAt + 0.04], [0, 1, 1, 0], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_OUT_EXPO,
  });

  // Beat B text enters cleanly after flip crosses midpoint
  const beatBOpacity = interpolate(t, [flipAt - 0.02, flipAt + 0.22], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_OUT_EXPO,
  });

  const phoneW = isPortrait ? 450 : 382;
  const phoneH = isPortrait ? 920 : 795;

  return (
    <LimeOrbBackdrop preset="pingpong" audioPulse={audioPulse}>
      <CameraMotionBlur shutterAngle={120} samples={5}>
        <AbsoluteFill
          style={{
            justifyContent: 'center',
            alignItems: 'center',
            perspective: 1700,
          }}
        >
          {/* Beat A Text (LEFT in 16:9, TOP in 9:16) */}
          <div
            style={{
              position: 'absolute',
              ...(isPortrait
                ? { top: 140, left: 60, right: 60, display: 'flex', justifyContent: 'center' }
                : { left: 132, top: '50%', transform: 'translateY(-50%)' }),
              opacity: beatAOpacity,
              zIndex: 4,
            }}
          >
            <TwoLineHeadline
              line1="Feel every"
              line2="GLOW"
              badge="Living Artwork Aura · 24-bit"
              align={isPortrait ? 'center' : 'left'}
              delaySec={0.05}
              line1Size={isPortrait ? 56 : 58}
              line2Size={isPortrait ? 96 : 108}
            />
          </div>

          {/* Beat B Text (RIGHT in 16:9, TOP in 9:16) with per-letter vertical morph */}
          <div
            style={{
              position: 'absolute',
              ...(isPortrait
                ? { top: 132, left: 54, right: 54, display: 'flex', justifyContent: 'center' }
                : { right: 120, top: '50%', transform: 'translateY(-50%)' }),
              opacity: beatBOpacity,
              zIndex: 4,
            }}
          >
            <TwoLineHeadline
              line1="Every word,"
              morphWords={[
                { text: 'ON BEAT', atSec: flipAt },
                { text: 'CLASSIC', atSec: morphClassicLocal },
                { text: 'KINETIC', atSec: morphKineticLocal },
              ]}
              badge="1 Classic + 9 Kinetic · TTML Sync"
              align={isPortrait ? 'center' : 'left'}
              delaySec={flipAt}
              line1Size={isPortrait ? 56 : 58}
              line2Size={isPortrait ? 92 : 98}
              maxWidth={isPortrait ? 940 : 680}
            />
          </div>

          {/* Single Hero Phone that Ping-Pong Swaps Side & Content */}
          <div
            style={{
              transform: `translate3d(${phoneShiftX.toFixed(1)}px, ${phoneShiftY}px, 0) scale(${swapScale.toFixed(4)})`,
              zIndex: 3,
            }}
          >
            <PhoneMediaFrame
              slot={showLyricsSide ? 'lyrics' : 'now-playing'}
              overrideClip={activeClip}
              width={phoneW}
              height={phoneH}
              accent
              glowColor={
                showLyricsSide
                  ? 'rgba(152, 244, 70, 0.34)'
                  : 'rgba(203, 254, 150, 0.28)'
              }
              style={{
                transform: `rotateY(${rotateY.toFixed(2)}deg) rotateZ(${rotateZ.toFixed(2)}deg)`,
              }}
            />
          </div>
        </AbsoluteFill>
      </CameraMotionBlur>
    </LimeOrbBackdrop>
  );
};
