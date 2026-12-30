import React from 'react';
import { AbsoluteFill, interpolate, spring, useCurrentFrame, useVideoConfig } from 'remotion';
import { AmbientDepthOrbs } from '../components/AmbientDepthOrbs';
import { LimeOrbBackdrop } from '../components/LimeOrbBackdrop';
import { PhoneMediaFrame } from '../components/PhoneMediaFrame';
import { TwoLineHeadline } from '../components/TwoLineHeadline';
import { COLORS, EASE_IN_OUT_QUART, FONTS, SPRING_SILKY, TIMELINE } from '../theme';

const EQ_BASE = [0.42, 0.64, 0.88, 0.72, 0.94, 0.58, 0.78, 0.98, 0.84, 0.62, 0.74, 0.9, 0.68, 0.5, 0.38];

// Interpolate RGB between Ozone Lime (#B8F726) and Ice Cyan (#45D9FF)
function lerpLimeCyan(ratio: number): string {
  const t = Math.max(0, Math.min(1, ratio));
  const r = Math.round(184 + (69 - 184) * t);
  const g = Math.round(247 + (217 - 247) * t);
  const b = Math.round(38 + (255 - 38) * t);
  return `rgb(${r}, ${g}, ${b})`;
}

export const EnginePingPongScene: React.FC<{ audioPulse: number }> = ({ audioPulse }) => {
  const frame = useCurrentFrame();
  const { fps, width, height, durationInFrames } = useVideoConfig();
  const isPortrait = height > width;
  const t = frame / fps;

  const sceneStart = TIMELINE.conceptAd.scenes.enginePingPong.start; // 17.0s
  const splitAt = TIMELINE.conceptAd.scenes.enginePingPong.events.splitToTogether - sceneStart; // 2.0s local

  // Snappy directional slide/morph transition between Dual Play (5A) and Together (5B)
  const swapP = interpolate(t, [splitAt - 0.14, splitAt + 0.42], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_IN_OUT_QUART,
  });

  // Subtle continuous camera dolly drift
  const dollyScale = interpolate(frame, [0, durationInFrames], [0.985, 1.04], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });

  const phoneEnter = spring({ frame, fps, config: SPRING_SILKY });
  const isTogether = swapP >= 0.5;
  const phoneRotateY = interpolate(swapP, [0, 0.5, 1], [-14, 0, 14]);
  const phoneArc = Math.sin(swapP * Math.PI);
  const phoneScale = 1 - phoneArc * 0.08;
  const phoneWhipX = -phoneArc * 38;
  const phoneFloatY = Math.sin(t * 2.2) * 8;

  // Smooth internal screen cross-dissolve (zero blank frame!)
  const togetherMix = interpolate(swapP, [0.26, 0.74], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });

  const phoneW = isPortrait ? 450 : 386;
  const phoneH = isPortrait ? 920 : 805;

  // Subtle directional nudge on widget card during transition
  const cardSlideX = interpolate(phoneArc, [0, 1], [0, -18]);

  return (
    <LimeOrbBackdrop
      preset="dualPlay"
      secondaryPreset="together"
      mix={swapP}
      audioPulse={audioPulse}
    >
      <AmbientDepthOrbs
        palette="dualPlay"
        secondaryPalette="together"
        mix={swapP}
        audioPulse={audioPulse}
      />
      <AbsoluteFill
        style={{
          display: 'flex',
          flexDirection: isPortrait ? 'column' : 'row',
          alignItems: 'center',
          justifyContent: isPortrait ? 'center' : 'space-between',
          gap: isPortrait ? 56 : 68,
          padding: isPortrait ? '110px 64px' : '0 120px',
          transform: `scale(${dollyScale.toFixed(4)})`,
          zIndex: 2,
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
            line1Gradient={
              isTogether
                ? 'linear-gradient(92deg, #2AD4BE 0%, #B8F726 100%)'
                : 'linear-gradient(92deg, #B8F726 0%, #45D9FF 100%)'
            }
          />

          {/* Compact Engine Strip: Dual Play L/R + 120 BPM 15-band EQ <-> LAN Radar */}
          <div
            style={{
              marginTop: 34,
              width: isPortrait ? 780 : 576,
              minHeight: 158,
              borderRadius: 28,
              padding: '22px 26px',
              background: isTogether
                ? 'linear-gradient(135deg, rgba(16, 30, 32, 0.88) 0%, rgba(10, 12, 20, 0.94) 100%)'
                : 'linear-gradient(135deg, rgba(22, 30, 12, 0.88) 0%, rgba(10, 18, 24, 0.94) 100%)',
              border: `1.5px solid ${isTogether ? 'rgba(42, 212, 190, 0.44)' : 'rgba(69, 217, 255, 0.36)'}`,
              boxShadow: isTogether
                ? 'inset 0 1px 0 rgba(255,255,255,0.2), 0 24px 60px rgba(0,0,0,0.58), 0 0 36px rgba(42,212,190,0.14)'
                : 'inset 0 1px 0 rgba(255,255,255,0.2), 0 24px 60px rgba(0,0,0,0.58), 0 0 36px rgba(69,217,255,0.12)',
              position: 'relative',
              overflow: 'hidden',
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'space-between',
              gap: 20,
              transform: `translateX(${cardSlideX.toFixed(1)}px)`,
            }}
          >
            {!isTogether ? (
              <>
                {/* L (Ozone Lime) / R (Ice Cyan) Isolated Earbud Badges */}
                <div style={{ display: 'flex', flexDirection: 'column', gap: 10, flexShrink: 0 }}>
                  <span style={{ fontFamily: FONTS.mono, fontSize: 12, fontWeight: 700, color: COLORS.ivorySoft, letterSpacing: '0.14em' }}>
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
                        boxShadow: `0 0 26px ${COLORS.limeGlow}`,
                        transform: `scale(${(1 + audioPulse * 0.06).toFixed(3)})`,
                      }}
                    >
                      L
                    </div>
                    <div
                      style={{
                        width: 58,
                        height: 58,
                        borderRadius: 16,
                        backgroundColor: COLORS.cyan,
                        color: COLORS.obsidian,
                        fontFamily: FONTS.mono,
                        fontSize: 24,
                        fontWeight: 800,
                        display: 'flex',
                        alignItems: 'center',
                        justifyContent: 'center',
                        boxShadow: '0 0 26px rgba(69, 217, 255, 0.42)',
                        transform: `scale(${(1 + audioPulse * 0.06).toFixed(3)})`,
                      }}
                    >
                      R
                    </div>
                  </div>
                </div>

                {/* Animated 15-Band Rust DSP EQ Strip synced to 120 BPM beat */}
                <div style={{ flex: 1, display: 'flex', flexDirection: 'column', gap: 10 }}>
                  <span style={{ fontFamily: FONTS.mono, fontSize: 11.5, color: COLORS.stone, letterSpacing: '0.12em', textAlign: 'right' }}>
                    15-BAND RUST DSP EQ
                  </span>
                  <div style={{ display: 'flex', alignItems: 'flex-end', gap: 5, height: 64 }}>
                    {EQ_BASE.map((base, i) => {
                      const bandWeight = 0.25 + (1 - Math.abs(i - 5) / 10) * 0.28;
                      const val = Math.max(
                        0.18,
                        Math.min(
                          1,
                          base * (0.56 + 0.28 * Math.sin(t * 12.566 + i * 0.58)) +
                            audioPulse * bandWeight,
                        ),
                      );
                      const barColor = lerpLimeCyan(i / (EQ_BASE.length - 1));
                      return (
                        <div
                          key={i}
                          style={{
                            flex: 1,
                            height: `${val * 100}%`,
                            borderRadius: 999,
                            background: barColor,
                            boxShadow: i % 3 === 0 ? `0 0 12px ${barColor}66` : 'none',
                          }}
                        />
                      );
                    })}
                  </div>
                </div>
              </>
            ) : (
              <>
                {/* Concentric Pulsing Lime LAN Radar Rings + Live Peer Dot */}
                <div
                  style={{
                    position: 'relative',
                    width: 98,
                    height: 98,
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
                          width: 22 + safeP * 76,
                          height: 22 + safeP * 76,
                          borderRadius: '50%',
                          border: `2px solid rgba(184, 247, 38, ${(1 - safeP) * 0.9})`,
                        }}
                      />
                    );
                  })}
                  <div
                    style={{
                      width: 20,
                      height: 20,
                      borderRadius: '50%',
                      backgroundColor: COLORS.lime,
                      boxShadow: `0 0 22px ${COLORS.lime}`,
                      transform: `scale(${(1 + audioPulse * 0.14).toFixed(3)})`,
                    }}
                  />
                  {/* Live peer dot pulsing on ring */}
                  <div
                    style={{
                      position: 'absolute',
                      top: 16,
                      right: 14,
                      width: 12,
                      height: 12,
                      borderRadius: '50%',
                      backgroundColor: COLORS.cyan,
                      boxShadow: `0 0 14px ${COLORS.cyan}`,
                      transform: `scale(${1 + Math.sin(t * 9) * 0.2})`,
                    }}
                  />
                </div>

                <div style={{ flex: 1, minWidth: 0 }}>
                  <div style={{ fontFamily: FONTS.mono, fontSize: 13, fontWeight: 700, color: COLORS.teal, letterSpacing: '0.14em', whiteSpace: 'nowrap' }}>
                    LAN RADAR &middot; DISCOVERED
                  </div>
                  <div style={{ fontFamily: FONTS.display, fontSize: 28, fontWeight: 800, color: COLORS.ivoryBright, marginTop: 4, whiteSpace: 'nowrap' }}>
                    Room #849-204
                  </div>
                  <div
                    style={{
                      fontFamily: FONTS.mono,
                      fontSize: 13.5,
                      color: COLORS.ivorySoft,
                      marginTop: 5,
                      letterSpacing: '0.01em',
                      whiteSpace: 'nowrap',
                    }}
                  >
                    Low-latency LAN &middot; 2 peers live
                  </div>
                </div>
              </>
            )}
          </div>
        </div>

        {/* Phone smoothly cross-dissolving & swinging between dual-play and together */}
        <div
          style={{
            position: 'relative',
            width: phoneW,
            height: phoneH,
            perspective: 1600,
            transform: `translate3d(${phoneWhipX.toFixed(1)}px, ${((1 - phoneEnter) * 56 + phoneFloatY).toFixed(1)}px, 0) scale(${phoneScale.toFixed(4)}) rotateY(${phoneRotateY.toFixed(2)}deg)`,
            transformStyle: 'preserve-3d',
            opacity: phoneEnter,
            zIndex: 3,
          }}
        >
          {togetherMix < 0.995 ? (
            <div style={{ position: 'absolute', inset: 0, opacity: 1 - togetherMix }}>
              <PhoneMediaFrame
                slot="dual-play"
                width={phoneW}
                height={phoneH}
                glowColor="rgba(69, 217, 255, 0.30)"
                style={{
                  border: '1.5px solid rgba(69, 217, 255, 0.48)',
                }}
              />
            </div>
          ) : null}

          {togetherMix > 0.005 ? (
            <div style={{ position: 'absolute', inset: 0, opacity: togetherMix }}>
              <PhoneMediaFrame
                slot="together"
                width={phoneW}
                height={phoneH}
                glowColor="rgba(42, 212, 190, 0.32)"
                style={{
                  border: '1.5px solid rgba(42, 212, 190, 0.48)',
                }}
              />
            </div>
          ) : null}
        </div>
      </AbsoluteFill>
    </LimeOrbBackdrop>
  );
};
