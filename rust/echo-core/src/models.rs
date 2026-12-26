use serde::{Deserialize, Serialize};

#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize, uniffi::Record)]
pub struct Track {
    pub id: String,
    pub title: String,
    pub artist: String,
    #[serde(default)]
    pub artist_id: Option<String>,
    pub album: Option<String>,
    #[serde(default)]
    pub album_id: Option<String>,
    pub year: Option<String>,
    pub duration_secs: u32,
    pub thumbnail_url: Option<String>,
    #[serde(default)]
    pub is_video: bool,
    #[serde(default)]
    pub is_explicit: bool,
}

#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize, uniffi::Record)]
pub struct AlbumItem {
    pub id: String,
    pub title: String,
    pub subtitle: String,
    pub thumbnail_url: Option<String>,
    pub is_playlist: bool,
}

#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize, uniffi::Record)]
pub struct CustomPlaylist {
    pub id: String,
    pub name: String,
    #[serde(default)]
    pub cover_url: Option<String>,
    #[serde(default)]
    pub tracks: Vec<Track>,
    pub created_at: i64,
    pub updated_at: i64,
}

impl CustomPlaylist {
    pub fn to_album_item(&self) -> AlbumItem {
        let count = self.tracks.len();
        let subtitle = format!(
            "Playlist • {count} {}",
            if count == 1 { "song" } else { "songs" }
        );
        let thumbnail_url = self
            .cover_url
            .clone()
            .filter(|s| !s.trim().is_empty())
            .or_else(|| self.tracks.first().and_then(|t| t.thumbnail_url.clone()));
        AlbumItem {
            id: self.id.clone(),
            title: self.name.clone(),
            subtitle,
            thumbnail_url,
            is_playlist: true,
        }
    }

    /// Returns up to 4 unique track thumbnail URLs for a 2x2 collage when no custom cover is set.
    pub fn collage_urls(&self) -> Vec<String> {
        if self
            .cover_url
            .as_deref()
            .is_some_and(|s| !s.trim().is_empty())
        {
            return Vec::new();
        }
        let mut urls = Vec::with_capacity(4);
        for track in &self.tracks {
            let Some(url) = track.thumbnail_url.as_deref().map(str::trim) else {
                continue;
            };
            if url.is_empty() || urls.iter().any(|existing: &String| existing == url) {
                continue;
            }
            urls.push(url.to_string());
            if urls.len() == 4 {
                break;
            }
        }
        urls
    }
}

#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize, uniffi::Record)]
pub struct ArtistItem {
    pub id: String,
    pub name: String,
    pub thumbnail_url: Option<String>,
}

#[derive(Clone, Debug, PartialEq, Eq, uniffi::Record)]
pub struct ArtistDetail {
    pub id: String,
    pub name: String,
    pub thumbnail_url: Option<String>,
    pub description: Option<String>,
    pub subscriber_count: Option<u64>,
    pub tracks: Vec<Track>,
    pub albums: Vec<AlbumItem>,
    pub similar_artists: Vec<ArtistItem>,
}

#[derive(Clone, Debug, Default, PartialEq, Eq, uniffi::Record)]
pub struct SearchResults {
    pub songs: Vec<Track>,
    pub videos: Vec<Track>,
    pub albums: Vec<AlbumItem>,
    pub artists: Vec<ArtistItem>,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, Default, uniffi::Enum)]
pub enum SearchFilterTab {
    #[default]
    All,
    Songs,
    Videos,
    Albums,
    Playlists,
    Artists,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize, uniffi::Enum)]
pub enum LyricsSource {
    BetterLyricsUnison,
    BetterLyricsApi,
    Lrclib,
    YouTubeMusic,
    NetEase,
}

impl LyricsSource {
    pub fn all() -> [Self; 5] {
        [
            Self::BetterLyricsUnison,
            Self::BetterLyricsApi,
            Self::Lrclib,
            Self::NetEase,
            Self::YouTubeMusic,
        ]
    }
}

#[derive(Clone, Debug, PartialEq, Eq, uniffi::Enum)]
pub enum LyricsSourceAttemptStatus {
    Found,
    NotFound,
    Error { message: String },
    Skipped,
}

