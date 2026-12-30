import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

const rootDir = path.resolve(__dirname, '..');
const publicDir = path.join(rootDir, 'public');
const generatedDir = path.join(rootDir, 'src', 'generated');
const manifestPath = path.join(generatedDir, 'assets-manifest.json');

const SLOT_NAMES = [
  'onboarding',
  'now-playing',
  'lyrics',
  'language-switch',
  'dual-play',
  'together',
];

const LYRICS_CLIP_NAMES = Array.from({ length: 10 }, (_, idx) => {
  const num = String(idx + 1).padStart(2, '0');
  return `lyrics-${num}`;
});

const VIDEO_EXTS = ['.mp4', '.webm', '.mov'];
const IMAGE_EXTS = ['.png', '.jpg', '.jpeg', '.webp'];

function detectSlot(slotName) {
  for (const ext of VIDEO_EXTS) {
    const candidate = `${slotName}${ext}`;
    if (fs.existsSync(path.join(publicDir, candidate))) {
      return { type: 'video', src: candidate };
    }
  }
  for (const ext of IMAGE_EXTS) {
    const candidate = `${slotName}${ext}`;
    if (fs.existsSync(path.join(publicDir, candidate))) {
      return { type: 'image', src: candidate };
    }
  }
  return { type: 'fallback', src: null };
}

function detectFile(filename) {
  return fs.existsSync(path.join(publicDir, filename)) ? filename : null;
}

fs.mkdirSync(publicDir, { recursive: true });
fs.mkdirSync(generatedDir, { recursive: true });

const slots = {};
for (const name of SLOT_NAMES) {
  slots[name] = detectSlot(name);
}

const lyricsClips = {};
for (const name of LYRICS_CLIP_NAMES) {
  lyricsClips[name] = detectSlot(name);
}

const bgmSrc =
  detectFile('bgm.mp3') ?? detectFile('bgm.wav') ?? detectFile('bgm.m4a');
const conceptSfxSrc = detectFile('generated-sfx.wav');
const lyricsSfxSrc = detectFile('generated-lyrics-sfx.wav');

const logos = {
  icon: detectFile('logo-icon.png'),
  markWhite: detectFile('logo-mark-white.png'),
  markDark: detectFile('logo-mark-dark.png'),
};

const manifest = {
  generatedAt: new Date().toISOString(),
  hasBgm: Boolean(bgmSrc),
  bgmSrc,
  hasConceptSfx: Boolean(conceptSfxSrc),
  conceptSfxSrc,
  hasLyricsSfx: Boolean(lyricsSfxSrc),
  lyricsSfxSrc,
  logos,
  slots,
  lyricsClips,
};

fs.writeFileSync(manifestPath, `${JSON.stringify(manifest, null, 2)}\n`, 'utf8');

console.log('[scan-assets] Generated', path.relative(rootDir, manifestPath));
console.log(`[scan-assets] bgm.mp3: ${bgmSrc ? 'FOUND' : 'none (procedural SFX only)'}`);
console.log(`[scan-assets] generated-sfx.wav: ${conceptSfxSrc ? 'FOUND' : 'pending generate-sfx.py'}`);
console.log(`[scan-assets] generated-lyrics-sfx.wav: ${lyricsSfxSrc ? 'FOUND' : 'pending generate-sfx.py'}`);
console.log(`[scan-assets] logos: icon=${logos.icon ?? 'missing'}, white=${logos.markWhite ?? 'missing'}, dark=${logos.markDark ?? 'missing'}`);
for (const name of SLOT_NAMES) {
  const entry = slots[name];
  console.log(`[scan-assets]   ${name.padEnd(16)} -> ${entry.type}${entry.src ? ` (${entry.src})` : ' (animated mockup)'}`);
}
const foundLyricsClips = LYRICS_CLIP_NAMES.filter((k) => lyricsClips[k].type !== 'fallback').length;
console.log(`[scan-assets]   lyrics-01..10    -> ${foundLyricsClips}/10 real clips detected`);
