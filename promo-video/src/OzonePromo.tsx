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
  COLORS,
  PromoProps,
  TIMELINE,
  VIDEO_DURATION_SECONDS,
} from './theme';

const ConceptTimeline: React.FC<{ audioPulse: number }> = ({ audioPulse }) => {
  const { fps } = useVideoConfig();
  const s = TIMELINE.conceptAd.scenes;
  const toFrames = (sec: number) => Math.round(sec * fps);

  return (
    <AbsoluteFill style={{ backgroundColor: COLORS.obsidian }}>
      {/* Scene 1: 0.0s – 4.2s — Glass Search Pill + Cursor Click Hook */}
      <Sequence
        from={toFrames(s.searchHook.start)}
        durationInFrames={toFrames(s.searchHook.duration)}
      >
        <SearchHookScene audioPulse={audioPulse} />
      </Sequence>

      {/* Scene 2: 4.2s – 7.4s — Tilted Album Discovery Wall */}
      <Sequence
        from={toFrames(s.discoveryWall.start)}
        durationInFrames={toFrames(s.discoveryWall.duration)}
      >
        <DiscoveryWallScene audioPulse={audioPulse} />
      </Sequence>

      {/* Scene 3: 7.4s – 11.4s — Stacked Floating Cards + Cursor Click */}
      <Sequence
        from={toFrames(s.languageStack.start)}
        durationInFrames={toFrames(s.languageStack.duration)}
      >
        <LanguageStackScene audioPulse={audioPulse} />
      </Sequence>

      {/* Scene 4: 11.4s – 17.0s — Ping-Pong 3D Phone Swap + Kinetic Word Morph */}
      <Sequence
        from={toFrames(s.pingPongPhone.start)}
        durationInFrames={toFrames(s.pingPongPhone.duration)}
      >
        <PingPongPhoneScene audioPulse={audioPulse} />
      </Sequence>

      {/* Scene 5: 17.0s – 21.0s — Ozone Engine Ping-Pong Beat */}
      <Sequence
        from={toFrames(s.enginePingPong.start)}
        durationInFrames={toFrames(s.enginePingPong.duration)}
      >
        <EnginePingPongScene audioPulse={audioPulse} />
      </Sequence>

      {/* Scene 6: 21.0s – 24.0s — Giant Outlined Watermark + Floating Badges */}
      <Sequence
        from={toFrames(s.watermarkBadges.start)}
        durationInFrames={toFrames(s.watermarkBadges.duration)}
      >
        <WatermarkBadgesScene audioPulse={audioPulse} />
      </Sequence>

      {/* Scene 7: 24.0s – 28.0s — Glowing Real Logo Bloom Finale */}
      <Sequence
        from={toFrames(s.logoBloom.start)}
        durationInFrames={toFrames(s.logoBloom.duration)}
      >
        <LogoBloomScene audioPulse={audioPulse} />
      </Sequence>

      {/* Procedural frame-synced SFX bed */}
      {ASSETS_MANIFEST.hasConceptSfx && ASSETS_MANIFEST.conceptSfxSrc ? (
        <Audio src={staticFile(ASSETS_MANIFEST.conceptSfxSrc)} volume={0.94} />
      ) : null}

      {/* Anti-banding 3% film grain overlay */}
      <FilmGrain opacity={0.03} />
    </AbsoluteFill>
  );
};

// Isolated component so media-utils audio hooks are ONLY called when bgm.mp3 exists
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
      [0, 0.34, 0.34, 0],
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

  // Rhythmic pulse fallback (exact 120 BPM) synced to the procedural dark R&B / chill-trap groove
  const beatPhase = ((frame / fps) * (120 / 60)) % 1;
  const syntheticPulse = Math.pow(Math.max(0, 1 - beatPhase * 2.8), 2) * 0.72;

  return <ConceptTimeline audioPulse={syntheticPulse} />;
};
