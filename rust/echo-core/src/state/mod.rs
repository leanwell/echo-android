use std::collections::{HashMap, HashSet};
use std::path::Path;
use std::sync::Arc;
use std::sync::atomic::{AtomicBool, AtomicU8, AtomicU32, Ordering};
use std::time::{Duration, Instant};

use parking_lot::{Mutex, RwLock};
use reqwest::Client;
use tokio::runtime::Runtime;
use tokio::sync::mpsc::UnboundedReceiver;
use tokio::task::AbortHandle;

use crate::error::EchoBridgeError;
use crate::models::{
    ActiveDownload, AlbumItem, AppSettings, ArtistDetail, ArtistItem, AudioFocusMode, AudioQuality,
    CroppedArtworkInfo, CustomPlaylist, EqSettings, EqSettingsBridge, ExpandedTab, KaraokeMethod,
    KaraokeRuntimeStatus, KaraokeSettings, ListeningStats, LoadStateStatus, LyricsData,
    LyricsSettings, LyricsSource, LyricsSourceAttempt, MotionSettings, ProgressThrottleMode,
    RepeatMode, SearchFilterTab, SearchResults, ShaderSettings, StatsPeriod, TempStorageStats,
    Track, UiStateSnapshot,
};
use crate::services::audio::{AudioCommand, AudioEvent, AudioHandle};
use crate::services::lyrics::{LyricsFetchOptions, LyricsService};
use crate::services::storage::{LocalStore, prepare_cropped_artwork};
use crate::services::temp;
use crate::services::ytm::{YouTubeMusicService, is_safe_video_id, sanitize_search_query};

pub const MAX_SEARCH_HISTORY: usize = 6;
pub const MAX_SEARCH_SONG_HISTORY: usize = 6;
pub const HOME_CACHE_TTL_SECS: i64 = 900;

#[derive(Clone, Debug, Default)]
pub struct QueueState {
    pub tracks: Vec<Track>,
    pub current_index: Option<usize>,
    pub playlist_end_idx: usize,
    pub history: Vec<Track>,
    pub unshuffled_tracks: Option<Vec<Track>>,
}

fn fisher_yates_shuffle(slice: &mut [Track]) {
    if slice.len() <= 1 {
        return;
    }
    let nanos = std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map(|d| d.as_nanos() as u64)
        .unwrap_or(0x9e37_79b9_7f4a_7c15);
    let mut state = nanos ^ (slice.as_ptr() as u64).rotate_left(17) ^ (slice.len() as u64);
    if state == 0 {
        state = 0x9e37_79b9_7f4a_7c15;
    }
    for i in (1..slice.len()).rev() {
        state ^= state << 13;
        state ^= state >> 7;
        state ^= state << 17;
        let j = (state as usize) % (i + 1);
        slice.swap(i, j);
    }
}

impl QueueState {
    pub fn current_track(&self) -> Option<&Track> {
        self.current_index.and_then(|idx| self.tracks.get(idx))
    }

    fn push_history(&mut self, track: Track) {
        if self.history.last().is_some_and(|t| t.id == track.id) {
            return;
        }
        self.history.push(track);
        if self.history.len() > 100 {
            self.history.remove(0);
        }
    }

    pub fn play_list(&mut self, tracks: Vec<Track>, start_index: usize) -> Option<Track> {
        self.history.clear();
        self.unshuffled_tracks = None;
        if tracks.is_empty() {
            self.tracks.clear();
            self.current_index = None;
            self.playlist_end_idx = 0;
            return None;
        }
        let idx = start_index.min(tracks.len() - 1);
        self.tracks = tracks;
        self.playlist_end_idx = self.tracks.len();
        self.current_index = Some(idx);
        self.current_track().cloned()
    }

    pub fn set_shuffled(&mut self, shuffled: bool, radio_enabled: bool) {
        let scope_len = if radio_enabled {
            self.tracks.len()
        } else {
            self.playlist_end_idx.min(self.tracks.len())
        };
        if shuffled {
            if self.unshuffled_tracks.is_none() && scope_len > 1 {
                self.unshuffled_tracks = Some(self.tracks.clone());
            }
            if let Some(cur_idx) = self.current_index
                && cur_idx < scope_len
            {
                self.tracks.swap(0, cur_idx);
                self.current_index = Some(0);
                if scope_len > 2 {
                    fisher_yates_shuffle(&mut self.tracks[1..scope_len]);
                }
            } else if scope_len > 1 {
                fisher_yates_shuffle(&mut self.tracks[..scope_len]);
            }
        } else if let Some(mut orig) = self.unshuffled_tracks.take() {
            let current_id = self.current_track().map(|t| t.id.clone());
            let current_ids: HashSet<String> = self.tracks.iter().map(|t| t.id.clone()).collect();
            orig.retain(|t| current_ids.contains(&t.id));
            let orig_ids: HashSet<String> = orig.iter().map(|t| t.id.clone()).collect();
            for track in &self.tracks {
                if !orig_ids.contains(&track.id) {
                    orig.push(track.clone());
                }
            }
            self.tracks = orig;
            self.playlist_end_idx = self.playlist_end_idx.min(self.tracks.len());
            self.current_index = current_id
                .and_then(|id| self.tracks.iter().position(|t| t.id == id))
                .or_else(|| (!self.tracks.is_empty()).then_some(0));
        }
    }

    pub fn append_up_next(&mut self, extra: Vec<Track>) -> usize {
        let mut seen: HashSet<String> = self.tracks.iter().map(|t| t.id.clone()).collect();
        for hist in &self.history {
            seen.insert(hist.id.clone());
        }
        let mut added = 0usize;
        for track in extra {
            if seen.insert(track.id.clone()) {
                self.tracks.push(track);
                added += 1;
            }
        }
        added
    }

    pub fn trim_history_keep_recent(&mut self, keep: usize) {
        if self.history.len() > keep {
            let drain_count = self.history.len() - keep;
            self.history.drain(0..drain_count);
        }
    }

    /// Drops any auto-populated radio tracks past `playlist_end_idx` (never removing the current track).
    pub fn truncate_radio_tail(&mut self) -> bool {
        let keep_len = self
            .playlist_end_idx
            .max(self.current_index.map_or(0, |i| i + 1))
            .min(self.tracks.len());
        if keep_len < self.tracks.len() {
            self.tracks.truncate(keep_len);
            if let Some(ref mut orig) = self.unshuffled_tracks {
                let keep_ids: HashSet<String> =
                    self.tracks.iter().map(|t| t.id.clone()).collect();
                orig.retain(|t| keep_ids.contains(&t.id));
            }
            return true;
        }
        false
    }

    /// Enqueues a manually added track in the user section (before auto-populated radio tracks).
    pub fn enqueue_user_track(&mut self, track: Track) {
        if self.tracks.is_empty() || self.current_index.is_none() {
            self.tracks.push(track);
            self.current_index = Some(0);
            self.playlist_end_idx = 1;
            return;
        }
        let cur = self.current_index.unwrap();
        if self.current_track().is_some_and(|t| t.id == track.id) {
            return;
        }
        let mut idx = cur + 1;
        while idx < self.tracks.len() {
            if self.tracks[idx].id == track.id {
                if idx < self.playlist_end_idx {
                    return;
                }
                self.tracks.remove(idx);
                break;
            }
            idx += 1;
        }
        let insert_at = self.playlist_end_idx.max(cur + 1).min(self.tracks.len());
        self.tracks.insert(insert_at, track.clone());
        self.playlist_end_idx = (insert_at + 1).min(self.tracks.len());
        if let Some(ref mut orig) = self.unshuffled_tracks
            && !orig.iter().any(|t| t.id == track.id)
        {
            orig.push(track);
        }
    }

    pub fn insert_play_next(&mut self, incoming: Vec<Track>) {
        let mut seen_incoming = HashSet::new();
        let current_id = self.current_track().map(|t| t.id.clone());
        let filtered: Vec<Track> = incoming
            .into_iter()
            .filter(|t| {
                current_id.as_deref() != Some(t.id.as_str())
                    && seen_incoming.insert(t.id.clone())
            })
            .collect();
        if filtered.is_empty() {
            return;
        }
        let Some(cur) = self.current_index else {
            self.tracks = filtered;
            self.playlist_end_idx = self.tracks.len();
            self.current_index = (!self.tracks.is_empty()).then_some(0);
            return;
        };
        let insert_ids: HashSet<String> = filtered.iter().map(|t| t.id.clone()).collect();
        let mut idx = 0usize;
        while idx < self.tracks.len() {
            if idx > cur && insert_ids.contains(&self.tracks[idx].id) {
                self.tracks.remove(idx);
                if idx < self.playlist_end_idx {
                    self.playlist_end_idx -= 1;
                }
            } else {
                idx += 1;
            }
        }
        let insert_at = (cur + 1).min(self.tracks.len());
        let added = filtered.len();
        self.tracks.splice(insert_at..insert_at, filtered);
        if insert_at <= self.playlist_end_idx {
            self.playlist_end_idx = (self.playlist_end_idx + added).min(self.tracks.len());
        }
    }

    pub fn move_track(&mut self, from: usize, to: usize) -> bool {
        if from >= self.tracks.len() || to >= self.tracks.len() || from == to {
            return false;
        }
        let item = self.tracks.remove(from);
        self.tracks.insert(to, item);
        if from < self.playlist_end_idx && to >= self.playlist_end_idx {
            self.playlist_end_idx -= 1;
        } else if from >= self.playlist_end_idx && to < self.playlist_end_idx {
            self.playlist_end_idx += 1;
        }
        self.playlist_end_idx = self.playlist_end_idx.min(self.tracks.len());
        if let Some(cur) = self.current_index {
            self.current_index = Some(if cur == from {
                to
            } else if from < cur && to >= cur {
                cur - 1
            } else if from > cur && to <= cur {
                cur + 1
            } else {
                cur
            });
        }
        true
    }

    pub fn remove_at(&mut self, index: usize) -> (bool, bool) {
        if index >= self.tracks.len() {
            return (false, false);
        }
        self.tracks.remove(index);
        if index < self.playlist_end_idx {
            self.playlist_end_idx -= 1;
        }
        self.playlist_end_idx = self.playlist_end_idx.min(self.tracks.len());
        let was_current = self.current_index == Some(index);
        if self.tracks.is_empty() {
            self.current_index = None;
            return (true, was_current);
        }
        if let Some(cur) = self.current_index {
            if index < cur {
                self.current_index = Some(cur - 1);
            } else if index == cur {
                self.current_index = Some(cur.min(self.tracks.len() - 1));
            }
        }
        (true, was_current)
    }

    pub fn next_with_mode(
        &mut self,
        shuffle: bool,
        repeat: RepeatMode,
        radio_enabled: bool,
    ) -> Option<Track> {
        let idx = self.current_index?;
        if repeat == RepeatMode::One {
            return self.current_track().cloned();
        }
        let active_len = if radio_enabled {
            self.tracks.len()
        } else {
            self.playlist_end_idx.min(self.tracks.len())
        };
        if active_len == 0 {
            return None;
        }
        let prev_track = self.tracks.get(idx).cloned();
        if idx + 1 < active_len {
            if let Some(prev) = prev_track {
                self.push_history(prev);
            }
            self.current_index = Some(idx + 1);
            self.current_track().cloned()
        } else if repeat == RepeatMode::All {
            if let Some(prev) = prev_track {
                self.push_history(prev);
            }
            if shuffle && active_len > 1 {
                let last_id = self.tracks[idx].id.clone();
                fisher_yates_shuffle(&mut self.tracks[..active_len]);
                if self.tracks[0].id == last_id {
                    self.tracks.swap(0, active_len - 1);
                }
            }
            self.current_index = Some(0);
            self.current_track().cloned()
        } else {
            None
        }
    }

    pub fn prev(&mut self) -> Option<Track> {
        if let Some(last_track) = self.history.pop() {
            if let Some(pos) = self.tracks.iter().position(|t| t.id == last_track.id) {
                self.current_index = Some(pos);
                return self.current_track().cloned();
            }
            let insert_idx = self.current_index.unwrap_or(0).min(self.tracks.len());
            self.tracks.insert(insert_idx, last_track);
            self.current_index = Some(insert_idx);
            return self.current_track().cloned();
        }
        let idx = self.current_index?;
        if idx > 0 {
            self.current_index = Some(idx - 1);
            self.current_track().cloned()
        } else {
            self.current_track().cloned()
        }
    }

    pub fn jump_to(&mut self, index: usize) -> Option<Track> {
        if index < self.tracks.len() {
            if self.current_index != Some(index)
                && let Some(prev) = self.current_track().cloned()
            {
                self.push_history(prev);
            }
            self.current_index = Some(index);
            self.current_track().cloned()
        } else {
            None
        }
    }
}

#[uniffi::export(callback_interface)]
pub trait EchoEventListener: Send + Sync {
    fn on_state_changed(&self, snapshot: UiStateSnapshot);
    fn on_playback_progress(&self, pos_ms: u64, duration_ms: u64, audio_level: f32);
    fn on_toast(&self, message: String, is_error: bool);
    fn on_error_banner(&self, summary: String, raw_detail: String);
}

#[derive(Clone, Debug)]
struct MutableState {
    home_status: LoadStateStatus,
    home_picks: Vec<Track>,
    home_recently_played: Vec<Track>,
    home_playlists: Vec<AlbumItem>,

    discover_status: LoadStateStatus,
    discover_latest: Vec<AlbumItem>,
    discover_artists: Vec<ArtistItem>,

    search_query: String,
    search_status: LoadStateStatus,
    search_results: SearchResults,
    search_filter: SearchFilterTab,
    search_history: Vec<String>,
    search_song_history: Vec<Track>,
    live_search_query: String,
    live_search_status: LoadStateStatus,
    live_search_results: SearchResults,
    live_search_suggestions: Vec<String>,
    include_youtube_videos: bool,

    saved_tracks: Vec<Track>,
    saved_albums: Vec<AlbumItem>,
    saved_track_ids: HashSet<String>,
    saved_album_ids: HashSet<String>,
    custom_playlists: Vec<CustomPlaylist>,
    downloaded_tracks: Vec<Track>,
    downloaded_track_ids: HashSet<String>,
    downloading_track_ids: HashSet<String>,
    active_downloads: Vec<ActiveDownload>,
    needs_reload_on_resume: bool,

    queue: QueueState,
    is_playing: bool,
    is_buffering: bool,
    position_ms: u64,
    duration_ms: u64,
    last_progress_at: Option<Instant>,
    recorded_play_track_id: Option<String>,

    volume: f32,
    muted: bool,
    shuffle: bool,
    repeat_mode: RepeatMode,
    radio_enabled: bool,
    crossfade_enabled: bool,
    crossfade_intensity: f32,
    game_mode: bool,
    last_expanded_tab: ExpandedTab,

    eq_settings: EqSettings,
    karaoke_settings: KaraokeSettings,
    karaoke_status: KaraokeRuntimeStatus,
    shader_settings: ShaderSettings,
    motion_settings: MotionSettings,
    lyrics_settings: LyricsSettings,
    ui_scale: f32,
    audio_focus_mode: AudioFocusMode,
    offline_mode: bool,
    stream_quality: AudioQuality,
    download_quality: AudioQuality,

    expanded_open: bool,
    lyrics_status: LoadStateStatus,
    lyrics: Option<LyricsData>,
    lyrics_track_id: Option<String>,
    lyrics_attempts: Vec<LyricsSourceAttempt>,

    radio_fetching: bool,
    radio_resume_on_append: bool,
    playback_seq: u64,
    radio_fetch_seq: u64,
    live_search_seq: u64,
    search_seq: u64,
    home_seq: u64,
    discover_seq: u64,
    metadata_seq: u64,
    lyrics_seq: u64,
}

impl MutableState {
    fn effective_position_ms(&self) -> u64 {
        if self.is_playing && !self.is_buffering {
            if let Some(at) = self.last_progress_at {
                let delta = at.elapsed().as_millis() as u64;
                return self.position_ms.saturating_add(delta).min(self.duration_ms.max(self.position_ms));
            }
        }
        self.position_ms
    }

