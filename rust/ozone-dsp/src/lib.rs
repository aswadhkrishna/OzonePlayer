mod atmos_dynamic;

use std::f32::consts::PI;
use std::sync::{Arc, Mutex};

use atmos_dynamic::AtmosDynamicProcessor;
use rustfft::num_complex::Complex;
use rustfft::{Fft, FftPlanner};

uniffi::setup_scaffolding!();

const FFT_SIZE: usize = 1024;
const SPECTRUM_BANDS: usize = 16;
const DENORMAL_THRESHOLD: f32 = 1e-20;
const LIMITER_THRESHOLD: f32 = 0.85;
const LIMITER_HEADROOM: f32 = 0.15;
const MAXIMIZER_CEILING: f32 = 0.966;
const MAXIMIZER_SAFETY_CLAMP: f32 = 0.999;

#[derive(uniffi::Enum, Clone, Copy, Debug, PartialEq, Eq)]
pub enum FilterType {
    Peaking,
    LowShelf,
    HighShelf,
}

#[derive(uniffi::Enum, Clone, Copy, Debug, PartialEq, Eq)]
pub enum ChannelMode {
    Stereo,
    Mono,
    LeftOnly,
    RightOnly,
    SwapChannels,
}

#[derive(uniffi::Enum, Clone, Copy, Debug, PartialEq, Eq)]
pub enum Space3dMode {
    Off,
    Crossfeed,
    AcousticStudio,
    WideStage,
    AtmosDynamic,
}

#[derive(uniffi::Record, Clone, Debug)]
pub struct EqBandConfig {
    pub filter_type: FilterType,
    pub freq_hz: f32,
    pub gain_db: f32,
    pub q: f32,
    pub enabled: bool,
}

#[derive(Clone, Debug)]
struct Biquad {
    b0: f32,
    b1: f32,
    b2: f32,
    a1: f32,
    a2: f32,
    z1: [f32; 2],
    z2: [f32; 2],
    enabled: bool,
}

impl Biquad {
    fn new() -> Self {
        Self {
            b0: 1.0,
            b1: 0.0,
            b2: 0.0,
            a1: 0.0,
            a2: 0.0,
            z1: [0.0; 2],
            z2: [0.0; 2],
            enabled: false,
        }
    }

    fn reset_state(&mut self) {
        self.z1 = [0.0; 2];
        self.z2 = [0.0; 2];
    }

    /// Updates filter coefficients in-place WITHOUT resetting delay states (z1/z2)
    /// so live EQ slider drags are completely click-free.
    fn update(&mut self, cfg: &EqBandConfig, sample_rate: f32) {
        self.enabled = cfg.enabled;
        if !cfg.enabled || cfg.gain_db.abs() < 0.01 {
            self.b0 = 1.0;
            self.b1 = 0.0;
            self.b2 = 0.0;
            self.a1 = 0.0;
            self.a2 = 0.0;
            return;
        }

        let sr = sample_rate.clamp(8000.0, 384000.0);
        let max_freq = (sr * 0.45).max(100.0);
        let freq = sanitize_f32(cfg.freq_hz, 1000.0).clamp(20.0, max_freq);
        let gain_db = sanitize_f32(cfg.gain_db, 0.0).clamp(-24.0, 24.0);
        let q = sanitize_f32(cfg.q, 0.707).clamp(0.1, 18.0);

        let a = 10.0_f32.powf(gain_db / 40.0);
        let w0 = 2.0 * PI * freq / sr;
        let cos_w0 = w0.cos();
        let sin_w0 = w0.sin();
        let alpha = sin_w0 / (2.0 * q);

        let (b0, b1, b2, a0, a1, a2) = match cfg.filter_type {
            FilterType::Peaking => (
                1.0 + alpha * a,
                -2.0 * cos_w0,
                1.0 - alpha * a,
                1.0 + alpha / a,
                -2.0 * cos_w0,
                1.0 - alpha / a,
            ),
            FilterType::LowShelf => {
                let two_sqrt_a_alpha = 2.0 * a.sqrt() * alpha;
                (
                    a * ((a + 1.0) - (a - 1.0) * cos_w0 + two_sqrt_a_alpha),
                    2.0 * a * ((a - 1.0) - (a + 1.0) * cos_w0),
                    a * ((a + 1.0) - (a - 1.0) * cos_w0 - two_sqrt_a_alpha),
                    (a + 1.0) + (a - 1.0) * cos_w0 + two_sqrt_a_alpha,
                    -2.0 * ((a - 1.0) + (a + 1.0) * cos_w0),
                    (a + 1.0) + (a - 1.0) * cos_w0 - two_sqrt_a_alpha,
                )
            }
            FilterType::HighShelf => {
                let two_sqrt_a_alpha = 2.0 * a.sqrt() * alpha;
                (
                    a * ((a + 1.0) + (a - 1.0) * cos_w0 + two_sqrt_a_alpha),
                    -2.0 * a * ((a - 1.0) + (a + 1.0) * cos_w0),
                    a * ((a + 1.0) + (a - 1.0) * cos_w0 - two_sqrt_a_alpha),
                    (a + 1.0) - (a - 1.0) * cos_w0 + two_sqrt_a_alpha,
                    2.0 * ((a - 1.0) - (a + 1.0) * cos_w0),
                    (a + 1.0) - (a - 1.0) * cos_w0 - two_sqrt_a_alpha,
                )
            }
        };

        let inv_a0 = if a0.abs() > 1e-12 { 1.0 / a0 } else { 1.0 };
        self.b0 = b0 * inv_a0;
        self.b1 = b1 * inv_a0;
        self.b2 = b2 * inv_a0;
        self.a1 = a1 * inv_a0;
        self.a2 = a2 * inv_a0;
    }

