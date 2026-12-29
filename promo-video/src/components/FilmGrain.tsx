import React from 'react';
import { AbsoluteFill } from 'remotion';

export const FilmGrain: React.FC<{ opacity?: number }> = ({ opacity = 0.035 }) => {
  return (
    <AbsoluteFill
      style={{
        pointerEvents: 'none',
        opacity,
        mixBlendMode: 'overlay',
        zIndex: 99,
      }}
    >
      <svg width="100%" height="100%" xmlns="http://www.w3.org/2000/svg">
        <filter id="ozone-film-grain">
          <feTurbulence
            type="fractalNoise"
            baseFrequency="0.82"
            numOctaves={3}
            stitchTiles="stitch"
          />
          <feColorMatrix type="saturate" values="0" />
        </filter>
        <rect width="100%" height="100%" filter="url(#ozone-film-grain)" />
      </svg>
    </AbsoluteFill>
  );
};
