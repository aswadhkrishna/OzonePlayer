import React from 'react';
import { AbsoluteFill, interpolate, useCurrentFrame, useVideoConfig } from 'remotion';
import { BlindvfxBackdrop } from '../components/BlindvfxBackdrop';
import { PhoneMediaFrame } from '../components/PhoneMediaFrame';
import { TwoLineHeadline } from '../components/TwoLineHeadline';
import { EASE_IN_OUT_QUART, FONTS, TIMELINE } from '../theme';

const LIME = '#C8FF3D';
const CYAN = '#45D9FF';
const EQ_BASE = [0.46, 0.72, 0.94, 0.76, 0.98, 0.62, 0.84, 1.0, 0.86, 0.68, 0.78, 0.92, 0.72, 0.56, 0.42];

function lerpLimeCyan(ratio: number): string {
  const t = Math.max(0, Math.min(1, ratio));
  const r = Math.round(200 + (69 - 200) * t);
  const g = Math.round(255 + (217 - 255) * t);
  const b = Math.round(61 + (255 - 61) * t);
  return `rgb(${r}, ${g}, ${b})`;
}

export const EnginePingPongScene: React.FC<{ audioPulse: number; leadInSec?: number }> = ({
  audioPulse,
  leadInSec = 0,
}) => {
  const frame = useCurrentFrame();
  const { fps, width, height, durationInFrames } = useVideoConfig();
  const isPortrait = height > width;
  const t = frame / fps - leadInSec;

  const sceneStart = TIMELINE.conceptAd.scenes.enginePingPong.start; // 16.6s
  const splitAt = TIMELINE.conceptAd.scenes.enginePingPong.events.splitToTogether - sceneStart; // 2.0s local

  const swapP = interpolate(t, [splitAt - 0.12, splitAt + 0.36], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_IN_OUT_QUART,
  });

  const isTogether = swapP >= 0.5;
  const togetherMix = interpolate(swapP, [0.26, 0.74], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });

  const phoneW = isPortrait ? 490 : 390;
  const phoneH = isPortrait ? 980 : 800; // Full-frame 800px tall!

  const dollyScale = interpolate(frame, [0, durationInFrames], [0.985, 1.035], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });

  const phoneArc = Math.sin(swapP * Math.PI);
  const phoneRotateY = interpolate(swapP, [0, 0.5, 1], [-18, 0, -14]);
  const phoneShiftX = -phoneArc * 44;

  return (
    <BlindvfxBackdrop
      theme="tealDual"
      secondaryTheme="tealTogether"
      mix={swapP}
      audioPulse={audioPulse}
    >
      <AbsoluteFill
        style={{
          display: 'flex',
          flexDirection: isPortrait ? 'column' : 'row',
          alignItems: 'center',
          justifyContent: isPortrait ? 'center' : 'space-between',
          gap: isPortrait ? 52 : 64,
          padding: isPortrait ? '100px 56px' : '0 104px',
          transform: `scale(${dollyScale.toFixed(4)})`,
        }}
      >
        {/* LEFT HUGE Headline + Oversized L/R Pills & Pumping 15-Band EQ <-> LAN Radar */}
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
            timeSec={t}
            delaySec={0}
            line1Gradient={
              isTogether
                ? 'linear-gradient(92deg, #2AD4BE 0%, #C8FF3D 100%)'
                : 'linear-gradient(92deg, #C8FF3D 0%, #45D9FF 100%)'
            }
            maxWidth={isPortrait ? 940 : 820}
          />

          {/* Bold Full-Width Visual Strip (NO tiny boxy labels!) */}
          <div
            style={{
              marginTop: 40,
              width: isPortrait ? 820 : 620,
              minHeight: 164,
              display: 'flex',
              alignItems: 'center',
              justifyContent: isPortrait ? 'center' : 'flex-start',
              gap: 28,
            }}
          >
            {!isTogether ? (
              <>
                {/* Oversized glowing L (Lime) & R (Cyan) stereo ear-channel pills */}
                <div style={{ display: 'flex', gap: 16, flexShrink: 0 }}>
                  <div
                    style={{
                      width: 84,
                      height: 84,
                      borderRadius: 24,
                      backgroundColor: LIME,
                      color: '#050803',
                      fontFamily: FONTS.mono,
                      fontSize: 38,
                      fontWeight: 900,
                      display: 'flex',
                      alignItems: 'center',
                      justifyContent: 'center',
                      boxShadow: '0 0 42px rgba(200,255,61,0.58)',
                      transform: `scale(${(1 + audioPulse * 0.08).toFixed(3)})`,
                    }}
                  >
                    L
                  </div>
                  <div
                    style={{
                      width: 84,
                      height: 84,
                      borderRadius: 24,
                      backgroundColor: CYAN,
                      color: '#040B0E',
                      fontFamily: FONTS.mono,
                      fontSize: 38,
                      fontWeight: 900,
                      display: 'flex',
                      alignItems: 'center',
                      justifyContent: 'center',
                      boxShadow: '0 0 42px rgba(69,217,255,0.58)',
                      transform: `scale(${(1 + audioPulse * 0.08).toFixed(3)})`,
                    }}
                  >
                    R
                  </div>
                </div>

                {/* Bold 15-Band Rust DSP · Space3D EQ Bars pumping hard on beat */}
                <div style={{ flex: 1, display: 'flex', flexDirection: 'column', gap: 10 }}>
                  <div
                    style={{
                      fontFamily: FONTS.mono,
                      fontSize: 16,
                      fontWeight: 800,
                      letterSpacing: '0.12em',
                      color: 'rgba(255,255,255,0.82)',
                      textAlign: 'right',
                      whiteSpace: 'nowrap',
                    }}
                  >
                    15-Band Rust DSP &middot; <span style={{ color: CYAN }}>Space3D</span>
                  </div>
                  <div style={{ display: 'flex', alignItems: 'flex-end', gap: 7, height: 96 }}>
                    {EQ_BASE.map((base, i) => {
                      const weight = 0.28 + (1 - Math.abs(i - 5) / 10) * 0.34;
                      const val = Math.max(
                        0.2,
                        Math.min(
                          1,
                          base * (0.48 + 0.32 * Math.sin(t * 12.566 + i * 0.6)) + audioPulse * weight,
                        ),
                      );
                      const c = lerpLimeCyan(i / (EQ_BASE.length - 1));
                      return (
                        <div
                          key={i}
                          style={{
                            flex: 1,
                            height: `${val * 100}%`,
                            borderRadius: 999,
                            backgroundColor: c,
                            boxShadow: `0 0 16px ${c}88`,
                          }}
                        />
                      );
                    })}
                  </div>
                </div>
              </>
            ) : (
              /* Huge Concentric Glowing LAN Radar Rings + Crisp Room Title */
              <div style={{ display: 'flex', alignItems: 'center', gap: 34 }}>
                <div
                  style={{
                    position: 'relative',
                    width: 146,
                    height: 146,
                    display: 'grid',
                    placeItems: 'center',
                    flexShrink: 0,
                  }}
                >
                  {[0, 1, 2].map((idx) => {
                    const p = ((t - splitAt) * 0.85 + idx * 0.33) % 1;
                    const sp = p < 0 ? p + 1 : p;
                    return (
                      <div
                        key={idx}
                        style={{
                          position: 'absolute',
                          width: 34 + sp * 114,
                          height: 34 + sp * 114,
                          borderRadius: '50%',
                          border: `2.5px solid rgba(200, 255, 61, ${(1 - sp) * 0.94})`,
                          boxShadow: `0 0 18px rgba(200,255,61,${(1 - sp) * 0.36})`,
                        }}
                      />
                    );
                  })}
                  <div
                    style={{
                      width: 30,
                      height: 30,
                      borderRadius: '50%',
                      backgroundColor: LIME,
                      boxShadow: '0 0 32px rgba(200,255,61,0.85)',
                      transform: `scale(${(1 + audioPulse * 0.16).toFixed(3)})`,
                    }}
                  />
                  <div
                    style={{
                      position: 'absolute',
                      top: 22,
                      right: 18,
                      width: 16,
                      height: 16,
                      borderRadius: '50%',
                      backgroundColor: CYAN,
                      boxShadow: '0 0 20px rgba(69,217,255,0.9)',
                    }}
                  />
                </div>

                <div>
                  <div
                    style={{
                      fontFamily: FONTS.display,
                      fontSize: isPortrait ? 44 : 42,
                      fontWeight: 900,
                      letterSpacing: '-0.03em',
                      color: '#FFFFFF',
                      whiteSpace: 'nowrap',
                    }}
                  >
                    Room #849-204
                  </div>
                  <div
                    style={{
                      fontFamily: FONTS.mono,
                      fontSize: 20,
                      fontWeight: 700,
                      color: '#2AD4BE',
                      marginTop: 6,
                      whiteSpace: 'nowrap',
                    }}
                  >
                    Low-latency LAN &middot; 2 peers live
                  </div>
                </div>
              </div>
            )}
          </div>
        </div>

        {/* RIGHT: Large 800px-tall 3D Tilted Phone (dual-play -> real together.mp4) with radar rings pulsing AROUND phone! */}
        <div
          style={{
            position: 'relative',
            width: phoneW,
            height: phoneH,
            perspective: 1450,
            transform: `translate3d(${phoneShiftX.toFixed(1)}px, ${(Math.sin(t * 2.1) * 8).toFixed(1)}px, 0) rotateY(${phoneRotateY.toFixed(2)}deg)`,
            transformStyle: 'preserve-3d',
            flexShrink: 0,
            zIndex: 3,
          }}
        >
          {/* Ambient concentric LAN radar rings radiating BEHIND/AROUND the phone (never obscuring UI!) */}
          {togetherMix > 0.05 ? (
            <div
              style={{
                position: 'absolute',
                left: '50%',
                top: '50%',
                width: 1,
                height: 1,
                opacity: togetherMix * 0.9,
                pointerEvents: 'none',
                zIndex: 0,
              }}
            >
              {[0, 1, 2].map((idx) => {
                const p = ((t - splitAt) * 0.72 + idx * 0.33) % 1;
                const sp = p < 0 ? p + 1 : p;
                const d = 520 + sp * 460;
                return (
                  <div
                    key={idx}
                    style={{
                      position: 'absolute',
                      left: -d / 2,
                      top: -d / 2,
                      width: d,
                      height: d,
                      borderRadius: '50%',
                      border: `2.5px solid rgba(200, 255, 61, ${(1 - sp) * 0.65})`,
                      boxShadow: `0 0 24px rgba(42, 212, 190, ${(1 - sp) * 0.3})`,
                    }}
                  />
                );
              })}
            </div>
          ) : null}

          {togetherMix < 0.995 ? (
            <div style={{ position: 'absolute', inset: 0, opacity: 1 - togetherMix, zIndex: 2 }}>
              <PhoneMediaFrame
                slot="dual-play"
                width={phoneW}
                height={phoneH}
                glowColor="rgba(69, 217, 255, 0.36)"
                style={{ border: '2px solid rgba(69, 217, 255, 0.54)' }}
              />
            </div>
          ) : null}
          {togetherMix > 0.005 ? (
            <div style={{ position: 'absolute', inset: 0, opacity: togetherMix, zIndex: 2 }}>
              <PhoneMediaFrame
                slot="together"
                width={phoneW}
                height={phoneH}
                glowColor="rgba(42, 212, 190, 0.38)"
                cropTopPct={0.044}
                cropBottomPct={0.025}
                style={{ border: '2px solid rgba(200, 255, 61, 0.52)' }}
              />
            </div>
          ) : null}
        </div>
      </AbsoluteFill>
    </BlindvfxBackdrop>
  );
};
