import React from 'react';
import {
  Img,
  OffthreadVideo,
  interpolate,
  staticFile,
  useCurrentFrame,
  useVideoConfig,
} from 'remotion';
import { ASSETS_MANIFEST, COLORS, FONTS, SlotName } from '../theme';

interface PhoneMediaFrameProps {
  slot: SlotName;
  width?: number;
  height?: number;
  glowColor?: string;
  accent?: boolean;
  style?: React.CSSProperties;
}

const FALLBACK_ROWS = [
  ['#2A1F18', '#172318', '#1E2430', '#31201B'],
  ['#1E2430', '#322214', '#1A2422', '#261D2A'],
  ['#262417', '#1B222C', '#2E1E1D', '#192620'],
  ['#1B1F2A', '#2B1F19', '#1F291A', '#2D221A'],
];

const LYRIC_WORDS = ['unna', 'patthina', 'paattu', 'kettu', 'parakkuren'];
const EQ_LEVELS = [0.42, 0.62, 0.85, 0.72, 0.56, 0.68, 0.92, 0.78, 0.64, 0.52, 0.76, 0.88, 0.66, 0.48, 0.36];

const FallbackOnboardingUI: React.FC = () => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();
  const t = frame / fps;

  return (
    <div
      style={{
        width: '100%',
        height: '100%',
        backgroundColor: '#0A0807',
        position: 'relative',
        overflow: 'hidden',
        padding: 16,
      }}
    >
      <div style={{ display: 'flex', flexDirection: 'column', gap: 10, transform: 'rotate(-8deg) scale(1.16)' }}>
        {[0, 1, 2, 3, 4, 5, 6, 7].map((rowIdx) => {
          const dir = rowIdx % 2 === 0 ? 1 : -1;
          const shift = ((t * 24 * dir) % 44);
          const palette = FALLBACK_ROWS[rowIdx % FALLBACK_ROWS.length];
          return (
            <div
              key={rowIdx}
              style={{
                display: 'flex',
                gap: 8,
                transform: `translateX(${shift}px)`,
              }}
            >
              {[0, 1, 2, 3, 4].map((col) => (
                <div
                  key={col}
                  style={{
                    width: 68,
                    height: 68,
                    flexShrink: 0,
                    borderRadius: 14,
                    background: `linear-gradient(145deg, ${palette[(col + rowIdx) % 4]}, #0F0D0C)`,
                    border: '1px solid rgba(255,255,255,0.1)',
                    boxShadow: 'inset 0 1px 0 rgba(255,255,255,0.12)',
                  }}
                />
              ))}
            </div>
          );
        })}
      </div>

      {/* Bottom dark glass scrim + Welcome lockup */}
      <div
        style={{
          position: 'absolute',
          inset: 0,
          background:
            'linear-gradient(180deg, rgba(10,8,7,0.12) 0%, rgba(10,8,7,0.52) 52%, rgba(10,8,7,0.96) 86%)',
          display: 'flex',
          flexDirection: 'column',
          justifyContent: 'flex-end',
          alignItems: 'center',
          padding: '0 24px 44px',
          textAlign: 'center',
        }}
      >
        <div
          style={{
            width: 44,
            height: 44,
            borderRadius: 13,
            backgroundColor: COLORS.lime,
            marginBottom: 14,
            boxShadow: `0 8px 28px ${COLORS.limeSoft}`,
          }}
        />
        <div
          style={{
            fontFamily: FONTS.display,
            fontSize: 22,
            fontWeight: 700,
            color: COLORS.ivory,
            letterSpacing: '-0.03em',
          }}
        >
          Ozone Player
        </div>
        <div
          style={{
            fontFamily: FONTS.mono,
            fontSize: 10,
            color: COLORS.stone,
            marginTop: 6,
            letterSpacing: '0.12em',
          }}
        >
          8-ROW DISCOVERY WALL
        </div>
        <div
          style={{
            marginTop: 20,
            width: '100%',
            height: 40,
            borderRadius: 999,
            backgroundColor: COLORS.lime,
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
            fontFamily: FONTS.display,
            fontSize: 12,
            fontWeight: 700,
            color: COLORS.obsidian,
          }}
        >
          Get Started
        </div>
      </div>
    </div>
  );
};

