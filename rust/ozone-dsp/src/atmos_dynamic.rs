use std::f64::consts::PI;

const DENORMAL_THRESHOLD_F64: f64 = 1e-20;
const DENORMAL_THRESHOLD_F32: f32 = 1e-20;
const BT_LIMITER_CEILING: f32 = 0.8912509; // -1.0 dBTP

#[inline]
fn sanitize_f32(v: f32, fallback: f32) -> f32 {
    if v.is_finite() {
        v
    } else {
        fallback
    }
}

#[inline]
fn sanitize_f64(v: f64, fallback: f64) -> f64 {
    if v.is_finite() {
        v
    } else {
        fallback
    }
}

#[inline]
fn time_coeff(time_sec: f32, sr: f32) -> f32 {
    if time_sec <= 0.0 || sr <= 0.0 {
        return 1.0;
    }
    1.0 - (-1.0_f32 / (time_sec * sr)).exp()
}

/// Double-precision Transposed Direct Form II Biquad filter for rock-solid
/// stability at 44.1kHz, 48kHz, 88.2kHz, 96kHz, and 192kHz.
#[derive(Clone, Debug)]
struct Biquad64 {
    b0: f64,
    b1: f64,
    b2: f64,
    a1: f64,
    a2: f64,
    z1: f64,
    z2: f64,
}

impl Biquad64 {
    fn new() -> Self {
        Self {
            b0: 1.0,
            b1: 0.0,
            b2: 0.0,
            a1: 0.0,
            a2: 0.0,
            z1: 0.0,
            z2: 0.0,
        }
    }

    fn reset(&mut self) {
        self.z1 = 0.0;
        self.z2 = 0.0;
    }

    fn set_lowpass(&mut self, sr: f64, freq_hz: f64, q: f64) {
        let f = freq_hz.clamp(10.0, sr * 0.45);
        let w0 = 2.0 * PI * f / sr;
        let cos_w0 = w0.cos();
        let alpha = w0.sin() / (2.0 * q);
        let b0 = (1.0 - cos_w0) * 0.5;
        let b1 = 1.0 - cos_w0;
        let b2 = (1.0 - cos_w0) * 0.5;
        let a0 = 1.0 + alpha;
        let a1 = -2.0 * cos_w0;
        let a2 = 1.0 - alpha;
        self.assign(b0, b1, b2, a0, a1, a2);
    }

    fn set_highpass(&mut self, sr: f64, freq_hz: f64, q: f64) {
        let f = freq_hz.clamp(10.0, sr * 0.45);
        let w0 = 2.0 * PI * f / sr;
        let cos_w0 = w0.cos();
        let alpha = w0.sin() / (2.0 * q);
        let b0 = (1.0 + cos_w0) * 0.5;
        let b1 = -(1.0 + cos_w0);
        let b2 = (1.0 + cos_w0) * 0.5;
        let a0 = 1.0 + alpha;
        let a1 = -2.0 * cos_w0;
        let a2 = 1.0 - alpha;
        self.assign(b0, b1, b2, a0, a1, a2);
    }

    fn set_allpass(&mut self, sr: f64, freq_hz: f64, q: f64) {
        let f = freq_hz.clamp(10.0, sr * 0.45);
        let w0 = 2.0 * PI * f / sr;
        let cos_w0 = w0.cos();
        let alpha = w0.sin() / (2.0 * q);
        let b0 = 1.0 - alpha;
        let b1 = -2.0 * cos_w0;
        let b2 = 1.0 + alpha;
        let a0 = 1.0 + alpha;
        let a1 = -2.0 * cos_w0;
        let a2 = 1.0 - alpha;
        self.assign(b0, b1, b2, a0, a1, a2);
    }

