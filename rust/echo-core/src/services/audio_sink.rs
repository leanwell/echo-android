use std::num::NonZero;
use std::sync::Arc;
#[cfg(target_os = "android")]
use std::sync::atomic::AtomicI32;
use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};
use std::thread;
use std::time::Duration;
#[cfg(target_os = "android")]
use std::time::Instant;

use ringbuf::HeapRb;
use ringbuf::traits::{Consumer, Observer, Producer, Split};
use rodio::mixer::{Mixer, MixerSource, mixer};

use crate::error::AudioError;

const OUTPUT_CHANNELS: u16 = 2;
const OUTPUT_SAMPLE_RATE: u32 = 48_000;
const RING_CAPACITY_SAMPLES: usize = (OUTPUT_SAMPLE_RATE as usize * OUTPUT_CHANNELS as usize * 35) / 100; // 350 ms
#[cfg(target_os = "android")]
const PREBUFFER_SAMPLES: usize = (OUTPUT_SAMPLE_RATE as usize * OUTPUT_CHANNELS as usize) / 10; // 100 ms (9600 samples)

pub struct AudioSinkBackend {
    mixer: Mixer,
    active: Arc<AtomicBool>,
    shutdown: Arc<AtomicBool>,
    flush_gen: Arc<AtomicU64>,
    #[cfg(target_os = "android")]
    stream_active_cmd: Arc<AtomicBool>,
    #[cfg(target_os = "android")]
    target_device_id: Arc<AtomicI32>,
    #[cfg(target_os = "android")]
    needs_reopen: Arc<AtomicBool>,
}

impl AudioSinkBackend {
    pub fn open() -> Result<Self, AudioError> {
        Self::open_with_device(0)
    }

    pub fn open_with_device(initial_device_id: i32) -> Result<Self, AudioError> {
        let channels = NonZero::new(OUTPUT_CHANNELS).expect("non-zero channels");
        let sample_rate = NonZero::new(OUTPUT_SAMPLE_RATE).expect("non-zero sample rate");
        let (mixer, mixer_source) = mixer(channels, sample_rate);

        let active = Arc::new(AtomicBool::new(false));
        let shutdown = Arc::new(AtomicBool::new(false));
        let flush_gen = Arc::new(AtomicU64::new(0));

        #[cfg(target_os = "android")]
        let stream_active_cmd = Arc::new(AtomicBool::new(false));
        #[cfg(target_os = "android")]
        let target_device_id = Arc::new(AtomicI32::new(initial_device_id));
        #[cfg(target_os = "android")]
        let needs_reopen = Arc::new(AtomicBool::new(false));
        #[cfg(not(target_os = "android"))]
        let _ = initial_device_id;

        spawn_pcm_pump(
            mixer_source,
            active.clone(),
            shutdown.clone(),
            flush_gen.clone(),
            #[cfg(target_os = "android")]
            stream_active_cmd.clone(),
            #[cfg(target_os = "android")]
            target_device_id.clone(),
            #[cfg(target_os = "android")]
            needs_reopen.clone(),
        )?;

        Ok(Self {
            mixer,
            active,
            shutdown,
            flush_gen,
            #[cfg(target_os = "android")]
            stream_active_cmd,
            #[cfg(target_os = "android")]
            target_device_id,
            #[cfg(target_os = "android")]
            needs_reopen,
        })
    }

    pub fn set_output_device(&self, device_id: i32) {
        #[cfg(target_os = "android")]
        {
            self.target_device_id.store(device_id, Ordering::Release);
            self.needs_reopen.store(true, Ordering::Release);
        }
        #[cfg(not(target_os = "android"))]
        let _ = device_id;
    }

    pub fn mixer(&self) -> &Mixer {
        &self.mixer
    }

    pub fn set_active(&self, playing: bool) {
        self.active.store(playing, Ordering::Release);
        #[cfg(target_os = "android")]
        self.stream_active_cmd.store(playing, Ordering::Release);
    }

    /// Signals the pump and Oboe callback to drop any queued stale PCM frames from a
    /// stopped track and advance the mixer past stopped players.
    pub fn flush(&self) {
        self.flush_gen.fetch_add(1, Ordering::AcqRel);
    }
}

