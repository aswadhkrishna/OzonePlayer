import React from 'react';
import {
  Img,
  OffthreadVideo,
  interpolate,
  staticFile,
  useCurrentFrame,
  useVideoConfig,
} from 'remotion';
import {
  ASSETS_MANIFEST,
  COLORS,
  FONTS,
  LOGO_ASSETS,
  LyricsClipSlot,
  SlotName,
} from '../theme';

interface PhoneMediaFrameProps {
  slot: SlotName;
  overrideClip?: LyricsClipSlot;
  width?: number;
  height?: number;
  glowColor?: string;
  accent?: boolean;
  /** Automatically zoom-crop out Android top status bar & bottom gesture pill on real captures */
  autoCropChrome?: boolean;
  /** Exact top crop ratio (default 0.044 hides Android status bar clock/battery) */
  cropTopPct?: number;
  /** Exact bottom crop ratio (default 0.025 hides Android navigation gesture pill) */
  cropBottomPct?: number;
  /** Start offset in seconds for video captures */
  startFromSec?: number;
  style?: React.CSSProperties;
}

const FALLBACK_ROWS = [
  [
    ['#E86A33', '#6E1E12'],
    ['#2E5FD4', '#0F1B4C'],
    ['#1B998B', '#0B3330'],
    ['#C93B72', '#47122A'],
  ],
  [
    ['#F0A830', '#5E320C'],
    ['#7C5CE6', '#261858'],
    ['#D94B43', '#4E1418'],
    ['#29A3C7', '#0D364D'],
  ],
  [
    ['#3BB273', '#103B26'],
    ['#E06D53', '#521E1A'],
    ['#546DE5', '#1C245A'],
    ['#D99B26', '#4A300B'],
  ],
  [
    ['#A450E0', '#331654'],
    ['#22B8A6', '#0A3C38'],
    ['#E85D75', '#521828'],
    ['#4E89E8', '#152A54'],
  ],
];

const FALLBACK_LABELS = ['LOSSLESS', 'TTML', '3D DSP', 'FLAC', 'STUDIO', 'HI-RES', 'SYNC', 'OZONE'];
const LYRIC_WORDS = ['unna', 'patthina', 'paattu', 'kettu', 'parakkuren'];
const EQ_LEVELS = [0.42, 0.62, 0.85, 0.72, 0.56, 0.68, 0.92, 0.78, 0.64, 0.52, 0.76, 0.88, 0.66, 0.48, 0.36];

// Interpolate RGB between Ozone Lime (#B8F726) and Ice Cyan (#45D9FF)
function lerpLimeCyan(ratio: number): string {
  const t = Math.max(0, Math.min(1, ratio));
  const r = Math.round(184 + (69 - 184) * t);
  const g = Math.round(247 + (217 - 247) * t);
  const b = Math.round(38 + (255 - 38) * t);
  return `rgb(${r}, ${g}, ${b})`;
}