    fn set_peaking(&mut self, sr: f64, freq_hz: f64, q: f64, gain_db: f64) {
        let f = freq_hz.clamp(10.0, sr * 0.45);
        let a = 10.0_f64.powf(gain_db / 40.0);
        let w0 = 2.0 * PI * f / sr;
        let cos_w0 = w0.cos();
        let alpha = w0.sin() / (2.0 * q);
        let b0 = 1.0 + alpha * a;
        let b1 = -2.0 * cos_w0;
        let b2 = 1.0 - alpha * a;
        let a0 = 1.0 + alpha / a;
        let a1 = -2.0 * cos_w0;
        let a2 = 1.0 - alpha / a;
        self.assign(b0, b1, b2, a0, a1, a2);
    }

    fn set_high_shelf(&mut self, sr: f64, freq_hz: f64, q: f64, gain_db: f64) {
        let f = freq_hz.clamp(10.0, sr * 0.45);
        let a = 10.0_f64.powf(gain_db / 40.0);
        let w0 = 2.0 * PI * f / sr;
        let cos_w0 = w0.cos();
        let alpha = w0.sin() / (2.0 * q);
        let two_sqrt_a_alpha = 2.0 * a.sqrt() * alpha;
        let b0 = a * ((a + 1.0) + (a - 1.0) * cos_w0 + two_sqrt_a_alpha);
        let b1 = -2.0 * a * ((a - 1.0) + (a + 1.0) * cos_w0);
        let b2 = a * ((a + 1.0) + (a - 1.0) * cos_w0 - two_sqrt_a_alpha);
        let a0 = (a + 1.0) - (a - 1.0) * cos_w0 + two_sqrt_a_alpha;
        let a1 = 2.0 * ((a - 1.0) - (a + 1.0) * cos_w0);
        let a2 = (a + 1.0) - (a - 1.0) * cos_w0 - two_sqrt_a_alpha;
        self.assign(b0, b1, b2, a0, a1, a2);
    }

    fn assign(&mut self, b0: f64, b1: f64, b2: f64, a0: f64, a1: f64, a2: f64) {
        let inv_a0 = if a0.abs() > 1e-12 { 1.0 / a0 } else { 1.0 };
        self.b0 = b0 * inv_a0;
        self.b1 = b1 * inv_a0;
        self.b2 = b2 * inv_a0;
        self.a1 = a1 * inv_a0;
        self.a2 = a2 * inv_a0;
    }

    #[inline]
    fn process(&mut self, input: f64) -> f64 {
        let x = sanitize_f64(input, 0.0);
        let y = self.b0 * x + self.z1;
        let mut z1 = self.b1 * x - self.a1 * y + self.z2;
        let mut z2 = self.b2 * x - self.a2 * y;

        if !z1.is_finite() || z1.abs() < DENORMAL_THRESHOLD_F64 {
            z1 = 0.0;
        }
        if !z2.is_finite() || z2.abs() < DENORMAL_THRESHOLD_F64 {
            z2 = 0.0;
        }

        self.z1 = z1;
        self.z2 = z2;
        sanitize_f64(y, 0.0)
    }
}

/// 1st-order All-Pass filter for zero-comb height-band stereo decorrelation.
#[derive(Clone, Debug)]
struct FirstOrderAllPass {
    coeff: f64,
    x1: f64,
    y1: f64,
}

impl FirstOrderAllPass {
    fn new() -> Self {
        Self {
            coeff: 0.0,
            x1: 0.0,
            y1: 0.0,
        }
    }

    fn set_freq(&mut self, sr: f64, freq_hz: f64) {
        let f = freq_hz.clamp(20.0, sr * 0.45);
        let t = (PI * f / sr).tan();
        self.coeff = (t - 1.0) / (t + 1.0);
    }

    fn reset(&mut self) {
        self.x1 = 0.0;
        self.y1 = 0.0;
    }

    #[inline]
    fn process(&mut self, input: f64) -> f64 {
        let x = sanitize_f64(input, 0.0);
        let mut y = self.coeff * x + self.x1 - self.coeff * self.y1;
        if !y.is_finite() || y.abs() < DENORMAL_THRESHOLD_F64 {
            y = 0.0;
        }
        self.x1 = x;
        self.y1 = y;
        y
    }
}