    fn to_snapshot(&self) -> UiStateSnapshot {
        UiStateSnapshot {
            home_status: self.home_status.clone(),
            home_picks: self.home_picks.clone(),
            home_recently_played: self.home_recently_played.clone(),
            home_playlists: self.home_playlists.clone(),
            discover_status: self.discover_status.clone(),
            discover_latest: self.discover_latest.clone(),
            discover_artists: self.discover_artists.clone(),
            search_query: self.search_query.clone(),
            search_status: self.search_status.clone(),
            search_results: self.search_results.clone(),
            search_filter: self.search_filter,
            search_history: self.search_history.clone(),
            search_song_history: self.search_song_history.clone(),
            live_search_query: self.live_search_query.clone(),
            live_search_status: self.live_search_status.clone(),
            live_search_results: self.live_search_results.clone(),
            live_search_suggestions: self.live_search_suggestions.clone(),
            include_youtube_videos: self.include_youtube_videos,
            saved_tracks: self.saved_tracks.clone(),
            saved_albums: self.saved_albums.clone(),
            saved_track_ids: self.saved_track_ids.iter().cloned().collect(),
            saved_album_ids: self.saved_album_ids.iter().cloned().collect(),
            custom_playlists: self.custom_playlists.clone(),
            downloaded_tracks: self.downloaded_tracks.clone(),
            downloaded_track_ids: self.downloaded_track_ids.iter().cloned().collect(),
            downloading_track_ids: self.downloading_track_ids.iter().cloned().collect(),
            active_downloads: self.active_downloads.clone(),
            queue_tracks: self.queue.tracks.clone(),
            current_index: self.queue.current_index.map(|i| i as u32),
            playlist_end_idx: self.queue.playlist_end_idx as u32,
            current_track: self.queue.current_track().cloned(),
            is_playing: self.is_playing,
            is_buffering: self.is_buffering,
            position_ms: self.effective_position_ms(),
            duration_ms: self.duration_ms,
            volume: self.volume,
            muted: self.muted,
            shuffle: self.shuffle,
            repeat_mode: self.repeat_mode,
            radio_enabled: self.radio_enabled,
            crossfade_enabled: self.crossfade_enabled,
            crossfade_intensity: self.crossfade_intensity,
            game_mode: self.game_mode,
            last_expanded_tab: self.last_expanded_tab,
            eq_settings: self.eq_settings.to_bridge(),
            karaoke_settings: self.karaoke_settings,
            karaoke_status: self.karaoke_status.clone(),
            shader_settings: self.shader_settings,
            motion_settings: self.motion_settings,
            lyrics_settings: self.lyrics_settings.clone(),
            ui_scale: self.ui_scale,
            audio_focus_mode: self.audio_focus_mode,
            offline_mode: self.offline_mode,
            stream_quality: self.stream_quality,
            download_quality: self.download_quality,
            expanded_open: self.expanded_open,
            lyrics_status: self.lyrics_status.clone(),
            lyrics: self.lyrics.clone(),
            lyrics_track_id: self.lyrics_track_id.clone(),
            lyrics_attempts: self.lyrics_attempts.clone(),
        }
    }
}

struct TaskHandles {
    play_abort: Option<AbortHandle>,
    radio_abort: Option<AbortHandle>,
    live_search_abort: Option<AbortHandle>,
    search_abort: Option<AbortHandle>,
    prefetch_abort: Option<AbortHandle>,
    metadata_abort: Option<AbortHandle>,
    lyrics_abort: Option<AbortHandle>,
}

#[derive(uniffi::Object)]
pub struct EchoCore {
    runtime: Arc<Runtime>,
    ytm: Arc<YouTubeMusicService>,
    lyrics: Arc<LyricsService>,
    store: Arc<LocalStore>,
    audio: AudioHandle,
    http: Client,
    listener: Arc<Box<dyn EchoEventListener>>,
    state: Arc<RwLock<MutableState>>,
    tasks: Arc<Mutex<TaskHandles>>,
    download_cancels: Arc<Mutex<HashMap<String, Arc<AtomicBool>>>>,
    progress_mode: Arc<AtomicU8>,
    is_metered: Arc<AtomicBool>,
    is_battery_saver: Arc<AtomicBool>,
    is_network_offline: Arc<AtomicBool>,
    shutdown_flag: Arc<AtomicBool>,
}

impl Drop for EchoCore {
    fn drop(&mut self) {
        self.shutdown_flag.store(true, Ordering::Release);
        self.audio.send(AudioCommand::Shutdown);
    }
}

#[uniffi::export]
impl EchoCore {
    #[uniffi::constructor]
    pub fn new(
        data_dir: String,
        cache_dir: String,
        temp_dir: String,
        listener: Box<dyn EchoEventListener>,
    ) -> Result<Arc<Self>, EchoBridgeError> {
        let data_path = Path::new(&data_dir).to_path_buf();
        let cache_path = Path::new(&cache_dir).to_path_buf();
        let temp_path = Path::new(&temp_dir).to_path_buf();
        temp::init_paths(data_path.clone(), cache_path.clone(), temp_path);
        temp::sweep_on_startup();
        install_rust_panic_logger(data_path.join("crash_reports"));

        // Mobile optimization: cap Tokio workers to 3 threads instead of spawning per-core stacks.
        let runtime = Arc::new(
            tokio::runtime::Builder::new_multi_thread()
                .worker_threads(3)
                .thread_name("echo-tokio")
                .enable_all()
                .build()
                .map_err(|e| EchoBridgeError::Message(e.to_string()))?,
        );

        let store = Arc::new(LocalStore::open_at(&data_path)?);
        let ytm = Arc::new(YouTubeMusicService::new(Some(&cache_path))?);
        let lyrics = Arc::new(LyricsService::new(Arc::clone(&store), Arc::clone(&ytm)));
        let (audio_tx, audio_rx) = tokio::sync::mpsc::unbounded_channel();
        let audio = AudioHandle::spawn(runtime.clone(), audio_tx);

        let http = Client::builder()
            .timeout(Duration::from_secs(12))
            .build()
            .unwrap_or_else(|_| Client::new());

        let initial = load_initial_state(&store);
        audio.send(AudioCommand::SetVolume(if initial.muted {
            0.0
        } else {
            initial.volume
        }));
        audio.send(AudioCommand::SetCrossfade {
            enabled: initial.crossfade_enabled,
            intensity: initial.crossfade_intensity,
        });
        audio.set_eq(initial.eq_settings.clone());
        audio.set_karaoke(initial.karaoke_settings);

        let core = Arc::new(Self {
            runtime: runtime.clone(),
            ytm,
            lyrics,
            store,
            audio,
            http,
            listener: Arc::new(listener),
            state: Arc::new(RwLock::new(initial)),
            tasks: Arc::new(Mutex::new(TaskHandles {
                play_abort: None,
                radio_abort: None,
                live_search_abort: None,
                search_abort: None,
                prefetch_abort: None,
                metadata_abort: None,
                lyrics_abort: None,
            })),
            download_cancels: Arc::new(Mutex::new(HashMap::new())),
            progress_mode: Arc::new(AtomicU8::new(progress_mode_to_u8(
                ProgressThrottleMode::Browse4Hz,
            ))),
            is_metered: Arc::new(AtomicBool::new(false)),
            is_battery_saver: Arc::new(AtomicBool::new(false)),
            is_network_offline: Arc::new(AtomicBool::new(false)),
            shutdown_flag: Arc::new(AtomicBool::new(false)),
        });

        spawn_audio_event_loop(Arc::clone(&core), audio_rx);
        core.emit_snapshot();
        Ok(core)
    }

    pub fn snapshot(&self) -> UiStateSnapshot {
        self.state.read().to_snapshot()
    }

    pub fn set_progress_mode(&self, mode: ProgressThrottleMode) {
        self.progress_mode
            .store(progress_mode_to_u8(mode), Ordering::Relaxed);
    }

    pub fn set_expanded_open(self: &Arc<Self>, open: bool) {
        let should_fetch = {
            let mut s = self.state.write();
            s.expanded_open = open;
            if open {
                if let Some(track) = s.queue.current_track() {
                    let same_track = s.lyrics_track_id.as_deref() == Some(track.id.as_str());
                    let already_handled = same_track
                        && (s.lyrics.is_some()
                            || matches!(s.lyrics_status, LoadStateStatus::Loading)
                            || (matches!(s.lyrics_status, LoadStateStatus::Idle)
                                && !s.lyrics_attempts.is_empty()));
                    !already_handled
                } else {
                    false
                }
            } else {
                false
            }
        };
        self.emit_snapshot();
        if should_fetch {
            self.fetch_lyrics_for_current(false, None);
        }
    }

    pub fn fetch_lyrics_for_current(
        self: &Arc<Self>,
        force_refresh: bool,
        target_source: Option<LyricsSource>,
    ) {
        let (track, seq, cfg, offline_mode) = {
            let mut s = self.state.write();
            let Some(track) = s.queue.current_track().cloned() else {
                s.lyrics = None;
                s.lyrics_status = LoadStateStatus::Idle;
                s.lyrics_track_id = None;
                s.lyrics_attempts.clear();
                drop(s);
                self.emit_snapshot();
                return;
            };
            s.lyrics_seq = s.lyrics_seq.wrapping_add(1);
            s.lyrics_track_id = Some(track.id.clone());
            s.lyrics_status = LoadStateStatus::Loading;
            if target_source.is_none() {
                s.lyrics_attempts.clear();
            }
            if force_refresh && target_source.is_none() {
                s.lyrics = None;
            }
            (track, s.lyrics_seq, s.lyrics_settings.clone(), s.offline_mode)
        };
        self.emit_snapshot();

        let is_targeted = target_source.is_some();
        let core = Arc::clone(self);
        let task = self.runtime.spawn(async move {
            let options = LyricsFetchOptions {
                force_refresh,
                target_source,
                cache_only: offline_mode,
                ..Default::default()
            };
            let res = core
                .lyrics
                .fetch_lyrics_with_options(
                    &track.id,
                    &track.title,
                    &track.artist,
                    track.duration_secs,
                    &cfg.source_order,
                    options,
                )
                .await;

            // Emit fetched lyrics immediately so the UI never stays stuck on "Loading..."
            // while optional translation/romanization runs in the background.
            let fetched_data_for_enhance = {
                let mut s = core.state.write();
                if s.lyrics_seq != seq {
                    return;
                }
                match res {
                    Ok(outcome) => {
                        if is_targeted {
                            for (src, status) in outcome.attempts {
                                if let Some(existing) = s
                                    .lyrics_attempts
                                    .iter_mut()
                                    .find(|a| a.source == src)
                                {
                                    existing.status = status;
                                } else {
                                    s.lyrics_attempts.push(LyricsSourceAttempt {
                                        source: src,
                                        status,
                                    });
                                }
                            }
                        } else {
                            s.lyrics_attempts = outcome
                                .attempts
                                .into_iter()
                                .map(|(source, status)| LyricsSourceAttempt { source, status })
                                .collect();
                        }
                        match outcome.data {
                            Some(data) => {
                                s.lyrics = Some(data.clone());
                                s.lyrics_status = LoadStateStatus::Loaded;
                                Some(data)
                            }
                            None => {
                                s.lyrics = None;
                                s.lyrics_status = LoadStateStatus::Idle;
                                None
                            }
                        }
                    }
                    Err(err) => {
                        s.lyrics = None;
                        s.lyrics_status = LoadStateStatus::Error {
                            message: err.to_string(),
                        };
                        None
                    }
                }
            };
            core.emit_snapshot();

            if let Some(data) = fetched_data_for_enhance
                && !offline_mode
                && (cfg.translate_lyrics || cfg.romanize_lyrics)
            {
                let enhanced = core
                    .lyrics
                    .enhance_lyrics(
                        data,
                        &cfg.translation_lang,
                        cfg.translate_lyrics,
                        cfg.romanize_lyrics,
                    )
                    .await;
                let updated = {
                    let mut s = core.state.write();
                    if s.lyrics_seq == seq {
                        s.lyrics = Some(enhanced);
                        true
                    } else {
                        false
                    }
                };
                if updated {
                    core.emit_snapshot();
                }
            }
        });
        if let Some(prev) = self.tasks.lock().lyrics_abort.replace(task.abort_handle()) {
            prev.abort();
        }
    }

    pub fn set_network_policy(&self, is_metered: bool, is_battery_saver: bool) {
        self.is_metered.store(is_metered, Ordering::Relaxed);
        self.is_battery_saver
            .store(is_battery_saver, Ordering::Relaxed);
    }

    pub fn set_network_offline(&self, is_offline: bool) {
        let prev = self.is_network_offline.swap(is_offline, Ordering::Relaxed);
        if is_offline && !prev {
            if let Some(prev_task) = self.tasks.lock().radio_abort.take() {
                prev_task.abort();
            }
            let truncated = {
                let mut s = self.state.write();
                s.radio_fetching = false;
                if s.radio_resume_on_append {
                    s.radio_resume_on_append = false;
                    s.is_buffering = false;
                }
                s.queue.truncate_radio_tail()
            };
            if truncated {
                self.emit_snapshot();
            }
        }
    }

    pub fn set_focus_duck_gain(&self, gain: f32) {
        self.audio
            .send(AudioCommand::SetFocusDuckGain(gain.clamp(0.0, 1.0)));
    }

    pub fn set_audio_output_device(&self, device_id: i32) {
        self.audio.send(AudioCommand::SetOutputDevice(device_id));
    }

    pub fn load_home(self: &Arc<Self>, force_refresh: bool) {
        let seq = {
            let mut s = self.state.write();
            s.home_seq = s.home_seq.wrapping_add(1);
            if !force_refresh && matches!(s.home_status, LoadStateStatus::Loaded) && !s.home_picks.is_empty() {
                return;
            }
            s.home_status = LoadStateStatus::Loading;
            s.home_seq
        };
        self.emit_snapshot();

        let core = Arc::clone(self);
        self.runtime.spawn(async move {
            let dismissed = core.store.list_dismissed_home_tracks().unwrap_or_default();
            let top_played = core.store.top_played_tracks(5).unwrap_or_default();
            let recent = core.store.recently_played_tracks(12).unwrap_or_default();
            let recent_filtered: Vec<Track> = recent
                .into_iter()
                .filter(|t| !dismissed.contains(&t.id))
                .collect();

            if !force_refresh
                && let Some((cached_tracks, cached_playlists)) =
                    core.store.get_cached_home_feeds(HOME_CACHE_TTL_SECS)
            {
                let mut merged = merge_home_picks(&top_played, &cached_tracks, &dismissed);
                if merged.is_empty() {
                    merged = cached_tracks;
                }
                let mut s = core.state.write();
                if s.home_seq != seq {
                    return;
                }
                s.home_picks = merged;
                s.home_recently_played = recent_filtered;
                s.home_playlists = cached_playlists;
                s.home_status = LoadStateStatus::Loaded;
                drop(s);
                core.emit_snapshot();
                return;
            }

            match core.ytm.fetch_home_feeds().await {
                Ok((tracks, playlists)) => {
                    let _ = core.store.put_cached_home_feeds(&tracks, &playlists);
                    let merged = merge_home_picks(&top_played, &tracks, &dismissed);
                    let mut s = core.state.write();
                    if s.home_seq != seq {
                        return;
                    }
                    s.home_picks = merged;
                    s.home_recently_played = recent_filtered;
                    s.home_playlists = playlists;
                    s.home_status = LoadStateStatus::Loaded;
                    drop(s);
                    core.emit_snapshot();
                }
                Err(err) => {
                    let mut s = core.state.write();
                    if s.home_seq != seq {
                        return;
                    }
                    if let Some((cached_tracks, cached_playlists)) =
                        core.store.get_cached_home_feeds(i64::MAX)
                    {
                        let mut merged = merge_home_picks(&top_played, &cached_tracks, &dismissed);
                        if merged.is_empty() {
                            merged = cached_tracks;
                        }
                        s.home_picks = merged;
                        s.home_recently_played = recent_filtered;
                        s.home_playlists = cached_playlists;
                        s.home_status = LoadStateStatus::Loaded;
                    } else if !top_played.is_empty() {
                        s.home_picks = top_played
                            .into_iter()
                            .filter(|t| !dismissed.contains(&t.id))
                            .collect();
                        s.home_recently_played = recent_filtered;
                        s.home_status = LoadStateStatus::Loaded;
                    } else {
                        s.home_status = LoadStateStatus::Error {
                            message: err.to_string(),
                        };
                    }
                    drop(s);
                    core.emit_snapshot();
                }
            }
        });
    }