    #[inline]
    fn process_sample(&mut self, input: f32, ch: usize) -> f32 {
        if !self.enabled {
            return input;
        }
        let c = ch.min(1);
        let y = self.b0 * input + self.z1[c];
        let mut z1 = self.b1 * input - self.a1 * y + self.z2[c];
        let mut z2 = self.b2 * input - self.a2 * y;

        if z1.abs() < DENORMAL_THRESHOLD {
            z1 = 0.0;
        }
        if z2.abs() < DENORMAL_THRESHOLD {
            z2 = 0.0;
        }

        self.z1[c] = z1;
        self.z2[c] = z2;
        y
    }
}

struct SpectrumAnalyzer {
    ring_buffer: Vec<f32>,
    ring_pos: usize,
    hann_window: Vec<f32>,
    fft: Arc<dyn Fft<f32>>,
    fft_buffer: Vec<Complex<f32>>,
    fft_scratch: Vec<Complex<f32>>,
    band_ranges: [(usize, usize); SPECTRUM_BANDS],
    bands: [f32; SPECTRUM_BANDS],
    samples_since_fft: usize,
}

impl SpectrumAnalyzer {
    fn new(sample_rate: f32) -> Self {
        let mut planner = FftPlanner::<f32>::new();
        let fft = planner.plan_fft_forward(FFT_SIZE);
        let scratch_len = fft.get_inplace_scratch_len();

        let mut hann_window = vec![0.0_f32; FFT_SIZE];
        for (i, w) in hann_window.iter_mut().enumerate() {
            *w = 0.5 * (1.0 - (2.0 * PI * i as f32 / (FFT_SIZE - 1) as f32).cos());
        }

        let band_ranges = Self::compute_band_ranges(sample_rate);

        Self {
            ring_buffer: vec![0.0_f32; FFT_SIZE],
            ring_pos: 0,
            hann_window,
            fft,
            fft_buffer: vec![Complex::new(0.0, 0.0); FFT_SIZE],
            fft_scratch: vec![Complex::new(0.0, 0.0); scratch_len],
            band_ranges,
            bands: [0.0_f32; SPECTRUM_BANDS],
            samples_since_fft: 0,
        }
    }

