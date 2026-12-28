use std::collections::{HashSet, VecDeque};
use std::f32::consts::{FRAC_1_SQRT_2, TAU};
use std::fs::{self, File, OpenOptions};
use std::io::{BufReader, Read, Seek, SeekFrom, Write};
use std::path::{Path, PathBuf};
use std::sync::Arc;
use std::sync::atomic::{AtomicBool, AtomicU8, AtomicU32, AtomicU64, Ordering};
use std::sync::mpsc::{self, Receiver, RecvTimeoutError, Sender};
use std::thread;
use std::time::{Duration, Instant};

use parking_lot::Mutex;
use reqwest::Client;
use rodio::{Decoder, Player, Source};
use rustfft::{Fft, FftPlanner, num_complex::Complex};
use tokio::runtime::Runtime;
use tokio::sync::{Semaphore, mpsc::UnboundedSender};

use crate::error::AudioError;
use crate::models::{
    EQ_BAND_FREQS, EqSettings, KaraokeDspFallback, KaraokeMethod, KaraokeSettings,
};
use crate::services::audio_sink::AudioSinkBackend;
use crate::services::temp::app_temp_dir;
use crate::services::ytm::{ResolvedStream, parse_content_range_total};

const CHUNK_SIZE: u64 = 512 * 1024;
const MAX_CACHED_TRACKS: usize = 5;
static STREAM_SEQ: AtomicU64 = AtomicU64::new(0);

#[derive(Clone, Debug)]
pub struct CachedAudioEntry {
    pub path: PathBuf,
    pub total_len: u64,
    pub format_hint: Option<&'static str>,
    pub release_year: Option<String>,
}

struct AudioCache {
    dir: PathBuf,
    entries: VecDeque<(String, CachedAudioEntry)>,
    inflight: HashSet<String>,
    pinned: Vec<String>,
}

impl AudioCache {
    fn new(dir: PathBuf) -> Self {
        let _ = fs::create_dir_all(&dir);
        crate::services::temp::clear_dir_files(&dir);
        Self {
            dir,
            entries: VecDeque::new(),
            inflight: HashSet::new(),
            pinned: Vec::new(),
        }
    }

    fn entry_path(&self, track_id: &str, ext: &str) -> PathBuf {
        let sanitized: String = track_id
            .chars()
            .map(|c| {
                if c.is_ascii_alphanumeric() || c == '-' || c == '_' {
                    c
                } else {
                    '_'
                }
            })
            .collect();
        self.dir.join(format!("{sanitized}.{ext}"))
    }

    fn get(&mut self, track_id: &str) -> Option<CachedAudioEntry> {
        let pos = self.entries.iter().position(|(id, _)| id == track_id)?;
        let (_, entry) = self.entries.remove(pos)?;
        if entry.path.exists() {
            self.entries.push_back((track_id.to_string(), entry.clone()));
            Some(entry)
        } else {
            None
        }
    }

    fn contains(&self, track_id: &str) -> bool {
        self.entries
            .iter()
            .any(|(id, e)| id == track_id && e.path.exists())
    }

    fn insert(&mut self, track_id: String, entry: CachedAudioEntry) {
        if let Some(pos) = self.entries.iter().position(|(id, _)| id == &track_id) {
            self.entries.remove(pos);
        }
        self.entries.push_back((track_id, entry));
        while self.entries.len() > MAX_CACHED_TRACKS {
            let evict_pos = self
                .entries
                .iter()
                .position(|(id, _)| !self.pinned.iter().any(|p| p == id))
                .unwrap_or(0);
            if let Some((_, evicted)) = self.entries.remove(evict_pos) {
                let _ = fs::remove_file(&evicted.path);
            }
        }
    }

    fn set_pinned(&mut self, track_ids: Vec<String>) {
        self.pinned = track_ids;
    }

    fn try_mark_inflight(&mut self, track_id: &str) -> bool {
        if self.contains(track_id) || self.inflight.contains(track_id) {
            return false;
        }
        self.inflight.insert(track_id.to_string());
        true
    }

    fn clear_inflight(&mut self, track_id: &str) {
        self.inflight.remove(track_id);
    }
}

pub struct PreparedChunkedDecoder(Result<Decoder<BufReader<ChunkedRangeReader>>, AudioError>);

impl std::fmt::Debug for PreparedChunkedDecoder {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        match &self.0 {
            Ok(_) => f.write_str("PreparedChunkedDecoder(Ok)"),
            Err(e) => f.debug_tuple("PreparedChunkedDecoder(Err)").field(e).finish(),
        }
    }
}

pub struct PreparedFileDecoder(Result<Decoder<BufReader<File>>, AudioError>);

impl std::fmt::Debug for PreparedFileDecoder {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        match &self.0 {
            Ok(_) => f.write_str("PreparedFileDecoder(Ok)"),
            Err(e) => f.debug_tuple("PreparedFileDecoder(Err)").field(e).finish(),
        }
    }
}

#[derive(Debug)]
pub enum AudioCommand {
    PlayUrl {
        track_id: String,
        url: String,
        user_agent: String,
        content_length: Option<u64>,
        format_hint: Option<&'static str>,
        duration_secs: u32,
        crossfade_in: bool,
    },
    PlayUrlAt {
        track_id: String,
        url: String,
        user_agent: String,
        content_length: Option<u64>,
        format_hint: Option<&'static str>,
        duration_secs: u32,
        start_pos: Duration,
        start_paused: bool,
        bypass_dsp: bool,
    },
    PlayPrepared {
        generation: u64,
        track_id: String,
        prepared: PreparedChunkedDecoder,
        duration_secs: u32,
        crossfade_in: bool,
        start_pos: Option<Duration>,
        start_paused: bool,
        bypass_dsp: Option<bool>,
        cancel_flag: Arc<AtomicBool>,
    },
    PlayFile {
        track_id: String,
        path: PathBuf,
        total_len: u64,
        format_hint: Option<&'static str>,
        duration_secs: u32,
        crossfade_in: bool,
    },
    PlayFileAt {
        track_id: String,
        path: PathBuf,
        total_len: u64,
        format_hint: Option<&'static str>,
        duration_secs: u32,
        start_pos: Duration,
        start_paused: bool,
        bypass_dsp: bool,
    },
    PlayFilePrepared {
        generation: u64,
        track_id: String,
        prepared: PreparedFileDecoder,
        duration_secs: u32,
        crossfade_in: bool,
        start_pos: Option<Duration>,
        start_paused: bool,
        bypass_dsp: Option<bool>,
    },
    SetCrossfade {
        enabled: bool,
        intensity: f32,
    },
    Pause,
    Resume,
    TogglePlayPause,
    Seek(Duration),
    SetVolume(f32),
    SetFocusDuckGain(f32),
    SetOutputDevice(i32),
    Stop,
    Shutdown,
}

#[derive(Clone, Debug)]
pub enum AudioEvent {
    Buffering { track_id: String },
    Playing { track_id: String },
    Paused { track_id: String },
    Progress {
        track_id: String,
        position_ms: u64,
        duration_ms: u64,
    },
    CrossfadeNext { track_id: String },
    TrackEnded { track_id: String },
    Error(String),
}

#[derive(Clone)]
pub struct AudioHandle {
    tx: Sender<AudioCommand>,
    level_bits: Arc<AtomicU32>,
    karaoke_params: Arc<KaraokeDspParams>,
    eq_params: Arc<EqDspParams>,
    cache: Arc<Mutex<AudioCache>>,
    download_sem_wifi: Arc<Semaphore>,
    download_sem_metered: Arc<Semaphore>,
}

impl AudioHandle {
    pub fn spawn(runtime: Arc<Runtime>, event_tx: UnboundedSender<AudioEvent>) -> Self {
        let (tx, rx) = mpsc::channel();
        let level_bits = Arc::new(AtomicU32::new(0.0f32.to_bits()));
        let level_worker = level_bits.clone();
        let karaoke_params = Arc::new(KaraokeDspParams::new(KaraokeSettings::default()));
        let karaoke_worker = karaoke_params.clone();
        let eq_params = Arc::new(EqDspParams::new(EqSettings::default()));
        let eq_worker = eq_params.clone();
        let cache = Arc::new(Mutex::new(AudioCache::new(
            crate::services::temp::audio_cache_dir(),
        )));
        let download_sem_wifi = Arc::new(Semaphore::new(2));
        let download_sem_metered = Arc::new(Semaphore::new(1));
        let tx_worker = tx.clone();
        thread::Builder::new()
            .name("echo-audio".to_string())
            .spawn(move || {
                run_audio_worker(
                    rx,
                    tx_worker,
                    runtime,
                    event_tx,
                    level_worker,
                    karaoke_worker,
                    eq_worker,
                )
            })
            .ok();
        Self {
            tx,
            level_bits,
            karaoke_params,
            eq_params,
            cache,
            download_sem_wifi,
            download_sem_metered,
        }
    }

    pub fn send(&self, cmd: AudioCommand) {
        let _ = self.tx.send(cmd);
    }

    pub fn level(&self) -> f32 {
        f32::from_bits(self.level_bits.load(Ordering::Relaxed))
    }

    pub fn set_karaoke(&self, settings: KaraokeSettings) {
        self.karaoke_params.update(settings);
    }

    pub fn set_karaoke_dsp_bypass(&self, bypass: bool) {
        self.karaoke_params.set_dsp_bypass(bypass);
    }

    pub fn set_eq(&self, settings: EqSettings) {
        self.eq_params.update(settings);
    }

    pub fn get_cached(&self, track_id: &str) -> Option<CachedAudioEntry> {
        self.cache.lock().get(track_id)
    }

    pub fn set_pinned(&self, track_ids: Vec<String>) {
        self.cache.lock().set_pinned(track_ids);
    }

    pub fn try_mark_prefetch_inflight(&self, track_id: &str) -> bool {
        self.cache.lock().try_mark_inflight(track_id)
    }

    pub fn clear_prefetch_inflight(&self, track_id: &str) {
        self.cache.lock().clear_inflight(track_id);
    }

    pub fn clear_cache(&self) {
        let dir = {
            let mut guard = self.cache.lock();
            guard.entries.clear();
            guard.dir.clone()
        };
        crate::services::temp::clear_dir_files(&dir);
    }

    pub fn download_and_cache(
        &self,
        runtime: Arc<Runtime>,
        track_id: String,
        resolved: ResolvedStream,
        is_metered: bool,
    ) {
        let cache = self.cache.clone();
        let sem = if is_metered {
            self.download_sem_metered.clone()
        } else {
            self.download_sem_wifi.clone()
        };
        runtime.spawn(async move {
            struct InflightGuard {
                cache: Arc<Mutex<AudioCache>>,
                track_id: String,
            }
            impl Drop for InflightGuard {
                fn drop(&mut self) {
                    self.cache.lock().clear_inflight(&self.track_id);
                }
            }
            let _guard = InflightGuard {
                cache: cache.clone(),
                track_id: track_id.clone(),
            };

            let Ok(_permit) = sem.acquire().await else {
                return;
            };
            if cache.lock().contains(&track_id) {
                return;
            }
            let _ = download_stream_to_cache(&cache, &track_id, &resolved).await;
        });
    }
}

async fn download_stream_to_cache(
    cache: &Arc<Mutex<AudioCache>>,
    track_id: &str,
    resolved: &ResolvedStream,
) -> Result<CachedAudioEntry, AudioError> {
    if let Some(existing) = cache.lock().get(track_id) {
        return Ok(existing);
    }
    let client = Client::builder()
        .connect_timeout(Duration::from_secs(10))
        .read_timeout(Duration::from_secs(15))
        .timeout(Duration::from_secs(30))
        .build()
        .map_err(|e| AudioError::Stream(e.to_string()))?;

    let total_len = match resolved.content_length {
        Some(len) if len > 0 => len,
        _ => probe_content_length(&client, &resolved.url, &resolved.user_agent).await?,
    };
    if total_len == 0 {
        return Err(AudioError::Stream("empty audio stream".to_string()));
    }

    let (part_path, final_path) = {
        let c = cache.lock();
        (c.entry_path(track_id, "part"), c.entry_path(track_id, "audio"))
    };

    let chunk_count = total_len.div_ceil(CHUNK_SIZE);
    let mut file = tokio::fs::File::create(&part_path)
        .await
        .map_err(|e| AudioError::Stream(e.to_string()))?;

    for chunk_idx in 0..chunk_count {
        let start = chunk_idx * CHUNK_SIZE;
        let end = (start + CHUNK_SIZE - 1).min(total_len - 1);
        match fetch_range_with_retry(
            &client,
            &resolved.url,
            &resolved.user_agent,
            start,
            end,
            None,
        )
        .await
        {
            Ok(bytes) => {
                if let Err(err) = tokio::io::AsyncWriteExt::write_all(&mut file, &bytes).await {
                    let _ = tokio::fs::remove_file(&part_path).await;
                    return Err(AudioError::Stream(err.to_string()));
                }
            }
            Err(err) => {
                let _ = tokio::fs::remove_file(&part_path).await;
                return Err(err);
            }
        }
    }

    if let Err(err) = tokio::io::AsyncWriteExt::flush(&mut file).await {
        let _ = tokio::fs::remove_file(&part_path).await;
        return Err(AudioError::Stream(err.to_string()));
    }
    drop(file);

    if final_path.exists() {
        let _ = tokio::fs::remove_file(&final_path).await;
    }
    if let Err(err) = tokio::fs::rename(&part_path, &final_path).await {
        let _ = tokio::fs::remove_file(&part_path).await;
        return Err(AudioError::Stream(err.to_string()));
    }

    let entry = CachedAudioEntry {
        path: final_path,
        total_len,
        format_hint: resolved.format_hint,
        release_year: resolved.release_year.clone(),
    };
    cache.lock().insert(track_id.to_string(), entry.clone());
    Ok(entry)
}

