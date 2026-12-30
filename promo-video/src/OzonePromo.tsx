import React from 'react';
import {
  AbsoluteFill,
  Audio,
  Sequence,
  interpolate,
  staticFile,
  useCurrentFrame,
  useVideoConfig,
} from 'remotion';
import { useAudioData, visualizeAudio } from '@remotion/media-utils';
import { FilmGrain } from './components/FilmGrain';
import { SearchHookScene } from './scenes/SearchHookScene';
import { DiscoveryWallScene } from './scenes/DiscoveryWallScene';
import { LanguageStackScene } from './scenes/LanguageStackScene';
import { PingPongPhoneScene } from './scenes/PingPongPhoneScene';
import { EnginePingPongScene } from './scenes/EnginePingPongScene';
import { WatermarkBadgesScene } from './scenes/WatermarkBadgesScene';
import { LogoBloomScene } from './scenes/LogoBloomScene';
import {
  ASSETS_MANIFEST,
  EASE_IN_OUT_QUART,
  PromoProps,
  TIMELINE,
  VIDEO_DURATION_SECONDS,
} from './theme';

type TransitionKind = 'none' | 'whipLeft' | 'zoomIn' | 'burstIn';

/** Edge-to-edge overlapping transition stage — guarantees ZERO fade-to-black frames! */
const WhipStage: React.FC<{
  enter: TransitionKind;
  exit: TransitionKind;
  leadInSec: number;
  tailOutSec: number;
  zIndex: number;
  children: React.ReactNode;
}> = ({ enter, exit, leadInSec, tailOutSec, zIndex, children }) => {
  const frame = useCurrentFrame();
  const { fps, width, durationInFrames } = useVideoConfig();
  const totalSec = durationInFrames / fps;
  const t = frame / fps;

  let tx = 0;
  let scale = 1;
  let blur = 0;
  let opacity = 1;

  // Incoming transition across [0, leadInSec * 2]
  if (enter === 'whipLeft' && leadInSec > 0) {
    const enterSpan = leadInSec * 2;
    if (t < enterSpan) {
      const p = interpolate(t, [0, enterSpan], [0, 1], {
        extrapolateLeft: 'clamp',
        extrapolateRight: 'clamp',
        easing: EASE_IN_OUT_QUART,
      });
      tx += (1 - p) * width;
      blur = Math.max(blur, Math.sin(p * Math.PI) * 18);
    }
  } else if (enter === 'zoomIn' && leadInSec > 0) {
    const enterSpan = leadInSec * 2;
    if (t < enterSpan) {
      const p = interpolate(t, [0, enterSpan], [0, 1], {
        extrapolateLeft: 'clamp',
        extrapolateRight: 'clamp',
        easing: EASE_IN_OUT_QUART,
      });
      scale *= 0.86 + p * 0.14;
      opacity = Math.min(1, 0.35 + p * 0.65);
    }
  } else if (enter === 'burstIn' && leadInSec > 0) {
    // Logo scene sits cleanly underneath Watermark exit push at full vibrancy
    opacity = 1;
  }

  // Outgoing transition across [totalSec - tailOutSec * 2, totalSec]
  if (exit === 'whipLeft' && tailOutSec > 0) {
    const exitStart = totalSec - tailOutSec * 2;
    if (t > exitStart) {
      const p = interpolate(t, [exitStart, totalSec], [0, 1], {
        extrapolateLeft: 'clamp',
        extrapolateRight: 'clamp',
        easing: EASE_IN_OUT_QUART,
      });
      tx -= p * width;
      blur = Math.max(blur, Math.sin(p * Math.PI) * 18);
    }
  } else if (exit === 'zoomIn' && tailOutSec > 0) {
    const exitStart = totalSec - tailOutSec * 2;
    if (t > exitStart) {
      const p = interpolate(t, [exitStart, totalSec], [0, 1], {
        extrapolateLeft: 'clamp',
        extrapolateRight: 'clamp',
        easing: EASE_IN_OUT_QUART,
      });
      scale *= 1 + p * 0.62;
      blur = Math.max(blur, p * 14);
      opacity = 1 - interpolate(p, [0.3, 1.0], [0, 1], {
        extrapolateLeft: 'clamp',
        extrapolateRight: 'clamp',
      });
    }
  }

  return (
    <AbsoluteFill
      style={{
        zIndex,
        opacity,
        transform: `translate3d(${tx.toFixed(1)}px, 0, 0) scale(${scale.toFixed(4)})`,
        filter: blur > 0.4 ? `blur(${blur.toFixed(1)}px)` : 'none',
        overflow: 'hidden',
      }}
    >
      {children}
    </AbsoluteFill>
  );
};