    pub fn load_discover(self: &Arc<Self>) {
        self.load_discover_inner(false);
    }

    pub fn refresh_discover(self: &Arc<Self>) {
        self.load_discover_inner(true);
    }

    fn load_discover_inner(self: &Arc<Self>, force_refresh: bool) {
        let seq = {
            let mut s = self.state.write();
            s.discover_seq = s.discover_seq.wrapping_add(1);
            if !force_refresh
                && matches!(s.discover_status, LoadStateStatus::Loaded)
                && !s.discover_latest.is_empty()
            {
                return;
            }
            s.discover_status = LoadStateStatus::Loading;
            s.discover_seq
        };
        self.emit_snapshot();

        let core = Arc::clone(self);
        self.runtime.spawn(async move {
            if !force_refresh
                && let Some((cached_albums, cached_artists)) =
                    core.store.get_cached_discover_feeds(HOME_CACHE_TTL_SECS)
                && !cached_albums.is_empty()
            {
                let mut s = core.state.write();
                if s.discover_seq != seq {
                    return;
                }
                s.discover_latest = cached_albums;
                s.discover_artists = cached_artists;
                s.discover_status = LoadStateStatus::Loaded;
                drop(s);
                core.emit_snapshot();
                return;
            }

            match core.ytm.fetch_discover_feeds().await {
                Ok((albums, artists)) => {
                    let _ = core.store.put_cached_discover_feeds(&albums, &artists);
                    let mut s = core.state.write();
                    if s.discover_seq != seq {
                        return;
                    }
                    s.discover_latest = albums;
                    s.discover_artists = artists;
                    s.discover_status = LoadStateStatus::Loaded;
                    drop(s);
                    core.emit_snapshot();
                }
                Err(err) => {
                    let mut s = core.state.write();
                    if s.discover_seq != seq {
                        return;
                    }
                    if let Some((cached_albums, cached_artists)) =
                        core.store.get_cached_discover_feeds(i64::MAX)
                        && (!cached_albums.is_empty() || !cached_artists.is_empty())
                    {
                        s.discover_latest = cached_albums;
                        s.discover_artists = cached_artists;
                        s.discover_status = LoadStateStatus::Loaded;
                    } else {
                        s.discover_status = LoadStateStatus::Error {
                            message: err.to_string(),
                        };
                    }
                    drop(s);
                    core.emit_snapshot();
                }
            }
        });
    }

    pub fn live_search(self: &Arc<Self>, query: String) {
        let sanitized = sanitize_search_query(&query);
        let (seq, include_videos, local_matches, offline_mode) = {
            let mut s = self.state.write();
            s.live_search_query = sanitized.clone();
            s.live_search_seq = s.live_search_seq.wrapping_add(1);
            if sanitized.chars().count() < 2 {
                s.live_search_status = LoadStateStatus::Idle;
                s.live_search_results = SearchResults::default();
                s.live_search_suggestions.clear();
                drop(s);
                self.emit_snapshot();
                return;
            }
            let lower = sanitized.to_lowercase();
            let local: Vec<String> = s
                .search_history
                .iter()
                .filter(|h| h.to_lowercase().contains(&lower))
                .take(3)
                .cloned()
                .collect();
            if s.offline_mode {
                let songs: Vec<Track> = s
                    .downloaded_tracks
                    .iter()
                    .filter(|t| {
                        t.title.to_lowercase().contains(&lower)
                            || t.artist.to_lowercase().contains(&lower)
                            || t.album
                                .as_deref()
                                .is_some_and(|a| a.to_lowercase().contains(&lower))
                    })
                    .cloned()
                    .collect();
                let mut sugs = local;
                for t in &songs {
                    if !sugs.iter().any(|existing| existing.eq_ignore_ascii_case(&t.title)) {
                        sugs.push(t.title.clone());
                    }
                    if sugs.len() >= 6 {
                        break;
                    }
                }
                s.live_search_suggestions = sugs;
                s.live_search_results = SearchResults {
                    songs,
                    ..Default::default()
                };
                s.live_search_status = LoadStateStatus::Loaded;
                drop(s);
                self.emit_snapshot();
                return;
            }
            s.live_search_suggestions = local.clone();
            s.live_search_status = LoadStateStatus::Loading;
            (s.live_search_seq, s.include_youtube_videos, local, s.offline_mode)
        };
        let _ = offline_mode;
        self.emit_snapshot();

        // Fast concurrent suggestion fetch (does not wait for full search).
        let core_sug = Arc::clone(self);
        let q_sug = sanitized.clone();
        self.runtime.spawn(async move {
            tokio::time::sleep(Duration::from_millis(80)).await;
            if core_sug.state.read().live_search_seq != seq {
                return;
            }
            let remote = core_sug.ytm.search_suggestions(&q_sug).await;
            if remote.is_empty() {
                return;
            }
            let mut s = core_sug.state.write();
            if s.live_search_seq != seq {
                return;
            }
            let mut merged = local_matches;
            for item in remote {
                if !merged.iter().any(|existing| existing.eq_ignore_ascii_case(&item)) {
                    merged.push(item);
                }
                if merged.len() >= 8 {
                    break;
                }
            }
            s.live_search_suggestions = merged;
            drop(s);
            core_sug.emit_snapshot();
        });

        let core = Arc::clone(self);
        let task = self.runtime.spawn(async move {
            tokio::time::sleep(Duration::from_millis(280)).await;
            if core.state.read().live_search_seq != seq {
                return;
            }
            match core.ytm.search(&sanitized, include_videos).await {
                Ok(res) => {
                    let mut s = core.state.write();
                    if s.live_search_seq != seq {
                        return;
                    }
                    s.live_search_results = res;
                    s.live_search_status = LoadStateStatus::Loaded;
                    drop(s);
                    core.emit_snapshot();
                }
                Err(err) => {
                    let mut s = core.state.write();
                    if s.live_search_seq != seq {
                        return;
                    }
                    s.live_search_status = LoadStateStatus::Error {
                        message: err.to_string(),
                    };
                    drop(s);
                    core.emit_snapshot();
                }
            }
        });
        if let Some(prev) = self.tasks.lock().live_search_abort.replace(task.abort_handle()) {
            prev.abort();
        }
    }

    pub fn submit_search(self: &Arc<Self>, query: String) {
        let sanitized = sanitize_search_query(&query);
        if sanitized.is_empty() {
            return;
        }
        let (seq, include_videos) = {
            let mut s = self.state.write();
            s.search_query = sanitized.clone();
            s.search_filter = SearchFilterTab::All;
            s.search_seq = s.search_seq.wrapping_add(1);
            s.search_history.retain(|h| !h.eq_ignore_ascii_case(&sanitized));
            s.search_history.insert(0, sanitized.clone());
            s.search_history.truncate(MAX_SEARCH_HISTORY);
            if let Ok(json) = serde_json::to_string(&s.search_history) {
                let _ = self.store.set_setting("search_history", &json);
            }
            if s.offline_mode {
                let lower = sanitized.to_lowercase();
                let songs: Vec<Track> = s
                    .downloaded_tracks
                    .iter()
                    .filter(|t| {
                        t.title.to_lowercase().contains(&lower)
                            || t.artist.to_lowercase().contains(&lower)
                            || t.album
                                .as_deref()
                                .is_some_and(|a| a.to_lowercase().contains(&lower))
                    })
                    .cloned()
                    .collect();
                s.search_results = SearchResults {
                    songs,
                    ..Default::default()
                };
                s.search_status = LoadStateStatus::Loaded;
                drop(s);
                self.emit_snapshot();
                return;
            }
            s.search_status = LoadStateStatus::Loading;
            (s.search_seq, s.include_youtube_videos)
        };
        self.emit_snapshot();

        let core = Arc::clone(self);
        let task = self.runtime.spawn(async move {
            match core.ytm.search(&sanitized, include_videos).await {
                Ok(res) => {
                    let mut s = core.state.write();
                    if s.search_seq != seq {
                        return;
                    }
                    s.search_results = res;
                    s.search_status = LoadStateStatus::Loaded;
                    drop(s);
                    core.emit_snapshot();
                }
                Err(err) => {
                    let mut s = core.state.write();
                    if s.search_seq != seq {
                        return;
                    }
                    s.search_status = LoadStateStatus::Error {
                        message: err.to_string(),
                    };
                    drop(s);
                    core.emit_snapshot();
                }
            }
        });
        if let Some(prev) = self.tasks.lock().search_abort.replace(task.abort_handle()) {
            prev.abort();
        }
    }

    pub fn set_search_filter(&self, filter: SearchFilterTab) {
        self.state.write().search_filter = filter;
        self.emit_snapshot();
    }

    pub fn remove_search_history_item(&self, query: String) {
        let mut s = self.state.write();
        s.search_history.retain(|h| h != &query);
        if let Ok(json) = serde_json::to_string(&s.search_history) {
            let _ = self.store.set_setting("search_history", &json);
        }
        drop(s);
        self.emit_snapshot();
    }

    pub fn clear_search_history(&self) {
        let mut s = self.state.write();
        s.search_history.clear();
        let _ = self.store.set_setting("search_history", "[]");
        drop(s);
        self.emit_snapshot();
    }

    pub fn set_include_youtube_videos(self: &Arc<Self>, enabled: bool) {
        let active_query = {
            let mut s = self.state.write();
            s.include_youtube_videos = enabled;
            let _ = self
                .store
                .set_setting("include_youtube_videos", if enabled { "1" } else { "0" });
            if !s.search_query.is_empty() {
                Some(s.search_query.clone())
            } else {
                None
            }
        };
        self.emit_snapshot();
        if let Some(q) = active_query {
            self.submit_search(q);
        }
    }

    pub fn play_track_with_radio(self: &Arc<Self>, track: Track) {
        let radio_enabled = {
            let mut s = self.state.write();
            s.queue.play_list(vec![track.clone()], 0);
            let radio = s.radio_enabled && !self.is_effective_offline(&s);
            if s.shuffle {
                s.queue.set_shuffled(true, radio);
            }
            radio
        };
        self.start_playback_for_current(false);
        if radio_enabled {
            self.ensure_infinite_radio(Some(track));
        }
    }

    pub fn play_collection_at(
        self: &Arc<Self>,
        tracks: Vec<Track>,
        index: u32,
        is_playlist: bool,
        shuffle: bool,
    ) {
        if tracks.is_empty() {
            return;
        }
        let seed_track = tracks.last().cloned();
        let radio_enabled = {
            let mut s = self.state.write();
            s.queue.play_list(tracks, index as usize);
            s.shuffle = shuffle;
            let _ = self
                .store
                .set_setting("shuffle", if shuffle { "1" } else { "0" });
            let radio = s.radio_enabled && !self.is_effective_offline(&s);
            if shuffle {
                s.queue.set_shuffled(true, radio);
            }
            radio
        };
        self.start_playback_for_current(false);
        if radio_enabled && !is_playlist {
            self.ensure_infinite_radio(seed_track);
        }
    }

    pub fn toggle_play_pause(self: &Arc<Self>) {
        let action = {
            let mut s = self.state.write();
            if s.is_buffering {
                s.playback_seq = s.playback_seq.wrapping_add(1);
                s.is_buffering = false;
                s.is_playing = false;
                s.last_progress_at = None;
                s.needs_reload_on_resume = s.queue.current_track().is_some();
                1
            } else if s.needs_reload_on_resume && !s.is_playing && s.queue.current_track().is_some()
            {
                s.needs_reload_on_resume = false;
                2
            } else {
                0
            }
        };
        match action {
            1 => {
                if let Some(prev) = self.tasks.lock().play_abort.take() {
                    prev.abort();
                }
                self.audio.send(AudioCommand::Stop);
                self.emit_snapshot();
            }
            2 => {
                self.start_playback_for_current(false);
            }
            _ => {
                self.audio.send(AudioCommand::TogglePlayPause);
            }
        }
    }

    pub fn stop(&self) {
        if let Some(prev) = self.tasks.lock().play_abort.take() {
            prev.abort();
        }
        self.audio.send(AudioCommand::Stop);
        {
            let mut s = self.state.write();
            s.playback_seq = s.playback_seq.wrapping_add(1);
            s.is_playing = false;
            s.is_buffering = false;
            s.last_progress_at = None;
            s.recorded_play_track_id = None;
            s.needs_reload_on_resume = false;
        }
        self.emit_snapshot();
    }

    pub fn pause(&self) {
        self.audio.send(AudioCommand::Pause);
    }

    pub fn resume(self: &Arc<Self>) {
        let should_reload = {
            let mut s = self.state.write();
            if s.queue.current_track().is_some()
                && (s.needs_reload_on_resume || (!s.is_playing && !s.is_buffering && s.position_ms == 0))
            {
                s.needs_reload_on_resume = false;
                true
            } else {
                false
            }
        };
        if should_reload {
            self.start_playback_for_current(false);
        } else {
            self.audio.send(AudioCommand::Resume);
        }
    }

    pub fn next_track(self: &Arc<Self>) {
        let next = {
            let mut s = self.state.write();
            let shuffle = s.shuffle;
            let radio = s.radio_enabled && !self.is_effective_offline(&s);
            let repeat = if s.repeat_mode == RepeatMode::One {
                RepeatMode::All
            } else {
                s.repeat_mode
            };
            s.queue.next_with_mode(shuffle, repeat, radio)
        };
        if next.is_some() {
            self.start_playback_for_current(false);
            self.maybe_top_up_radio();
        } else {
            let radio_seed = {
                let mut s = self.state.write();
                s.is_playing = false;
                s.position_ms = 0;
                let effective_radio = s.radio_enabled && !self.is_effective_offline(&s);
                if effective_radio {
                    s.is_buffering = true;
                    s.radio_resume_on_append = true;
                    s.queue.current_track().cloned()
                } else {
                    s.is_buffering = false;
                    s.radio_resume_on_append = false;
                    None
                }
            };
            self.audio.send(AudioCommand::Stop);
            self.emit_snapshot();
            if let Some(seed) = radio_seed {
                self.ensure_infinite_radio(Some(seed));
            }
        }
    }

    pub fn prev_track(self: &Arc<Self>) {
        let pos_ms = self.state.read().effective_position_ms();
        if pos_ms > 3500 {
            self.seek_to(0);
            return;
        }
        let prev = self.state.write().queue.prev();
        if prev.is_some() {
            self.start_playback_for_current(false);
        }
    }

    pub fn seek_to(&self, position_ms: u64) {
        let dur_ms = self.state.read().duration_ms;
        let clamped = if dur_ms > 0 {
            position_ms.min(dur_ms)
        } else {
            position_ms
        };
        {
            let mut s = self.state.write();
            s.position_ms = clamped;
            s.last_progress_at = Some(Instant::now());
        }
        self.audio
            .send(AudioCommand::Seek(Duration::from_millis(clamped)));
        self.emit_snapshot();
    }

    pub fn jump_queue(self: &Arc<Self>, index: u32) {
        let jumped = self.state.write().queue.jump_to(index as usize);
        if jumped.is_some() {
            self.start_playback_for_current(false);
            self.maybe_top_up_radio();
        }
    }

    pub fn move_queue_track(self: &Arc<Self>, from_idx: u32, to_idx: u32) {
        if self
            .state
            .write()
            .queue
            .move_track(from_idx as usize, to_idx as usize)
        {
            self.emit_snapshot();
            self.schedule_prefetch();
        }
    }

