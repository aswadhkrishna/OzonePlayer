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

  // Dramatic close-up -> zoom out reveal of stacked Liquid Glass card
  const zoomOutP = interpolate(t, [zoomOutAt, zoomOutAt + 0.72], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_IN_OUT_QUART,
  });

  // Final whip-zoom into Scene 2 after clicking the Ozone pill
  const whipOut = interpolate(t, [clickOzone + 0.08, durationInFrames / fps], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_IN_OUT_QUART,
  });

  // Gentle panning right during opening close-up
  const panX = interpolate(t, [0, zoomOutAt], [isPortrait ? 40 : 120, isPortrait ? -18 : -44], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_OUT_EXPO,
  });

  // Typewriter reveal for search bar placeholder
  const fullQuery = 'Let the music find you';
  const typedCount = Math.floor(
    interpolate(t, [0.18, 1.2], [0, fullQuery.length], {
      extrapolateLeft: 'clamp',
      extrapolateRight: 'clamp',
    }),
  );
  const shownText = fullQuery.slice(0, typedCount);

  // Tactile arrow button press bounce
  const arrowPress =
    t >= clickArrow && t <= clickArrow + 0.25
      ? 0.84 +
        0.16 *
          spring({
            frame: Math.max(0, Math.round((t - clickArrow - 0.05) * fps)),
            fps,
            config: SPRING_CLICK,
          })
      : 1;

  // Secondary Ozone Player pill reveal under the search bar
  const ozonePillEnter = spring({
    frame: Math.max(0, Math.round((t - (zoomOutAt + 0.14)) * fps)),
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

  const baseScale = isPortrait ? 1.28 : 1.56;
  const stageScale = interpolate(zoomOutP, [0, 1], [baseScale, 1]) + whipOut * 0.48;
  const stageTranslateX = interpolate(zoomOutP, [0, 1], [panX, 0]);
  const cardWidth = isPortrait ? 840 : 940;

  // Coordinates of the stacked card inside the centered coordinate space
  const centerX = width / 2;
  const centerY = height / 2;
  const arrowX = centerX + (cardWidth / 2 - 52) * stageScale + stageTranslateX;
  const arrowY = centerY - 66 * stageScale;
  const ozonePillX = centerX + 40;
  const ozonePillY = centerY + 86;

  // Cursor path mapped cleanly in screen space relative to current stage
  const cursorPath = [
    { t: 0.45, x: width * 0.88, y: height * 0.2 },
    { t: 1.5, x: isPortrait ? centerX + 355 : centerX + 465, y: isPortrait ? centerY - 82 : centerY - 102 },
    { t: clickArrow, x: arrowX, y: arrowY },
    { t: 2.3, x: arrowX - 40, y: arrowY + 24 },
    { t: 3.32, x: ozonePillX, y: ozonePillY },
    { t: clickOzone, x: ozonePillX, y: ozonePillY },
  ];

  const arrowActive = t >= clickArrow;
  const ozoneHovered = t >= 3.15;

  return (
    <LimeOrbBackdrop preset="search" audioPulse={audioPulse} showGrid>
      <AbsoluteFill
        style={{
          justifyContent: 'center',
          alignItems: 'center',
          opacity: 1 - whipOut * 0.9,
          transform: `translate3d(${stageTranslateX.toFixed(1)}px, 0, 0) scale(${stageScale.toFixed(4)})`,
          filter: whipOut > 0.15 ? `blur(${(whipOut * 14).toFixed(1)}px)` : 'none',
        }}
      >
        {/* Outer translucent stacked glass frame (revealed during zoom-out) */}
        <div
          style={{
            width: cardWidth,
            padding: isPortrait ? 26 : 30,
            borderRadius: 42,
            background:
              zoomOutP > 0.04
                ? `rgba(14, 21, 9, ${(0.56 * zoomOutP).toFixed(3)})`
                : 'transparent',
            border:
              zoomOutP > 0.04
                ? `1.5px solid rgba(184, 247, 38, ${(0.30 * zoomOutP).toFixed(3)})`
                : '1.5px solid transparent',
            boxShadow:
              zoomOutP > 0.04
                ? `0 40px 110px rgba(0, 0, 0, ${(0.68 * zoomOutP).toFixed(3)}), inset 0 1px 0 rgba(255,255,255,${(0.2 * zoomOutP).toFixed(3)})`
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
                'linear-gradient(135deg, rgba(255,255,255,0.11) 0%, rgba(18,26,12,0.82) 56%, rgba(10,15,6,0.9) 100%)',
              border: `1.5px solid ${arrowActive ? COLORS.limeBorder : COLORS.rimBright}`,
              boxShadow: `inset 0 1.5px 0 rgba(255,255,255,0.34), 0 24px 64px rgba(0,0,0,0.6), 0 0 ${arrowActive ? 48 : 20}px rgba(184,247,38,${arrowActive ? 0.28 : 0.1})`,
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
                  color: COLORS.ivory,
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
                boxShadow: `0 0 ${arrowActive ? 36 : 18}px rgba(184,247,38,0.48)`,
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

          {/* Secondary Stacked Result Pill: real logo-icon.png + Ozone Player + italic hear every frame */}
          <div
            style={{
              height: isPortrait ? 124 : 132,
              borderRadius: 30,
              padding: '0 30px',
              background: ozoneHovered
                ? 'linear-gradient(135deg, rgba(184,247,38,0.20) 0%, rgba(16,19,14,0.92) 60%)'
                : 'linear-gradient(135deg, rgba(255,255,255,0.08) 0%, rgba(12,18,8,0.88) 100%)',
              border: `1.5px solid ${ozoneHovered ? COLORS.lime : COLORS.limeBorder}`,
              boxShadow: `inset 0 1px 0 rgba(255,255,255,0.24), 0 20px 52px rgba(0,0,0,0.58), 0 0 ${ozoneHovered ? 46 : 18}px rgba(184,247,38,${ozoneHovered ? 0.34 : 0.14})`,
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'space-between',
              opacity: ozonePillEnter,
              transform: `translateY(${(1 - ozonePillEnter) * 28}px) scale(${ozonePress})`,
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
        enterAt={0.45}
        exitAt={clickOzone + 0.35}
      />
    </LimeOrbBackdrop>
  );
};