const ConceptTimeline: React.FC<{ audioPulse: number }> = ({ audioPulse }) => {
  const { fps } = useVideoConfig();
  const s = TIMELINE.conceptAd.scenes;
  const H = (TIMELINE.conceptAd.whipOverlapSec ?? 0.4) / 2; // 0.20s half-overlap (12f @ 30fps total whip)
  const toFrames = (sec: number) => Math.max(0, Math.round(sec * fps));

  return (
    <AbsoluteFill style={{ backgroundColor: '#050903' }}>
      {/* Scene 1: 0.0–4.0s (zooms straight through into Scene 2 over 3.6–4.2s) */}
      <Sequence from={toFrames(s.searchHook.start)} durationInFrames={toFrames(s.searchHook.duration + H)}>
        <WhipStage enter="none" exit="none" leadInSec={0} tailOutSec={H} zIndex={2}>
          <SearchHookScene audioPulse={audioPulse} />
        </WhipStage>
      </Sequence>

      {/* Scene 2: 4.0–7.2s — FRAMELESS 3D Tilted Cover Wall (whips left into Scene 3!) */}
      <Sequence from={toFrames(s.discoveryWall.start - H)} durationInFrames={toFrames(s.discoveryWall.duration + H * 2)}>
        <WhipStage enter="zoomIn" exit="whipLeft" leadInSec={H} tailOutSec={H} zIndex={1}>
          <DiscoveryWallScene audioPulse={audioPulse} leadInSec={H} />
        </WhipStage>
      </Sequence>

      {/* Scene 3: 7.2–11.0s — Oversized Fanned Cards + ML Click */}
      <Sequence from={toFrames(s.languageStack.start - H)} durationInFrames={toFrames(s.languageStack.duration + H * 2)}>
        <WhipStage enter="whipLeft" exit="whipLeft" leadInSec={H} tailOutSec={H} zIndex={2}>
          <LanguageStackScene audioPulse={audioPulse} leadInSec={H} />
        </WhipStage>
      </Sequence>

      {/* Scene 4: 11.0–16.6s — Massive 860px Phone Continuous Ping-Pong Whip-Swing */}
      <Sequence from={toFrames(s.pingPongPhone.start - H)} durationInFrames={toFrames(s.pingPongPhone.duration + H * 2)}>
        <WhipStage enter="whipLeft" exit="whipLeft" leadInSec={H} tailOutSec={H} zIndex={3}>
          <PingPongPhoneScene audioPulse={audioPulse} leadInSec={H} />
        </WhipStage>
      </Sequence>

      {/* Scene 5: 16.6–20.6s — Bold Split Showcase DUAL PLAY -> TOGETHER */}
      <Sequence from={toFrames(s.enginePingPong.start - H)} durationInFrames={toFrames(s.enginePingPong.duration + H * 2)}>
        <WhipStage enter="whipLeft" exit="whipLeft" leadInSec={H} tailOutSec={H} zIndex={4}>
          <EnginePingPongScene audioPulse={audioPulse} leadInSec={H} />
        </WhipStage>
      </Sequence>

      {/* Scene 6: 20.6–23.6s — Giant Scrolling Hollow LOSSLESS/DOWNLOAD + Luminous Circles */}
      <Sequence from={toFrames(s.watermarkBadges.start - H)} durationInFrames={toFrames(s.watermarkBadges.duration + H * 2)}>
        <WhipStage enter="whipLeft" exit="zoomIn" leadInSec={H} tailOutSec={H} zIndex={6}>
          <WatermarkBadgesScene audioPulse={audioPulse} leadInSec={H} />
        </WhipStage>
      </Sequence>

      {/* Scene 7: 23.6–28.0s — HUGE 240px Spinning Glossy Logo Burst Finale */}
      <Sequence from={toFrames(s.logoBloom.start - H)} durationInFrames={toFrames(s.logoBloom.duration + H)}>
        <WhipStage enter="burstIn" exit="none" leadInSec={H} tailOutSec={0} zIndex={5}>
          <LogoBloomScene audioPulse={audioPulse} leadInSec={H} />
        </WhipStage>
      </Sequence>

      {/* Crisp SFX + Clean Deep Procedural Bed (or SFX-only when user provides bgm.mp3) */}
      {ASSETS_MANIFEST.hasConceptSfx && ASSETS_MANIFEST.conceptSfxSrc ? (
        <Audio src={staticFile(ASSETS_MANIFEST.conceptSfxSrc)} volume={0.96} />
      ) : null}

      {/* Anti-banding 2.8% film grain overlay */}
      <FilmGrain opacity={0.028} />
    </AbsoluteFill>
  );
};

// Isolated component so media-utils audio hooks are ONLY called when bgm.* exists
const BgmReactiveTimeline: React.FC<{ bgmSrc: string }> = ({ bgmSrc }) => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();
  const src = staticFile(bgmSrc);
  const audioData = useAudioData(src);

  const totalFrames = VIDEO_DURATION_SECONDS * fps;
  const fadeInFrames = Math.round(0.4 * fps);
  const fadeOutFrames = Math.round(1.6 * fps);

  const bgmVolume = (f: number) =>
    interpolate(
      f,
      [0, fadeInFrames, totalFrames - fadeOutFrames, totalFrames],
      [0, 0.36, 0.36, 0],
      { extrapolateLeft: 'clamp', extrapolateRight: 'clamp' },
    );

  let audioPulse = 0;
  if (audioData) {
    const spectrum = visualizeAudio({
      fps,
      frame,
      audioData,
      numberOfSamples: 16,
    });
    const bass = (spectrum[0] + spectrum[1] + spectrum[2] + spectrum[3]) / 4;
    audioPulse = Math.min(1, bass * 2.2);
  }

  return (
    <>
      <Audio src={src} volume={bgmVolume} />
      <ConceptTimeline audioPulse={audioPulse} />
    </>
  );
};

export const OzonePromo: React.FC<PromoProps> = () => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();

  if (ASSETS_MANIFEST.hasBgm && ASSETS_MANIFEST.bgmSrc) {
    return <BgmReactiveTimeline bgmSrc={ASSETS_MANIFEST.bgmSrc} />;
  }

  // Exact 120 BPM rhythmic beat pulse synced to the deep sub-808 groove
  const beatPhase = ((frame / fps) * (120 / 60)) % 1;
  const syntheticPulse = Math.pow(Math.max(0, 1 - beatPhase * 2.8), 2) * 0.72;

  return <ConceptTimeline audioPulse={syntheticPulse} />;
};
