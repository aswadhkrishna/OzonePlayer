#!/usr/bin/env python3
"""Procedural frame-synced stereo 48 kHz SFX generator for OzonePlayer promo videos.

Reads exact timestamps from promo-video/src/timeline.json and synthesizes:
  - public/generated-sfx.wav        (28.0s main concept ad Blindvfx-style tactile SFX)
  - public/generated-lyrics-sfx.wav (30.0s standalone 10-style Lyrics Showcase SFX)

Zero external audio dependencies — pure Python standard library (math, struct, wave, json, random).
Normalized safely to -1.5 dBFS peak with zero clipping.
"""

from __future__ import annotations

import json
import math
import random
import struct
import wave
from pathlib import Path

SAMPLE_RATE = 48_000
ROOT_DIR = Path(__file__).resolve().parent.parent
TIMELINE_PATH = ROOT_DIR / "src" / "timeline.json"
PUBLIC_DIR = ROOT_DIR / "public"
TARGET_PEAK_DB = -1.5


def make_buffer(duration_sec: float) -> tuple[list[float], list[float]]:
    n = int(round(duration_sec * SAMPLE_RATE))
    return [0.0] * n, [0.0] * n


def add_mono(
    left: list[float],
    right: list[float],
    start_sec: float,
    samples: list[float],
    gain: float = 1.0,
    pan: float = 0.0,
) -> None:
    """Pan in [-1.0 (L), 1.0 (R)] using equal-power panning."""
    start_idx = int(round(start_sec * SAMPLE_RATE))
    angle = (max(-1.0, min(1.0, pan)) + 1.0) * (math.pi / 4.0)
    gl = math.cos(angle) * gain
    gr = math.sin(angle) * gain
    n_total = len(left)
    for i, s in enumerate(samples):
        idx = start_idx + i
        if 0 <= idx < n_total:
            left[idx] += s * gl
            right[idx] += s * gr


def glass_click(freq_hi: float = 2150.0, dur: float = 0.055) -> list[float]:
    """Crisp tactile glass mouse-click pop (transient snap + damped woody body)."""
    n = int(round(dur * SAMPLE_RATE))
    out: list[float] = []
    rng = random.Random(101)
    for i in range(n):
        t = i / SAMPLE_RATE
        # Sharp high transient tick
        tick = math.sin(2.0 * math.pi * freq_hi * t) * math.exp(-t * 170.0)
        # Micro body click around 620 Hz
        body = math.sin(2.0 * math.pi * 620.0 * t) * math.exp(-t * 95.0)
        # Subtle noise snap
        snap = (rng.uniform(-1.0, 1.0)) * math.exp(-t * 280.0)
        env = min(1.0, t / 0.0009)
        out.append((tick * 0.52 + body * 0.36 + snap * 0.24) * env)
    return out


def mechanical_tick(freq: float = 1480.0, dur: float = 0.032) -> list[float]:
    """Light rapid mechanical/glass micro-click for per-letter kinetic word morphs."""
    n = int(round(dur * SAMPLE_RATE))
    out: list[float] = []
    for i in range(n):
        t = i / SAMPLE_RATE
        env = math.exp(-t * 185.0) * min(1.0, t / 0.0006)
        val = (
            math.sin(2.0 * math.pi * freq * t) * 0.65
            + math.sin(2.0 * math.pi * (freq * 1.92) * t) * 0.25
        )
        out.append(val * env)
    return out


def harmonic_ping(freq: float = 880.0, dur: float = 0.42) -> list[float]:
    """Clean crystalline confirmation ping (e.g., language switched ML)."""
    n = int(round(dur * SAMPLE_RATE))
    out: list[float] = []
    for i in range(n):
        t = i / SAMPLE_RATE
        env = math.exp(-t * 8.5) * min(1.0, t / 0.004)
        val = (
            math.sin(2.0 * math.pi * freq * t) * 0.62
            + math.sin(2.0 * math.pi * (freq * 1.5) * t) * 0.28 * math.exp(-t * 4.0)
            + math.sin(2.0 * math.pi * (freq * 2.0) * t) * 0.14 * math.exp(-t * 7.0)
        )
        out.append(val * env)
    return out


def whip_whoosh(dur: float = 0.34, seed: int = 7) -> tuple[list[float], list[float]]:
    """Tight low-passed stereo air whoosh + gentle sub-thump punch."""
    n = int(round(dur * SAMPLE_RATE))
    rng = random.Random(seed)
    lp_l = 0.0
    lp_r = 0.0
    out_l: list[float] = []
    out_r: list[float] = []
    for i in range(n):
        p = i / max(1, n - 1)
        t = i / SAMPLE_RATE
        # Smooth bell envelope peaking early-mid
        env = math.sin(math.pi * (p ** 0.72)) ** 1.4
        # Filter sweeps up then softly closes
        alpha = 0.03 + 0.16 * math.sin(math.pi * p)
        n_l = rng.uniform(-1.0, 1.0)
        n_r = rng.uniform(-1.0, 1.0)
        lp_l += alpha * (n_l - lp_l)
        lp_r += alpha * (n_r - lp_r)
        # Subtle sub thump right at the cut
        sub_f = 115.0 * math.exp(-t * 14.0) + 42.0
        sub = math.sin(2.0 * math.pi * sub_f * t) * math.exp(-t * 13.0) * 0.42
        out_l.append(lp_l * env * 0.85 + sub)
        out_r.append(lp_r * env * 0.85 + sub)
    return out_l, out_r