#[derive(Clone, Debug, PartialEq, Eq, uniffi::Record)]
pub struct LyricsSourceAttempt {
    pub source: LyricsSource,
    pub status: LyricsSourceAttemptStatus,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize, uniffi::Record)]
pub struct LyricsSourcePref {
    pub source: LyricsSource,
    pub enabled: bool,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, Serialize, Deserialize, uniffi::Enum)]
pub enum SyncKind {
    RichWord,
    Line,
    Plain,
}

#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize, uniffi::Record)]
pub struct LyricWord {
    pub start_ms: u64,
    pub end_ms: u64,
    pub text: String,
}

#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize, uniffi::Record)]
pub struct LyricLine {
    pub start_ms: u64,
    pub end_ms: u64,
    pub text: String,
    pub words: Vec<LyricWord>,
    #[serde(default)]
    pub background_text: Option<String>,
    #[serde(default)]
    pub translation_text: Option<String>,
    #[serde(default)]
    pub romanization_text: Option<String>,
    #[serde(default)]
    pub secondary_voice: bool,
    #[serde(default)]
    pub background_start_ms: Option<u64>,
    #[serde(default)]
    pub background_end_ms: Option<u64>,
    #[serde(default)]
    pub background_words: Vec<LyricWord>,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, Default, Serialize, Deserialize, uniffi::Enum)]
pub enum RepeatMode {
    #[default]
    Off,
    All,
    One,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, Default, Serialize, Deserialize, uniffi::Enum)]
pub enum LyricsAlign {
    #[default]
    Left,
    Center,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, Default, Serialize, Deserialize, uniffi::Enum)]
pub enum LyricsTheme {
    Default,
    Hdr,
    #[default]
    Spotlight,
    Minimal,
    AppleMusic,
    DynamicBackground,
    Lucid,
}

fn default_true() -> bool {
    true
}

fn default_bounce_level() -> f32 {
    1.0
}

#[derive(Clone, Debug, PartialEq, Serialize, Deserialize, uniffi::Record)]
#[serde(default)]
pub struct LyricsSettings {
    #[serde(default)]
    pub theme: LyricsTheme,
    #[serde(default = "default_true")]
    pub glow: bool,
    pub align: LyricsAlign,
    pub font_size: f32,
    pub line_gap: f32,
    pub word_sync: bool,
    pub focus_fade: bool,
    pub show_background_vocals: bool,
    pub offset_ms: i64,
    pub stylized_animations: bool,
    pub letter_wave: bool,
    #[serde(default = "default_bounce_level")]
    pub bounce_level: f32,
    pub auto_scroll_unsynced: bool,
    pub translate_lyrics: bool,
    pub translation_lang: String,
    pub romanize_lyrics: bool,
    pub source_order: Vec<LyricsSourcePref>,
}

impl Default for LyricsSettings {
    fn default() -> Self {
        Self {
            theme: LyricsTheme::Spotlight,
            glow: true,
            align: LyricsAlign::Left,
            font_size: 32.0,
            line_gap: 24.0,
            word_sync: true,
            focus_fade: true,
            show_background_vocals: true,
            offset_ms: 0,
            stylized_animations: true,
            letter_wave: false,
            bounce_level: 1.0,
            auto_scroll_unsynced: true,
            translate_lyrics: false,
            translation_lang: "en".to_string(),
            romanize_lyrics: false,
            source_order: vec![
                LyricsSourcePref {
                    source: LyricsSource::BetterLyricsUnison,
                    enabled: true,
                },
                LyricsSourcePref {
                    source: LyricsSource::BetterLyricsApi,
                    enabled: true,
                },
                LyricsSourcePref {
                    source: LyricsSource::Lrclib,
                    enabled: true,
                },
                LyricsSourcePref {
                    source: LyricsSource::NetEase,
                    enabled: true,
                },
                LyricsSourcePref {
                    source: LyricsSource::YouTubeMusic,
                    enabled: true,
                },
            ],
        }
    }
}