    fn compute_band_ranges(sample_rate: f32) -> [(usize, usize); SPECTRUM_BANDS] {
        let sr = sample_rate.clamp(8000.0, 384000.0);
        let nyquist_bin = FFT_SIZE / 2;
        let min_freq = 30.0_f32;
        let max_freq = (sr * 0.45).min(18000.0).max(min_freq + 100.0);
        let log_min = min_freq.ln();
        let log_max = max_freq.ln();

        let mut ranges = [(1_usize, 1_usize); SPECTRUM_BANDS];
        for (i, range) in ranges.iter_mut().enumerate() {
            let t0 = i as f32 / SPECTRUM_BANDS as f32;
            let t1 = (i + 1) as f32 / SPECTRUM_BANDS as f32;
            let f0 = (log_min + t0 * (log_max - log_min)).exp();
            let f1 = (log_min + t1 * (log_max - log_min)).exp();

            let bin0 = ((f0 * FFT_SIZE as f32) / sr).floor() as usize;
            let bin1 = ((f1 * FFT_SIZE as f32) / sr).ceil() as usize;

            let clamped0 = bin0.clamp(1, nyquist_bin - 1);
            let clamped1 = bin1.clamp(clamped0 + 1, nyquist_bin);
            *range = (clamped0, clamped1);
        }
        ranges
    }

    fn reset(&mut self) {
        self.ring_buffer.fill(0.0);
        self.ring_pos = 0;
        self.samples_since_fft = 0;
        self.bands.fill(0.0);
    }

    fn clear_spectrum(&mut self) {
        self.bands.fill(0.0);
    }

    #[inline]
    fn push_sample(&mut self, mono_sample: f32) {
        if let Some(slot) = self.ring_buffer.get_mut(self.ring_pos) {
            *slot = mono_sample;
        }
        self.ring_pos = (self.ring_pos + 1) % FFT_SIZE;
        self.samples_since_fft += 1;

        // Run FFT every 256 samples (~5.3ms at 48kHz) to keep CPU usage low.
        if self.samples_since_fft >= 256 {
            self.samples_since_fft = 0;
            self.compute_fft();
        }
    }

    fn compute_fft(&mut self) {
        for i in 0..FFT_SIZE {
            let idx = (self.ring_pos + i) % FFT_SIZE;
            let s = self.ring_buffer.get(idx).copied().unwrap_or(0.0);
            let w = self.hann_window.get(i).copied().unwrap_or(1.0);
            if let Some(c) = self.fft_buffer.get_mut(i) {
                c.re = s * w;
                c.im = 0.0;
            }
        }

        self.fft
            .process_with_scratch(&mut self.fft_buffer, &mut self.fft_scratch);

        let scale = 2.0 / FFT_SIZE as f32;
        for (band_idx, &(start_bin, end_bin)) in self.band_ranges.iter().enumerate() {
            let mut sum_sq = 0.0_f32;
            let mut count = 0_usize;
            for bin in start_bin..end_bin {
                if let Some(c) = self.fft_buffer.get(bin) {
                    let mag = (c.re * c.re + c.im * c.im).sqrt() * scale;
                    sum_sq += mag * mag;
                    count += 1;
                }
            }

            let rms = if count > 0 {
                (sum_sq / count as f32).sqrt()
            } else {
                0.0
            };
            let db = 20.0 * rms.max(1e-6).log10();
            let norm = ((db + 60.0) / 60.0).clamp(0.0, 1.0);

            if let Some(prev) = self.bands.get_mut(band_idx) {
                // Fast attack, smooth decay
                let coeff = if norm > *prev { 0.65 } else { 0.18 };
                *prev += (norm - *prev) * coeff;
            }
        }
    }
}

struct LoudnessMaximizer {
    volume_boost_percent: f32,
    target_boost_linear: f32,
    current_boost_linear: f32,
    gain_slew_coeff: f32,
    comp_env: f32,
    comp_attack_coeff: f32,
    comp_release_coeff: f32,
    lookahead_buf: Vec<[f32; 2]>,
    lookahead_pos: usize,
    limiter_gain: f32,
    limiter_attack_coeff: f32,
    limiter_release_coeff: f32,
    was_active: bool,
}