    pub fn insert_play_next(self: &Arc<Self>, track: Track) {
        self.state.write().queue.insert_play_next(vec![track]);
        self.emit_snapshot();
        self.schedule_prefetch();
        self.listener
            .on_toast("Added to Play Next".to_string(), false);
    }

    pub fn add_to_queue(self: &Arc<Self>, track: Track) {
        self.state.write().queue.enqueue_user_track(track);
        self.emit_snapshot();
        self.schedule_prefetch();
        self.listener.on_toast("Added to queue".to_string(), false);
    }

    pub fn remove_from_queue(self: &Arc<Self>, index: u32) {
        let (removed, was_current) = self.state.write().queue.remove_at(index as usize);
        if !removed {
            return;
        }
        if was_current {
            if self.state.read().queue.current_track().is_some() {
                self.start_playback_for_current(false);
            } else {
                self.audio.send(AudioCommand::Stop);
                let mut s = self.state.write();
                s.is_playing = false;
                s.is_buffering = false;
                s.position_ms = 0;
                drop(s);
                self.emit_snapshot();
            }
        } else {
            self.emit_snapshot();
            self.schedule_prefetch();
        }
    }

    pub fn set_shuffle(self: &Arc<Self>, enabled: bool) {
        {
            let mut s = self.state.write();
            s.shuffle = enabled;
            let radio = s.radio_enabled;
            s.queue.set_shuffled(enabled, radio);
            let _ = self
                .store
                .set_setting("shuffle", if enabled { "1" } else { "0" });
        }
        self.emit_snapshot();
        self.schedule_prefetch();
    }

    pub fn cycle_repeat_mode(&self) {
        {
            let mut s = self.state.write();
            s.repeat_mode = match s.repeat_mode {
                RepeatMode::Off => RepeatMode::All,
                RepeatMode::All => RepeatMode::One,
                RepeatMode::One => RepeatMode::Off,
            };
            if let Ok(json) = serde_json::to_string(&s.repeat_mode) {
                let _ = self.store.set_setting("repeat_mode", &json);
            }
        }
        self.emit_snapshot();
    }

    pub fn set_radio_enabled(self: &Arc<Self>, enabled: bool) {
        {
            let mut s = self.state.write();
            s.radio_enabled = enabled;
            let _ = self
                .store
                .set_setting("radio_enabled", if enabled { "1" } else { "0" });
        }
        self.emit_snapshot();
        if enabled {
            self.maybe_top_up_radio();
        }
    }

    pub fn set_volume(&self, volume: f32) {
        let clamped = volume.clamp(0.0, 1.0);
        let muted = clamped <= 0.001;
        {
            let mut s = self.state.write();
            s.volume = clamped;
            s.muted = muted;
            let _ = self.store.set_setting("volume", &format!("{clamped:.3}"));
            let _ = self
                .store
                .set_setting("muted", if muted { "1" } else { "0" });
        }
        self.audio
            .send(AudioCommand::SetVolume(if muted { 0.0 } else { clamped }));
        self.emit_snapshot();
    }

    pub fn toggle_mute(&self) {
        let effective = {
            let mut s = self.state.write();
            s.muted = !s.muted;
            let _ = self
                .store
                .set_setting("muted", if s.muted { "1" } else { "0" });
            if s.muted { 0.0 } else { s.volume }
        };
        self.audio.send(AudioCommand::SetVolume(effective));
        self.emit_snapshot();
    }

    pub fn toggle_save_track(&self, track: Track) {
        let is_saved = {
            let mut s = self.state.write();
            if s.saved_track_ids.contains(&track.id) {
                s.saved_track_ids.remove(&track.id);
                s.saved_tracks.retain(|t| t.id != track.id);
                let _ = self.store.remove_saved_track(&track.id);
                false
            } else {
                s.saved_track_ids.insert(track.id.clone());
                s.saved_tracks.insert(0, track.clone());
                let _ = self.store.save_track(&track);
                true
            }
        };
        self.emit_snapshot();
        self.listener.on_toast(
            if is_saved {
                "Saved to Library".to_string()
            } else {
                "Removed from Saved".to_string()
            },
            false,
        );
    }

    pub fn toggle_save_album(&self, album: AlbumItem) {
        {
            let mut s = self.state.write();
            if s.saved_album_ids.contains(&album.id) {
                s.saved_album_ids.remove(&album.id);
                s.saved_albums.retain(|a| a.id != album.id);
                let _ = self.store.remove_saved_album(&album.id);
            } else {
                s.saved_album_ids.insert(album.id.clone());
                s.saved_albums.insert(0, album);
                let _ = self.store.save_album(&s.saved_albums[0]);
            }
        }
        self.emit_snapshot();
    }

    pub fn create_custom_playlist(&self, name: String) -> CustomPlaylist {
        self.create_custom_playlist_with_track(name, None)
    }

    pub fn create_custom_playlist_with_track(
        &self,
        name: String,
        initial_track: Option<Track>,
    ) -> CustomPlaylist {
        let now_ms = std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .map(|d| d.as_millis() as i64)
            .unwrap_or(0);
        let now_secs = now_ms / 1000;
        let trimmed = name.trim();
        let final_name = if trimmed.is_empty() {
            "New Playlist".to_string()
        } else {
            trimmed.to_string()
        };
        let has_initial = initial_track.is_some();
        let tracks = initial_track.into_iter().collect();
        let playlist = CustomPlaylist {
            id: format!("local-pl-{now_ms}"),
            name: final_name,
            cover_url: None,
            tracks,
            created_at: now_secs,
            updated_at: now_secs,
        };
        {
            let mut s = self.state.write();
            s.custom_playlists.insert(0, playlist.clone());
        }
        let _ = self.store.save_custom_playlist(&playlist);
        self.emit_snapshot();
        self.listener.on_toast(
            if has_initial {
                "Playlist created & song added".to_string()
            } else {
                "Playlist created".to_string()
            },
            false,
        );
        playlist
    }

    pub fn rename_custom_playlist(&self, playlist_id: String, new_name: String) {
        let trimmed = new_name.trim();
        if trimmed.is_empty() {
            return;
        }
        let now_secs = std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .map(|d| d.as_secs() as i64)
            .unwrap_or(0);
        let updated = {
            let mut s = self.state.write();
            if let Some(pl) = s.custom_playlists.iter_mut().find(|p| p.id == playlist_id) {
                pl.name = trimmed.to_string();
                pl.updated_at = now_secs;
                Some(pl.clone())
            } else {
                None
            }
        };
        if let Some(pl) = updated {
            let _ = self.store.save_custom_playlist(&pl);
            self.emit_snapshot();
            self.listener
                .on_toast("Playlist renamed".to_string(), false);
        }
    }

    pub fn delete_custom_playlist(&self, playlist_id: String) {
        let removed = {
            let mut s = self.state.write();
            let before = s.custom_playlists.len();
            s.custom_playlists.retain(|p| p.id != playlist_id);
            s.custom_playlists.len() < before
        };
        if removed {
            let _ = self.store.delete_custom_playlist(&playlist_id);
            self.emit_snapshot();
            self.listener
                .on_toast("Playlist deleted".to_string(), false);
        }
    }

    pub fn add_track_to_playlist(&self, playlist_id: String, track: Track) {
        let now_secs = std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .map(|d| d.as_secs() as i64)
            .unwrap_or(0);
        let (updated, added) = {
            let mut s = self.state.write();
            if let Some(pl) = s.custom_playlists.iter_mut().find(|p| p.id == playlist_id) {
                let already = pl.tracks.iter().any(|t| t.id == track.id);
                if !already {
                    pl.tracks.push(track);
                    pl.updated_at = now_secs;
                }
                (Some(pl.clone()), !already)
            } else {
                (None, false)
            }
        };
        if let Some(pl) = updated {
            if added {
                let _ = self.store.save_custom_playlist(&pl);
                self.emit_snapshot();
                self.listener
                    .on_toast("Added to playlist".to_string(), false);
            } else {
                self.listener
                    .on_toast("Already in playlist".to_string(), false);
            }
        }
    }

    pub fn remove_track_from_playlist(&self, playlist_id: String, track_id: String) {
        let now_secs = std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .map(|d| d.as_secs() as i64)
            .unwrap_or(0);
        let updated = {
            let mut s = self.state.write();
            if let Some(pl) = s.custom_playlists.iter_mut().find(|p| p.id == playlist_id) {
                let before = pl.tracks.len();
                pl.tracks.retain(|t| t.id != track_id);
                if pl.tracks.len() < before {
                    pl.updated_at = now_secs;
                    Some(pl.clone())
                } else {
                    None
                }
            } else {
                None
            }
        };
        if let Some(pl) = updated {
            let _ = self.store.save_custom_playlist(&pl);
            self.emit_snapshot();
            self.listener
                .on_toast("Removed from playlist".to_string(), false);
        }
    }

    pub fn remove_home_track(&self, track_id: String) {
        {
            let mut s = self.state.write();
            s.home_picks.retain(|t| t.id != track_id);
            s.home_recently_played.retain(|t| t.id != track_id);
        }
        let _ = self.store.remove_play_history(&track_id);
        let _ = self.store.dismiss_home_track(&track_id);
        self.emit_snapshot();
    }

    pub fn open_collection(&self, item: AlbumItem) -> Result<Vec<Track>, EchoBridgeError> {
        if item.id.starts_with("local-pl-") {
            let s = self.state.read();
            if let Some(pl) = s.custom_playlists.iter().find(|p| p.id == item.id) {
                return Ok(pl.tracks.clone());
            }
            return Ok(Vec::new());
        }
        if self.state.read().offline_mode {
            let msg = "Offline Mode is on — cannot load online pages".to_string();
            self.listener.on_toast(msg.clone(), false);
            return Err(EchoBridgeError::Message(msg));
        }
        self.runtime
            .block_on(self.ytm.fetch_collection_tracks(&item.id, item.is_playlist))
            .map_err(Into::into)
    }

    pub fn open_artist(&self, item: ArtistItem) -> Result<ArtistDetail, EchoBridgeError> {
        if self.state.read().offline_mode {
            let msg = "Offline Mode is on — cannot load online pages".to_string();
            self.listener.on_toast(msg.clone(), false);
            return Err(EchoBridgeError::Message(msg));
        }
        self.runtime
            .block_on(self.ytm.fetch_artist_detail(&item.id))
            .map_err(Into::into)
    }

    pub fn update_eq(&self, settings: EqSettingsBridge) {
        let eq = EqSettings::from_bridge(settings);
        self.audio.set_eq(eq.clone());
        if let Ok(json) = serde_json::to_string(&eq) {
            let _ = self.store.set_setting("eq_settings", &json);
        }
        self.state.write().eq_settings = eq;
        self.emit_snapshot();
    }

    pub fn get_listening_stats(&self) -> ListeningStats {
        self.store.get_listening_stats().unwrap_or_default()
    }

    pub fn get_listening_stats_for_period(&self, period: StatsPeriod) -> ListeningStats {
        self.store
            .get_listening_stats_for_period(period)
            .unwrap_or_default()
    }

    pub fn play_genre_radio(self: &Arc<Self>, genre: String) {
        if self.state.read().offline_mode {
            self.listener.on_toast(
                "Offline Mode is on — genre radio requires internet".to_string(),
                false,
            );
            return;
        }
        let genre_clean = genre.trim().to_string();
        if genre_clean.is_empty() {
            return;
        }
        let genre_lower = genre_clean.to_ascii_lowercase();
        let core = Arc::clone(self);
        self.runtime.spawn(async move {
            let seed = std::time::SystemTime::now()
                .duration_since(std::time::UNIX_EPOCH)
                .map(|d| d.subsec_nanos() as usize)
                .unwrap_or(0);
            let current_id = core.state.read().queue.current_track().map(|t| t.id.clone());

            // Echo Radio plays directly from user's top songs (no unrelated genre search).
            if genre_lower == "echo radio" {
                let stats = core
                    .store
                    .get_listening_stats_for_period(StatsPeriod::Monthly)
                    .unwrap_or_default();
                let mut pool: Vec<Track> = stats
                    .top_tracks
                    .into_iter()
                    .map(|t| t.track)
                    .collect();
                if pool.is_empty() {
                    let s = core.state.read();
                    pool = if !s.saved_tracks.is_empty() {
                        s.saved_tracks.clone()
                    } else {
                        s.home_picks.clone()
                    };
                }
                let filtered: Vec<Track> = pool
                    .iter()
                    .filter(|t| current_id.as_deref() != Some(t.id.as_str()))
                    .cloned()
                    .collect();
                let final_pool = if !filtered.is_empty() { filtered } else { pool };
                let Some(chosen) = final_pool.get(seed % final_pool.len().max(1)).cloned() else {
                    core.listener
                        .on_toast("Play a few songs to unlock Echo Radio".to_string(), false);
                    return;
                };
                core.state.write().radio_enabled = true;
                core.play_track_with_radio(chosen);
                return;
            }

            // Strictly language- and genre-specific queries (never blend unrelated user artists).
            let (primary_q, fallback_q): (String, String) = match genre_lower.as_str() {
                "pop" => (
                    "english pop hits billboard top songs".to_string(),
                    "top english pop music".to_string(),
                ),
                "original pilipino music" | "opm" => (
                    "OPM tagalog hits philippines music".to_string(),
                    "best pinoy opm songs".to_string(),
                ),
                "k-pop" | "kpop" => (
                    "kpop hits korean pop official".to_string(),
                    "top k-pop songs".to_string(),
                ),
                "rock" => (
                    "classic rock alternative rock hits".to_string(),
                    "best rock music".to_string(),
                ),
                "chill" => (
                    "chill r&b lofi vibes".to_string(),
                    "chill indie acoustic hits".to_string(),
                ),
                _ => (
                    format!("{genre_clean} hits official music"),
                    format!("{genre_clean} popular songs"),
                ),
            };

            let mut songs = core
                .ytm
                .search(&primary_q, false)
                .await
                .map(|r| r.songs)
                .unwrap_or_default();
            if songs.is_empty() {
                songs = core
                    .ytm
                    .search(&fallback_q, false)
                    .await
                    .map(|r| r.songs)
                    .unwrap_or_default();
            }
            if songs.is_empty() {
                core.listener
                    .on_toast(format!("No tracks found for {genre_clean}"), false);
                return;
            }
            let filtered: Vec<Track> = songs
                .iter()
                .filter(|t| current_id.as_deref() != Some(t.id.as_str()))
                .cloned()
                .collect();
            let final_pool = if !filtered.is_empty() { filtered } else { songs };
            let Some(chosen) = final_pool.get(seed % final_pool.len().max(1)).cloned() else {
                return;
            };
            core.state.write().radio_enabled = true;
            core.play_track_with_radio(chosen);
        });
    }

    pub fn update_karaoke(self: &Arc<Self>, settings: KaraokeSettings) {
        let clamped = settings.clamped();
        let prev = self.state.read().karaoke_settings;
        self.audio.set_karaoke(clamped);
        if let Ok(json) = serde_json::to_string(&clamped) {
            let _ = self.store.set_setting("karaoke_settings", &json);
        }
        let next_status = if !clamped.enabled {
            KaraokeRuntimeStatus::Off
        } else if clamped.method == KaraokeMethod::YtmInstrumental {
            KaraokeRuntimeStatus::SearchingYtm
        } else {
            KaraokeRuntimeStatus::DspActive {
                method: clamped.method,
            }
        };
        {
            let mut s = self.state.write();
            s.karaoke_settings = clamped;
            s.karaoke_status = next_status;
        }
        self.emit_snapshot();

        if clamped.enabled && clamped.method == KaraokeMethod::YtmInstrumental {
            self.resolve_and_play_ytm_instrumental(clamped);
        } else if prev.enabled
            && prev.method == KaraokeMethod::YtmInstrumental
            && (!clamped.enabled || clamped.method != KaraokeMethod::YtmInstrumental)
        {
            // Switching away from YTM instrumental reloads original track cleanly.
            if self.state.read().queue.current_track().is_some() {
                self.start_playback_for_current(false);
            }
        }
    }

