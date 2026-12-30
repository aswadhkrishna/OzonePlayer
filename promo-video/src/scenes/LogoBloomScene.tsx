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
import { LimeOrbBackdrop } from '../components/LimeOrbBackdrop';
import {
  COLORS,
  EASE_IN_OUT_QUART,
  EASE_OUT_EXPO,
  FONTS,
  LOGO_ASSETS,
  TIMELINE,
} from '../theme';

// Overshoot spring for spin-and-bloom entrance: scale 0.55 -> ~1.08 -> 1.0
const SPRING_SPIN_BLOOM = {
  damping: 11,
  stiffness: 170,
  mass: 0.82,
} as const;

export const LogoBloomScene: React.FC<{ audioPulse: number }> = ({ audioPulse }) => {
  const frame = useCurrentFrame();
  const { fps, width, height } = useVideoConfig();
  const isPortrait = height > width;
  const t = frame / fps;

  const sceneStart = TIMELINE.conceptAd.scenes.logoBloom.start; // 24.0s
  const ev = TIMELINE.conceptAd.scenes.logoBloom.events;
  const slideAt = ev.wordmarkSlide - sceneStart; // 0.85s
  const taglineAt = ev.taglineSweep - sceneStart; // 1.5s
  const pillAt = ev.pillReveal - sceneStart; // 2.0s

  // Dramatic Blindvfx-style spin-and-bloom entrance: rotate(-36deg -> 0deg), scale(0.55 -> 1.08 -> 1.0)
  const iconPop = spring({ frame, fps, config: SPRING_SPIN_BLOOM });
  const iconRotate = -36 * (1 - iconPop);
  const iconScale = 0.55 + iconPop * 0.45;

  // Bright lime radial flare flash right as icon lands
  const flarePeak = interpolate(t, [0.0, 0.16, 0.72], [0.0, 0.78, 0.0], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_OUT_EXPO,
  });

  // Slide logo left cleanly to reveal Ozone Player wordmark beside it
  const slideP = interpolate(t, [slideAt, slideAt + 0.65], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_IN_OUT_QUART,
  });

  const wordmarkReveal = interpolate(t, [slideAt + 0.12, slideAt + 0.68], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_OUT_EXPO,
  });

  // Sleek diagonal white light-sheen sweep across the Ozone Player letters
  const sheenPos = interpolate(t, [slideAt + 0.42, slideAt + 1.48], [-35, 135], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_IN_OUT_QUART,
  });

  const taglineReveal = interpolate(t, [taglineAt, taglineAt + 0.56], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_OUT_EXPO,
  });

  const pillReveal = interpolate(t, [pillAt, pillAt + 0.52], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_OUT_EXPO,
  });

  const bloomPulse = 0.34 + Math.sin(t * 2.6) * 0.06 + audioPulse * 0.14;
  const iconSize = isPortrait ? 154 : 172;
  const wordmarkSize = isPortrait ? 78 : 96;

  // Gentle settle fade at end of tail silence
  const tailFade = interpolate(t, [3.62, 4.0], [1, 0.9], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });

  return (
    <LimeOrbBackdrop preset="bloom" audioPulse={audioPulse}>
      <AbsoluteFill
        style={{
          justifyContent: 'center',
          alignItems: 'center',
          opacity: tailFade,
          padding: isPortrait ? '0 48px' : '0 80px',
        }}
      >
        {/* Tasteful Ozone Lime Bloom Halo behind logo */}
        <div
          style={{
            position: 'absolute',
            width: isPortrait ? 620 : 780,
            height: isPortrait ? 620 : 780,
            borderRadius: '50%',
            background: `radial-gradient(circle, rgba(184, 247, 38, ${bloomPulse.toFixed(3)}) 0%, rgba(95, 166, 18, 0.12) 42%, transparent 72%)`,
            filter: 'blur(26px)',
            transform: `scale(${(0.84 + Math.min(1.1, iconPop) * 0.22).toFixed(4)})`,
            pointerEvents: 'none',
          }}
        />

        {/* Bright Lime Radial Flare Flash on spin-and-bloom landing */}
        {flarePeak > 0.01 ? (
          <div
            style={{
              position: 'absolute',
              width: isPortrait ? 460 : 560,
              height: isPortrait ? 460 : 560,
              borderRadius: '50%',
              background:
                'radial-gradient(circle, rgba(242, 255, 200, 0.92) 0%, rgba(184, 247, 38, 0.56) 28%, rgba(184, 247, 38, 0) 70%)',
              opacity: flarePeak,
              transform: `scale(${(0.75 + (1 - flarePeak) * 0.7).toFixed(3)})`,
              filter: 'blur(18px)',
              pointerEvents: 'none',
              zIndex: 2,
            }}
          />
        ) : null}

        {/* Hero Horizontal Lockup: Real logo-icon.png + light-sheen Ozone Player wordmark */}
        <div
          style={{
            display: 'flex',
            flexDirection: isPortrait ? 'column' : 'row',
            alignItems: 'center',
            justifyContent: 'center',
            gap: isPortrait ? 28 : interpolate(slideP, [0, 1], [0, 38]),
            zIndex: 4,
          }}
        >
          <div
            style={{
              width: iconSize,
              height: iconSize,
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'center',
              transform: `rotate(${iconRotate.toFixed(2)}deg) scale(${iconScale.toFixed(4)})`,
              filter: `drop-shadow(0 26px 68px rgba(0, 0, 0, 0.76)) drop-shadow(0 0 ${(44 + flarePeak * 44).toFixed(0)}px rgba(184, 247, 38, ${(0.44 + flarePeak * 0.35).toFixed(2)}))`,
              flexShrink: 0,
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

          {/* Wordmark (with diagonal white light-sheen sweep) + Italic Tagline */}
          <div
            style={{
              display: 'flex',
              flexDirection: 'column',
              alignItems: isPortrait ? 'center' : 'flex-start',
              maxWidth: isPortrait ? 920 : interpolate(slideP, [0, 1], [0, 760]),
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
                lineHeight: 1.0,
                backgroundImage: `linear-gradient(112deg, ${COLORS.lime} 0%, ${COLORS.lime} ${Math.max(0, sheenPos - 14)}%, #FFFFFF ${sheenPos}%, ${COLORS.lime} ${Math.min(100, sheenPos + 14)}%, ${COLORS.lime} 100%)`,
                WebkitBackgroundClip: 'text',
                WebkitTextFillColor: 'transparent',
                color: 'transparent',
                opacity: wordmarkReveal,
                transform: `translateX(${(1 - wordmarkReveal) * -32}px)`,
                filter: 'drop-shadow(0 0 28px rgba(184, 247, 38, 0.26))',
              }}
            >
              Ozone Player
            </div>

            <div
              style={{
                marginTop: 8,
                fontFamily: FONTS.serifItalic,
                fontStyle: 'italic',
                fontSize: isPortrait ? 38 : 42,
                fontWeight: 400,
                letterSpacing: '0.015em',
                color: COLORS.ivory,
                opacity: taglineReveal,
                transform: `translateY(${(1 - taglineReveal) * 18}px)`,
              }}
            >
              hear every frame
            </div>
          </div>
        </div>

        {/* Bottom Translucent Glass Repo Pill */}
        <div
          style={{
            position: 'absolute',
            bottom: isPortrait ? 130 : 96,
            padding: isPortrait ? '15px 28px' : '13px 28px',
            borderRadius: 999,
            backgroundColor: 'rgba(10, 12, 16, 0.84)',
            border: `1.5px solid ${COLORS.limeBorder}`,
            boxShadow: `0 18px 46px rgba(0,0,0,0.58), 0 0 36px ${COLORS.limeSoft}`,
            fontFamily: FONTS.mono,
            fontSize: isPortrait ? 20 : 19,
            fontWeight: 700,
            letterSpacing: '0.04em',
            color: COLORS.ivoryBright,
            opacity: pillReveal,
            transform: `translateY(${(1 - pillReveal) * 18}px)`,
            whiteSpace: 'nowrap',
            zIndex: 5,
          }}
        >
          Open Source &middot; <span style={{ color: COLORS.lime }}>GPLv3</span> &middot; github.com/aswadhkrishna/OzonePlayer
        </div>
      </AbsoluteFill>
    </LimeOrbBackdrop>
  );
};