pub async fn download_stream_to_file<F>(
    resolved: &ResolvedStream,
    dest_path: &Path,
    cancelled: Option<&AtomicBool>,
    mut on_progress: F,
) -> Result<u64, AudioError>
where
    F: FnMut(f32),
{
    if cancelled.is_some_and(|c| c.load(Ordering::Acquire)) {
        return Err(AudioError::Stream("download cancelled".to_string()));
    }
    if let Some(parent) = dest_path.parent() {
        tokio::fs::create_dir_all(parent)
            .await
            .map_err(|e| AudioError::Stream(e.to_string()))?;
    }
    let client = Client::builder()
        .connect_timeout(Duration::from_secs(10))
        .read_timeout(Duration::from_secs(15))
        .timeout(Duration::from_secs(30))
        .build()
        .map_err(|e| AudioError::Stream(e.to_string()))?;

    let total_len = match resolved.content_length {
        Some(len) if len > 0 => len,
        _ => probe_content_length(&client, &resolved.url, &resolved.user_agent).await?,
    };
    if cancelled.is_some_and(|c| c.load(Ordering::Acquire)) {
        return Err(AudioError::Stream("download cancelled".to_string()));
    }
    if total_len == 0 {
        return Err(AudioError::Stream("empty audio stream".to_string()));
    }

    let part_path = dest_path.with_extension("part");
    let chunk_count = total_len.div_ceil(CHUNK_SIZE);
    let mut file = tokio::fs::File::create(&part_path)
        .await
        .map_err(|e| AudioError::Stream(e.to_string()))?;

    for chunk_idx in 0..chunk_count {
        if cancelled.is_some_and(|c| c.load(Ordering::Acquire)) {
            let _ = tokio::fs::remove_file(&part_path).await;
            return Err(AudioError::Stream("download cancelled".to_string()));
        }
        let start = chunk_idx * CHUNK_SIZE;
        let end = (start + CHUNK_SIZE - 1).min(total_len - 1);
        match fetch_range_with_retry(
            &client,
            &resolved.url,
            &resolved.user_agent,
            start,
            end,
            cancelled,
        )
        .await
        {
            Ok(bytes) => {
                if let Err(err) = tokio::io::AsyncWriteExt::write_all(&mut file, &bytes).await {
                    let _ = tokio::fs::remove_file(&part_path).await;
                    return Err(AudioError::Stream(err.to_string()));
                }
                let frac = ((chunk_idx + 1) as f32 / chunk_count.max(1) as f32).clamp(0.0, 1.0);
                on_progress(frac);
            }
            Err(err) => {
                let _ = tokio::fs::remove_file(&part_path).await;
                return Err(err);
            }
        }
    }

    if let Err(err) = tokio::io::AsyncWriteExt::flush(&mut file).await {
        let _ = tokio::fs::remove_file(&part_path).await;
        return Err(AudioError::Stream(err.to_string()));
    }
    drop(file);

    if dest_path.exists() {
        let _ = tokio::fs::remove_file(dest_path).await;
    }
    if let Err(err) = tokio::fs::rename(&part_path, dest_path).await {
        let _ = tokio::fs::remove_file(&part_path).await;
        return Err(AudioError::Stream(err.to_string()));
    }
    Ok(total_len)
}

pub struct KaraokeDspParams {
    enabled: AtomicBool,
    dsp_bypass: AtomicBool,
    method: AtomicU8,
    fallback_dsp: AtomicU8,
    vocal_reduction: AtomicU32,
    low_cut_hz: AtomicU32,
    high_cut_hz: AtomicU32,
    side_boost: AtomicU32,
    spectral_aggressiveness: AtomicU32,
    spectral_pan_tolerance: AtomicU32,
    ytm_max_duration_diff_secs: AtomicU32,
    ai_preview_dsp: AtomicBool,
}

impl KaraokeDspParams {
    pub fn new(settings: KaraokeSettings) -> Self {
        let s = settings.clamped();
        Self {
            enabled: AtomicBool::new(s.enabled),
            dsp_bypass: AtomicBool::new(false),
            method: AtomicU8::new(s.method.to_u8()),
            fallback_dsp: AtomicU8::new(s.fallback_dsp.to_u8()),
            vocal_reduction: AtomicU32::new(s.vocal_reduction.to_bits()),
            low_cut_hz: AtomicU32::new(s.low_cut_hz.to_bits()),
            high_cut_hz: AtomicU32::new(s.high_cut_hz.to_bits()),
            side_boost: AtomicU32::new(s.side_boost.to_bits()),
            spectral_aggressiveness: AtomicU32::new(s.spectral_aggressiveness.to_bits()),
            spectral_pan_tolerance: AtomicU32::new(s.spectral_pan_tolerance.to_bits()),
            ytm_max_duration_diff_secs: AtomicU32::new(s.ytm_max_duration_diff_secs),
            ai_preview_dsp: AtomicBool::new(s.ai_preview_dsp),
        }
    }

    pub fn update(&self, settings: KaraokeSettings) {
        let s = settings.clamped();
        self.enabled.store(s.enabled, Ordering::Relaxed);
        self.method.store(s.method.to_u8(), Ordering::Relaxed);
        self.fallback_dsp
            .store(s.fallback_dsp.to_u8(), Ordering::Relaxed);
        self.vocal_reduction
            .store(s.vocal_reduction.to_bits(), Ordering::Relaxed);
        self.low_cut_hz
            .store(s.low_cut_hz.to_bits(), Ordering::Relaxed);
        self.high_cut_hz
            .store(s.high_cut_hz.to_bits(), Ordering::Relaxed);
        self.side_boost
            .store(s.side_boost.to_bits(), Ordering::Relaxed);
        self.spectral_aggressiveness
            .store(s.spectral_aggressiveness.to_bits(), Ordering::Relaxed);
        self.spectral_pan_tolerance
            .store(s.spectral_pan_tolerance.to_bits(), Ordering::Relaxed);
        self.ytm_max_duration_diff_secs
            .store(s.ytm_max_duration_diff_secs, Ordering::Relaxed);
        self.ai_preview_dsp
            .store(s.ai_preview_dsp, Ordering::Relaxed);
    }

    pub fn set_dsp_bypass(&self, bypass: bool) {
        self.dsp_bypass.store(bypass, Ordering::Relaxed);
    }

    pub fn load(&self) -> KaraokeSettings {
        KaraokeSettings {
            enabled: self.enabled.load(Ordering::Relaxed),
            method: KaraokeMethod::from_u8(self.method.load(Ordering::Relaxed)),
            fallback_dsp: KaraokeDspFallback::from_u8(self.fallback_dsp.load(Ordering::Relaxed)),
            vocal_reduction: f32::from_bits(self.vocal_reduction.load(Ordering::Relaxed)),
            low_cut_hz: f32::from_bits(self.low_cut_hz.load(Ordering::Relaxed)),
            high_cut_hz: f32::from_bits(self.high_cut_hz.load(Ordering::Relaxed)),
            side_boost: f32::from_bits(self.side_boost.load(Ordering::Relaxed)),
            spectral_aggressiveness: f32::from_bits(
                self.spectral_aggressiveness.load(Ordering::Relaxed),
            ),
            spectral_pan_tolerance: f32::from_bits(
                self.spectral_pan_tolerance.load(Ordering::Relaxed),
            ),
            ytm_max_duration_diff_secs: self.ytm_max_duration_diff_secs.load(Ordering::Relaxed),
            ai_preview_dsp: self.ai_preview_dsp.load(Ordering::Relaxed),
        }
    }

    pub fn effective_dsp_method(&self, cfg: &KaraokeSettings) -> Option<KaraokeMethod> {
        if !cfg.enabled || self.dsp_bypass.load(Ordering::Relaxed) {
            return None;
        }
        Some(match cfg.method {
            KaraokeMethod::HardPhaseCancel => KaraokeMethod::HardPhaseCancel,
            KaraokeMethod::SpectralCenter => KaraokeMethod::SpectralCenter,
            KaraokeMethod::YtmInstrumental | KaraokeMethod::AiStemSeparation => {
                cfg.fallback_dsp.to_method()
            }
        })
    }
}

#[derive(Clone, Copy, Default)]
struct Biquad {
    b0: f32,
    b1: f32,
    b2: f32,
    a1: f32,
    a2: f32,
    z1: f32,
    z2: f32,
}

impl Biquad {
    fn lowpass(cutoff_hz: f32, sample_rate: f32) -> Self {
        let mut s = Self::default();
        s.set_lowpass(cutoff_hz, sample_rate);
        s
    }

    fn highpass(cutoff_hz: f32, sample_rate: f32) -> Self {
        let mut s = Self::default();
        s.set_highpass(cutoff_hz, sample_rate);
        s
    }

    fn set_lowpass(&mut self, cutoff_hz: f32, sample_rate: f32) {
        let sr = sample_rate.max(8000.0);
        let fc = cutoff_hz.clamp(20.0, sr * 0.45);
        let w0 = TAU * fc / sr;
        let cos_w0 = w0.cos();
        let alpha = w0.sin() / (2.0 * FRAC_1_SQRT_2);
        let a0 = 1.0 + alpha;
        self.b0 = ((1.0 - cos_w0) * 0.5) / a0;
        self.b1 = (1.0 - cos_w0) / a0;
        self.b2 = self.b0;
        self.a1 = (-2.0 * cos_w0) / a0;
        self.a2 = (1.0 - alpha) / a0;
    }

    fn set_highpass(&mut self, cutoff_hz: f32, sample_rate: f32) {
        let sr = sample_rate.max(8000.0);
        let fc = cutoff_hz.clamp(20.0, sr * 0.45);
        let w0 = TAU * fc / sr;
        let cos_w0 = w0.cos();
        let alpha = w0.sin() / (2.0 * FRAC_1_SQRT_2);
        let a0 = 1.0 + alpha;
        self.b0 = ((1.0 + cos_w0) * 0.5) / a0;
        self.b1 = -(1.0 + cos_w0) / a0;
        self.b2 = self.b0;
        self.a1 = (-2.0 * cos_w0) / a0;
        self.a2 = (1.0 - alpha) / a0;
    }

    #[inline]
    fn process(&mut self, x: f32) -> f32 {
        let y = self.b0 * x + self.z1;
        self.z1 = self.b1 * x - self.a1 * y + self.z2;
        self.z2 = self.b2 * x - self.a2 * y;
        y
    }

    fn reset(&mut self) {
        self.z1 = 0.0;
        self.z2 = 0.0;
    }
}

#[derive(Clone, Copy, Default)]
struct Lr4Filter {
    s1: Biquad,
    s2: Biquad,
    is_highpass: bool,
}

impl Lr4Filter {
    fn lowpass(cutoff_hz: f32, sample_rate: f32) -> Self {
        Self {
            s1: Biquad::lowpass(cutoff_hz, sample_rate),
            s2: Biquad::lowpass(cutoff_hz, sample_rate),
            is_highpass: false,
        }
    }

    fn highpass(cutoff_hz: f32, sample_rate: f32) -> Self {
        Self {
            s1: Biquad::highpass(cutoff_hz, sample_rate),
            s2: Biquad::highpass(cutoff_hz, sample_rate),
            is_highpass: true,
        }
    }

    fn set_cutoff(&mut self, cutoff_hz: f32, sample_rate: f32) {
        if self.is_highpass {
            self.s1.set_highpass(cutoff_hz, sample_rate);
            self.s2.set_highpass(cutoff_hz, sample_rate);
        } else {
            self.s1.set_lowpass(cutoff_hz, sample_rate);
            self.s2.set_lowpass(cutoff_hz, sample_rate);
        }
    }

    #[inline]
    fn process(&mut self, x: f32) -> f32 {
        self.s2.process(self.s1.process(x))
    }

    fn reset(&mut self) {
        self.s1.reset();
        self.s2.reset();
    }
}