const FallbackNowPlayingUI: React.FC = () => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();
  const t = frame / fps;
  const progress = Math.min(0.82, 0.24 + t * 0.08);

  return (
    <div
      style={{
        width: '100%',
        height: '100%',
        background:
          'radial-gradient(circle at 50% 34%, rgba(245,165,74,0.34), rgba(20,16,12,0.96) 66%)',
        padding: '44px 24px 32px',
        display: 'flex',
        flexDirection: 'column',
        justifyContent: 'space-between',
      }}
    >
      <div style={{ textAlign: 'center' }}>
        <div style={{ fontFamily: FONTS.mono, fontSize: 10, color: COLORS.ivorySoft, letterSpacing: '0.14em' }}>
          NOW PLAYING
        </div>
        <div style={{ fontFamily: FONTS.display, fontSize: 13, fontWeight: 600, color: COLORS.ivory, marginTop: 4 }}>
          Aeroplane (FLAC)
        </div>
      </div>

      {/* Album Cover */}
      <div
        style={{
          width: '100%',
          aspectRatio: '1 / 1',
          borderRadius: 24,
          background:
            'radial-gradient(circle at 38% 35%, #F5B553 0%, #9E5E1E 48%, #1C130B 100%)',
          border: '1px solid rgba(255,255,255,0.18)',
          boxShadow: '0 24px 48px rgba(0,0,0,0.58)',
          position: 'relative',
          overflow: 'hidden',
          display: 'flex',
          alignItems: 'flex-end',
          padding: 18,
        }}
      >
        <div
          style={{
            position: 'absolute',
            top: 12,
            right: 12,
            padding: '4px 10px',
            borderRadius: 999,
            backgroundColor: 'rgba(10,8,7,0.65)',
            border: '1px solid rgba(255,255,255,0.18)',
            fontFamily: FONTS.mono,
            fontSize: 9,
            color: COLORS.lime,
          }}
        >
          24-BIT
        </div>
        <div style={{ fontFamily: FONTS.display, fontSize: 28, fontWeight: 700, color: COLORS.ivory, letterSpacing: '-0.03em' }}>
          Aeroplane
        </div>
      </div>

      {/* Track meta + Wavy Seekbar */}
      <div>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 14 }}>
          <div>
            <div style={{ fontFamily: FONTS.display, fontSize: 17, fontWeight: 700, color: COLORS.ivory }}>
              Aeroplane
            </div>
            <div style={{ fontFamily: FONTS.display, fontSize: 11, color: COLORS.stone, marginTop: 2 }}>
              Paal Dabba · Studio Master
            </div>
          </div>
          <div
            style={{
              width: 30,
              height: 30,
              borderRadius: '50%',
              backgroundColor: 'rgba(200,255,61,0.14)',
              border: `1px solid ${COLORS.limeBorder}`,
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'center',
              color: COLORS.lime,
              fontSize: 13,
            }}
          >
            ♥
          </div>
        </div>

        {/* Animated Wavy Seekbar */}
        <svg width="100%" height="22" viewBox="0 0 260 22" fill="none">
          <line x1="0" y1="11" x2="260" y2="11" stroke="rgba(255,255,255,0.18)" strokeWidth="2.5" strokeLinecap="round" />
          <path
            d={`M0 11 ${Array.from({ length: 18 }, (_, i) => {
              const x = (i / 17) * (progress * 260);
              const y = 11 + Math.sin(t * 7 + i * 0.9) * 3.8;
              return `L${x.toFixed(1)} ${y.toFixed(1)}`;
            }).join(' ')}`}
            stroke={COLORS.ivory}
            strokeWidth="3"
            strokeLinecap="round"
          />
          <circle cx={progress * 260} cy={11} r="5.5" fill={COLORS.lime} />
        </svg>

        {/* Playback Controls */}
        <div style={{ display: 'flex', justifyContent: 'space-around', alignItems: 'center', marginTop: 18 }}>
          <div style={{ width: 12, height: 12, borderRadius: 3, backgroundColor: 'rgba(255,255,255,0.45)' }} />
          <div
            style={{
              width: 52,
              height: 52,
              borderRadius: '50%',
              backgroundColor: COLORS.ivory,
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'center',
              gap: 5,
            }}
          >
            <div style={{ width: 4, height: 16, borderRadius: 2, backgroundColor: COLORS.obsidian }} />
            <div style={{ width: 4, height: 16, borderRadius: 2, backgroundColor: COLORS.obsidian }} />
          </div>
          <div style={{ width: 12, height: 12, borderRadius: 3, backgroundColor: 'rgba(255,255,255,0.45)' }} />
        </div>
      </div>
    </div>
  );
};