    fn resolve_and_play_ytm_instrumental(self: &Arc<Self>, cfg: KaraokeSettings) {
        let Some((track, start_pos_ms, was_playing, seq, quality)) = ({
            let s = self.state.read();
            s.queue.current_track().cloned().map(|t| {
                (
                    t,
                    s.effective_position_ms(),
                    s.is_playing,
                    s.playback_seq,
                    s.stream_quality,
                )
            })
        }) else {
            return;
        };

        let core = Arc::clone(self);
        self.runtime.spawn(async move {
            let (matched, candidates) = core
                .ytm
                .search_instrumental(
                    &track.title,
                    &track.artist,
                    track.duration_secs,
                    cfg.ytm_max_duration_diff_secs,
                )
                .await;

            if core.state.read().playback_seq != seq
                || !core.state.read().karaoke_settings.enabled
                || core.state.read().karaoke_settings.method != KaraokeMethod::YtmInstrumental
            {
                return;
            }

            if let Some(inst_track) = matched {
                match core
                    .ytm
                    .resolve_audio_stream_with_quality(&inst_track.id, quality)
                    .await
                {
                    Ok(resolved) => {
                        if core.state.read().playback_seq != seq {
                            return;
                        }
                        core.state.write().karaoke_status = KaraokeRuntimeStatus::YtmMatched {
                            matched: inst_track.clone(),
                            candidates,
                        };
                        core.audio.send(AudioCommand::PlayUrlAt {
                            track_id: track.id.clone(),
                            url: resolved.url,
                            user_agent: resolved.user_agent,
                            content_length: resolved.content_length,
                            format_hint: resolved.format_hint,
                            duration_secs: inst_track.duration_secs.max(track.duration_secs),
                            start_pos: Duration::from_millis(start_pos_ms),
                            start_paused: !was_playing,
                            bypass_dsp: true,
                        });
                        core.emit_snapshot();
                        core.listener.on_toast(
                            format!("Playing instrumental: {}", inst_track.title),
                            false,
                        );
                        return;
                    }
                    Err(err) => {
                        tracing::warn!("YTM instrumental stream resolve failed: {err}");
                    }
                }
            }

            // Fallback to configured DSP mode cleanly.
            let reason = format!(
                "No instrumental match within {}s — using DSP vocal removal",
                cfg.ytm_max_duration_diff_secs
            );
            core.state.write().karaoke_status = KaraokeRuntimeStatus::YtmFallbackDsp {
                reason: reason.clone(),
                candidates,
            };
            core.emit_snapshot();
            core.listener.on_toast(reason, false);
        });
    }

    pub fn enhance_current_lyrics_in_place(self: &Arc<Self>) {
        let Some((existing, cfg, seq)) = ({
            let mut s = self.state.write();
            match s.lyrics.clone() {
                Some(lyrics) => {
                    s.lyrics_seq = s.lyrics_seq.wrapping_add(1);
                    Some((lyrics, s.lyrics_settings.clone(), s.lyrics_seq))
                }
                None => None,
            }
        }) else {
            return;
        };

        let core = Arc::clone(self);
        let task = self.runtime.spawn(async move {
            let mut base = existing;
            if !cfg.translate_lyrics {
                for l in &mut base.lines {
                    l.translation_text = None;
                }
            }
            if !cfg.romanize_lyrics {
                for l in &mut base.lines {
                    l.romanization_text = None;
                }
            }
            let enhanced = if cfg.translate_lyrics || cfg.romanize_lyrics {
                core.lyrics
                    .enhance_lyrics(
                        base,
                        &cfg.translation_lang,
                        cfg.translate_lyrics,
                        cfg.romanize_lyrics,
                    )
                    .await
            } else {
                base
            };
            {
                let mut s = core.state.write();
                if s.lyrics_seq != seq {
                    return;
                }
                s.lyrics = Some(enhanced);
                s.lyrics_status = LoadStateStatus::Loaded;
            }
            core.emit_snapshot();
        });
        if let Some(prev) = self.tasks.lock().lyrics_abort.replace(task.abort_handle()) {
            prev.abort();
        }
    }

    pub fn update_settings(self: &Arc<Self>, settings: AppSettings) {
        let eq = EqSettings::from_bridge(settings.eq_settings);
        let karaoke = settings.karaoke_settings.clamped();
        let ui_scale = settings.ui_scale.clamp(0.55, 1.35);
        let crossfade_intensity = settings.crossfade_intensity.clamp(0.10, 1.00);
        let mut lyrics_settings = settings.lyrics_settings;
        lyrics_settings.normalize_sources();
        let shader_settings = settings.shader_settings;
        let motion_settings = settings.motion_settings;
        let crossfade_enabled = settings.crossfade_enabled;
        let game_mode = settings.game_mode;
        let include_youtube_videos = settings.include_youtube_videos;
        let radio_enabled = settings.radio_enabled;
        let audio_focus_mode = settings.audio_focus_mode;
        let offline_mode = settings.offline_mode;
        let stream_quality = settings.stream_quality;
        let download_quality = settings.download_quality;

        self.audio.set_eq(eq.clone());
        self.audio.set_karaoke(karaoke);
        self.audio.send(AudioCommand::SetCrossfade {
            enabled: crossfade_enabled,
            intensity: crossfade_intensity,
        });

        persist_app_settings(
            &self.store,
            ui_scale,
            &lyrics_settings,
            &shader_settings,
            &motion_settings,
            &karaoke,
            &eq,
            crossfade_enabled,
            crossfade_intensity,
            game_mode,
            include_youtube_videos,
            radio_enabled,
            audio_focus_mode,
            offline_mode,
            stream_quality,
            download_quality,
        );

        let (
            should_refetch_lyrics,
            should_re_enhance_lyrics,
            should_top_up_radio,
            active_search,
            karaoke_ytm_triggered,
        ) = {
            let mut s = self.state.write();
            let source_order_changed = s.lyrics_settings.source_order != lyrics_settings.source_order;
            let enhance_changed =
                s.lyrics_settings.translate_lyrics != lyrics_settings.translate_lyrics
                    || s.lyrics_settings.romanize_lyrics != lyrics_settings.romanize_lyrics
                    || s.lyrics_settings.translation_lang != lyrics_settings.translation_lang;
            let search_changed = s.include_youtube_videos != include_youtube_videos;
            let radio_turned_on = !s.radio_enabled && radio_enabled;
            let prev_karaoke = s.karaoke_settings;
            let ytm_now = karaoke.enabled
                && karaoke.method == KaraokeMethod::YtmInstrumental
                && (!prev_karaoke.enabled || prev_karaoke.method != KaraokeMethod::YtmInstrumental);

            s.ui_scale = ui_scale;
            s.lyrics_settings = lyrics_settings;
            s.shader_settings = shader_settings;
            s.motion_settings = motion_settings;
            s.karaoke_settings = karaoke;
            if !karaoke.enabled {
                s.karaoke_status = KaraokeRuntimeStatus::Off;
            } else if ytm_now {
                s.karaoke_status = KaraokeRuntimeStatus::SearchingYtm;
            } else if karaoke.method != KaraokeMethod::YtmInstrumental {
                s.karaoke_status = KaraokeRuntimeStatus::DspActive {
                    method: karaoke.method,
                };
            }
            s.eq_settings = eq;
            s.crossfade_enabled = crossfade_enabled;
            s.crossfade_intensity = crossfade_intensity;
            s.game_mode = game_mode;
            s.include_youtube_videos = include_youtube_videos;
            s.radio_enabled = radio_enabled;
            s.audio_focus_mode = audio_focus_mode;
            s.offline_mode = offline_mode;
            if offline_mode {
                s.radio_fetching = false;
                if s.radio_resume_on_append {
                    s.radio_resume_on_append = false;
                    s.is_buffering = false;
                }
                s.queue.truncate_radio_tail();
            }
            s.stream_quality = stream_quality;
            s.download_quality = download_quality;

            let has_track = s.queue.current_track().is_some();
            let refetch_lyrics = source_order_changed && s.expanded_open && has_track;
            let re_enhance = !source_order_changed && enhance_changed && s.lyrics.is_some();
            let search_q = if search_changed && !s.search_query.is_empty() {
                Some(s.search_query.clone())
            } else {
                None
            };
            (refetch_lyrics, re_enhance, radio_turned_on, search_q, ytm_now)
        };

        if game_mode {
            self.progress_mode.store(
                progress_mode_to_u8(ProgressThrottleMode::GameMode1Hz),
                Ordering::Relaxed,
            );
        }

        self.emit_snapshot();

        if should_refetch_lyrics {
            self.fetch_lyrics_for_current(true, None);
        } else if should_re_enhance_lyrics {
            self.enhance_current_lyrics_in_place();
        }
        if should_top_up_radio {
            self.maybe_top_up_radio();
        }
        if let Some(q) = active_search {
            self.submit_search(q);
        }
        if karaoke_ytm_triggered {
            self.resolve_and_play_ytm_instrumental(karaoke);
        }
    }

    pub fn update_crossfade(&self, enabled: bool, intensity: f32) {
        let clamped = intensity.clamp(0.10, 1.00);
        self.audio.send(AudioCommand::SetCrossfade {
            enabled,
            intensity: clamped,
        });
        {
            let mut s = self.state.write();
            s.crossfade_enabled = enabled;
            s.crossfade_intensity = clamped;
            let _ = self
                .store
                .set_setting("crossfade_enabled", if enabled { "1" } else { "0" });
            let _ = self
                .store
                .set_setting("crossfade_intensity", &format!("{clamped:.2}"));
        }
        self.emit_snapshot();
    }

    pub fn set_game_mode(&self, enabled: bool) {
        {
            let mut s = self.state.write();
            s.game_mode = enabled;
            let _ = self
                .store
                .set_setting("game_mode", if enabled { "1" } else { "0" });
        }
        if enabled {
            self.progress_mode.store(
                progress_mode_to_u8(ProgressThrottleMode::GameMode1Hz),
                Ordering::Relaxed,
            );
        }
        self.emit_snapshot();
    }

    pub fn set_lyrics_offset_ms(&self, offset_ms: i64) {
        let clamped = offset_ms.clamp(-5000, 5000);
        {
            let mut s = self.state.write();
            s.lyrics_settings.offset_ms = clamped;
            if let Ok(json) = serde_json::to_string(&s.lyrics_settings) {
                let _ = self.store.set_setting("lyrics_settings", &json);
            }
        }
        self.emit_snapshot();
    }

    pub fn set_last_expanded_tab(&self, tab: ExpandedTab) {
        {
            let mut s = self.state.write();
            s.last_expanded_tab = tab;
            let val = match tab {
                ExpandedTab::UpNext => "up_next",
                ExpandedTab::Lyrics => "lyrics",
            };
            let _ = self.store.set_setting("last_expanded_tab", val);
        }
        self.emit_snapshot();
    }

    pub fn clear_temp_files(&self) -> u64 {
        self.audio.clear_cache();
        temp::clear_all_temp_files()
    }

    pub fn measure_temp_storage(&self) -> TempStorageStats {
        temp::measure_temp_storage()
    }

    pub fn prepare_cropped_artwork(&self, track_id: String, url: String) -> Option<CroppedArtworkInfo> {
        self.runtime
            .block_on(prepare_cropped_artwork(&self.http, &track_id, &url))
    }

    pub fn get_cached_audio_path(&self, track_id: String) -> Option<String> {
        if let Ok(Some(rec)) = self.store.get_downloaded_track(&track_id)
            && Path::new(&rec.file_path).exists()
        {
            return Some(rec.file_path);
        }
        self.audio
            .get_cached(&track_id)
            .filter(|entry| entry.path.exists())
            .map(|entry| entry.path.to_string_lossy().to_string())
    }

    pub fn download_track(self: &Arc<Self>, track: Track) {
        if !is_safe_video_id(&track.id) {
            self.listener
                .on_toast("Cannot download invalid track".to_string(), true);
            return;
        }
        let cancel_flag = Arc::new(AtomicBool::new(false));
        {
            let mut s = self.state.write();
            if s.downloaded_track_ids.contains(&track.id) {
                self.listener
                    .on_toast("Already downloaded".to_string(), false);
                return;
            }
            if s.downloading_track_ids.contains(&track.id) {
                return;
            }
            s.downloading_track_ids.insert(track.id.clone());
            s.active_downloads.retain(|d| d.track.id != track.id);
            s.active_downloads.insert(
                0,
                ActiveDownload {
                    track: track.clone(),
                    progress: 0.0,
                },
            );
        }
        self.download_cancels
            .lock()
            .insert(track.id.clone(), cancel_flag.clone());
        self.emit_snapshot();
        self.listener
            .on_toast(format!("Downloading \"{}\"", track.title), false);

        let dl_quality = self.state.read().download_quality;
        let core = Arc::clone(self);
        self.runtime.spawn(async move {
            let last_emitted = AtomicU32::new(0.0f32.to_bits());
            let result: Result<(String, u64, Option<String>), String> = async {
                let resolved = core
                    .ytm
                    .resolve_audio_stream_for_track(&track, dl_quality)
                    .await
                    .map_err(|e| e.to_string())?;
                if cancel_flag.load(Ordering::Acquire) {
                    return Err("download cancelled".to_string());
                }
                let dir = temp::downloads_dir();
                let ext = resolved.format_hint.unwrap_or("audio");
                let dest = dir.join(format!("{}.{ext}", track.id));
                let core_prog = Arc::clone(&core);
                let id_prog = track.id.clone();
                let total_len = crate::services::audio::download_stream_to_file(
                    &resolved,
                    &dest,
                    Some(cancel_flag.as_ref()),
                    |frac| {
                        let prev = f32::from_bits(last_emitted.load(Ordering::Relaxed));
                        if frac - prev >= 0.03 || frac >= 0.999 {
                            last_emitted.store(frac.to_bits(), Ordering::Relaxed);
                            let updated = {
                                let mut s = core_prog.state.write();
                                if let Some(item) =
                                    s.active_downloads.iter_mut().find(|d| d.track.id == id_prog)
                                {
                                    item.progress = frac;
                                    true
                                } else {
                                    false
                                }
                            };
                            if updated {
                                core_prog.emit_snapshot();
                            }
                        }
                    },
                )
                .await
                .map_err(|e| e.to_string())?;
                Ok((
                    dest.to_string_lossy().to_string(),
                    total_len,
                    resolved.format_hint.map(|s| s.to_string()),
                ))
            }
            .await;

            core.download_cancels.lock().remove(&track.id);
            match result {
                Ok((file_path, total_len, format_hint)) => {
                    if cancel_flag.load(Ordering::Acquire) {
                        let _ = std::fs::remove_file(file_path);
                        return;
                    }
                    let _ = core.store.save_downloaded_track(
                        &track,
                        &file_path,
                        total_len,
                        format_hint.as_deref(),
                    );
                    {
                        let mut s = core.state.write();
                        s.downloading_track_ids.remove(&track.id);
                        s.active_downloads.retain(|d| d.track.id != track.id);
                        s.downloaded_track_ids.insert(track.id.clone());
                        s.downloaded_tracks.retain(|t| t.id != track.id);
                        s.downloaded_tracks.insert(0, track.clone());
                    }
                    core.emit_snapshot();
                    core.listener
                        .on_toast(format!("Downloaded \"{}\"", track.title), false);

                    // Cache lyrics alongside the downloaded audio for full offline playback.
                    let lyrics_core = Arc::clone(&core);
                    let lyrics_track = track.clone();
                    let lyrics_cfg = core.state.read().lyrics_settings.clone();
                    core.runtime.spawn(async move {
                        let _ = lyrics_core
                            .lyrics
                            .fetch_lyrics_with_options(
                                &lyrics_track.id,
                                &lyrics_track.title,
                                &lyrics_track.artist,
                                lyrics_track.duration_secs,
                                &lyrics_cfg.source_order,
                                LyricsFetchOptions::default(),
                            )
                            .await;
                    });
                }
                Err(err) => {
                    let was_cancelled = cancel_flag.load(Ordering::Acquire);
                    {
                        let mut s = core.state.write();
                        s.downloading_track_ids.remove(&track.id);
                        s.active_downloads.retain(|d| d.track.id != track.id);
                    }
                    core.emit_snapshot();
                    if !was_cancelled {
                        core.listener
                            .on_toast(format!("Download failed: {err}"), true);
                    }
                }
            }
        });
    }

