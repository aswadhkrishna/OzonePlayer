import React from 'react';
import {
  AbsoluteFill,
  Img,
  interpolate,
  spring,
  staticFile,
  useCurrentFrame,
  useVideoConfig,
} from 'remotion';
import { GlassCursor } from '../components/GlassCursor';
import { LimeOrbBackdrop } from '../components/LimeOrbBackdrop';
import {
  COLORS,
  EASE_IN_OUT_QUART,
  EASE_OUT_EXPO,
  FONTS,
  LOGO_ASSETS,
  SPRING_CLICK,
  SPRING_SNAPPY,
  TIMELINE,
} from '../theme';

export const SearchHookScene: React.FC<{ audioPulse: number }> = ({ audioPulse }) => {
  const frame = useCurrentFrame();
  const { fps, width, height, durationInFrames } = useVideoConfig();
  const isPortrait = height > width;
  const t = frame / fps;
  const ev = TIMELINE.conceptAd.scenes.searchHook.events;
  const clickArrow = ev.cursorClickArrow; // 1.65s
  const zoomOutAt = ev.zoomOutStart; // 1.85s
  const clickOzone = ev.cursorClickOzone; // 3.55s
  const sceneDur = durationInFrames / fps;

  // AE-style spring camera pull-back (macro 1.82x -> 1.0x) right as → is clicked
  const zoomOutP = interpolate(t, [zoomOutAt - 0.14, zoomOutAt + 0.56], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_OUT_EXPO,
  });

  // Subtle extra overshoot settle on pull-back using spring
  const pullBackSpring =
    t >= zoomOutAt - 0.12
      ? spring({
          frame: Math.max(0, Math.round((t - (zoomOutAt - 0.12)) * fps)),
          fps,
          config: { damping: 14, stiffness: 150, mass: 0.9 },
        })
      : 0;

  // Punchy zoom-in push (1.0 -> 1.24 + subtle blur) straight into Scene 2 (zero fade-to-black!)
  const pushInP = interpolate(t, [clickOzone + 0.06, sceneDur], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_IN_OUT_QUART,
  });

  // Extreme macro close-up pan following the typing caret from left -> right
  const macroPanStart = isPortrait ? 135 : 275;
  const macroPanEnd = isPortrait ? -78 : -165;
  const panX = interpolate(t, [0.05, clickArrow - 0.08], [macroPanStart, macroPanEnd], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_OUT_EXPO,
  });

  // Typewriter reveal for search bar placeholder
  const fullQuery = 'Let the music find you';
  const typedCount = Math.floor(
    interpolate(t, [0.16, 1.22], [0, fullQuery.length], {
      extrapolateLeft: 'clamp',
      extrapolateRight: 'clamp',
    }),
  );
  const shownText = fullQuery.slice(0, typedCount);

  // Tactile arrow button press bounce
  const arrowPress =
    t >= clickArrow && t <= clickArrow + 0.25
      ? 0.82 +
        0.18 *
          spring({
            frame: Math.max(0, Math.round((t - clickArrow - 0.05) * fps)),
            fps,
            config: SPRING_CLICK,
          })
      : 1;

  // Secondary Ozone Player dropdown pill expands underneath on pull-back
  const ozonePillEnter = spring({
    frame: Math.max(0, Math.round((t - (zoomOutAt - 0.02)) * fps)),
    fps,
    config: SPRING_SNAPPY,
  });

  const ozonePress =
    t >= clickOzone && t <= clickOzone + 0.28
      ? 0.92 +
        0.08 *
          spring({
            frame: Math.max(0, Math.round((t - clickOzone - 0.04) * fps)),
            fps,
            config: SPRING_CLICK,
          })
      : 1;

  const baseScale = isPortrait ? 1.52 : 1.82;
  const pullScale = baseScale + (1 - baseScale) * pullBackSpring;
  const stageScale = pullScale + pushInP * 0.24;
  const stageTranslateX = interpolate(zoomOutP, [0, 1], [panX, 0]);
  const cardWidth = isPortrait ? 840 : 940;

  // Screen-space coordinates locked cleanly to the search bar & dropdown pill
  const centerX = width / 2;
  const centerY = height / 2;
  const arrowOffsetY = isPortrait ? -73 : -77;
  const arrowAtClickX = centerX + (cardWidth / 2 - 58) * baseScale + macroPanEnd;
  const arrowAtClickY = centerY + arrowOffsetY * baseScale;
  const ozonePillX = centerX + 52;
  const ozonePillY = centerY + (isPortrait ? 72 : 76);

  // Cursor path swooping in to click → then clicking Ozone Player / OPEN →
  const cursorPath = [
    { t: 0.42, x: width * 0.88, y: height * 0.22 },
    { t: 1.48, x: arrowAtClickX + 26, y: arrowAtClickY - 22 },
    { t: clickArrow, x: arrowAtClickX, y: arrowAtClickY },
    { t: 2.28, x: centerX + 210, y: centerY + 12 },
    { t: 3.30, x: ozonePillX, y: ozonePillY },
    { t: clickOzone, x: ozonePillX, y: ozonePillY },
  ];

  const arrowActive = t >= clickArrow;
  const ozoneHovered = t >= 3.12;

  return (
    <LimeOrbBackdrop preset="search" audioPulse={audioPulse} showGrid>
      <AbsoluteFill
        style={{
          justifyContent: 'center',
          alignItems: 'center',
          // Keep full punchy brightness through most of the zoom-in push (no fade-to-black!)
          opacity: 1 - Math.pow(pushInP, 2.6) * 0.58,
          transform: `translate3d(${stageTranslateX.toFixed(1)}px, 0, 0) scale(${stageScale.toFixed(4)})`,
          filter: pushInP > 0.08 ? `blur(${(pushInP * 10).toFixed(1)}px)` : 'none',
        }}
      >
        {/* Outer translucent stacked glass frame (revealed during spring pull-back) */}
        <div
          style={{
            width: cardWidth,
            padding: isPortrait ? 26 : 30,
            borderRadius: 42,
            background:
              zoomOutP > 0.04
                ? `rgba(12, 16, 11, ${(0.62 * zoomOutP).toFixed(3)})`
                : 'transparent',
            border:
              zoomOutP > 0.04
                ? `1.5px solid rgba(184, 247, 38, ${(0.32 * zoomOutP).toFixed(3)})`
                : '1.5px solid transparent',
            boxShadow:
              zoomOutP > 0.04
                ? `0 44px 120px rgba(0, 0, 0, ${(0.72 * zoomOutP).toFixed(3)}), inset 0 1px 0 rgba(255,255,255,${(0.22 * zoomOutP).toFixed(3)})`
                : 'none',
            display: 'flex',
            flexDirection: 'column',
            gap: 22,
          }}
        >
          {/* Hero Frosted Liquid Glass Search Bar Pill */}
          <div
            style={{
              height: isPortrait ? 104 : 112,
              borderRadius: 999,
              padding: '0 18px 0 34px',
              background:
                'linear-gradient(135deg, rgba(255,255,255,0.12) 0%, rgba(16,22,13,0.84) 56%, rgba(9,12,8,0.92) 100%)',
              border: `1.5px solid ${arrowActive ? COLORS.limeBorder : COLORS.rimBright}`,
              boxShadow: `inset 0 1.5px 0 rgba(255,255,255,0.36), 0 24px 64px rgba(0,0,0,0.62), 0 0 ${arrowActive ? 54 : 22}px rgba(184,247,38,${arrowActive ? 0.30 : 0.12})`,
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'space-between',
              gap: 20,
            }}
          >
            <div style={{ display: 'flex', alignItems: 'center', gap: 22, minWidth: 0 }}>
              {/* Magnifying glass SVG */}
              <svg width={isPortrait ? 34 : 38} height={isPortrait ? 34 : 38} viewBox="0 0 24 24" fill="none">
                <circle cx="11" cy="11" r="7" stroke={COLORS.lime} strokeWidth="2.2" />
                <line x1="16.4" y1="16.4" x2="21" y2="21" stroke={COLORS.lime} strokeWidth="2.2" strokeLinecap="round" />
              </svg>

              <span
                style={{
                  fontFamily: FONTS.display,
                  fontSize: isPortrait ? 32 : 38,
                  fontWeight: 500,
                  letterSpacing: '-0.02em',
                  color: COLORS.ivoryBright,
                  whiteSpace: 'nowrap',
                }}
              >
                {shownText}
                <span
                  style={{
                    display: 'inline-block',
                    width: 3,
                    height: isPortrait ? 34 : 40,
                    backgroundColor: COLORS.lime,
                    marginLeft: 6,
                    verticalAlign: 'middle',
                    opacity: Math.sin(t * 10) > 0 && t < clickArrow ? 1 : 0,
                    boxShadow: `0 0 10px ${COLORS.lime}`,
                  }}
                />
              </span>
            </div>

            {/* Circular → Action Button */}
            <div
              style={{
                width: isPortrait ? 72 : 78,
                height: isPortrait ? 72 : 78,
                borderRadius: '50%',
                background: arrowActive
                  ? COLORS.lime
                  : 'linear-gradient(145deg, rgba(184,247,38,0.95), #6FC414)',
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
                flexShrink: 0,
                transform: `scale(${arrowPress})`,
                boxShadow: `0 0 ${arrowActive ? 40 : 20}px rgba(184,247,38,0.52)`,
              }}
            >
              <svg width="34" height="34" viewBox="0 0 24 24" fill="none">
                <path
                  d="M5 12H19M13 6L19 12L13 18"
                  stroke={COLORS.obsidian}
                  strokeWidth="2.6"
                  strokeLinecap="round"
                  strokeLinejoin="round"
                />
              </svg>
            </div>
          </div>

          {/* Secondary Stacked Result Pill: real lime waveform logo-icon.png + Ozone Player */}
          <div
            style={{
              height: isPortrait ? 124 : 132,
              borderRadius: 30,
              padding: '0 30px',
              background: ozoneHovered
                ? 'linear-gradient(135deg, rgba(184,247,38,0.22) 0%, rgba(16,19,14,0.94) 60%)'
                : 'linear-gradient(135deg, rgba(255,255,255,0.08) 0%, rgba(12,16,11,0.90) 100%)',
              border: `1.5px solid ${ozoneHovered ? COLORS.lime : COLORS.limeBorder}`,
              boxShadow: `inset 0 1px 0 rgba(255,255,255,0.24), 0 20px 52px rgba(0,0,0,0.58), 0 0 ${ozoneHovered ? 48 : 20}px rgba(184,247,38,${ozoneHovered ? 0.36 : 0.14})`,
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'space-between',
              opacity: Math.min(1, ozonePillEnter * 1.15),
              transform: `translateY(${(1 - ozonePillEnter) * 32}px) scale(${(0.92 + ozonePillEnter * 0.08) * ozonePress})`,
            }}
          >
            <div style={{ display: 'flex', alignItems: 'center', gap: 22 }}>
              <Img
                src={staticFile(LOGO_ASSETS.icon)}
                style={{
                  width: isPortrait ? 72 : 78,
                  height: isPortrait ? 72 : 78,
                  borderRadius: 18,
                  boxShadow: `0 12px 30px rgba(0, 0, 0, 0.55), 0 0 28px ${COLORS.limeGlow}`,
                  flexShrink: 0,
                }}
              />
              <div style={{ display: 'flex', flexDirection: 'column', gap: 2 }}>
                <span
                  style={{
                    fontFamily: FONTS.display,
                    fontSize: isPortrait ? 34 : 38,
                    fontWeight: 800,
                    letterSpacing: '-0.03em',
                    color: COLORS.lime,
                    lineHeight: 1.05,
                  }}
                >
                  Ozone Player
                </span>
                <span
                  style={{
                    fontFamily: FONTS.serifItalic,
                    fontStyle: 'italic',
                    fontSize: isPortrait ? 22 : 24,
                    color: COLORS.ivorySoft,
                    letterSpacing: '0.01em',
                  }}
                >
                  hear every frame
                </span>
              </div>
            </div>

            <div
              style={{
                padding: '10px 20px',
                borderRadius: 999,
                backgroundColor: ozoneHovered ? COLORS.lime : COLORS.limeSoft,
                border: `1px solid ${COLORS.limeBorder}`,
                fontFamily: FONTS.mono,
                fontSize: 15,
                fontWeight: 700,
                letterSpacing: '0.1em',
                color: ozoneHovered ? COLORS.obsidian : COLORS.lime,
                whiteSpace: 'nowrap',
              }}
            >
              OPEN &rarr;
            </div>
          </div>
        </div>
      </AbsoluteFill>

      {/* Signature 3D Glass Cursor gliding & clicking both pills */}
      <GlassCursor
        path={cursorPath}
        clicks={[clickArrow, clickOzone]}
        size={isPortrait ? 58 : 64}
        enterAt={0.42}
        exitAt={clickOzone + 0.34}
      />
    </LimeOrbBackdrop>
  );
};