impl LoudnessMaximizer {
    fn new(sample_rate: f32) -> Self {
        let sr = sample_rate.clamp(8000.0, 384000.0);
        let lookahead_samples = ((sr * 0.003).round() as usize).clamp(16, 600);
        let gain_slew_coeff = 1.0 - (-1.0_f32 / (0.007 * sr)).exp();
        let comp_attack_coeff = 1.0 - (-1.0_f32 / (0.005 * sr)).exp();
        let comp_release_coeff = 1.0 - (-1.0_f32 / (0.120 * sr)).exp();
        let limiter_attack_coeff = 1.0 - (-3.0_f32 / lookahead_samples as f32).exp();
        let limiter_release_coeff = 1.0 - (-1.0_f32 / (0.070 * sr)).exp();

        Self {
            volume_boost_percent: 100.0,
            target_boost_linear: 1.0,
            current_boost_linear: 1.0,
            gain_slew_coeff,
            comp_env: 0.0,
            comp_attack_coeff,
            comp_release_coeff,
            lookahead_buf: vec![[0.0, 0.0]; lookahead_samples],
            lookahead_pos: 0,
            limiter_gain: 1.0,
            limiter_attack_coeff,
            limiter_release_coeff,
            was_active: false,
        }
    }

    fn set_percent(&mut self, percent: f32) {
        let clamped = sanitize_f32(percent, 100.0).clamp(100.0, 200.0);
        self.volume_boost_percent = clamped;
        let boost_db = ((clamped - 100.0) / 100.0) * 15.0;
        self.target_boost_linear = 10.0_f32.powf(boost_db / 20.0);
    }

    #[inline]
    fn is_active(&self) -> bool {
        self.volume_boost_percent > 100.1 || self.current_boost_linear > 1.002
    }

    fn clear_ring(&mut self) {
        self.lookahead_buf.fill([0.0, 0.0]);
        self.lookahead_pos = 0;
        self.comp_env = 0.0;
        self.limiter_gain = 1.0;
    }

    fn reset(&mut self) {
        self.clear_ring();
        self.current_boost_linear = self.target_boost_linear;
        self.was_active = false;
    }

    #[inline]
    fn process_stereo(&mut self, mut l: f32, mut r: f32) -> (f32, f32) {
        if !self.is_active() {
            if self.was_active {
                self.clear_ring();
                self.current_boost_linear = 1.0;
                self.was_active = false;
            }
            return (soft_limit(l), soft_limit(r));
        }

        self.was_active = true;
        self.current_boost_linear +=
            (self.target_boost_linear - self.current_boost_linear) * self.gain_slew_coeff;

        let boost_norm = ((self.volume_boost_percent - 100.0) / 100.0).clamp(0.0, 1.0);
        let boost_db = boost_norm * 15.0;

        if boost_db > 0.05 {
            let peak = l.abs().max(r.abs());
            let env_coeff = if peak > self.comp_env {
                self.comp_attack_coeff
            } else {
                self.comp_release_coeff
            };
            self.comp_env += (peak - self.comp_env) * env_coeff;
            if self.comp_env < DENORMAL_THRESHOLD {
                self.comp_env = 0.0;
            }

            let env_db = 20.0 * self.comp_env.max(1e-6).log10();
            let threshold_db = -6.0 - 10.0 * boost_norm;
            let ratio = 1.0 + 2.5 * boost_norm;
            let knee_db = 6.0_f32;
            let over = env_db - threshold_db;

            let gain_reduction_db = if over <= -knee_db * 0.5 {
                0.0
            } else if over >= knee_db * 0.5 {
                over * (1.0 - 1.0 / ratio)
            } else {
                let x = over + knee_db * 0.5;
                (1.0 - 1.0 / ratio) * (x * x) / (2.0 * knee_db)
            };

            let comp_gain = 10.0_f32.powf(-gain_reduction_db / 20.0);
            l *= comp_gain;
            r *= comp_gain;
        }

        l *= self.current_boost_linear;
        r *= self.current_boost_linear;

        let in_peak = l.abs().max(r.abs());
        let desired_gain = if in_peak > MAXIMIZER_CEILING {
            MAXIMIZER_CEILING / in_peak
        } else {
            1.0
        };
        let lim_coeff = if desired_gain < self.limiter_gain {
            self.limiter_attack_coeff
        } else {
            self.limiter_release_coeff
        };
        self.limiter_gain += (desired_gain - self.limiter_gain) * lim_coeff;

        let delayed = self
            .lookahead_buf
            .get(self.lookahead_pos)
            .copied()
            .unwrap_or([0.0, 0.0]);
        if let Some(slot) = self.lookahead_buf.get_mut(self.lookahead_pos) {
            *slot = [l, r];
        }
        let ring_len = self.lookahead_buf.len().max(1);
        self.lookahead_pos = (self.lookahead_pos + 1) % ring_len;

        let out_l = sanitize_f32(delayed[0] * self.limiter_gain, 0.0)
            .clamp(-MAXIMIZER_SAFETY_CLAMP, MAXIMIZER_SAFETY_CLAMP);
        let out_r = sanitize_f32(delayed[1] * self.limiter_gain, 0.0)
            .clamp(-MAXIMIZER_SAFETY_CLAMP, MAXIMIZER_SAFETY_CLAMP);
        (out_l, out_r)
    }