/// Phase-coherent 3-band Linkwitz-Riley (LR4, 24 dB/oct) crossover per channel.
struct Crossover3Band {
    lp1_a: Biquad64,
    lp1_b: Biquad64,
    hp1_a: Biquad64,
    hp1_b: Biquad64,
    ap_low_match: Biquad64,
    lp2_a: Biquad64,
    lp2_b: Biquad64,
    hp2_a: Biquad64,
    hp2_b: Biquad64,
}

impl Crossover3Band {
    fn new(sr: f64) -> Self {
        let mut xover = Self {
            lp1_a: Biquad64::new(),
            lp1_b: Biquad64::new(),
            hp1_a: Biquad64::new(),
            hp1_b: Biquad64::new(),
            ap_low_match: Biquad64::new(),
            lp2_a: Biquad64::new(),
            lp2_b: Biquad64::new(),
            hp2_a: Biquad64::new(),
            hp2_b: Biquad64::new(),
        };
        xover.update_sample_rate(sr);
        xover
    }

    fn update_sample_rate(&mut self, sr: f64) {
        let q_bw = std::f64::consts::FRAC_1_SQRT_2;
        self.lp1_a.set_lowpass(sr, 130.0, q_bw);
        self.lp1_b.set_lowpass(sr, 130.0, q_bw);
        self.hp1_a.set_highpass(sr, 130.0, q_bw);
        self.hp1_b.set_highpass(sr, 130.0, q_bw);
        self.ap_low_match.set_allpass(sr, 3200.0, q_bw);

        self.lp2_a.set_lowpass(sr, 3200.0, q_bw);
        self.lp2_b.set_lowpass(sr, 3200.0, q_bw);
        self.hp2_a.set_highpass(sr, 3200.0, q_bw);
        self.hp2_b.set_highpass(sr, 3200.0, q_bw);
    }

    fn reset(&mut self) {
        self.lp1_a.reset();
        self.lp1_b.reset();
        self.hp1_a.reset();
        self.hp1_b.reset();
        self.ap_low_match.reset();
        self.lp2_a.reset();
        self.lp2_b.reset();
        self.hp2_a.reset();
        self.hp2_b.reset();
    }

    #[inline]
    fn split(&mut self, input: f64) -> (f64, f64, f64) {
        let sub_raw = self.lp1_b.process(self.lp1_a.process(input));
        let sub = self.ap_low_match.process(sub_raw);

        let upper = self.hp1_b.process(self.hp1_a.process(input));
        let mid = self.lp2_b.process(self.lp2_a.process(upper));
        let hi = self.hp2_b.process(self.hp2_a.process(upper));
        (sub, mid, hi)
    }
}

const ER_TAPS_MS: [f32; 6] = [6.7, 11.3, 17.9, 23.1, 31.7, 38.9];
const ER_GAINS: [f32; 6] = [0.42, 0.34, 0.27, 0.21, 0.16, 0.12];
const ER_SIGNS_L: [f32; 6] = [1.0, -1.0, 1.0, -1.0, 1.0, -1.0];
const ER_SIGNS_R: [f32; 6] = [-1.0, 1.0, 1.0, -1.0, -1.0, 1.0];

pub struct AtmosDynamicProcessor {
    sample_rate: f32,
    enabled: bool,
    target_strength: f32,
    current_strength: f32,
    current_mix: f32,
    ramp_coeff: f32,

    // Stage 1: 3-band LR4 crossover
    xover_l: Crossover3Band,
    xover_r: Crossover3Band,

    // Core band headphone crossfeed (0.24ms ITD + 700Hz 1-pole LP)
    cf_delay_l: Vec<f32>,
    cf_delay_r: Vec<f32>,
    cf_write_pos: usize,
    cf_delay_samples: usize,
    cf_lp_coeff: f32,
    cf_lp_l: f32,
    cf_lp_r: f32,

