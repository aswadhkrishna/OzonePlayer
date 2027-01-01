import React from 'react';
import {
  AbsoluteFill,
  interpolate,
  spring,
  useCurrentFrame,
  useVideoConfig,
} from 'remotion';
import { BlindvfxBackdrop } from '../components/BlindvfxBackdrop';
import { OdometerCounter } from '../components/KineticStats';
import { PhoneMediaFrame } from '../components/PhoneMediaFrame';
import { TwoLineHeadline } from '../components/TwoLineHeadline';
import { ASSETS_MANIFEST, EASE_OUT_EXPO, FONTS, TIMELINE } from '../theme';

interface AlbumTile {
  title: string;
  artist: string;
  tag: string;
  bg: string;
  accent: string;
  vinyl?: boolean;
}

interface ArtistMedallion {
  initials: string;
  name: string;
  bg: string;
  ring: string;
  /** Positioned cleanly around the hero phone edges (never blocking phone center UI!) */
  lx: string;
  ly: string;
  px: string;
  py: string;
  size: number;
  phase: number;
}

const ALBUM_WALL_ROWS: AlbumTile[][] = [
  [
    { title: 'AEROPLANE', artist: 'Paal Dabba', tag: 'FLAC', bg: 'linear-gradient(145deg, #FFBA42 0%, #D9621C 58%, #4A190C 100%)', accent: '#FFF3C4', vinyl: true },
    { title: 'MIDNIGHT', artist: 'Velvet Pulse', tag: 'HI-RES', bg: 'linear-gradient(145deg, #4B6BFF 0%, #1F2B8C 62%, #0B1033 100%)', accent: '#C6D2FF' },
    { title: 'EMERALD', artist: 'Kochi Echo', tag: 'TTML', bg: 'linear-gradient(145deg, #2AD4BE 0%, #0E7A6E 60%, #062825 100%)', accent: '#D8FFF9', vinyl: true },
    { title: 'SOLARIS', artist: 'Nova Drift', tag: '24-BIT', bg: 'linear-gradient(145deg, #C8FF3D 0%, #589E0E 60%, #172B04 100%)', accent: '#121E05' },
  ],
  [
    { title: 'CRIMSON', artist: 'Aarav Rao', tag: '3D DSP', bg: 'linear-gradient(145deg, #FF5A79 0%, #A61C45 60%, #3A0817 100%)', accent: '#FFD6DF', vinyl: true },
    { title: 'MONSOON', artist: 'Maya Nair', tag: 'ML', bg: 'linear-gradient(145deg, #8A66E0 0%, #442C99 60%, #180E3E 100%)', accent: '#E8E0FF' },
    { title: 'SUNRISE', artist: 'Arjun & Co', tag: 'FLAC', bg: 'linear-gradient(145deg, #FF8E53 0%, #C83E2B 60%, #4A120E 100%)', accent: '#FFE4D4', vinyl: true },
    { title: 'ARCTIC', artist: 'Pulse Zero', tag: '15-EQ', bg: 'linear-gradient(145deg, #45D9FF 0%, #1A7CB0 60%, #08293E 100%)', accent: '#DCF7FF' },
  ],
  [
    { title: 'NOCTURNE', artist: 'Luna Grey', tag: 'SYNC', bg: 'linear-gradient(145deg, #E8B84B 0%, #9E6814 60%, #382205 100%)', accent: '#FFF2CC' },
    { title: 'NEBULA', artist: 'Vortex Lab', tag: 'FLAC', bg: 'linear-gradient(145deg, #C056F5 0%, #5D1C9E 60%, #20093A 100%)', accent: '#F2DCFF', vinyl: true },
    { title: 'VERDANT', artist: 'Deccan Sound', tag: 'TA', bg: 'linear-gradient(145deg, #3EDB82 0%, #147E44 60%, #062A17 100%)', accent: '#D8FFE8' },
    { title: 'TITAN', artist: 'Bass Dept', tag: 'L/R', bg: 'linear-gradient(145deg, #FF7043 0%, #B8301B 60%, #3B0F09 100%)', accent: '#FFE0D4', vinyl: true },
  ],
  [
    { title: 'DRIFT', artist: 'Kavi Beats', tag: 'HI-RES', bg: 'linear-gradient(145deg, #5CE1E6 0%, #1A839E 60%, #082B36 100%)', accent: '#DDFBFF', vinyl: true },
    { title: 'VELVET', artist: 'Rhea Sen', tag: 'HI', bg: 'linear-gradient(145deg, #F472B6 0%, #A21CAF 60%, #3B0764 100%)', accent: '#FCE7F3' },
    { title: 'STATIC', artist: 'Ozone Collective', tag: 'TTML', bg: 'linear-gradient(145deg, #A3E635 0%, #4D7C0F 60%, #1A2E05 100%)', accent: '#0F1A04', vinyl: true },
    { title: 'AMBER', artist: 'Harshith K', tag: 'TE', bg: 'linear-gradient(145deg, #F59E0B 0%, #B45309 60%, #451A03 100%)', accent: '#FEF3C7' },
  ],
  [
    { title: 'PRISM', artist: 'Studio 09', tag: 'FLAC', bg: 'linear-gradient(145deg, #818CF8 0%, #4338CA 60%, #1E1B4B 100%)', accent: '#E0E7FF', vinyl: true },
    { title: 'CORAL', artist: 'Nila & R', tag: '24-BIT', bg: 'linear-gradient(145deg, #FB7185 0%, #BE123C 60%, #4C0519 100%)', accent: '#FFE4E6' },
    { title: 'ECHO', artist: 'Tidal Wave', tag: 'KN', bg: 'linear-gradient(145deg, #2DD4BF 0%, #0F766E 60%, #042F2E 100%)', accent: '#CCFBF1', vinyl: true },
    { title: 'GOLD', artist: 'Mirage FM', tag: 'MASTER', bg: 'linear-gradient(145deg, #FACC15 0%, #A16207 60%, #422006 100%)', accent: '#1F1202' },
  ],
];