    #[inline]
    fn process_mono(&mut self, raw: f32) -> f32 {
        let (out_l, _) = self.process_stereo(raw, raw);
        out_l
    }
}

struct DspState {
    sample_rate: f32,
    channels: usize,
    bypass: bool,
    fft_enabled: bool,
    target_preamp_linear: f32,
    current_preamp_linear: f32,
    target_balance: f32,
    current_balance: f32,
    preamp_slew_coeff: f32,
    channel_mode: ChannelMode,
    space3d_mode: Space3dMode,
    atmos_strength: f32,
    eq_bands: Vec<Biquad>,
    atmos_dynamic: AtmosDynamicProcessor,
    maximizer: LoudnessMaximizer,
    spectrum: SpectrumAnalyzer,
}

impl DspState {
    fn new(sample_rate: u32, channels: u32) -> Self {
        let sr = (sample_rate as f32).clamp(8000.0, 384000.0);
        let ch = (channels as usize).clamp(1, 2);
        let preamp_slew_coeff = 1.0 - (-1.0_f32 / (0.015 * sr)).exp();

        Self {
            sample_rate: sr,
            channels: ch,
            bypass: false,
            fft_enabled: false,
            target_preamp_linear: 1.0,
            current_preamp_linear: 1.0,
            target_balance: 0.0,
            current_balance: 0.0,
            preamp_slew_coeff,
            channel_mode: ChannelMode::Stereo,
            space3d_mode: Space3dMode::Off,
            atmos_strength: 0.75,
            eq_bands: Vec::new(),
            atmos_dynamic: AtmosDynamicProcessor::new(sr),
            maximizer: LoudnessMaximizer::new(sr),
            spectrum: SpectrumAnalyzer::new(sr),
        }
    }

    #[inline]
    fn process_stereo_frame(&mut self, raw_l: f32, raw_r: f32) -> (f32, f32) {
        let balance_active =
            self.target_balance.abs() > 0.001 || self.current_balance.abs() > 0.001;
        let (out_l, out_r) = if self.bypass && !balance_active {
            (raw_l, raw_r)
        } else {
            let (mut l, mut r) = if self.bypass {
                (raw_l, raw_r)
            } else {
                let (mut cl, mut cr) = match self.channel_mode {
                    ChannelMode::Stereo => (raw_l, raw_r),
                    ChannelMode::Mono => {
                        let m = 0.5 * (raw_l + raw_r);
                        (m, m)
                    }
                    ChannelMode::LeftOnly => (raw_l, raw_l),
                    ChannelMode::RightOnly => (raw_r, raw_r),
                    ChannelMode::SwapChannels => (raw_r, raw_l),
                };

                self.current_preamp_linear +=
                    (self.target_preamp_linear - self.current_preamp_linear) * self.preamp_slew_coeff;
                let gain = self.current_preamp_linear;
                cl *= gain;
                cr *= gain;

                for b in &mut self.eq_bands {
                    cl = b.process_sample(cl, 0);
                    cr = b.process_sample(cr, 1);
                }

                if self.space3d_mode == Space3dMode::AtmosDynamic || self.atmos_dynamic.is_active() {
                    (cl, cr) = self.atmos_dynamic.process_frame(cl, cr);
                }

                self.maximizer.process_stereo(cl, cr)
            };

            self.current_balance +=
                (self.target_balance - self.current_balance) * self.preamp_slew_coeff;
            if self.target_balance == 0.0 && self.current_balance.abs() < 1e-6 {
                self.current_balance = 0.0;
            }
            let bal = self.current_balance;
            let left_gain = if bal > 0.0 { 1.0 - bal } else { 1.0 };
            let right_gain = if bal < 0.0 { 1.0 + bal } else { 1.0 };
            l *= left_gain;
            r *= right_gain;

            (l, r)
        };

        if self.fft_enabled {
            self.spectrum.push_sample(0.5 * (out_l + out_r));
        }

        (out_l, out_r)
    }