def sonar_ping(freq: float = 1174.66, dur: float = 0.85) -> list[float]:
    """Soft muted radar sonar ping for Listen Together / LAN Radar."""
    n = int(round(dur * SAMPLE_RATE))
    out: list[float] = []
    for i in range(n):
        t = i / SAMPLE_RATE
        env = math.exp(-t * 4.8) * min(1.0, t / 0.012)
        val = (
            math.sin(2.0 * math.pi * freq * t) * 0.7
            + math.sin(2.0 * math.pi * (freq * 0.5) * t) * 0.3
        )
        out.append(val * env)
    return out


def bass_pulse_intro(dur: float = 4.2, bpm: float = 118.0) -> list[float]:
    """Subtle warm rhythmic bass pulse intro during Scene 1."""
    n = int(round(dur * SAMPLE_RATE))
    out = [0.0] * n
    beat_sec = 60.0 / bpm
    beat = 0.0
    while beat < dur - 0.1:
        b_start = int(round(beat * SAMPLE_RATE))
        b_len = int(round(0.28 * SAMPLE_RATE))
        for j in range(b_len):
            idx = b_start + j
            if idx >= n:
                break
            t = j / SAMPLE_RATE
            env = math.exp(-t * 12.0) * min(1.0, t / 0.006)
            # Soft ramp in/out over the whole intro
            global_env = min(1.0, (idx / SAMPLE_RATE) / 0.45) * min(
                1.0, (dur - idx / SAMPLE_RATE) / 0.35
            )
            f = 96.0 * math.exp(-t * 18.0) + 49.0
            out[idx] += math.sin(2.0 * math.pi * f * t) * env * global_env * 0.24
        beat += beat_sec
    return out


def logo_bloom_chord(dur: float = 4.0) -> tuple[list[float], list[float]]:
    """Clean cinematic sub-drop + warm glassy major-9th chord decay to silence."""
    n = int(round(dur * SAMPLE_RATE))
    out_l = [0.0] * n
    out_r = [0.0] * n
    # Dmaj9 voicing: D3, A3, F#4, E5, A5 (warm optimistic tech resolve)
    notes = [
        (146.83, 0.22, -0.35, 1.3),
        (220.00, 0.19, 0.35, 1.4),
        (369.99, 0.15, -0.22, 1.6),
        (659.25, 0.11, 0.26, 2.0),
        (880.00, 0.08, 0.0, 2.4),
    ]
    for i in range(n):
        t = i / SAMPLE_RATE
        # Smooth tail silence at end
        tail_fade = max(0.0, min(1.0, (dur - t) / 0.48))
        # Cinematic sub-drop impact
        sub_f = 98.0 * math.exp(-t * 4.5) + 40.0
        sub_env = math.exp(-t * 2.2) * min(1.0, t / 0.015) * tail_fade
        sub = math.sin(2.0 * math.pi * sub_f * t) * sub_env * 0.34
        l_val = sub
        r_val = sub
        for freq, amp, pan, decay in notes:
            env = math.exp(-t * decay) * min(1.0, t / 0.045) * tail_fade
            # Tiny stereo detune chorus shimmer
            s_l = math.sin(2.0 * math.pi * (freq * 0.9985) * t)
            s_r = math.sin(2.0 * math.pi * (freq * 1.0015) * t)
            angle = (pan + 1.0) * (math.pi / 4.0)
            l_val += s_l * amp * env * math.cos(angle) * 1.25
            r_val += s_r * amp * env * math.sin(angle) * 1.25
        out_l[i] = l_val
        out_r[i] = r_val
    return out_l, out_r


def normalize_and_write_wav(
    path: Path, left: list[float], right: list[float], peak_db: float = TARGET_PEAK_DB
) -> None:
    peak = max(max(abs(x) for x in left), max(abs(x) for x in right), 1e-9)
    target = 10.0 ** (peak_db / 20.0)
    scale = target / peak
    path.parent.mkdir(parents=True, exist_ok=True)
    with wave.open(str(path), "wb") as wf:
        wf.setnchannels(2)
        wf.setsampwidth(2)
        wf.setframerate(SAMPLE_RATE)
        frames = bytearray()
        for l_s, r_s in zip(left, right):
            lv = max(-32767, min(32767, int(round(l_s * scale * 32767.0))))
            rv = max(-32767, min(32767, int(round(r_s * scale * 32767.0))))
            frames.extend(struct.pack("<hh", lv, rv))
        wf.writeframes(bytes(frames))
    print(f"[generate-sfx] Wrote {path.relative_to(ROOT_DIR)} ({len(left)/SAMPLE_RATE:.2f}s, peak {peak_db} dBFS)")