impl Drop for AudioSinkBackend {
    fn drop(&mut self) {
        self.active.store(false, Ordering::Release);
        self.shutdown.store(true, Ordering::Release);
    }
}

#[cfg(target_os = "android")]
fn spawn_pcm_pump(
    mut mixer_source: MixerSource,
    active: Arc<AtomicBool>,
    shutdown: Arc<AtomicBool>,
    flush_gen: Arc<AtomicU64>,
    stream_active_cmd: Arc<AtomicBool>,
    target_device_id: Arc<AtomicI32>,
    needs_reopen: Arc<AtomicBool>,
) -> Result<(), AudioError> {
    use oboe::{
        AudioOutputCallback, AudioOutputStream, AudioOutputStreamSafe, AudioStream,
        AudioStreamAsync, AudioStreamBuilder, ContentType, DataCallbackResult, Error as OboeError,
        Output, PerformanceMode, SharingMode, Stereo, Usage,
    };

    struct OboeRingCallback {
        cons: ringbuf::HeapCons<f32>,
        needs_reopen: Arc<AtomicBool>,
        flush_gen: Arc<AtomicU64>,
        seen_flush_gen: u64,
        primed: bool,
    }

    impl AudioOutputCallback for OboeRingCallback {
        type FrameType = (f32, Stereo);

        fn on_audio_ready(
            &mut self,
            _audio_stream: &mut dyn AudioOutputStreamSafe,
            audio_data: &mut [(f32, f32)],
        ) -> DataCallbackResult {
            let cur_gen = self.flush_gen.load(Ordering::Acquire);
            if cur_gen != self.seen_flush_gen {
                self.seen_flush_gen = cur_gen;
                while self.cons.try_pop().is_some() {}
                self.primed = false;
            }
            if !self.primed {
                if self.cons.occupied_len() >= PREBUFFER_SAMPLES {
                    self.primed = true;
                } else {
                    for frame in audio_data.iter_mut() {
                        *frame = (0.0, 0.0);
                    }
                    return DataCallbackResult::Continue;
                }
            }
            for frame in audio_data.iter_mut() {
                if self.cons.occupied_len() >= 2 {
                    let l = self.cons.try_pop().unwrap_or(0.0);
                    let r = self.cons.try_pop().unwrap_or(0.0);
                    *frame = (l, r);
                } else {
                    *frame = (0.0, 0.0);
                    self.primed = false;
                }
            }
            DataCallbackResult::Continue
        }

        fn on_error_after_close(
            &mut self,
            _audio_stream: &mut dyn AudioOutputStreamSafe,
            error: OboeError,
        ) {
            tracing::warn!("Oboe audio stream closed/disconnected: {error:?}");
            self.needs_reopen.store(true, Ordering::Release);
        }
    }

    fn open_oboe_stream(
        cons: Option<ringbuf::HeapCons<f32>>,
        needs_reopen: Arc<AtomicBool>,
        flush_gen: Arc<AtomicU64>,
        target_device_id: &Arc<AtomicI32>,
    ) -> Result<(AudioStreamAsync<Output, OboeRingCallback>, Option<ringbuf::HeapProd<f32>>), AudioError>
    {
        let (prod, actual_cons) = match cons {
            Some(c) => (None, c),
            None => {
                let rb = HeapRb::<f32>::new(RING_CAPACITY_SAMPLES);
                let (p, c) = rb.split();
                (Some(p), c)
            }
        };

        let requested_id = target_device_id.load(Ordering::Acquire);
        let seen_flush_gen = flush_gen.load(Ordering::Acquire);
        let build_stream = |dev_id: i32, perf_mode: PerformanceMode, cons_in: ringbuf::HeapCons<f32>| {
            let callback = OboeRingCallback {
                cons: cons_in,
                needs_reopen: needs_reopen.clone(),
                flush_gen: flush_gen.clone(),
                seen_flush_gen,
                primed: false,
            };
            let mut builder = AudioStreamBuilder::default()
                .set_performance_mode(perf_mode)
                .set_sharing_mode(SharingMode::Shared)
                .set_usage(Usage::Media)
                .set_content_type(ContentType::Music)
                .set_format::<f32>()
                .set_stereo()
                .set_sample_rate(OUTPUT_SAMPLE_RATE as i32);
            if dev_id > 0 {
                builder = builder.set_device_id(dev_id);
            }
            builder.set_callback(callback).open_stream()
        };

        // Try PowerSaving first; if that fails (e.g. BT SCO / emulator / HAL quirk), retry with
        // PerformanceMode::None on a fresh ringbuffer.
        match build_stream(requested_id, PerformanceMode::PowerSaving, actual_cons) {
            Ok(stream) => Ok((stream, prod)),
            Err(first_err) => {
                tracing::warn!(
                    "Oboe PowerSaving open_stream failed for device_id={requested_id} ({first_err:?}); retrying PerformanceMode::None"
                );
                let fallback_rb = HeapRb::<f32>::new(RING_CAPACITY_SAMPLES);
                let (fb_prod, fb_cons) = fallback_rb.split();
                let fb_dev = if requested_id > 0 { 0 } else { requested_id };
                if requested_id > 0 {
                    target_device_id.store(0, Ordering::Release);
                }
                match build_stream(fb_dev, PerformanceMode::None, fb_cons) {
                    Ok(stream) => Ok((stream, Some(fb_prod))),
                    Err(err) => {
                        if requested_id > 0 {
                            needs_reopen.store(true, Ordering::Release);
                        }
                        Err(AudioError::Device(format!("Oboe open_stream failed: {err:?}")))
                    }
                }
            }
        }
    }

    let rb = HeapRb::<f32>::new(RING_CAPACITY_SAMPLES);
    let (mut prod, cons) = rb.split();
    let initial_stream = match open_oboe_stream(
        Some(cons),
        needs_reopen.clone(),
        flush_gen.clone(),
        &target_device_id,
    ) {
        Ok((s, _)) => s,
        Err(_) => {
            target_device_id.store(0, Ordering::Release);
            let retry_rb = HeapRb::<f32>::new(RING_CAPACITY_SAMPLES);
            let (retry_prod, retry_cons) = retry_rb.split();
            prod = retry_prod;
            open_oboe_stream(
                Some(retry_cons),
                needs_reopen.clone(),
                flush_gen.clone(),
                &target_device_id,
            )?
            .0
        }
    };
    let mut stream_opt = Some(initial_stream);
    let mut stream_started = false;
    let mut inactive_since: Option<Instant> = None;
    let mut stall_since: Option<Instant> = None;
    let mut start_fail_count: u8 = 0;
    let mut pump_flush_gen: u64 = flush_gen.load(Ordering::Acquire);

    thread::Builder::new()
        .name("echo-pcm-pump".to_string())
        .spawn(move || {
            let mut scratch = [0.0f32; 2048];
            while !shutdown.load(Ordering::Acquire) {
                let cur_flush = flush_gen.load(Ordering::Acquire);
                if cur_flush != pump_flush_gen {
                    pump_flush_gen = cur_flush;
                    for _ in 0..600 {
                        let _ = mixer_source.next();
                    }
                    stall_since = None;
                }

                let want_active = stream_active_cmd.load(Ordering::Acquire);

                if needs_reopen.swap(false, Ordering::AcqRel) {
                    if let Some(mut old) = stream_opt.take() {
                        let _ = old.stop();
                        let _ = old.close();
                    }
                    stream_started = false;
                    inactive_since = None;
                    stall_since = None;
                    start_fail_count = 0;
                    let fresh_rb = HeapRb::<f32>::new(RING_CAPACITY_SAMPLES);
                    let (new_prod, new_cons) = fresh_rb.split();
                    prod = new_prod;
                    match open_oboe_stream(
                        Some(new_cons),
                        needs_reopen.clone(),
                        flush_gen.clone(),
                        &target_device_id,
                    ) {
                        Ok((mut new_stream, _)) => {
                            if want_active {
                                match new_stream.request_start() {
                                    Ok(()) => {
                                        stream_started = true;
                                    }
                                    Err(err) => {
                                        tracing::warn!(
                                            "Oboe request_start after reopen failed: {err:?}"
                                        );
                                    }
                                }
                            }
                            stream_opt = Some(new_stream);
                        }
                        Err(err) => {
                            tracing::error!("Oboe stream reopen failed: {err}");
                            thread::sleep(Duration::from_millis(200));
                            continue;
                        }
                    }
                }

                if let Some(stream) = stream_opt.as_mut() {
                    if want_active {
                        inactive_since = None;
                        if !stream_started {
                            match stream.request_start() {
                                Ok(()) => {
                                    stream_started = true;
                                    start_fail_count = 0;
                                    stall_since = None;
                                }
                                Err(err) => {
                                    tracing::warn!("Oboe request_start failed: {err:?}");
                                    start_fail_count = start_fail_count.saturating_add(1);
                                    if start_fail_count >= 3 {
                                        needs_reopen.store(true, Ordering::Release);
                                        start_fail_count = 0;
                                    }
                                    thread::sleep(Duration::from_millis(60));
                                }
                            }
                        }
                    } else if stream_started {
                        // Debounce request_pause across quick Stop -> Play transitions so Oboe
                        // doesn't thrash request_pause() + request_start() within the same ms.
                        let started_inactive = *inactive_since.get_or_insert_with(Instant::now);
                        if started_inactive.elapsed() >= Duration::from_millis(250) {
                            let _ = stream.request_pause();
                            stream_started = false;
                            inactive_since = None;
                            stall_since = None;
                        }
                    }
                }

                if !active.load(Ordering::Acquire) {
                    stall_since = None;
                    thread::sleep(Duration::from_millis(20));
                    continue;
                }

                let vacant = prod.vacant_len();
                if vacant < 128 {
                    if want_active && stream_started {
                        let stalled_at = *stall_since.get_or_insert_with(Instant::now);
                        if stalled_at.elapsed() >= Duration::from_millis(1500) {
                            tracing::warn!(
                                "Oboe ringbuffer stalled (>1500ms); reopening audio stream"
                            );
                            needs_reopen.store(true, Ordering::Release);
                            stall_since = None;
                        }
                    } else {
                        stall_since = None;
                    }
                    thread::sleep(Duration::from_millis(4));
                    continue;
                }
                stall_since = None;

                let to_fill = vacant.min(scratch.len()) & !1;
                if to_fill == 0 {
                    thread::sleep(Duration::from_millis(4));
                    continue;
                }

                for sample in scratch[..to_fill].iter_mut() {
                    *sample = mixer_source.next().unwrap_or(0.0);
                }
                let _ = prod.push_slice(&scratch[..to_fill]);
            }

            if let Some(mut stream) = stream_opt.take() {
                let _ = stream.stop();
                let _ = stream.close();
            }
        })
        .map_err(|e| AudioError::Device(format!("failed to spawn pcm pump: {e}")))?;

    Ok(())
}

