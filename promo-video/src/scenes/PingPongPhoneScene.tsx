import React from 'react';
import { AbsoluteFill, Sequence, interpolate, useCurrentFrame, useVideoConfig } from 'remotion';
import { CameraMotionBlur } from '@remotion/motion-blur';
import { BlindvfxBackdrop } from '../components/BlindvfxBackdrop';
import { PhoneMediaFrame } from '../components/PhoneMediaFrame';
import { TwoLineHeadline } from '../components/TwoLineHeadline';
import {
  ASSETS_MANIFEST,
  EASE_IN_OUT_QUART,
  EASE_OUT_EXPO,
  LyricsClipSlot,
  TIMELINE,
} from '../theme';

// Ordered real lyrics clips cycling across ON BEAT -> CLASSIC -> KINETIC
const LYRICS_ORDER: LyricsClipSlot[] = [
  'lyrics-01',
  'lyrics-02',
  'lyrics-03',
  'lyrics-04',
  'lyrics-05',
  'lyrics-06',
  'lyrics-07',
  'lyrics-08',
  'lyrics-09',
  'lyrics-10',
];

const CROSSFADE_SEC = 0.09; // crisp ~5-frame @ 60fps overlap -> zero black flash!

export const PingPongPhoneScene: React.FC<{ audioPulse: number; leadInSec?: number }> = ({
  audioPulse,
  leadInSec = 0,
}) => {
  const frame = useCurrentFrame();
  const { fps, width, height, durationInFrames } = useVideoConfig();
  const isPortrait = height > width;
  const t = frame / fps - leadInSec;

  const sceneStart = TIMELINE.conceptAd.scenes.pingPongPhone.start;
  const sceneDur = TIMELINE.conceptAd.scenes.pingPongPhone.duration; // 5.6s
  const ev = TIMELINE.conceptAd.scenes.pingPongPhone.events;
  const flipAt = ev.beatASwitch - sceneStart; // 2.3s local
  const morphClassicLocal = ev.morphClassic - sceneStart; // 3.55s local
  const morphKineticLocal = ev.morphKinetic - sceneStart; // 4.55s local

  // Continuous 16-frame (0.55s) ping-pong whip-swing RIGHT -> LEFT (ZERO CUT / ZERO BLACK!)
  const flipP = interpolate(t, [flipAt, flipAt + 0.55], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_IN_OUT_QUART,
  });

  const phoneW = isPortrait ? 520 : 416;
  const phoneH = isPortrait ? 1040 : 860;

  const phoneX = isPortrait
    ? Math.sin(flipP * Math.PI) * 140
    : interpolate(flipP, [0, 1], [360, -360]);
  const phoneY = isPortrait ? 165 : Math.sin(t * 1.9) * 8;
  const rotateY = interpolate(flipP, [0, 0.5, 1], [-22, 0, 24]);
  const rotateZ = interpolate(flipP, [0, 1], [3, -3]);
  const whipArc = Math.sin(flipP * Math.PI);
  const whipScale = 1 - whipArc * 0.1;
  const whipBlurPx = whipArc * 10;

  // Seamless screen cross-dissolve during whip midpoint
  const lyricsMix = interpolate(flipP, [0.28, 0.72], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });

  // Collect all real available lyrics clips (all 6: lyrics-01..lyrics-06!)
  const availableClips = LYRICS_ORDER.filter(
    (c) => ASSETS_MANIFEST.lyricsClips?.[c]?.type !== 'fallback',
  );

  // Beat windows synced tightly to ON BEAT (2.30–3.55s), CLASSIC (3.55–4.55s), KINETIC (4.55–5.60s)
  const beatSpanStart = flipAt + 0.12;
  const beatSpanEnd = sceneDur + 0.08;
  const clipCount = availableClips.length;
  const perClipDur = clipCount > 0 ? (beatSpanEnd - beatSpanStart) / clipCount : 1;

  // Part A headline exits left rapidly as whip starts
  const beatAOut = interpolate(flipP, [0, 0.42], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_OUT_EXPO,
  });
  // Part B headline enters right as phone arrives left
  const beatBIn = interpolate(flipP, [0.36, 0.9], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_OUT_EXPO,
  });

  const toFrames = (sec: number) => Math.max(0, Math.round(sec * fps));

  return (
    <BlindvfxBackdrop
      theme="amberGlow"
      secondaryTheme="indigoLyrics"
      mix={flipP}
      audioPulse={audioPulse}
    >
      <CameraMotionBlur shutterAngle={128} samples={5}>
        <AbsoluteFill
          style={{
            justifyContent: 'center',
            alignItems: 'center',
            perspective: 1450,
          }}
        >
          {/* Part A Headline (LEFT): HUGE "Feel every / GLOW" */}
          <div
            style={{
              position: 'absolute',
              ...(isPortrait
                ? { top: 120, left: 50, right: 50, display: 'flex', justifyContent: 'center' }
                : { left: 108, top: '50%', transform: `translateY(-50%) translateX(${(-beatAOut * 64).toFixed(1)}px)` }),
              opacity: 1 - beatAOut,
              filter: beatAOut > 0.12 ? `blur(${(beatAOut * 10).toFixed(1)}px)` : 'none',
              zIndex: 5,
              pointerEvents: 'none',
            }}
          >
            <TwoLineHeadline
              line1="Feel every"
              line2="GLOW"
              align={isPortrait ? 'center' : 'left'}
              timeSec={t}
              delaySec={0.04}
              line1Gradient="linear-gradient(92deg, #FFE08A 0%, #F5A623 58%, #E67635 100%)"
              maxWidth={820}
            />
          </div>

          {/* Part B Headline (RIGHT): HUGE "Every word," + ON BEAT -> CLASSIC -> KINETIC */}
          <div
            style={{
              position: 'absolute',
              ...(isPortrait
                ? { top: 118, left: 48, right: 48, display: 'flex', justifyContent: 'center' }
                : { right: 98, top: '50%', transform: `translateY(-50%) translateX(${((1 - beatBIn) * 64).toFixed(1)}px)` }),
              opacity: beatBIn,
              zIndex: 5,
              pointerEvents: 'none',
            }}
          >
            <TwoLineHeadline
              line1="Every word,"
              morphWords={[
                { text: 'ON BEAT', atSec: flipAt + 0.18 },
                { text: 'CLASSIC', atSec: morphClassicLocal },
                { text: 'KINETIC', atSec: morphKineticLocal },
              ]}
              align={isPortrait ? 'center' : 'left'}
              timeSec={t}
              delaySec={flipAt + 0.12}
              line1Color="#C8FF3D"
              maxWidth={840}
            />
          </div>

          {/* Single MASSIVE 860px-tall 3D Phone Whip-Swinging RIGHT -> LEFT */}
          <div
            style={{
              position: 'relative',
              width: phoneW,
              height: phoneH,
              transform: `translate3d(${phoneX.toFixed(1)}px, ${phoneY.toFixed(1)}px, 0) scale(${whipScale.toFixed(4)}) rotateY(${rotateY.toFixed(2)}deg) rotateZ(${rotateZ.toFixed(2)}deg)`,
              filter: whipBlurPx > 0.3 ? `blur(${whipBlurPx.toFixed(1)}px)` : 'none',
              transformStyle: 'preserve-3d',
              zIndex: 3,
            }}
          >
            {/* Scene 4A: Real now-playing.mp4 with exact Android 4.4% top / 2.5% bottom crop */}
            {lyricsMix < 0.995 ? (
              <div style={{ position: 'absolute', inset: 0, opacity: 1 - lyricsMix }}>
                <PhoneMediaFrame
                  slot="now-playing"
                  width={phoneW}
                  height={phoneH}
                  glowColor="rgba(245, 166, 35, 0.42)"
                  cropTopPct={0.044}
                  cropBottomPct={0.025}
                  style={{
                    border: '2px solid rgba(255, 206, 108, 0.56)',
                  }}
                />
              </div>
            ) : null}

            {/* Scene 4B: Seamless overlapping crossfade across ALL 6 real clips (lyrics-01..06.mp4) */}
            {lyricsMix > 0.005 ? (
              <div style={{ position: 'absolute', inset: 0, opacity: lyricsMix }}>
                {clipCount > 0 ? (
                  availableClips.map((clip, idx) => {
                    const segStart = idx === 0 ? flipAt - 0.1 : beatSpanStart + idx * perClipDur - CROSSFADE_SEC;
                    const segEnd =
                      idx === clipCount - 1
                        ? sceneDur + leadInSec
                        : beatSpanStart + (idx + 1) * perClipDur + CROSSFADE_SEC;
                    const absStart = Math.max(0, leadInSec + segStart);
                    const absDur = Math.max(4, Math.min(durationInFrames - toFrames(absStart), toFrames(segEnd - segStart)));
                    const localStart = beatSpanStart + idx * perClipDur;
                    const localEnd = beatSpanStart + (idx + 1) * perClipDur;

                    const fadeIn =
                      idx === 0
                        ? 1
                        : interpolate(t, [localStart - CROSSFADE_SEC, localStart + CROSSFADE_SEC * 0.4], [0, 1], {
                            extrapolateLeft: 'clamp',
                            extrapolateRight: 'clamp',
                          });
                    const fadeOut =
                      idx === clipCount - 1
                        ? 1
                        : interpolate(t, [localEnd - CROSSFADE_SEC * 0.4, localEnd + CROSSFADE_SEC], [1, 0], {
                            extrapolateLeft: 'clamp',
                            extrapolateRight: 'clamp',
                          });
                    const clipOpacity = fadeIn * fadeOut;

                    if (absDur <= 0) return null;
                    return (
                      <Sequence key={clip} from={toFrames(absStart)} durationInFrames={absDur} layout="none">
                        <div style={{ position: 'absolute', inset: 0, opacity: clipOpacity }}>
                          <PhoneMediaFrame
                            slot="lyrics"
                            overrideClip={clip}
                            width={phoneW}
                            height={phoneH}
                            glowColor="rgba(102, 118, 245, 0.42)"
                            cropTopPct={0.044}
                            cropBottomPct={0.025}
                            startFromSec={0.25}
                            style={{
                              border: '2px solid rgba(200, 255, 61, 0.52)',
                            }}
                          />
                        </div>
                      </Sequence>
                    );
                  })
                ) : (
                  <PhoneMediaFrame
                    slot="lyrics"
                    width={phoneW}
                    height={phoneH}
                    glowColor="rgba(102, 118, 245, 0.42)"
                    cropTopPct={0.044}
                    cropBottomPct={0.025}
                    style={{
                      border: '2px solid rgba(200, 255, 61, 0.52)',
                    }}
                  />
                )}
              </div>
            ) : null}
          </div>
        </AbsoluteFill>
      </CameraMotionBlur>
    </BlindvfxBackdrop>
  );
};