impl LyricsSettings {
    pub fn normalize_sources(&mut self) {
        for src in LyricsSource::all() {
            if !self.source_order.iter().any(|p| p.source == src) {
                self.source_order.push(LyricsSourcePref {
                    source: src,
                    enabled: true,
                });
            }
        }
    }
}

pub const EQ_BAND_FREQS: [f32; 10] = [
    32.0, 64.0, 125.0, 250.0, 500.0, 1000.0, 2000.0, 4000.0, 8000.0, 16000.0,
];

#[derive(Clone, Copy, Debug, PartialEq, Eq, Default, Serialize, Deserialize, uniffi::Enum)]
pub enum EqPreset {
    #[default]
    Flat,
    BassBoost,
    Vocal,
    TrebleBoost,
    Acoustic,
    Electronic,
    Custom,
}

impl EqPreset {
    pub fn gains_db(self) -> [f32; 10] {
        match self {
            Self::Flat | Self::Custom => [0.0; 10],
            Self::BassBoost => [6.0, 5.0, 3.5, 1.5, 0.0, 0.0, 0.0, 0.5, 1.0, 1.0],
            Self::Vocal => [-2.0, -1.5, -0.5, 1.5, 3.5, 4.5, 4.0, 2.5, 1.0, 0.0],
            Self::TrebleBoost => [0.0, 0.0, 0.0, 0.0, 0.5, 1.5, 3.0, 4.5, 5.5, 6.0],
            Self::Acoustic => [2.5, 2.0, 1.0, 0.5, 1.5, 2.0, 2.5, 3.0, 2.5, 1.5],
            Self::Electronic => [4.5, 4.0, 1.5, 0.0, -1.5, 0.5, 2.0, 3.5, 4.5, 5.0],
        }
    }
}

fn default_eq_intensity() -> f32 {
    1.0
}

#[derive(Clone, Debug, PartialEq, Serialize, Deserialize)]
#[serde(default)]
pub struct EqSettings {
    pub enabled: bool,
    pub preset: EqPreset,
    pub bands_db: [f32; 10],
    #[serde(default = "default_eq_intensity")]
    pub intensity: f32,
}

impl Default for EqSettings {
    fn default() -> Self {
        Self {
            enabled: false,
            preset: EqPreset::Flat,
            bands_db: [0.0; 10],
            intensity: 1.0,
        }
    }
}

impl EqSettings {
    pub fn clamped(mut self) -> Self {
        for g in &mut self.bands_db {
            *g = g.clamp(-12.0, 12.0);
        }
        self.intensity = self.intensity.clamp(0.0, 1.5);
        self
    }

    pub fn to_bridge(&self) -> EqSettingsBridge {
        EqSettingsBridge {
            enabled: self.enabled,
            preset: self.preset,
            bands_db: self.bands_db.to_vec(),
            intensity: self.intensity,
        }
    }

    pub fn from_bridge(b: EqSettingsBridge) -> Self {
        let mut bands = [0.0f32; 10];
        for (i, val) in b.bands_db.into_iter().take(10).enumerate() {
            bands[i] = val;
        }
        Self {
            enabled: b.enabled,
            preset: b.preset,
            bands_db: bands,
            intensity: b.intensity,
        }
        .clamped()
    }
}

#[derive(Clone, Debug, PartialEq, uniffi::Record)]
pub struct EqSettingsBridge {
    pub enabled: bool,
    pub preset: EqPreset,
    pub bands_db: Vec<f32>,
    pub intensity: f32,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, Default, Serialize, Deserialize, uniffi::Enum)]
pub enum KaraokeMethod {
    #[default]
    HardPhaseCancel,
    SpectralCenter,
    YtmInstrumental,
    AiStemSeparation,
}

impl KaraokeMethod {
    pub fn from_u8(v: u8) -> Self {
        match v {
            1 => Self::SpectralCenter,
            2 => Self::YtmInstrumental,
            3 => Self::AiStemSeparation,
            _ => Self::HardPhaseCancel,
        }
    }

    pub fn to_u8(self) -> u8 {
        match self {
            Self::HardPhaseCancel => 0,
            Self::SpectralCenter => 1,
            Self::YtmInstrumental => 2,
            Self::AiStemSeparation => 3,
        }
    }
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, Default, Serialize, Deserialize, uniffi::Enum)]
pub enum KaraokeDspFallback {
    #[default]
    HardPhaseCancel,
    SpectralCenter,
}