    #[inline]
    fn process_mono_sample(&mut self, raw: f32) -> f32 {
        let out = if self.bypass {
            raw
        } else {
            self.current_preamp_linear +=
                (self.target_preamp_linear - self.current_preamp_linear) * self.preamp_slew_coeff;
            let mut s = raw * self.current_preamp_linear;
            for b in &mut self.eq_bands {
                s = b.process_sample(s, 0);
            }
            self.maximizer.process_mono(s)
        };

        if self.fft_enabled {
            self.spectrum.push_sample(out);
        }

        out
    }
}

#[derive(uniffi::Object)]
pub struct OzoneDspEngine {
    state: Mutex<DspState>,
}

#[uniffi::export]
impl OzoneDspEngine {
    #[uniffi::constructor]
    pub fn new(sample_rate: u32, channels: u32) -> Self {
        Self {
            state: Mutex::new(DspState::new(sample_rate, channels)),
        }
    }

    pub fn set_bypass(&self, bypass: bool) {
        let mut st = self.state.lock().unwrap_or_else(|e| e.into_inner());
        st.bypass = bypass;
    }

    pub fn set_fft_enabled(&self, enabled: bool) {
        let mut st = self.state.lock().unwrap_or_else(|e| e.into_inner());
        st.fft_enabled = enabled;
        if !enabled {
            st.spectrum.clear_spectrum();
        }
    }

    pub fn set_preamp_db(&self, db: f32) {
        let mut st = self.state.lock().unwrap_or_else(|e| e.into_inner());
        let clamped = sanitize_f32(db, 0.0).clamp(-24.0, 24.0);
        st.target_preamp_linear = 10.0_f32.powf(clamped / 20.0);
    }

    pub fn set_balance(&self, balance: f32) {
        let mut st = self.state.lock().unwrap_or_else(|e| e.into_inner());
        let clamped = sanitize_f32(balance, 0.0).clamp(-1.0, 1.0);
        st.target_balance = if clamped.abs() < 0.005 { 0.0 } else { clamped };
    }

    pub fn set_channel_mode(&self, mode: ChannelMode) {
        let mut st = self.state.lock().unwrap_or_else(|e| e.into_inner());
        st.channel_mode = mode;
    }

    pub fn set_space3d_mode(&self, mode: Space3dMode, strength: f32) {
        let mut st = self.state.lock().unwrap_or_else(|e| e.into_inner());
        let clamped_strength = sanitize_f32(strength, 0.75).clamp(0.0, 1.0);
        st.space3d_mode = mode;
        st.atmos_strength = clamped_strength;
        st.atmos_dynamic.set_enabled(mode == Space3dMode::AtmosDynamic);
        st.atmos_dynamic.set_strength(clamped_strength);
    }

    pub fn set_sample_rate(&self, sample_rate: u32) {
        let mut st = self.state.lock().unwrap_or_else(|e| e.into_inner());
        let sr = (sample_rate as f32).clamp(8000.0, 384000.0);
        if (st.sample_rate - sr).abs() < 1.0 {
            return;
        }
        st.sample_rate = sr;
        st.preamp_slew_coeff = 1.0 - (-1.0_f32 / (0.015 * sr)).exp();
        st.atmos_dynamic.set_sample_rate(sr);
        st.maximizer = LoudnessMaximizer::new(sr);
        st.spectrum = SpectrumAnalyzer::new(sr);
    }

    pub fn set_volume_boost_percent(&self, percent: f32) {
        let mut st = self.state.lock().unwrap_or_else(|e| e.into_inner());
        st.maximizer.set_percent(percent);
    }