const SPECTRAL_FFT_SIZE: usize = 2048;
const SPECTRAL_HOP_SIZE: usize = 512;

struct SpectralCenterProcessor {
    fft: Arc<dyn Fft<f32>>,
    ifft: Arc<dyn Fft<f32>>,
    window: Vec<f32>,
    in_l: [f32; SPECTRAL_FFT_SIZE],
    in_r: [f32; SPECTRAL_FFT_SIZE],
    hop_fill: usize,
    ola_l: [f32; SPECTRAL_FFT_SIZE],
    ola_r: [f32; SPECTRAL_FFT_SIZE],
    buf_l: Vec<Complex<f32>>,
    buf_r: Vec<Complex<f32>>,
    ready: VecDeque<(f32, f32)>,
}

impl SpectralCenterProcessor {
    fn new() -> Self {
        let mut planner = FftPlanner::<f32>::new();
        let fft = planner.plan_fft_forward(SPECTRAL_FFT_SIZE);
        let ifft = planner.plan_fft_inverse(SPECTRAL_FFT_SIZE);
        let window: Vec<f32> = (0..SPECTRAL_FFT_SIZE)
            .map(|i| 0.5 * (1.0 - (TAU * i as f32 / SPECTRAL_FFT_SIZE as f32).cos()))
            .collect();
        Self {
            fft,
            ifft,
            window,
            in_l: [0.0; SPECTRAL_FFT_SIZE],
            in_r: [0.0; SPECTRAL_FFT_SIZE],
            hop_fill: 0,
            ola_l: [0.0; SPECTRAL_FFT_SIZE],
            ola_r: [0.0; SPECTRAL_FFT_SIZE],
            buf_l: vec![Complex::new(0.0, 0.0); SPECTRAL_FFT_SIZE],
            buf_r: vec![Complex::new(0.0, 0.0); SPECTRAL_FFT_SIZE],
            ready: VecDeque::with_capacity(SPECTRAL_HOP_SIZE * 2),
        }
    }

    fn reset(&mut self) {
        self.in_l.fill(0.0);
        self.in_r.fill(0.0);
        self.hop_fill = 0;
        self.ola_l.fill(0.0);
        self.ola_r.fill(0.0);
        self.ready.clear();
    }

    fn process_frame(
        &mut self,
        l: f32,
        r: f32,
        sr: f32,
        cfg: &KaraokeSettings,
    ) -> (f32, f32) {
        let insert_idx = (SPECTRAL_FFT_SIZE - SPECTRAL_HOP_SIZE) + self.hop_fill;
        self.in_l[insert_idx] = l;
        self.in_r[insert_idx] = r;
        self.hop_fill += 1;

        if self.hop_fill >= SPECTRAL_HOP_SIZE {
            self.hop_fill = 0;
            self.process_hop(sr, cfg);
            self.in_l.copy_within(SPECTRAL_HOP_SIZE.., 0);
            self.in_r.copy_within(SPECTRAL_HOP_SIZE.., 0);
            self.in_l[(SPECTRAL_FFT_SIZE - SPECTRAL_HOP_SIZE)..].fill(0.0);
            self.in_r[(SPECTRAL_FFT_SIZE - SPECTRAL_HOP_SIZE)..].fill(0.0);
        }

        self.ready.pop_front().unwrap_or((0.0, 0.0))
    }

    fn process_hop(&mut self, sr: f32, cfg: &KaraokeSettings) {
        for i in 0..SPECTRAL_FFT_SIZE {
            let w = self.window[i];
            self.buf_l[i] = Complex::new(self.in_l[i] * w, 0.0);
            self.buf_r[i] = Complex::new(self.in_r[i] * w, 0.0);
        }
        self.fft.process(&mut self.buf_l);
        self.fft.process(&mut self.buf_r);

        let nyquist = SPECTRAL_FFT_SIZE / 2;
        let hz_per_bin = sr / SPECTRAL_FFT_SIZE as f32;
        let tol = cfg.spectral_pan_tolerance.clamp(0.0, 0.5);
        let aggr_inv = 1.0 / cfg.spectral_aggressiveness.clamp(0.5, 4.0);
        let red = cfg.vocal_reduction.clamp(0.0, 1.0);

        for k in 0..=nyquist {
            let freq = k as f32 * hz_per_bin;
            let lk = self.buf_l[k];
            let rk = self.buf_r[k];

            let (out_lk, out_rk) = if freq < cfg.low_cut_hz {
                (lk, rk)
            } else if freq <= cfg.high_cut_hz {
                let mag_l = lk.norm();
                let mag_r = rk.norm();
                let denom = mag_l * mag_r + 1e-12;
                let cos_phi = ((lk.re * rk.re + lk.im * rk.im) / denom).clamp(0.0, 1.0);
                let pan_center = 1.0 - (mag_l - mag_r).abs() / (mag_l + mag_r + 1e-12);
                let pan_floor = (1.0 - tol - 0.15).max(0.0);
                let pan_weight = ((pan_center - pan_floor) / (1.0 - pan_floor + 1e-6)).clamp(0.0, 1.0);
                let vocal_prob = (cos_phi * pan_weight).powf(aggr_inv).clamp(0.0, 1.0);

                let mid_k = (lk + rk) * 0.5;
                let side_k = (lk - rk) * 0.5;
                let out_mid = mid_k * (1.0 - red * vocal_prob);
                let reverb_damp = 1.0 - 0.35 * red * vocal_prob * vocal_prob * vocal_prob;
                let out_side = side_k * (cfg.side_boost * reverb_damp);
                (out_mid + out_side, out_mid - out_side)
            } else {
                let mid_k = (lk + rk) * 0.5;
                let side_k = (lk - rk) * 0.5;
                let out_mid = mid_k * (1.0 - red * 0.75);
                let out_side = side_k * cfg.side_boost;
                (out_mid + out_side, out_mid - out_side)
            };

            self.buf_l[k] = out_lk;
            self.buf_r[k] = out_rk;
            if k > 0 && k < nyquist {
                self.buf_l[SPECTRAL_FFT_SIZE - k] = out_lk.conj();
                self.buf_r[SPECTRAL_FFT_SIZE - k] = out_rk.conj();
            }
        }

        self.ifft.process(&mut self.buf_l);
        self.ifft.process(&mut self.buf_r);

        let norm = 1.0 / (1.5 * SPECTRAL_FFT_SIZE as f32);
        for i in 0..SPECTRAL_FFT_SIZE {
            let w = self.window[i] * norm;
            self.ola_l[i] += self.buf_l[i].re * w;
            self.ola_r[i] += self.buf_r[i].re * w;
        }

        for i in 0..SPECTRAL_HOP_SIZE {
            self.ready.push_back((
                self.ola_l[i].clamp(-1.0, 1.0),
                self.ola_r[i].clamp(-1.0, 1.0),
            ));
        }

        self.ola_l.copy_within(SPECTRAL_HOP_SIZE.., 0);
        self.ola_r.copy_within(SPECTRAL_HOP_SIZE.., 0);
        self.ola_l[(SPECTRAL_FFT_SIZE - SPECTRAL_HOP_SIZE)..].fill(0.0);
        self.ola_r[(SPECTRAL_FFT_SIZE - SPECTRAL_HOP_SIZE)..].fill(0.0);
    }
}

struct KaraokeSource<S> {
    inner: S,
    params: Arc<KaraokeDspParams>,
    lr_low_lp: Lr4Filter,
    lr_low_hp: Lr4Filter,
    lr_high_lp: Lr4Filter,
    lr_high_hp: Lr4Filter,
    cached_sr: f32,
    cached_low_hz: f32,
    cached_high_hz: f32,
    ema_l: f32,
    ema_r: f32,
    spectral: SpectralCenterProcessor,
    last_method: Option<KaraokeMethod>,
    pending_right: Option<f32>,
}

impl<S: Source<Item = f32>> KaraokeSource<S> {
    fn new(inner: S, params: Arc<KaraokeDspParams>) -> Self {
        let sr = (inner.sample_rate().get() as f32).max(8000.0);
        let cfg = params.load();
        Self {
            inner,
            params,
            lr_low_lp: Lr4Filter::lowpass(cfg.low_cut_hz, sr),
            lr_low_hp: Lr4Filter::highpass(cfg.low_cut_hz, sr),
            lr_high_lp: Lr4Filter::lowpass(cfg.high_cut_hz, sr),
            lr_high_hp: Lr4Filter::highpass(cfg.high_cut_hz, sr),
            cached_sr: sr,
            cached_low_hz: cfg.low_cut_hz,
            cached_high_hz: cfg.high_cut_hz,
            ema_l: 0.0,
            ema_r: 0.0,
            spectral: SpectralCenterProcessor::new(),
            last_method: None,
            pending_right: None,
        }
    }

    fn reset_dsp_state(&mut self) {
        self.lr_low_lp.reset();
        self.lr_low_hp.reset();
        self.lr_high_lp.reset();
        self.lr_high_hp.reset();
        self.ema_l = 0.0;
        self.ema_r = 0.0;
        self.spectral.reset();
    }
}

impl<S: Source<Item = f32>> Iterator for KaraokeSource<S> {
    type Item = f32;

    fn next(&mut self) -> Option<f32> {
        if let Some(r) = self.pending_right.take() {
            return Some(r);
        }
        if self.inner.channels().get() != 2 {
            return self.inner.next();
        }
        let l = self.inner.next()?;
        let r = match self.inner.next() {
            Some(v) => v,
            None => return Some(l),
        };

        let cfg = self.params.load();
        let active_method = self.params.effective_dsp_method(&cfg);
        if active_method != self.last_method {
            self.reset_dsp_state();
            self.last_method = active_method;
        }

        let Some(method) = active_method else {
            self.pending_right = Some(r);
            return Some(l);
        };

        let sr = (self.inner.sample_rate().get() as f32).max(8000.0);
        let (out_l, out_r) = match method {
            KaraokeMethod::HardPhaseCancel => {
                if (sr - self.cached_sr).abs() > 1.0
                    || (cfg.low_cut_hz - self.cached_low_hz).abs() > 0.5
                    || (cfg.high_cut_hz - self.cached_high_hz).abs() > 0.5
                {
                    self.lr_low_lp.set_cutoff(cfg.low_cut_hz, sr);
                    self.lr_low_hp.set_cutoff(cfg.low_cut_hz, sr);
                    self.lr_high_lp.set_cutoff(cfg.high_cut_hz, sr);
                    self.lr_high_hp.set_cutoff(cfg.high_cut_hz, sr);
                    self.cached_sr = sr;
                    self.cached_low_hz = cfg.low_cut_hz;
                    self.cached_high_hz = cfg.high_cut_hz;
                }

                let ema_alpha = 1.0 / (sr * 0.25);
                self.ema_l += ema_alpha * (l.abs() - self.ema_l);
                self.ema_r += ema_alpha * (r.abs() - self.ema_r);
                let (g_l, g_r) = if self.ema_l > 1e-4 && self.ema_r > 1e-4 {
                    let ratio = (self.ema_l / self.ema_r).clamp(0.75, 1.33);
                    let root = ratio.sqrt();
                    (1.0 / root, root)
                } else {
                    (1.0, 1.0)
                };

                let lb = l * g_l;
                let rb = r * g_r;
                let mid = 0.5 * (lb + rb);
                let side = 0.5 * (lb - rb);

                let mid_bass = self.lr_low_lp.process(mid);
                let above_bass = self.lr_low_hp.process(mid);
                let mid_vocal = self.lr_high_lp.process(above_bass);
                let mid_high = self.lr_high_hp.process(above_bass);

                let new_mid = mid_bass
                    + mid_vocal * (1.0 - cfg.vocal_reduction)
                    + mid_high * (1.0 - cfg.vocal_reduction * 0.90);

                let side_scaled = side * cfg.side_boost;
                (
                    (new_mid + side_scaled).clamp(-1.0, 1.0),
                    (new_mid - side_scaled).clamp(-1.0, 1.0),
                )
            }
            KaraokeMethod::SpectralCenter => self.spectral.process_frame(l, r, sr, &cfg),
            KaraokeMethod::YtmInstrumental | KaraokeMethod::AiStemSeparation => (l, r),
        };

        self.pending_right = Some(out_r);
        Some(out_l)
    }
}

impl<S: Source<Item = f32>> Source for KaraokeSource<S> {
    fn current_span_len(&self) -> Option<usize> {
        self.inner.current_span_len()
    }

    fn channels(&self) -> rodio::ChannelCount {
        self.inner.channels()
    }

    fn sample_rate(&self) -> rodio::SampleRate {
        self.inner.sample_rate()
    }

    fn total_duration(&self) -> Option<Duration> {
        self.inner.total_duration()
    }

    fn try_seek(&mut self, pos: Duration) -> Result<(), rodio::source::SeekError> {
        self.reset_dsp_state();
        self.pending_right = None;
        self.inner.try_seek(pos)
    }
}

