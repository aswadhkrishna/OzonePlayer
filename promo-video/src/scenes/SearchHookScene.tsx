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
import { BlindvfxBackdrop } from '../components/BlindvfxBackdrop';
import { GlassCursor } from '../components/GlassCursor';
import {
  EASE_IN_OUT_QUART,
  EASE_OUT_EXPO,
  FONTS,
  LOGO_ASSETS,
  SPRING_CLICK,
  SPRING_SNAPPY,
  TIMELINE,
} from '../theme';

const LIME = '#C8FF3D';

export const SearchHookScene: React.FC<{ audioPulse: number }> = ({ audioPulse }) => {
  const frame = useCurrentFrame();
  const { fps, width, height } = useVideoConfig();
  const isPortrait = height > width;
  const t = frame / fps;

  const ev = TIMELINE.conceptAd.scenes.searchHook.events;
  const clickArrow = ev.cursorClickArrow; // 1.48s
  const zoomOutAt = ev.zoomOutStart; // 1.65s
  const clickOzone = ev.cursorClickOzone; // 3.32s
  const sceneEnd = TIMELINE.conceptAd.scenes.searchHook.end; // 4.0s

  // 1) TRUE extreme macro search pan (scale 2.35 -> 1.05) following typing cursor
  const baseScale = isPortrait ? 1.88 : 2.35;
  const restScale = isPortrait ? 1.02 : 1.05;
  const macroPanStart = isPortrait ? 210 : 420;
  const macroPanEnd = isPortrait ? -95 : -180;

  const panX = interpolate(t, [0.0, 1.32], [macroPanStart, macroPanEnd], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_OUT_EXPO,
  });

  const pullBackSpring =
    t >= zoomOutAt
      ? spring({
          frame: Math.max(0, Math.round((t - zoomOutAt) * fps)),
          fps,
          config: { damping: 13, stiffness: 135, mass: 0.9 },
        })
      : 0;

  const zoomOutP = interpolate(t, [zoomOutAt, zoomOutAt + 0.85], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_OUT_EXPO,
  });

  // Fast zoom-through push (1.05 -> 2.8 + motion blur) straight into Scene 2 (ZERO black gap!)
  const pushThroughP = interpolate(t, [clickOzone + 0.1, sceneEnd + 0.2], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_IN_OUT_QUART,
  });

  const stageScale =
    baseScale + (restScale - baseScale) * pullBackSpring + pushThroughP * 1.75;
  const stageTranslateX = interpolate(zoomOutP, [0, 1], [panX, 0]);

  // Typewriter reveal 0.0s -> 1.3s
  const fullQuery = 'Let the music find you';
  const typedCount = Math.floor(
    interpolate(t, [0.08, 1.28], [0, fullQuery.length], {
      extrapolateLeft: 'clamp',
      extrapolateRight: 'clamp',
    }),
  );
  const shownText = fullQuery.slice(0, typedCount);

  // Crisp button press bounce
  const arrowPress =
    t >= clickArrow && t <= clickArrow + 0.26
      ? 0.85 +
        0.15 *
          spring({
            frame: Math.max(0, Math.round((t - clickArrow - 0.05) * fps)),
            fps,
            config: SPRING_CLICK,
          })
      : 1;

  // Ozone Player dropdown row expands smoothly during pull-back
  const dropdownSpring = spring({
    frame: Math.max(0, Math.round((t - zoomOutAt) * fps)),
    fps,
    config: SPRING_SNAPPY,
  });

  const ozonePress =
    t >= clickOzone && t <= clickOzone + 0.28
      ? 0.93 +
        0.07 *
          spring({
            frame: Math.max(0, Math.round((t - clickOzone - 0.04) * fps)),
            fps,
            config: SPRING_CLICK,
          })
      : 1;

  const cardWidth = isPortrait ? 860 : 980;
  const centerX = width / 2;
  const centerY = height / 2;

  // Exact screen-space target coordinates for the arrow button at clickArrow
  const arrowLocalOffsetY = isPortrait ? -74 : -78;
  const arrowAtClickX = centerX + (cardWidth / 2 - 58) * baseScale + macroPanEnd;
  const arrowAtClickY = centerY + arrowLocalOffsetY * baseScale;
  const ozoneClickX = centerX + 56;
  const ozoneClickY = centerY + (isPortrait ? 78 : 82);

  const cursorPath = [
    { t: 0.72, x: width * 0.9, y: height * 0.16 },
    { t: 1.32, x: arrowAtClickX + 40, y: arrowAtClickY - 26 },
    { t: clickArrow, x: arrowAtClickX, y: arrowAtClickY },
    { t: 2.38, x: centerX + 190, y: centerY + 18 },
    { t: 3.12, x: ozoneClickX, y: ozoneClickY },
    { t: clickOzone, x: ozoneClickX, y: ozoneClickY },
  ];

  const arrowLit = t >= clickArrow;
  const ozoneHovered = t >= 2.98;

  return (
    <BlindvfxBackdrop theme="limeGrid" audioPulse={audioPulse} showGrid>
      <AbsoluteFill
        style={{
          justifyContent: 'center',
          alignItems: 'center',
          // Zoom-through cleanly reveals Scene 2 directly underneath (zero black flash!)
          opacity: 1 - interpolate(pushThroughP, [0.42, 1.0], [0, 1], { extrapolateLeft: 'clamp', extrapolateRight: 'clamp' }),
          transform: `translate3d(${stageTranslateX.toFixed(1)}px, 0, 0) scale(${stageScale.toFixed(4)})`,
          filter: pushThroughP > 0.08 ? `blur(${(pushThroughP * 16).toFixed(1)}px)` : 'none',
        }}
      >
        {/* Unified frosted glass card container */}
        <div
          style={{
            width: cardWidth,
            padding: isPortrait ? 26 : 30,
            borderRadius: 44,
            background:
              zoomOutP > 0.04
                ? `rgba(14, 24, 10, ${(0.72 * zoomOutP).toFixed(3)})`
                : 'transparent',
            border:
              zoomOutP > 0.04
                ? `1.5px solid rgba(200, 255, 61, ${(0.36 * zoomOutP).toFixed(3)})`
                : '1.5px solid transparent',
            boxShadow:
              zoomOutP > 0.04
                ? `0 44px 120px rgba(0, 0, 0, ${(0.68 * zoomOutP).toFixed(3)}), inset 0 1.5px 0 rgba(255,255,255,${(0.24 * zoomOutP).toFixed(3)})`
                : 'none',
            display: 'flex',
            flexDirection: 'column',
            gap: 22,
          }}
        >
          {/* Massive Frosted Glass Search Pill */}
          <div
            style={{
              height: isPortrait ? 108 : 116,
              borderRadius: 999,
              padding: '0 18px 0 36px',
              background:
                'linear-gradient(135deg, rgba(255,255,255,0.16) 0%, rgba(20,34,12,0.88) 54%, rgba(10,16,7,0.94) 100%)',
              border: `2px solid ${arrowLit ? LIME : 'rgba(255,255,255,0.42)'}`,
              boxShadow: `inset 0 2px 0 rgba(255,255,255,0.42), 0 24px 68px rgba(0,0,0,0.58), 0 0 ${arrowLit ? 64 : 28}px rgba(200,255,61,${arrowLit ? 0.36 : 0.16})`,
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'space-between',
              gap: 20,
            }}
          >
            <div style={{ display: 'flex', alignItems: 'center', gap: 22, minWidth: 0 }}>
              <svg width={isPortrait ? 36 : 40} height={isPortrait ? 36 : 40} viewBox="0 0 24 24" fill="none">
                <circle cx="11" cy="11" r="7" stroke={LIME} strokeWidth="2.4" />
                <line x1="16.4" y1="16.4" x2="21" y2="21" stroke={LIME} strokeWidth="2.4" strokeLinecap="round" />
              </svg>

              <span
                style={{
                  fontFamily: FONTS.display,
                  fontSize: isPortrait ? 34 : 40,
                  fontWeight: 600,
                  letterSpacing: '-0.02em',
                  color: '#FFFFFF',
                  whiteSpace: 'nowrap',
                }}
              >
                {shownText}
                <span
                  style={{
                    display: 'inline-block',
                    width: 3.5,
                    height: isPortrait ? 36 : 42,
                    backgroundColor: LIME,
                    marginLeft: 6,
                    verticalAlign: 'middle',
                    opacity: Math.sin(t * 11) > 0 && t < clickArrow ? 1 : 0,
                    boxShadow: `0 0 12px ${LIME}`,
                  }}
                />
              </span>
            </div>

            {/* Circular → button */}
            <div
              style={{
                width: isPortrait ? 76 : 82,
                height: isPortrait ? 76 : 82,
                borderRadius: '50%',
                background: LIME,
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
                flexShrink: 0,
                transform: `scale(${arrowPress})`,
                boxShadow: `0 0 ${arrowLit ? 46 : 24}px rgba(200,255,61,0.58)`,
              }}
            >
              <svg width="36" height="36" viewBox="0 0 24 24" fill="none">
                <path
                  d="M5 12H19M13 6L19 12L13 18"
                  stroke="#050803"
                  strokeWidth="2.8"
                  strokeLinecap="round"
                  strokeLinejoin="round"
                />
              </svg>
            </div>
          </div>

          {/* Expanded Dropdown Row: real 76px logo-icon.png + Ozone Player + italic hear every frame */}
          <div
            style={{
              height: isPortrait ? 128 : 136,
              borderRadius: 32,
              padding: '0 32px',
              background: ozoneHovered
                ? 'linear-gradient(135deg, rgba(200,255,61,0.28) 0%, rgba(16,28,10,0.94) 60%)'
                : 'linear-gradient(135deg, rgba(255,255,255,0.10) 0%, rgba(12,20,9,0.92) 100%)',
              border: `2px solid ${ozoneHovered ? LIME : 'rgba(200,255,61,0.42)'}`,
              boxShadow: `inset 0 1.5px 0 rgba(255,255,255,0.28), 0 22px 54px rgba(0,0,0,0.56), 0 0 ${ozoneHovered ? 56 : 22}px rgba(200,255,61,${ozoneHovered ? 0.38 : 0.14})`,
              display: 'flex',
              alignItems: 'center',
              justifyContent: 'space-between',
              opacity: Math.min(1, dropdownSpring * 1.15),
              transform: `translateY(${((1 - dropdownSpring) * -22).toFixed(1)}px) scale(${((0.92 + dropdownSpring * 0.08) * ozonePress).toFixed(4)})`,
            }}
          >
            <div style={{ display: 'flex', alignItems: 'center', gap: 24 }}>
              <Img
                src={staticFile(LOGO_ASSETS.icon)}
                style={{
                  width: 76,
                  height: 76,
                  borderRadius: 19,
                  boxShadow: '0 12px 32px rgba(0,0,0,0.55), 0 0 32px rgba(200,255,61,0.42)',
                  flexShrink: 0,
                }}
              />
              <div style={{ display: 'flex', flexDirection: 'column', gap: 2 }}>
                <span
                  style={{
                    fontFamily: FONTS.display,
                    fontSize: isPortrait ? 38 : 42,
                    fontWeight: 800,
                    letterSpacing: '-0.03em',
                    color: LIME,
                    lineHeight: 1.02,
                  }}
                >
                  Ozone Player
                </span>
                <span
                  style={{
                    fontFamily: FONTS.serifItalic,
                    fontStyle: 'italic',
                    fontSize: isPortrait ? 24 : 26,
                    color: 'rgba(255,255,255,0.88)',
                  }}
                >
                  hear every frame
                </span>
              </div>
            </div>

            <div
              style={{
                width: 56,
                height: 56,
                borderRadius: '50%',
                backgroundColor: ozoneHovered ? LIME : 'rgba(200,255,61,0.2)',
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
                color: ozoneHovered ? '#050803' : LIME,
                fontSize: 28,
                fontWeight: 800,
              }}
            >
              &rarr;
            </div>
          </div>
        </div>
      </AbsoluteFill>

      {/* Bigger, sharper, glossy dark charcoal Glass Cursor */}
      <GlassCursor
        path={cursorPath}
        clicks={[clickArrow, clickOzone]}
        size={isPortrait ? 68 : 74}
        enterAt={0.72}
        exitAt={clickOzone + 0.34}
        rippleColor="#FFFFFF"
      />
    </BlindvfxBackdrop>
  );
};