    // Height band Blauert / Pinna Elevation HRTF (applied strictly to Side_hi)
    pinna_notch: Biquad64,
    height_lift: Biquad64,
    air_shelf: Biquad64,

    // Height band zero-comb all-pass decorrelator + 0.18ms micro-ITD (strictly Side_hi)
    height_ap_l: FirstOrderAllPass,
    height_ap_r: FirstOrderAllPass,
    height_micro_buf: Vec<f32>,
    height_micro_pos: usize,
    height_micro_samples: usize,

    // Phase-safe >350 Hz mid-to-side all-pass spatial decorrelator for narrow/mono mixes
    ms_decor_hp: Biquad64,
    ms_decor_ap_l: FirstOrderAllPass,
    ms_decor_ap_r: FirstOrderAllPass,

    // Stage 2: Side-only Studio Early Reflection Matrix
    side_hp: Biquad64,
    er_buf: Vec<f32>,
    er_write_pos: usize,
    er_tap_samples: [usize; 6],
    er_lp_coeff: f32,
    er_lp_l: f32,
    er_lp_r: f32,

    // Stage 3: Sample-accurate real-time beat & chorus envelope trackers
    kick_attack_coeff: f32,
    kick_fast_release_coeff: f32,
    kick_slow_release_coeff: f32,
    kick_punch_release_coeff: f32,
    kick_fast_env: f32,
    kick_slow_env: f32,
    kick_punch: f32,

    melody_attack_coeff: f32,
    melody_release_coeff: f32,
    melody_rms_env: f32,

    // Stage 4: Stereo-linked Bluetooth -1.0 dBTP limiter
    limiter_gain: f32,
    limiter_attack_coeff: f32,
    limiter_release_coeff: f32,
}

impl AtmosDynamicProcessor {
    pub fn new(sample_rate: f32) -> Self {
        let sr = sample_rate.clamp(8000.0, 384000.0);
        let mut proc = Self {
            sample_rate: sr,
            enabled: false,
            target_strength: 0.75,
            current_strength: 0.75,
            current_mix: 0.0,
            ramp_coeff: 0.0,
            xover_l: Crossover3Band::new(sr as f64),
            xover_r: Crossover3Band::new(sr as f64),
            cf_delay_l: Vec::new(),
            cf_delay_r: Vec::new(),
            cf_write_pos: 0,
            cf_delay_samples: 1,
            cf_lp_coeff: 0.0,
            cf_lp_l: 0.0,
            cf_lp_r: 0.0,
            pinna_notch: Biquad64::new(),
            height_lift: Biquad64::new(),
            air_shelf: Biquad64::new(),
            height_ap_l: FirstOrderAllPass::new(),
            height_ap_r: FirstOrderAllPass::new(),
            height_micro_buf: Vec::new(),
            height_micro_pos: 0,
            height_micro_samples: 1,
            ms_decor_hp: Biquad64::new(),
            ms_decor_ap_l: FirstOrderAllPass::new(),
            ms_decor_ap_r: FirstOrderAllPass::new(),
            side_hp: Biquad64::new(),
            er_buf: Vec::new(),
            er_write_pos: 0,
            er_tap_samples: [1; 6],
            er_lp_coeff: 0.0,
            er_lp_l: 0.0,
            er_lp_r: 0.0,
            kick_attack_coeff: 0.0,
            kick_fast_release_coeff: 0.0,
            kick_slow_release_coeff: 0.0,
            kick_punch_release_coeff: 0.0,
            kick_fast_env: 0.0,
            kick_slow_env: 0.0,
            kick_punch: 0.0,
            melody_attack_coeff: 0.0,
            melody_release_coeff: 0.0,
            melody_rms_env: 0.0,
            limiter_gain: 1.0,
            limiter_attack_coeff: 0.0,
            limiter_release_coeff: 0.0,
        };
        proc.set_sample_rate(sr);
        proc
    }