    pub fn set_eq_bands(&self, bands: Vec<EqBandConfig>) {
        let mut st = self.state.lock().unwrap_or_else(|e| e.into_inner());
        let target_len = bands.len().min(64);
        let sr = st.sample_rate;

        if st.eq_bands.len() < target_len {
            st.eq_bands.resize_with(target_len, Biquad::new);
        } else if st.eq_bands.len() > target_len {
            st.eq_bands.truncate(target_len);
        }

        for (biquad, cfg) in st.eq_bands.iter_mut().zip(bands.iter().take(target_len)) {
            biquad.update(cfg, sr);
        }
    }

    pub fn reset(&self) {
        let mut st = self.state.lock().unwrap_or_else(|e| e.into_inner());
        for b in &mut st.eq_bands {
            b.reset_state();
        }
        st.current_preamp_linear = st.target_preamp_linear;
        st.current_balance = st.target_balance;
        st.atmos_dynamic.reset();
        st.maximizer.reset();
        st.spectrum.reset();
    }

    pub fn process_pcm16(&self, mut input: Vec<u8>) -> Vec<u8> {
        let mut st = self.state.lock().unwrap_or_else(|e| e.into_inner());
        let bypass = st.bypass;
        let balance_active =
            st.target_balance.abs() > 0.001 || st.current_balance.abs() > 0.001;
        let fft_enabled = st.fft_enabled;
        let channels = st.channels;

        if bypass && !balance_active && !fft_enabled {
            return input;
        }

        if channels == 2 {
            for frame in input.chunks_exact_mut(4) {
                let raw_l = i16::from_le_bytes([frame[0], frame[1]]) as f32 / 32768.0;
                let raw_r = i16::from_le_bytes([frame[2], frame[3]]) as f32 / 32768.0;
                let (out_l, out_r) = st.process_stereo_frame(raw_l, raw_r);

                if !bypass || balance_active {
                    let pcm_l = (out_l.clamp(-1.0, 1.0) * 32767.0).round() as i16;
                    let pcm_r = (out_r.clamp(-1.0, 1.0) * 32767.0).round() as i16;
                    frame[0..2].copy_from_slice(&pcm_l.to_le_bytes());
                    frame[2..4].copy_from_slice(&pcm_r.to_le_bytes());
                }
            }
        } else {
            for sample_bytes in input.chunks_exact_mut(2) {
                let raw = i16::from_le_bytes([sample_bytes[0], sample_bytes[1]]) as f32 / 32768.0;
                let out = st.process_mono_sample(raw);

                if !bypass {
                    let pcm = (out.clamp(-1.0, 1.0) * 32767.0).round() as i16;
                    sample_bytes[0..2].copy_from_slice(&pcm.to_le_bytes());
                }
            }
        }

        input
    }

    pub fn process_pcm_f32(&self, mut input: Vec<u8>) -> Vec<u8> {
        let mut st = self.state.lock().unwrap_or_else(|e| e.into_inner());
        let bypass = st.bypass;
        let balance_active =
            st.target_balance.abs() > 0.001 || st.current_balance.abs() > 0.001;
        let fft_enabled = st.fft_enabled;
        let channels = st.channels;

        if bypass && !balance_active && !fft_enabled {
            return input;
        }

        let frame_bytes = channels * 4;
        if channels == 2 {
            for frame in input.chunks_exact_mut(frame_bytes) {
                let raw_l = sanitize_f32(
                    f32::from_le_bytes([frame[0], frame[1], frame[2], frame[3]]),
                    0.0,
                );
                let raw_r = sanitize_f32(
                    f32::from_le_bytes([frame[4], frame[5], frame[6], frame[7]]),
                    0.0,
                );
                let (out_l, out_r) = st.process_stereo_frame(raw_l, raw_r);

                if !bypass || balance_active {
                    frame[0..4].copy_from_slice(&out_l.to_le_bytes());
                    frame[4..8].copy_from_slice(&out_r.to_le_bytes());
                }
            }
        } else {
            for sample_bytes in input.chunks_exact_mut(frame_bytes) {
                let raw = sanitize_f32(
                    f32::from_le_bytes([
                        sample_bytes[0],
                        sample_bytes[1],
                        sample_bytes[2],
                        sample_bytes[3],
                    ]),
                    0.0,
                );
                let out = st.process_mono_sample(raw);

                if !bypass {
                    sample_bytes[0..4].copy_from_slice(&out.to_le_bytes());
                }
            }
        }

        input
    }

