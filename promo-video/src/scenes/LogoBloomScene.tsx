import React from 'react';
import {
  AbsoluteFill,
  Img,
  interpolate,
  spring,
  staticFile,
  useCurrentFrame,
  useVideoConfig,
} from 'remotion';
import { BlindvfxBackdrop } from '../components/BlindvfxBackdrop';
import {
  EASE_IN_OUT_QUART,
  EASE_OUT_EXPO,
  FONTS,
  LOGO_ASSETS,
  TIMELINE,
} from '../theme';

const LIME = '#C8FF3D';

// Overshoot spring for dramatic Spotify-orb style landing: 0.35 -> ~1.15 -> 1.0, -110deg -> 6deg -> 0deg
const SPRING_BURST = {
  damping: 9.2,
  stiffness: 165,
  mass: 0.85,
} as const;

export const LogoBloomScene: React.FC<{ audioPulse: number; leadInSec?: number }> = ({
  audioPulse,
  leadInSec = 0,
}) => {
  const frame = useCurrentFrame();
  const { fps, width, height } = useVideoConfig();
  const isPortrait = height > width;
  const t = Math.max(0, frame / fps - leadInSec);

  const sceneStart = TIMELINE.conceptAd.scenes.logoBloom.start; // 23.6s
  const ev = TIMELINE.conceptAd.scenes.logoBloom.events;
  const slideAt = ev.wordmarkSlide - sceneStart; // 0.95s
  const taglineAt = ev.taglineSweep - sceneStart; // 1.55s

  // Dramatic 3D spin & overshoot entrance
  const burstSpring = spring({
    frame: Math.round(t * fps),
    fps,
    config: SPRING_BURST,
  });
  const iconRotate = -110 * (1 - burstSpring);
  const iconScale = 0.35 + burstSpring * 0.65;

  // Intense luminous Ozone Lime radial burst blooming from center (0.2 -> 1.35)
  const burstScale = interpolate(t, [0, 0.82], [0.2, 1.35], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_OUT_EXPO,
  });
  const burstFlash = interpolate(t, [0, 0.16, 0.9], [0.2, 0.95, 0.38], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_OUT_EXPO,
  });

  // Slide icon left smoothly as MASSIVE Ozone Player wipes out from behind it
  const slideP = interpolate(t, [slideAt, slideAt + 0.62], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_IN_OUT_QUART,
  });

  // Specular diagonal white gleam sweep across Ozone Player letters
  const sheenPos = interpolate(t, [slideAt + 0.32, slideAt + 1.48], [-35, 135], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_IN_OUT_QUART,
  });

  const taglineReveal = interpolate(t, [taglineAt, taglineAt + 0.56], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_OUT_EXPO,
  });

  const repoReveal = interpolate(t, [taglineAt + 0.45, taglineAt + 1.0], [0, 0.45], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_OUT_EXPO,
  });

  // HUGE 240x240px icon + 112px wordmark + 44px italic tagline!
  const iconSize = isPortrait ? 200 : 240;
  const wordmarkSize = isPortrait ? 86 : 112;

  return (
    <BlindvfxBackdrop theme="limeBurst" audioPulse={audioPulse}>
      <AbsoluteFill
        style={{
          justifyContent: 'center',
          alignItems: 'center',
          padding: isPortrait ? '0 40px' : '0 72px',
        }}
      >
        {/* Intense Luminous Ozone Lime Radial Burst from center */}
        <div
          style={{
            position: 'absolute',
            width: isPortrait ? 680 : 880,
            height: isPortrait ? 680 : 880,
            borderRadius: '50%',
            background:
              'radial-gradient(circle, rgba(220, 255, 118, 0.85) 0%, rgba(200, 255, 61, 0.42) 26%, rgba(92, 168, 18, 0.16) 54%, transparent 74%)',
            opacity: burstFlash,
            transform: `scale(${(burstScale + audioPulse * 0.06).toFixed(4)})`,
            filter: 'blur(22px)',
            pointerEvents: 'none',
          }}
        />

        {/* Hero Horizontal Lockup: HUGE 240px logo-icon.png + 112px Ozone Player */}
        <div
          style={{
            display: 'flex',
            flexDirection: isPortrait ? 'column' : 'row',
            alignItems: 'center',
            justifyContent: 'center',
            gap: isPortrait ? 32 : interpolate(slideP, [0, 1], [0, 44]),
            zIndex: 4,
          }}
        >
          <div
            style={{
              width: iconSize,
              height: iconSize,
              transform: `rotate(${iconRotate.toFixed(2)}deg) scale(${iconScale.toFixed(4)})`,
              filter: `drop-shadow(0 30px 76px rgba(0,0,0,0.72)) drop-shadow(0 0 ${Math.round(52 + burstFlash * 42)}px rgba(200,255,61,0.58))`,
              flexShrink: 0,
              zIndex: 5,
            }}
          >
            <Img
              src={staticFile(LOGO_ASSETS.icon)}
              style={{
                width: '100%',
                height: '100%',
                borderRadius: Math.round(iconSize * 0.24),
              }}
            />
          </div>

          {/* Wordmark wipes cleanly out from behind the icon */}
          <div
            style={{
              display: 'flex',
              flexDirection: 'column',
              alignItems: isPortrait ? 'center' : 'flex-start',
              maxWidth: isPortrait ? 960 : interpolate(slideP, [0, 1], [0, 880]),
              overflow: 'hidden',
              whiteSpace: 'nowrap',
            }}
          >
            <div
              style={{
                fontFamily: FONTS.display,
                fontSize: wordmarkSize,
                fontWeight: 800,
                letterSpacing: '-0.035em',
                lineHeight: 0.98,
                backgroundImage: `linear-gradient(112deg, ${LIME} 0%, ${LIME} ${Math.max(0, sheenPos - 14)}%, #FFFFFF ${sheenPos}%, ${LIME} ${Math.min(100, sheenPos + 14)}%, ${LIME} 100%)`,
                WebkitBackgroundClip: 'text',
                WebkitTextFillColor: 'transparent',
                color: 'transparent',
                opacity: interpolate(slideP, [0.1, 0.55], [0, 1], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp' }),
                transform: `translateX(${((1 - slideP) * -48).toFixed(1)}px)`,
                filter: 'drop-shadow(0 0 32px rgba(200,255,61,0.32))',
              }}
            >
              Ozone Player
            </div>

            <div
              style={{
                marginTop: 10,
                fontFamily: FONTS.serifItalic,
                fontStyle: 'italic',
                fontSize: isPortrait ? 38 : 44,
                fontWeight: 400,
                letterSpacing: '0.015em',
                color: '#F5F1EB',
                opacity: taglineReveal,
                transform: `translateY(${((1 - taglineReveal) * 20).toFixed(1)}px)`,
              }}
            >
              hear every frame
            </div>
          </div>
        </div>

        {/* Clean subtle launch footer */}
        <div
          style={{
            position: 'absolute',
            bottom: isPortrait ? 104 : 62,
            display: 'flex',
            flexDirection: 'column',
            alignItems: 'center',
            gap: 8,
            opacity: interpolate(repoReveal, [0, 0.45], [0, 1], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp' }),
            zIndex: 5,
          }}
        >
          <div
            style={{
              fontFamily: FONTS.mono,
              fontSize: isPortrait ? 18 : 17,
              fontWeight: 600,
              letterSpacing: '0.07em',
              color: 'rgba(255, 255, 255, 0.58)',
              whiteSpace: 'nowrap',
            }}
          >
            Free &amp; Open Source &middot; GPLv3 &middot; Android 8+
          </div>
          <div
            style={{
              fontFamily: FONTS.display,
              fontSize: isPortrait ? 24 : 22,
              fontWeight: 700,
              letterSpacing: '0.01em',
              color: LIME,
              whiteSpace: 'nowrap',
            }}
          >
            Download Free on GitHub
          </div>
        </div>
      </AbsoluteFill>
    </BlindvfxBackdrop>
  );
};