struct AudioLevelSource<S> {
    inner: S,
    level_bits: Arc<AtomicU32>,
    sq_sum: f32,
    peak: f32,
    count: u32,
}

impl<S> AudioLevelSource<S> {
    fn new(inner: S, level_bits: Arc<AtomicU32>) -> Self {
        Self {
            inner,
            level_bits,
            sq_sum: 0.0,
            peak: 0.0,
            count: 0,
        }
    }
}

impl<S: Iterator<Item = f32>> Iterator for AudioLevelSource<S> {
    type Item = f32;

    fn next(&mut self) -> Option<f32> {
        let sample = self.inner.next()?;
        let abs = sample.abs();
        self.sq_sum += sample * sample;
        if abs > self.peak {
            self.peak = abs;
        }
        self.count += 1;
        if self.count >= 1024 {
            let rms = (self.sq_sum / self.count as f32).sqrt();
            let energy = (rms * 1.85 + self.peak * 0.45).clamp(0.0, 1.0);
            self.level_bits.store(energy.to_bits(), Ordering::Relaxed);
            self.sq_sum = 0.0;
            self.peak *= 0.4;
            self.count = 0;
        }
        Some(sample)
    }
}

impl<S: Source<Item = f32>> Source for AudioLevelSource<S> {
    fn current_span_len(&self) -> Option<usize> {
        self.inner.current_span_len()
    }

    fn channels(&self) -> rodio::ChannelCount {
        self.inner.channels()
    }

    fn sample_rate(&self) -> rodio::SampleRate {
        self.inner.sample_rate()
    }

    fn total_duration(&self) -> Option<Duration> {
        self.inner.total_duration()
    }

    fn try_seek(&mut self, pos: Duration) -> Result<(), rodio::source::SeekError> {
        self.inner.try_seek(pos)
    }
}

pub struct EqDspParams {
    version: AtomicU64,
    settings: Mutex<EqSettings>,
}

impl EqDspParams {
    pub fn new(settings: EqSettings) -> Self {
        Self {
            version: AtomicU64::new(1),
            settings: Mutex::new(settings.clamped()),
        }
    }

    pub fn update(&self, settings: EqSettings) {
        *self.settings.lock() = settings.clamped();
        self.version.fetch_add(1, Ordering::Release);
    }

    fn snapshot(&self) -> (u64, EqSettings) {
        let v = self.version.load(Ordering::Acquire);
        let s = self.settings.lock().clone();
        (v, s)
    }
}

#[derive(Clone, Copy, Default)]
struct EqBiquadCoeffs {
    active: bool,
    b0: f32,
    b1: f32,
    b2: f32,
    a1: f32,
    a2: f32,
}

impl EqBiquadCoeffs {
    fn design(band_idx: usize, freq_hz: f32, gain_db: f32, sample_rate: u32) -> Self {
        if gain_db.abs() < 0.05 || sample_rate == 0 {
            return Self::default();
        }
        let sr = sample_rate as f32;
        let w0 = TAU * freq_hz / sr;
        if w0 <= 0.0 || w0 >= std::f32::consts::PI - 0.02 {
            return Self::default();
        }
        let a_lin = 10.0f32.powf(gain_db.clamp(-12.0, 12.0) / 40.0);
        let cos_w0 = w0.cos();
        let sin_w0 = w0.sin();

        let (b0, b1, b2, a0, a1, a2) = if band_idx == 0 {
            let alpha = sin_w0 * FRAC_1_SQRT_2;
            let two_sqrt_a_alpha = 2.0 * a_lin.sqrt() * alpha;
            (
                a_lin * ((a_lin + 1.0) - (a_lin - 1.0) * cos_w0 + two_sqrt_a_alpha),
                2.0 * a_lin * ((a_lin - 1.0) - (a_lin + 1.0) * cos_w0),
                a_lin * ((a_lin + 1.0) - (a_lin - 1.0) * cos_w0 - two_sqrt_a_alpha),
                (a_lin + 1.0) + (a_lin - 1.0) * cos_w0 + two_sqrt_a_alpha,
                -2.0 * ((a_lin - 1.0) + (a_lin + 1.0) * cos_w0),
                (a_lin + 1.0) + (a_lin - 1.0) * cos_w0 - two_sqrt_a_alpha,
            )
        } else if band_idx + 1 == EQ_BAND_FREQS.len() {
            let alpha = sin_w0 * FRAC_1_SQRT_2;
            let two_sqrt_a_alpha = 2.0 * a_lin.sqrt() * alpha;
            (
                a_lin * ((a_lin + 1.0) + (a_lin - 1.0) * cos_w0 + two_sqrt_a_alpha),
                -2.0 * a_lin * ((a_lin - 1.0) + (a_lin + 1.0) * cos_w0),
                a_lin * ((a_lin + 1.0) + (a_lin - 1.0) * cos_w0 - two_sqrt_a_alpha),
                (a_lin + 1.0) - (a_lin - 1.0) * cos_w0 + two_sqrt_a_alpha,
                2.0 * ((a_lin - 1.0) - (a_lin + 1.0) * cos_w0),
                (a_lin + 1.0) - (a_lin - 1.0) * cos_w0 - two_sqrt_a_alpha,
            )
        } else {
            let q = 1.41f32;
            let alpha = sin_w0 / (2.0 * q);
            (
                1.0 + alpha * a_lin,
                -2.0 * cos_w0,
                1.0 - alpha * a_lin,
                1.0 + alpha / a_lin,
                -2.0 * cos_w0,
                1.0 - alpha / a_lin,
            )
        };

        if a0.abs() < 1e-8 {
            return Self::default();
        }
        Self {
            active: true,
            b0: b0 / a0,
            b1: b1 / a0,
            b2: b2 / a0,
            a1: a1 / a0,
            a2: a2 / a0,
        }
    }

    #[inline]
    fn process(&self, z: &mut [f32; 2], x: f32) -> f32 {
        if !self.active {
            return x;
        }
        let y = self.b0 * x + z[0];
        z[0] = self.b1 * x - self.a1 * y + z[1];
        z[1] = self.b2 * x - self.a2 * y;
        y
    }
}

pub struct EqSource<S> {
    inner: S,
    params: Arc<EqDspParams>,
    last_version: u64,
    sample_rate: u32,
    channels: usize,
    channel_idx: usize,
    enabled: bool,
    coeffs: [EqBiquadCoeffs; 10],
    states: Vec<[[f32; 2]; 10]>,
}

impl<S: Source<Item = f32>> EqSource<S> {
    pub fn new(inner: S, params: Arc<EqDspParams>) -> Self {
        let channels = (inner.channels().get() as usize).clamp(1, 8);
        let sample_rate = inner.sample_rate().get().max(8000);
        let mut me = Self {
            inner,
            params,
            last_version: 0,
            sample_rate,
            channels,
            channel_idx: 0,
            enabled: false,
            coeffs: [EqBiquadCoeffs::default(); 10],
            states: vec![[[0.0; 2]; 10]; channels],
        };
        me.sync_coeffs(sample_rate, true);
        me
    }

    fn sync_coeffs(&mut self, sr: u32, force: bool) {
        let ver = self.params.version.load(Ordering::Relaxed);
        if !force && ver == self.last_version && sr == self.sample_rate {
            return;
        }
        let (snap_ver, cfg) = self.params.snapshot();
        self.last_version = snap_ver;
        self.sample_rate = sr;
        self.enabled = cfg.enabled;
        let intensity = cfg.intensity.clamp(0.0, 1.5);
        for i in 0..EQ_BAND_FREQS.len() {
            let scaled_gain = (cfg.bands_db[i] * intensity).clamp(-12.0, 12.0);
            self.coeffs[i] = EqBiquadCoeffs::design(i, EQ_BAND_FREQS[i], scaled_gain, sr);
        }
    }
}

impl<S: Source<Item = f32>> Iterator for EqSource<S> {
    type Item = f32;

    fn next(&mut self) -> Option<Self::Item> {
        let sample = self.inner.next()?;
        let ch = self.channel_idx;
        if ch == 0 {
            let sr = self.inner.sample_rate().get().max(8000);
            self.sync_coeffs(sr, false);
        }
        self.channel_idx = (ch + 1) % self.channels;
        if !self.enabled {
            return Some(sample);
        }
        let ch_states = &mut self.states[ch];
        let mut x = sample;
        for (band, coeffs) in self.coeffs.iter().enumerate() {
            x = coeffs.process(&mut ch_states[band], x);
        }
        Some(x.clamp(-1.0, 1.0))
    }
}

impl<S: Source<Item = f32>> Source for EqSource<S> {
    fn current_span_len(&self) -> Option<usize> {
        self.inner.current_span_len()
    }

    fn channels(&self) -> rodio::ChannelCount {
        self.inner.channels()
    }

    fn sample_rate(&self) -> rodio::SampleRate {
        self.inner.sample_rate()
    }

    fn total_duration(&self) -> Option<Duration> {
        self.inner.total_duration()
    }

    fn try_seek(&mut self, pos: Duration) -> Result<(), rodio::source::SeekError> {
        for ch in &mut self.states {
            for z in ch {
                *z = [0.0, 0.0];
            }
        }
        self.channel_idx = 0;
        self.inner.try_seek(pos)
    }
}

struct ActivePlayback {
    track_id: String,
    duration_ms: u64,
    is_paused: bool,
    crossfade_triggered: bool,
}

struct FadeOutPlayer {
    player: Player,
    started_at: Instant,
    duration: Duration,
    start_volume: f32,
}

struct FadeInState {
    started_at: Instant,
    duration: Duration,
}

fn crossfade_duration(intensity: f32) -> Duration {
    let clamped = intensity.clamp(0.10, 1.00);
    Duration::from_millis((1000.0 + clamped * 11_000.0) as u64)
}

