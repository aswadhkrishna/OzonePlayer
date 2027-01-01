#!/usr/bin/env python3
"""Procedural frame-synced stereo 48 kHz SFX + clean modern sub-808 bed generator.

Reads exact timestamps from promo-video/src/timeline.json and synthesizes:
  - public/generated-sfx.wav        (28.0s crisp SFX + deep modern 120 BPM bed)
  - public/generated-lyrics-sfx.wav (30.0s standalone 10-style Lyrics Showcase SFX)

If a custom music file exists in public/ (bgm.mp3, bgm.wav, or bgm.m4a), the procedural
music bed is automatically skipped so generated-sfx.wav stays pure SFX-only.

Audio design focuses on ZERO cheesy/buzzing synths:
  - Sub-808 bass: warm sine+triangle blended & low-pass filtered < 180 Hz
  - Rhodes pad: pure muted chords low-pass filtered < 900 Hz with gentle sidechain
  - Tight short rim-click + ultra-soft brushed hi-hat tucked at -14 dB under crisp SFX

Pure Python stdlib (math, struct, wave, json, random). Soft-limited to -1.5 dBFS peak.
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


def lp_alpha(cutoff_hz: float) -> float:
    """One-pole RC low-pass filter smoothing coefficient."""
    dt = 1.0 / SAMPLE_RATE
    rc = 1.0 / (2.0 * math.pi * cutoff_hz)
    return dt / (rc + dt)


def lowpass_mono(samples: list[float], cutoff_hz: float, passes: int = 2) -> list[float]:
    a = lp_alpha(cutoff_hz)
    out = samples
    for _ in range(passes):
        buf = [0.0] * len(out)
        y = 0.0
        for i, x in enumerate(out):
            y += a * (x - y)
            buf[i] = y
        out = buf
    return out


def add_mono(
    left: list[float],
    right: list[float],
    start_sec: float,
    samples: list[float],
    gain: float = 1.0,
    pan: float = 0.0,
) -> None:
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


def glass_click(freq_hi: float = 2180.0, dur: float = 0.055) -> list[float]:
    """Crisp tactile glass UI mouse-click pop."""
    n = int(round(dur * SAMPLE_RATE))
    out: list[float] = []
    rng = random.Random(101)
    for i in range(n):
        t = i / SAMPLE_RATE
        tick = math.sin(2.0 * math.pi * freq_hi * t) * math.exp(-t * 175.0)
        body = math.sin(2.0 * math.pi * 640.0 * t) * math.exp(-t * 98.0)
        snap = rng.uniform(-1.0, 1.0) * math.exp(-t * 300.0)
        env = min(1.0, t / 0.0008)
        out.append((tick * 0.54 + body * 0.36 + snap * 0.24) * env)
    return out


def morph_swish_tick(freq: float = 1520.0, dur: float = 0.09) -> list[float]:
    """Tight soft swish + subtle micro-tick for kinetic word-morph snaps."""
    n = int(round(dur * SAMPLE_RATE))
    rng = random.Random(int(freq))
    lp = 0.0
    out: list[float] = []
    for i in range(n):
        t = i / SAMPLE_RATE
        p = i / max(1, n - 1)
        tick = math.sin(2.0 * math.pi * freq * t) * math.exp(-t * 145.0) * 0.42
        lp += 0.14 * (rng.uniform(-1.0, 1.0) - lp)
        swish = lp * math.sin(math.pi * p) * 0.55
        out.append(tick + swish)
    return out


def glass_chime_pair(dur: float = 0.52) -> list[float]:
    """Gratifying two-note glass chime pop (C6 -> G6) on offline download complete."""
    n = int(round(dur * SAMPLE_RATE))
    out = [0.0] * n
    notes = [(1046.50, 0.0, 0.55), (1567.98, 0.095, 0.65)]  # C6 -> G6
    for freq, start_s, amp in notes:
        s_i = int(round(start_s * SAMPLE_RATE))
        for i in range(s_i, n):
            t = (i - s_i) / SAMPLE_RATE
            env = math.exp(-t * 9.5) * min(1.0, t / 0.003)
            out[i] += (
                math.sin(2.0 * math.pi * freq * t) * 0.72
                + math.sin(2.0 * math.pi * (freq * 2.0) * t) * 0.18 * math.exp(-t * 6.0)
            ) * amp * env
    return out


def rising_progress_whoosh(dur: float = 0.78) -> list[float]:
    """Soft rising filtered air sweep during SVG circular download progress fill."""
    n = int(round(dur * SAMPLE_RATE))
    rng = random.Random(707)
    lp = 0.0
    out: list[float] = []
    for i in range(n):
        p = i / max(1, n - 1)
        alpha = 0.02 + 0.16 * (p ** 1.3)
        lp += alpha * (rng.uniform(-1.0, 1.0) - lp)
        env = math.sin(math.pi * p) ** 0.7 * (0.35 + 0.65 * p)
        # Subtle warm rising pitch cue tucked underneath air
        f = 360.0 + 480.0 * (p ** 1.4)
        tone = math.sin(2.0 * math.pi * f * (i / SAMPLE_RATE)) * 0.12
        out.append((lp * 0.62 + tone) * env)
    return out


def harmonic_ping(freq: float = 987.77, dur: float = 0.42) -> list[float]:
    """Clean crystalline confirmation ping (ML language switch)."""
    n = int(round(dur * SAMPLE_RATE))
    out: list[float] = []
    for i in range(n):
        t = i / SAMPLE_RATE
        env = math.exp(-t * 8.8) * min(1.0, t / 0.004)
        val = (
            math.sin(2.0 * math.pi * freq * t) * 0.62
            + math.sin(2.0 * math.pi * (freq * 1.5) * t) * 0.25 * math.exp(-t * 4.5)
        )
        out.append(val * env)
    return out


def whip_whoosh(dur: float = 0.36, seed: int = 7) -> tuple[list[float], list[float]]:
    """Punchy tight stereo whip-pan air whoosh + warm low thump."""
    n = int(round(dur * SAMPLE_RATE))
    rng = random.Random(seed)
    lp_l = 0.0
    lp_r = 0.0
    out_l: list[float] = []
    out_r: list[float] = []
    for i in range(n):
        p = i / max(1, n - 1)
        t = i / SAMPLE_RATE
        env = math.sin(math.pi * (p ** 0.72)) ** 1.35
        alpha = 0.035 + 0.18 * math.sin(math.pi * p)
        lp_l += alpha * (rng.uniform(-1.0, 1.0) - lp_l)
        lp_r += alpha * (rng.uniform(-1.0, 1.0) - lp_r)
        sub_f = 108.0 * math.exp(-t * 15.0) + 42.0
        sub = math.sin(2.0 * math.pi * sub_f * t) * math.exp(-t * 13.0) * 0.44
        out_l.append(lp_l * env * 0.92 + sub)
        out_r.append(lp_r * env * 0.92 + sub)
    return out_l, out_r


def sonar_ping(freq: float = 1174.66, dur: float = 0.78) -> list[float]:
    """Soft muted radar sonar ping for Listen Together / LAN Radar."""
    n = int(round(dur * SAMPLE_RATE))
    out: list[float] = []
    for i in range(n):
        t = i / SAMPLE_RATE
        env = math.exp(-t * 5.0) * min(1.0, t / 0.012)
        val = (
            math.sin(2.0 * math.pi * freq * t) * 0.72
            + math.sin(2.0 * math.pi * (freq * 0.5) * t) * 0.28
        )
        out.append(val * env)
    return out


def make_clean_sub_808(root_hz: float = 46.25, dur: float = 0.56) -> list[float]:
    """Warm deep sine/triangle sub-808 low-pass filtered < 180 Hz (zero buzz!)."""
    n = int(round(dur * SAMPLE_RATE))
    raw: list[float] = []
    phase = 0.0
    two_pi = 2.0 * math.pi
    inv_sr = 1.0 / SAMPLE_RATE
    for i in range(n):
        t = i * inv_sr
        # Smooth pitch slide settling on root note
        freq = root_hz + 82.0 * math.exp(-t * 32.0)
        phase += freq * inv_sr
        frac = phase - math.floor(phase)
        tri = 4.0 * abs(frac - 0.5) - 1.0
        tone = math.sin(two_pi * phase) * 0.78 + tri * 0.22
        env = math.exp(-t * 4.2) * min(1.0, t / 0.004)
        raw.append(tone * env)
    return lowpass_mono(raw, cutoff_hz=175.0, passes=2)


def make_tight_rim_click(dur: float = 0.075) -> list[float]:
    """Tight warm muted rim-click (no harsh snare hiss)."""
    n = int(round(dur * SAMPLE_RATE))
    rng = random.Random(303)
    raw: list[float] = []
    for i in range(n):
        t = i / SAMPLE_RATE
        body = math.sin(2.0 * math.pi * 680.0 * t) * math.exp(-t * 115.0) * 0.65
        knock = math.sin(2.0 * math.pi * 290.0 * t) * math.exp(-t * 95.0) * 0.35
        brush = rng.uniform(-1.0, 1.0) * math.exp(-t * 120.0) * 0.16
        raw.append((body + knock + brush) * min(1.0, t / 0.001))
    return lowpass_mono(raw, cutoff_hz=1850.0, passes=1)


def make_soft_brushed_hat(dur: float = 0.06, seed: int = 505) -> list[float]:
    """Ultra-soft brushed closed hi-hat (tamed highs, zero shrill metallic ping)."""
    n = int(round(dur * SAMPLE_RATE))
    rng = random.Random(seed)
    prev = 0.0
    raw: list[float] = []
    for i in range(n):
        t = i / SAMPLE_RATE
        nv = rng.uniform(-1.0, 1.0)
        hp = nv - prev * 0.85
        prev = nv
        env = math.exp(-t * 82.0) * min(1.0, t / 0.0025)
        raw.append(hp * env * 0.35)
    return lowpass_mono(raw, cutoff_hz=4200.0, passes=2)


def dropout_gain(t: float, dropouts: list[tuple[float, float]], fade: float = 0.04) -> float:
    g = 1.0
    for s, e in dropouts:
        if s <= t < e:
            return 0.0
        if s - fade <= t < s:
            g = min(g, (s - t) / fade)
    return g


def build_clean_modern_bed(timeline: dict) -> tuple[list[float], list[float]]:
    """Synthesize a warm, deep, modern 120 BPM sub-808 + Rhodes pad bed."""
    ad = timeline["conceptAd"]
    dur = float(ad["totalDurationSec"])
    drop_start = float(ad["scenes"]["discoveryWall"]["start"])  # 4.0s
    drop_end = float(ad["scenes"]["logoBloom"]["start"])          # 23.6s
    whip_mid = float(ad["scenes"]["pingPongPhone"]["events"]["beatASwitch"])  # 13.3s
    dropouts = [(whip_mid - 0.50, whip_mid), (drop_end - 0.50, drop_end)]

    left, right = make_buffer(dur)

    chords = [
        (46.25, [185.00, 220.00, 277.18, 329.63]),  # F#m7
        (36.71, [146.83, 185.00, 220.00, 277.18]),  # Dmaj7
        (41.20, [164.81, 196.00, 246.94, 293.66]),  # Em7
        (34.65, [138.59, 164.81, 207.65, 246.94]),  # C#m7
    ]

    subs = {round(r, 2): make_clean_sub_808(r, 0.58) for r, _ in chords}
    sub_intro = make_clean_sub_808(46.25, 0.38)
    rim = make_tight_rim_click()
    hat_a = make_soft_brushed_hat(0.056, seed=505)
    hat_b = make_soft_brushed_hat(0.048, seed=606)

    kick_times: list[float] = []

    # Intro: soft deep sub pulse building anticipation into 4.0s
    bt = 0.0
    while bt < drop_start - 0.12:
        amp = 0.25 + 0.35 * (bt / drop_start)
        add_mono(left, right, bt, sub_intro, gain=amp * 0.55, pan=0.0)
        bt += BEAT_SEC

    # Main groove (4.0s -> 23.6s)
    bar_idx = 0
    bar_t = drop_start
    while bar_t < drop_end - 0.05:
        root_hz, _ = chords[bar_idx % len(chords)]
        sub_samp = subs[round(root_hz, 2)]

        for ko in (0.0, 2.5 * BEAT_SEC):
            kt = bar_t + ko
            if kt < drop_end and dropout_gain(kt, dropouts) > 0.5:
                add_mono(left, right, kt, sub_samp, gain=0.82, pan=0.0)
                kick_times.append(kt)

        # Tight understated rim-click on beats 2 & 4
        for so in (1.0 * BEAT_SEC, 3.0 * BEAT_SEC):
            st = bar_t + so
            if st < drop_end and dropout_gain(st, dropouts) > 0.5:
                add_mono(left, right, st, rim, gain=0.34, pan=-0.06 if so < 1.0 else 0.06)

        # Ultra-soft brushed hi-hat tucked gently (-14 dB behind crisp SFX!)
        sixteenth = BEAT_SEC / 4.0
        for step in range(8):
            swing = 0.010 if step % 2 == 1 else 0.0
            ht = bar_t + step * (sixteenth * 2.0) + swing
            if ht < drop_end and dropout_gain(ht, dropouts) > 0.5:
                vel = 0.20 if step % 2 == 0 else 0.13
                add_mono(
                    left,
                    right,
                    ht,
                    hat_a if step % 2 == 0 else hat_b,
                    gain=vel,
                    pan=-0.16 if step % 2 == 0 else 0.16,
                )

        bar_idx += 1
        bar_t += BAR_SEC

    # Warm muted Rhodes-like pad chords (< 900 Hz)
    n_pad = int(round(drop_end * SAMPLE_RATE))
    pad_l = [0.0] * n_pad
    pad_r = [0.0] * n_pad
    k_ptr = 0
    num_kicks = len(kick_times)
    two_pi = 2.0 * math.pi
    for i in range(n_pad):
        t = i / SAMPLE_RATE
        while k_ptr + 1 < num_kicks and kick_times[k_ptr + 1] <= t:
            k_ptr += 1

        if t < drop_start:
            _, notes = chords[0]
            env = min(1.0, t / 0.8) * (0.26 + 0.55 * (t / drop_start))
            duck = 1.0
        else:
            rel = t - drop_start
            c_idx = int(rel // BAR_SEC) % len(chords)
            c_pos = (rel % BAR_SEC) / BAR_SEC
            _, notes = chords[c_idx]
            env = math.sin(math.pi * min(1.0, c_pos * 1.08)) ** 0.4 * 0.72
            dt_k = t - kick_times[k_ptr] if num_kicks > 0 else 9.0
            duck = 0.46 + 0.54 * (dt_k / 0.22) if 0.0 <= dt_k < 0.22 else 1.0
            env *= 0.24 + 0.76 * dropout_gain(t, dropouts, fade=0.05)

        if t > drop_end - 0.16:
            env *= max(0.0, (drop_end - t) / 0.16)
        if env < 0.001:
            continue

        pl = 0.0
        pr = 0.0
        for freq in notes:
            wt = two_pi * freq * t
            pl += math.sin(wt * 0.9988) * 0.072
            pr += math.sin(wt * 1.0012) * 0.072
        g = env * duck
        pad_l[i] = pl * g
        pad_r[i] = pr * g

    # Clean < 900 Hz low-pass filter for silky warm Rhodes texture
    lp_pad_l = lowpass_mono(pad_l, cutoff_hz=860.0, passes=2)
    lp_pad_r = lowpass_mono(pad_r, cutoff_hz=860.0, passes=2)
    for i in range(n_pad):
        left[i] += lp_pad_l[i]
        right[i] += lp_pad_r[i]

    # Smooth mute dip right before big hits
    for s, e in dropouts:
        s_i = max(0, int(round((s - 0.04) * SAMPLE_RATE)))
        e_i = min(len(left), int(round(e * SAMPLE_RATE)))
        fl = max(1, int(round(0.04 * SAMPLE_RATE)))
        for idx in range(s_i, min(len(left), s_i + fl)):
            m = 1.0 - (idx - s_i) / fl
            left[idx] *= 0.22 + 0.78 * m
            right[idx] *= 0.22 + 0.78 * m
        for idx in range(min(len(left), s_i + fl), e_i):
            left[idx] *= 0.22
            right[idx] *= 0.22

    return left, right


def logo_bloom_chord(dur: float = 4.4) -> tuple[list[float], list[float]]:
    """Deep resonant sub-808 drop + warm low-passed major-9th chord tail to silence."""
    n = int(round(dur * SAMPLE_RATE))
    chord_l = [0.0] * n
    chord_r = [0.0] * n
    sub_out = [0.0] * n
    notes = [
        (146.83, 0.24, -0.36, 1.05),
        (220.00, 0.20, 0.36, 1.18),
        (277.18, 0.16, -0.22, 1.32),
        (369.99, 0.14, 0.24, 1.48),
        (659.25, 0.09, 0.0, 1.85),
    ]
    sub_phase = 0.0
    inv_sr = 1.0 / SAMPLE_RATE
    two_pi = 2.0 * math.pi
    for i in range(n):
        t = i * inv_sr
        tail_fade = max(0.0, min(1.0, (dur - t) / 0.58))
        sub_f = 92.0 * math.exp(-t * 4.0) + 36.71
        sub_phase += sub_f * inv_sr
        sub_env = math.exp(-t * 1.75) * min(1.0, t / 0.014) * tail_fade
        sub_out[i] = math.sin(two_pi * sub_phase) * sub_env * 0.44
        for freq, amp, pan, decay in notes:
            env = math.exp(-t * decay) * min(1.0, t / 0.045) * tail_fade
            ang = (pan + 1.0) * (math.pi / 4.0)
            chord_l[i] += math.sin(two_pi * (freq * 0.9985) * t) * amp * env * math.cos(ang) * 1.25
            chord_r[i] += math.sin(two_pi * (freq * 1.0015) * t) * amp * env * math.sin(ang) * 1.25

    lp_sub = lowpass_mono(sub_out, cutoff_hz=175.0, passes=2)
    lp_cl = lowpass_mono(chord_l, cutoff_hz=920.0, passes=2)
    lp_cr = lowpass_mono(chord_r, cutoff_hz=920.0, passes=2)
    return [lp_sub[i] + lp_cl[i] for i in range(n)], [lp_sub[i] + lp_cr[i] for i in range(n)]


def normalize_and_write_wav(
    path: Path, left: list[float], right: list[float], peak_db: float = TARGET_PEAK_DB
) -> None:
    lim_l = [math.tanh(x * 1.06) for x in left]
    lim_r = [math.tanh(x * 1.06) for x in right]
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
        gl, gr = build_clean_modern_bed(timeline)
        # Tucked cleanly at ~ -14 dB behind crisp UI clicks & whip whooshes (0.20 = -14 dB, warm sub at 0.30)
        bed_gain = 0.28
        for i in range(len(left)):
            left[i] += gl[i] * bed_gain
            right[i] += gr[i] * bed_gain
        print("[generate-sfx] Included clean 120 BPM sub-808 + warm Rhodes bed (tucked under crisp SFX)")
    else:
        print(f"[generate-sfx] Detected custom {custom_bgm} — generating SFX-only bed")

    # 1) Crisp UI intro clicks
    for i, ct in enumerate(sfx["introClicks"]):
        add_mono(left, right, float(ct), glass_click(2280.0 - i * 160.0), gain=0.95, pan=0.12 if i == 0 else 0.0)

    # 2) Tight punchy whip-pan whooshes synced to exact whip-cut timestamps
    for i, wt in enumerate(sfx["whipCuts"]):
        wl, wr = whip_whoosh(0.36, seed=17 + i)
        start = max(0.0, float(wt) - 0.16)
        idx0 = int(round(start * SAMPLE_RATE))
        for j in range(len(wl)):
            if 0 <= idx0 + j < len(left):
                left[idx0 + j] += wl[j] * 0.68
                right[idx0 + j] += wr[j] * 0.68

    # 2b) Scene 2 Odometer (0 -> 1,000+ ARTISTS): delicate ascending glassy micro-ticks + confirmation pop
    for i, ot in enumerate(sfx.get("odometerTicks", [])):
        add_mono(left, right, float(ot), glass_click(1860.0 + i * 145.0, dur=0.028), gain=0.28, pan=-0.1 + 0.04 * i)
    if "odometerLand" in sfx:
        add_mono(left, right, float(sfx["odometerLand"]), harmonic_ping(1174.66, dur=0.34), gain=0.40, pan=-0.06)

    # 3) Language click pop + crystalline ping
    lang_t = float(sfx["languageClick"])
    add_mono(left, right, lang_t, glass_click(2080.0), gain=0.90, pan=0.22)
    add_mono(left, right, lang_t + 0.03, harmonic_ping(987.77), gain=0.46, pan=0.18)

    # 4) Kinetic word-morph swishes
    for i, mt in enumerate(sfx["morphClicks"]):
        add_mono(left, right, float(mt), morph_swish_tick(1540.0 + i * 90.0), gain=0.56, pan=-0.12 if i % 2 else 0.12)

    # 5) Softened radar sonar ping (Scene 5 Together)
    add_mono(left, right, float(sfx["radarPing"]), sonar_ping(1174.66), gain=0.38, pan=0.14)

    # 5b) Scene 6 Download ring fill rising whoosh + gratifying two-note C6->G6 glass chime pop
    if "downloadFillStart" in sfx:
        add_mono(left, right, float(sfx["downloadFillStart"]), rising_progress_whoosh(0.78), gain=0.24, pan=0.0)
    if "downloadChime" in sfx:
        add_mono(left, right, float(sfx["downloadChime"]), glass_chime_pair(0.52), gain=0.46, pan=-0.12)
    if "downloadSecondChime" in sfx:
        add_mono(left, right, float(sfx["downloadSecondChime"]), glass_chime_pair(0.46), gain=0.30, pan=0.16)

    # 6) Finale sub-drop + warm major-9th chord tail -> silence at 30.0s
    logo_t = float(sfx["logoDrop"])
    cl, cr = logo_bloom_chord(max(0.5, dur - logo_t))
    idx0 = int(round(logo_t * SAMPLE_RATE))
    for j in range(len(cl)):
        if 0 <= idx0 + j < len(left):
            left[idx0 + j] += cl[j] * 0.92
            right[idx0 + j] += cr[j] * 0.92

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
        add_mono(left, right, t0 + 1.1, morph_swish_tick(1400.0 + idx * 45.0), gain=0.2, pan=0.0)

    normalize_and_write_wav(PUBLIC_DIR / "generated-lyrics-sfx.wav", left, right)


def main() -> None:
    with TIMELINE_PATH.open("r", encoding="utf-8") as fh:
        timeline = json.load(fh)
    build_concept_sfx(timeline)
    build_lyrics_showcase_sfx(timeline)


if __name__ == "__main__":
    main()
