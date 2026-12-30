import React from 'react';
import { Easing, interpolate, spring, useVideoConfig } from 'remotion';
import { FONTS } from '../theme';

const EASE_ODOMETER = Easing.bezier(0.16, 1, 0.3, 1);

interface OdometerCounterProps {
  /** Local time in seconds */
  timeSec: number;
  /** Start time of numeric roll (s) */
  startSec: number;
  /** End/landing time of numeric roll (s) */
  endSec: number;
  /** Starting numeric value */
  from?: number;
  /** Ending numeric value */
  to: number;
  /** Optional prefix (e.g., "OVER ") */
  prefix?: string;
  /** Optional suffix (e.g., "+", "M+") */
  suffix?: string;
  /** Decimal digits to display (default 0) */
  decimals?: number;
  /** Add comma thousands separators (default true) */
  useGrouping?: boolean;
  /** Font size in px */
  fontSize?: number;
  color?: string;
  fontFamily?: string;
  fontWeight?: number;
  letterSpacing?: string;
  style?: React.CSSProperties;
}

export const OdometerCounter: React.FC<OdometerCounterProps> = ({
  timeSec,
  startSec,
  endSec,
  from = 0,
  to,
  prefix = '',
  suffix = '',
  decimals = 0,
  useGrouping = true,
  fontSize = 84,
  color = '#C8FF3D',
  fontFamily = FONTS.display,
  fontWeight = 800,
  letterSpacing = '-0.03em',
  style,
}) => {
  const { fps } = useVideoConfig();

  const progress = interpolate(timeSec, [startSec, endSec], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_ODOMETER,
  });

  // Estimate instantaneous roll velocity for subtle vertical motion blur (0..4px)
  const dt = 0.025;
  const prevP = interpolate(timeSec - dt, [startSec, endSec], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_ODOMETER,
  });
  const velocity = Math.abs(progress - prevP) / dt; // ~0..3.5
  const isRolling = timeSec >= startSec && timeSec < endSec;
  const blurPx = isRolling ? Math.min(4, velocity * 1.45) : 0;

  // Snappy landing spring pop: 1.06 -> 1.0 right as the odometer lands
  const landed = timeSec >= endSec;
  let landScale = 1;
  if (landed && timeSec <= endSec + 0.45) {
    const s = spring({
      frame: Math.max(0, Math.round((timeSec - endSec) * fps)),
      fps,
      config: { damping: 12, stiffness: 260, mass: 0.7 },
    });
    landScale = 1.06 - s * 0.06;
  }

  const currentVal = from + (to - from) * progress;
  const roundedVal =
    decimals > 0
      ? currentVal.toFixed(decimals)
      : Math.round(currentVal).toLocaleString('en-US', { useGrouping });

  const displayText =
    decimals > 0 && useGrouping
      ? Number(roundedVal).toLocaleString('en-US', {
          minimumFractionDigits: decimals,
          maximumFractionDigits: decimals,
        })
      : roundedVal;

  return (
    <span
      style={{
        display: 'inline-block',
        fontFamily,
        fontSize,
        fontWeight,
        letterSpacing,
        fontVariantNumeric: 'tabular-nums',
        color,
        lineHeight: 1.0,
        whiteSpace: 'nowrap',
        filter: blurPx > 0.25 ? `blur(${blurPx.toFixed(2)}px)` : 'none',
        transform: `scale(${landScale.toFixed(4)})`,
        transformOrigin: 'left center',
        ...style,
      }}
    >
      {prefix}
      {displayText}
      {suffix}
    </span>
  );
};

interface AnimatedDownloadBadgeProps {
  /** Outer badge diameter in px */
  size?: number;
  /** Local time in seconds */
  timeSec: number;
  /** Time when SVG progress ring begins sweeping 0% -> 100% */
  startSec: number;
  /** Duration of ring fill in seconds (default 0.8s = 24 frames @ 30fps) */
  fillDurationSec?: number;
  /** Show 2 outer luminous translucent halo rings (for large corner badges) */
  showHalos?: boolean;
  /** Optional small sub-label beneath icon (not normally needed) */
  style?: React.CSSProperties;
}