impl KaraokeDspFallback {
    pub fn to_method(self) -> KaraokeMethod {
        match self {
            Self::HardPhaseCancel => KaraokeMethod::HardPhaseCancel,
            Self::SpectralCenter => KaraokeMethod::SpectralCenter,
        }
    }

    pub fn from_u8(v: u8) -> Self {
        match v {
            1 => Self::SpectralCenter,
            _ => Self::HardPhaseCancel,
        }
    }

    pub fn to_u8(self) -> u8 {
        match self {
            Self::HardPhaseCancel => 0,
            Self::SpectralCenter => 1,
        }
    }
}

#[derive(Clone, Debug, Default, PartialEq, uniffi::Enum)]
pub enum KaraokeRuntimeStatus {
    #[default]
    Off,
    DspActive {
        method: KaraokeMethod,
    },
    SearchingYtm,
    YtmMatched {
        matched: Track,
        candidates: Vec<Track>,
    },
    YtmFallbackDsp {
        reason: String,
        candidates: Vec<Track>,
    },
    AiModelMissing,
    AiDownloadingModel {
        progress: f32,
    },
    AiSeparating {
        progress: f32,
        using_preview: bool,
        backend: String,
    },
    AiReady {
        track_id: String,
        backend: String,
    },
    Error {
        message: String,
    },
}

#[derive(Clone, Copy, Debug, PartialEq, Serialize, Deserialize, uniffi::Record)]
#[serde(default)]
pub struct KaraokeSettings {
    pub enabled: bool,
    pub method: KaraokeMethod,
    pub fallback_dsp: KaraokeDspFallback,
    pub vocal_reduction: f32,
    pub low_cut_hz: f32,
    pub high_cut_hz: f32,
    pub side_boost: f32,
    pub spectral_aggressiveness: f32,
    pub spectral_pan_tolerance: f32,
    pub ytm_max_duration_diff_secs: u32,
    pub ai_preview_dsp: bool,
}

impl Default for KaraokeSettings {
    fn default() -> Self {
        Self {
            enabled: false,
            method: KaraokeMethod::HardPhaseCancel,
            fallback_dsp: KaraokeDspFallback::HardPhaseCancel,
            vocal_reduction: 1.0,
            low_cut_hz: 140.0,
            high_cut_hz: 10000.0,
            side_boost: 1.25,
            spectral_aggressiveness: 2.0,
            spectral_pan_tolerance: 0.15,
            ytm_max_duration_diff_secs: 5,
            ai_preview_dsp: true,
        }
    }
}

impl KaraokeSettings {
    pub fn clamped(self) -> Self {
        let low = self.low_cut_hz.clamp(80.0, 350.0);
        let high = self.high_cut_hz.clamp(3000.0, 16000.0).max(low + 500.0);
        Self {
            enabled: self.enabled,
            method: self.method,
            fallback_dsp: self.fallback_dsp,
            vocal_reduction: self.vocal_reduction.clamp(0.0, 1.0),
            low_cut_hz: low,
            high_cut_hz: high,
            side_boost: self.side_boost.clamp(1.0, 1.8),
            spectral_aggressiveness: self.spectral_aggressiveness.clamp(0.5, 4.0),
            spectral_pan_tolerance: self.spectral_pan_tolerance.clamp(0.0, 0.5),
            ytm_max_duration_diff_secs: self.ytm_max_duration_diff_secs.clamp(2, 15),
            ai_preview_dsp: self.ai_preview_dsp,
        }
    }
}