    pub fn set_sample_rate(&mut self, sample_rate: f32) {
        let sr = sample_rate.clamp(8000.0, 384000.0);
        let sr64 = sr as f64;
        self.sample_rate = sr;
        self.ramp_coeff = time_coeff(0.020, sr);

        self.xover_l.update_sample_rate(sr64);
        self.xover_r.update_sample_rate(sr64);

        // 0.24ms core crossfeed ITD buffer
        let cf_buf_len = ((0.001 * sr).ceil() as usize + 8).max(16);
        self.cf_delay_l.resize(cf_buf_len, 0.0);
        self.cf_delay_r.resize(cf_buf_len, 0.0);
        self.cf_delay_samples = ((0.00024 * sr).round() as usize).clamp(1, cf_buf_len - 1);
        self.cf_lp_coeff = time_coeff(1.0 / (2.0 * std::f32::consts::PI * 700.0), sr);

        // Blauert / Pinna Elevation HRTF biquads (Side_hi only)
        self.pinna_notch.set_peaking(sr64, 7200.0, 2.4, -2.2);
        self.height_lift.set_peaking(sr64, 10500.0, 1.4, 2.4);
        self.air_shelf.set_high_shelf(sr64, 13000.0, 0.707, 1.2);

        // Zero-comb all-pass decorrelator + 0.18ms micro-ITD
        self.height_ap_l.set_freq(sr64, 1150.0);
        self.height_ap_r.set_freq(sr64, 1850.0);
        let micro_buf_len = ((0.001 * sr).ceil() as usize + 8).max(16);
        self.height_micro_buf.resize(micro_buf_len, 0.0);
        self.height_micro_samples = ((0.00018 * sr).round() as usize).clamp(1, micro_buf_len - 1);

        // Phase-safe >350 Hz mid-to-side all-pass decorrelator (keeps <130 Hz mono & vocals crisp)
        self.ms_decor_hp
            .set_highpass(sr64, 350.0, std::f64::consts::FRAC_1_SQRT_2);
        self.ms_decor_ap_l.set_freq(sr64, 620.0);
        self.ms_decor_ap_r.set_freq(sr64, 1480.0);

        // Side-only studio early reflections (50ms buffer, >260 Hz HPF, 6200 Hz air absorption)
        self.side_hp
            .set_highpass(sr64, 260.0, std::f64::consts::FRAC_1_SQRT_2);
        let er_len = ((0.050 * sr).ceil() as usize + 16).max(64);
        self.er_buf.resize(er_len, 0.0);
        for (i, &ms) in ER_TAPS_MS.iter().enumerate() {
            self.er_tap_samples[i] = ((ms * 0.001 * sr).round() as usize).clamp(1, er_len - 1);
        }
        self.er_lp_coeff = time_coeff(1.0 / (2.0 * std::f32::consts::PI * 6200.0), sr);

        // Beat & chorus envelope trackers
        self.kick_attack_coeff = time_coeff(0.004, sr);
        self.kick_fast_release_coeff = time_coeff(0.045, sr);
        self.kick_slow_release_coeff = time_coeff(0.115, sr);
        self.kick_punch_release_coeff = time_coeff(0.140, sr);

        self.melody_attack_coeff = time_coeff(0.090, sr);
        self.melody_release_coeff = time_coeff(0.280, sr);

        // Bluetooth -1.0 dBTP limiter
        self.limiter_attack_coeff = time_coeff(0.0005, sr);
        self.limiter_release_coeff = time_coeff(0.065, sr);

        self.reset();
    }

    pub fn set_enabled(&mut self, enabled: bool) {
        self.enabled = enabled;
    }

    pub fn set_strength(&mut self, strength: f32) {
        self.target_strength = sanitize_f32(strength, 0.75).clamp(0.0, 1.0);
    }

    #[inline]
    pub fn is_active(&self) -> bool {
        self.enabled || self.current_mix > 0.0005
    }