def build_concept_sfx(timeline: dict) -> None:
    ad = timeline["conceptAd"]
    dur = float(ad["totalDurationSec"])
    sfx = ad["sfx"]
    left, right = make_buffer(dur)

    # 1) Subtle warm rhythmic bass pulse intro (0.0s -> 4.2s)
    intro_end = float(ad["scenes"]["searchHook"]["end"])
    add_mono(left, right, 0.0, bass_pulse_intro(intro_end), gain=0.72, pan=0.0)

    # 2) Two crisp tactile glass mouse-click pops synced to GlassCursor clicks
    for i, ct in enumerate(sfx["introClicks"]):
        add_mono(left, right, float(ct), glass_click(2280.0 - i * 180.0), gain=0.88, pan=0.12 if i == 0 else 0.0)

    # 3) Whip cuts (tight air whooshes + subtle sub-thump punch)
    for i, wt in enumerate(sfx["whipCuts"]):
        wl, wr = whip_whoosh(0.32, seed=17 + i)
        start = max(0.0, float(wt) - 0.14)
        idx0 = int(round(start * SAMPLE_RATE))
        for j in range(len(wl)):
            if 0 <= idx0 + j < len(left):
                left[idx0 + j] += wl[j] * 0.56
                right[idx0 + j] += wr[j] * 0.56

    # 4) Language click (tactile click + crystalline confirmation ping)
    lang_t = float(sfx["languageClick"])
    add_mono(left, right, lang_t, glass_click(2050.0), gain=0.82, pan=0.22)
    add_mono(left, right, lang_t + 0.03, harmonic_ping(987.77), gain=0.42, pan=0.18)

    # 5) Kinetic word morph micro-ticks
    for i, mt in enumerate(sfx["morphClicks"]):
        add_mono(left, right, float(mt), mechanical_tick(1580.0 + i * 95.0), gain=0.46, pan=-0.12 if i % 2 else 0.12)
        add_mono(left, right, float(mt) + 0.06, mechanical_tick(1920.0 + i * 80.0), gain=0.26, pan=0.08 if i % 2 else -0.08)

    # 6) Radar sonar ping (Scene 5 Together — softened ~3 dB from 0.52 -> 0.37)
    add_mono(left, right, float(sfx["radarPing"]), sonar_ping(1174.66), gain=0.37, pan=0.16)

    # 7) Final Logo Bloom chord drop -> silence at 28.0s
    logo_t = float(sfx["logoDrop"])
    cl, cr = logo_bloom_chord(max(0.5, dur - logo_t))
    idx0 = int(round(logo_t * SAMPLE_RATE))
    for j in range(len(cl)):
        if 0 <= idx0 + j < len(left):
            left[idx0 + j] += cl[j] * 0.85
            right[idx0 + j] += cr[j] * 0.85

    normalize_and_write_wav(PUBLIC_DIR / "generated-sfx.wav", left, right)


def build_lyrics_showcase_sfx(timeline: dict) -> None:
    ls = timeline["lyricsShowcase"]
    dur = float(ls["totalDurationSec"])
    per_style = float(ls["perStyleSec"])
    count = len(ls["styles"])
    left, right = make_buffer(dur)

    for idx in range(count):
        t0 = idx * per_style
        # Clean transition whoosh + gentle pitched ping ascending slightly
        wl, wr = whip_whoosh(0.28, seed=41 + idx)
        idx0 = int(round(max(0.0, t0 - 0.08) * SAMPLE_RATE))
        for j in range(len(wl)):
            if 0 <= idx0 + j < len(left):
                left[idx0 + j] += wl[j] * 0.42
                right[idx0 + j] += wr[j] * 0.42
        note_freq = 440.0 * (2.0 ** ((idx % 5) / 12.0))
        add_mono(left, right, t0 + 0.04, harmonic_ping(note_freq, 0.36), gain=0.28, pan=-0.2 + 0.04 * idx)
        add_mono(left, right, t0 + 1.1, mechanical_tick(1400.0 + idx * 45.0), gain=0.18, pan=0.0)

    normalize_and_write_wav(PUBLIC_DIR / "generated-lyrics-sfx.wav", left, right)


def main() -> None:
    with TIMELINE_PATH.open("r", encoding="utf-8") as fh:
        timeline = json.load(fh)
    build_concept_sfx(timeline)
    build_lyrics_showcase_sfx(timeline)


if __name__ == "__main__":
    main()