#[derive(Clone, Copy, Debug, PartialEq, Serialize, Deserialize, uniffi::Record)]
#[serde(default)]
pub struct ShaderSettings {
    pub enabled: bool,
    pub audio_reactive: bool,
    pub show_on_browse_pages: bool,
    pub pause_when_inactive: bool,
    pub opacity: f32,
    pub warp_intensity: f32,
    pub blur_passes: u32,
    pub saturation: f32,
    pub dithering: f32,
    pub dim_bright_artwork: bool,
    pub dim_strength: f32,
    pub animation_speed: f32,
    pub transition_duration_ms: u32,
    pub beat_threshold: f32,
    pub speed_multiplier: f32,
    pub scale_boost_pct: f32,
    pub seekbar_match_album_art: bool,
    pub seekbar_custom_color: u32,
    #[serde(default)]
    pub animated_cover_art: bool,
    #[serde(default)]
    pub full_bleed_rotating_blur: bool,
    #[serde(default)]
    pub glass_top_picks: bool,
}

impl Default for ShaderSettings {
    fn default() -> Self {
        Self {
            enabled: true,
            audio_reactive: true,
            show_on_browse_pages: false,
            pause_when_inactive: true,
            opacity: 0.90,
            warp_intensity: 0.70,
            blur_passes: 8,
            saturation: 1.50,
            dithering: 0.0,
            dim_bright_artwork: false,
            dim_strength: 0.30,
            animation_speed: 1.00,
            transition_duration_ms: 1000,
            beat_threshold: 0.75,
            speed_multiplier: 4.0,
            scale_boost_pct: 2.0,
            seekbar_match_album_art: true,
            seekbar_custom_color: 0x3A3A3CFF,
            animated_cover_art: false,
            full_bleed_rotating_blur: false,
            glass_top_picks: false,
        }
    }
}

#[derive(Clone, Copy, Debug, PartialEq, Serialize, Deserialize, uniffi::Record)]
#[serde(default)]
pub struct MotionSettings {
    pub fluidness: f32,
    pub sleek_curves: bool,
}

impl Default for MotionSettings {
    fn default() -> Self {
        Self {
            fluidness: 0.20,
            sleek_curves: true,
        }
    }
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, Default, Serialize, Deserialize, uniffi::Enum)]
pub enum AudioFocusMode {
    #[default]
    Pause,
    Duck,
    Ignore,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, Default, Serialize, Deserialize, uniffi::Enum)]
pub enum AudioQuality {
    #[default]
    Auto,
    High,
    Medium,
    DataSaver,
}

impl AudioQuality {
    pub fn max_bitrate_bps(self) -> Option<u32> {
        match self {
            Self::Auto | Self::High => None,
            Self::Medium => Some(160_000),
            Self::DataSaver => Some(96_000),
        }
    }
}

#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize, uniffi::Record)]
pub struct TrackPlayStat {
    pub track: Track,
    pub play_count: u64,
}

#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize, uniffi::Record)]
pub struct ArtistPlayStat {
    pub artist: String,
    pub play_count: u64,
    pub played_ms: u64,
}

#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize, uniffi::Record)]
pub struct DailyPlayStat {
    pub day_label: String,
    pub play_count: u64,
    pub played_ms: u64,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, Default, Serialize, Deserialize, uniffi::Enum)]
pub enum StatsPeriod {
    Daily,
    #[default]
    Weekly,
    Monthly,
    Yearly,
}

#[derive(Clone, Debug, Default, PartialEq, Eq, uniffi::Record)]
pub struct ListeningStats {
    pub total_tracks_played: u64,
    pub total_listening_ms: u64,
    pub top_tracks: Vec<TrackPlayStat>,
    pub top_artists: Vec<ArtistPlayStat>,
    pub daily_activity: Vec<DailyPlayStat>,
}

#[derive(Clone, Debug, PartialEq, Serialize, Deserialize)]
#[serde(default)]
pub struct EchoPreferencesExport {
    pub ui_scale: f32,
    pub lyrics_settings: LyricsSettings,
    pub shader_settings: ShaderSettings,
    pub motion_settings: MotionSettings,
    pub karaoke_settings: KaraokeSettings,
    pub eq_settings: EqSettings,
    pub crossfade_enabled: bool,
    pub crossfade_intensity: f32,
    #[serde(default)]
    pub game_mode: bool,
    #[serde(default = "default_true")]
    pub include_youtube_videos: bool,
    #[serde(default)]
    pub audio_focus_mode: AudioFocusMode,
    #[serde(default)]
    pub offline_mode: bool,
    #[serde(default)]
    pub stream_quality: AudioQuality,
    #[serde(default)]
    pub download_quality: AudioQuality,
}

