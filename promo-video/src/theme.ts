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

// Warm Obsidian (#070709) studio base paired with true Ozone Lime sampled from
// ozone-app-icons/branding/ozone-icon-lime-512.png (#B8FB08) + tasteful scene accents
export const COLORS = {
  obsidian: '#070709',
  obsidianDeep: '#040406',
  forestWash: '#0D130A',
  chartreuseWash: '#1A280A',
  surface: '#101216',
  surfaceGlass: 'rgba(13, 15, 20, 0.76)',
  surfaceGlassStrong: 'rgba(10, 12, 16, 0.88)',
  ivory: '#F5F1EB',
  ivoryBright: '#FBF9F4',
  ivorySoft: 'rgba(245, 241, 235, 0.84)',
  ivoryMuted: 'rgba(245, 241, 235, 0.62)',
  stone: '#A4A9B0',
  stoneMuted: 'rgba(164, 169, 176, 0.68)',
  // True sampled OzonePlayer brand lime (from #B8FB08 waveform squircle)
  lime: '#B8F726',
  limePeak: '#DCFF7A',
  limeDeep: '#5FA612',
  limeOrb: '#98E310',
  limeSoft: 'rgba(184, 247, 38, 0.16)',
  limeGlow: 'rgba(184, 247, 38, 0.34)',
  limeGrid: 'rgba(184, 247, 38, 0.11)',
  limeBorder: 'rgba(184, 247, 38, 0.46)',
  // Scene-adaptive editorial studio accents ("Color From Every Cover")
  amber: '#F5A623',
  amberBurnt: '#C45E1A',
  amberSoft: 'rgba(245, 166, 35, 0.22)',
  amberBorder: 'rgba(245, 166, 35, 0.46)',
  coral: '#F0844A',
  coralSoft: 'rgba(240, 132, 74, 0.20)',
  violet: '#8A66E0',
  violetSoft: 'rgba(138, 102, 224, 0.18)',
  teal: '#2AD4BE',
  tealDeep: '#127D72',
  tealSoft: 'rgba(42, 212, 190, 0.20)',
  tealBorder: 'rgba(42, 212, 190, 0.48)',
  gold: '#F5C453',
  goldSoft: 'rgba(245, 196, 83, 0.20)',
  goldBorder: 'rgba(245, 196, 83, 0.48)',
  indigo: '#5E72EB',
  indigoSoft: 'rgba(94, 114, 235, 0.22)',
  cyan: '#45D9FF',
  cyanSoft: 'rgba(69, 217, 255, 0.20)',
  cyanBorder: 'rgba(69, 217, 255, 0.50)',
  lavender: '#C7B8FF',
  rimLight: 'rgba(255, 255, 255, 0.16)',
  rimBright: 'rgba(255, 255, 255, 0.34)',
} as const;

export const FONTS = {
  display:
    '"Inter", "Plus Jakarta Sans", -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Helvetica, Arial, sans-serif',
  serifItalic: '"Georgia", "Times New Roman", serif',
  mono: 'ui-monospace, "SF Mono", "JetBrains Mono", Menlo, Monaco, Consolas, monospace',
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