export const AnimatedDownloadBadge: React.FC<AnimatedDownloadBadgeProps> = ({
  size = 124,
  timeSec,
  startSec,
  fillDurationSec = 0.8,
  showHalos = false,
  style,
}) => {
  const { fps } = useVideoConfig();
  const endSec = startSec + fillDurationSec;

  const progress = interpolate(timeSec, [startSec, endSec], [0, 1], {
    extrapolateLeft: 'clamp',
    extrapolateRight: 'clamp',
    easing: EASE_ODOMETER,
  });

  const isDone = timeSec >= endSec;
  const doneElapsed = Math.max(0, timeSec - endSec);

  // Subtle downward bounce on arrow while downloading
  const arrowBounceY =
    timeSec >= startSec && !isDone ? Math.sin((timeSec - startSec) * 14) * (size * 0.045) : 0;

  // Checkmark snap-in spring overshoot
  const checkSpring = isDone
    ? spring({
        frame: Math.round(doneElapsed * fps),
        fps,
        config: { damping: 9.5, stiffness: 260, mass: 0.68 },
      })
    : 0;

  // Outward radial lime pulse ring triggered right on completion
  const pulseP = isDone ? Math.min(1, doneElapsed / 0.65) : 0;
  const pulseScale = 1 + pulseP * 0.85;
  const pulseOpacity = isDone ? (1 - pulseP) * 0.78 : 0;

  // SVG stroke-dashoffset ring math
  const strokeW = Math.max(3, size * 0.068);
  const radius = (size - strokeW) / 2 - size * 0.06;
  const circumference = 2 * Math.PI * radius;
  const dashOffset = circumference * (1 - progress);

  const iconSize = size * 0.48;

  return (
    <div
      style={{
        position: 'relative',
        width: size,
        height: size,
        display: 'flex',
        alignItems: 'center',
        justifyContent: 'center',
        flexShrink: 0,
        ...style,
      }}
    >
      {/* Optional concentric luminous outer halo rings */}
      {showHalos ? (
        <>
          <div
            style={{
              position: 'absolute',
              inset: -Math.round(size * 0.22),
              borderRadius: '50%',
              backgroundColor: 'rgba(200, 255, 61, 0.42)',
              opacity: 0.22,
              pointerEvents: 'none',
            }}
          />
          <div
            style={{
              position: 'absolute',
              inset: -Math.round(size * 0.105),
              borderRadius: '50%',
              backgroundColor: 'rgba(200, 255, 61, 0.42)',
              opacity: 0.38,
              border: '1px solid rgba(255, 255, 255, 0.2)',
              pointerEvents: 'none',
            }}
          />
        </>
      ) : null}

      {/* Outward radial lime pulse ring when download completes -> ✓ */}
      {isDone && pulseOpacity > 0.01 ? (
        <div
          style={{
            position: 'absolute',
            inset: 0,
            borderRadius: '50%',
            border: `${Math.max(2, Math.round(size * 0.025))}px solid #C8FF3D`,
            transform: `scale(${pulseScale.toFixed(3)})`,
            opacity: pulseOpacity,
            pointerEvents: 'none',
          }}
        />
      ) : null}

      {/* Core luminous Ozone Lime circle */}
      <div
        style={{
          position: 'relative',
          width: '100%',
          height: '100%',
          borderRadius: '50%',
          background: isDone
            ? 'radial-gradient(circle at 34% 28%, #E6FF96 0%, #86DA12 100%)'
            : 'radial-gradient(circle at 34% 28%, #1C2E10 0%, #0D1708 100%)',
          boxShadow: isDone
            ? 'inset 0 2px 0 rgba(255,255,255,0.62), 0 14px 36px rgba(0,0,0,0.48), 0 0 38px rgba(200,255,61,0.56)'
            : 'inset 0 1.5px 0 rgba(255,255,255,0.22), 0 12px 30px rgba(0,0,0,0.46), 0 0 24px rgba(200,255,61,0.28)',
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'center',
        }}
      >
        {/* SVG circular progress ring */}
        <svg
          width={size}
          height={size}
          viewBox={`0 0 ${size} ${size}`}
          style={{ position: 'absolute', inset: 0, transform: 'rotate(-90deg)' }}
        >
          {/* Faint track ring */}
          <circle
            cx={size / 2}
            cy={size / 2}
            r={radius}
            fill="none"
            stroke={isDone ? 'rgba(6, 12, 3, 0.16)' : 'rgba(200, 255, 61, 0.22)'}
            strokeWidth={strokeW}
          />
          {/* Animated progress sweep */}
          <circle
            cx={size / 2}
            cy={size / 2}
            r={radius}
            fill="none"
            stroke={isDone ? 'rgba(6, 12, 3, 0.28)' : '#C8FF3D'}
            strokeWidth={strokeW}
            strokeLinecap="round"
            strokeDasharray={circumference}
            strokeDashoffset={dashOffset}
          />
        </svg>

        {/* Center ↓ arrow -> snaps cleanly into bold dark ✓ checkmark */}
        {!isDone ? (
          <svg
            width={iconSize}
            height={iconSize}
            viewBox="0 0 24 24"
            fill="none"
            style={{
              transform: `translateY(${arrowBounceY.toFixed(1)}px)`,
              position: 'relative',
            }}
          >
            <path
              d="M12 4.5V16.5M12 16.5L7 11.5M12 16.5L17 11.5"
              stroke="#C8FF3D"
              strokeWidth="2.8"
              strokeLinecap="round"
              strokeLinejoin="round"
            />
            <path
              d="M6.5 19.5H17.5"
              stroke="#C8FF3D"
              strokeWidth="2.4"
              strokeLinecap="round"
              opacity="0.72"
            />
          </svg>
        ) : (
          <svg
            width={iconSize * 1.06}
            height={iconSize * 1.06}
            viewBox="0 0 24 24"
            fill="none"
            style={{
              transform: `scale(${(0.5 + checkSpring * 0.5).toFixed(3)})`,
              position: 'relative',
            }}
          >
            <path
              d="M5 12.8L9.6 17.4L19.2 7.2"
              stroke="#050A02"
              strokeWidth="3.4"
              strokeLinecap="round"
              strokeLinejoin="round"
            />
          </svg>
        )}
      </div>
    </div>
  );
};
