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
import { CameraMotionBlur } from '@remotion/motion-blur';
import { AmbientDepthOrbs } from '../components/AmbientDepthOrbs';
import { GlassCursor } from '../components/GlassCursor';
import { LimeOrbBackdrop } from '../components/LimeOrbBackdrop';
import { TwoLineHeadline } from '../components/TwoLineHeadline';
import {
  ASSETS_MANIFEST,
  COLORS,
  EASE_OUT_EXPO,
  FONTS,
  SPRING_CLICK,
  SPRING_SILKY,
  TIMELINE,
} from '../theme';

const LANGS = [
  { code: 'TE', name: 'Telugu', color: '#F5A623', glow: 'rgba(245, 166, 35, 0.44)' },
  { code: 'ML', name: 'Malayalam', color: '#2AD4BE', glow: 'rgba(42, 212, 190, 0.50)' },
  { code: 'TA', name: 'Tamil', color: '#F0844A', glow: 'rgba(240, 132, 74, 0.42)' },
  { code: 'HI', name: 'Hindi', color: '#A58BFA', glow: 'rgba(165, 139, 250, 0.42)' },
  { code: 'KN', name: 'Kannada', color: '#45D9FF', glow: 'rgba(69, 217, 255, 0.42)' },
];

export const LanguageStackScene: React.FC<{ audioPulse: number }> = ({ audioPulse }) => {
  const frame = useCurrentFrame();
  const { fps, width, height, durationInFrames } = useVideoConfig();
  const isPortrait = height > width;
  const t = frame / fps;

  // Global 9.2s -> Scene local 1.8s
  const clickLocal =
    TIMELINE.conceptAd.scenes.languageStack.events.cursorClickMl -
    TIMELINE.conceptAd.scenes.languageStack.start;

  const isSwitched = t >= clickLocal;
  const switchSpring = spring({
    frame: Math.max(0, Math.round((t - clickLocal) * fps)),
    fps,
    config: SPRING_CLICK,
  });

  // Tactile spring press-dip on the front card (1.0 -> 0.975 -> 1.015 -> 1.0) on ML click
  let cardPressDip = 1;
  const dtClick = t - clickLocal;
  if (dtClick >= -0.02 && dtClick <= 0.42) {
    if (dtClick < 0.06) {
      cardPressDip = interpolate(dtClick, [-0.02, 0.06], [1, 0.975], {
        extrapolateLeft: 'clamp',
        extrapolateRight: 'clamp',
      });
    } else if (dtClick < 0.18) {
      cardPressDip = interpolate(dtClick, [0.06, 0.18], [0.975, 1.015], {
        extrapolateLeft: 'clamp',
        extrapolateRight: 'clamp',
        easing: EASE_OUT_EXPO,
      });
    } else {
      cardPressDip = interpolate(dtClick, [0.18, 0.42], [1.015, 1.0], {
        extrapolateLeft: 'clamp',
        extrapolateRight: 'clamp',
        easing: EASE_OUT_EXPO,
      });
    }
  }

  const frontEnter = spring({ frame: Math.max(0, frame - 2), fps, config: SPRING_SILKY });
  const backEnter = spring({ frame: Math.max(0, frame - 8), fps, config: SPRING_SILKY });
  const whipIn = interpolate(t, [0, 0.34], [1, 0], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_OUT_EXPO,
  });

  // Continuous subtle 3D camera dolly drift
  const dollyScale = interpolate(frame, [0, durationInFrames], [0.985, 1.04], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });
  const dollyYaw = interpolate(frame, [0, durationInFrames], [2.4, -2.0], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });

  const activeEntry = ASSETS_MANIFEST.slots['language-switch'];
  const realMediaSrc =
    activeEntry && activeEntry.type !== 'fallback' && activeEntry.src ? activeEntry.src : null;
  const realMediaType = realMediaSrc ? activeEntry.type : null;

  const cardW = isPortrait ? 760 : 620;
  const stackCenterX = isPortrait ? width / 2 : width - 130 - cardW / 2;
  const stackCenterY = isPortrait ? height * 0.62 : height / 2 - 20;

  // Cursor glides cleanly onto the ML pill (2nd chip in the row)
  const mlTargetX = stackCenterX - cardW * 0.16;
  const mlTargetY = stackCenterY + 6;

  const cursorPath = [
    { t: 0.62, x: stackCenterX + 260, y: stackCenterY + 210 },
    { t: clickLocal - 0.12, x: mlTargetX, y: mlTargetY },
    { t: clickLocal, x: mlTargetX, y: mlTargetY },
    { t: 3.12, x: mlTargetX + 22, y: mlTargetY + 18 },
  ];

  const mlScale =
    t >= clickLocal && t <= clickLocal + 0.35 ? 0.86 + 0.2 * switchSpring : isSwitched ? 1.05 : 1;

  // Slight continuous floating fan oscillation
  const fanBreath = Math.sin(t * 1.8) * 1.4;

  return (
    <LimeOrbBackdrop preset="language" audioPulse={audioPulse}>
      <AmbientDepthOrbs palette="language" audioPulse={audioPulse} />
      <CameraMotionBlur shutterAngle={125} samples={5}>
        <AbsoluteFill
          style={{
            display: 'flex',
            flexDirection: isPortrait ? 'column' : 'row',
            alignItems: 'center',
            justifyContent: isPortrait ? 'center' : 'space-between',
            gap: isPortrait ? 74 : 72,
            padding: isPortrait ? '110px 64px' : '0 130px',
            perspective: 1800,
            transform: `scale(${dollyScale.toFixed(4)}) rotateY(${dollyYaw.toFixed(2)}deg) translateX(${(-whipIn * 48).toFixed(1)}px)`,
            zIndex: 2,
          }}
        >
          <div style={{ flex: isPortrait ? 'none' : 1, zIndex: 4 }}>
            <TwoLineHeadline
              line1="Switch language"
              line2="MID-BEAT"
              badge="Exact Timestamp · Zero-Gap Sync"
              align={isPortrait ? 'center' : 'left'}
              delaySec={0.05}
              line1Size={isPortrait ? 52 : 52}
              line2Size={isPortrait ? 84 : 88}
              maxWidth={isPortrait ? 900 : 700}
              line1Color={COLORS.teal}
              line1Shadow="0 8px 34px rgba(42, 212, 190, 0.28)"
              badgeDotColor={COLORS.teal}
              badgeBorderColor={COLORS.tealBorder}
            />
          </div>

          {/* Fanned 3D Perspective Liquid Glass Cards */}
          <div
            style={{
              position: 'relative',
              width: cardW,
              height: isPortrait ? 540 : 470,
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'center',
              perspective: 1400,
              transformStyle: 'preserve-3d',
              zIndex: 3,
            }}
          >
            {/* Back fanned card: JioSaavn / Hi-Res FLAC studio quality with warm gold highlight */}
            <div
              style={{
                position: 'absolute',
                width: cardW * 0.94,
                padding: '26px 30px',
                borderRadius: 32,
                background:
                  'linear-gradient(135deg, rgba(36, 28, 14, 0.90) 0%, rgba(12, 12, 14, 0.95) 100%)',
                border: `1.5px solid ${COLORS.goldBorder}`,
                boxShadow: '0 36px 80px rgba(0,0,0,0.72), 0 0 36px rgba(245, 196, 83, 0.16)',
                transform: `translate3d(${isPortrait ? 34 : 48}px, ${isPortrait ? 128 : 124}px, -48px) rotateY(${(12 + fanBreath).toFixed(2)}deg) rotateZ(${(5.2 + fanBreath * 0.4).toFixed(2)}deg) scale(${(0.9 + backEnter * 0.08).toFixed(4)})`,
                opacity: backEnter * 0.96,
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'space-between',
                gap: 20,
              }}
            >
              <div>
                <div
                  style={{
                    fontFamily: FONTS.mono,
                    fontSize: 13.5,
                    fontWeight: 700,
                    color: COLORS.gold,
                    letterSpacing: '0.14em',
                  }}
                >
                  JIOSAAVN &middot; HI-RES FLAC
                </div>
                <div
                  style={{
                    fontFamily: FONTS.display,
                    fontSize: 24,
                    fontWeight: 700,
                    color: COLORS.ivoryBright,
                    marginTop: 6,
                  }}
                >
                  ~320 kbps &middot; Clean Studio
                </div>
                <div
                  style={{
                    fontFamily: FONTS.mono,
                    fontSize: 13.5,
                    color: '#D5C39A',
                    marginTop: 4,
                  }}
                >
                  Lossless Audio Fallback Ready
                </div>
              </div>

              <div
                style={{
                  padding: '10px 16px',
                  borderRadius: 14,
                  backgroundColor: COLORS.goldSoft,
                  border: `1px solid ${COLORS.goldBorder}`,
                  fontFamily: FONTS.mono,
                  fontSize: 15,
                  fontWeight: 800,
                  color: '#FFE39C',
                  whiteSpace: 'nowrap',
                }}
              >
                FLAC
              </div>
            </div>

            {/* Front Hero Card: Interactive Audio Language Switcher with exact ML press-dip */}
            <div
              style={{
                position: 'relative',
                width: cardW,
                padding: '30px 32px 28px',
                borderRadius: 34,
                background:
                  'linear-gradient(145deg, rgba(255,255,255,0.12) 0%, rgba(12,24,24,0.90) 54%, rgba(8,12,16,0.96) 100%)',
                border: `1.5px solid ${isSwitched ? COLORS.teal : COLORS.rimBright}`,
                boxShadow: `inset 0 1.5px 0 rgba(255,255,255,0.32), 0 44px 104px rgba(0,0,0,0.78), 0 0 ${isSwitched ? 60 : 24}px rgba(42,212,190,${isSwitched ? 0.34 : 0.14})`,
                transform: `translate3d(-10px, ${((1 - frontEnter) * 52 - 38).toFixed(1)}px, 24px) rotateY(${(-8 - fanBreath * 0.8).toFixed(2)}deg) rotateZ(${(-2.2 - fanBreath * 0.25).toFixed(2)}deg) scale(${cardPressDip.toFixed(4)})`,
                opacity: frontEnter,
                display: 'flex',
                flexDirection: 'column',
                gap: 22,
              }}
            >
              {/* Header row with track info & continuity badge */}
              <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 16 }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: 14 }}>
                  {realMediaSrc ? (
                    <div
                      style={{
                        width: 58,
                        height: 58,
                        borderRadius: 14,
                        overflow: 'hidden',
                        border: `1px solid ${COLORS.tealBorder}`,
                        flexShrink: 0,
                      }}
                    >
                      {realMediaType === 'video' ? (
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
                        width: 58,
                        height: 58,
                        borderRadius: 14,
                        background: isSwitched
                          ? `linear-gradient(135deg, ${COLORS.teal} 0%, ${COLORS.tealDeep} 100%)`
                          : `linear-gradient(135deg, ${COLORS.amber} 0%, ${COLORS.amberBurnt} 100%)`,
                        display: 'flex',
                        alignItems: 'center',
                        justifyContent: 'center',
                        fontFamily: FONTS.mono,
                        fontWeight: 800,
                        fontSize: 18,
                        color: COLORS.obsidian,
                        flexShrink: 0,
                        boxShadow: isSwitched
                          ? '0 0 24px rgba(42, 212, 190, 0.36)'
                          : '0 0 24px rgba(245, 166, 35, 0.32)',
                      }}
                    >
                      {isSwitched ? 'ML' : 'TE'}
                    </div>
                  )}

                  <div>
                    <div style={{ fontFamily: FONTS.display, fontSize: 22, fontWeight: 700, color: COLORS.ivory }}>
                      Audio Edition
                    </div>
                    <div style={{ fontFamily: FONTS.mono, fontSize: 13.5, color: isSwitched ? COLORS.teal : COLORS.amber, marginTop: 2, fontWeight: 600 }}>
                      {isSwitched ? 'TE → ML · Switched!' : 'Telugu · Active'}
                    </div>
                  </div>
                </div>

                <div
                  style={{
                    padding: '7px 14px',
                    borderRadius: 999,
                    backgroundColor: 'rgba(42, 212, 190, 0.14)',
                    border: `1px solid ${COLORS.tealBorder}`,
                    fontFamily: FONTS.mono,
                    fontSize: 14,
                    fontWeight: 700,
                    color: '#9DF7EA',
                    whiteSpace: 'nowrap',
                  }}
                >
                  01:24 &rarr; 01:24
                </div>
              </div>

              {/* Language Chips Row: TE · ML · TA · HI · KN with distinct crisp color highlights */}
              <div style={{ display: 'grid', gridTemplateColumns: 'repeat(5, 1fr)', gap: 10 }}>
                {LANGS.map((lang) => {
                  const active = isSwitched ? lang.code === 'ML' : lang.code === 'TE';
                  const isMl = lang.code === 'ML';
                  return (
                    <div
                      key={lang.code}
                      style={{
                        height: 62,
                        borderRadius: 16,
                        display: 'flex',
                        flexDirection: 'column',
                        alignItems: 'center',
                        justifyContent: 'center',
                        gap: 3,
                        backgroundColor: active ? lang.color : 'rgba(255,255,255,0.055)',
                        border: `1.5px solid ${active ? '#FFFFFF' : `${lang.color}44`}`,
                        color: active ? COLORS.obsidian : COLORS.ivorySoft,
                        boxShadow: active ? `0 0 28px ${lang.glow}` : 'none',
                        transform: isMl ? `scale(${mlScale})` : 'scale(1)',
                      }}
                    >
                      <span style={{ fontFamily: FONTS.mono, fontSize: 20, fontWeight: 800 }}>
                        {lang.code}
                      </span>
                      <span
                        style={{
                          width: 14,
                          height: 2.5,
                          borderRadius: 99,
                          backgroundColor: active ? 'rgba(7,7,9,0.55)' : lang.color,
                        }}
                      />
                    </div>
                  );
                })}
              </div>

              {/* Locked Progress Line */}
              <div>
                <div style={{ display: 'flex', justifyContent: 'space-between', fontFamily: FONTS.mono, fontSize: 12.5, color: COLORS.stone, marginBottom: 8 }}>
                  <span>01:24</span>
                  <span style={{ color: COLORS.teal, fontWeight: 700 }}>LOCKED TIMESTAMP</span>
                  <span>03:42</span>
                </div>
                <div style={{ height: 6, borderRadius: 999, backgroundColor: 'rgba(255,255,255,0.12)', overflow: 'hidden' }}>
                  <div
                    style={{
                      width: `${38 + interpolate(t, [0, 4], [0, 14], { extrapolateRight: 'clamp' })}%`,
                      height: '100%',
                      borderRadius: 999,
                      background: `linear-gradient(90deg, ${COLORS.amber}, ${COLORS.teal})`,
                    }}
                  />
                </div>
              </div>
            </div>
          </div>
        </AbsoluteFill>
      </CameraMotionBlur>

      <GlassCursor
        path={cursorPath}
        clicks={[clickLocal]}
        size={isPortrait ? 54 : 58}
        enterAt={0.58}
        exitAt={3.5}
        rippleColor={COLORS.teal}
      />
    </LimeOrbBackdrop>
  );
};
