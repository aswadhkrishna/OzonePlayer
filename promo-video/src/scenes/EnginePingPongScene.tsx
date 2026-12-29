import React from 'react';
import { AbsoluteFill, interpolate, spring, useCurrentFrame, useVideoConfig } from 'remotion';
import { LimeOrbBackdrop } from '../components/LimeOrbBackdrop';
import { PhoneMediaFrame } from '../components/PhoneMediaFrame';
import { TwoLineHeadline } from '../components/TwoLineHeadline';
import { COLORS, EASE_IN_OUT_QUART, FONTS, SPRING_SILKY, TIMELINE } from '../theme';

const EQ_BASE = [0.42, 0.64, 0.88, 0.72, 0.94, 0.58, 0.78, 0.98, 0.84, 0.62, 0.74, 0.9, 0.68, 0.5, 0.38];

export const EnginePingPongScene: React.FC<{ audioPulse: number }> = ({ audioPulse }) => {
  const frame = useCurrentFrame();
  const { fps, width, height } = useVideoConfig();
  const isPortrait = height > width;
  const t = frame / fps;

  const sceneStart = TIMELINE.conceptAd.scenes.enginePingPong.start; // 17.0s
  const splitAt = TIMELINE.conceptAd.scenes.enginePingPong.events.splitToTogether - sceneStart; // 2.0s local

  const swapP = interpolate(t, [splitAt - 0.12, splitAt + 0.3], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_IN_OUT_QUART,
  });

  const phoneEnter = spring({ frame, fps, config: SPRING_SILKY });
  const isTogether = swapP >= 0.5;
  const phoneRotateY = interpolate(swapP, [0, 0.5, 1], [-12, 0, 12]);
  const phoneScale = 1 - Math.sin(swapP * Math.PI) * 0.1;

  return (
    <LimeOrbBackdrop preset="engine" audioPulse={audioPulse}>
      <AbsoluteFill
        style={{
          display: 'flex',
          flexDirection: isPortrait ? 'column' : 'row',
          alignItems: 'center',
          justifyContent: isPortrait ? 'center' : 'space-between',
          gap: isPortrait ? 56 : 72,
          padding: isPortrait ? '110px 64px' : '0 130px',
        }}
      >
        {/* Left/Top Kinetic Headline + Engine Widget Strip */}
        <div
          style={{
            flex: isPortrait ? 'none' : 1,
            display: 'flex',
            flexDirection: 'column',
            alignItems: isPortrait ? 'center' : 'flex-start',
            zIndex: 4,
          }}
        >
          <TwoLineHeadline
            line1={isTogether ? 'Listen' : 'Split your'}
            morphWords={[
              { text: 'DUAL PLAY', atSec: 0 },
              { text: 'TOGETHER', atSec: splitAt },
            ]}
            align={isPortrait ? 'center' : 'left'}
            delaySec={0}
            line1Size={isPortrait ? 56 : 58}
            line2Size={isPortrait ? 86 : 92}
            maxWidth={isPortrait ? 920 : 680}
          />

          {/* Compact Engine Strip: toggles between Dual Play L/R + 15-band EQ and LAN Radar */}
          <div
            style={{
              marginTop: 34,
              width: isPortrait ? 720 : 520,
              minHeight: 158,
              borderRadius: 28,
              padding: '22px 26px',
              background:
                'linear-gradient(135deg, rgba(255,255,255,0.08) 0%, rgba(12,18,8,0.88) 100%)',
              border: `1.5px solid ${COLORS.limeBorder}`,
              boxShadow: 'inset 0 1px 0 rgba(255,255,255,0.2), 0 24px 60px rgba(0,0,0,0.58)',
              position: 'relative',
              overflow: 'hidden',
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'space-between',
              gap: 20,
            }}
          >
            {!isTogether ? (
              <>
                {/* L / R Isolated Earbud Chip */}
                <div style={{ display: 'flex', flexDirection: 'column', gap: 10, flexShrink: 0 }}>
                  <span style={{ fontFamily: FONTS.mono, fontSize: 12, fontWeight: 700, color: COLORS.lime, letterSpacing: '0.14em' }}>
                    ISOLATED CHANNELS
                  </span>
                  <div style={{ display: 'flex', gap: 10 }}>
                    <div
                      style={{
                        width: 58,
                        height: 58,
                        borderRadius: 16,
                        backgroundColor: COLORS.lime,
                        color: COLORS.obsidian,
                        fontFamily: FONTS.mono,
                        fontSize: 24,
                        fontWeight: 800,
                        display: 'flex',
                        alignItems: 'center',
                        justifyContent: 'center',
                        boxShadow: `0 0 24px ${COLORS.limeGlow}`,
                      }}
                    >
                      L
                    </div>
                    <div
                      style={{
                        width: 58,
                        height: 58,
                        borderRadius: 16,
                        backgroundColor: 'rgba(255,255,255,0.08)',
                        border: `1.5px solid ${COLORS.rimBright}`,
                        color: COLORS.ivory,
                        fontFamily: FONTS.mono,
                        fontSize: 24,
                        fontWeight: 800,
                        display: 'flex',
                        alignItems: 'center',
                        justifyContent: 'center',
                      }}
                    >
                      R
                    </div>
                  </div>
                </div>

                {/* Animated 15-Band Rust DSP EQ Strip */}
                <div style={{ flex: 1, display: 'flex', flexDirection: 'column', gap: 10 }}>
                  <span style={{ fontFamily: FONTS.mono, fontSize: 11.5, color: COLORS.stone, letterSpacing: '0.12em', textAlign: 'right' }}>
                    15-BAND RUST DSP EQ
                  </span>
                  <div style={{ display: 'flex', alignItems: 'flex-end', gap: 5, height: 64 }}>
                    {EQ_BASE.map((base, i) => {
                      const val = Math.max(
                        0.2,
                        Math.min(1, base * (0.68 + 0.32 * Math.sin(t * 7 + i * 0.62) + audioPulse * 0.25)),
                      );
                      return (
                        <div
                          key={i}
                          style={{
                            flex: 1,
                            height: `${val * 100}%`,
                            borderRadius: 999,
                            background: i % 2 === 0 ? COLORS.lime : COLORS.ivorySoft,
                            boxShadow: i % 4 === 0 ? `0 0 10px ${COLORS.limeGlow}` : 'none',
                          }}
                        />
                      );
                    })}
                  </div>
                </div>
              </>
            ) : (
              <>
                {/* Concentric Pulsing LAN Radar Rings + Live Peer Dot */}
                <div
                  style={{
                    position: 'relative',
                    width: 112,
                    height: 112,
                    display: 'grid',
                    placeItems: 'center',
                    flexShrink: 0,
                  }}
                >
                  {[0, 1, 2].map((idx) => {
                    const p = ((t - splitAt) * 0.85 + idx * 0.33) % 1;
                    const safeP = p < 0 ? p + 1 : p;
                    return (
                      <div
                        key={idx}
                        style={{
                          position: 'absolute',
                          width: 24 + safeP * 88,
                          height: 24 + safeP * 88,
                          borderRadius: '50%',
                          border: `2px solid rgba(152, 244, 70, ${(1 - safeP) * 0.88})`,
                        }}
                      />
                    );
                  })}
                  <div
                    style={{
                      width: 22,
                      height: 22,
                      borderRadius: '50%',
                      backgroundColor: COLORS.lime,
                      boxShadow: `0 0 22px ${COLORS.lime}`,
                    }}
                  />
                  {/* Live peer dot pulsing on ring */}
                  <div
                    style={{
                      position: 'absolute',
                      top: 20,
                      right: 18,
                      width: 13,
                      height: 13,
                      borderRadius: '50%',
                      backgroundColor: COLORS.ivory,
                      boxShadow: `0 0 14px ${COLORS.lime}`,
                      transform: `scale(${1 + Math.sin(t * 9) * 0.2})`,
                    }}
                  />
                </div>

                <div style={{ flex: 1 }}>
                  <div style={{ fontFamily: FONTS.mono, fontSize: 13, fontWeight: 700, color: COLORS.lime, letterSpacing: '0.14em' }}>
                    LAN RADAR &middot; DISCOVERED
                  </div>
                  <div style={{ fontFamily: FONTS.display, fontSize: 28, fontWeight: 800, color: COLORS.ivory, marginTop: 4 }}>
                    Room #849-204
                  </div>
                  <div style={{ fontFamily: FONTS.mono, fontSize: 13, color: COLORS.stone, marginTop: 4 }}>
                    Zero-latency NsdManager sync &middot; 2 peers live
                  </div>
                </div>
              </>
            )}
          </div>
        </div>

        {/* Phone swapping between dual-play & together */}
        <div
          style={{
            perspective: 1600,
            transform: `translateY(${(1 - phoneEnter) * 60}px) scale(${phoneScale.toFixed(4)})`,
            opacity: phoneEnter,
            zIndex: 3,
          }}
        >
          <PhoneMediaFrame
            slot={isTogether ? 'together' : 'dual-play'}
            width={isPortrait ? 450 : 386}
            height={isPortrait ? 920 : 805}
            accent
            glowColor="rgba(152, 244, 70, 0.3)"
            style={{
              transform: `rotateY(${phoneRotateY.toFixed(2)}deg)`,
            }}
          />
        </div>
      </AbsoluteFill>
    </LimeOrbBackdrop>
  );
};