#[cfg(not(target_os = "android"))]
fn spawn_pcm_pump(
    mut mixer_source: MixerSource,
    active: Arc<AtomicBool>,
    shutdown: Arc<AtomicBool>,
    flush_gen: Arc<AtomicU64>,
) -> Result<(), AudioError> {
    let rb = HeapRb::<f32>::new(RING_CAPACITY_SAMPLES);
    let (mut prod, mut cons) = rb.split();
    let mut pump_flush_gen: u64 = flush_gen.load(Ordering::Acquire);
    thread::Builder::new()
        .name("echo-pcm-pump-noop".to_string())
        .spawn(move || {
            while !shutdown.load(Ordering::Acquire) {
                let cur_flush = flush_gen.load(Ordering::Acquire);
                if cur_flush != pump_flush_gen {
                    pump_flush_gen = cur_flush;
                    while cons.try_pop().is_some() {}
                    for _ in 0..600 {
                        let _ = mixer_source.next();
                    }
                }
                if !active.load(Ordering::Acquire) {
                    thread::sleep(Duration::from_millis(25));
                    continue;
                }
                while prod.vacant_len() >= 2 {
                    let s = mixer_source.next().unwrap_or(0.0);
                    let _ = prod.try_push(s);
                }
                while cons.try_pop().is_some() {}
                thread::sleep(Duration::from_millis(10));
            }
        })
        .map_err(|e| AudioError::Device(format!("failed to spawn noop pcm pump: {e}")))?;
    Ok(())
}
