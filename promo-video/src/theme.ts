import { Easing } from 'remotion';
import rawManifest from './generated/assets-manifest.json';

export type SlotName =
  | 'onboarding'
  | 'now-playing'
  | 'lyrics'
  | 'language-switch'
  | 'dual-play'
  | 'together';

export interface AssetSlot {
  type: 'video' | 'image' | 'fallback';
  src: string | null;
}

export interface AssetsManifest {
  generatedAt: string;
  hasBgm: boolean;
  bgmSrc: string | null;
  slots: Record<SlotName, AssetSlot>;
}

export const ASSETS_MANIFEST = rawManifest as AssetsManifest;

export const COLORS = {
  obsidian: '#0A0807',
  obsidianWarm: '#14110F',
  surface: '#141210',
  surfaceGlass: 'rgba(20, 18, 16, 0.78)',
  ivory: '#F5F1EB',
  ivorySoft: 'rgba(245, 241, 235, 0.78)',
  stone: '#9E968E',
  stoneMuted: 'rgba(158, 150, 142, 0.62)',
  lime: '#C8FF3D',
  limeSoft: 'rgba(200, 255, 61, 0.16)',
  limeBorder: 'rgba(200, 255, 61, 0.44)',
  amber: '#F5A54A',
  amberSoft: 'rgba(245, 165, 74, 0.22)',
  rimLight: 'rgba(255, 255, 255, 0.14)',
  rimBright: 'rgba(255, 255, 255, 0.28)',
} as const;

export const FONTS = {
  display:
    '"Plus Jakarta Sans", "Inter", -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Helvetica, Arial, sans-serif',
  mono:
    'ui-monospace, "SF Mono", "JetBrains Mono", Menlo, Monaco, Consolas, monospace',
} as const;

export const EASE_OUT_EXPO = Easing.bezier(0.22, 1, 0.36, 1);

export const SPRING_SNAPPY = {
  damping: 14,
  stiffness: 150,
  mass: 0.9,
} as const;

export const SPRING_SILKY = {
  damping: 16,
  stiffness: 120,
  mass: 1.0,
} as const;

export const VIDEO_DURATION_SECONDS = 22;
export const TRANSITION_SECONDS = 0.2;

export const SCENE_DURATIONS_SEC = {
  hook: 3.2,
  onboarding: 4.0,
  lyrics: 4.6,
  languageSwitch: 3.8,
  audioPower: 4.2,
  finale: 3.2,
} as const;
// Sum = 23.0s; 5 overlapping transitions * 0.2s = 1.0s => exact 22.0s output.

export interface PromoProps {
  fps?: number;
}