impl Default for EchoPreferencesExport {
    fn default() -> Self {
        Self {
            ui_scale: 1.00,
            lyrics_settings: LyricsSettings::default(),
            shader_settings: ShaderSettings::default(),
            motion_settings: MotionSettings::default(),
            karaoke_settings: KaraokeSettings::default(),
            eq_settings: EqSettings::default(),
            crossfade_enabled: false,
            crossfade_intensity: 0.50,
            game_mode: false,
            include_youtube_videos: true,
            audio_focus_mode: AudioFocusMode::Pause,
            offline_mode: false,
            stream_quality: AudioQuality::Auto,
            download_quality: AudioQuality::High,
        }
    }
}

#[derive(Clone, Debug, PartialEq, uniffi::Record)]
pub struct AppSettings {
    pub ui_scale: f32,
    pub lyrics_settings: LyricsSettings,
    pub shader_settings: ShaderSettings,
    pub motion_settings: MotionSettings,
    pub karaoke_settings: KaraokeSettings,
    pub eq_settings: EqSettingsBridge,
    pub crossfade_enabled: bool,
    pub crossfade_intensity: f32,
    pub game_mode: bool,
    pub include_youtube_videos: bool,
    pub radio_enabled: bool,
    pub audio_focus_mode: AudioFocusMode,
    pub offline_mode: bool,
    pub stream_quality: AudioQuality,
    pub download_quality: AudioQuality,
}

impl Default for AppSettings {
    fn default() -> Self {
        Self {
            ui_scale: 1.00,
            lyrics_settings: LyricsSettings::default(),
            shader_settings: ShaderSettings::default(),
            motion_settings: MotionSettings::default(),
            karaoke_settings: KaraokeSettings::default(),
            eq_settings: EqSettings::default().to_bridge(),
            crossfade_enabled: false,
            crossfade_intensity: 0.50,
            game_mode: false,
            include_youtube_videos: true,
            radio_enabled: true,
            audio_focus_mode: AudioFocusMode::Pause,
            offline_mode: false,
            stream_quality: AudioQuality::Auto,
            download_quality: AudioQuality::High,
        }
    }
}

#[derive(Clone, Debug, PartialEq, Eq, Serialize, Deserialize, uniffi::Record)]
pub struct LyricsData {
    pub source: LyricsSource,
    pub sync_kind: SyncKind,
    pub lines: Vec<LyricLine>,
}

#[derive(Clone, Copy, Debug, PartialEq)]
pub struct AmbientPalette {
    /// Hue in [0.0, 1.0], saturation in [0.35, 0.65], lightness in [0.12, 0.22].
    pub primary_hsl: [f32; 3],
    pub secondary_hsl: [f32; 3],
}

impl Default for AmbientPalette {
    fn default() -> Self {
        Self {
            primary_hsl: [0.68, 0.48, 0.16],
            secondary_hsl: [0.80, 0.45, 0.14],
        }
    }
}

#[derive(Clone, Copy, Debug, PartialEq, uniffi::Record)]
pub struct AmbientPaletteBridge {
    pub primary_h: f32,
    pub primary_s: f32,
    pub primary_l: f32,
    pub secondary_h: f32,
    pub secondary_s: f32,
    pub secondary_l: f32,
}

impl From<AmbientPalette> for AmbientPaletteBridge {
    fn from(p: AmbientPalette) -> Self {
        Self {
            primary_h: p.primary_hsl[0],
            primary_s: p.primary_hsl[1],
            primary_l: p.primary_hsl[2],
            secondary_h: p.secondary_hsl[0],
            secondary_s: p.secondary_hsl[1],
            secondary_l: p.secondary_hsl[2],
        }
    }
}

impl Default for AmbientPaletteBridge {
    fn default() -> Self {
        AmbientPalette::default().into()
    }
}

#[derive(Clone, Debug, PartialEq, uniffi::Record)]
pub struct CroppedArtworkInfo {
    pub local_file_path: String,
    pub cover_luminance: f32,
    pub palette: AmbientPaletteBridge,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, Default, Serialize, Deserialize, uniffi::Enum)]
