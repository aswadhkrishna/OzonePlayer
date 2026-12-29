import React from 'react';
import { AbsoluteFill, interpolate, spring, useCurrentFrame, useVideoConfig } from 'remotion';
import { PhoneMediaFrame } from '../components/PhoneMediaFrame';
import { COLORS, EASE_OUT_EXPO, FONTS, SPRING_SILKY } from '../theme';

export const FinaleScene: React.FC<{ audioPulse: number }> = ({ audioPulse }) => {
  const frame = useCurrentFrame();
  const { fps, width, height, durationInFrames } = useVideoConfig();
  const isPortrait = height > width;
  const s = fps / 60;

  const fan = spring({ frame, fps, config: SPRING_SILKY });
  const textFade = interpolate(frame - Math.round(14 * s), [0, Math.round(28 * s)], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_OUT_EXPO,
  });

  const driftScale = interpolate(frame, [0, durationInFrames], [0.985, 1.03], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });

  const sideW = isPortrait ? 310 : 270;
  const sideH = isPortrait ? 650 : 565;
  const centerW = isPortrait ? 350 : 306;
  const centerH = isPortrait ? 730 : 640;

  return (
    <AbsoluteFill
      style={{
        background: `radial-gradient(ellipse at 50% 82%, rgba(200,255,61,${(0.2 + audioPulse * 0.12).toFixed(3)}) 0%, ${COLORS.obsidianWarm} 42%, ${COLORS.obsidian} 76%)`,
        display: 'flex',
        flexDirection: 'column',
        alignItems: 'center',
        justifyContent: 'center',
        gap: isPortrait ? 68 : 44,
        padding: isPortrait ? '90px 44px' : '50px 80px',
        transform: `scale(${driftScale})`,
      }}
    >
      {/* 3-Phone Symmetrical Fan-Out */}
      <div
        style={{
          position: 'relative',
          width: isPortrait ? 920 : 980,
          height: isPortrait ? 780 : 660,
          perspective: 1600,
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'center',
        }}
      >
        {/* Left tilted: Onboarding */}
        <div
          style={{
            position: 'absolute',
            transform: `translateX(${-fan * (isPortrait ? 255 : 275)}px) translateY(${(1 - fan) * 40 + 26}px) rotateZ(${-fan * 10}deg) rotateY(12deg)`,
            opacity: fan * 0.88,
            zIndex: 1,
          }}
        >
          <PhoneMediaFrame slot="onboarding" width={sideW} height={sideH} glowColor="rgba(200,255,61,0.12)" />
        </div>

        {/* Right tilted: Lyrics */}
        <div
          style={{
            position: 'absolute',
            transform: `translateX(${fan * (isPortrait ? 255 : 275)}px) translateY(${(1 - fan) * 40 + 26}px) rotateZ(${fan * 10}deg) rotateY(-12deg)`,
            opacity: fan * 0.88,
            zIndex: 1,
          }}
        >
          <PhoneMediaFrame slot="lyrics" width={sideW} height={sideH} glowColor="rgba(200,255,61,0.12)" />
        </div>

        {/* Center elevated hero: Now Playing */}
        <div
          style={{
            position: 'relative',
            transform: `translateY(${(1 - fan) * 60 - 12}px) scale(${0.92 + fan * 0.08})`,
            opacity: fan,
            zIndex: 3,
          }}
        >
          <PhoneMediaFrame slot="now-playing" width={centerW} height={centerH} accent glowColor="rgba(245,165,74,0.28)" />
        </div>
      </div>

      {/* Clean Finale Lockup */}
      <div
        style={{
          display: 'flex',
          flexDirection: 'column',
          alignItems: 'center',
          textAlign: 'center',
          opacity: textFade,
          transform: `translateY(${(1 - textFade) * 18}px)`,
        }}
      >
        <div
          style={{
            fontFamily: FONTS.display,
            fontSize: isPortrait ? 68 : 62,
            fontWeight: 800,
            letterSpacing: '0.12em',
            color: COLORS.ivory,
          }}
        >
          OZONE PLAYER
        </div>

        <div
          style={{
            marginTop: 12,
            fontFamily: FONTS.mono,
            fontSize: isPortrait ? 20 : 18,
            letterSpacing: '0.14em',
            color: COLORS.stone,
          }}
        >
          OPEN SOURCE &middot; GPLv3 &middot; ZERO TELEMETRY
        </div>

        <div
          style={{
            marginTop: 24,
            padding: '13px 26px',
            borderRadius: 999,
            backgroundColor: COLORS.surfaceGlass,
            border: `1px solid ${COLORS.limeBorder}`,
            boxShadow: `0 0 40px ${COLORS.limeSoft}`,
            fontFamily: FONTS.mono,
            fontSize: isPortrait ? 22 : 19,
            fontWeight: 600,
            color: COLORS.lime,
            letterSpacing: '0.02em',
          }}
        >
          github.com/aswadhkrishna/OzonePlayer
        </div>
      </div>
    </AbsoluteFill>
  );
};