// 5 Crisp Circular Artist Medallions orbiting OUTSIDE the angled onboarding phone
const ARTIST_MEDALLIONS: ArtistMedallion[] = [
  { initials: 'AR', name: 'A.R. Rahman', bg: 'linear-gradient(145deg, #F5A623 0%, #B84C14 100%)', ring: '#FFE08A', lx: '46%', ly: '12%', px: '6%', py: '40%', size: 112, phase: 0.2 },
  { initials: 'PD', name: 'Paal Dabba', bg: 'linear-gradient(145deg, #C8FF3D 0%, #4E9610 100%)', ring: '#E6FF96', lx: '81%', ly: '13%', px: '74%', py: '42%', size: 120, phase: 1.1 },
  { initials: 'SA', name: 'Shreya', bg: 'linear-gradient(145deg, #FF5A79 0%, #9E1848 100%)', ring: '#FFD0DB', lx: '84%', ly: '44%', px: '76%', py: '64%', size: 116, phase: 2.0 },
  { initials: 'AN', name: 'Anirudh', bg: 'linear-gradient(145deg, #45D9FF 0%, #1668B8 100%)', ring: '#C4F6FF', lx: '45%', ly: '68%', px: '7%', py: '67%', size: 110, phase: 2.7 },
  { initials: 'SS', name: 'Sid Sriram', bg: 'linear-gradient(145deg, #A478F5 0%, #4F269E 100%)', ring: '#E4D6FF', lx: '80%', ly: '72%', px: '68%', py: '83%', size: 114, phase: 3.4 },
];

const SPRING_MEDALLION = {
  damping: 10.5,
  stiffness: 195,
  mass: 0.78,
} as const;

