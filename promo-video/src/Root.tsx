import React from 'react';
import { Composition } from 'remotion';
import { OzonePromo } from './OzonePromo';
import { OzoneLyricsShowcase } from './OzoneLyricsShowcase';
import { LYRICS_SHOWCASE_DURATION_SECONDS, VIDEO_DURATION_SECONDS } from './theme';

export const RemotionRoot: React.FC = () => {
  return (
    <>
      <Composition
        id="OzonePromo16x9"
        component={OzonePromo}
        durationInFrames={Math.round(VIDEO_DURATION_SECONDS * 60)}
        fps={60}
        width={1920}
        height={1080}
        defaultProps={{ fps: 60 }}
        calculateMetadata={({ props }) => {
          const targetFps = props.fps === 30 ? 30 : 60;
          return {
            fps: targetFps,
            durationInFrames: Math.round(VIDEO_DURATION_SECONDS * targetFps),
          };
        }}
      />
      <Composition
        id="OzonePromo9x16"
        component={OzonePromo}
        durationInFrames={Math.round(VIDEO_DURATION_SECONDS * 60)}
        fps={60}
        width={1080}
        height={1920}
        defaultProps={{ fps: 60 }}
        calculateMetadata={({ props }) => {
          const targetFps = props.fps === 30 ? 30 : 60;
          return {
            fps: targetFps,
            durationInFrames: Math.round(VIDEO_DURATION_SECONDS * targetFps),
          };
        }}
      />
      <Composition
        id="OzoneLyricsShowcase16x9"
        component={OzoneLyricsShowcase}
        durationInFrames={Math.round(LYRICS_SHOWCASE_DURATION_SECONDS * 60)}
        fps={60}
        width={1920}
        height={1080}
        defaultProps={{ fps: 60 }}
        calculateMetadata={({ props }) => {
          const targetFps = props.fps === 30 ? 30 : 60;
          return {
            fps: targetFps,
            durationInFrames: Math.round(LYRICS_SHOWCASE_DURATION_SECONDS * targetFps),
          };
        }}
      />
      <Composition
        id="OzoneLyricsShowcase9x16"
        component={OzoneLyricsShowcase}
        durationInFrames={Math.round(LYRICS_SHOWCASE_DURATION_SECONDS * 60)}
        fps={60}
        width={1080}
        height={1920}
        defaultProps={{ fps: 60 }}
        calculateMetadata={({ props }) => {
          const targetFps = props.fps === 30 ? 30 : 60;
          return {
            fps: targetFps,
            durationInFrames: Math.round(LYRICS_SHOWCASE_DURATION_SECONDS * targetFps),
          };
        }}
      />
    </>
  );
};
