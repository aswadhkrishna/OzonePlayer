#!/usr/bin/env python3
"""Procedural frame-synced stereo 48 kHz SFX + 120 BPM dark R&B groove generator.

Reads exact timestamps from promo-video/src/timeline.json and synthesizes:
  - public/generated-sfx.wav        (28.0s main concept ad: crisp SFX + 120 BPM dark R&B / chill-trap groove)
  - public/generated-lyrics-sfx.wav (30.0s standalone 10-style Lyrics Showcase SFX)

If a custom music file exists in public/ (bgm.mp3, bgm.wav, or bgm.m4a), the procedural
120 BPM music bed is automatically skipped so generated-sfx.wav stays clean SFX-only.

Zero external audio dependencies — pure Python stdlib (math, struct, wave, json, random).
Soft-limited and normalized safely to -1.5 dBFS peak with zero clipping.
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
GROOVE_BPM = 120.0
BEAT_SEC = 60.0 / GROOVE_BPM  # 0.50s
BAR_SEC = BEAT_SEC * 4.0      # 2.00s


def make_buffer(duration_sec: float) -> tuple[list[float], list[float]]:
    n = int(round(duration_sec * SAMPLE_RATE))
    return [0.0] * n, [0.0] * n


def soft_clip(x: float, drive: float = 1.45) -> float:
    return math.tanh(x * drive) / math.tanh(drive)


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
        tick = math.sin(2.0 * math.pi * freq_hi * t) * math.exp(-t * 170.0)
        body = math.sin(2.0 * math.pi * 620.0 * t) * math.exp(-t * 95.0)
        snap = rng.uniform(-1.0, 1.0) * math.exp(-t * 280.0)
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
        env = math.sin(math.pi * (p ** 0.72)) ** 1.4
        alpha = 0.03 + 0.16 * math.sin(math.pi * p)
        n_l = rng.uniform(-1.0, 1.0)
        n_r = rng.uniform(-1.0, 1.0)
        lp_l += alpha * (n_l - lp_l)
        lp_r += alpha * (n_r - lp_r)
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


def make_808_kick(root_hz: float = 46.25, dur: float = 0.52) -> list[float]:
    """Warm tuned soft-clipped 808 kick + sub tail with continuous phase."""
    n = int(round(dur * SAMPLE_RATE))
    out: list[float] = []
    phase = 0.0
    two_pi_sr = 2.0 * math.pi / SAMPLE_RATE
    for i in range(n):
        t = i / SAMPLE_RATE
        # Punchy pitch envelope settling cleanly on tuned root note
        freq = root_hz + 118.0 * math.exp(-t * 36.0)
        phase += freq * two_pi_sr
        attack = min(1.0, t / 0.0025)
        body_env = math.exp(-t * 4.6)
        click = math.sin(2.0 * math.pi * 1650.0 * t) * math.exp(-t * 210.0) * 0.09
        raw = math.sin(phase) * body_env * 0.92 + click
        out.append(soft_clip(raw, drive=1.45) * attack)
    return out


def make_rim_snap(dur: float = 0.14) -> list[float]:
    """Understated dark R&B filtered snap / rimshot for beats 2 & 4."""
    n = int(round(dur * SAMPLE_RATE))
    rng = random.Random(303)
    lp = 0.0
    hp_prev = 0.0
    out: list[float] = []
    for i in range(n):
        t = i / SAMPLE_RATE
        noise = rng.uniform(-1.0, 1.0)
        # Gentle bandpass (soft LP then gentle HP) so snap is crisp, never harsh
        lp += 0.24 * (noise - lp)
        bp = lp - hp_prev
        hp_prev += 0.055 * bp
        env_n = math.exp(-t * 42.0) * min(1.0, t / 0.0012)
        wood = (
            math.sin(2.0 * math.pi * 760.0 * t) * math.exp(-t * 88.0) * 0.34
            + math.sin(2.0 * math.pi * 340.0 * t) * math.exp(-t * 64.0) * 0.22
        )
        out.append((bp * 1.45 * env_n) + wood)
    return out


def make_closed_hat(dur: float = 0.055, seed: int = 505) -> list[float]:
    """Silky low-volume damped closed hi-hat with tamed high-shelf."""
    n = int(round(dur * SAMPLE_RATE))
    rng = random.Random(seed)
    prev = 0.0
    lp = 0.0
    out: list[float] = []
    for i in range(n):
        t = i / SAMPLE_RATE
        n_val = rng.uniform(-1.0, 1.0)
        hp = n_val - prev
        prev = n_val * 0.86
        lp += 0.36 * (hp - lp)  # tame shrill highs above ~6 kHz
        env = math.exp(-t * 95.0) * min(1.0, t / 0.001)
        out.append(lp * env * 0.42)
    return out


def is_in_dropout(t: float, dropouts: list[tuple[float, float]]) -> bool:
    for s, e in dropouts:
        if s <= t < e:
            return True
    return False


def dropout_gain(t: float, dropouts: list[tuple[float, float]], fade: float = 0.035) -> float:
    g = 1.0
    for s, e in dropouts:
        if s <= t < e:
            return 0.0
        if s - fade <= t < s:
            g = min(g, (s - t) / fade)
    return g


def build_dark_rnb_groove(dur: float = 28.0) -> tuple[list[float], list[float]]:
    """Synthesize a clean royalty-free 120 BPM dark R&B / chill-trap groove bed.

    Structure:
      0.0s -> 4.2s:  Warm low-pass sub-bass pulse + rising F#m9 atmospheric pad swell
      4.2s -> 24.0s: Full 120 BPM groove (F#m9 -> Dmaj9 -> Em9 -> C#m7) with 1-beat
                     dropouts right before Scene 4 whip-swing (13.1-13.6s) & finale (23.5-24.0s)
      24.0s -> 28.0s: Cleanly yields to the Logo Bloom 808 sub-drop + major-9th chord
    """
    left, right = make_buffer(dur)
    drop_start = 4.2
    drop_end = 24.0
    dropouts = [(13.10, 13.60), (23.50, 24.00)]

    # 4-bar chord progression (roots in Hz + glassy minor/major-9th pad voicings)
    chords = [
        (46.25, [185.00, 220.00, 277.18, 329.63, 415.30]),  # F#m9
        (36.71, [146.83, 185.00, 220.00, 277.18, 329.63]),  # Dmaj9
        (41.20, [164.81, 196.00, 246.94, 293.66, 369.99]),  # Em9
        (34.65, [138.59, 164.81, 207.65, 246.94, 311.13]),  # C#m7
    ]

    # Pre-render reusable drum samples
    kicks_by_root = {round(root, 2): make_808_kick(root, 0.54) for root, _ in chords}
    kick_intro = make_808_kick(46.25, 0.36)
    rim_snap = make_rim_snap()
    hat_a = make_closed_hat(0.052, seed=505)
    hat_b = make_closed_hat(0.044, seed=606)

    # Track kick onset times for smooth pad sidechain ducking
    kick_times: list[float] = []

    # 1) Intro (0.0 -> 4.2s): subtle warm sub-bass pulse building anticipation
    beat_t = 0.0
    while beat_t < drop_start - 0.12:
        intensity = 0.28 + 0.36 * (beat_t / drop_start)
        add_mono(left, right, beat_t, kick_intro, gain=intensity * 0.52, pan=0.0)
        beat_t += BEAT_SEC

    # 2) Drop (4.2 -> 24.0s): syncopated 808s, filtered rim snap, swung silky 16th hats
    bar_idx = 0
    bar_t = drop_start
    while bar_t < drop_end - 0.05:
        root_hz, _ = chords[bar_idx % len(chords)]
        kick_samp = kicks_by_root[round(root_hz, 2)]

        # Dark R&B / chill-trap kick pattern (beat 0, syncopated 2.5, occasional 3.25 pickup)
        kick_offsets = [0.0, 2.5 * BEAT_SEC]
        if bar_idx % 2 == 1:
            kick_offsets.append(3.25 * BEAT_SEC)
        for ko in kick_offsets:
            kt = bar_t + ko
            if kt < drop_end and not is_in_dropout(kt, dropouts):
                add_mono(left, right, kt, kick_samp, gain=0.78, pan=0.0)
                kick_times.append(kt)

        # Crisp understated snap/rimshot on beats 2 & 4 (1.0 & 3.0)
        for so in (1.0 * BEAT_SEC, 3.0 * BEAT_SEC):
            st = bar_t + so
            if st < drop_end and not is_in_dropout(st, dropouts):
                add_mono(left, right, st, rim_snap, gain=0.38, pan=-0.06 if so < 1.0 else 0.06)

        # Silky 16th-note closed hi-hats with gentle swing & velocity dynamics
        sixteenth = BEAT_SEC / 4.0  # 0.125s
        for step in range(16):
            swing = 0.011 if step % 2 == 1 else 0.0
            ht = bar_t + step * sixteenth + swing
            if ht >= drop_end or is_in_dropout(ht, dropouts):
                continue
            # Light rhythmic groove velocity (avoid robotic flat machine-gun hats)
            vel = 0.19 if step % 4 == 0 else (0.14 if step % 2 == 0 else 0.085)
            # Subtle chill-trap triplet accent on bar tail
            if bar_idx % 2 == 1 and step in (14, 15):
                vel *= 1.15
            pan = -0.18 if step % 2 == 0 else 0.18
            add_mono(left, right, ht, hat_a if step % 2 == 0 else hat_b, gain=vel, pan=pan)

        bar_idx += 1
        bar_t += BAR_SEC

    # 3) Atmospheric minor-9th Rhodes / ambient synth pad across 0.0 -> 24.0s
    # Compute smooth chord pad sample-by-sample using cheap sine pairs + sidechain duck
    n_pad = int(round(drop_end * SAMPLE_RATE))
    # Index pointer into sorted kick_times for O(N) sidechain calculation
    k_ptr = 0
    num_kicks = len(kick_times)
    two_pi = 2.0 * math.pi
    for i in range(n_pad):
        t = i / SAMPLE_RATE
        while k_ptr + 1 < num_kicks and kick_times[k_ptr + 1] <= t:
            k_ptr += 1

        # Determine active chord & smooth crossfade envelope inside each 2s bar
        if t < drop_start:
            _, notes = chords[0]
            # Anticipation swell during intro
            pad_env = min(1.0, t / 0.9) * (0.28 + 0.56 * (t / drop_start))
            duck = 1.0
        else:
            rel = t - drop_start
            c_idx = int(rel // BAR_SEC) % len(chords)
            c_pos = (rel % BAR_SEC) / BAR_SEC
            _, notes = chords[c_idx]
            pad_env = math.sin(math.pi * min(1.0, c_pos * 1.1)) ** 0.35 * 0.72
            # Subtle breathing sidechain dip on each 808 kick
            dt_k = t - kick_times[k_ptr] if num_kicks > 0 else 9.0
            if 0.0 <= dt_k < 0.22:
                duck = 0.42 + 0.58 * (dt_k / 0.22)
            else:
                duck = 1.0
            # Soft dip during rhythmic dropouts (pad hushes gently without popping)
            drop_mult = 0.28 + 0.72 * dropout_gain(t, dropouts, fade=0.05)
            pad_env *= drop_mult

        # Gentle fade-out into logo bloom at 24.0s
        if t > drop_end - 0.18:
            pad_env *= max(0.0, (drop_end - t) / 0.18)

        if pad_env < 0.001:
            continue

        pl = 0.0
        pr = 0.0
        # Subtle warm stereo detuned sine voices
        for idx, freq in enumerate(notes):
            wt = two_pi * freq * t
            sl = math.sin(wt * 0.9985)
            sr = math.sin(wt * 1.0015)
            amp = 0.058 if idx < 3 else 0.036
            pl += sl * amp
            pr += sr * amp
        gain = pad_env * duck
        left[i] += pl * gain
        right[i] += pr * gain

    # Apply subtle master dropout mute on drums/bass right before major transitions
    for s, e in dropouts:
        s_i = max(0, int(round((s - 0.04) * SAMPLE_RATE)))
        e_i = min(len(left), int(round(e * SAMPLE_RATE)))
        fade_len = max(1, int(round(0.04 * SAMPLE_RATE)))
        for idx in range(s_i, min(len(left), s_i + fade_len)):
            mult = 1.0 - (idx - s_i) / fade_len
            left[idx] *= 0.25 + 0.75 * mult
            right[idx] *= 0.25 + 0.75 * mult
        for idx in range(min(len(left), s_i + fade_len), e_i):
            left[idx] *= 0.25
            right[idx] *= 0.25

    return left, right


def logo_bloom_chord(dur: float = 4.0) -> tuple[list[float], list[float]]:
    """Deep resonant 808 sub-drop + warm wide stereo major-9th chord tail to silence."""
    n = int(round(dur * SAMPLE_RATE))
    out_l = [0.0] * n
    out_r = [0.0] * n
    # F#m9/Dmaj9 warm lush tech resolve
    notes = [
        (146.83, 0.24, -0.38, 1.15),
        (220.00, 0.20, 0.38, 1.25),
        (277.18, 0.16, -0.22, 1.38),
        (369.99, 0.14, 0.26, 1.55),
        (659.25, 0.10, -0.18, 1.9),
        (880.00, 0.07, 0.20, 2.3),
    ]
    sub_phase = 0.0
    two_pi_sr = 2.0 * math.pi / SAMPLE_RATE
    for i in range(n):
        t = i / SAMPLE_RATE
        tail_fade = max(0.0, min(1.0, (dur - t) / 0.55))
        sub_f = 96.0 * math.exp(-t * 4.2) + 36.71  # settles on warm D1!
        sub_phase += sub_f * two_pi_sr
        sub_env = math.exp(-t * 1.9) * min(1.0, t / 0.012) * tail_fade
        sub = soft_clip(math.sin(sub_phase) * 1.15, drive=1.35) * sub_env * 0.40
        l_val = sub
        r_val = sub
        for freq, amp, pan, decay in notes:
            env = math.exp(-t * decay) * min(1.0, t / 0.04) * tail_fade
            s_l = math.sin(2.0 * math.pi * (freq * 0.9982) * t)
            s_r = math.sin(2.0 * math.pi * (freq * 1.0018) * t)
            angle = (pan + 1.0) * (math.pi / 4.0)
            l_val += s_l * amp * env * math.cos(angle) * 1.25
            r_val += s_r * amp * env * math.sin(angle) * 1.25
        out_l[i] = l_val
        out_r[i] = r_val
    return out_l, out_r


def normalize_and_write_wav(
    path: Path, left: list[float], right: list[float], peak_db: float = TARGET_PEAK_DB
) -> None:
    # Gentle soft limiting first to preserve warm perceived loudness with zero harsh peaks
    lim_l = [math.tanh(x * 1.05) for x in left]
    lim_r = [math.tanh(x * 1.05) for x in right]
    peak = max(max(abs(x) for x in lim_l), max(abs(x) for x in lim_r), 1e-9)
    target = 10.0 ** (peak_db / 20.0)
    scale = target / peak
    path.parent.mkdir(parents=True, exist_ok=True)
    with wave.open(str(path), "wb") as wf:
        wf.setnchannels(2)
        wf.setsampwidth(2)
        wf.setframerate(SAMPLE_RATE)
        frames = bytearray()
        for l_s, r_s in zip(lim_l, lim_r):
            lv = max(-32767, min(32767, int(round(l_s * scale * 32767.0))))
            rv = max(-32767, min(32767, int(round(r_s * scale * 32767.0))))
            frames.extend(struct.pack("<hh", lv, rv))
        wf.writeframes(bytes(frames))
    print(f"[generate-sfx] Wrote {path.relative_to(ROOT_DIR)} ({len(left)/SAMPLE_RATE:.2f}s, peak {peak_db} dBFS)")


def has_custom_bgm() -> str | None:
    for name in ("bgm.mp3", "bgm.wav", "bgm.m4a"):
        if (PUBLIC_DIR / name).is_file():
            return name
    return None


def build_concept_sfx(timeline: dict) -> None:
    ad = timeline["conceptAd"]
    dur = float(ad["totalDurationSec"])
    sfx = ad["sfx"]
    left, right = make_buffer(dur)

    custom_bgm = has_custom_bgm()
    if custom_bgm is None:
        # Layer tasteful 120 BPM dark R&B / chill-trap groove at ~ -9 dB beneath crisp SFX
        gl, gr = build_dark_rnb_groove(dur)
        groove_gain = 0.355  # -9.0 dB
        for i in range(len(left)):
            left[i] += gl[i] * groove_gain
            right[i] += gr[i] * groove_gain
        print("[generate-sfx] Included 120 BPM procedural dark R&B / chill-trap groove (-9 dB under SFX)")
    else:
        print(f"[generate-sfx] Detected custom {custom_bgm} — generating SFX-only bed (no procedural groove)")

    # 1) Two crisp tactile glass mouse-click pops synced to GlassCursor clicks
    for i, ct in enumerate(sfx["introClicks"]):
        add_mono(left, right, float(ct), glass_click(2280.0 - i * 180.0), gain=0.92, pan=0.12 if i == 0 else 0.0)

    # 2) Whip cuts (tight air whooshes + subtle sub-thump punch)
    for i, wt in enumerate(sfx["whipCuts"]):
        wl, wr = whip_whoosh(0.32, seed=17 + i)
        start = max(0.0, float(wt) - 0.14)
        idx0 = int(round(start * SAMPLE_RATE))
        for j in range(len(wl)):
            if 0 <= idx0 + j < len(left):
                left[idx0 + j] += wl[j] * 0.62
                right[idx0 + j] += wr[j] * 0.62

    # 3) Language click (tactile click + crystalline confirmation ping)
    lang_t = float(sfx["languageClick"])
    add_mono(left, right, lang_t, glass_click(2050.0), gain=0.86, pan=0.22)
    add_mono(left, right, lang_t + 0.03, harmonic_ping(987.77), gain=0.45, pan=0.18)

    # 4) Kinetic word morph micro-ticks
    for i, mt in enumerate(sfx["morphClicks"]):
        add_mono(left, right, float(mt), mechanical_tick(1580.0 + i * 95.0), gain=0.50, pan=-0.12 if i % 2 else 0.12)
        add_mono(left, right, float(mt) + 0.06, mechanical_tick(1920.0 + i * 80.0), gain=0.28, pan=0.08 if i % 2 else -0.08)

    # 5) Radar sonar ping (Scene 5 Together — kept softened ~3 dB)
    add_mono(left, right, float(sfx["radarPing"]), sonar_ping(1174.66), gain=0.37, pan=0.16)

    # 6) Final Logo Bloom 808 sub-drop + warm major-9th chord tail -> silence at 28.0s
    logo_t = float(sfx["logoDrop"])
    cl, cr = logo_bloom_chord(max(0.5, dur - logo_t))
    idx0 = int(round(logo_t * SAMPLE_RATE))
    for j in range(len(cl)):
        if 0 <= idx0 + j < len(left):
            left[idx0 + j] += cl[j] * 0.90
            right[idx0 + j] += cr[j] * 0.90

    normalize_and_write_wav(PUBLIC_DIR / "generated-sfx.wav", left, right)


def build_lyrics_showcase_sfx(timeline: dict) -> None:
    ls = timeline["lyricsShowcase"]
    dur = float(ls["totalDurationSec"])
    per_style = float(ls["perStyleSec"])
    count = len(ls["styles"])
    left, right = make_buffer(dur)

    for idx in range(count):
        t0 = idx * per_style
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
