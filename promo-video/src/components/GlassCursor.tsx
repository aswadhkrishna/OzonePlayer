import React from 'react';
import { Easing, interpolate, spring, useCurrentFrame, useVideoConfig } from 'remotion';
import { COLORS, SPRING_CLICK } from '../theme';

export interface CursorKeyframe {
  /** Local scene time in seconds */
  t: number;
  x: number;
  y: number;
}

interface GlassCursorProps {
  /** Motion path waypoints in px relative to the positioned container */
  path: CursorKeyframe[];
  /** Local scene times (seconds) where tactile clicks occur */
  clicks?: number[];
  /** Arrow size in px */
  size?: number;
  /** Time (seconds) to fade in and fade out */
  enterAt?: number;
  exitAt?: number;
  /** Accent color for click ripple ring */
  rippleColor?: string;
}

const EASE_GLIDE = Easing.bezier(0.22, 1, 0.36, 1);

export const GlassCursor: React.FC<GlassCursorProps> = ({
  path,
  clicks = [],
  size = 54,
  enterAt = 0,
  exitAt,
  rippleColor = COLORS.lime,
}) => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();
  const t = frame / fps;

  if (!path.length) return null;

  // Interpolate X/Y piecewise with smooth ease-out-expo between waypoints
  let x = path[0].x;
  let y = path[0].y;
  if (path.length >= 2) {
    if (t <= path[0].t) {
      x = path[0].x;
      y = path[0].y;
    } else if (t >= path[path.length - 1].t) {
      x = path[path.length - 1].x;
      y = path[path.length - 1].y;
    } else {
      for (let i = 0; i < path.length - 1; i++) {
        const a = path[i];
        const b = path[i + 1];
        if (t >= a.t && t <= b.t) {
          const span = Math.max(0.001, b.t - a.t);
          const p = interpolate(t, [a.t, b.t], [0, 1], {
            extrapolateLeft: 'clamp',
            extrapolateRight: 'clamp',
            easing: EASE_GLIDE,
          });
          x = a.x + (b.x - a.x) * p;
          y = a.y + (b.y - a.y) * p;
          // subtle organic tilt velocity hint unused except span guard
          void span;
          break;
        }
      }
    }
  }

  // Subtle tilt based on horizontal movement direction
  const prevT = Math.max(0, t - 0.08);
  let prevX = x;
  if (path.length >= 2 && prevT >= path[0].t) {
    for (let i = 0; i < path.length - 1; i++) {
      const a = path[i];
      const b = path[i + 1];
      if (prevT >= a.t && prevT <= b.t) {
        const p = interpolate(prevT, [a.t, b.t], [0, 1], {
          extrapolateLeft: 'clamp',
          extrapolateRight: 'clamp',
          easing: EASE_GLIDE,
        });
        prevX = a.x + (b.x - a.x) * p;
        break;
      }
    }
  }
  const tiltDeg = Math.max(-14, Math.min(14, (x - prevX) * 0.22));

  // Click press scale bounce
  let clickScale = 1;
  for (const ct of clicks) {
    const dt = t - ct;
    if (dt >= -0.04 && dt <= 0.28) {
      if (dt < 0.05) {
        clickScale = Math.min(
          clickScale,
          interpolate(dt, [-0.04, 0.05], [1, 0.78], {
            extrapolateLeft: 'clamp',
            extrapolateRight: 'clamp',
          }),
        );
      } else {
        const rebound = spring({
          frame: Math.max(0, Math.round((dt - 0.05) * fps)),
          fps,
          config: SPRING_CLICK,
        });
        clickScale = Math.min(clickScale, 0.78 + 0.22 * rebound);
      }
    }
  }

  const fadeIn = interpolate(t, [enterAt, enterAt + 0.22], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
  });
  const fadeOut =
    exitAt !== undefined
      ? interpolate(t, [exitAt - 0.2, exitAt], [1, 0], {
          extrapolateLeft: 'clamp',
          extrapolateRight: 'clamp',
        })
      : 1;
  const opacity = fadeIn * fadeOut;

  return (
    <div
      style={{
        position: 'absolute',
        left: 0,
        top: 0,
        width: '100%',
        height: '100%',
        pointerEvents: 'none',
        zIndex: 60,
      }}
    >
      {/* Tactile Click Ripple Rings centered right at cursor hotspot */}
      {clicks.map((ct, idx) => {
        const dt = t - ct;
        if (dt < 0 || dt > 0.62) return null;
        const p = dt / 0.62;
        const ease = 1 - Math.pow(1 - p, 3);
        const outerSize = 24 + ease * 130;
        const innerSize = 14 + ease * 68;
        // Look up cursor position at click time ct
        let cx = path[path.length - 1].x;
        let cy = path[path.length - 1].y;
        for (let i = 0; i < path.length - 1; i++) {
          const a = path[i];
          const b = path[i + 1];
          if (ct >= a.t && ct <= b.t) {
            const kp = interpolate(ct, [a.t, b.t], [0, 1], {
              extrapolateLeft: 'clamp',
              extrapolateRight: 'clamp',
              easing: EASE_GLIDE,
            });
            cx = a.x + (b.x - a.x) * kp;
            cy = a.y + (b.y - a.y) * kp;
            break;
          }
        }
        return (
          <React.Fragment key={idx}>
            <div
              style={{
                position: 'absolute',
                left: cx - outerSize / 2,
                top: cy - outerSize / 2,
                width: outerSize,
                height: outerSize,
                borderRadius: '50%',
                border: `2.5px solid ${rippleColor}`,
                opacity: (1 - p) * 0.9,
                boxShadow: `0 0 24px ${rippleColor}`,
              }}
            />
            <div
              style={{
                position: 'absolute',
                left: cx - innerSize / 2,
                top: cy - innerSize / 2,
                width: innerSize,
                height: innerSize,
                borderRadius: '50%',
                background: `radial-gradient(circle, rgba(255,255,255,0.45) 0%, transparent 70%)`,
                opacity: (1 - p) * 0.72,
              }}
            />
          </React.Fragment>
        );
      })}

      {/* 3D Translucent Glass Cursor Arrow (hotspot at top-left tip 8,6) */}
      <div
        style={{
          position: 'absolute',
          left: x - size * 0.14,
          top: y - size * 0.1,
          width: size,
          height: size * 1.15,
          opacity,
          transformOrigin: `${size * 0.14}px ${size * 0.1}px`,
          transform: `rotate(${tiltDeg}deg) scale(${clickScale})`,
          filter:
            'drop-shadow(0 16px 26px rgba(0, 0, 0, 0.78)) drop-shadow(0 0 12px rgba(184, 247, 38, 0.22))',
        }}
      >
        <svg width="100%" height="100%" viewBox="0 0 56 64" fill="none">
          <defs>
            <linearGradient id="gc-body" x1="6" y1="4" x2="42" y2="56" gradientUnits="userSpaceOnUse">
              <stop offset="0%" stopColor="rgba(68, 76, 62, 0.94)" />
              <stop offset="46%" stopColor="rgba(22, 26, 20, 0.92)" />
              <stop offset="100%" stopColor="rgba(8, 10, 7, 0.96)" />
            </linearGradient>
            <linearGradient id="gc-rim" x1="6" y1="2" x2="46" y2="48" gradientUnits="userSpaceOnUse">
              <stop offset="0%" stopColor="rgba(255, 255, 255, 0.98)" />
              <stop offset="38%" stopColor="rgba(245, 241, 235, 0.62)" />
              <stop offset="76%" stopColor={rippleColor} stopOpacity="0.45" />
              <stop offset="100%" stopColor="rgba(255, 255, 255, 0.18)" />
            </linearGradient>
            <linearGradient id="gc-sheen" x1="10" y1="8" x2="32" y2="34" gradientUnits="userSpaceOnUse">
              <stop offset="0%" stopColor="rgba(255, 255, 255, 0.36)" />
              <stop offset="100%" stopColor="rgba(255, 255, 255, 0)" />
            </linearGradient>
          </defs>

          {/* Main beveled arrow */}
          <path
            d="M8 6L46 31.5C48.2 33 47.4 36.4 44.8 36.8L29.6 39L21.5 53.8C20.2 56.2 16.6 55.6 16.1 52.9L8 6Z"
            fill="url(#gc-body)"
            stroke="url(#gc-rim)"
            strokeWidth="2.4"
            strokeLinejoin="round"
          />

          {/* Top directional specular bevel */}
          <path
            d="M11.8 11.4L39.6 30.2L26.8 32.1L11.8 11.4Z"
            fill="url(#gc-sheen)"
          />

          {/* Inner crisp tip highlight */}
          <path
            d="M10.5 9L24 44"
            stroke="rgba(255,255,255,0.22)"
            strokeWidth="1.2"
            strokeLinecap="round"
          />
        </svg>
      </div>
    </div>
  );
};