    pub fn get_spectrum_bands(&self) -> Vec<f32> {
        let st = self.state.lock().unwrap_or_else(|e| e.into_inner());
        st.spectrum.bands.to_vec()
    }
}

#[inline]
fn sanitize_f32(v: f32, fallback: f32) -> f32 {
    if v.is_finite() {
        v
    } else {
        fallback
    }
}

#[inline]
fn soft_limit(x: f32) -> f32 {
    let abs_x = x.abs();
    if abs_x <= LIMITER_THRESHOLD {
        x
    } else {
        let excess = (abs_x - LIMITER_THRESHOLD) / LIMITER_HEADROOM;
        x.signum() * (LIMITER_THRESHOLD + LIMITER_HEADROOM * excess.tanh())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn encode_stereo_sine_f32(frames: usize, sample_rate: f32, freq_hz: f32, amp: f32) -> Vec<u8> {
        let mut buf = Vec::with_capacity(frames * 8);
        for i in 0..frames {
            let s = (2.0 * std::f32::consts::PI * freq_hz * i as f32 / sample_rate).sin() * amp;
            buf.extend_from_slice(&s.to_le_bytes());
            buf.extend_from_slice(&s.to_le_bytes());
        }
        buf
    }

    fn peak_tail_stereo_f32(buf: &[u8], tail_frames: usize) -> (f32, f32) {
        let tail_bytes = (tail_frames * 8).min(buf.len());
        let start = buf.len() - tail_bytes;
        let mut max_l = 0.0_f32;
        let mut max_r = 0.0_f32;
        for chunk in buf[start..].chunks_exact(8) {
            let l = f32::from_le_bytes([chunk[0], chunk[1], chunk[2], chunk[3]]).abs();
            let r = f32::from_le_bytes([chunk[4], chunk[5], chunk[6], chunk[7]]).abs();
            if l > max_l {
                max_l = l;
            }
            if r > max_r {
                max_r = r;
            }
        }
        (max_l, max_r)
    }

    #[test]
    fn stereo_balance_isolates_left_and_right_without_bleed() {
        let engine = OzoneDspEngine::new(48_000, 2);
        engine.set_space3d_mode(Space3dMode::AtmosDynamic, 0.9);
        engine.set_volume_boost_percent(140.0);

        engine.set_balance(-1.0);
        let out_left_only =
            engine.process_pcm_f32(encode_stereo_sine_f32(12_000, 48_000.0, 1000.0, 0.25));
        let (l1, r1) = peak_tail_stereo_f32(&out_left_only, 1_000);
        assert!(l1 > 0.1, "expected left channel preserved, got {l1}");
        assert!(r1 < 1e-4, "expected right channel zeroed, got {r1}");

        engine.set_balance(1.0);
        let out_right_only =
            engine.process_pcm_f32(encode_stereo_sine_f32(12_000, 48_000.0, 1000.0, 0.25));
        let (l2, r2) = peak_tail_stereo_f32(&out_right_only, 1_000);
        assert!(l2 < 1e-4, "expected left channel zeroed, got {l2}");
        assert!(r2 > 0.1, "expected right channel preserved, got {r2}");
    }

    #[test]
    fn stereo_balance_runs_when_eq_is_bypassed() {
        let engine = OzoneDspEngine::new(48_000, 2);
        engine.set_bypass(true);
        engine.set_balance(-1.0);

        let out = engine.process_pcm_f32(encode_stereo_sine_f32(12_000, 48_000.0, 1000.0, 0.5));
        let (l, r) = peak_tail_stereo_f32(&out, 1_000);
        assert!((l - 0.5).abs() < 1e-3, "expected left channel ~0.5, got {l}");
        assert!(r < 1e-4, "expected right channel zeroed, got {r}");
    }
}
