import React from 'react';
import {
  AbsoluteFill,
  Img,
  OffthreadVideo,
  interpolate,
  staticFile,
  useCurrentFrame,
  useVideoConfig,
} from 'remotion';
import { BlindvfxBackdrop } from '../components/BlindvfxBackdrop';
import { TwoLineHeadline } from '../components/TwoLineHeadline';
import { ASSETS_MANIFEST, EASE_OUT_EXPO, FONTS } from '../theme';

interface AlbumTile {
  title: string;
  artist: string;
  tag: string;
  bg: string;
  accent: string;
  vinyl?: boolean;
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

export const DiscoveryWallScene: React.FC<{ audioPulse: number; leadInSec?: number }> = ({
  audioPulse,
  leadInSec = 0,
}) => {
  const frame = useCurrentFrame();
  const { fps, width, height, durationInFrames } = useVideoConfig();
  const isPortrait = height > width;
  const t = frame / fps - leadInSec;

  // Smooth zoom-settle receiving Scene 1's zoom-through push
  const enterScale = interpolate(t, [-0.15, 0.55], [1.2, 1.0], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_OUT_EXPO,
  });

  // Check if user provided a real onboarding screen recording/image
  const obEntry = ASSETS_MANIFEST.slots.onboarding;
  const hasRealOnboarding = obEntry && obEntry.type !== 'fallback' && obEntry.src;

  const tileSize = isPortrait ? 196 : 218;
  const gap = isPortrait ? 20 : 24;

  // Gentle diagonal continuous dolly drift across the wall
  const wallDriftY = interpolate(frame, [0, durationInFrames], [0, -84], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });

  return (
    <BlindvfxBackdrop theme="limeWall" audioPulse={audioPulse}>
      <AbsoluteFill
        style={{
          overflow: 'hidden',
          transform: `scale(${enterScale.toFixed(4)})`,
        }}
      >
        {/* RIGHT 58% (16:9) / BOTTOM (9:16): FRAMELESS 3D Tilted Floating Cover Wall — NO PHONE! */}
        <div
          style={{
            position: 'absolute',
            ...(isPortrait
              ? { left: '-18%', right: '-18%', top: '34%', bottom: '-14%' }
              : { left: '37%', right: '-14%', top: '-18%', bottom: '-18%' }),
            perspective: 1100,
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
            pointerEvents: 'none',
            zIndex: 2,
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
              const shiftX = (t * 48 * dir) % (tileSize + gap);
              // Render 5 tiles per row (wrapping cleanly for wide bleed past edges)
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
                  {extended.map((tile, colIdx) => {
                    const useReal = hasRealOnboarding && rowIdx === 2 && colIdx === 2;
                    return (
                      <div
                        key={colIdx}
                        style={{
                          width: tileSize,
                          height: tileSize,
                          borderRadius: 28,
                          background: tile.bg,
                          border: '1.5px solid rgba(255,255,255,0.24)',
                          boxShadow:
                            '0 28px 56px rgba(0,0,0,0.62), inset 0 1.5px 0 rgba(255,255,255,0.34)',
                          padding: useReal ? 0 : 20,
                          position: 'relative',
                          overflow: 'hidden',
                          flexShrink: 0,
                          display: 'flex',
                          flexDirection: 'column',
                          justifyContent: 'space-between',
                        }}
                      >
                        {useReal ? (
                          obEntry.type === 'video' ? (
                            <OffthreadVideo
                              src={staticFile(obEntry.src!)}
                              muted
                              style={{ width: '100%', height: '100%', objectFit: 'cover' }}
                            />
                          ) : (
                            <Img
                              src={staticFile(obEntry.src!)}
                              style={{ width: '100%', height: '100%', objectFit: 'cover' }}
                            />
                          )
                        ) : (
                          <>
                            {/* Crisp poster vinyl disc or geometric highlight */}
                            {tile.vinyl ? (
                              <div
                                style={{
                                  position: 'absolute',
                                  right: -34,
                                  top: -26,
                                  width: 118,
                                  height: 118,
                                  borderRadius: '50%',
                                  background:
                                    'radial-gradient(circle, rgba(255,255,255,0.28) 0%, rgba(0,0,0,0.35) 38%, rgba(255,255,255,0.12) 66%, transparent 72%)',
                                  border: '1px solid rgba(255,255,255,0.28)',
                                }}
                              />
                            ) : null}

                            <div
                              style={{
                                position: 'relative',
                                alignSelf: 'flex-start',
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
                                  fontSize: isPortrait ? 24 : 26,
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
                                  fontSize: 14,
                                  fontWeight: 600,
                                  color: tile.accent,
                                  opacity: 0.78,
                                  marginTop: 5,
                                }}
                              >
                                {tile.artist}
                              </div>
                            </div>
                          </>
                        )}
                      </div>
                    );
                  })}
                </div>
              );
            })}
          </div>
        </div>

        {/* Soft edge fade solely on the left text side so headline reads at 100% contrast */}
        <div
          style={{
            position: 'absolute',
            inset: 0,
            background: isPortrait
              ? 'linear-gradient(180deg, rgba(6,12,4,0.92) 0%, rgba(6,12,4,0.72) 32%, transparent 58%)'
              : 'linear-gradient(90deg, rgba(6,12,4,0.92) 0%, rgba(6,12,4,0.78) 34%, transparent 56%)',
            pointerEvents: 'none',
            zIndex: 3,
          }}
        />

        {/* LEFT 42% (16:9) / TOP (9:16): Massive Bold 2-Line Typography (ZERO tiny pill!) */}
        <div
          style={{
            position: 'absolute',
            ...(isPortrait
              ? { top: 140, left: 60, right: 60, display: 'flex', justifyContent: 'center' }
              : { left: 108, top: '50%', transform: 'translateY(-50%)' }),
            zIndex: 5,
          }}
        >
          <TwoLineHeadline
            line1="Discover"
            line2="YOUR WORLD"
            align={isPortrait ? 'center' : 'left'}
            timeSec={t}
            delaySec={0.04}
            maxWidth={isPortrait ? 940 : 760}
          />
        </div>
      </AbsoluteFill>
    </BlindvfxBackdrop>
  );
};