    pub fn cancel_download(&self, track_id: String) {
        if let Some(flag) = self.download_cancels.lock().remove(&track_id) {
            flag.store(true, Ordering::Release);
        }
        {
            let mut s = self.state.write();
            s.downloading_track_ids.remove(&track_id);
            s.active_downloads.retain(|d| d.track.id != track_id);
        }
        self.emit_snapshot();
        self.listener
            .on_toast("Download cancelled".to_string(), false);
    }

    pub fn remove_downloaded_track(&self, track_id: String) {
        self.cancel_download_silent(&track_id);
        if let Ok(Some(file_path)) = self.store.remove_downloaded_track(&track_id) {
            let _ = std::fs::remove_file(file_path);
        }
        {
            let mut s = self.state.write();
            s.downloaded_track_ids.remove(&track_id);
            s.downloading_track_ids.remove(&track_id);
            s.active_downloads.retain(|d| d.track.id != track_id);
            s.downloaded_tracks.retain(|t| t.id != track_id);
        }
        self.emit_snapshot();
        self.listener
            .on_toast("Download deleted".to_string(), false);
    }

    pub fn play_local_stem_file(&self, track_id: String, wav_path: String) {
        let path = std::path::PathBuf::from(&wav_path);
        let Ok(meta) = std::fs::metadata(&path) else {
            return;
        };
        if !meta.is_file() || meta.len() < 44 {
            return;
        }
        let (duration_secs, pos_ms, is_playing) = {
            let s = self.state.read();
            let Some(cur) = s.queue.current_track() else {
                return;
            };
            if cur.id != track_id {
                return;
            }
            (cur.duration_secs, s.position_ms, s.is_playing)
        };
        self.audio.send(AudioCommand::PlayFileAt {
            track_id,
            path,
            total_len: meta.len(),
            format_hint: Some("wav"),
            duration_secs,
            start_pos: Duration::from_millis(pos_ms),
            start_paused: !is_playing,
            bypass_dsp: true,
        });
    }

    pub fn restore_original_stream(self: &Arc<Self>, track_id: String) {
        let (duration_secs, pos_ms, is_playing, seq) = {
            let mut s = self.state.write();
            let Some(cur) = s.queue.current_track() else {
                return;
            };
            if cur.id != track_id {
                return;
            }
            let duration_secs = cur.duration_secs;
            s.playback_seq = s.playback_seq.wrapping_add(1);
            (duration_secs, s.position_ms, s.is_playing, s.playback_seq)
        };
        if let Ok(Some(rec)) = self.store.get_downloaded_track(&track_id) {
            let path = std::path::PathBuf::from(&rec.file_path);
            if path.exists() {
                self.audio.send(AudioCommand::PlayFileAt {
                    track_id,
                    path,
                    total_len: rec.total_len,
                    format_hint: format_hint_from_str(rec.format_hint.as_deref()),
                    duration_secs,
                    start_pos: Duration::from_millis(pos_ms),
                    start_paused: !is_playing,
                    bypass_dsp: false,
                });
                return;
            }
        }
        if let Some(cached) = self.audio.get_cached(&track_id) {
            if cached.path.exists() {
                self.audio.send(AudioCommand::PlayFileAt {
                    track_id,
                    path: cached.path,
                    total_len: cached.total_len,
                    format_hint: cached.format_hint,
                    duration_secs,
                    start_pos: Duration::from_millis(pos_ms),
                    start_paused: !is_playing,
                    bypass_dsp: false,
                });
                return;
            }
        }
        let core = Arc::clone(self);
        let task = self.runtime.spawn(async move {
            if let Ok(resolved) = core.ytm.resolve_audio_stream(&track_id).await {
                if core.state.read().playback_seq != seq {
                    return;
                }
                core.audio.send(AudioCommand::PlayUrlAt {
                    track_id,
                    url: resolved.url,
                    user_agent: resolved.user_agent,
                    content_length: resolved.content_length,
                    format_hint: resolved.format_hint,
                    duration_secs,
                    start_pos: Duration::from_millis(pos_ms),
                    start_paused: !is_playing,
                    bypass_dsp: false,
                });
            }
        });
        if let Some(prev) = self.tasks.lock().play_abort.replace(task.abort_handle()) {
            prev.abort();
        }
    }
}

impl EchoCore {
    fn cancel_download_silent(&self, track_id: &str) {
        if let Some(flag) = self.download_cancels.lock().remove(track_id) {
            flag.store(true, Ordering::Release);
        }
    }

    fn emit_snapshot(&self) {
        let snapshot = self.state.read().to_snapshot();
        self.listener.on_state_changed(snapshot);
    }

    fn start_playback_for_current(self: &Arc<Self>, crossfade_in: bool) {
        if let Some(prev) = self.tasks.lock().play_abort.take() {
            prev.abort();
        }
        let (track, seq, should_fetch_lyrics, track_changed_for_lyrics) = {
            let mut s = self.state.write();
            s.playback_seq = s.playback_seq.wrapping_add(1);
            let Some(track) = s.queue.current_track().cloned() else {
                return;
            };
            s.is_buffering = true;
            s.is_playing = false;
            s.needs_reload_on_resume = false;
            s.position_ms = 0;
            s.duration_ms = if track.duration_secs > 1 {
                u64::from(track.duration_secs) * 1000
            } else {
                0
            };
            s.last_progress_at = None;
            s.recorded_play_track_id = None;
            let track_changed = s.lyrics_track_id.as_deref() != Some(track.id.as_str());
            if track_changed {
                s.lyrics = None;
                s.lyrics_status = LoadStateStatus::Idle;
                s.lyrics_track_id = Some(track.id.clone());
                s.lyrics_attempts.clear();
                s.lyrics_seq = s.lyrics_seq.wrapping_add(1);
            }
            let fetch_lyrics = s.expanded_open
                && (track_changed
                    || (s.lyrics.is_none()
                        && !matches!(s.lyrics_status, LoadStateStatus::Loading)
                        && s.lyrics_attempts.is_empty()));
            (track, s.playback_seq, fetch_lyrics, track_changed)
        };
        if track_changed_for_lyrics
            && let Some(prev) = self.tasks.lock().lyrics_abort.take()
        {
            prev.abort();
        }
        self.emit_snapshot();
        if should_fetch_lyrics {
            self.fetch_lyrics_for_current(false, None);
        }

        if !is_safe_video_id(&track.id) {
            self.state.write().is_buffering = false;
            self.emit_snapshot();
            self.listener.on_error_banner(
                "Invalid video ID".to_string(),
                format!("Rejected unsafe track id: {}", track.id),
            );
            return;
        }

        let (offline_mode, stream_quality) = {
            let s = self.state.read();
            (self.is_effective_offline(&s), s.stream_quality)
        };

        if let Ok(Some(rec)) = self.store.get_downloaded_track(&track.id) {
            let path = std::path::PathBuf::from(&rec.file_path);
            if path.exists() {
                self.audio.send(AudioCommand::PlayFile {
                    track_id: track.id.clone(),
                    path,
                    total_len: rec.total_len,
                    format_hint: format_hint_from_str(rec.format_hint.as_deref()),
                    duration_secs: track.duration_secs,
                    crossfade_in,
                });
                if !offline_mode {
                    self.schedule_prefetch();
                    self.spawn_metadata_enrichment(track);
                }
                return;
            }
        }

        if let Some(cached) = self.audio.get_cached(&track.id) {
            self.audio.send(AudioCommand::PlayFile {
                track_id: track.id.clone(),
                path: cached.path,
                total_len: cached.total_len,
                format_hint: cached.format_hint,
                duration_secs: track.duration_secs,
                crossfade_in,
            });
            if !offline_mode {
                self.schedule_prefetch();
                self.spawn_metadata_enrichment(track);
            }
            return;
        }

        if offline_mode {
            if !crossfade_in {
                self.audio.send(AudioCommand::Stop);
            }
            self.state.write().is_buffering = false;
            self.emit_snapshot();
            self.listener.on_toast(
                format!("\"{}\" isn't downloaded (offline)", track.title),
                true,
            );
            return;
        }

        if !crossfade_in {
            self.audio.send(AudioCommand::Stop);
        }

        let core = Arc::clone(self);
        let track_for_play = track.clone();
        let task = self.runtime.spawn(async move {
            match core
                .ytm
                .resolve_audio_stream_for_track(&track_for_play, stream_quality)
                .await
            {
                Ok(resolved) => {
                    if core.state.read().playback_seq != seq {
                        return;
                    }
                    core.audio.send(AudioCommand::PlayUrl {
                        track_id: track_for_play.id.clone(),
                        url: resolved.url,
                        user_agent: resolved.user_agent,
                        content_length: resolved.content_length,
                        format_hint: resolved.format_hint,
                        duration_secs: track_for_play.duration_secs,
                        crossfade_in,
                    });
                    core.schedule_prefetch();
                    core.spawn_metadata_enrichment(track_for_play);
                }
                Err(err) => {
                    if core.state.read().playback_seq != seq {
                        return;
                    }
                    {
                        let mut s = core.state.write();
                        s.is_buffering = false;
                        s.is_playing = false;
                    }
                    core.emit_snapshot();
                    core.listener.on_error_banner(
                        format!("Failed to play \"{}\"", track_for_play.title),
                        err.to_string(),
                    );
                }
            }
        });

        if let Some(prev) = self.tasks.lock().play_abort.replace(task.abort_handle()) {
            prev.abort();
        }
    }

    fn spawn_metadata_enrichment(self: &Arc<Self>, track: Track) {
        if track.album.is_some()
            && track.album_id.is_some()
            && track.artist_id.is_some()
            && track.year.is_some()
        {
            return;
        }
        let seq = {
            let mut s = self.state.write();
            s.metadata_seq = s.metadata_seq.wrapping_add(1);
            s.metadata_seq
        };
        let core = Arc::clone(self);
        let task = self.runtime.spawn(async move {
            let enriched = core
                .ytm
                .fetch_track_metadata(&track.id, track.album_id.as_deref())
                .await;
            let mut changed = false;
            {
                let mut s = core.state.write();
                if s.metadata_seq != seq {
                    return;
                }
                if let Some(cur) = s
                    .queue
                    .current_index
                    .and_then(|idx| s.queue.tracks.get_mut(idx))
                    && cur.id == track.id
                {
                    if cur.album.is_none() && enriched.album.is_some() {
                        cur.album = enriched.album;
                        changed = true;
                    }
                    if cur.album_id.is_none() && enriched.album_id.is_some() {
                        cur.album_id = enriched.album_id;
                        changed = true;
                    }
                    if cur.artist_id.is_none() && enriched.artist_id.is_some() {
                        cur.artist_id = enriched.artist_id;
                        changed = true;
                    }
                    if cur.year.is_none() && enriched.year.is_some() {
                        cur.year = enriched.year;
                        changed = true;
                    }
                }
            }
            if changed {
                core.emit_snapshot();
            }
        });
        if let Some(prev) = self.tasks.lock().metadata_abort.replace(task.abort_handle()) {
            prev.abort();
        }
    }

    fn is_effective_offline(&self, state: &MutableState) -> bool {
        state.offline_mode || self.is_network_offline.load(Ordering::Relaxed)
    }

    fn schedule_prefetch(self: &Arc<Self>) {
        if self.is_battery_saver.load(Ordering::Relaxed)
            || self.is_network_offline.load(Ordering::Relaxed)
        {
            return;
        }
        let is_metered = self.is_metered.load(Ordering::Relaxed);
        let (current_id, cur_tracks): (Option<String>, Vec<Track>) = {
            let s = self.state.read();
            let count = if s.game_mode || is_metered { 2 } else { 3 };
            let Some(cur) = s.queue.current_index else {
                return;
            };
            let len = s.queue.tracks.len();
            if len == 0 {
                return;
            }
            let current_id = s.queue.tracks.get(cur).map(|t| t.id.clone());
            let mut list = Vec::with_capacity(count);
            for offset in 0..count {
                let idx = if s.repeat_mode == RepeatMode::All {
                    (cur + offset) % len
                } else {
                    cur + offset
                };
                if idx < len {
                    list.push(s.queue.tracks[idx].clone());
                }
            }
            (current_id, list)
        };
        let pinned_ids: Vec<String> = cur_tracks.iter().map(|t| t.id.clone()).collect();
        self.audio.set_pinned(pinned_ids);

        let core = Arc::clone(self);
        let task = self.runtime.spawn(async move {
            tokio::time::sleep(Duration::from_millis(400)).await;
            if core.is_battery_saver.load(Ordering::Relaxed)
                || core.is_network_offline.load(Ordering::Relaxed)
            {
                return;
            }
            let metered_now = core.is_metered.load(Ordering::Relaxed);
            for track in cur_tracks {
                // Skip the active track so prefetch doesn't contend with immediate playback.
                if current_id.as_deref() == Some(track.id.as_str()) {
                    continue;
                }
                if !core.audio.try_mark_prefetch_inflight(&track.id) {
                    continue;
                }
                match core.ytm.resolve_audio_stream(&track.id).await {
                    Ok(resolved) => {
                        core.audio.download_and_cache(
                            core.runtime.clone(),
                            track.id,
                            resolved,
                            metered_now,
                        );
                    }
                    Err(_) => {
                        core.audio.clear_prefetch_inflight(&track.id);
                    }
                }
            }
        });
        if let Some(prev) = self.tasks.lock().prefetch_abort.replace(task.abort_handle()) {
            prev.abort();
        }
    }

    fn maybe_top_up_radio(self: &Arc<Self>) {
        let seed = {
            let s = self.state.read();
            if !s.radio_enabled || self.is_effective_offline(&s) || s.radio_fetching {
                return;
            }
            let Some(cur) = s.queue.current_index else {
                return;
            };
            let remaining = s.queue.tracks.len().saturating_sub(cur + 1);
            if remaining > 2 {
                return;
            }
            s.queue.tracks.last().cloned()
        };
        if seed.is_some() {
            self.ensure_infinite_radio(seed);
        }
    }

