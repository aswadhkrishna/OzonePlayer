import React from 'react';
import { AbsoluteFill, interpolate, useCurrentFrame, useVideoConfig } from 'remotion';
import { CameraMotionBlur } from '@remotion/motion-blur';
import { AmbientDepthOrbs } from '../components/AmbientDepthOrbs';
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
  const { fps, width, height, durationInFrames } = useVideoConfig();
  const isPortrait = height > width;
  const t = frame / fps;

  const sceneStart = TIMELINE.conceptAd.scenes.pingPongPhone.start; // 11.4s
  const ev = TIMELINE.conceptAd.scenes.pingPongPhone.events;
  const flipAt = ev.beatASwitch - sceneStart; // 2.2s local (13.6s global)
  const morphClassicLocal = ev.morphClassic - sceneStart; // 3.35s local
  const morphKineticLocal = ev.morphKinetic - sceneStart; // 4.45s local

  // Continuous 20-frame (0.66s) 3D phone whip-swing across center (zero fade-to-black cut!)
  const flipP = interpolate(t, [flipAt - 0.1, flipAt + 0.56], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_IN_OUT_QUART,
  });

  // Gentle continuous dolly drift keeping the shot alive
  const dollyScale = interpolate(frame, [0, durationInFrames], [0.985, 1.04], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });

  // Phone sweeps physically RIGHT (+0.24w) -> LEFT (-0.24w) with dramatic yaw swing
  const phoneShiftX = isPortrait
    ? Math.sin(flipP * Math.PI) * 110
    : interpolate(flipP, [0, 1], [width * 0.235, -width * 0.235]);

  const phoneShiftY = isPortrait ? 132 : Math.sin(t * 2.0) * 8;
  const rotateY = interpolate(flipP, [0, 0.5, 1], [-16, 2, 18]);
  const rotateZ = interpolate(flipP, [0, 1], [3.2, -3.2]);
  const whipArc = Math.sin(flipP * Math.PI);
  const swapScale = 1 - whipArc * 0.12;
  const whipBlurPx = whipArc * 8.5;

  // Seamless cross-dissolve inside the phone during the whip-swing (no hard cut!)
  const lyricsMix = interpolate(flipP, [0.28, 0.72], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });

  // If individual real lyrics-01..10 clips exist, rapid-cut 3 crisp snippets during Beat B
  const availableClips = REAL_LYRICS_CANDIDATES.filter(
    (c) => ASSETS_MANIFEST.lyricsClips?.[c]?.type !== 'fallback',
  );
  let activeClip: LyricsClipSlot | undefined;
  if (lyricsMix > 0.05 && availableClips.length > 0) {
    const beatBElapsed = Math.max(0, t - flipAt);
    const snippetIdx = Math.min(2, Math.floor(beatBElapsed / 1.13));
    activeClip = availableClips[snippetIdx % availableClips.length];
  }

  // Beat A text sweeps smoothly left/out as whip-swing launches
  const beatAOut = interpolate(flipP, [0, 0.42], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_OUT_EXPO,
  });
  const beatAIn = interpolate(t, [0, 0.22], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_OUT_EXPO,
  });
  const beatAOpacity = beatAIn * (1 - beatAOut);

  // Beat B text sweeps smoothly in on the RIGHT as phone crosses center to LEFT
  const beatBIn = interpolate(flipP, [0.36, 0.92], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_OUT_EXPO,
  });

  const phoneW = isPortrait ? 450 : 382;
  const phoneH = isPortrait ? 920 : 795;

  return (
    <LimeOrbBackdrop
      preset="aeroplane"
      secondaryPreset="lyrics"
      mix={flipP}
      audioPulse={audioPulse}
    >
      <AmbientDepthOrbs
        palette="aeroplane"
        secondaryPalette="lyrics"
        mix={flipP}
        audioPulse={audioPulse}
      />
      <CameraMotionBlur shutterAngle={130} samples={6}>
        <AbsoluteFill
          style={{
            justifyContent: 'center',
            alignItems: 'center',
            perspective: 1750,
            transform: `scale(${dollyScale.toFixed(4)})`,
            zIndex: 2,
          }}
        >
          {/* Beat A Text (LEFT in 16:9, TOP in 9:16) — Warm Sunset Amber mood */}
          <div
            style={{
              position: 'absolute',
              ...(isPortrait
                ? { top: 140, left: 60, right: 60, display: 'flex', justifyContent: 'center' }
                : { left: 132, top: '50%', transform: `translateY(-50%) translateX(${(-beatAOut * 48).toFixed(1)}px)` }),
              opacity: beatAOpacity,
              filter: beatAOut > 0.12 ? `blur(${(beatAOut * 8).toFixed(1)}px)` : 'none',
              zIndex: 4,
              pointerEvents: 'none',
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
              line1Gradient="linear-gradient(92deg, #FFD97D 0%, #F5A623 58%, #E67635 100%)"
              badgeDotColor="#F5A623"
              badgeBorderColor="rgba(245, 166, 35, 0.48)"
            />
          </div>

          {/* Beat B Text (RIGHT in 16:9, TOP in 9:16) — true staggered per-letter blur-morph */}
          <div
            style={{
              position: 'absolute',
              ...(isPortrait
                ? { top: 132, left: 54, right: 54, display: 'flex', justifyContent: 'center' }
                : { right: 120, top: '50%', transform: `translateY(-50%) translateX(${((1 - beatBIn) * 48).toFixed(1)}px)` }),
              opacity: beatBIn,
              zIndex: 4,
              pointerEvents: 'none',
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
              line1Gradient="linear-gradient(92deg, #FFD97D 0%, #F5F1EB 48%, #B8F726 100%)"
              badgeDotColor="#FFD97D"
              badgeBorderColor="rgba(165, 178, 255, 0.44)"
            />
          </div>

          {/* Single Unified Hero Phone whipping RIGHT -> LEFT with smooth internal cross-dissolve */}
          <div
            style={{
              position: 'relative',
              width: phoneW,
              height: phoneH,
              transform: `translate3d(${phoneShiftX.toFixed(1)}px, ${phoneShiftY.toFixed(1)}px, 0) scale(${swapScale.toFixed(4)}) rotateY(${rotateY.toFixed(2)}deg) rotateZ(${rotateZ.toFixed(2)}deg)`,
              filter: whipBlurPx > 0.35 ? `blur(${whipBlurPx.toFixed(1)}px)` : 'none',
              transformStyle: 'preserve-3d',
              zIndex: 3,
            }}
          >
            {/* Now Playing (Aeroplane sunset glow) fading smoothly out mid-whip */}
            {lyricsMix < 0.995 ? (
              <div style={{ position: 'absolute', inset: 0, opacity: 1 - lyricsMix }}>
                <PhoneMediaFrame
                  slot="now-playing"
                  width={phoneW}
                  height={phoneH}
                  glowColor="rgba(245, 166, 35, 0.38)"
                  style={{
                    border: '1.5px solid rgba(245, 166, 35, 0.54)',
                  }}
                />
              </div>
            ) : null}

            {/* TTML Lyrics (Indigo-Amber aura) fading smoothly in mid-whip */}
            {lyricsMix > 0.005 ? (
              <div style={{ position: 'absolute', inset: 0, opacity: lyricsMix }}>
                <PhoneMediaFrame
                  slot="lyrics"
                  overrideClip={activeClip}
                  width={phoneW}
                  height={phoneH}
                  glowColor="rgba(94, 114, 235, 0.36)"
                  style={{
                    border: '1.5px solid rgba(165, 178, 255, 0.48)',
                  }}
                />
              </div>
            ) : null}
          </div>
        </AbsoluteFill>
      </CameraMotionBlur>
    </LimeOrbBackdrop>
  );
};