const FallbackLyricsUI: React.FC = () => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();
  const t = frame / fps;
  const activeIdx = Math.floor(t * 1.35) % LYRIC_WORDS.length;

  return (
    <div
      style={{
        width: '100%',
        height: '100%',
        background:
          'radial-gradient(circle at 30% 25%, rgba(28,74,56,0.75), rgba(16,13,10,0.98) 72%)',
        padding: '44px 24px 36px',
        display: 'flex',
        flexDirection: 'column',
        justifyContent: 'space-between',
      }}
    >
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
        <span style={{ fontFamily: FONTS.mono, fontSize: 10, color: COLORS.lime, letterSpacing: '0.14em' }}>
          TYPEGARDEN
        </span>
        <span
          style={{
            padding: '4px 10px',
            borderRadius: 999,
            border: `1px solid ${COLORS.rimLight}`,
            fontFamily: FONTS.mono,
            fontSize: 9,
            color: COLORS.ivorySoft,
          }}
        >
          TTML SYNC
        </span>
      </div>

      <div style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
        {LYRIC_WORDS.map((word, idx) => {
          const isActive = idx === activeIdx;
          const isPast = idx < activeIdx;
          return (
            <div
              key={word}
              style={{
                fontFamily: FONTS.display,
                fontSize: isActive ? 32 : 24,
                fontWeight: 700,
                letterSpacing: '-0.03em',
                color: isActive ? COLORS.ivory : isPast ? 'rgba(245,241,235,0.44)' : 'rgba(245,241,235,0.2)',
                transform: `translateX(${isActive ? 8 : 0}px) scale(${isActive ? 1.03 : 1})`,
                textShadow: isActive ? `0 0 28px rgba(200,255,61,0.45)` : 'none',
                transition: 'all 0.2s ease',
              }}
            >
              {word}
              {isActive ? (
                <span
                  style={{
                    display: 'inline-block',
                    width: 7,
                    height: 7,
                    borderRadius: '50%',
                    backgroundColor: COLORS.lime,
                    marginLeft: 10,
                    verticalAlign: 'middle',
                  }}
                />
              ) : null}
            </div>
          );
        })}
      </div>

      <div>
        <div style={{ height: 3, borderRadius: 999, backgroundColor: 'rgba(255,255,255,0.14)', overflow: 'hidden' }}>
          <div
            style={{
              height: '100%',
              width: `${28 + ((t * 14) % 58)}%`,
              backgroundColor: COLORS.lime,
            }}
          />
        </div>
        <div style={{ fontFamily: FONTS.mono, fontSize: 10, color: COLORS.stone, marginTop: 10, letterSpacing: '0.1em' }}>
          MILLISECOND WORD HIGHLIGHT
        </div>
      </div>
    </div>
  );
};

const FallbackLanguageSwitchUI: React.FC = () => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();
  const langs = ['Telugu', 'Malayalam', 'Tamil', 'Hindi', 'Kannada'];
  const codes = ['TE', 'ML', 'TA', 'HI', 'KN'];
  const activeIdx = Math.floor((frame / fps) * 1.4) % langs.length;

  return (
    <div
      style={{
        width: '100%',
        height: '100%',
        background: 'linear-gradient(180deg, #1B1510 0%, #0A0807 100%)',
        padding: '44px 20px 28px',
        display: 'flex',
        flexDirection: 'column',
        justifyContent: 'space-between',
      }}
    >
      <div
        style={{
          padding: 14,
          borderRadius: 18,
          backgroundColor: 'rgba(255,255,255,0.05)',
          border: `1px solid ${COLORS.rimLight}`,
          display: 'flex',
          alignItems: 'center',
          gap: 12,
        }}
      >
        <div
          style={{
            width: 44,
            height: 44,
            borderRadius: 10,
            background: 'linear-gradient(135deg, #D9822B, #2A190B)',
          }}
        />
        <div>
          <div style={{ fontFamily: FONTS.display, fontSize: 13, fontWeight: 700, color: COLORS.ivory }}>
            Pan-Indian Edition
          </div>
          <div style={{ fontFamily: FONTS.mono, fontSize: 10, color: COLORS.lime }}>
            01:24 &middot; LOCKED SYNC
          </div>
        </div>
      </div>

      <div style={{ display: 'flex', flexDirection: 'column', gap: 9 }}>
        <div style={{ fontFamily: FONTS.mono, fontSize: 10, color: COLORS.stone, letterSpacing: '0.16em', marginBottom: 4 }}>
          SWITCH EDITION
        </div>
        {langs.map((label, idx) => {
          const isActive = idx === activeIdx;
          return (
            <div
              key={codes[idx]}
              style={{
                padding: '12px 14px',
                borderRadius: 14,
                backgroundColor: isActive ? COLORS.limeSoft : 'rgba(255,255,255,0.035)',
                border: `1px solid ${isActive ? COLORS.limeBorder : 'rgba(255,255,255,0.08)'}`,
                display: 'flex',
                justifyContent: 'space-between',
                alignItems: 'center',
              }}
            >
              <span
                style={{
                  fontFamily: FONTS.display,
                  fontSize: 14,
                  fontWeight: 600,
                  color: isActive ? COLORS.ivory : COLORS.stone,
                }}
              >
                {label}
              </span>
              <span
                style={{
                  fontFamily: FONTS.mono,
                  fontSize: 11,
                  fontWeight: 700,
                  color: isActive ? COLORS.lime : COLORS.stoneMuted,
                }}
              >
                {codes[idx]}
              </span>
            </div>
          );
        })}
      </div>

      <div style={{ fontFamily: FONTS.mono, fontSize: 9.5, color: COLORS.stone, textAlign: 'center', letterSpacing: '0.1em' }}>
        JIOSAAVN 320 KBPS ROUTING
      </div>
    </div>
  );
};