fn run_audio_worker(
    rx: Receiver<AudioCommand>,
    cmd_tx: Sender<AudioCommand>,
    runtime: Arc<Runtime>,
    event_tx: UnboundedSender<AudioEvent>,
    level_bits: Arc<AtomicU32>,
    karaoke_params: Arc<KaraokeDspParams>,
    eq_params: Arc<EqDspParams>,
) {
    let mut device_sink: Option<AudioSinkBackend> = None;
    let mut player: Option<Player> = None;
    let mut active: Option<ActivePlayback> = None;
    let mut fading_out: Option<FadeOutPlayer> = None;
    let mut fade_in: Option<FadeInState> = None;
    let mut volume: f32 = 0.85;
    let mut focus_duck_gain: f32 = 1.0;
    let mut desired_output_device_id: i32 = 0;
    let mut crossfade_enabled = false;
    let mut crossfade_intensity: f32 = 0.50;
    let mut stream_gen: u64 = 0;
    let mut pending_stream_cancel: Option<Arc<AtomicBool>> = None;
    let mut active_stream_cancel: Option<Arc<AtomicBool>> = None;
    let mut pending_file_track: Option<(u64, String)> = None;
    let mut pending_file_paused = false;
    let mut pending_file_seek: Option<Duration> = None;

    loop {
        let timeout = if fading_out.is_some() || fade_in.is_some() {
            Duration::from_millis(45)
        } else {
            match &active {
                Some(state) if !state.is_paused => Duration::from_millis(33),
                _ => Duration::from_secs(60),
            }
        };

        let first_cmd = match rx.recv_timeout(timeout) {
            Ok(cmd) => Some(cmd),
            Err(RecvTimeoutError::Timeout) => None,
            Err(RecvTimeoutError::Disconnected) => break,
        };

        let mut batch: Vec<AudioCommand> = Vec::new();
        if let Some(cmd) = first_cmd {
            batch.push(cmd);
            while let Ok(next_cmd) = rx.try_recv() {
                batch.push(next_cmd);
            }
        }
        let last_superseding_idx = batch.iter().rposition(|c| {
            matches!(
                c,
                AudioCommand::Shutdown
                    | AudioCommand::Stop
                    | AudioCommand::PlayUrl { .. }
                    | AudioCommand::PlayUrlAt { .. }
                    | AudioCommand::PlayFile { .. }
                    | AudioCommand::PlayFileAt { .. }
            )
        });

        let mut shutdown_now = false;
        for (idx, cmd) in batch.into_iter().enumerate() {
            let is_play = matches!(
                cmd,
                AudioCommand::PlayUrl { .. }
                    | AudioCommand::PlayUrlAt { .. }
                    | AudioCommand::PlayFile { .. }
                    | AudioCommand::PlayFileAt { .. }
            );
            if is_play && last_superseding_idx.is_some_and(|last| idx < last) {
                continue;
            }
            match cmd {
                AudioCommand::Shutdown => {
                    stream_gen = stream_gen.wrapping_add(1);
                    if let Some(flag) = pending_stream_cancel.take() {
                        flag.store(true, Ordering::Release);
                    }
                    if let Some(flag) = active_stream_cancel.take() {
                        flag.store(true, Ordering::Release);
                    }
                    if let Some(p) = player.take() {
                        p.stop();
                    }
                    if let Some(fo) = fading_out.take() {
                        fo.player.stop();
                    }
                    fade_in = None;
                    active = None;
                    if let Some(sink) = &device_sink {
                        sink.set_active(false);
                    }
                    shutdown_now = true;
                    break;
                }
                AudioCommand::SetVolume(v) => {
                    volume = v.clamp(0.0, 1.0);
                    if let Some(p) = &player
                        && fade_in.is_none()
                    {
                        p.set_volume(volume * focus_duck_gain);
                    }
                }
                AudioCommand::SetFocusDuckGain(g) => {
                    focus_duck_gain = g.clamp(0.0, 1.0);
                    if let Some(p) = &player
                        && fade_in.is_none()
                    {
                        p.set_volume(volume * focus_duck_gain);
                    }
                }
                AudioCommand::SetOutputDevice(dev_id) => {
                    desired_output_device_id = dev_id;
                    if let Some(sink) = &device_sink {
                        sink.set_output_device(dev_id);
                    }
                }
                AudioCommand::SetCrossfade { enabled, intensity } => {
                    crossfade_enabled = enabled;
                    crossfade_intensity = intensity.clamp(0.10, 1.00);
                }
                AudioCommand::Pause => {
                    if let (Some(p), Some(state)) = (&player, &mut active) {
                        p.pause();
                        state.is_paused = true;
                        if let Some(fo) = fading_out.take() {
                            fo.player.stop();
                        }
                        if let Some(sink) = &device_sink {
                            sink.set_active(false);
                        }
                        level_bits.store(0.0f32.to_bits(), Ordering::Relaxed);
                        let _ = event_tx.send(AudioEvent::Paused {
                            track_id: state.track_id.clone(),
                        });
                    } else if let Some((_, ref tid)) = pending_file_track {
                        pending_file_paused = true;
                        let _ = event_tx.send(AudioEvent::Paused {
                            track_id: tid.clone(),
                        });
                    } else if let Some(flag) = pending_stream_cancel.take() {
                        stream_gen = stream_gen.wrapping_add(1);
                        flag.store(true, Ordering::Release);
                        if let Some(sink) = &device_sink {
                            sink.set_active(false);
                        }
                        let _ = event_tx.send(AudioEvent::Paused {
                            track_id: String::new(),
                        });
                    }
                }
                AudioCommand::Resume => {
                    if let (Some(p), Some(state)) = (&player, &mut active) {
                        p.play();
                        state.is_paused = false;
                        if let Some(sink) = &device_sink {
                            sink.set_active(true);
                        }
                        let _ = event_tx.send(AudioEvent::Playing {
                            track_id: state.track_id.clone(),
                        });
                    } else if pending_file_track.is_some() {
                        pending_file_paused = false;
                    }
                }
                AudioCommand::TogglePlayPause => {
                    if let (Some(p), Some(state)) = (&player, &mut active) {
                        if state.is_paused {
                            p.play();
                            state.is_paused = false;
                            if let Some(sink) = &device_sink {
                                sink.set_active(true);
                            }
                            let _ = event_tx.send(AudioEvent::Playing {
                                track_id: state.track_id.clone(),
                            });
                        } else {
                            p.pause();
                            state.is_paused = true;
                            if let Some(fo) = fading_out.take() {
                                fo.player.stop();
                            }
                            if let Some(sink) = &device_sink {
                                sink.set_active(false);
                            }
                            level_bits.store(0.0f32.to_bits(), Ordering::Relaxed);
                            let _ = event_tx.send(AudioEvent::Paused {
                                track_id: state.track_id.clone(),
                            });
                        }
                    } else if let Some(flag) = pending_stream_cancel.take() {
                        stream_gen = stream_gen.wrapping_add(1);
                        flag.store(true, Ordering::Release);
                        if let Some(sink) = &device_sink {
                            sink.set_active(false);
                        }
                        let _ = event_tx.send(AudioEvent::Paused {
                            track_id: String::new(),
                        });
                    }
                }
                AudioCommand::Seek(pos) => {
                    if let (Some(p), Some(state)) = (&player, &mut active) {
                        let restore_active = !state.is_paused || fading_out.is_some();
                        if let Err(err) =
                            safe_try_seek(p, pos, device_sink.as_ref(), restore_active)
                        {
                            let msg = AudioError::Seek(err.to_string()).to_string();
                            tracing::error!("{msg}");
                            let _ = event_tx.send(AudioEvent::Error(msg));
                        } else {
                            let pos_ms = pos.as_millis() as u64;
                            let cf_ms = crossfade_duration(crossfade_intensity).as_millis() as u64;
                            if state.duration_ms.saturating_sub(pos_ms) > cf_ms + 500 {
                                state.crossfade_triggered = false;
                            }
                            let _ = event_tx.send(AudioEvent::Progress {
                                track_id: state.track_id.clone(),
                                position_ms: pos_ms,
                                duration_ms: state.duration_ms,
                            });
                        }
                    } else if pending_file_track.is_some() {
                        pending_file_seek = Some(pos);
                    }
                }
                AudioCommand::Stop => {
                    stream_gen = stream_gen.wrapping_add(1);
                    pending_file_track = None;
                    pending_file_paused = false;
                    pending_file_seek = None;
                    if let Some(flag) = pending_stream_cancel.take() {
                        flag.store(true, Ordering::Release);
                    }
                    if let Some(flag) = active_stream_cancel.take() {
                        flag.store(true, Ordering::Release);
                    }
                    if let Some(p) = player.take() {
                        p.stop();
                    }
                    if let Some(fo) = fading_out.take() {
                        fo.player.stop();
                    }
                    fade_in = None;
                    active = None;
                    if let Some(sink) = &device_sink {
                        sink.flush();
                        sink.set_active(false);
                    }
                    level_bits.store(0.0f32.to_bits(), Ordering::Relaxed);
                }
                AudioCommand::PlayUrl {
                    track_id,
                    url,
                    user_agent,
                    content_length,
                    format_hint,
                    duration_secs,
                    crossfade_in,
                } => {
                    stream_gen = stream_gen.wrapping_add(1);
                    pending_file_track = None;
                    pending_file_paused = false;
                    pending_file_seek = None;
                    let generation = stream_gen;
                    if let Some(flag) = pending_stream_cancel.take() {
                        flag.store(true, Ordering::Release);
                    }
                    let will_crossfade = crossfade_enabled
                        && crossfade_in
                        && player.is_some()
                        && active.as_ref().is_some_and(|a| !a.is_paused);
                    if !will_crossfade {
                        if let Some(flag) = active_stream_cancel.take() {
                            flag.store(true, Ordering::Release);
                        }
                        if let Some(p) = player.take() {
                            p.stop();
                        }
                        if let Some(fo) = fading_out.take() {
                            fo.player.stop();
                        }
                        fade_in = None;
                        active = None;
                        if let Some(sink) = &device_sink {
                            sink.flush();
                            sink.set_active(false);
                        }
                        level_bits.store(0.0f32.to_bits(), Ordering::Relaxed);
                        let _ = event_tx.send(AudioEvent::Buffering {
                            track_id: track_id.clone(),
                        });
                    }
                    let cancel_flag = Arc::new(AtomicBool::new(false));
                    pending_stream_cancel = Some(cancel_flag.clone());
                    let rt_for_open = runtime.clone();
                    let tx_for_open = cmd_tx.clone();
                    let flag_for_open = cancel_flag.clone();
                    runtime.spawn_blocking(move || {
                        let open_res = open_chunked_decoder(
                            rt_for_open,
                            url,
                            user_agent,
                            content_length,
                            format_hint,
                            flag_for_open.clone(),
                        );
                        let _ = tx_for_open.send(AudioCommand::PlayPrepared {
                            generation,
                            track_id,
                            prepared: PreparedChunkedDecoder(open_res),
                            duration_secs,
                            crossfade_in,
                            start_pos: None,
                            start_paused: false,
                            bypass_dsp: Some(false),
                            cancel_flag: flag_for_open,
                        });
                    });
                }
                AudioCommand::PlayUrlAt {
                    track_id,
                    url,
                    user_agent,
                    content_length,
                    format_hint,
                    duration_secs,
                    start_pos,
                    start_paused,
                    bypass_dsp,
                } => {
                    stream_gen = stream_gen.wrapping_add(1);
                    pending_file_track = None;
                    pending_file_paused = false;
                    pending_file_seek = None;
                    let generation = stream_gen;
                    if let Some(flag) = pending_stream_cancel.take() {
                        flag.store(true, Ordering::Release);
                    }
                    if let Some(flag) = active_stream_cancel.take() {
                        flag.store(true, Ordering::Release);
                    }
                    if let Some(p) = player.take() {
                        p.stop();
                    }
                    if let Some(fo) = fading_out.take() {
                        fo.player.stop();
                    }
                    fade_in = None;
                    active = None;
                    if let Some(sink) = &device_sink {
                        sink.flush();
                        sink.set_active(false);
                    }
                    level_bits.store(0.0f32.to_bits(), Ordering::Relaxed);
                    let _ = event_tx.send(AudioEvent::Buffering {
                        track_id: track_id.clone(),
                    });
                    let cancel_flag = Arc::new(AtomicBool::new(false));
                    pending_stream_cancel = Some(cancel_flag.clone());
                    let rt_for_open = runtime.clone();
                    let tx_for_open = cmd_tx.clone();
                    let flag_for_open = cancel_flag.clone();
                    runtime.spawn_blocking(move || {
                        let open_res = open_chunked_decoder(
                            rt_for_open,
                            url,
                            user_agent,
                            content_length,
                            format_hint,
                            flag_for_open.clone(),
                        );
                        let _ = tx_for_open.send(AudioCommand::PlayPrepared {
                            generation,
                            track_id,
                            prepared: PreparedChunkedDecoder(open_res),
                            duration_secs,
                            crossfade_in: false,
                            start_pos: Some(start_pos),
                            start_paused,
                            bypass_dsp: Some(bypass_dsp),
                            cancel_flag: flag_for_open,
                        });
                    });
                }
                AudioCommand::PlayPrepared {
                    generation,
                    track_id,
                    prepared,
                    duration_secs,
                    crossfade_in,
                    start_pos,
                    start_paused,
                    bypass_dsp,
                    cancel_flag,
                } => {
                    if generation != stream_gen || cancel_flag.load(Ordering::Acquire) {
                        continue;
                    }
                    pending_stream_cancel = None;
                    if prepared.0.is_ok() {
                        if let Some(prev_active) = active_stream_cancel.replace(cancel_flag) {
                            prev_active.store(true, Ordering::Release);
                        }
                    } else {
                        cancel_flag.store(true, Ordering::Release);
                    }
                    start_playback_from_result(
                        prepared.0,
                        track_id,
                        duration_secs,
                        crossfade_in,
                        start_pos,
                        start_paused,
                        bypass_dsp,
                        crossfade_enabled,
                        crossfade_intensity,
                        volume * focus_duck_gain,
                        desired_output_device_id,
                        &mut device_sink,
                        &mut player,
                        &mut fading_out,
                        &mut fade_in,
                        &mut active,
                        &level_bits,
                        &karaoke_params,
                        &eq_params,
                        &event_tx,
                    );
                }
                AudioCommand::PlayFile {
                    track_id,
                    path,
                    total_len,
                    format_hint,
                    duration_secs,
                    crossfade_in,
                } => {
                    tracing::info!(
                        "PlayFile starting for {track_id} ({total_len} bytes, hint={format_hint:?})"
                    );
                    stream_gen = stream_gen.wrapping_add(1);
                    let generation = stream_gen;
                    if let Some(flag) = pending_stream_cancel.take() {
                        flag.store(true, Ordering::Release);
                    }
                    let will_crossfade = crossfade_enabled
                        && crossfade_in
                        && player.is_some()
                        && active.as_ref().is_some_and(|a| !a.is_paused);
                    if !will_crossfade {
                        if let Some(flag) = active_stream_cancel.take() {
                            flag.store(true, Ordering::Release);
                        }
                        if let Some(p) = player.take() {
                            p.stop();
                        }
                        if let Some(fo) = fading_out.take() {
                            fo.player.stop();
                        }
                        fade_in = None;
                        active = None;
                        if let Some(sink) = &device_sink {
                            sink.flush();
                            sink.set_active(false);
                        }
                        level_bits.store(0.0f32.to_bits(), Ordering::Relaxed);
                        let _ = event_tx.send(AudioEvent::Buffering {
                            track_id: track_id.clone(),
                        });
                    }
                    let tx_for_open = cmd_tx.clone();
                    let tid_for_open = track_id.clone();
                    pending_file_track = Some((generation, track_id));
                    pending_file_paused = false;
                    pending_file_seek = None;
                    runtime.spawn_blocking(move || {
                        let open_res = open_file_decoder(path, total_len, format_hint);
                        let _ = tx_for_open.send(AudioCommand::PlayFilePrepared {
                            generation,
                            track_id: tid_for_open,
                            prepared: PreparedFileDecoder(open_res),
                            duration_secs,
                            crossfade_in,
                            start_pos: None,
                            start_paused: false,
                            bypass_dsp: Some(false),
                        });
                    });
                }
                AudioCommand::PlayFilePrepared {
                    generation,
                    track_id,
                    prepared,
                    duration_secs,
                    crossfade_in,
                    start_pos,
                    start_paused,
                    bypass_dsp,
                } => {
                    if generation != stream_gen {
                        continue;
                    }
                    let mut eff_start_pos = start_pos;
                    let mut eff_paused = start_paused;
                    if pending_file_track.as_ref().is_some_and(|(g, _)| *g == generation) {
                        if let Some(pos) = pending_file_seek.take() {
                            eff_start_pos = Some(pos);
                        }
                        eff_paused = start_paused || pending_file_paused;
                        pending_file_track = None;
                        pending_file_paused = false;
                    }
                    start_playback_from_result(
                        prepared.0,
                        track_id,
                        duration_secs,
                        crossfade_in,
                        eff_start_pos,
                        eff_paused,
                        bypass_dsp,
                        crossfade_enabled,
                        crossfade_intensity,
                        volume * focus_duck_gain,
                        desired_output_device_id,
                        &mut device_sink,
                        &mut player,
                        &mut fading_out,
                        &mut fade_in,
                        &mut active,
                        &level_bits,
                        &karaoke_params,
                        &eq_params,
                        &event_tx,
                    );
                }
                AudioCommand::PlayFileAt {
                    track_id,
                    path,
                    total_len,
                    format_hint,
                    duration_secs,
                    start_pos,
                    start_paused,
                    bypass_dsp,
                } => {
                    tracing::info!(
                        "PlayFileAt starting for {track_id} ({total_len} bytes, hint={format_hint:?})"
                    );
                    stream_gen = stream_gen.wrapping_add(1);
                    pending_file_track = None;
                    pending_file_paused = false;
                    pending_file_seek = None;
                    let generation = stream_gen;
                    if let Some(flag) = pending_stream_cancel.take() {
                        flag.store(true, Ordering::Release);
                    }
                    if let Some(flag) = active_stream_cancel.take() {
                        flag.store(true, Ordering::Release);
                    }
                    if let Some(p) = player.take() {
                        p.stop();
                    }
                    if let Some(fo) = fading_out.take() {
                        fo.player.stop();
                    }
                    fade_in = None;
                    active = None;
                    if let Some(sink) = &device_sink {
                        sink.flush();
                        sink.set_active(false);
                    }
                    level_bits.store(0.0f32.to_bits(), Ordering::Relaxed);
                    let _ = event_tx.send(AudioEvent::Buffering {
                        track_id: track_id.clone(),
                    });
                    let tx_for_open = cmd_tx.clone();
                    runtime.spawn_blocking(move || {
                        let open_res = open_file_decoder(path, total_len, format_hint);
                        let _ = tx_for_open.send(AudioCommand::PlayFilePrepared {
                            generation,
                            track_id,
                            prepared: PreparedFileDecoder(open_res),
                            duration_secs,
                            crossfade_in: false,
                            start_pos: Some(start_pos),
                            start_paused,
                            bypass_dsp: Some(bypass_dsp),
                        });
                    });
                }
            }
        }
        if shutdown_now {
            break;
        }

        let effective_vol = volume * focus_duck_gain;

        if let (Some(p), Some(fi)) = (&player, &fade_in) {
            let t = (fi.started_at.elapsed().as_secs_f32() / fi.duration.as_secs_f32().max(0.05))
                .clamp(0.0, 1.0);
            let gain = (t * std::f32::consts::FRAC_PI_2).sin();
            p.set_volume(effective_vol * gain);
            if t >= 1.0 {
                p.set_volume(effective_vol);
                fade_in = None;
            }
        }

        if let Some(fo) = &fading_out {
            let t = (fo.started_at.elapsed().as_secs_f32() / fo.duration.as_secs_f32().max(0.05))
                .clamp(0.0, 1.0);
            let gain = (t * std::f32::consts::FRAC_PI_2).cos();
            fo.player.set_volume(fo.start_volume * gain);
            if (t >= 1.0 || fo.player.empty())
                && let Some(done_fo) = fading_out.take()
            {
                done_fo.player.stop();
            }
        }

        if let (Some(p), Some(state)) = (&player, &mut active) {
            if p.empty() {
                let ended_id = state.track_id.clone();
                player = None;
                active = None;
                fade_in = None;
                if let Some(sink) = &device_sink {
                    sink.flush();
                }
                level_bits.store(0.0f32.to_bits(), Ordering::Relaxed);
                let _ = event_tx.send(AudioEvent::TrackEnded { track_id: ended_id });
            } else if !state.is_paused {
                let pos_ms = p.get_pos().as_millis() as u64;
                let cf_ms = crossfade_duration(crossfade_intensity).as_millis() as u64;
                if crossfade_enabled
                    && !state.crossfade_triggered
                    && state.duration_ms > cf_ms.saturating_mul(2)
                    && state.duration_ms.saturating_sub(pos_ms) <= cf_ms
                {
                    state.crossfade_triggered = true;
                    let _ = event_tx.send(AudioEvent::CrossfadeNext {
                        track_id: state.track_id.clone(),
                    });
                }
                let _ = event_tx.send(AudioEvent::Progress {
                    track_id: state.track_id.clone(),
                    position_ms: pos_ms,
                    duration_ms: state.duration_ms,
                });
            }
        }

        let is_actively_playing =
            active.as_ref().is_some_and(|s| !s.is_paused) || fading_out.is_some();
        if let Some(sink) = &device_sink {
            sink.set_active(is_actively_playing);
        }
    }
}