    pub fn reset(&mut self) {
        self.xover_l.reset();
        self.xover_r.reset();
        self.cf_delay_l.fill(0.0);
        self.cf_delay_r.fill(0.0);
        self.cf_write_pos = 0;
        self.cf_lp_l = 0.0;
        self.cf_lp_r = 0.0;
        self.pinna_notch.reset();
        self.height_lift.reset();
        self.air_shelf.reset();
        self.height_ap_l.reset();
        self.height_ap_r.reset();
        self.height_micro_buf.fill(0.0);
        self.height_micro_pos = 0;
        self.ms_decor_hp.reset();
        self.ms_decor_ap_l.reset();
        self.ms_decor_ap_r.reset();
        self.side_hp.reset();
        self.er_buf.fill(0.0);
        self.er_write_pos = 0;
        self.er_lp_l = 0.0;
        self.er_lp_r = 0.0;
        self.kick_fast_env = 0.0;
        self.kick_slow_env = 0.0;
        self.kick_punch = 0.0;
        self.melody_rms_env = 0.0;
        self.limiter_gain = 1.0;
        self.current_mix = if self.enabled { 1.0 } else { 0.0 };
        self.current_strength = self.target_strength;
    }

    /// Processes a single stereo frame with zero heap allocations.
    #[inline]
    pub fn process_frame(&mut self, raw_l: f32, raw_r: f32) -> (f32, f32) {
        let in_l = sanitize_f32(raw_l, 0.0);
        let in_r = sanitize_f32(raw_r, 0.0);

        let target_mix = if self.enabled { 1.0 } else { 0.0 };
        self.current_mix += (target_mix - self.current_mix) * self.ramp_coeff;
        self.current_strength += (self.target_strength - self.current_strength) * self.ramp_coeff;

        if self.current_mix < 0.0002 && !self.enabled {
            self.current_mix = 0.0;
            return (in_l, in_r);
        }

        let s = self.current_strength;

        // ── Stage 1: Phase-Coherent 3-Band LR4 Crossover ─────────────────────────
        let (l_sub, l_mid, l_hi) = self.xover_l.split(in_l as f64);
        let (r_sub, r_mid, r_hi) = self.xover_r.split(in_r as f64);

        // 1. Sub-Bass (< 130 Hz): strict mono anchor
        let m_sub = (0.5 * (l_sub + r_sub)) as f32;

        // ── Stage 3: Sample-Accurate Beat & Chorus Tracking ──────────────────────
        let sub_abs = m_sub.abs();
        let fast_c = if sub_abs > self.kick_fast_env {
            self.kick_attack_coeff
        } else {
            self.kick_fast_release_coeff
        };
        self.kick_fast_env += (sub_abs - self.kick_fast_env) * fast_c;

        let slow_c = if sub_abs > self.kick_slow_env {
            self.kick_attack_coeff
        } else {
            self.kick_slow_release_coeff
        };
        self.kick_slow_env += (sub_abs - self.kick_slow_env) * slow_c;

        let flux = (self.kick_fast_env - self.kick_slow_env).max(0.0);
        let instant_punch = (flux * 6.5).clamp(0.0, 1.0);
        if instant_punch > self.kick_punch {
            self.kick_punch = instant_punch;
        } else {
            self.kick_punch += (instant_punch - self.kick_punch) * self.kick_punch_release_coeff;
        }
        if self.kick_punch < DENORMAL_THRESHOLD_F32 {
            self.kick_punch = 0.0;
        }

        let l_mid_f = l_mid as f32;
        let r_mid_f = r_mid as f32;
        let mid_energy = (0.5 * (l_mid_f * l_mid_f + r_mid_f * r_mid_f)).sqrt();
        let mel_c = if mid_energy > self.melody_rms_env {
            self.melody_attack_coeff
        } else {
            self.melody_release_coeff
        };
        self.melody_rms_env += (mid_energy - self.melody_rms_env) * mel_c;
        if self.melody_rms_env < DENORMAL_THRESHOLD_F32 {
            self.melody_rms_env = 0.0;
        }
        let melody_bloom = ((self.melody_rms_env - 0.035) * 3.0).clamp(0.0, 1.0);

        // 2. Core Mid/Vocal Band (130 Hz - 3200 Hz)
        // Dry Mid vocal anchor + subtle 0.24ms ITD / 700Hz crossfeed (-16 dB scaled by strength)
        let cf_len = self.cf_delay_l.len();
        self.cf_delay_l[self.cf_write_pos] = l_mid_f;
        self.cf_delay_r[self.cf_write_pos] = r_mid_f;
        let cf_rp = (self.cf_write_pos + cf_len - self.cf_delay_samples) % cf_len;
        let del_l = self.cf_delay_l[cf_rp];
        let del_r = self.cf_delay_r[cf_rp];
        self.cf_write_pos = (self.cf_write_pos + 1) % cf_len;

        self.cf_lp_l += (del_r - self.cf_lp_l) * self.cf_lp_coeff;
        self.cf_lp_r += (del_l - self.cf_lp_r) * self.cf_lp_coeff;
        if self.cf_lp_l.abs() < DENORMAL_THRESHOLD_F32 {
            self.cf_lp_l = 0.0;
        }
        if self.cf_lp_r.abs() < DENORMAL_THRESHOLD_F32 {
            self.cf_lp_r = 0.0;
        }

        let cf_gain = 0.158489 * s; // -16 dB at strength = 1.0
        let cf_norm = 1.0 / (1.0 + 0.5 * cf_gain);
        let l_mid_cf = (l_mid_f + cf_gain * self.cf_lp_l) * cf_norm;
        let r_mid_cf = (r_mid_f + cf_gain * self.cf_lp_r) * cf_norm;

        let m_mid = 0.5 * (l_mid_cf + r_mid_cf);
        let s_mid = 0.5 * (l_mid_cf - r_mid_cf);

        // Phase-safe >350 Hz mid-to-side all-pass virtual side generator so even narrow/mono
        // Phonk mixes get an unmistakable out-of-head binaural stage while keeping <130 Hz mono
        // and summing cleanly to zero in mono playback.
        let mid_hp_decor = self.ms_decor_hp.process(m_mid as f64);
        let decor_l = self.ms_decor_ap_l.process(mid_hp_decor) as f32;
        let decor_r = self.ms_decor_ap_r.process(mid_hp_decor) as f32;
        let virtual_side = 0.5 * (decor_l - decor_r);
        let virtual_side_gain =
            (0.24 + 0.14 * self.kick_punch + 0.12 * melody_bloom) * s;
        let syn_side = virtual_side * virtual_side_gain;

        let core_width =
            (1.16 + 0.24 * s + (self.kick_punch * 0.24 + melody_bloom * 0.14) * s).min(1.68);
        let l_mid_out = m_mid + s_mid * core_width + syn_side;
        let r_mid_out = m_mid - s_mid * core_width - syn_side;

        // 3. Height & Air Band (> 3200 Hz)
        let m_hi = (0.5 * (l_hi + r_hi)) as f32;
        let s_hi_raw = 0.5 * (l_hi - r_hi);

        // Blauert / Pinna Elevation HRTF applied strictly to Side_hi
        let s_hi_hrtf = self.air_shelf.process(
            self.height_lift
                .process(self.pinna_notch.process(s_hi_raw)),
        );

        // Zero-comb all-pass decorrelator + 0.18ms micro-ITD strictly on Side_hi
        let s_hi_l = self.height_ap_l.process(s_hi_hrtf) as f32;
        let s_hi_r_ap = self.height_ap_r.process(-s_hi_hrtf) as f32;

        let micro_len = self.height_micro_buf.len();
        self.height_micro_buf[self.height_micro_pos] = s_hi_r_ap;
        let micro_rp =
            (self.height_micro_pos + micro_len - self.height_micro_samples) % micro_len;
        let s_hi_r = self.height_micro_buf[micro_rp];
        self.height_micro_pos = (self.height_micro_pos + 1) % micro_len;

        let height_lift_scale =
            1.0 + 0.28 * (0.55 * self.kick_punch + 0.45 * melody_bloom) * s;
        let s_hi_dry = s_hi_raw as f32;
        let s_hi_l_wet = s_hi_l * height_lift_scale;
        let s_hi_r_wet = s_hi_r * height_lift_scale;
        let l_hi_out = m_hi + s_hi_dry + (s_hi_l_wet - s_hi_dry) * s;
        let r_hi_out = m_hi - s_hi_dry + (s_hi_r_wet + s_hi_dry) * s;

        // ── Stage 2: Side-Only Studio Early Reflection Matrix ────────────────────
        let raw_side = 0.5 * (in_l - in_r);
        let side_hp = self.side_hp.process(raw_side as f64) as f32;
        let er_input = side_hp + syn_side * 0.55;
        let er_len = self.er_buf.len();
        self.er_buf[self.er_write_pos] = er_input;

        let mut er_sum_l = 0.0_f32;
        let mut er_sum_r = 0.0_f32;
        for i in 0..6 {
            let rp = (self.er_write_pos + er_len - self.er_tap_samples[i]) % er_len;
            let tap = self.er_buf[rp] * ER_GAINS[i];
            er_sum_l += tap * ER_SIGNS_L[i];
            er_sum_r += tap * ER_SIGNS_R[i];
        }
        self.er_write_pos = (self.er_write_pos + 1) % er_len;

        // 6200 Hz air-absorption low-pass on early reflection sum
        self.er_lp_l += (er_sum_l - self.er_lp_l) * self.er_lp_coeff;
        self.er_lp_r += (er_sum_r - self.er_lp_r) * self.er_lp_coeff;
        if self.er_lp_l.abs() < DENORMAL_THRESHOLD_F32 {
            self.er_lp_l = 0.0;
        }
        if self.er_lp_r.abs() < DENORMAL_THRESHOLD_F32 {
            self.er_lp_r = 0.0;
        }

        let er_bloom = 1.0 + 0.35 * (melody_bloom + 0.5 * self.kick_punch).min(1.0);
        let er_wet = (0.14 * er_bloom).min(0.24) * s;

        // Sum 3 bands + early reflections
        let mut wet_l = m_sub + l_mid_out + l_hi_out + self.er_lp_l * er_wet;
        let mut wet_r = m_sub + r_mid_out + r_hi_out + self.er_lp_r * er_wet;

        // ── Stage 4: Equal-Loudness Calibration + Bypass Ramp + -1.0 dBTP Limiter
        let width_norm = ((core_width - 1.0) / 0.68).clamp(0.0, 1.0);
        let trim_db = -0.8 - 0.7 * width_norm * s;
        let trim_linear = 10.0_f32.powf(trim_db / 20.0);
        wet_l *= trim_linear;
        wet_r *= trim_linear;

        let mix = self.current_mix;
        let mixed_l = in_l + (wet_l - in_l) * mix;
        let mixed_r = in_r + (wet_r - in_r) * mix;

        // Stereo-linked soft-knee -1.0 dBTP peak limiter
        let peak = mixed_l.abs().max(mixed_r.abs());
        let desired_gain = if peak > BT_LIMITER_CEILING {
            BT_LIMITER_CEILING / peak
        } else {
            1.0
        };
        let lim_c = if desired_gain < self.limiter_gain {
            self.limiter_attack_coeff
        } else {
            self.limiter_release_coeff
        };
        self.limiter_gain += (desired_gain - self.limiter_gain) * lim_c;

        let out_l = sanitize_f32(mixed_l * self.limiter_gain, 0.0).clamp(-0.999, 0.999);
        let out_r = sanitize_f32(mixed_r * self.limiter_gain, 0.0).clamp(-0.999, 0.999);
        (out_l, out_r)
    }
}