const FallbackOnboardingUI: React.FC = () => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();
  const t = frame / fps;

  return (
    <div
      style={{
        width: '100%',
        height: '100%',
        backgroundColor: COLORS.obsidian,
        position: 'relative',
        overflow: 'hidden',
        padding: 12,
      }}
    >
      <div
        style={{
          display: 'flex',
          flexDirection: 'column',
          gap: 9,
          transform: 'rotate(-9deg) scale(1.18) translateY(-16px)',
        }}
      >
        {[0, 1, 2, 3, 4, 5, 6, 7].map((rowIdx) => {
          const dir = rowIdx % 2 === 0 ? 1 : -1;
          const shift = (t * 28 * dir) % 48;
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
              {[0, 1, 2, 3, 4].map((col) => {
                const [cTop, cBot] = palette[(col + rowIdx) % 4];
                const isLit = (rowIdx + col) % 4 === 0;
                return (
                  <div
                    key={col}
                    style={{
                      width: 68,
                      height: 68,
                      flexShrink: 0,
                      borderRadius: 14,
                      background: `radial-gradient(circle at 28% 24%, ${cTop} 0%, ${cBot} 78%, #070709 100%)`,
                      border: `1px solid ${isLit ? 'rgba(255,255,255,0.28)' : 'rgba(255,255,255,0.12)'}`,
                      boxShadow: `inset 0 1px 0 rgba(255,255,255,0.2), 0 6px 14px rgba(0,0,0,0.35)`,
                      display: 'flex',
                      flexDirection: 'column',
                      justifyContent: 'space-between',
                      padding: 6,
                      position: 'relative',
                      overflow: 'hidden',
                    }}
                  >
                    {/* Tiny vinyl/cover highlight ring */}
                    <div
                      style={{
                        width: 18,
                        height: 18,
                        borderRadius: '50%',
                        background: 'rgba(255,255,255,0.18)',
                        border: '1px solid rgba(255,255,255,0.24)',
                        alignSelf: 'flex-end',
                      }}
                    />
                    {isLit ? (
                      <span
                        style={{
                          fontFamily: FONTS.mono,
                          fontSize: 7.5,
                          fontWeight: 800,
                          color: COLORS.ivoryBright,
                          letterSpacing: '0.06em',
                          textShadow: '0 1px 4px rgba(0,0,0,0.6)',
                        }}
                      >
                        {FALLBACK_LABELS[(rowIdx + col) % FALLBACK_LABELS.length]}
                      </span>
                    ) : (
                      <div
                        style={{
                          width: '58%',
                          height: 4,
                          borderRadius: 99,
                          backgroundColor: 'rgba(255,255,255,0.28)',
                        }}
                      />
                    )}
                  </div>
                );
              })}
            </div>
          );
        })}
      </div>

      {/* Bottom dark glass scrim + Real Logo Welcome lockup */}
      <div
        style={{
          position: 'absolute',
          inset: 0,
          background:
            'linear-gradient(180deg, rgba(7,7,9,0.08) 0%, rgba(7,7,9,0.48) 50%, rgba(7,7,9,0.96) 84%)',
          display: 'flex',
          flexDirection: 'column',
          justifyContent: 'flex-end',
          alignItems: 'center',
          padding: '0 22px 42px',
          textAlign: 'center',
        }}
      >
        <Img
          src={staticFile(LOGO_ASSETS.icon)}
          style={{
            width: 52,
            height: 52,
            borderRadius: 14,
            marginBottom: 12,
            boxShadow: `0 10px 30px ${COLORS.limeGlow}`,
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
            fontSize: 9.5,
            color: COLORS.lime,
            marginTop: 5,
            letterSpacing: '0.14em',
          }}
        >
          8-ROW DISCOVERY WALL
        </div>
        <div
          style={{
            marginTop: 18,
            width: '100%',
            height: 40,
            borderRadius: 999,
            backgroundColor: COLORS.lime,
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
            fontFamily: FONTS.display,
            fontSize: 12,
            fontWeight: 800,
            color: COLORS.obsidian,
            letterSpacing: '0.02em',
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
  const progress = Math.min(0.84, 0.28 + t * 0.12);

  return (
    <div
      style={{
        width: '100%',
        height: '100%',
        background:
          'radial-gradient(circle at 50% 30%, rgba(245,166,35,0.40) 0%, rgba(196,94,26,0.22) 38%, rgba(10,9,10,0.98) 76%)',
        padding: '44px 24px 32px',
        display: 'flex',
        flexDirection: 'column',
        justifyContent: 'space-between',
      }}
    >
      <div style={{ textAlign: 'center' }}>
        <div style={{ fontFamily: FONTS.mono, fontSize: 10, color: COLORS.amber, letterSpacing: '0.16em', fontWeight: 700 }}>
          LIVING GLOW &middot; ACTIVE
        </div>
        <div style={{ fontFamily: FONTS.display, fontSize: 13, fontWeight: 600, color: COLORS.ivory, marginTop: 4 }}>
          Aeroplane (FLAC)
        </div>
      </div>

      {/* Warm Sunset Amber Album Cover with soft golden breathing halo */}
      <div
        style={{
          width: '100%',
          aspectRatio: '1 / 1',
          borderRadius: 24,
          background:
            'radial-gradient(circle at 62% 34%, #FFD97D 0%, #F5A623 28%, #C45E1A 58%, #3B1810 86%, #120B0A 100%)',
          border: `1px solid ${COLORS.amberBorder}`,
          boxShadow: `0 24px 54px rgba(0,0,0,0.68), 0 0 ${46 + Math.sin(t * 4) * 14}px rgba(245,166,35,0.36)`,
          position: 'relative',
          overflow: 'hidden',
          display: 'flex',
          flexDirection: 'column',
          justifyContent: 'flex-end',
          padding: 18,
        }}
      >
        {/* Subtle sunset horizon silhouette arc */}
        <div
          style={{
            position: 'absolute',
            left: '-14%',
            right: '-14%',
            bottom: '-18%',
            height: '46%',
            borderRadius: '50% 50% 0 0',
            background: 'linear-gradient(180deg, rgba(28,12,8,0.52) 0%, rgba(12,7,8,0.92) 100%)',
            pointerEvents: 'none',
          }}
        />
        {/* Floating warm sun disc */}
        <div
          style={{
            position: 'absolute',
            top: '20%',
            right: '18%',
            width: 78,
            height: 78,
            borderRadius: '50%',
            background: 'radial-gradient(circle, #FFF3C4 0%, #F5B84B 64%, rgba(245,166,35,0) 100%)',
            opacity: 0.9,
            pointerEvents: 'none',
          }}
        />
        <div
          style={{
            position: 'absolute',
            top: 12,
            right: 12,
            padding: '4px 10px',
            borderRadius: 999,
            backgroundColor: 'rgba(10,7,6,0.72)',
            border: `1px solid ${COLORS.amberBorder}`,
            fontFamily: FONTS.mono,
            fontSize: 9,
            fontWeight: 700,
            color: '#FFD97D',
          }}
        >
          24-BIT
        </div>
        <div style={{ position: 'relative', fontFamily: FONTS.display, fontSize: 28, fontWeight: 800, color: COLORS.ivoryBright, letterSpacing: '-0.03em' }}>
          Aeroplane
        </div>
        <div style={{ position: 'relative', fontFamily: FONTS.serifItalic, fontStyle: 'italic', fontSize: 12.5, color: 'rgba(255,235,200,0.88)', marginTop: 2 }}>
          “floating above the city lights”
        </div>
      </div>

      {/* Track meta + Warm Golden Wavy Seekbar */}
      <div>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 14 }}>
          <div>
            <div style={{ fontFamily: FONTS.display, fontSize: 17, fontWeight: 700, color: COLORS.ivory }}>
              Aeroplane
            </div>
            <div style={{ fontFamily: FONTS.display, fontSize: 11, color: '#D6B89A', marginTop: 2 }}>
              Paal Dabba &middot; Studio Master
            </div>
          </div>
          <div
            style={{
              width: 30,
              height: 30,
              borderRadius: '50%',
              backgroundColor: COLORS.amberSoft,
              border: `1px solid ${COLORS.amberBorder}`,
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'center',
              color: '#FFD97D',
              fontSize: 13,
            }}
          >
            ♥
          </div>
        </div>

        <svg width="100%" height="22" viewBox="0 0 260 22" fill="none">
          <line x1="0" y1="11" x2="260" y2="11" stroke="rgba(255,255,255,0.18)" strokeWidth="2.5" strokeLinecap="round" />
          <path
            d={`M0 11 ${Array.from({ length: 18 }, (_, i) => {
              const x = (i / 17) * (progress * 260);
              const y = 11 + Math.sin(t * 7 + i * 0.9) * 3.8;
              return `L${x.toFixed(1)} ${y.toFixed(1)}`;
            }).join(' ')}`}
            stroke={COLORS.amber}
            strokeWidth="3"
            strokeLinecap="round"
          />
          <circle cx={progress * 260} cy={11} r="5.5" fill={COLORS.ivoryBright} />
        </svg>

        <div style={{ display: 'flex', justifyContent: 'space-around', alignItems: 'center', marginTop: 18 }}>
          <div style={{ width: 12, height: 12, borderRadius: 3, backgroundColor: 'rgba(255,255,255,0.45)' }} />
          <div
            style={{
              width: 52,
              height: 52,
              borderRadius: '50%',
              backgroundColor: COLORS.ivoryBright,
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
  const activeIdx = Math.floor(t * 1.9) % LYRIC_WORDS.length;

  return (
    <div
      style={{
        width: '100%',
        height: '100%',
        background:
          'radial-gradient(circle at 22% 24%, rgba(94,114,235,0.46) 0%, transparent 62%), radial-gradient(circle at 82% 76%, rgba(245,166,35,0.34) 0%, transparent 60%), #07070B',
        padding: '44px 24px 36px',
        display: 'flex',
        flexDirection: 'column',
        justifyContent: 'space-between',
      }}
    >
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
        <span style={{ fontFamily: FONTS.mono, fontSize: 10, color: '#FFD97D', letterSpacing: '0.14em', fontWeight: 700 }}>
          TYPE GARDEN
        </span>
        <span
          style={{
            padding: '4px 10px',
            borderRadius: 999,
            border: '1px solid rgba(255,255,255,0.28)',
            backgroundColor: 'rgba(10,12,20,0.65)',
            fontFamily: FONTS.mono,
            fontSize: 9,
            color: COLORS.ivoryBright,
          }}
        >
          TTML SYNC
        </span>
      </div>

      <div style={{ display: 'flex', flexDirection: 'column', gap: 18 }}>
        {LYRIC_WORDS.map((word, idx) => {
          const isActive = idx === activeIdx;
          const isPast = idx < activeIdx;
          return (
            <div
              key={word}
              style={{
                fontFamily: FONTS.display,
                fontSize: isActive ? 46 : 31,
                fontWeight: isActive ? 900 : 700,
                letterSpacing: '-0.03em',
                lineHeight: 1.05,
                color: isActive
                  ? '#FFFFFF'
                  : isPast
                    ? 'rgba(255, 255, 255, 0.72)'
                    : 'rgba(255, 255, 255, 0.42)',
                transform: `translateX(${isActive ? 10 : 0}px) scale(${isActive ? 1.06 : 1})`,
                textShadow: isActive
                  ? '0 0 34px rgba(200, 255, 61, 0.65), 0 0 56px rgba(102, 118, 245, 0.50)'
                  : 'none',
              }}
            >
              {word}
              {isActive ? (
                <span
                  style={{
                    display: 'inline-block',
                    width: 10,
                    height: 10,
                    borderRadius: '50%',
                    background: 'linear-gradient(135deg, #C8FF3D, #FFD97D)',
                    marginLeft: 12,
                    verticalAlign: 'middle',
                    boxShadow: '0 0 16px #C8FF3D',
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
              width: `${28 + ((t * 18) % 62)}%`,
              background: `linear-gradient(90deg, ${COLORS.indigo}, ${COLORS.amber}, ${COLORS.lime})`,
            }}
          />
        </div>
        <div style={{ fontFamily: FONTS.mono, fontSize: 9.5, color: 'rgba(245,241,235,0.72)', marginTop: 10, letterSpacing: '0.1em' }}>
          1 CLASSIC + 9 KINETIC STYLES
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
        background: 'linear-gradient(180deg, #0D1919 0%, #070709 100%)',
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
            background: `linear-gradient(135deg, ${COLORS.teal}, ${COLORS.tealDeep})`,
          }}
        />
        <div>
          <div style={{ fontFamily: FONTS.display, fontSize: 13, fontWeight: 700, color: COLORS.ivory }}>
            Pan-Indian Edition
          </div>
          <div style={{ fontFamily: FONTS.mono, fontSize: 10, color: COLORS.teal }}>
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
                backgroundColor: isActive ? COLORS.tealSoft : 'rgba(255,255,255,0.035)',
                border: `1px solid ${isActive ? COLORS.tealBorder : 'rgba(255,255,255,0.08)'}`,
                display: 'flex',
                justifyContent: 'space-between',
                alignItems: 'center',
              }}
            >
              <span style={{ fontFamily: FONTS.display, fontSize: 14, fontWeight: 600, color: isActive ? COLORS.ivory : COLORS.stone }}>
                {label}
              </span>
              <span style={{ fontFamily: FONTS.mono, fontSize: 11, fontWeight: 700, color: isActive ? COLORS.teal : COLORS.stoneMuted }}>
                {codes[idx]}
              </span>
            </div>
          );
        })}
      </div>

      <div style={{ fontFamily: FONTS.mono, fontSize: 9.5, color: COLORS.gold, textAlign: 'center', letterSpacing: '0.1em' }}>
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
        background:
          'radial-gradient(circle at 20% 34%, rgba(184,247,38,0.18), transparent 55%), radial-gradient(circle at 82% 62%, rgba(69,217,255,0.20), transparent 58%), #070709',
        padding: '44px 20px 28px',
        display: 'flex',
        flexDirection: 'column',
        justifyContent: 'space-between',
      }}
    >
      <div style={{ fontFamily: FONTS.mono, fontSize: 10, color: COLORS.ivorySoft, letterSpacing: '0.15em', textAlign: 'center' }}>
        DUAL PLAY &middot; <span style={{ color: COLORS.lime }}>L</span> / <span style={{ color: COLORS.cyan }}>R</span>
      </div>

      <div style={{ display: 'flex', flexDirection: 'column', gap: 12 }}>
        {[
          { ch: 'L', title: 'Deck A', sub: 'Left Earbud · 100%', color: COLORS.lime, bg: COLORS.limeSoft, border: COLORS.limeBorder },
          { ch: 'R', title: 'Deck B', sub: 'Right Earbud · 100%', color: COLORS.cyan, bg: COLORS.cyanSoft, border: COLORS.cyanBorder },
        ].map((deck) => (
          <div
            key={deck.ch}
            style={{
              padding: 14,
              borderRadius: 16,
              backgroundColor: 'rgba(255,255,255,0.045)',
              border: `1px solid ${deck.border}`,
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
                  backgroundColor: deck.bg,
                  color: deck.color,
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

      <div style={{ display: 'flex', alignItems: 'flex-end', gap: 4, height: 84, padding: '0 4px' }}>
        {EQ_LEVELS.map((base, i) => {
          const val = Math.max(0.18, Math.min(1, base + Math.sin(t * 5.5 + i * 0.55) * 0.22));
          const barColor = lerpLimeCyan(i / (EQ_LEVELS.length - 1));
          return (
            <div
              key={i}
              style={{
                flex: 1,
                height: `${val * 100}%`,
                borderRadius: 999,
                background: barColor,
                boxShadow: `0 0 10px ${barColor}55`,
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
        background:
          'radial-gradient(circle at 30% 30%, rgba(42,212,190,0.22), transparent 58%), radial-gradient(circle at 74% 72%, rgba(94,114,235,0.22), transparent 60%), #070709',
        padding: '44px 20px 28px',
        display: 'flex',
        flexDirection: 'column',
        justifyContent: 'space-between',
        alignItems: 'center',
      }}
    >
      <div style={{ fontFamily: FONTS.mono, fontSize: 10, color: COLORS.teal, letterSpacing: '0.15em', fontWeight: 700 }}>
        LAN RADAR &middot; LIVE
      </div>

      <div style={{ position: 'relative', width: 180, height: 180, display: 'grid', placeItems: 'center' }}>
        {[0, 1, 2].map((ring) => {
          const p = (t * 0.72 + ring * 0.33) % 1;
          return (
            <div
              key={ring}
              style={{
                position: 'absolute',
                width: 48 + p * 136,
                height: 48 + p * 136,
                borderRadius: '50%',
                border: `1.5px solid rgba(184,247,38,${(1 - p) * 0.78})`,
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
            boxShadow: `0 0 26px ${COLORS.lime}`,
          }}
        />
        <div
          style={{
            position: 'absolute',
            top: 34,
            right: 26,
            width: 12,
            height: 12,
            borderRadius: '50%',
            backgroundColor: COLORS.cyan,
            boxShadow: `0 0 14px ${COLORS.cyan}`,
          }}
        />
      </div>

      <div style={{ textAlign: 'center' }}>
        <div style={{ fontFamily: FONTS.display, fontSize: 16, fontWeight: 700, color: COLORS.ivory }}>
          Room #849-204
        </div>
        <div style={{ fontFamily: FONTS.mono, fontSize: 9.5, color: COLORS.stone, marginTop: 4, whiteSpace: 'nowrap' }}>
          Low-latency LAN &middot; 2 peers live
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
  overrideClip,
  width = 360,
  height = 760,
  glowColor = 'rgba(184, 247, 38, 0.24)',
  accent = false,
  autoCropChrome = true,
  cropTopPct = 0.044,
  cropBottomPct = 0.025,
  startFromSec = 0,
  style,
}) => {
  const frame = useCurrentFrame();
  const { fps, durationInFrames } = useVideoConfig();

  const clipEntry = overrideClip ? ASSETS_MANIFEST.lyricsClips?.[overrideClip] : undefined;
  const entry =
    clipEntry && clipEntry.type !== 'fallback' ? clipEntry : ASSETS_MANIFEST.slots[slot];

  const sheenPos = interpolate(frame, [0, durationInFrames], [-120, 220], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });

  // Exact asymmetric auto-crop for real 9:20 Android captures (default 4.4% top, 2.5% bottom)
  const safeTop = Math.max(0, Math.min(0.2, cropTopPct));
  const safeBot = Math.max(0, Math.min(0.2, cropBottomPct));
  const visibleRatio = Math.max(0.5, 1 - safeTop - safeBot);
  const chromeCropStyle: React.CSSProperties = autoCropChrome
    ? {
        position: 'absolute',
        left: 0,
        right: 0,
        width: '100%',
        top: `${-((safeTop / visibleRatio) * 100).toFixed(2)}%`,
        height: `${((1 / visibleRatio) * 100).toFixed(2)}%`,
        objectFit: 'cover',
      }
    : {
        width: '100%',
        height: '100%',
        objectFit: 'cover',
      };

  const mediaContent =
    entry && entry.type === 'video' && entry.src ? (
      <OffthreadVideo
        src={staticFile(entry.src)}
        muted
        startFrom={startFromSec > 0 ? Math.round(startFromSec * fps) : undefined}
        style={chromeCropStyle}
      />
    ) : entry && entry.type === 'image' && entry.src ? (
      <Img src={staticFile(entry.src)} style={chromeCropStyle} />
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
        background: 'linear-gradient(145deg, #24262E 0%, #101116 50%, #070709 100%)',
        border: `1.5px solid ${accent ? COLORS.limeBorder : COLORS.rimBright}`,
        boxShadow: `inset 1.5px 1.5px 0 rgba(255,255,255,0.28), 0 42px 96px rgba(0,0,0,0.78), 0 0 88px ${glowColor}`,
        overflow: 'hidden',
        flexShrink: 0,
        ...style,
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
        }}
      >
        {mediaContent}

        <div
          style={{
            position: 'absolute',
            inset: 0,
            background: `linear-gradient(118deg, transparent ${sheenPos - 28}%, rgba(255,255,255,0.085) ${sheenPos}%, transparent ${sheenPos + 28}%)`,
            pointerEvents: 'none',
          }}
        />
      </div>

      <div
        style={{
          position: 'absolute',
          top: 22,
          left: '50%',
          transform: 'translateX(-50%)',
          width: 11,
          height: 11,
          borderRadius: '50%',
          backgroundColor: '#050703',
          border: '1px solid rgba(255,255,255,0.16)',
          pointerEvents: 'none',
        }}
      />
    </div>
  );
};