    fn ensure_infinite_radio(self: &Arc<Self>, seed_track: Option<Track>) {
        let Some(seed) = seed_track else {
            return;
        };
        let seq = {
            let mut s = self.state.write();
            if !s.radio_enabled || self.is_effective_offline(&s) {
                s.radio_fetching = false;
                if s.radio_resume_on_append {
                    s.radio_resume_on_append = false;
                    s.is_buffering = false;
                }
                return;
            }
            s.radio_fetching = true;
            s.radio_fetch_seq = s.radio_fetch_seq.wrapping_add(1);
            s.radio_fetch_seq
        };

        let core = Arc::clone(self);
        let task = self.runtime.spawn(async move {
            let fetch_res = core
                .ytm
                .fetch_up_next(&seed.id, seed.artist_id.as_deref())
                .await;
            let fetched = match fetch_res {
                Ok(tracks) => tracks,
                Err(_) => {
                    let mut s = core.state.write();
                    if s.radio_fetch_seq != seq {
                        return;
                    }
                    s.radio_fetching = false;
                    if s.radio_resume_on_append {
                        s.radio_resume_on_append = false;
                        s.is_buffering = false;
                    }
                    drop(s);
                    core.emit_snapshot();
                    return;
                }
            };

            let mut fetched = fetched;
            if fetched.is_empty() {
                let s = core.state.read();
                if core.is_effective_offline(&s) {
                    drop(s);
                    let mut s = core.state.write();
                    if s.radio_fetch_seq == seq {
                        s.radio_fetching = false;
                        if s.radio_resume_on_append {
                            s.radio_resume_on_append = false;
                            s.is_buffering = false;
                        }
                    }
                    drop(s);
                    core.emit_snapshot();
                    return;
                } else if s.downloaded_track_ids.contains(&seed.id) && !s.downloaded_tracks.is_empty()
                {
                    fetched = s.downloaded_tracks.clone();
                } else if !s.search_results.videos.is_empty() {
                    fetched = s.search_results.videos.clone();
                } else if !s.live_search_results.videos.is_empty() {
                    fetched = s.live_search_results.videos.clone();
                } else if !s.home_picks.is_empty() {
                    fetched = s.home_picks.clone();
                }
            }

            let advance_after_append = {
                let mut s = core.state.write();
                if s.radio_fetch_seq != seq {
                    return;
                }
                s.radio_fetching = false;
                if core.is_effective_offline(&s) {
                    if s.radio_resume_on_append {
                        s.radio_resume_on_append = false;
                        s.is_buffering = false;
                    }
                    false
                } else {
                    let home_fallback = s.home_picks.clone();
                    let mut added = if !fetched.is_empty() {
                        s.queue.append_up_next(fetched.clone())
                    } else {
                        0
                    };
                    if added == 0 && !home_fallback.is_empty() {
                        added = s.queue.append_up_next(home_fallback.clone());
                    }
                    if added == 0 && s.queue.history.len() > 10 {
                        s.queue.trim_history_keep_recent(10);
                        if !fetched.is_empty() {
                            added = s.queue.append_up_next(fetched);
                        }
                        if added == 0 && !home_fallback.is_empty() {
                            s.queue.append_up_next(home_fallback);
                        }
                    }
                    if s.radio_resume_on_append {
                        s.radio_resume_on_append = false;
                        let shuffle = s.shuffle;
                        let repeat = s.repeat_mode;
                        let radio = s.radio_enabled;
                        if radio && s.queue.next_with_mode(shuffle, repeat, radio).is_some() {
                            true
                        } else {
                            s.is_buffering = false;
                            false
                        }
                    } else {
                        false
                    }
                }
            };
            if advance_after_append {
                core.start_playback_for_current(false);
            } else {
                core.emit_snapshot();
                core.schedule_prefetch();
            }
        });
        if let Some(prev) = self.tasks.lock().radio_abort.replace(task.abort_handle()) {
            prev.abort();
        }
    }
}

fn install_rust_panic_logger(crash_dir: std::path::PathBuf) {
    static INSTALLED: std::sync::Once = std::sync::Once::new();
    INSTALLED.call_once(move || {
        let prev = std::panic::take_hook();
        std::panic::set_hook(Box::new(move |info| {
            let _ = std::fs::create_dir_all(&crash_dir);
            let now_ms = std::time::SystemTime::now()
                .duration_since(std::time::UNIX_EPOCH)
                .map(|d| d.as_millis())
                .unwrap_or(0);
            let thread_name = std::thread::current()
                .name()
                .unwrap_or("unnamed")
                .to_string();
            let location = info
                .location()
                .map(|l| format!("{}:{}:{}", l.file(), l.line(), l.column()))
                .unwrap_or_else(|| "unknown".to_string());
            let payload = if let Some(s) = info.payload().downcast_ref::<&str>() {
                (*s).to_string()
            } else if let Some(s) = info.payload().downcast_ref::<String>() {
                s.clone()
            } else {
                "non-string panic payload".to_string()
            };
            let summary = format!("Rust panic at {location}: {payload}");
            let bt = std::backtrace::Backtrace::capture();
            let content = format!(
                "Source: Rust\nTimeMs: {now_ms}\nSummary: {summary}\nApp: echo-core v{}\nThread: {thread_name}\nLocation: {location}\n\n{payload}\n\nBacktrace:\n{bt}\n",
                env!("CARGO_PKG_VERSION"),
            );
            let path = crash_dir.join(format!("rust-{now_ms}.txt"));
            let _ = std::fs::write(path, content);
            if let Ok(entries) = std::fs::read_dir(&crash_dir) {
                let mut files: Vec<_> = entries
                    .filter_map(|e| e.ok())
                    .map(|e| e.path())
                    .filter(|p| p.extension().is_some_and(|x| x == "txt"))
                    .collect();
                if files.len() > 15 {
                    files.sort_by_key(|p| {
                        std::fs::metadata(p)
                            .and_then(|m| m.modified())
                            .ok()
                    });
                    let remove_count = files.len() - 15;
                    for old in files.into_iter().take(remove_count) {
                        let _ = std::fs::remove_file(old);
                    }
                }
            }
            prev(info);
        }));
    });
}

fn spawn_audio_event_loop(core: Arc<EchoCore>, mut audio_rx: UnboundedReceiver<AudioEvent>) {
    core.runtime.clone().spawn(async move {
        let mut last_progress_emit = Instant::now();
        while let Some(ev) = audio_rx.recv().await {
            if core.shutdown_flag.load(Ordering::Acquire) {
                break;
            }
            match ev {
                AudioEvent::Buffering { .. } => {
                    {
                        let mut s = core.state.write();
                        s.is_buffering = true;
                        s.is_playing = false;
                        s.last_progress_at = None;
                    }
                    core.emit_snapshot();
                }
                AudioEvent::Playing { .. } => {
                    {
                        let mut s = core.state.write();
                        s.is_buffering = false;
                        s.is_playing = true;
                        s.needs_reload_on_resume = false;
                        s.last_progress_at = Some(Instant::now());
                    }
                    core.emit_snapshot();
                }
                AudioEvent::Paused { .. } => {
                    {
                        let mut s = core.state.write();
                        s.position_ms = s.effective_position_ms();
                        s.is_buffering = false;
                        s.is_playing = false;
                        s.last_progress_at = None;
                    }
                    core.emit_snapshot();
                }
                AudioEvent::Progress {
                    track_id,
                    position_ms,
                    duration_ms,
                } => {
                    let (matches_current, track_dur_changed, qualified_track_to_record) = {
                        let mut s = core.state.write();
                        let mut dur_changed = false;
                        let mut record_now: Option<Track> = None;
                        if s.queue.current_track().is_some_and(|t| t.id == track_id) {
                            s.position_ms = position_ms;
                            if duration_ms > 0 {
                                s.duration_ms = duration_ms;
                                if let Some(idx) = s.queue.current_index
                                    && let Some(cur) = s.queue.tracks.get_mut(idx)
                                    && (cur.duration_secs <= 1
                                        || (duration_ms > 1_500
                                            && (u64::from(cur.duration_secs) * 1000)
                                                .abs_diff(duration_ms)
                                                > 5_000))
                                {
                                    cur.duration_secs = (duration_ms / 1000).max(1) as u32;
                                    dur_changed = true;
                                }
                            }
                            if position_ms >= 30_000
                                && s.recorded_play_track_id.as_deref() != Some(track_id.as_str())
                            {
                                s.recorded_play_track_id = Some(track_id.clone());
                                if let Some(mut cur) = s.queue.current_track().cloned() {
                                    cur.duration_secs = cur.duration_secs.max(30);
                                    record_now = Some(cur);
                                }
                            }
                            s.last_progress_at = Some(Instant::now());
                            (true, dur_changed, record_now)
                        } else {
                            (false, false, None)
                        }
                    };
                    if let Some(track) = qualified_track_to_record {
                        let _ = core.store.record_play(&track);
                    }
                    if !matches_current {
                        continue;
                    }
                    if track_dur_changed {
                        core.emit_snapshot();
                    }

                    let mode = u8_to_progress_mode(core.progress_mode.load(Ordering::Relaxed));
                    let min_interval = match mode {
                        ProgressThrottleMode::Expanded30Hz => Some(Duration::from_millis(33)),
                        ProgressThrottleMode::Browse4Hz => Some(Duration::from_millis(250)),
                        ProgressThrottleMode::GameMode1Hz => Some(Duration::from_millis(1000)),
                        ProgressThrottleMode::Background0Hz => Some(Duration::from_millis(2000)),
                    };
                    if let Some(interval) = min_interval
                        && last_progress_emit.elapsed() >= interval
                    {
                        last_progress_emit = Instant::now();
                        let lvl = core.audio.level();
                        core.listener
                            .on_playback_progress(position_ms, duration_ms, lvl);
                    }
                }
                AudioEvent::CrossfadeNext { track_id } => {
                    let should_advance = core
                        .state
                        .read()
                        .queue
                        .current_track()
                        .is_some_and(|t| t.id == track_id);
                    if !should_advance {
                        continue;
                    }
                    let next = {
                        let mut s = core.state.write();
                        let shuffle = s.shuffle;
                        let repeat = s.repeat_mode;
                        let radio = s.radio_enabled && !core.is_effective_offline(&s);
                        s.queue.next_with_mode(shuffle, repeat, radio)
                    };
                    if next.is_some() {
                        core.start_playback_for_current(true);
                        core.maybe_top_up_radio();
                    }
                }
                AudioEvent::TrackEnded { track_id } => {
                    let should_advance = core
                        .state
                        .read()
                        .queue
                        .current_track()
                        .is_some_and(|t| t.id == track_id);
                    if !should_advance {
                        continue;
                    }
                    let next = {
                        let mut s = core.state.write();
                        let shuffle = s.shuffle;
                        let repeat = s.repeat_mode;
                        let radio = s.radio_enabled && !core.is_effective_offline(&s);
                        s.queue.next_with_mode(shuffle, repeat, radio)
                    };
                    if next.is_some() {
                        core.start_playback_for_current(false);
                        core.maybe_top_up_radio();
                    } else {
                        let radio_seed = {
                            let mut s = core.state.write();
                            s.is_playing = false;
                            s.position_ms = 0;
                            s.last_progress_at = None;
                            s.recorded_play_track_id = None;
                            let effective_radio =
                                s.radio_enabled && !core.is_effective_offline(&s);
                            if effective_radio {
                                s.is_buffering = true;
                                s.radio_resume_on_append = true;
                                s.queue.current_track().cloned()
                            } else {
                                s.is_buffering = false;
                                s.radio_resume_on_append = false;
                                None
                            }
                        };
                        core.emit_snapshot();
                        if let Some(seed) = radio_seed {
                            core.ensure_infinite_radio(Some(seed));
                        }
                    }
                }
                AudioEvent::Error(msg) => {
                    {
                        let mut s = core.state.write();
                        s.is_buffering = false;
                        s.is_playing = false;
                        s.needs_reload_on_resume = false;
                        s.last_progress_at = None;
            s.recorded_play_track_id = None;
                    }
                    core.emit_snapshot();
                    core.listener
                        .on_error_banner("Audio playback error".to_string(), msg);
                }
            }
        }
    });
}

fn progress_mode_to_u8(mode: ProgressThrottleMode) -> u8 {
    match mode {
        ProgressThrottleMode::Expanded30Hz => 0,
        ProgressThrottleMode::Browse4Hz => 1,
        ProgressThrottleMode::GameMode1Hz => 2,
        ProgressThrottleMode::Background0Hz => 3,
    }
}

fn u8_to_progress_mode(v: u8) -> ProgressThrottleMode {
    match v {
        0 => ProgressThrottleMode::Expanded30Hz,
        2 => ProgressThrottleMode::GameMode1Hz,
        3 => ProgressThrottleMode::Background0Hz,
        _ => ProgressThrottleMode::Browse4Hz,
    }
}

fn format_hint_from_str(hint: Option<&str>) -> Option<&'static str> {
    match hint {
        Some("m4a") => Some("m4a"),
        Some("webm") => Some("webm"),
        Some("opus") => Some("opus"),
        Some("mp4") => Some("mp4"),
        Some("ogg") => Some("ogg"),
        Some("mp3") => Some("mp3"),
        Some("mkv") => Some("mkv"),
        _ => None,
    }
}

fn merge_home_picks(
    top_played: &[Track],
    chart_tracks: &[Track],
    dismissed: &HashSet<String>,
) -> Vec<Track> {
    let mut out = Vec::with_capacity(top_played.len() + chart_tracks.len());
    let mut seen = HashSet::new();
    for track in top_played.iter().chain(chart_tracks.iter()) {
        if !dismissed.contains(&track.id) && seen.insert(track.id.clone()) {
            out.push(track.clone());
        }
    }
    out
}

