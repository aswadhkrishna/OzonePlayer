import { Easing } from 'remotion';
import rawManifest from './generated/assets-manifest.json';
import rawTimeline from './timeline.json';

export type SlotName =
  | 'onboarding'
  | 'now-playing'
  | 'lyrics'
  | 'language-switch'
  | 'dual-play'
  | 'together';

export type LyricsClipSlot =
  | 'lyrics-01'
  | 'lyrics-02'
  | 'lyrics-03'
  | 'lyrics-04'
  | 'lyrics-05'
  | 'lyrics-06'
  | 'lyrics-07'
  | 'lyrics-08'
  | 'lyrics-09'
  | 'lyrics-10';

export interface AssetSlot {
  type: 'video' | 'image' | 'fallback';
  src: string | null;
}

export interface AssetsManifest {
  generatedAt: string;
  hasBgm: boolean;
  bgmSrc: string | null;
  hasConceptSfx?: boolean;
  conceptSfxSrc?: string | null;
  hasLyricsSfx?: boolean;
  lyricsSfxSrc?: string | null;
  logos?: {
    icon: string | null;
    markWhite: string | null;
    markDark: string | null;
  };
  slots: Record<SlotName, AssetSlot>;
  lyricsClips?: Record<LyricsClipSlot, AssetSlot>;
}

export const ASSETS_MANIFEST = rawManifest as AssetsManifest;
export const TIMELINE = rawTimeline;

// Deep Obsidian-Lime studio palette sampled directly from real assets/ozone_logo.png
// (Median bright green: #98F446, P90 highlight: #CBFE96)
export const COLORS = {
  obsidian: '#070904',
  obsidianDeep: '#050703',
  forestWash: '#0E1508',
  chartreuseWash: '#1A290D',
  surface: '#10150B',
  surfaceGlass: 'rgba(16, 22, 11, 0.72)',
  surfaceGlassStrong: 'rgba(14, 19, 9, 0.86)',
  ivory: '#F5F1EB',
  ivorySoft: 'rgba(245, 241, 235, 0.78)',
  ivoryMuted: 'rgba(245, 241, 235, 0.56)',
  stone: '#9AA391',
  stoneMuted: 'rgba(154, 163, 145, 0.62)',
  // Sampled OzonePlayer brand lime
  lime: '#98F446',
  limePeak: '#CBFE96',
  limeDeep: '#56A61F',
  limeOrb: '#7AD932',
  limeSoft: 'rgba(152, 244, 70, 0.16)',
  limeGlow: 'rgba(152, 244, 70, 0.34)',
  limeGrid: 'rgba(152, 244, 70, 0.14)',
  limeBorder: 'rgba(152, 244, 70, 0.48)',
  amber: '#F5B159',
  amberSoft: 'rgba(245, 177, 89, 0.22)',
  rimLight: 'rgba(255, 255, 255, 0.15)',
  rimBright: 'rgba(255, 255, 255, 0.34)',
} as const;

export const FONTS = {
  display:
    '"Inter", "Plus Jakarta Sans", -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Helvetica, Arial, sans-serif',
  serifItalic:
    '"Georgia", "Times New Roman", serif',
  mono:
    'ui-monospace, "SF Mono", "JetBrains Mono", Menlo, Monaco, Consolas, monospace',
} as const;

export const EASE_OUT_EXPO = Easing.bezier(0.22, 1, 0.36, 1);
export const EASE_IN_OUT_QUART = Easing.bezier(0.76, 0, 0.24, 1);
export const EASE_WHIP = Easing.bezier(0.16, 1, 0.3, 1);

export const SPRING_SNAPPY = {
  damping: 15,
  stiffness: 180,
  mass: 0.85,
} as const;

export const SPRING_SILKY = {
  damping: 18,
  stiffness: 120,
  mass: 0.95,
} as const;

export const SPRING_CLICK = {
  damping: 12,
  stiffness: 260,
  mass: 0.65,
} as const;

export const VIDEO_DURATION_SECONDS = TIMELINE.conceptAd.totalDurationSec;
export const LYRICS_SHOWCASE_DURATION_SECONDS = TIMELINE.lyricsShowcase.totalDurationSec;

export const SCENE_DURATIONS_SEC = {
  searchHook: TIMELINE.conceptAd.scenes.searchHook.duration,
  discoveryWall: TIMELINE.conceptAd.scenes.discoveryWall.duration,
  languageStack: TIMELINE.conceptAd.scenes.languageStack.duration,
  pingPongPhone: TIMELINE.conceptAd.scenes.pingPongPhone.duration,
  enginePingPong: TIMELINE.conceptAd.scenes.enginePingPong.duration,
  watermarkBadges: TIMELINE.conceptAd.scenes.watermarkBadges.duration,
  logoBloom: TIMELINE.conceptAd.scenes.logoBloom.duration,
} as const;

export const LOGO_ASSETS = {
  icon: ASSETS_MANIFEST.logos?.icon ?? 'logo-icon.png',
  markWhite: ASSETS_MANIFEST.logos?.markWhite ?? 'logo-mark-white.png',
  markDark: ASSETS_MANIFEST.logos?.markDark ?? 'logo-mark-dark.png',
} as const;

export interface PromoProps {
  fps?: number;
}
