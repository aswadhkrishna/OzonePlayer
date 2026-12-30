import React from 'react';
import {
  AbsoluteFill,
  Img,
  OffthreadVideo,
  interpolate,
  spring,
  staticFile,
  useCurrentFrame,
  useVideoConfig,
} from 'remotion';
import { BlindvfxBackdrop } from '../components/BlindvfxBackdrop';
import { GlassCursor } from '../components/GlassCursor';
import { TwoLineHeadline } from '../components/TwoLineHeadline';
import {
  ASSETS_MANIFEST,
  EASE_OUT_EXPO,
  FONTS,
  SPRING_CLICK,
  SPRING_SILKY,
  TIMELINE,
} from '../theme';

const LIME = '#C8FF3D';

const LANGS = [
  { code: 'ML', title: 'Malayalam Edition', sub: 'Premalu · Original Master' },
  { code: 'TA', title: 'Tamil Edition', sub: 'Premalu · Tamil Dub' },
  { code: 'TE', title: 'Telugu Edition', sub: 'Premalu · Telugu Cut' },
  { code: 'HI', title: 'Hindi Edition', sub: 'Premalu · Hindi Mix' },
  { code: 'KN', title: 'Kannada Edition', sub: 'Premalu · Kannada Cut' },
];

export const LanguageStackScene: React.FC<{ audioPulse: number; leadInSec?: number }> = ({
  audioPulse,
  leadInSec = 0,
}) => {
  const frame = useCurrentFrame();
  const { fps, width, height, durationInFrames } = useVideoConfig();
  const isPortrait = height > width;
  const t = frame / fps - leadInSec;

  // Global 9.0s -> scene local 1.8s
  const clickLocal =
    TIMELINE.conceptAd.scenes.languageStack.events.cursorClickMl -
    TIMELINE.conceptAd.scenes.languageStack.start;

  const isSwitched = t >= clickLocal;
  const switchSpring = spring({
    frame: Math.max(0, Math.round((t - clickLocal) * fps)),
    fps,
    config: SPRING_CLICK,
  });

  // Dramatic front card press-dip on beat (scale 1 -> 0.96 -> 1.02 -> 1.0)
  let cardPress = 1;
  const dtClick = t - clickLocal;
  if (dtClick >= -0.02 && dtClick <= 0.44) {
    if (dtClick < 0.06) {
      cardPress = interpolate(dtClick, [-0.02, 0.06], [1, 0.96], {
        extrapolateLeft: 'clamp',
        extrapolateRight: 'clamp',
      });
    } else if (dtClick < 0.2) {
      cardPress = interpolate(dtClick, [0.06, 0.2], [0.96, 1.02], {
        extrapolateLeft: 'clamp',
        extrapolateRight: 'clamp',
        easing: EASE_OUT_EXPO,
      });
    } else {
      cardPress = interpolate(dtClick, [0.2, 0.44], [1.02, 1.0], {
        extrapolateLeft: 'clamp',
        extrapolateRight: 'clamp',
        easing: EASE_OUT_EXPO,
      });
    }
  }

  const frontEnter = spring({
    frame: Math.max(0, Math.round(Math.max(0, t) * fps)),
    fps,
    config: SPRING_SILKY,
  });
  const backEnter = spring({
    frame: Math.max(0, Math.round(Math.max(0, t - 0.08) * fps)),
    fps,
    config: SPRING_SILKY,
  });

  // Continuous gentle camera dolly drift
  const dollyScale = interpolate(frame, [0, durationInFrames], [0.985, 1.045], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });
  const fanBreath = Math.sin(t * 1.9) * 1.4;

  const activeEntry = ASSETS_MANIFEST.slots['language-switch'];
  const realMediaSrc =
    activeEntry && activeEntry.type !== 'fallback' && activeEntry.src ? activeEntry.src : null;

  const cardW = isPortrait ? 820 : 660;
  const stackCenterX = isPortrait ? width / 2 : width - 108 - cardW / 2;
  const stackCenterY = isPortrait ? height * 0.64 : height / 2 - 22;

  // Big Glass Cursor lands dead-center on the ML chip (1st chip on left!)
  const mlTargetX = stackCenterX - cardW * 0.34;
  const mlTargetY = stackCenterY + 6;

  const cursorPath = [
    { t: 0.48 + leadInSec, x: stackCenterX + 260, y: stackCenterY + 240 },
    { t: clickLocal - 0.14 + leadInSec, x: mlTargetX, y: mlTargetY },
    { t: clickLocal + leadInSec, x: mlTargetX, y: mlTargetY },
    { t: 3.1 + leadInSec, x: mlTargetX + 28, y: mlTargetY + 22 },
  ];

  const activeEdition = isSwitched ? LANGS[0] : LANGS[2]; // TE -> ML

  return (
    <BlindvfxBackdrop theme="limeLanguage" audioPulse={audioPulse}>
      <AbsoluteFill
        style={{
          display: 'flex',
          flexDirection: isPortrait ? 'column' : 'row',
          alignItems: 'center',
          justifyContent: isPortrait ? 'center' : 'space-between',
          gap: isPortrait ? 84 : 64,
          padding: isPortrait ? '110px 60px' : '0 108px',
          transform: `scale(${dollyScale.toFixed(4)})`,
        }}
      >
        {/* Massive Bold 2-Line Headline (ZERO tiny pill!) */}
        <div style={{ flex: isPortrait ? 'none' : 1, zIndex: 4 }}>
          <TwoLineHeadline
            line1="Switch language"
            line2="MID-BEAT"
            align={isPortrait ? 'center' : 'left'}
            timeSec={t}
            delaySec={0.04}
            line1Size={isPortrait ? 60 : 72}
            maxWidth={isPortrait ? 940 : 780}
          />
        </div>

        {/* 2 LARGE Overlapping Floating Frosted-Glass Cards (660px wide!) */}
        <div
          style={{
            position: 'relative',
            width: cardW,
            height: isPortrait ? 560 : 510,
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
            perspective: 1350,
            transformStyle: 'preserve-3d',
            flexShrink: 0,
            zIndex: 3,
          }}
        >
          {/* Back Offset Card: Hi-Res FLAC · ~331 kbps */}
          <div
            style={{
              position: 'absolute',
              width: cardW * 0.94,
              padding: '32px 36px',
              borderRadius: 36,
              background:
                'linear-gradient(135deg, rgba(42, 32, 14, 0.92) 0%, rgba(16, 14, 12, 0.96) 100%)',
              border: '2px solid rgba(245, 196, 83, 0.56)',
              boxShadow: '0 38px 86px rgba(0,0,0,0.68), 0 0 42px rgba(245,196,83,0.18)',
              transform: `translate3d(${isPortrait ? -18 : -32}px, ${isPortrait ? 148 : 144}px, -48px) rotateY(${(-6 + fanBreath).toFixed(2)}deg) rotateZ(${(-4.2 + fanBreath * 0.35).toFixed(2)}deg) scale(${(0.92 + backEnter * 0.08).toFixed(4)})`,
              opacity: backEnter,
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'space-between',
              gap: 22,
            }}
          >
            <div>
              <div
                style={{
                  fontFamily: FONTS.mono,
                  fontSize: 16,
                  fontWeight: 800,
                  color: '#F5C453',
                  letterSpacing: '0.14em',
                }}
              >
                JIOSAAVN &middot; CLEAN STUDIO
              </div>
              <div
                style={{
                  fontFamily: FONTS.display,
                  fontSize: 32,
                  fontWeight: 800,
                  color: '#FFFFFF',
                  marginTop: 6,
                  whiteSpace: 'nowrap',
                }}
              >
                Hi-Res FLAC &middot; ~331 kbps
              </div>
            </div>

            <div
              style={{
                padding: '12px 20px',
                borderRadius: 16,
                backgroundColor: 'rgba(245,196,83,0.22)',
                border: '1.5px solid rgba(245,196,83,0.58)',
                fontFamily: FONTS.mono,
                fontSize: 18,
                fontWeight: 800,
                color: '#FFE59E',
              }}
            >
              FLAC
            </div>
          </div>

          {/* Front Hero Card: Interactive ML / TA / TE / HI / KN switcher */}
          <div
            style={{
              position: 'relative',
              width: cardW,
              padding: '36px 36px 34px',
              borderRadius: 38,
              background:
                'linear-gradient(145deg, rgba(255,255,255,0.16) 0%, rgba(12,26,24,0.92) 54%, rgba(7,14,14,0.96) 100%)',
              border: `2px solid ${isSwitched ? LIME : 'rgba(255,255,255,0.34)'}`,
              boxShadow: `inset 0 2px 0 rgba(255,255,255,0.36), 0 46px 108px rgba(0,0,0,0.74), 0 0 ${isSwitched ? 72 : 28}px rgba(200,255,61,${isSwitched ? 0.34 : 0.12})`,
              transform: `translate3d(10px, ${((1 - frontEnter) * 48 - 44).toFixed(1)}px, 26px) rotateY(${(-12 - fanBreath * 0.7).toFixed(2)}deg) rotateZ(${(2.0 - fanBreath * 0.2).toFixed(2)}deg) scale(${cardPress.toFixed(4)})`,
              opacity: frontEnter,
              display: 'flex',
              flexDirection: 'column',
              gap: 26,
            }}
          >
            {/* Track Header + Seamless Timestamp Badge */}
            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 18 }}>
              <div style={{ display: 'flex', alignItems: 'center', gap: 16 }}>
                {realMediaSrc ? (
                  <div
                    style={{
                      width: 66,
                      height: 66,
                      borderRadius: 16,
                      overflow: 'hidden',
                      border: '1.5px solid rgba(200,255,61,0.55)',
                      flexShrink: 0,
                    }}
                  >
                    {activeEntry.type === 'video' ? (
                      <OffthreadVideo
                        src={staticFile(realMediaSrc)}
                        muted
                        style={{ width: '100%', height: '100%', objectFit: 'cover' }}
                      />
                    ) : (
                      <Img
                        src={staticFile(realMediaSrc)}
                        style={{ width: '100%', height: '100%', objectFit: 'cover' }}
                      />
                    )}
                  </div>
                ) : (
                  <div
                    style={{
                      width: 66,
                      height: 66,
                      borderRadius: 16,
                      background: isSwitched
                        ? `linear-gradient(135deg, ${LIME} 0%, #589E0E 100%)`
                        : 'linear-gradient(135deg, #2AD4BE 0%, #0D6E64 100%)',
                      display: 'flex',
                      alignItems: 'center',
                      justifyContent: 'center',
                      fontFamily: FONTS.mono,
                      fontWeight: 900,
                      fontSize: 22,
                      color: '#060A04',
                      boxShadow: isSwitched ? '0 0 28px rgba(200,255,61,0.46)' : 'none',
                      flexShrink: 0,
                    }}
                  >
                    {activeEdition.code}
                  </div>
                )}

                <div>
                  <div style={{ fontFamily: FONTS.display, fontSize: 26, fontWeight: 800, color: '#FFFFFF' }}>
                    {activeEdition.title}
                  </div>
                  <div style={{ fontFamily: FONTS.display, fontSize: 16, fontWeight: 600, color: isSwitched ? LIME : '#9DF7EA', marginTop: 2 }}>
                    {activeEdition.sub}
                  </div>
                </div>
              </div>

              <div
                style={{
                  padding: '9px 18px',
                  borderRadius: 999,
                  backgroundColor: 'rgba(200,255,61,0.16)',
                  border: '1.5px solid rgba(200,255,61,0.55)',
                  fontFamily: FONTS.mono,
                  fontSize: 16,
                  fontWeight: 800,
                  color: LIME,
                  whiteSpace: 'nowrap',
                }}
              >
                01:24 &rarr; 01:24
              </div>
            </div>

            {/* Big Bold ML · TA · TE · HI · KN Glass Chips */}
            <div style={{ display: 'grid', gridTemplateColumns: 'repeat(5, 1fr)', gap: 12 }}>
              {LANGS.map((lang) => {
                const active = isSwitched ? lang.code === 'ML' : lang.code === 'TE';
                const isMl = lang.code === 'ML';
                const chipScale =
                  isMl && t >= clickLocal && t <= clickLocal + 0.34
                    ? 0.86 + 0.22 * switchSpring
                    : active
                      ? 1.04
                      : 1;
                return (
                  <div
                    key={lang.code}
                    style={{
                      height: 76,
                      borderRadius: 20,
                      display: 'flex',
                      alignItems: 'center',
                      justifyContent: 'center',
                      backgroundColor: active ? LIME : 'rgba(255,255,255,0.08)',
                      border: `2px solid ${active ? '#FFFFFF' : 'rgba(255,255,255,0.2)'}`,
                      color: active ? '#050803' : '#FFFFFF',
                      fontFamily: FONTS.mono,
                      fontSize: 24,
                      fontWeight: 900,
                      boxShadow: active ? `0 0 38px rgba(200,255,61,0.58)` : 'none',
                      transform: `scale(${chipScale.toFixed(3)})`,
                    }}
                  >
                    {lang.code}
                  </div>
                );
              })}
            </div>

            {/* Animated Mini Audio Waveform */}
            <div style={{ display: 'flex', alignItems: 'center', gap: 6, height: 34 }}>
              {Array.from({ length: 28 }, (_, i) => {
                const h = 10 + Math.abs(Math.sin(t * 9.5 + i * 0.52)) * 22;
                const played = i < 15 + Math.floor(Math.max(0, t) * 1.4);
                return (
                  <div
                    key={i}
                    style={{
                      flex: 1,
                      height: h,
                      borderRadius: 99,
                      backgroundColor: played ? LIME : 'rgba(255,255,255,0.22)',
                      boxShadow: played && i % 4 === 0 ? '0 0 10px rgba(200,255,61,0.55)' : 'none',
                    }}
                  />
                );
              })}
            </div>
          </div>
        </div>
      </AbsoluteFill>

      <GlassCursor
        path={cursorPath}
        clicks={[clickLocal + leadInSec]}
        size={isPortrait ? 66 : 72}
        enterAt={0.48 + leadInSec}
        exitAt={3.45 + leadInSec}
        rippleColor={LIME}
      />
    </BlindvfxBackdrop>
  );
};