pub enum ExpandedTab {
    #[default]
    UpNext,
    Lyrics,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, Default, uniffi::Enum)]
pub enum ProgressThrottleMode {
    Expanded30Hz,
    #[default]
    Browse4Hz,
    GameMode1Hz,
    Background0Hz,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, Default, uniffi::Record)]
pub struct TempStorageStats {
    pub audio_bytes: u64,
    pub stems_bytes: u64,
    pub motion_bytes: u64,
}

#[derive(Clone, Debug, PartialEq, Eq, uniffi::Enum)]
pub enum LoadStateStatus {
    Idle,
    Loading,
    Loaded,
    Error { message: String },
}

#[derive(Clone, Debug, PartialEq, uniffi::Record)]
pub struct ActiveDownload {
    pub track: Track,
    pub progress: f32,
}

#[derive(Clone, Debug, PartialEq, uniffi::Record)]
pub struct UiStateSnapshot {
    pub home_status: LoadStateStatus,
    pub home_picks: Vec<Track>,
    pub home_recently_played: Vec<Track>,
    pub home_playlists: Vec<AlbumItem>,

    pub discover_status: LoadStateStatus,
    pub discover_latest: Vec<AlbumItem>,
    pub discover_artists: Vec<ArtistItem>,

    pub search_query: String,
    pub search_status: LoadStateStatus,
    pub search_results: SearchResults,
    pub search_filter: SearchFilterTab,
    pub search_history: Vec<String>,
    pub search_song_history: Vec<Track>,
    pub live_search_query: String,
    pub live_search_status: LoadStateStatus,
    pub live_search_results: SearchResults,
    pub live_search_suggestions: Vec<String>,
    pub include_youtube_videos: bool,

    pub saved_tracks: Vec<Track>,
    pub saved_albums: Vec<AlbumItem>,
    pub saved_track_ids: Vec<String>,
    pub saved_album_ids: Vec<String>,
    pub custom_playlists: Vec<CustomPlaylist>,
    pub downloaded_tracks: Vec<Track>,
    pub downloaded_track_ids: Vec<String>,
    pub downloading_track_ids: Vec<String>,
    pub active_downloads: Vec<ActiveDownload>,

    pub queue_tracks: Vec<Track>,
    pub current_index: Option<u32>,
    pub playlist_end_idx: u32,
    pub current_track: Option<Track>,
    pub is_playing: bool,
    pub is_buffering: bool,
    pub position_ms: u64,
    pub duration_ms: u64,

    pub volume: f32,
    pub muted: bool,
    pub shuffle: bool,
    pub repeat_mode: RepeatMode,
    pub radio_enabled: bool,
    pub crossfade_enabled: bool,
    pub crossfade_intensity: f32,
    pub game_mode: bool,
    pub last_expanded_tab: ExpandedTab,

    pub eq_settings: EqSettingsBridge,
    pub karaoke_settings: KaraokeSettings,
    pub karaoke_status: KaraokeRuntimeStatus,
    pub shader_settings: ShaderSettings,
    pub motion_settings: MotionSettings,
    pub lyrics_settings: LyricsSettings,
    pub ui_scale: f32,
    pub audio_focus_mode: AudioFocusMode,
    pub offline_mode: bool,
    pub stream_quality: AudioQuality,
    pub download_quality: AudioQuality,

    pub expanded_open: bool,
    pub lyrics_status: LoadStateStatus,
    pub lyrics: Option<LyricsData>,
    pub lyrics_track_id: Option<String>,
    pub lyrics_attempts: Vec<LyricsSourceAttempt>,
}

fn parse_semver_triplet(raw: &str) -> Option<(u64, u64, u64)> {
    let core = raw
        .trim()
        .trim_start_matches(['v', 'V'])
        .split(['-', '+'])
        .next()?;
    let mut parts = core.split('.');
    let major = parts.next()?.parse::<u64>().ok()?;
    let minor = parts.next().unwrap_or("0").parse::<u64>().ok()?;
    let patch = parts.next().unwrap_or("0").parse::<u64>().ok()?;
    Some((major, minor, patch))
}