struct ChunkStore {
    file: File,
    temp_path: PathBuf,
    downloaded: Vec<bool>,
    inflight: Vec<bool>,
    total_len: u64,
    url: String,
    user_agent: String,
    client: Client,
    cancelled: Arc<AtomicBool>,
}

impl Drop for ChunkStore {
    fn drop(&mut self) {
        let _ = fs::remove_file(&self.temp_path);
    }
}

struct ChunkedRangeReader {
    store: Arc<Mutex<ChunkStore>>,
    runtime: Arc<Runtime>,
    cursor: u64,
    total_len: u64,
    cancelled: Arc<AtomicBool>,
}

impl ChunkedRangeReader {
    fn open(
        runtime: Arc<Runtime>,
        url: String,
        user_agent: String,
        content_length: Option<u64>,
        cancelled: Arc<AtomicBool>,
    ) -> Result<Self, AudioError> {
        if cancelled.load(Ordering::Acquire) {
            return Err(AudioError::Stream("stream cancelled".to_string()));
        }
        let client = Client::builder()
            .connect_timeout(Duration::from_secs(5))
            .read_timeout(Duration::from_secs(8))
            .timeout(Duration::from_secs(15))
            .build()
            .map_err(|e| AudioError::Stream(e.to_string()))?;

        let total_len = match content_length {
            Some(len) if len > 0 => len,
            _ => runtime.block_on(probe_content_length(&client, &url, &user_agent))?,
        };
        if cancelled.load(Ordering::Acquire) {
            return Err(AudioError::Stream("stream cancelled".to_string()));
        }

        let chunk_count = total_len.div_ceil(CHUNK_SIZE) as usize;
        let seq = STREAM_SEQ.fetch_add(1, Ordering::Relaxed);
        let temp_dir = app_temp_dir();
        let _ = fs::create_dir_all(&temp_dir);
        let temp_path = temp_dir.join(format!("echo-stream-{}-{seq}.tmp", std::process::id()));
        let file = OpenOptions::new()
            .create(true)
            .truncate(true)
            .read(true)
            .write(true)
            .open(&temp_path)
            .map_err(|e| AudioError::Stream(e.to_string()))?;
        file.set_len(total_len)
            .map_err(|e| AudioError::Stream(e.to_string()))?;

        let store = Arc::new(Mutex::new(ChunkStore {
            file,
            temp_path,
            downloaded: vec![false; chunk_count],
            inflight: vec![false; chunk_count],
            total_len,
            url,
            user_agent,
            client,
            cancelled: cancelled.clone(),
        }));

        let reader = Self {
            store,
            runtime,
            cursor: 0,
            total_len,
            cancelled,
        };
        if total_len > 0 {
            reader.ensure_chunk(0)?;
        }
        Ok(reader)
    }

    fn ensure_chunk(&self, chunk_idx: usize) -> Result<(), AudioError> {
        if self.cancelled.load(Ordering::Acquire) {
            return Err(AudioError::Stream("stream cancelled".to_string()));
        }
        let (url, user_agent, client, start, end, cancelled) = {
            let mut store = self.store.lock();
            if store.cancelled.load(Ordering::Acquire) {
                return Err(AudioError::Stream("stream cancelled".to_string()));
            }
            if chunk_idx >= store.downloaded.len() || store.downloaded[chunk_idx] {
                return Ok(());
            }
            // Wait briefly if a background prefetch is already downloading this chunk.
            let was_inflight = store.inflight[chunk_idx];
            drop(store);
            if was_inflight {
                let deadline = Instant::now() + Duration::from_secs(4);
                while Instant::now() < deadline {
                    if self.cancelled.load(Ordering::Acquire) {
                        return Err(AudioError::Stream("stream cancelled".to_string()));
                    }
                    {
                        let s = self.store.lock();
                        if chunk_idx >= s.downloaded.len() || s.downloaded[chunk_idx] {
                            return Ok(());
                        }
                        if !s.inflight[chunk_idx] {
                            break;
                        }
                    }
                    thread::sleep(Duration::from_millis(25));
                }
            }
            let mut store = self.store.lock();
            if store.cancelled.load(Ordering::Acquire) {
                return Err(AudioError::Stream("stream cancelled".to_string()));
            }
            if chunk_idx >= store.downloaded.len() || store.downloaded[chunk_idx] {
                return Ok(());
            }
            let start = (chunk_idx as u64) * CHUNK_SIZE;
            let end = (start + CHUNK_SIZE - 1).min(store.total_len - 1);
            store.inflight[chunk_idx] = true;
            (
                store.url.clone(),
                store.user_agent.clone(),
                store.client.clone(),
                start,
                end,
                store.cancelled.clone(),
            )
        };

        let bytes = self.runtime.block_on(fetch_range_with_retry(
            &client,
            &url,
            &user_agent,
            start,
            end,
            Some(cancelled.as_ref()),
        ));

        let mut store = self.store.lock();
        store.inflight[chunk_idx] = false;
        let bytes = bytes?;
        store
            .file
            .seek(SeekFrom::Start(start))
            .and_then(|_| store.file.write_all(&bytes))
            .map_err(|e| AudioError::Stream(e.to_string()))?;
        store.downloaded[chunk_idx] = true;
        Ok(())
    }

    fn prefetch_next_async(&self, chunk_idx: usize) {
        if self.cancelled.load(Ordering::Acquire) {
            return;
        }
        let (url, user_agent, client, start, end, cancelled) = {
            let mut store = self.store.lock();
            if store.cancelled.load(Ordering::Acquire)
                || chunk_idx >= store.downloaded.len()
                || store.downloaded[chunk_idx]
                || store.inflight[chunk_idx]
            {
                return;
            }
            store.inflight[chunk_idx] = true;
            let start = (chunk_idx as u64) * CHUNK_SIZE;
            let end = (start + CHUNK_SIZE - 1).min(store.total_len - 1);
            (
                store.url.clone(),
                store.user_agent.clone(),
                store.client.clone(),
                start,
                end,
                store.cancelled.clone(),
            )
        };

        let store_ref = self.store.clone();
        self.runtime.spawn(async move {
            let res = fetch_range_with_retry(
                &client,
                &url,
                &user_agent,
                start,
                end,
                Some(cancelled.as_ref()),
            )
            .await;
            let mut store = store_ref.lock();
            store.inflight[chunk_idx] = false;
            if let Ok(bytes) = res
                && !cancelled.load(Ordering::Acquire)
                && store.file.seek(SeekFrom::Start(start)).is_ok()
                && store.file.write_all(&bytes).is_ok()
            {
                store.downloaded[chunk_idx] = true;
            }
        });
    }
}

