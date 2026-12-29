import React from 'react';
import { AbsoluteFill, interpolate, spring, useCurrentFrame, useVideoConfig } from 'remotion';
import { EditorialText } from '../components/EditorialText';
import { PhoneMediaFrame } from '../components/PhoneMediaFrame';
import { COLORS, FONTS, SPRING_SILKY } from '../theme';

const EQ_BASE = [0.38, 0.56, 0.78, 0.92, 0.7, 0.52, 0.64, 0.88, 0.96, 0.72, 0.58, 0.76, 0.84, 0.62, 0.44];

export const AudioPowerScene: React.FC<{ audioPulse: number }> = ({ audioPulse }) => {
  const frame = useCurrentFrame();
  const { fps, width, height, durationInFrames } = useVideoConfig();
  const isPortrait = height > width;
  const t = frame / fps;
  const s = fps / 60;

  const cardEnter = spring({ frame: frame - Math.round(6 * s), fps, config: SPRING_SILKY });
  const phoneAEnter = spring({ frame: frame - Math.round(10 * s), fps, config: SPRING_SILKY });
  const phoneBEnter = spring({ frame: frame - Math.round(16 * s), fps, config: SPRING_SILKY });

  const driftScale = interpolate(frame, [0, durationInFrames], [1.0, 1.032], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });

  return (
    <AbsoluteFill
      style={{
        background: `radial-gradient(circle at 50% 50%, rgba(200,255,61,${(0.11 + audioPulse * 0.08).toFixed(3)}) 0%, ${COLORS.obsidianWarm} 48%, ${COLORS.obsidian} 82%)`,
        padding: isPortrait ? '96px 56px' : '74px 104px',
        display: 'flex',
        flexDirection: 'column',
        justifyContent: 'space-between',
        transform: `scale(${driftScale})`,
      }}
    >
      <EditorialText
        eyebrow="OZONE-DSP & LIVE ROOMS"
        headline="Studio engine inside."
        subline="Rust DSP · 15-Band EQ · Dual Play · Live Rooms"
        align="center"
        delayFrames={2}
        headlineSize={isPortrait ? 72 : 76}
        maxWidth={1100}
      />

      <div
        style={{
          display: 'flex',
          flexDirection: isPortrait ? 'column' : 'row',
          alignItems: 'center',
          justifyContent: 'center',
          gap: isPortrait ? 38 : 42,
          flex: 1,
        }}
      >
        {/* Left/Top Telemetry Bento Cards */}
        <div
          style={{
            display: 'flex',
            flexDirection: 'column',
            gap: 18,
            width: isPortrait ? '100%' : 470,
            opacity: cardEnter,
            transform: `translateY(${(1 - cardEnter) * 32}px)`,
          }}
        >
          {/* 15-Band Rust DSP EQ Card */}
          <div
            style={{
              padding: 24,
              borderRadius: 24,
              backgroundColor: COLORS.surfaceGlass,
              border: `1px solid ${COLORS.limeBorder}`,
              boxShadow: 'inset 0 1px 0 rgba(255,255,255,0.16)',
            }}
          >
            <div style={{ display: 'flex', justifyContent: 'space-between', fontFamily: FONTS.mono, fontSize: 13, color: COLORS.lime, marginBottom: 16 }}>
              <span>15-BAND RUST EQ</span>
              <span>SPACE3D ON</span>
            </div>
            <div style={{ display: 'flex', alignItems: 'flex-end', gap: 6, height: 86 }}>
              {EQ_BASE.map((base, i) => {
                const h = Math.max(0.18, Math.min(1, base * (0.72 + 0.28 * Math.sin(t * 5 + i * 0.65) + audioPulse * 0.22)));
                return (
                  <div
                    key={i}
                    style={{
                      flex: 1,
                      height: `${h * 100}%`,
                      borderRadius: 999,
                      background: i % 3 === 0 ? COLORS.lime : COLORS.ivorySoft,
                    }}
                  />
                );
              })}
            </div>
          </div>

          {/* Dual Play L/R + LAN Radar split row */}
          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 16 }}>
            <div
              style={{
                padding: 20,
                borderRadius: 22,
                backgroundColor: COLORS.surfaceGlass,
                border: `1px solid ${COLORS.rimLight}`,
              }}
            >
              <div style={{ fontFamily: FONTS.mono, fontSize: 12, color: COLORS.stone, letterSpacing: '0.1em' }}>
                DUAL PLAY
              </div>
              <div style={{ display: 'flex', gap: 10, marginTop: 14 }}>
                <span style={{ flex: 1, textAlign: 'center', padding: '10px 0', borderRadius: 12, backgroundColor: COLORS.limeSoft, border: `1px solid ${COLORS.limeBorder}`, fontFamily: FONTS.mono, fontWeight: 700, color: COLORS.lime, fontSize: 18 }}>
                  L
                </span>
                <span style={{ flex: 1, textAlign: 'center', padding: '10px 0', borderRadius: 12, backgroundColor: 'rgba(255,255,255,0.06)', border: `1px solid ${COLORS.rimLight}`, fontFamily: FONTS.mono, fontWeight: 700, color: COLORS.ivory, fontSize: 18 }}>
                  R
                </span>
              </div>
            </div>

            <div
              style={{
                padding: 20,
                borderRadius: 22,
                backgroundColor: COLORS.surfaceGlass,
                border: `1px solid ${COLORS.rimLight}`,
                display: 'flex',
                flexDirection: 'column',
                alignItems: 'center',
                justifyContent: 'center',
              }}
            >
              <div style={{ position: 'relative', width: 58, height: 58, display: 'grid', placeItems: 'center' }}>
                {[0, 1].map((idx) => {
                  const p = (t * 0.75 + idx * 0.5) % 1;
                  return (
                    <div
                      key={idx}
                      style={{
                        position: 'absolute',
                        width: 18 + p * 46,
                        height: 18 + p * 46,
                        borderRadius: '50%',
                        border: `1.5px solid rgba(200,255,61,${(1 - p) * 0.75})`,
                      }}
                    />
                  );
                })}
                <div style={{ width: 12, height: 12, borderRadius: '50%', backgroundColor: COLORS.lime }} />
              </div>
              <div style={{ fontFamily: FONTS.mono, fontSize: 11, color: COLORS.stone, marginTop: 8, letterSpacing: '0.1em' }}>
                LAN RADAR
              </div>
            </div>
          </div>
        </div>

        {/* Dual Play & Together Phones */}
        <div style={{ display: 'flex', gap: isPortrait ? 24 : 30, alignItems: 'center', justifyContent: 'center' }}>
          <div
            style={{
              transform: `translateY(${(1 - phoneAEnter) * 56}px) rotateZ(-3deg)`,
              opacity: phoneAEnter,
            }}
          >
            <PhoneMediaFrame
              slot="dual-play"
              width={isPortrait ? 390 : 305}
              height={isPortrait ? 780 : 620}
              accent
              glowColor="rgba(200, 255, 61, 0.2)"
            />
          </div>
          <div
            style={{
              transform: `translateY(${(1 - phoneBEnter) * 70 + 24}px) rotateZ(3deg)`,
              opacity: phoneBEnter,
            }}
          >
            <PhoneMediaFrame
              slot="together"
              width={isPortrait ? 390 : 305}
              height={isPortrait ? 780 : 620}
              glowColor="rgba(200, 255, 61, 0.14)"
            />
          </div>
        </div>
      </div>
    </AbsoluteFill>
  );
};