const FallbackDualPlayUI: React.FC = () => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();
  const t = frame / fps;

  return (
    <div
      style={{
        width: '100%',
        height: '100%',
        background: 'linear-gradient(180deg, #13150F 0%, #0A0807 100%)',
        padding: '44px 20px 28px',
        display: 'flex',
        flexDirection: 'column',
        justifyContent: 'space-between',
      }}
    >
      <div style={{ fontFamily: FONTS.mono, fontSize: 10, color: COLORS.lime, letterSpacing: '0.15em', textAlign: 'center' }}>
        DUAL PLAY &middot; OZONE-DSP
      </div>

      <div style={{ display: 'flex', flexDirection: 'column', gap: 12 }}>
        {[
          { ch: 'L', title: 'Deck A', sub: 'Left Earbud · 100%' },
          { ch: 'R', title: 'Deck B', sub: 'Right Earbud · 100%' },
        ].map((deck, idx) => (
          <div
            key={deck.ch}
            style={{
              padding: 14,
              borderRadius: 16,
              backgroundColor: 'rgba(255,255,255,0.04)',
              border: `1px solid ${idx === 0 ? COLORS.limeBorder : COLORS.rimLight}`,
            }}
          >
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
              <span style={{ fontFamily: FONTS.display, fontSize: 14, fontWeight: 700, color: COLORS.ivory }}>
                {deck.title}
              </span>
              <span
                style={{
                  fontFamily: FONTS.mono,
                  fontSize: 10,
                  fontWeight: 700,
                  padding: '2px 8px',
                  borderRadius: 6,
                  backgroundColor: COLORS.limeSoft,
                  color: COLORS.lime,
                }}
              >
                CH {deck.ch}
              </span>
            </div>
            <div style={{ fontFamily: FONTS.mono, fontSize: 9.5, color: COLORS.stone, marginTop: 4 }}>
              {deck.sub}
            </div>
          </div>
        ))}
      </div>

      {/* 15-band EQ */}
      <div style={{ display: 'flex', alignItems: 'flex-end', gap: 4, height: 84, padding: '0 4px' }}>
        {EQ_LEVELS.map((base, i) => {
          const val = Math.max(0.18, Math.min(1, base + Math.sin(t * 5 + i * 0.55) * 0.22));
          return (
            <div
              key={i}
              style={{
                flex: 1,
                height: `${val * 100}%`,
                borderRadius: 999,
                background: i % 3 === 0 ? COLORS.lime : 'rgba(245,241,235,0.68)',
              }}
            />
          );
        })}
      </div>
    </div>
  );
};