export const DiscoveryWallScene: React.FC<{ audioPulse: number; leadInSec?: number }> = ({
  audioPulse,
  leadInSec = 0,
}) => {
  const frame = useCurrentFrame();
  const { fps, width, height, durationInFrames } = useVideoConfig();
  const isPortrait = height > width;
  const t = frame / fps - leadInSec;

  const sceneStart = TIMELINE.conceptAd.scenes.discoveryWall.start; // 4.0s
  const ev = TIMELINE.conceptAd.scenes.discoveryWall.events;
  const beatBLocal = ev.beatBStart - sceneStart; // 2.2s local
  const odoStartLocal = ev.odometerStart - sceneStart; // 2.25s local
  const odoEndLocal = ev.odometerEnd - sceneStart; // 3.05s local

  const enterScale = interpolate(t, [-0.15, 0.55], [1.18, 1.0], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_OUT_EXPO,
  });

  // Beat 2A -> Beat 2B vertical blur-morph transition (zero black frame!)
  const beatAOut = interpolate(t, [beatBLocal - 0.22, beatBLocal + 0.08], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_OUT_EXPO,
  });
  const beatBIn = interpolate(t, [beatBLocal - 0.04, beatBLocal + 0.34], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_OUT_EXPO,
  });

  const hasRealOnboarding = ASSETS_MANIFEST.slots.onboarding.type !== 'fallback';

  const tileSize = isPortrait ? 190 : 210;
  const gap = isPortrait ? 20 : 22;

  const wallDriftY = interpolate(frame, [0, durationInFrames], [0, -108], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });

  const counterBarEnter = interpolate(t, [0.22, 0.62], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_OUT_EXPO,
  });

  const phoneEnter = spring({
    frame: Math.max(0, Math.round(Math.max(0, t + 0.06) * fps)),
    fps,
    config: { damping: 16, stiffness: 135, mass: 0.9 },
  });

  // Continuous gentle 3D tilt sweep on the angled onboarding phone
  const phoneRotY = interpolate(frame, [0, durationInFrames], [-19, -11], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });
  const phoneW = isPortrait ? 430 : 372;
  const phoneH = isPortrait ? 890 : 776;

  return (
    <BlindvfxBackdrop theme="limeWall" audioPulse={audioPulse}>
      <AbsoluteFill
        style={{
          overflow: 'hidden',
          transform: `scale(${enterScale.toFixed(4)})`,
        }}
      >
        {/* Background vibrant 3D tilted album wall texture providing lush bokeh depth */}
        <div
          style={{
            position: 'absolute',
            ...(isPortrait
              ? { left: '-22%', right: '-22%', top: '28%', bottom: '-18%' }
              : { left: '34%', right: '-16%', top: '-20%', bottom: '-20%' }),
            perspective: 1100,
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
            pointerEvents: 'none',
            opacity: hasRealOnboarding ? 0.34 : 0.95,
            filter: hasRealOnboarding ? 'blur(2.5px)' : 'none',
            zIndex: 1,
          }}
        >
          <div
            style={{
              display: 'flex',
              flexDirection: 'column',
              gap,
              transform: `rotateY(${isPortrait ? -10 : -24}deg) rotateX(${isPortrait ? 16 : 10}deg) rotateZ(${isPortrait ? -4 : -6}deg) translateY(${wallDriftY.toFixed(1)}px)`,
              transformStyle: 'preserve-3d',
            }}
          >
            {ALBUM_WALL_ROWS.map((row, rowIdx) => {
              const dir = rowIdx % 2 === 0 ? 1 : -1;
              const shiftX = (t * 50 * dir) % (tileSize + gap);
              const extended = [...row, row[rowIdx % row.length]];
              return (
                <div
                  key={rowIdx}
                  style={{
                    display: 'flex',
                    gap,
                    transform: `translateX(${shiftX.toFixed(1)}px)`,
                  }}
                >
                  {extended.map((tile, colIdx) => (
                    <div
                      key={colIdx}
                      style={{
                        width: tileSize,
                        height: tileSize,
                        borderRadius: 26,
                        background: tile.bg,
                        border: '1.5px solid rgba(255,255,255,0.22)',
                        boxShadow: '0 24px 48px rgba(0,0,0,0.58)',
                        padding: 18,
                        position: 'relative',
                        overflow: 'hidden',
                        flexShrink: 0,
                        display: 'flex',
                        flexDirection: 'column',
                        justifyContent: 'space-between',
                      }}
                    >
                      {tile.vinyl ? (
                        <div
                          style={{
                            position: 'absolute',
                            right: -30,
                            top: -24,
                            width: 112,
                            height: 112,
                            borderRadius: '50%',
                            background:
                              'radial-gradient(circle, rgba(255,255,255,0.26) 0%, rgba(0,0,0,0.34) 38%, rgba(255,255,255,0.1) 66%, transparent 72%)',
                            border: '1px solid rgba(255,255,255,0.24)',
                          }}
                        />
                      ) : null}
                      <div
                        style={{
                          position: 'relative',
                          fontFamily: FONTS.mono,
                          fontSize: 12,
                          fontWeight: 800,
                          letterSpacing: '0.1em',
                          color: tile.accent,
                          opacity: 0.9,
                        }}
                      >
                        {tile.tag}
                      </div>
                      <div style={{ position: 'relative' }}>
                        <div
                          style={{
                            fontFamily: FONTS.display,
                            fontSize: 24,
                            fontWeight: 900,
                            letterSpacing: '-0.03em',
                            color: tile.accent,
                            lineHeight: 0.98,
                          }}
                        >
                          {tile.title}
                        </div>
                        <div
                          style={{
                            fontFamily: FONTS.display,
                            fontSize: 13,
                            fontWeight: 600,
                            color: tile.accent,
                            opacity: 0.78,
                            marginTop: 4,
                          }}
                        >
                          {tile.artist}
                        </div>
                      </div>
                    </div>
                  ))}
                </div>
              );
            })}
          </div>
        </div>

        {/* Real onboarding.mp4 inside a crisp large angled 3D PhoneMediaFrame layered over the wall */}
        {hasRealOnboarding ? (
          <div
            style={{
              position: 'absolute',
              ...(isPortrait
                ? { left: '50%', bottom: 88, transform: `translateX(-50%) translateY(${((1 - phoneEnter) * 70 + Math.sin(t * 2.1) * 8).toFixed(1)}px)` }
                : { left: '66%', top: '50%', transform: `translate(-50%, -50%) translateY(${((1 - phoneEnter) * 60 + Math.sin(t * 2.1) * 9).toFixed(1)}px)` }),
              perspective: 1450,
              zIndex: 3,
              opacity: Math.min(1, 0.35 + phoneEnter * 0.75),
            }}
          >
            <PhoneMediaFrame
              slot="onboarding"
              width={phoneW}
              height={phoneH}
              glowColor="rgba(200, 255, 61, 0.34)"
              cropTopPct={0.044}
              cropBottomPct={0.025}
              style={{
                border: '2px solid rgba(200, 255, 61, 0.48)',
                transform: `rotateY(${phoneRotY.toFixed(2)}deg) rotateX(5deg) rotateZ(-2deg)`,
              }}
            />
          </div>
        ) : null}

        {/* Beat 2B: 5 Crisp Floating Circular Artist Medallions orbiting cleanly around the phone */}
        {t >= beatBLocal - 0.06
          ? ARTIST_MEDALLIONS.map((m, idx) => {
              const delay = beatBLocal + idx * 0.075;
              const pop = spring({
                frame: Math.max(0, Math.round(Math.max(0, t - delay) * fps)),
                fps,
                config: SPRING_MEDALLION,
              });
              const bobY = Math.sin(t * 2.4 + m.phase) * 9;
              const bobX = Math.cos(t * 1.7 + m.phase) * 6;
              const scale = (0.45 + pop * 0.55) * (1 + audioPulse * 0.035);
              return (
                <div
                  key={m.name}
                  style={{
                    position: 'absolute',
                    left: isPortrait ? m.px : m.lx,
                    top: isPortrait ? m.py : m.ly,
                    width: m.size,
                    display: 'flex',
                    flexDirection: 'column',
                    alignItems: 'center',
                    gap: 8,
                    transform: `translate3d(${bobX.toFixed(1)}px, ${bobY.toFixed(1)}px, 0) scale(${scale.toFixed(4)})`,
                    opacity: Math.min(1, pop * 1.25),
                    zIndex: 5,
                    pointerEvents: 'none',
                  }}
                >
                  <div
                    style={{
                      width: m.size,
                      height: m.size,
                      borderRadius: '50%',
                      padding: 4.5,
                      background: `linear-gradient(135deg, ${m.ring} 0%, rgba(255,255,255,0.24) 100%)`,
                      boxShadow: '0 20px 44px rgba(0,0,0,0.68), 0 0 26px rgba(200,255,61,0.2)',
                    }}
                  >
                    <div
                      style={{
                        width: '100%',
                        height: '100%',
                        borderRadius: '50%',
                        background: m.bg,
                        border: '2px solid rgba(5,9,3,0.45)',
                        display: 'flex',
                        alignItems: 'center',
                        justifyContent: 'center',
                        fontFamily: FONTS.display,
                        fontSize: Math.round(m.size * 0.34),
                        fontWeight: 900,
                        letterSpacing: '-0.03em',
                        color: '#FFFFFF',
                        textShadow: '0 4px 14px rgba(0,0,0,0.38)',
                      }}
                    >
                      {m.initials}
                    </div>
                  </div>
                  <div
                    style={{
                      padding: '4px 13px',
                      borderRadius: 999,
                      backgroundColor: 'rgba(8, 12, 6, 0.88)',
                      border: '1px solid rgba(255,255,255,0.24)',
                      fontFamily: FONTS.display,
                      fontSize: 15,
                      fontWeight: 700,
                      color: '#FFFFFF',
                      whiteSpace: 'nowrap',
                      boxShadow: '0 8px 20px rgba(0,0,0,0.5)',
                    }}
                  >
                    {m.name}
                  </div>
                </div>
              );
            })
          : null}

        {/* Soft edge fade solely on the left text side so massive headlines stay 100% crisp */}
        <div
          style={{
            position: 'absolute',
            inset: 0,
            background: isPortrait
              ? 'linear-gradient(180deg, rgba(6,12,4,0.92) 0%, rgba(6,12,4,0.72) 29%, transparent 50%)'
              : 'linear-gradient(90deg, rgba(6,12,4,0.94) 0%, rgba(6,12,4,0.76) 33%, transparent 50%)',
            pointerEvents: 'none',
            zIndex: 4,
          }}
        />

        {/* LEFT 42% (16:9) / TOP (9:16): 2-Beat After Effects Headline Morph */}
        <div
          style={{
            position: 'absolute',
            ...(isPortrait
              ? { top: 108, left: 48, right: 48, display: 'flex', justifyContent: 'center' }
              : { left: 102, top: '50%', transform: 'translateY(-50%)' }),
            zIndex: 6,
          }}
        >
          {/* Beat 2A: Millions of / SONGS + glass counter bar + crisp source line */}
          {beatAOut < 0.995 ? (
            <div
              style={{
                display: 'flex',
                flexDirection: 'column',
                alignItems: isPortrait ? 'center' : 'flex-start',
                opacity: 1 - beatAOut,
                transform: `translateY(${(-beatAOut * 44).toFixed(1)}px)`,
                filter: beatAOut > 0.08 ? `blur(${(beatAOut * 12).toFixed(1)}px)` : 'none',
                position: beatBIn > 0.02 ? 'absolute' : 'relative',
              }}
            >
              <TwoLineHeadline
                line1="Millions of"
                line2="SONGS"
                align={isPortrait ? 'center' : 'left'}
                timeSec={t}
                delaySec={0.04}
                line1Size={isPortrait ? 72 : 84}
                line2Size={isPortrait ? 96 : 122}
                maxWidth={isPortrait ? 940 : 720}
              />

              <div
                style={{
                  marginTop: 26,
                  display: 'flex',
                  flexDirection: 'column',
                  alignItems: isPortrait ? 'center' : 'flex-start',
                  gap: 12,
                  opacity: counterBarEnter,
                  transform: `translateY(${((1 - counterBarEnter) * 16).toFixed(1)}px)`,
                }}
              >
                <div
                  style={{
                    display: 'inline-flex',
                    alignItems: 'center',
                    gap: 12,
                    padding: '13px 26px',
                    borderRadius: 999,
                    backgroundColor: 'rgba(12, 22, 8, 0.86)',
                    border: '1.5px solid rgba(200, 255, 61, 0.48)',
                    boxShadow:
                      'inset 0 1px 0 rgba(255,255,255,0.18), 0 14px 36px rgba(0,0,0,0.48), 0 0 24px rgba(200,255,61,0.14)',
                    fontFamily: FONTS.mono,
                    fontSize: isPortrait ? 20 : 19,
                    fontWeight: 700,
                    letterSpacing: '0.06em',
                    color: '#FFFFFF',
                    whiteSpace: 'nowrap',
                  }}
                >
                  <span
                    style={{
                      width: 10,
                      height: 10,
                      borderRadius: '50%',
                      backgroundColor: '#C8FF3D',
                      boxShadow: '0 0 14px #C8FF3D',
                    }}
                  />
                  <span>Endless Library &middot; Zero Ads</span>
                </div>

                {/* Crisp source line underneath Endless Library · Zero Ads */}
                <div
                  style={{
                    fontFamily: FONTS.mono,
                    fontSize: isPortrait ? 18 : 17.5,
                    fontWeight: 700,
                    letterSpacing: '0.08em',
                    color: 'rgba(255, 255, 255, 0.82)',
                    paddingLeft: isPortrait ? 0 : 8,
                    whiteSpace: 'nowrap',
                  }}
                >
                  YT Music &middot; Spotify &middot; JioSaavn &middot; FLAC
                </div>
              </div>
            </div>
          ) : null}

          {/* Beat 2B: Rolling Odometer 1,000+ / ARTISTS */}
          {beatBIn > 0.005 ? (
            <div
              style={{
                display: 'flex',
                flexDirection: 'column',
                alignItems: isPortrait ? 'center' : 'flex-start',
                opacity: beatBIn,
                transform: `translateY(${((1 - beatBIn) * 44).toFixed(1)}px)`,
                filter: beatBIn < 0.92 ? `blur(${((1 - beatBIn) * 12).toFixed(1)}px)` : 'none',
              }}
            >
              <OdometerCounter
                timeSec={t}
                startSec={odoStartLocal}
                endSec={odoEndLocal}
                from={0}
                to={1000}
                suffix="+"
                fontSize={isPortrait ? 86 : 104}
                color="#C8FF3D"
                fontWeight={900}
                letterSpacing="-0.03em"
                style={{
                  textShadow: '0 10px 40px rgba(200, 255, 61, 0.34)',
                  transformOrigin: isPortrait ? 'center center' : 'left center',
                }}
              />
              <div
                style={{
                  marginTop: 8,
                  fontFamily: FONTS.display,
                  fontSize: isPortrait ? 86 : 108,
                  fontWeight: 800,
                  lineHeight: 0.95,
                  letterSpacing: '0.06em',
                  color: '#FFFFFF',
                  textTransform: 'uppercase',
                  textShadow: '0 12px 42px rgba(0, 0, 0, 0.45)',
                  whiteSpace: 'nowrap',
                }}
              >
                ARTISTS
              </div>
            </div>
          ) : null}
        </div>
      </AbsoluteFill>
    </BlindvfxBackdrop>
  );
};