/// Returns true when `latest_tag` represents a strictly newer `major.minor.patch` version.
pub fn is_newer_semver(latest_tag: &str, current_version: &str) -> bool {
    match (
        parse_semver_triplet(latest_tag),
        parse_semver_triplet(current_version),
    ) {
        (Some(latest), Some(current)) => latest > current,
        _ => false,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn lyrics_theme_roundtrips() {
        let settings = LyricsSettings {
            theme: LyricsTheme::AppleMusic,
            ..Default::default()
        };
        let json = serde_json::to_string(&settings).expect("serialize settings");
        let back: LyricsSettings = serde_json::from_str(&json).expect("deserialize settings");
        assert_eq!(back.theme, LyricsTheme::AppleMusic);
    }

    #[test]
    fn legacy_lyrics_settings_migrates_new_sources() {
        let legacy_json = r#"{
            "source_order": [
                {"source": "BetterLyricsUnison", "enabled": true},
                {"source": "BetterLyricsApi", "enabled": false},
                {"source": "Lrclib", "enabled": true}
            ]
        }"#;
        let mut parsed: LyricsSettings =
            serde_json::from_str(legacy_json).expect("deserialize legacy settings");
        parsed.normalize_sources();
        assert_eq!(parsed.source_order.len(), 5);
        assert!(!parsed.source_order[1].enabled);
        assert!(
            parsed
                .source_order
                .iter()
                .any(|p| p.source == LyricsSource::YouTubeMusic && p.enabled)
        );
        assert!(
            parsed
                .source_order
                .iter()
                .any(|p| p.source == LyricsSource::NetEase && p.enabled)
        );
    }

    #[test]
    fn custom_playlist_collage_urls_dedupes_and_respects_custom_cover() {
        let mk_track = |id: &str, url: Option<&str>| Track {
            id: id.to_string(),
            title: id.to_string(),
            artist: "Artist".to_string(),
            artist_id: None,
            album: None,
            album_id: None,
            year: None,
            duration_secs: 180,
            thumbnail_url: url.map(str::to_string),
            is_video: false,
            is_explicit: false,
        };
        let mut pl = CustomPlaylist {
            id: "local-pl-1".to_string(),
            name: "Mix".to_string(),
            cover_url: None,
            tracks: vec![
                mk_track("t1", Some("https://img/1.jpg")),
                mk_track("t2", Some("https://img/1.jpg")),
                mk_track("t3", None),
                mk_track("t4", Some("https://img/2.jpg")),
                mk_track("t5", Some("https://img/3.jpg")),
                mk_track("t6", Some("https://img/4.jpg")),
                mk_track("t7", Some("https://img/5.jpg")),
            ],
            created_at: 0,
            updated_at: 0,
        };
        assert_eq!(
            pl.collage_urls(),
            vec![
                "https://img/1.jpg",
                "https://img/2.jpg",
                "https://img/3.jpg",
                "https://img/4.jpg",
            ]
        );
        pl.cover_url = Some("https://img/custom.jpg".to_string());
        assert!(pl.collage_urls().is_empty());
    }

    #[test]
    fn semver_update_comparison_handles_tags_and_prereleases() {
        assert!(is_newer_semver("v0.2.0", "0.1.0"));
        assert!(is_newer_semver("0.1.1", "0.1.0"));
        assert!(is_newer_semver("v1.0.0", "0.9.9"));
        assert!(!is_newer_semver("v0.1.0", "0.1.0"));
        assert!(!is_newer_semver("v0.0.9", "0.1.0"));
        assert!(!is_newer_semver("invalid-tag", "0.1.0"));
    }

    #[test]
    fn shader_settings_default_disables_rotating_blur_and_glass_top_picks() {
        let def = ShaderSettings::default();
        assert!(!def.full_bleed_rotating_blur);
        assert!(!def.glass_top_picks);

        let parsed: ShaderSettings = serde_json::from_str("{}").expect("default legacy json");
        assert!(!parsed.full_bleed_rotating_blur);
        assert!(!parsed.glass_top_picks);
    }
}
