import React from 'react';
import { AbsoluteFill, Audio, staticFile, useCurrentFrame, useVideoConfig } from 'remotion';
import { TransitionSeries, linearTiming } from '@remotion/transitions';
import { fade } from '@remotion/transitions/fade';
import { slide } from '@remotion/transitions/slide';
import { useAudioData, visualizeAudio } from '@remotion/media-utils';
import { FilmGrain } from './components/FilmGrain';
import { HookScene } from './scenes/HookScene';
import { OnboardingScene } from './scenes/OnboardingScene';
import { LyricsScene } from './scenes/LyricsScene';
import { LanguageSwitchScene } from './scenes/LanguageSwitchScene';
import { AudioPowerScene } from './scenes/AudioPowerScene';
import { FinaleScene } from './scenes/FinaleScene';
import {
  ASSETS_MANIFEST,
  COLORS,
  PromoProps,
  SCENE_DURATIONS_SEC,
  TRANSITION_SECONDS,
} from './theme';

const Timeline: React.FC<{ audioPulse: number }> = ({ audioPulse }) => {
  const { fps } = useVideoConfig();
  const toFrames = (sec: number) => Math.round(sec * fps);
  const transitionFrames = toFrames(TRANSITION_SECONDS);

  return (
    <AbsoluteFill style={{ backgroundColor: COLORS.obsidian }}>
      <TransitionSeries>
        <TransitionSeries.Sequence durationInFrames={toFrames(SCENE_DURATIONS_SEC.hook)}>
          <HookScene audioPulse={audioPulse} />
        </TransitionSeries.Sequence>

        <TransitionSeries.Transition
          presentation={fade()}
          timing={linearTiming({ durationInFrames: transitionFrames })}
        />

        <TransitionSeries.Sequence durationInFrames={toFrames(SCENE_DURATIONS_SEC.onboarding)}>
          <OnboardingScene audioPulse={audioPulse} />
        </TransitionSeries.Sequence>

        <TransitionSeries.Transition
          presentation={slide({ direction: 'from-right' })}
          timing={linearTiming({ durationInFrames: transitionFrames })}
        />

        <TransitionSeries.Sequence durationInFrames={toFrames(SCENE_DURATIONS_SEC.lyrics)}>
          <LyricsScene audioPulse={audioPulse} />
        </TransitionSeries.Sequence>

        <TransitionSeries.Transition
          presentation={fade()}
          timing={linearTiming({ durationInFrames: transitionFrames })}
        />

        <TransitionSeries.Sequence durationInFrames={toFrames(SCENE_DURATIONS_SEC.languageSwitch)}>
          <LanguageSwitchScene audioPulse={audioPulse} />
        </TransitionSeries.Sequence>

        <TransitionSeries.Transition
          presentation={slide({ direction: 'from-bottom' })}
          timing={linearTiming({ durationInFrames: transitionFrames })}
        />

        <TransitionSeries.Sequence durationInFrames={toFrames(SCENE_DURATIONS_SEC.audioPower)}>
          <AudioPowerScene audioPulse={audioPulse} />
        </TransitionSeries.Sequence>

        <TransitionSeries.Transition
          presentation={fade()}
          timing={linearTiming({ durationInFrames: transitionFrames })}
        />

        <TransitionSeries.Sequence durationInFrames={toFrames(SCENE_DURATIONS_SEC.finale)}>
          <FinaleScene audioPulse={audioPulse} />
        </TransitionSeries.Sequence>
      </TransitionSeries>

      <FilmGrain opacity={0.035} />
    </AbsoluteFill>
  );
};

// Isolated component so audio hooks are ONLY called when bgm.mp3 actually exists
const AudioReactiveTimeline: React.FC<{ bgmSrc: string }> = ({ bgmSrc }) => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();
  const src = staticFile(bgmSrc);
  const audioData = useAudioData(src);

  let audioPulse = 0;
  if (audioData) {
    const spectrum = visualizeAudio({
      fps,
      frame,
      audioData,
      numberOfSamples: 16,
    });
    // Focus on warm sub-bass & kick bands (bins 0..3)
    const bass = (spectrum[0] + spectrum[1] + spectrum[2] + spectrum[3]) / 4;
    audioPulse = Math.min(1, bass * 2.2);
  }

  return (
    <>
      <Audio src={src} volume={0.85} />
      <Timeline audioPulse={audioPulse} />
    </>
  );
};

export const OzonePromo: React.FC<PromoProps> = () => {
  if (ASSETS_MANIFEST.hasBgm && ASSETS_MANIFEST.bgmSrc) {
    return <AudioReactiveTimeline bgmSrc={ASSETS_MANIFEST.bgmSrc} />;
  }
  return <Timeline audioPulse={0} />;
};