const FallbackTogetherUI: React.FC = () => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();
  const t = frame / fps;

  return (
    <div
      style={{
        width: '100%',
        height: '100%',
        background: 'radial-gradient(circle at 50% 45%, rgba(200,255,61,0.12), #0A0807 68%)',
        padding: '44px 20px 28px',
        display: 'flex',
        flexDirection: 'column',
        justifyContent: 'space-between',
        alignItems: 'center',
      }}
    >
      <div style={{ fontFamily: FONTS.mono, fontSize: 10, color: COLORS.lime, letterSpacing: '0.15em' }}>
        LAN RADAR &middot; LIVE
      </div>

      <div style={{ position: 'relative', width: 170, height: 170, display: 'grid', placeItems: 'center' }}>
        {[0, 1, 2].map((ring) => {
          const p = (t * 0.65 + ring * 0.33) % 1;
          return (
            <div
              key={ring}
              style={{
                position: 'absolute',
                width: 48 + p * 130,
                height: 48 + p * 130,
                borderRadius: '50%',
                border: `1.5px solid rgba(200,255,61,${(1 - p) * 0.65})`,
              }}
            />
          );
        })}
        <div
          style={{
            width: 34,
            height: 34,
            borderRadius: '50%',
            backgroundColor: COLORS.lime,
            boxShadow: `0 0 24px ${COLORS.lime}`,
          }}
        />
      </div>

      <div style={{ textAlign: 'center' }}>
        <div style={{ fontFamily: FONTS.display, fontSize: 16, fontWeight: 700, color: COLORS.ivory }}>
          Room #849-204
        </div>
        <div style={{ fontFamily: FONTS.mono, fontSize: 9.5, color: COLORS.stone, marginTop: 4 }}>
          NsdManager &middot; Synced
        </div>
      </div>
    </div>
  );
};

function renderFallback(slot: SlotName): React.ReactNode {
  switch (slot) {
    case 'onboarding':
      return <FallbackOnboardingUI />;
    case 'now-playing':
      return <FallbackNowPlayingUI />;
    case 'lyrics':
      return <FallbackLyricsUI />;
    case 'language-switch':
      return <FallbackLanguageSwitchUI />;
    case 'dual-play':
      return <FallbackDualPlayUI />;
    case 'together':
      return <FallbackTogetherUI />;
  }
}

export const PhoneMediaFrame: React.FC<PhoneMediaFrameProps> = ({
  slot,
  width = 360,
  height = 760,
  glowColor = 'rgba(200, 255, 61, 0.22)',
  accent = false,
  style,
}) => {
  const frame = useCurrentFrame();
  const { durationInFrames } = useVideoConfig();
  const entry = ASSETS_MANIFEST.slots[slot];

  const sheenPos = interpolate(frame, [0, durationInFrames], [-120, 220], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });

  const mediaContent =
    entry && entry.type === 'video' && entry.src ? (
      <OffthreadVideo
        src={staticFile(entry.src)}
        muted
        style={{ width: '100%', height: '100%', objectFit: 'cover' }}
      />
    ) : entry && entry.type === 'image' && entry.src ? (
      <Img
        src={staticFile(entry.src)}
        style={{ width: '100%', height: '100%', objectFit: 'cover' }}
      />
    ) : (
      renderFallback(slot)
    );

  return (
    <div
      style={{
        position: 'relative',
        width,
        height,
        borderRadius: 48,
        padding: 10,
        background: 'linear-gradient(145deg, #2D2925 0%, #141210 50%, #0A0807 100%)',
        border: `1.5px solid ${accent ? COLORS.limeBorder : COLORS.rimBright}`,
        boxShadow: `inset 1.5px 1.5px 0 rgba(255,255,255,0.28), 0 38px 90px rgba(0,0,0,0.72), 0 0 85px ${glowColor}`,
        overflow: 'hidden',
        flexShrink: 0,
        ...style,
      }}
    >
      {/* Screen viewport */}
      <div
        style={{
          width: '100%',
          height: '100%',
          borderRadius: 38,
          overflow: 'hidden',
          backgroundColor: '#0A0807',
          position: 'relative',
        }}
      >
        {mediaContent}

        {/* Moving diagonal specular glass reflection */}
        <div
          style={{
            position: 'absolute',
            inset: 0,
            background: `linear-gradient(118deg, transparent ${sheenPos - 28}%, rgba(255,255,255,0.08) ${sheenPos}%, transparent ${sheenPos + 28}%)`,
            pointerEvents: 'none',
          }}
        />
      </div>

      {/* Subtle punch-hole camera */}
      <div
        style={{
          position: 'absolute',
          top: 22,
          left: '50%',
          transform: 'translateX(-50%)',
          width: 11,
          height: 11,
          borderRadius: '50%',
          backgroundColor: '#050505',
          border: '1px solid rgba(255,255,255,0.16)',
          pointerEvents: 'none',
        }}
      />
    </div>
  );
};