impl Read for ChunkedRangeReader {
    fn read(&mut self, buf: &mut [u8]) -> std::io::Result<usize> {
        if self.cancelled.load(Ordering::Acquire)
            || self.cursor >= self.total_len
            || buf.is_empty()
        {
            return Ok(0);
        }
        let chunk_idx = (self.cursor / CHUNK_SIZE) as usize;
        self.ensure_chunk(chunk_idx)
            .map_err(|e| std::io::Error::other(e.to_string()))?;
        self.prefetch_next_async(chunk_idx + 1);

        let chunk_end = (((chunk_idx as u64) + 1) * CHUNK_SIZE).min(self.total_len);
        let max_len = ((chunk_end - self.cursor) as usize).min(buf.len());
        let read_len = {
            let mut store = self.store.lock();
            store.file.seek(SeekFrom::Start(self.cursor))?;
            store.file.read(&mut buf[..max_len])?
        };
        self.cursor += read_len as u64;
        Ok(read_len)
    }
}

impl Seek for ChunkedRangeReader {
    fn seek(&mut self, pos: SeekFrom) -> std::io::Result<u64> {
        let next = match pos {
            SeekFrom::Start(p) => p as i128,
            SeekFrom::Current(d) => self.cursor as i128 + d as i128,
            SeekFrom::End(d) => self.total_len as i128 + d as i128,
        };
        if next < 0 {
            return Err(std::io::Error::new(
                std::io::ErrorKind::InvalidInput,
                "seek before start of stream",
            ));
        }
        self.cursor = (next as u64).min(self.total_len);
        Ok(self.cursor)
    }
}

async fn probe_content_length(
    client: &Client,
    url: &str,
    user_agent: &str,
) -> Result<u64, AudioError> {
    let resp = client
        .get(url)
        .header(reqwest::header::USER_AGENT, user_agent)
        .header(reqwest::header::RANGE, "bytes=0-0")
        .send()
        .await
        .map_err(|e| AudioError::Stream(e.to_string()))?;

    if !resp.status().is_success() {
        return Err(AudioError::Stream(format!(
            "stream probe returned HTTP {}",
            resp.status()
        )));
    }

    resp.headers()
        .get(reqwest::header::CONTENT_RANGE)
        .and_then(|v| v.to_str().ok())
        .and_then(parse_content_range_total)
        .ok_or_else(|| AudioError::Stream("missing Content-Range length on probe".to_string()))
}

async fn fetch_range_with_retry(
    client: &Client,
    url: &str,
    user_agent: &str,
    start: u64,
    end: u64,
    cancelled: Option<&AtomicBool>,
) -> Result<Vec<u8>, AudioError> {
    let range_header = format!("bytes={start}-{end}");
    const BACKOFF_MS: [u64; 3] = [200, 500, 1000];
    let mut last_err = String::new();

    for attempt in 0..4 {
        if cancelled.is_some_and(|c| c.load(Ordering::Acquire)) {
            return Err(AudioError::Stream("stream cancelled".to_string()));
        }
        if attempt > 0 {
            let delay_ms = BACKOFF_MS[(attempt - 1).min(BACKOFF_MS.len() - 1)];
            tokio::time::sleep(Duration::from_millis(delay_ms)).await;
            if cancelled.is_some_and(|c| c.load(Ordering::Acquire)) {
                return Err(AudioError::Stream("stream cancelled".to_string()));
            }
        }
        match client
            .get(url)
            .header(reqwest::header::USER_AGENT, user_agent)
            .header(reqwest::header::RANGE, &range_header)
            .send()
            .await
        {
            Ok(resp) if resp.status().is_success() => match resp.bytes().await {
                Ok(bytes) => return Ok(bytes.to_vec()),
                Err(err) => last_err = err.to_string(),
            },
            Ok(resp) => {
                last_err = format!("HTTP {} for range {range_header}", resp.status());
            }
            Err(err) => {
                last_err = err.to_string();
            }
        }
    }

    Err(AudioError::Stream(if last_err.is_empty() {
        "range fetch failed".to_string()
    } else {
        last_err
    }))
}

#[allow(clippy::too_many_arguments)]
fn start_playback_from_result<R: Read + Seek + Send + Sync + 'static>(
    open_res: Result<Decoder<BufReader<R>>, AudioError>,
    track_id: String,
    duration_secs: u32,
    crossfade_in: bool,
    start_pos: Option<Duration>,
    start_paused: bool,
    bypass_dsp: Option<bool>,
    crossfade_enabled: bool,
    crossfade_intensity: f32,
    volume: f32,
    desired_output_device_id: i32,
    device_sink: &mut Option<AudioSinkBackend>,
    player: &mut Option<Player>,
    fading_out: &mut Option<FadeOutPlayer>,
    fade_in: &mut Option<FadeInState>,
    active: &mut Option<ActivePlayback>,
    level_bits: &Arc<AtomicU32>,
    karaoke_params: &Arc<KaraokeDspParams>,
    eq_params: &Arc<EqDspParams>,
    event_tx: &UnboundedSender<AudioEvent>,
) {
    let should_crossfade = crossfade_enabled
        && crossfade_in
        && start_pos.is_none()
        && player.is_some()
        && active.as_ref().is_some_and(|a| !a.is_paused);

    if !should_crossfade {
        if let Some(p) = player.take() {
            p.stop();
        }
        if let Some(fo) = fading_out.take() {
            fo.player.stop();
        }
        if let Some(sink) = device_sink.as_ref() {
            sink.flush();
            sink.set_active(false);
        }
        *fade_in = None;
        *active = None;
        level_bits.store(0.0f32.to_bits(), Ordering::Relaxed);
        let _ = event_tx.send(AudioEvent::Buffering {
            track_id: track_id.clone(),
        });
    }

    if device_sink.is_none() {
        match AudioSinkBackend::open_with_device(desired_output_device_id) {
            Ok(sink) => {
                *device_sink = Some(sink);
            }
            Err(err) => {
                let msg = err.to_string();
                tracing::error!("{msg}");
                let _ = event_tx.send(AudioEvent::Error(msg));
                return;
            }
        }
    }

    let Some(sink) = device_sink.as_ref() else {
        return;
    };

    match open_res {
        Ok(source) => {
            if let Some(bypass) = bypass_dsp {
                karaoke_params.set_dsp_bypass(bypass);
            }

            let duration_ms = source
                .total_duration()
                .map(|d| d.as_millis() as u64)
                .unwrap_or_else(|| u64::from(duration_secs) * 1000);

            let fade_dur = if crossfade_in {
                crossfade_duration(crossfade_intensity)
            } else {
                Duration::from_millis(650)
            };

            if should_crossfade {
                if let Some(prev_fo) = fading_out.take() {
                    prev_fo.player.stop();
                }
                if let Some(old_p) = player.take() {
                    *fading_out = Some(FadeOutPlayer {
                        player: old_p,
                        started_at: Instant::now(),
                        duration: fade_dur,
                        start_volume: volume,
                    });
                }
            }

            let new_player = Player::connect_new(sink.mixer());
            if start_paused {
                new_player.pause();
            }
            if should_crossfade {
                new_player.set_volume(0.0);
                *fade_in = Some(FadeInState {
                    started_at: Instant::now(),
                    duration: fade_dur,
                });
            } else {
                new_player.set_volume(volume);
                *fade_in = None;
            }
            new_player.append(AudioLevelSource::new(
                EqSource::new(
                    KaraokeSource::new(source, karaoke_params.clone()),
                    eq_params.clone(),
                ),
                level_bits.clone(),
            ));
            if let Some(pos) = start_pos
                && pos > Duration::ZERO
                && let Err(err) = safe_try_seek(
                    &new_player,
                    pos,
                    Some(sink),
                    !start_paused || fading_out.is_some(),
                )
            {
                tracing::warn!("seek to {:?} on stream swap failed: {err}", pos);
            }
            if start_paused {
                new_player.pause();
            } else {
                new_player.play();
            }
            sink.set_active(!start_paused || fading_out.is_some());
            let pos_ms = start_pos.map(|d| d.as_millis() as u64).unwrap_or(0);
            *player = Some(new_player);
            *active = Some(ActivePlayback {
                track_id: track_id.clone(),
                duration_ms,
                is_paused: start_paused,
                crossfade_triggered: false,
            });
            if start_paused {
                let _ = event_tx.send(AudioEvent::Paused {
                    track_id: track_id.clone(),
                });
            } else {
                let _ = event_tx.send(AudioEvent::Playing {
                    track_id: track_id.clone(),
                });
            }
            if pos_ms > 0 {
                let _ = event_tx.send(AudioEvent::Progress {
                    track_id,
                    position_ms: pos_ms,
                    duration_ms,
                });
            }
        }
        Err(err) => {
            if let Some(p) = player.take() {
                p.stop();
            }
            if let Some(fo) = fading_out.take() {
                fo.player.stop();
            }
            *fade_in = None;
            *active = None;
            sink.set_active(false);
            let msg = err.to_string();
            tracing::error!("{msg}");
            let _ = event_tx.send(AudioEvent::Error(msg));
        }
    }
}

/// Temporarily ensures the mixer sink pump is active while calling `rodio::Player::try_seek`,
/// preventing `SeekOrder` feedback channel deadlocks when seeking a paused player.
fn safe_try_seek(
    p: &Player,
    pos: Duration,
    device_sink: Option<&AudioSinkBackend>,
    restore_active: bool,
) -> Result<(), rodio::source::SeekError> {
    if let Some(sink) = device_sink {
        sink.set_active(true);
    }
    let res = p.try_seek(pos);
    if let Some(sink) = device_sink {
        sink.set_active(restore_active);
    }
    res
}

fn try_decode_file_with_hint(
    path: &Path,
    byte_len: u64,
    hint: Option<&'static str>,
) -> Result<Decoder<BufReader<File>>, AudioError> {
    let file = File::open(path).map_err(|e| AudioError::Stream(e.to_string()))?;
    let mut builder = Decoder::builder()
        .with_data(BufReader::new(file))
        .with_byte_len(byte_len)
        .with_seekable(true);
    if let Some(h) = hint {
        builder = builder.with_hint(h);
    }
    builder
        .build()
        .map_err(|e| AudioError::Decode(e.to_string()))
}

fn open_file_decoder(
    path: PathBuf,
    total_len: u64,
    format_hint: Option<&'static str>,
) -> Result<Decoder<BufReader<File>>, AudioError> {
    let actual_len = fs::metadata(&path)
        .map_err(|e| AudioError::Stream(format!("offline file missing: {e}")))?
        .len();
    if actual_len == 0 {
        return Err(AudioError::Decode(
            "downloaded audio file is empty or corrupt; please re-download".to_string(),
        ));
    }
    let _ = total_len;

    let mut hints: Vec<Option<&'static str>> = vec![format_hint];
    if format_hint == Some("m4a") {
        hints.push(Some("mp4"));
    } else if format_hint == Some("webm") {
        hints.push(Some("mkv"));
    }
    if format_hint.is_some() {
        hints.push(None);
    } else {
        hints.push(Some("m4a"));
        hints.push(Some("webm"));
        hints.push(Some("ogg"));
        hints.push(Some("mp3"));
    }

    let mut last_err = AudioError::Decode("no decode attempts made".to_string());
    for hint in hints {
        match try_decode_file_with_hint(&path, actual_len, hint) {
            Ok(dec) => return Ok(dec),
            Err(err) => {
                tracing::debug!(
                    "open_file_decoder attempt failed (path={}, len={}, hint={hint:?}): {err}",
                    path.display(),
                    actual_len
                );
                last_err = err;
            }
        }
    }
    tracing::error!(
        "open_file_decoder exhausted all attempts (path={}, len={}): {last_err}",
        path.display(),
        actual_len
    );
    Err(last_err)
}

