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

fs.mkdirSync(publicDir, { recursive: true });
fs.mkdirSync(generatedDir, { recursive: true });

const slots = {};
for (const name of SLOT_NAMES) {
  slots[name] = detectSlot(name);
}

const hasBgm = fs.existsSync(path.join(publicDir, 'bgm.mp3'));

const manifest = {
  generatedAt: new Date().toISOString(),
  hasBgm,
  bgmSrc: hasBgm ? 'bgm.mp3' : null,
  slots,
};

fs.writeFileSync(manifestPath, `${JSON.stringify(manifest, null, 2)}\n`, 'utf8');

console.log('[scan-assets] Generated', path.relative(rootDir, manifestPath));
console.log(`[scan-assets] bgm.mp3: ${hasBgm ? 'FOUND' : 'none (silent pulse fallback)'}`);
for (const name of SLOT_NAMES) {
  const entry = slots[name];
  console.log(`[scan-assets]   ${name.padEnd(16)} -> ${entry.type}${entry.src ? ` (${entry.src})` : ' (animated mockup)'}`);
}
