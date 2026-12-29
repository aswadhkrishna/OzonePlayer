import React from 'react';
import {
  AbsoluteFill,
  Audio,
  Img,
  OffthreadVideo,
  Sequence,
  interpolate,
  spring,
  staticFile,
  useCurrentFrame,
  useVideoConfig,
} from 'remotion';
import { FilmGrain } from './components/FilmGrain';
import { LimeOrbBackdrop } from './components/LimeOrbBackdrop';
import {
  ASSETS_MANIFEST,
  COLORS,
  EASE_OUT_EXPO,
  FONTS,
  LOGO_ASSETS,
  LyricsClipSlot,
  PromoProps,
  SPRING_SNAPPY,
  TIMELINE,
} from './theme';

interface StyleItem {
  id: string;
  slot: string;
  index: string;
  label: string;
  subtitle: string;
}

const SAMPLE_LINES = ['unna', 'patthina', 'paattu', 'parakkuren'];

const StylePreviewCard: React.FC<{ item: StyleItem; idx: number }> = ({ item, idx }) => {
  const frame = useCurrentFrame();
  const { fps, width, height } = useVideoConfig();
  const isPortrait = height > width;
  const t = frame / fps;

  const entry = ASSETS_MANIFEST.lyricsClips?.[item.slot as LyricsClipSlot];
  const realClipSrc = entry && entry.type !== 'fallback' && entry.src ? entry.src : null;
  const realClipType = realClipSrc && entry ? entry.type : null;

  const pop = spring({ frame, fps, config: SPRING_SNAPPY });
  const activeWord = Math.floor(t * 1.65) % SAMPLE_LINES.length;

  const accentPalette = [
    '#98F446',
    '#CBFE96',
    '#F5B4C6',
    '#F5D487',
    '#85E8FF',
    '#FF6B6B',
    '#B8E986',
    '#F5F1EB',
    '#D4FF5E',
    '#A8FF3E',
  ];
  const accent = accentPalette[idx % accentPalette.length];

  const cardW = isPortrait ? 600 : 470;
  const cardH = isPortrait ? 1040 : 810;

  return (
    <LimeOrbBackdrop preset={idx % 2 === 0 ? 'discovery' : 'language'} audioPulse={0.18}>
      <AbsoluteFill
        style={{
          display: 'flex',
          flexDirection: isPortrait ? 'column' : 'row',
          alignItems: 'center',
          justifyContent: isPortrait ? 'center' : 'space-between',
          gap: isPortrait ? 56 : 76,
          padding: isPortrait ? '96px 64px' : '0 132px',
        }}
      >
        {/* Left/Top Style Meta */}
        <div
          style={{
            flex: isPortrait ? 'none' : 1,
            display: 'flex',
            flexDirection: 'column',
            alignItems: isPortrait ? 'center' : 'flex-start',
            textAlign: isPortrait ? 'center' : 'left',
          }}
        >
          <div
            style={{
              display: 'inline-flex',
              alignItems: 'center',
              gap: 12,
              padding: '8px 18px',
              borderRadius: 999,
              backgroundColor: 'rgba(12,18,8,0.72)',
              border: `1px solid ${COLORS.limeBorder}`,
              fontFamily: FONTS.mono,
              fontSize: 16,
              fontWeight: 700,
              color: COLORS.lime,
              letterSpacing: '0.16em',
            }}
          >
            <Img
              src={staticFile(LOGO_ASSETS.icon)}
              style={{ width: 22, height: 22, borderRadius: 6 }}
            />
            <span>{item.index} / 10</span>
          </div>

          <h2
            style={{
              margin: '20px 0 0',
              fontFamily: FONTS.display,
              fontSize: isPortrait ? 76 : 84,
              fontWeight: 800,
              letterSpacing: '0.06em',
              lineHeight: 1.0,
              color: COLORS.ivory,
              transform: `translateY(${(1 - pop) * 28}px)`,
              opacity: pop,
            }}
          >
            {item.label}
          </h2>

          <div
            style={{
              marginTop: 14,
              fontFamily: FONTS.display,
              fontSize: isPortrait ? 32 : 30,
              fontWeight: 600,
              color: accent,
              opacity: interpolate(t, [0.1, 0.4], [0, 1], {
                extrapolateLeft: 'clamp',
                extrapolateRight: 'clamp',
                easing: EASE_OUT_EXPO,
              }),
            }}
          >
            {item.subtitle}
          </div>

          {/* 10-dot progress rail */}
          <div style={{ display: 'flex', gap: 10, marginTop: 32 }}>
            {TIMELINE.lyricsShowcase.styles.map((s, i) => (
              <div
                key={s.id}
                style={{
                  width: i === idx ? 38 : 10,
                  height: 10,
                  borderRadius: 999,
                  backgroundColor:
                    i === idx ? COLORS.lime : i < idx ? 'rgba(152,244,70,0.42)' : 'rgba(255,255,255,0.18)',
                }}
              />
            ))}
          </div>
        </div>

        {/* Right/Bottom Phone Showcase Card */}
        <div
          style={{
            width: cardW,
            height: cardH,
            borderRadius: 48,
            padding: 10,
            background: 'linear-gradient(145deg, #273021 0%, #0F140B 52%, #070904 100%)',
            border: `1.5px solid ${COLORS.limeBorder}`,
            boxShadow: `0 42px 96px rgba(0,0,0,0.78), 0 0 70px rgba(152,244,70,0.22)`,
            transform: `scale(${0.92 + pop * 0.08}) rotateY(${isPortrait ? 0 : -10}deg)`,
            overflow: 'hidden',
            flexShrink: 0,
          }}
        >
          <div
            style={{
              width: '100%',
              height: '100%',
              borderRadius: 38,
              overflow: 'hidden',
              backgroundColor: COLORS.obsidian,
              position: 'relative',
              display: 'flex',
              flexDirection: 'column',
              justifyContent: 'center',
              padding: realClipSrc ? 0 : '48px 34px',
            }}
          >
            {realClipSrc ? (
              realClipType === 'video' ? (
                <OffthreadVideo
                  src={staticFile(realClipSrc)}
                  muted
                  style={{
                    width: '100%',
                    height: '100%',
                    objectFit: 'cover',
                    transform: 'scale(1.07)',
                  }}
                />
              ) : (
                <Img
                  src={staticFile(realClipSrc)}
                  style={{
                    width: '100%',
                    height: '100%',
                    objectFit: 'cover',
                    transform: 'scale(1.07)',
                  }}
                />
              )
            ) : (
              <div
                style={{
                  display: 'flex',
                  flexDirection: 'column',
                  gap: 24,
                  alignItems: item.id === 'polarity-cut' ? 'center' : 'flex-start',
                }}
              >
                <div
                  style={{
                    position: 'absolute',
                    inset: 0,
                    background:
                      item.id === 'polarity-cut' && activeWord % 2 === 1
                        ? accent
                        : `radial-gradient(circle at 35% 30%, ${accent}33, #070904 72%)`,
                  }}
                />
                {SAMPLE_LINES.map((word, wIdx) => {
                  const isActive = wIdx === activeWord;
                  const inverted = item.id === 'polarity-cut' && activeWord % 2 === 1;
                  return (
                    <div
                      key={word}
                      style={{
                        position: 'relative',
                        fontFamily: FONTS.display,
                        fontSize: isActive ? (isPortrait ? 58 : 48) : isPortrait ? 38 : 32,
                        fontWeight: 800,
                        letterSpacing: item.id === 'kinetic-3d' ? '0.06em' : '-0.03em',
                        color: inverted
                          ? COLORS.obsidian
                          : isActive
                            ? COLORS.ivory
                            : 'rgba(245,241,235,0.28)',
                        textShadow:
                          isActive && !inverted ? `0 0 28px ${accent}AA` : 'none',
                        transform:
                          item.id === 'z-axis-tunnel'
                            ? `scale(${isActive ? 1.12 : 0.86})`
                            : item.id === 'sonic-glitch' && isActive
                              ? `translateX(${Math.sin(t * 28) * 6}px)`
                              : `translateX(${isActive ? 12 : 0}px)`,
                      }}
                    >
                      {word}
                    </div>
                  );
                })}
              </div>
            )}
          </div>
        </div>
      </AbsoluteFill>
    </LimeOrbBackdrop>
  );
};

export const OzoneLyricsShowcase: React.FC<PromoProps> = () => {
  const { fps } = useVideoConfig();
  const perStyleFrames = Math.round(TIMELINE.lyricsShowcase.perStyleSec * fps);

  return (
    <AbsoluteFill style={{ backgroundColor: COLORS.obsidian }}>
      {TIMELINE.lyricsShowcase.styles.map((item, idx) => (
        <Sequence
          key={item.id}
          from={idx * perStyleFrames}
          durationInFrames={perStyleFrames}
        >
          <StylePreviewCard item={item} idx={idx} />
        </Sequence>
      ))}

      {ASSETS_MANIFEST.hasLyricsSfx && ASSETS_MANIFEST.lyricsSfxSrc ? (
        <Audio src={staticFile(ASSETS_MANIFEST.lyricsSfxSrc)} volume={0.92} />
      ) : null}

      <FilmGrain opacity={0.03} />
    </AbsoluteFill>
  );
};