fn open_chunked_decoder(
    runtime: Arc<Runtime>,
    url: String,
    user_agent: String,
    content_length: Option<u64>,
    format_hint: Option<&'static str>,
    cancelled: Arc<AtomicBool>,
) -> Result<Decoder<BufReader<ChunkedRangeReader>>, AudioError> {
    let reader = ChunkedRangeReader::open(runtime, url, user_agent, content_length, cancelled)?;
    let total_len = reader.total_len;
    let mut builder = Decoder::builder()
        .with_data(BufReader::new(reader))
        .with_byte_len(total_len)
        .with_seekable(true);
    if let Some(hint) = format_hint {
        builder = builder.with_hint(hint);
    }
    builder
        .build()
        .map_err(|e| AudioError::Decode(e.to_string()))
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::num::NonZero;

    struct StereoTestSource {
        samples: Vec<f32>,
        idx: usize,
        sample_rate: u32,
    }

    impl Iterator for StereoTestSource {
        type Item = f32;

        fn next(&mut self) -> Option<f32> {
            let v = self.samples.get(self.idx).copied()?;
            self.idx += 1;
            Some(v)
        }
    }

    impl Source for StereoTestSource {
        fn current_span_len(&self) -> Option<usize> {
            None
        }

        fn channels(&self) -> rodio::ChannelCount {
            NonZero::new(2).unwrap()
        }

        fn sample_rate(&self) -> rodio::SampleRate {
            NonZero::new(self.sample_rate).unwrap()
        }

        fn total_duration(&self) -> Option<Duration> {
            None
        }
    }

    fn rms(samples: &[f32]) -> f32 {
        let sum: f32 = samples.iter().map(|s| s * s).sum();
        (sum / samples.len().max(1) as f32).sqrt()
    }

    #[test]
    fn karaoke_hard_phase_cancel_attenuates_vocals_keeps_bass_and_sides() {
        let sr = 48_000u32;
        let frames = 14400usize;
        let mut center_vocal = Vec::with_capacity(frames * 2);
        let mut center_bass = Vec::with_capacity(frames * 2);
        let mut side_only = Vec::with_capacity(frames * 2);

        for i in 0..frames {
            let t = i as f32 / sr as f32;
            let v = 0.6 * (TAU * 1000.0 * t).sin();
            center_vocal.push(v);
            center_vocal.push(v);

            let b = 0.6 * (TAU * 75.0 * t).sin();
            center_bass.push(b);
            center_bass.push(b);

            let s = 0.5 * (TAU * 1000.0 * t).sin();
            side_only.push(s);
            side_only.push(-s);
        }

        let params = Arc::new(KaraokeDspParams::new(KaraokeSettings {
            enabled: true,
            method: KaraokeMethod::HardPhaseCancel,
            vocal_reduction: 1.0,
            low_cut_hz: 140.0,
            high_cut_hz: 10000.0,
            side_boost: 1.25,
            ..Default::default()
        }));

        let out_vocal: Vec<f32> = KaraokeSource::new(
            StereoTestSource {
                samples: center_vocal.clone(),
                idx: 0,
                sample_rate: sr,
            },
            params.clone(),
        )
        .collect();
        let out_bass: Vec<f32> = KaraokeSource::new(
            StereoTestSource {
                samples: center_bass.clone(),
                idx: 0,
                sample_rate: sr,
            },
            params.clone(),
        )
        .collect();
        let out_side: Vec<f32> = KaraokeSource::new(
            StereoTestSource {
                samples: side_only.clone(),
                idx: 0,
                sample_rate: sr,
            },
            params,
        )
        .collect();

        let skip = 4800;
        assert!(rms(&out_vocal[skip..]) < rms(&center_vocal[skip..]) * 0.05);
        assert!(rms(&out_bass[skip..]) > rms(&center_bass[skip..]) * 0.75);
        assert!(rms(&out_side[skip..]) >= rms(&side_only[skip..]) * 1.10);
    }

    #[test]
    fn karaoke_spectral_stft_suppresses_center_keeps_wide_stereo_and_bass() {
        let sr = 48_000u32;
        let frames = 12_000usize;
        let mut center_vocal = Vec::with_capacity(frames * 2);
        let mut wide_instrument = Vec::with_capacity(frames * 2);
        let mut center_bass = Vec::with_capacity(frames * 2);

        for i in 0..frames {
            let t = i as f32 / sr as f32;
            let v = 0.6 * (TAU * 1000.0 * t).sin();
            center_vocal.push(v);
            center_vocal.push(v);

            let inst = 0.5 * (TAU * 1000.0 * t).sin();
            wide_instrument.push(inst);
            wide_instrument.push(-inst);

            let b = 0.6 * (TAU * 75.0 * t).sin();
            center_bass.push(b);
            center_bass.push(b);
        }

        let params = Arc::new(KaraokeDspParams::new(KaraokeSettings {
            enabled: true,
            method: KaraokeMethod::SpectralCenter,
            vocal_reduction: 1.0,
            low_cut_hz: 140.0,
            high_cut_hz: 10000.0,
            side_boost: 1.20,
            spectral_aggressiveness: 2.0,
            spectral_pan_tolerance: 0.15,
            ..Default::default()
        }));

        let out_vocal: Vec<f32> = KaraokeSource::new(
            StereoTestSource {
                samples: center_vocal.clone(),
                idx: 0,
                sample_rate: sr,
            },
            params.clone(),
        )
        .collect();
        let out_wide: Vec<f32> = KaraokeSource::new(
            StereoTestSource {
                samples: wide_instrument.clone(),
                idx: 0,
                sample_rate: sr,
            },
            params.clone(),
        )
        .collect();
        let out_bass: Vec<f32> = KaraokeSource::new(
            StereoTestSource {
                samples: center_bass.clone(),
                idx: 0,
                sample_rate: sr,
            },
            params,
        )
        .collect();

        let skip = 6144;
        assert!(out_vocal.iter().all(|s| s.is_finite()));
        assert!(rms(&out_vocal[skip..]) < rms(&center_vocal[skip..]) * 0.10);
        assert!(rms(&out_wide[skip..]) > rms(&wide_instrument[skip..]) * 0.90);
        assert!(rms(&out_bass[skip..]) > rms(&center_bass[skip..]) * 0.85);
    }

    #[test]
    fn audio_cache_enforces_five_track_lru_with_pins() {
        let dir = std::env::temp_dir().join(format!(
            "echo-audio-cache-test-{}",
            std::time::SystemTime::now()
                .duration_since(std::time::UNIX_EPOCH)
                .map(|d| d.as_nanos())
                .unwrap_or(0)
        ));
        let mut cache = AudioCache::new(dir.clone());
        let make_entry = |id: &str| {
            let p = dir.join(format!("{id}.audio"));
            fs::write(&p, b"test-audio").expect("write dummy");
            CachedAudioEntry {
                path: p,
                total_len: 10,
                format_hint: Some("m4a"),
                release_year: None,
            }
        };

        for id in ["t1", "t2", "t3", "t4", "t5"] {
            cache.insert(id.to_string(), make_entry(id));
        }
        assert_eq!(cache.entries.len(), 5);

        cache.set_pinned(vec!["t1".to_string()]);
        cache.insert("t6".to_string(), make_entry("t6"));
        assert_eq!(cache.entries.len(), 5);
        assert!(cache.contains("t1"));
        assert!(!cache.contains("t2"));
        assert!(!cache.entry_path("t2", "audio").exists());
        assert!(cache.contains("t6"));

        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn equalizer_biquad_bypasses_when_disabled_and_boosts_target_band() {
        let sr = 44_100u32;
        let frames = 4096usize;
        let make_stereo_sine = |freq: f32, amp: f32| -> Vec<f32> {
            let mut buf = Vec::with_capacity(frames * 2);
            for i in 0..frames {
                let s = amp * (TAU * freq * i as f32 / sr as f32).sin();
                buf.push(s);
                buf.push(s);
            }
            buf
        };

        let low = make_stereo_sine(64.0, 0.2);
        let high = make_stereo_sine(4000.0, 0.2);

        let disabled_params = Arc::new(EqDspParams::new(EqSettings {
            enabled: false,
            preset: crate::models::EqPreset::BassBoost,
            bands_db: [12.0; 10],
            intensity: 1.0,
        }));
        let out_bypassed: Vec<f32> = EqSource::new(
            StereoTestSource {
                samples: low.clone(),
                idx: 0,
                sample_rate: sr,
            },
            disabled_params,
        )
        .collect();
        assert_eq!(out_bypassed, low);

        let mut bands = [0.0f32; 10];
        bands[1] = 12.0;
        let boost_params = Arc::new(EqDspParams::new(EqSettings {
            enabled: true,
            preset: crate::models::EqPreset::Custom,
            bands_db: bands,
            intensity: 1.0,
        }));
        let out_low: Vec<f32> = EqSource::new(
            StereoTestSource {
                samples: low.clone(),
                idx: 0,
                sample_rate: sr,
            },
            boost_params.clone(),
        )
        .collect();
        let out_high: Vec<f32> = EqSource::new(
            StereoTestSource {
                samples: high.clone(),
                idx: 0,
                sample_rate: sr,
            },
            boost_params,
        )
        .collect();

        let skip = 2048;
        assert!(rms(&out_low[skip..]) > rms(&low[skip..]) * 2.5);
        assert!((rms(&out_high[skip..]) - rms(&high[skip..])).abs() < 0.02);
    }

    #[test]
    fn open_file_decoder_falls_back_when_format_hint_mismatches() {
        let dir = std::env::temp_dir().join(format!(
            "echo-file-decode-test-{}",
            std::time::SystemTime::now()
                .duration_since(std::time::UNIX_EPOCH)
                .map(|d| d.as_nanos())
                .unwrap_or(0)
        ));
        let _ = fs::create_dir_all(&dir);
        let wav_path = dir.join("sample.m4a");
        // Write a valid 1-second 44.1kHz stereo 16-bit PCM WAV header + silence.
        let data_bytes: u32 = 44_100 * 4;
        let mut wav = Vec::with_capacity(44 + data_bytes as usize);
        wav.extend_from_slice(b"RIFF");
        wav.extend_from_slice(&(36 + data_bytes).to_le_bytes());
        wav.extend_from_slice(b"WAVEfmt ");
        wav.extend_from_slice(&16u32.to_le_bytes());
        wav.extend_from_slice(&1u16.to_le_bytes()); // PCM
        wav.extend_from_slice(&2u16.to_le_bytes()); // stereo
        wav.extend_from_slice(&44_100u32.to_le_bytes());
        wav.extend_from_slice(&(44_100u32 * 4).to_le_bytes());
        wav.extend_from_slice(&4u16.to_le_bytes());
        wav.extend_from_slice(&16u16.to_le_bytes());
        wav.extend_from_slice(b"data");
        wav.extend_from_slice(&data_bytes.to_le_bytes());
        wav.resize(44 + data_bytes as usize, 0);
        fs::write(&wav_path, &wav).expect("write wav");

        let wrong_len = 10u64;
        let decoded = open_file_decoder(wav_path.clone(), wrong_len, Some("m4a"));
        assert!(decoded.is_ok(), "expected fallback decode to succeed: {:?}", decoded.err());

        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn paused_seek_does_not_deadlock_audio_worker() {
        let rt = Arc::new(
            tokio::runtime::Builder::new_multi_thread()
                .worker_threads(2)
                .enable_all()
                .build()
                .expect("runtime"),
        );
        let dir = std::env::temp_dir().join(format!(
            "echo-paused-seek-test-{}",
            std::time::SystemTime::now()
                .duration_since(std::time::UNIX_EPOCH)
                .map(|d| d.as_nanos())
                .unwrap_or(0)
        ));
        let _ = fs::create_dir_all(&dir);
        let wav_path = dir.join("seek_test.wav");
        let data_bytes: u32 = 44_100 * 4 * 2; // 2s stereo PCM
        let mut wav = Vec::with_capacity(44 + data_bytes as usize);
        wav.extend_from_slice(b"RIFF");
        wav.extend_from_slice(&(36 + data_bytes).to_le_bytes());
        wav.extend_from_slice(b"WAVEfmt ");
        wav.extend_from_slice(&16u32.to_le_bytes());
        wav.extend_from_slice(&1u16.to_le_bytes());
        wav.extend_from_slice(&2u16.to_le_bytes());
        wav.extend_from_slice(&44_100u32.to_le_bytes());
        wav.extend_from_slice(&(44_100u32 * 4).to_le_bytes());
        wav.extend_from_slice(&4u16.to_le_bytes());
        wav.extend_from_slice(&16u16.to_le_bytes());
        wav.extend_from_slice(b"data");
        wav.extend_from_slice(&data_bytes.to_le_bytes());
        wav.resize(44 + data_bytes as usize, 0);
        fs::write(&wav_path, &wav).expect("write wav");

        let (event_tx, mut event_rx) = tokio::sync::mpsc::unbounded_channel();
        let engine = AudioHandle::spawn(rt.clone(), event_tx);

        engine.send(AudioCommand::PlayFile {
            track_id: "wav1".to_string(),
            path: wav_path,
            total_len: wav.len() as u64,
            format_hint: Some("wav"),
            duration_secs: 2,
            crossfade_in: false,
        });
        engine.send(AudioCommand::Pause);
        engine.send(AudioCommand::Seek(Duration::from_millis(500)));
        engine.send(AudioCommand::Resume);

        let saw_resumed = rt.block_on(async {
            let mut resumed_after_seek = false;
            let deadline = tokio::time::Instant::now() + Duration::from_secs(3);
            let mut paused_once = false;
            while tokio::time::Instant::now() < deadline {
                match tokio::time::timeout(Duration::from_millis(500), event_rx.recv()).await {
                    Ok(Some(AudioEvent::Paused { track_id })) if track_id == "wav1" => {
                        paused_once = true;
                    }
                    Ok(Some(AudioEvent::Playing { track_id }))
                        if paused_once && track_id == "wav1" =>
                    {
                        resumed_after_seek = true;
                        break;
                    }
                    Ok(Some(_)) => {}
                    Ok(None) | Err(_) => break,
                }
            }
            resumed_after_seek
        });
        engine.send(AudioCommand::Shutdown);
        assert!(saw_resumed, "expected audio worker to survive paused seek and resume");

        let _ = fs::remove_dir_all(&dir);
    }
}