fn load_initial_state(store: &LocalStore) -> MutableState {
    let saved_tracks = store.list_saved_tracks().unwrap_or_default();
    let saved_track_ids = saved_tracks.iter().map(|t| t.id.clone()).collect();
    let saved_albums = store.list_saved_albums().unwrap_or_default();
    let saved_album_ids = saved_albums.iter().map(|a| a.id.clone()).collect();
    let custom_playlists = store.list_custom_playlists().unwrap_or_default();

    let downloaded_records = store.list_downloaded_tracks().unwrap_or_default();
    let downloaded_tracks: Vec<Track> = downloaded_records
        .into_iter()
        .filter(|rec| Path::new(&rec.file_path).exists())
        .map(|rec| rec.track)
        .collect();
    let downloaded_track_ids = downloaded_tracks.iter().map(|t| t.id.clone()).collect();

    let dismissed = store.list_dismissed_home_tracks().unwrap_or_default();
    let top_played = store.top_played_tracks(5).unwrap_or_default();
    let recent_filtered: Vec<Track> = store
        .recently_played_tracks(12)
        .unwrap_or_default()
        .into_iter()
        .filter(|t| !dismissed.contains(&t.id))
        .collect();

    let (home_status, home_picks, home_recently_played, home_playlists) =
        if let Some((cached_tracks, cached_playlists)) =
            store.get_cached_home_feeds(HOME_CACHE_TTL_SECS)
        {
            let mut merged = merge_home_picks(&top_played, &cached_tracks, &dismissed);
            if merged.is_empty() {
                merged = cached_tracks;
            }
            (
                LoadStateStatus::Loaded,
                merged,
                recent_filtered,
                cached_playlists,
            )
        } else {
            (
                LoadStateStatus::Idle,
                Vec::new(),
                Vec::new(),
                Vec::new(),
            )
        };

    let (discover_status, discover_latest, discover_artists) =
        if let Some((cached_albums, cached_artists)) =
            store.get_cached_discover_feeds(HOME_CACHE_TTL_SECS)
        {
            (LoadStateStatus::Loaded, cached_albums, cached_artists)
        } else {
            (LoadStateStatus::Idle, Vec::new(), Vec::new())
        };

    let volume = store
        .get_setting("volume")
        .ok()
        .flatten()
        .and_then(|v| v.parse::<f32>().ok())
        .unwrap_or(0.85)
        .clamp(0.0, 1.0);
    let muted = store
        .get_setting("muted")
        .ok()
        .flatten()
        .is_some_and(|v| v == "1")
        || volume <= 0.001;
    let shuffle = store
        .get_setting("shuffle")
        .ok()
        .flatten()
        .is_some_and(|v| v == "1");
    let radio_enabled = store
        .get_setting("radio_enabled")
        .ok()
        .flatten()
        .map(|v| v != "0")
        .unwrap_or(true);
    let repeat_mode = store
        .get_setting("repeat_mode")
        .ok()
        .flatten()
        .and_then(|v| serde_json::from_str::<RepeatMode>(&v).ok())
        .unwrap_or(RepeatMode::Off);
    let crossfade_enabled = store
        .get_setting("crossfade_enabled")
        .ok()
        .flatten()
        .is_some_and(|v| v == "1");
    let crossfade_intensity = store
        .get_setting("crossfade_intensity")
        .ok()
        .flatten()
        .and_then(|v| v.parse::<f32>().ok())
        .unwrap_or(0.50)
        .clamp(0.10, 1.00);
    let game_mode = store
        .get_setting("game_mode")
        .ok()
        .flatten()
        .is_some_and(|v| v == "1");
    let include_youtube_videos = store
        .get_setting("include_youtube_videos")
        .ok()
        .flatten()
        .map(|v| v != "0")
        .unwrap_or(true);
    let last_expanded_tab = store
        .get_setting("last_expanded_tab")
        .ok()
        .flatten()
        .map(|v| {
            if v == "lyrics" {
                ExpandedTab::Lyrics
            } else {
                ExpandedTab::UpNext
            }
        })
        .unwrap_or(ExpandedTab::UpNext);
    let ui_scale = store
        .get_setting("ui_scale")
        .ok()
        .flatten()
        .and_then(|v| v.parse::<f32>().ok())
        .unwrap_or(1.00)
        .clamp(0.55, 1.35);

    let search_history = store
        .get_setting("search_history")
        .ok()
        .flatten()
        .and_then(|v| serde_json::from_str::<Vec<String>>(&v).ok())
        .unwrap_or_default();
    let search_song_history = store
        .get_setting("search_song_history")
        .ok()
        .flatten()
        .and_then(|v| serde_json::from_str::<Vec<Track>>(&v).ok())
        .unwrap_or_default();

    let eq_settings = store
        .get_setting("eq_settings")
        .ok()
        .flatten()
        .and_then(|v| serde_json::from_str::<EqSettings>(&v).ok())
        .unwrap_or_default()
        .clamped();
    let karaoke_settings = store
        .get_setting("karaoke_settings")
        .ok()
        .flatten()
        .and_then(|v| serde_json::from_str::<KaraokeSettings>(&v).ok())
        .unwrap_or_default()
        .clamped();
    let shader_settings = store
        .get_setting("shader_settings")
        .ok()
        .flatten()
        .and_then(|v| serde_json::from_str::<ShaderSettings>(&v).ok())
        .unwrap_or_default();
    let motion_settings = store
        .get_setting("motion_settings")
        .ok()
        .flatten()
        .and_then(|v| serde_json::from_str::<MotionSettings>(&v).ok())
        .unwrap_or_default();
    let mut lyrics_settings = store
        .get_setting("lyrics_settings")
        .ok()
        .flatten()
        .and_then(|v| serde_json::from_str::<LyricsSettings>(&v).ok())
        .unwrap_or_default();
    lyrics_settings.normalize_sources();
    let audio_focus_mode = store
        .get_setting("audio_focus_mode")
        .ok()
        .flatten()
        .and_then(|v| serde_json::from_str::<AudioFocusMode>(&v).ok())
        .unwrap_or(AudioFocusMode::Pause);
    let offline_mode = store
        .get_setting("offline_mode")
        .ok()
        .flatten()
        .is_some_and(|v| v == "1");
    let stream_quality = store
        .get_setting("stream_quality")
        .ok()
        .flatten()
        .and_then(|v| serde_json::from_str::<AudioQuality>(&v).ok())
        .unwrap_or(AudioQuality::Auto);
    let download_quality = store
        .get_setting("download_quality")
        .ok()
        .flatten()
        .and_then(|v| serde_json::from_str::<AudioQuality>(&v).ok())
        .unwrap_or(AudioQuality::High);

    MutableState {
        home_status,
        home_picks,
        home_recently_played,
        home_playlists,
        discover_status,
        discover_latest,
        discover_artists,
        search_query: String::new(),
        search_status: LoadStateStatus::Idle,
        search_results: SearchResults::default(),
        search_filter: SearchFilterTab::All,
        search_history,
        search_song_history,
        live_search_query: String::new(),
        live_search_status: LoadStateStatus::Idle,
        live_search_results: SearchResults::default(),
        live_search_suggestions: Vec::new(),
        include_youtube_videos,
        saved_tracks,
        saved_albums,
        saved_track_ids,
        saved_album_ids,
        custom_playlists,
        downloaded_tracks,
        downloaded_track_ids,
        downloading_track_ids: HashSet::new(),
        active_downloads: Vec::new(),
        needs_reload_on_resume: false,
        queue: QueueState::default(),
        is_playing: false,
        is_buffering: false,
        position_ms: 0,
        duration_ms: 0,
        last_progress_at: None,
        recorded_play_track_id: None,
        volume,
        muted,
        shuffle,
        repeat_mode,
        radio_enabled,
        crossfade_enabled,
        crossfade_intensity,
        game_mode,
        last_expanded_tab,
        eq_settings,
        karaoke_settings,
        karaoke_status: if karaoke_settings.enabled {
            KaraokeRuntimeStatus::DspActive {
                method: karaoke_settings.method,
            }
        } else {
            KaraokeRuntimeStatus::Off
        },
        shader_settings,
        motion_settings,
        lyrics_settings,
        ui_scale,
        audio_focus_mode,
        offline_mode,
        stream_quality,
        download_quality,
        expanded_open: false,
        lyrics_status: LoadStateStatus::Idle,
        lyrics: None,
        lyrics_track_id: None,
        lyrics_attempts: Vec::new(),
        radio_fetching: false,
        radio_resume_on_append: false,
        playback_seq: 0,
        radio_fetch_seq: 0,
        live_search_seq: 0,
        search_seq: 0,
        home_seq: 0,
        discover_seq: 0,
        metadata_seq: 0,
        lyrics_seq: 0,
    }
}

#[allow(clippy::too_many_arguments)]
fn persist_app_settings(
    store: &LocalStore,
    ui_scale: f32,
    lyrics_settings: &LyricsSettings,
    shader_settings: &ShaderSettings,
    motion_settings: &MotionSettings,
    karaoke_settings: &KaraokeSettings,
    eq_settings: &EqSettings,
    crossfade_enabled: bool,
    crossfade_intensity: f32,
    game_mode: bool,
    include_youtube_videos: bool,
    radio_enabled: bool,
    audio_focus_mode: AudioFocusMode,
    offline_mode: bool,
    stream_quality: AudioQuality,
    download_quality: AudioQuality,
) {
    let _ = store.set_setting("ui_scale", &format!("{ui_scale:.2}"));
    if let Ok(json) = serde_json::to_string(lyrics_settings) {
        let _ = store.set_setting("lyrics_settings", &json);
    }
    if let Ok(json) = serde_json::to_string(shader_settings) {
        let _ = store.set_setting("shader_settings", &json);
    }
    if let Ok(json) = serde_json::to_string(motion_settings) {
        let _ = store.set_setting("motion_settings", &json);
    }
    if let Ok(json) = serde_json::to_string(karaoke_settings) {
        let _ = store.set_setting("karaoke_settings", &json);
    }
    if let Ok(json) = serde_json::to_string(eq_settings) {
        let _ = store.set_setting("eq_settings", &json);
    }
    let _ = store.set_setting("crossfade_enabled", if crossfade_enabled { "1" } else { "0" });
    let _ = store.set_setting("crossfade_intensity", &format!("{crossfade_intensity:.2}"));
    let _ = store.set_setting("game_mode", if game_mode { "1" } else { "0" });
    let _ = store.set_setting(
        "include_youtube_videos",
        if include_youtube_videos { "1" } else { "0" },
    );
    let _ = store.set_setting("radio_enabled", if radio_enabled { "1" } else { "0" });
    if let Ok(json) = serde_json::to_string(&audio_focus_mode) {
        let _ = store.set_setting("audio_focus_mode", &json);
    }
    let _ = store.set_setting("offline_mode", if offline_mode { "1" } else { "0" });
    if let Ok(json) = serde_json::to_string(&stream_quality) {
        let _ = store.set_setting("stream_quality", &json);
    }
    if let Ok(json) = serde_json::to_string(&download_quality) {
        let _ = store.set_setting("download_quality", &json);
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn sample_track(id: &str) -> Track {
        Track {
            id: id.to_string(),
            title: format!("Title {id}"),
            artist: "Artist".to_string(),
            artist_id: None,
            album: None,
            album_id: None,
            year: None,
            duration_secs: 180,
            thumbnail_url: None,
            is_video: false,
            is_explicit: false,
        }
    }

    #[test]
    fn queue_play_next_move_and_remove() {
        let mut q = QueueState::default();
        q.play_list(vec![sample_track("a"), sample_track("b"), sample_track("c")], 0);
        q.insert_play_next(vec![sample_track("d")]);
        let ids: Vec<&str> = q.tracks.iter().map(|t| t.id.as_str()).collect();
        assert_eq!(ids, vec!["a", "d", "b", "c"]);

        assert!(q.move_track(3, 1));
        let ids: Vec<&str> = q.tracks.iter().map(|t| t.id.as_str()).collect();
        assert_eq!(ids, vec!["a", "c", "d", "b"]);
        assert_eq!(q.current_index, Some(0));

        assert!(q.move_track(0, 2));
        assert_eq!(q.current_index, Some(2));
        assert_eq!(q.current_track().map(|t| t.id.as_str()), Some("a"));

        let (removed, was_current) = q.remove_at(0);
        assert!(removed && !was_current);
        assert_eq!(q.current_index, Some(1));
        assert_eq!(q.current_track().map(|t| t.id.as_str()), Some("a"));

        let (removed, was_current) = q.remove_at(1);
        assert!(removed && was_current);
        assert_eq!(q.current_track().map(|t| t.id.as_str()), Some("b"));
    }

    #[test]
    fn queue_repeat_modes_and_shuffle() {
        let mut q = QueueState::default();
        q.play_list(vec![sample_track("a"), sample_track("b")], 0);
        assert_eq!(
            q.next_with_mode(false, RepeatMode::One, true).map(|t| t.id),
            Some("a".to_string())
        );
        assert_eq!(
            q.next_with_mode(false, RepeatMode::Off, true).map(|t| t.id),
            Some("b".to_string())
        );
        assert!(q.next_with_mode(false, RepeatMode::Off, true).is_none());
        assert_eq!(
            q.next_with_mode(false, RepeatMode::All, true).map(|t| t.id),
            Some("a".to_string())
        );

        q.play_list(
            vec![
                sample_track("1"),
                sample_track("2"),
                sample_track("3"),
                sample_track("4"),
            ],
            2,
        );
        q.set_shuffled(true, true);
        assert_eq!(q.current_index, Some(0));
        assert_eq!(q.current_track().map(|t| t.id.as_str()), Some("3"));
        q.set_shuffled(false, true);
        let ids: Vec<&str> = q.tracks.iter().map(|t| t.id.as_str()).collect();
        assert_eq!(ids, vec!["1", "2", "3", "4"]);
        assert_eq!(q.current_index, Some(2));
    }

    #[test]
    fn queue_radio_boundary_scopes_playlist_when_disabled() {
        let mut q = QueueState::default();
        q.play_list(vec![sample_track("p1"), sample_track("p2")], 0);
        q.append_up_next(vec![sample_track("r1"), sample_track("r2")]);
        assert_eq!(q.playlist_end_idx, 2);

        assert_eq!(
            q.next_with_mode(false, RepeatMode::Off, false).map(|t| t.id),
            Some("p2".to_string())
        );
        assert!(q.next_with_mode(false, RepeatMode::Off, false).is_none());
        assert_eq!(
            q.next_with_mode(false, RepeatMode::All, false).map(|t| t.id),
            Some("p1".to_string())
        );
    }

    #[test]
    fn app_settings_persist_and_reload_via_local_store() {
        let store = LocalStore::open_in_memory().expect("in-memory sqlite");
        let mut lyrics_settings = LyricsSettings {
            translate_lyrics: true,
            translation_lang: "es".to_string(),
            offset_ms: -250,
            ..Default::default()
        };
        lyrics_settings.source_order.swap(0, 2);
        let shader_settings = ShaderSettings {
            enabled: false,
            opacity: 0.65,
            ..Default::default()
        };
        let motion_settings = MotionSettings {
            fluidness: 0.45,
            sleek_curves: false,
        };
        let karaoke_settings = KaraokeSettings {
            enabled: true,
            vocal_reduction: 0.8,
            ..Default::default()
        };
        let eq_settings = EqSettings {
            enabled: true,
            ..Default::default()
        };

        persist_app_settings(
            &store,
            1.15,
            &lyrics_settings,
            &shader_settings,
            &motion_settings,
            &karaoke_settings,
            &eq_settings,
            true,
            0.75,
            true,
            false,
            false,
            AudioFocusMode::Pause,
            false,
            AudioQuality::Auto,
            AudioQuality::High,
        );

        let reloaded = load_initial_state(&store);
        assert!((reloaded.ui_scale - 1.15).abs() < 0.01);
        assert!(reloaded.lyrics_settings.translate_lyrics);
        assert_eq!(reloaded.lyrics_settings.translation_lang, "es");
        assert_eq!(reloaded.lyrics_settings.offset_ms, -250);
        assert_eq!(
            reloaded.lyrics_settings.source_order[0].source,
            LyricsSource::Lrclib
        );
        assert!(!reloaded.shader_settings.enabled);
        assert!((reloaded.motion_settings.fluidness - 0.45).abs() < 0.01);
        assert!(reloaded.karaoke_settings.enabled);
        assert!(reloaded.eq_settings.enabled);
        assert!(reloaded.crossfade_enabled);
        assert!((reloaded.crossfade_intensity - 0.75).abs() < 0.01);
        assert!(reloaded.game_mode);
        assert!(!reloaded.include_youtube_videos);
        assert!(!reloaded.radio_enabled);
        assert!(!reloaded.expanded_open);
        assert_eq!(reloaded.lyrics_status, LoadStateStatus::Idle);
        assert!(reloaded.lyrics.is_none());
    }

    #[test]
    fn custom_playlist_crud_persists_via_local_store() {
        let store = LocalStore::open_in_memory().expect("in-memory sqlite");
        let mut pl = CustomPlaylist {
            id: "local-pl-1001".to_string(),
            name: "Late Night".to_string(),
            cover_url: None,
            tracks: Vec::new(),
            created_at: 1000,
            updated_at: 1000,
        };
        store.save_custom_playlist(&pl).expect("create playlist");

        let t1 = sample_track("vid_a");
        let t2 = sample_track("vid_b");
        pl.tracks.push(t1.clone());
        pl.tracks.push(t2.clone());
        pl.name = "Late Night Mix".to_string();
        pl.updated_at = 2000;
        store.save_custom_playlist(&pl).expect("update playlist");

        let listed = store.list_custom_playlists().expect("list playlists");
        assert_eq!(listed.len(), 1);
        assert_eq!(listed[0].name, "Late Night Mix");
        assert_eq!(listed[0].tracks.len(), 2);

        pl.tracks.retain(|t| t.id != t1.id);
        store.save_custom_playlist(&pl).expect("remove track");
        let reloaded = load_initial_state(&store);
        assert_eq!(reloaded.custom_playlists.len(), 1);
        assert_eq!(reloaded.custom_playlists[0].tracks.len(), 1);
        assert_eq!(reloaded.custom_playlists[0].tracks[0].id, "vid_b");

        store
            .delete_custom_playlist(&pl.id)
            .expect("delete playlist");
        let after_delete = store.list_custom_playlists().expect("list after delete");
        assert!(after_delete.is_empty());
    }

    #[test]
    fn add_to_queue_prioritizes_above_radio_tracks() {
        let mut q = QueueState::default();
        q.play_list(vec![sample_track("p1")], 0);
        q.append_up_next(vec![sample_track("r1"), sample_track("r2")]);
        assert_eq!(q.playlist_end_idx, 1);

        q.enqueue_user_track(sample_track("u1"));
        q.enqueue_user_track(sample_track("u2"));
        let ids: Vec<&str> = q.tracks.iter().map(|t| t.id.as_str()).collect();
        assert_eq!(ids, vec!["p1", "u1", "u2", "r1", "r2"]);
        assert_eq!(q.playlist_end_idx, 3);

        // Promoting a track already in the radio tail moves it above radio tracks.
        q.enqueue_user_track(sample_track("r2"));
        let promoted: Vec<&str> = q.tracks.iter().map(|t| t.id.as_str()).collect();
        assert_eq!(promoted, vec!["p1", "u1", "u2", "r2", "r1"]);
        assert_eq!(q.playlist_end_idx, 4);
    }

    #[test]
    fn endless_radio_history_trim_allows_fresh_refill() {
        let mut q = QueueState::default();
        q.play_list(vec![sample_track("seed")], 0);
        for i in 0..15 {
            q.push_history(sample_track(&format!("h{i}")));
        }
        let dupes: Vec<Track> = (0..15).map(|i| sample_track(&format!("h{i}"))).collect();
        assert_eq!(q.append_up_next(dupes.clone()), 0);
        q.trim_history_keep_recent(10);
        assert_eq!(q.history.len(), 10);
        assert_eq!(q.append_up_next(dupes), 5);
    }
}
