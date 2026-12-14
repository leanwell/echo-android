use std::path::Path;
use std::sync::atomic::{AtomicBool, Ordering};
use std::time::Duration;

use reqwest::Client;
use rustypipe::cache::FileStorage;
use rustypipe::client::{ClientType, RustyPipe};
use rustypipe::model::{
    AlbumItem as RpAlbum, ArtistItem as RpArtist, AudioFormat, ChannelItem as RpChannel,
    MusicPlaylistItem, Thumbnail, TrackItem as RpTrack, VideoItem as RpVideo,
};
use rustypipe::param::search_filter::{ItemType, SearchFilter};
use serde::Deserialize;
use serde_json::json;
use tokio::sync::RwLock;

use crate::error::YtmError;
use crate::models::{AlbumItem, ArtistDetail, ArtistItem, SearchResults, Track};

pub const MAX_SEARCH_QUERY_CHARS: usize = 160;
pub const MIN_YT_VIDEO_DURATION_SECS: u32 = 30;
pub const MAX_YT_VIDEO_DURATION_SECS: u32 = 15 * 60;

fn is_disallowed_query_char(ch: char) -> bool {
    ch.is_control()
        || matches!(
            ch,
            '\u{061C}'
                | '\u{200B}'..='\u{200F}'
                | '\u{202A}'..='\u{202E}'
                | '\u{2066}'..='\u{2069}'
                | '\u{FEFF}'
        )
}

/// Sanitizes search input by removing control/bidi/zero-width characters, collapsing
/// whitespace runs to single spaces, trimming, and capping length to `MAX_SEARCH_QUERY_CHARS`.
pub fn sanitize_search_query(raw: &str) -> String {
    let mut out = String::with_capacity(raw.len().min(MAX_SEARCH_QUERY_CHARS * 4));
    let mut char_count = 0usize;
    let mut prev_space = true;

    for ch in raw.chars() {
        if ch.is_whitespace() {
            if !prev_space && char_count < MAX_SEARCH_QUERY_CHARS {
                out.push(' ');
                char_count += 1;
                prev_space = true;
            }
            continue;
        }
        if is_disallowed_query_char(ch) {
            continue;
        }
        if char_count >= MAX_SEARCH_QUERY_CHARS {
            break;
        }
        out.push(ch);
        char_count += 1;
        prev_space = false;
    }

    if out.ends_with(' ') {
        out.pop();
    }
    out
}

/// Validates YouTube video IDs before interpolating into URLs or local cache paths.
/// YouTube base64url IDs legitimately start with `-` (e.g. `-v1Y79kDwfo`).
pub fn is_safe_video_id(id: &str) -> bool {
    !id.is_empty()
        && id.len() <= 64
        && id
            .bytes()
            .all(|b| b.is_ascii_alphanumeric() || b == b'_' || b == b'-')
}

#[derive(Clone, Debug)]
pub struct ResolvedStream {
    pub url: String,
    pub user_agent: String,
    pub content_length: Option<u64>,
    pub format_hint: Option<&'static str>,
    pub release_year: Option<String>,
}

#[derive(Clone, Debug, Default)]
pub struct TrackMetadataEnrichment {
    pub album: Option<String>,
    pub album_id: Option<String>,
    pub artist_id: Option<String>,
    pub year: Option<String>,
}

#[derive(Clone, Debug)]
struct InnertubeSession {
    visitor_data: String,
    sts: u64,
}

pub struct YouTubeMusicService {
    client: RustyPipe,
    http: Client,
    session: RwLock<Option<InnertubeSession>>,
    deobf_failed: AtomicBool,
}

impl YouTubeMusicService {
    pub fn new(cache_dir: Option<&Path>) -> Result<Self, YtmError> {
        let mut builder = RustyPipe::builder().po_token_cache().no_reporter();
        if let Some(dir) = cache_dir {
            let cache_path = dir.join("rustypipe-cache.json");
            builder = builder
                .storage_dir(dir)
                .storage(Box::new(FileStorage::new(cache_path)));
        }
        let client = builder
            .build()
            .map_err(|e| YtmError::Init(e.to_string()))?;
        let http = Client::builder()
            .timeout(Duration::from_secs(10))
            .build()
            .unwrap_or_else(|_| Client::new());
        Ok(Self {
            client,
            http,
            session: RwLock::new(None),
            deobf_failed: AtomicBool::new(false),
        })
    }

    pub async fn fetch_home_feeds(&self) -> Result<(Vec<Track>, Vec<AlbumItem>), YtmError> {
        let charts = self
            .client
            .query()
            .music_charts(None)
            .await
            .map_err(|e| YtmError::Request(e.to_string()))?;

        let mut tracks: Vec<Track> = charts
            .top_tracks
            .into_iter()
            .chain(charts.trending_tracks)
            .map(map_track)
            .collect();
        dedup_tracks(&mut tracks);
        tracks.truncate(24);

        let mut playlists: Vec<AlbumItem> = charts
            .playlists
            .into_iter()
            .take(24)
            .map(map_playlist_item)
            .collect();

        if playlists.is_empty()
            && let Some(id) = charts.top_playlist_id
        {
            playlists.push(AlbumItem {
                id,
                title: "Top Music Videos".to_string(),
                subtitle: "YouTube Music Charts".to_string(),
                thumbnail_url: tracks.first().and_then(|t| t.thumbnail_url.clone()),
                is_playlist: true,
            });
        }

        Ok((tracks, playlists))
    }

    pub async fn fetch_discover_feeds(&self) -> Result<(Vec<AlbumItem>, Vec<ArtistItem>), YtmError> {
        let query = self.client.query();
        let (albums_res, charts_res) =
            tokio::join!(query.music_new_albums(), query.music_charts(None));

        let albums = albums_res
            .map_err(|e| YtmError::Request(e.to_string()))?
            .into_iter()
            .take(24)
            .map(map_album)
            .collect();

        let artists = match charts_res {
            Ok(charts) => charts.artists.into_iter().take(24).map(map_artist).collect(),
            Err(_) => Vec::new(),
        };

        Ok((albums, artists))
    }

    pub async fn search(
        &self,
        query_text: &str,
        include_youtube_videos: bool,
    ) -> Result<SearchResults, YtmError> {
        let sanitized = sanitize_search_query(query_text);
        if sanitized.is_empty() {
            return Ok(SearchResults::default());
        }
        let trimmed = sanitized.as_str();

        let q = self.client.query();
        let yt_filter = SearchFilter::new().item_type(ItemType::Video);
        let yt_channel_filter = SearchFilter::new().item_type(ItemType::Channel);
        let (
            songs_res,
            albums_res,
            playlists_res,
            artists_res,
            ytm_videos_res,
            yt_videos_res,
            yt_channels_res,
        ) = tokio::join!(
            q.music_search_tracks(trimmed),
            q.music_search_albums(trimmed),
            q.music_search_playlists(trimmed, false),
            q.music_search_artists(trimmed),
            async {
                if include_youtube_videos {
                    Some(q.music_search_videos(trimmed).await)
                } else {
                    None
                }
            },
            async {
                if include_youtube_videos {
                    Some(q.search_filter::<RpVideo, _>(trimmed, &yt_filter).await)
                } else {
                    None
                }
            },
            async {
                if include_youtube_videos {
                    Some(
                        q.search_filter::<RpChannel, _>(trimmed, &yt_channel_filter)
                            .await,
                    )
                } else {
                    None
                }
            },
        );

        let ytm_videos: Vec<Track> = ytm_videos_res
            .and_then(Result::ok)
            .map(|r| r.items.items.into_iter().filter_map(map_ytm_video).collect())
            .unwrap_or_default();

        let yt_videos: Vec<Track> = yt_videos_res
            .and_then(Result::ok)
            .map(|r| {
                r.items
                    .items
                    .into_iter()
                    .filter_map(|v| map_yt_video(v, None))
                    .collect()
            })
            .unwrap_or_default();

        let songs: Vec<Track> = match songs_res {
            Ok(r) => r.items.items.into_iter().map(map_track).collect(),
            Err(e) => {
                if ytm_videos.is_empty() && yt_videos.is_empty() {
                    return Err(YtmError::Request(e.to_string()));
                }
                Vec::new()
            }
        };

        let videos = merge_and_dedup_videos(&songs, ytm_videos, yt_videos);

        let mut albums: Vec<AlbumItem> = albums_res
            .map(|r| r.items.items.into_iter().map(map_album).collect())
            .unwrap_or_default();

        if let Ok(pl) = playlists_res {
            albums.extend(pl.items.items.into_iter().map(map_playlist_item));
        }

        let ytm_artists: Vec<ArtistItem> = artists_res
            .map(|r| r.items.items.into_iter().map(map_artist).collect())
            .unwrap_or_default();

        let yt_channels: Vec<ArtistItem> = yt_channels_res
            .and_then(Result::ok)
            .map(|r| r.items.items.into_iter().map(map_channel_item).collect())
            .unwrap_or_default();

        let artists = merge_and_dedup_artists(ytm_artists, yt_channels);

        Ok(SearchResults {
            songs,
            videos,
            albums,
            artists,
        })
    }

    pub async fn fetch_collection_tracks(
        &self,
        id: &str,
        is_playlist: bool,
    ) -> Result<Vec<Track>, YtmError> {
        let q = self.client.query();
        if is_playlist {
            let playlist = q
                .music_playlist(id)
                .await
                .map_err(|e| YtmError::Request(e.to_string()))?;
            Ok(playlist.tracks.items.into_iter().map(map_track).collect())
        } else {
            let album = q
                .music_album(id)
                .await
                .map_err(|e| YtmError::Request(e.to_string()))?;
            let album_id_val = Some(album.id.clone());
            let album_name = Some(album.name.clone());
            let album_year = album.year.map(|y| y.to_string());
            let album_thumb = best_thumbnail(&album.cover);
            Ok(album
                .tracks
                .into_iter()
                .map(|t| {
                    let mut mapped = map_track(t);
                    if mapped.album.is_none() {
                        mapped.album = album_name.clone();
                    }
                    if mapped.album_id.is_none() {
                        mapped.album_id = album_id_val.clone();
                    }
                    if mapped.year.is_none() {
                        mapped.year = album_year.clone();
                    }
                    if mapped.thumbnail_url.is_none() {
                        mapped.thumbnail_url = album_thumb.clone();
                    }
                    mapped
                })
                .collect())
        }
    }

    pub async fn fetch_track_metadata(
        &self,
        video_id: &str,
        known_album_id: Option<&str>,
    ) -> TrackMetadataEnrichment {
        let q = self.client.query();
        let mut out = TrackMetadataEnrichment {
            album_id: known_album_id.map(ToString::to_string),
            ..Default::default()
        };

        if let Some(aid) = known_album_id
            && let Ok(alb) = q.music_album(aid).await
        {
            out.album = Some(alb.name);
            out.year = alb.year.map(|y| y.to_string());
            out.artist_id = alb
                .artist_id
                .or_else(|| alb.artists.iter().find_map(|a| a.id.clone()));
        }

        if out.album_id.is_none() || out.artist_id.is_none() || out.year.is_none() {
            if let Ok(details) = q.music_details(video_id).await {
                if out.artist_id.is_none() {
                    out.artist_id = details
                        .track
                        .artist_id
                        .or_else(|| details.track.artists.iter().find_map(|a| a.id.clone()));
                }
                if let Some(alb) = details.track.album {
                    if out.album.is_none() {
                        out.album = Some(alb.name);
                    }
                    if out.album_id.is_none() {
                        out.album_id = Some(alb.id);
                    }
                }
            }

            if out.year.is_none()
                && let Some(aid) = out.album_id.as_deref()
                && let Ok(alb) = q.music_album(aid).await
            {
                if out.album.is_none() {
                    out.album = Some(alb.name);
                }
                out.year = alb.year.map(|y| y.to_string());
                if out.artist_id.is_none() {
                    out.artist_id = alb
                        .artist_id
                        .or_else(|| alb.artists.iter().find_map(|a| a.id.clone()));
                }
            }
        }

        if out.year.is_none()
            && let Ok(vid) = q.video_details(video_id).await
        {
            out.year = vid
                .publish_date
                .map(|d| d.year().to_string())
                .or_else(|| vid.publish_date_txt.as_deref().and_then(extract_year_anywhere));
        }

        out
    }

    pub async fn fetch_artist_detail(&self, artist_id: &str) -> Result<ArtistDetail, YtmError> {
        let q = self.client.query();
        let ytm_res = q.music_artist(artist_id, false).await;
        if let Ok(artist) = &ytm_res
            && (!artist.tracks.is_empty() || !artist.albums.is_empty())
        {
            let mut tracks: Vec<Track> = artist.tracks.iter().cloned().map(map_track).collect();
            dedup_tracks(&mut tracks);
            let mut albums: Vec<AlbumItem> = artist.albums.iter().cloned().map(map_album).collect();
            for pl in &artist.playlists {
                albums.push(map_playlist_item(pl.clone()));
            }
            let similar_artists = artist
                .similar_artists
                .iter()
                .cloned()
                .map(map_artist)
                .collect();
            return Ok(ArtistDetail {
                id: artist.id.clone(),
                name: artist.name.clone(),
                thumbnail_url: best_thumbnail(&artist.header_image),
                description: artist.description.clone(),
                subscriber_count: artist.subscriber_count,
                tracks,
                albums,
                similar_artists,
            });
        }

        match q.channel_videos(artist_id).await {
            Ok(channel) => {
                let mut tracks: Vec<Track> = channel
                    .content
                    .items
                    .into_iter()
                    .filter_map(|v| map_yt_video(v, Some((&channel.name, &channel.id))))
                    .collect();
                dedup_tracks(&mut tracks);
                let description = (!channel.description.trim().is_empty())
                    .then_some(channel.description);
                let thumbnail_url =
                    best_thumbnail(&channel.avatar).or_else(|| best_thumbnail(&channel.banner));
                Ok(ArtistDetail {
                    id: channel.id,
                    name: channel.name,
                    thumbnail_url,
                    description,
                    subscriber_count: channel.subscriber_count,
                    tracks,
                    albums: Vec::new(),
                    similar_artists: Vec::new(),
                })
            }
            Err(ch_err) => {
                if let Ok(artist) = ytm_res {
                    let mut tracks: Vec<Track> = artist.tracks.into_iter().map(map_track).collect();
                    dedup_tracks(&mut tracks);
                    let mut albums: Vec<AlbumItem> =
                        artist.albums.into_iter().map(map_album).collect();
                    for pl in artist.playlists {
                        albums.push(map_playlist_item(pl));
                    }
                    let similar_artists = artist
                        .similar_artists
                        .into_iter()
                        .map(map_artist)
                        .collect();
                    Ok(ArtistDetail {
                        id: artist.id,
                        name: artist.name,
                        thumbnail_url: best_thumbnail(&artist.header_image),
                        description: artist.description,
                        subscriber_count: artist.subscriber_count,
                        tracks,
                        albums,
                        similar_artists,
                    })
                } else {
                    Err(YtmError::Request(ch_err.to_string()))
                }
            }
        }
    }

    pub async fn fetch_up_next(
        &self,
        video_id: &str,
        artist_id: Option<&str>,
    ) -> Result<Vec<Track>, YtmError> {
        let q = self.client.query();
        if let Ok(paginator) = q.music_radio_track(video_id).await {
            let tracks: Vec<Track> = paginator
                .items
                .into_iter()
                .filter(|t| t.id != video_id)
                .map(map_track)
                .collect();
            if !tracks.is_empty() {
                return Ok(tracks);
            }
        }

        if let Some(cid) = artist_id
            && let Ok(channel) = q.channel_videos(cid).await
        {
            let mut tracks: Vec<Track> = channel
                .content
                .items
                .into_iter()
                .filter_map(|v| map_yt_video(v, Some((&channel.name, &channel.id))))
                .filter(|t| t.id != video_id)
                .collect();
            dedup_tracks(&mut tracks);
            tracks.truncate(20);
            return Ok(tracks);
        }

        Ok(Vec::new())
    }

    pub async fn fetch_ytm_lyrics(&self, video_id: &str) -> Result<Option<String>, YtmError> {
        let q = self.client.query();
        let details = q
            .music_details(video_id)
            .await
            .map_err(|e| YtmError::Request(e.to_string()))?;
        let Some(lyrics_id) = details.lyrics_id else {
            return Ok(None);
        };
        let lyrics = q
            .music_lyrics(&lyrics_id)
            .await
            .map_err(|e| YtmError::Request(e.to_string()))?;
        let body = lyrics.body.trim();
        Ok((!body.is_empty()).then(|| body.to_string()))
    }

    /// Resolve a fresh audio stream URL on demand since YouTube signed URLs expire.
    pub async fn resolve_audio_stream(&self, video_id: &str) -> Result<ResolvedStream, YtmError> {
        if !is_safe_video_id(video_id) {
            return Err(YtmError::Fallback("invalid video id".to_string()));
        }
        tracing::info!("resolving audio stream for video {video_id}");

        if let Some(stream) = self.resolve_visionos_stream(video_id).await {
            return Ok(stream);
        }

        if let Some(stream) = self.resolve_via_rustypipe_clients(video_id).await {
            return Ok(stream);
        }

        // Android fallback: clear cached InnerTube session and retry VisionOS once.
        *self.session.write().await = None;
        if let Some(stream) = self.resolve_visionos_stream(video_id).await {
            return Ok(stream);
        }

        Err(YtmError::NoAudioStream(video_id.to_string()))
    }

    async fn resolve_via_rustypipe_clients(&self, video_id: &str) -> Option<ResolvedStream> {
        let has_botguard = self.client.version_botguard().await.is_some();
        let q = self.client.query();
        let clients: &[ClientType] = if has_botguard {
            &[
                ClientType::DesktopMusic,
                ClientType::Ios,
                ClientType::Android,
                ClientType::Tv,
            ]
        } else {
            &[
                ClientType::Ios,
                ClientType::Android,
                ClientType::DesktopMusic,
            ]
        };

        for &ctype in clients {
            if ctype != ClientType::Ios && self.deobf_failed.load(Ordering::Relaxed) {
                continue;
            }

            match q.player_from_client(video_id, ctype).await {
                Ok(player) => {
                    let Some((url, stream_size, format_hint)) =
                        select_best_audio_url(&player.audio_streams)
                    else {
                        continue;
                    };
                    let ua = q.user_agent(ctype).into_owned();
                    if let Some(content_length) =
                        self.probe_unrestricted_stream(&url, &ua, stream_size).await
                    {
                        tracing::info!(
                            "verified playable stream for {video_id} via {ctype:?} (len={content_length:?})"
                        );
                        return Some(ResolvedStream {
                            url,
                            user_agent: ua,
                            content_length,
                            format_hint,
                            release_year: None,
                        });
                    }
                }
                Err(err) => {
                    let msg = err.to_string();
                    if msg.contains("deobfuscation") {
                        self.deobf_failed.store(true, Ordering::Relaxed);
                        tracing::warn!(
                            "rustypipe {ctype:?} deobfuscation failed ({msg}); skipping deobfuscation clients this session"
                        );
                    } else {
                        tracing::warn!("rustypipe {ctype:?} player failed for {video_id}: {msg}");
                    }
                }
            }
        }
        None
    }

    async fn get_or_init_session(&self) -> Option<InnertubeSession> {
        if let Some(cached) = self.session.read().await.clone() {
            return Some(cached);
        }

        const WEB_UA: &str = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";

        let visitor_fut = async {
            let body = json!({
                "context": {
                    "client": {
                        "clientName": "WEB",
                        "clientVersion": "2.20260101.00.00"
                    }
                }
            });
            let resp = self
                .http
                .post("https://www.youtube.com/youtubei/v1/visitor_id?prettyPrint=false")
                .header(reqwest::header::USER_AGENT, WEB_UA)
                .json(&body)
                .send()
                .await
                .ok()?;
            let parsed = resp.json::<VisitorIdResp>().await.ok()?;
            parsed.response_context.and_then(|c| c.visitor_data)
        };

        let sts_fut = async {
            let api_js = self
                .http
                .get("https://www.youtube.com/iframe_api")
                .header(reqwest::header::USER_AGENT, WEB_UA)
                .send()
                .await
                .ok()?
                .text()
                .await
                .ok()?;
            let player_id = extract_player_id(&api_js)?;
            let base_url = format!(
                "https://www.youtube.com/s/player/{player_id}/player_ias.vflset/en_US/base.js"
            );
            let base_js = self
                .http
                .get(&base_url)
                .header(reqwest::header::USER_AGENT, WEB_UA)
                .send()
                .await
                .ok()?
                .text()
                .await
                .ok()?;
            extract_signature_timestamp(&base_js)
        };

        let (visitor_opt, sts_opt) = tokio::join!(visitor_fut, sts_fut);
        let session = InnertubeSession {
            visitor_data: visitor_opt?,
            sts: sts_opt?,
        };
        tracing::info!("initialized pure-Rust InnerTube session (sts={})", session.sts);
        *self.session.write().await = Some(session.clone());
        Some(session)
    }

    async fn resolve_visionos_stream(&self, video_id: &str) -> Option<ResolvedStream> {
        const VISIONOS_UA: &str = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Safari/605.1.15";
        let session = self.get_or_init_session().await?;

        let body = json!({
            "videoId": video_id,
            "contentCheckOk": true,
            "racyCheckOk": true,
            "context": {
                "client": {
                    "clientName": "VISIONOS",
                    "clientVersion": "0.1",
                    "deviceMake": "Apple",
                    "deviceModel": "RealityDevice14,1",
                    "osName": "visionOS",
                    "osVersion": "2.3.1",
                    "hl": "en",
                    "gl": "US",
                    "visitorData": session.visitor_data,
                }
            },
            "playbackContext": {
                "contentPlaybackContext": {
                    "signatureTimestamp": session.sts,
                    "referer": format!("https://www.youtube.com/watch?v={video_id}"),
                }
            }
        });

        let resp = self
            .http
            .post("https://www.youtube.com/youtubei/v1/player?prettyPrint=false")
            .header(reqwest::header::USER_AGENT, VISIONOS_UA)
            .header("X-YouTube-Client-Name", "101")
            .header("X-YouTube-Client-Version", "0.1")
            .header("X-Goog-Visitor-Id", &session.visitor_data)
            .json(&body)
            .send()
            .await
            .ok()?;

        if !resp.status().is_success() {
            return None;
        }

        let parsed = resp.json::<VisionPlayerResp>().await.ok()?;
        let release_year = parsed
            .microformat
            .as_ref()
            .and_then(|m| m.player_microformat_renderer.as_ref())
            .and_then(|r| {
                r.publish_date
                    .as_deref()
                    .and_then(extract_year)
                    .or_else(|| r.upload_date.as_deref().and_then(extract_year))
            });
        let formats = parsed.streaming_data?.adaptive_formats;

        let best = formats
            .iter()
            .filter(|f| {
                f.url.is_some()
                    && f.mime_type
                        .as_deref()
                        .is_some_and(|m| m.starts_with("audio/mp4"))
            })
            .max_by_key(|f| f.bitrate.unwrap_or(0))
            .or_else(|| {
                formats
                    .iter()
                    .filter(|f| {
                        f.url.is_some()
                            && f.mime_type
                                .as_deref()
                                .is_some_and(|m| m.starts_with("audio/"))
                    })
                    .max_by_key(|f| f.bitrate.unwrap_or(0))
            })?;

        let url = best.url.as_ref()?.clone();
        let stream_size = best
            .content_length
            .as_deref()
            .and_then(|s| s.parse::<u64>().ok())
            .filter(|n| *n > 0);
        let format_hint = best
            .mime_type
            .as_deref()
            .and_then(|m| m.starts_with("audio/mp4").then_some("m4a"));

        let content_length = self
            .probe_unrestricted_stream(&url, VISIONOS_UA, stream_size)
            .await?;

        tracing::info!(
            "resolved pure-Rust VisionOS stream for {video_id} (itag={:?}, bps={:?}, len={content_length:?})",
            best.itag,
            best.bitrate
        );

        Some(ResolvedStream {
            url,
            user_agent: VISIONOS_UA.to_string(),
            content_length,
            format_hint,
            release_year,
        })
    }

    async fn probe_unrestricted_stream(
        &self,
        url: &str,
        user_agent: &str,
        stream_size: Option<u64>,
    ) -> Option<Option<u64>> {
        let (probe_range, known_total) = match stream_size {
            Some(sz) if sz > 1_048_576 => {
                let tail = sz - 1;
                (format!("bytes={tail}-{tail}"), Some(sz))
            }
            _ => ("bytes=0-0".to_string(), stream_size),
        };

        let resp = self
            .http
            .get(url)
            .header(reqwest::header::USER_AGENT, user_agent)
            .header(reqwest::header::RANGE, &probe_range)
            .send()
            .await
            .ok()?;

        if !resp.status().is_success() {
            return None;
        }

        let content_length = resp
            .headers()
            .get(reqwest::header::CONTENT_RANGE)
            .and_then(|v| v.to_str().ok())
            .and_then(parse_content_range_total)
            .or(known_total);

        if probe_range == "bytes=0-0"
            && let Some(sz) = content_length
            && sz > 1_048_576
        {
            let tail = sz - 1;
            let tail_resp = self
                .http
                .get(url)
                .header(reqwest::header::USER_AGENT, user_agent)
                .header(reqwest::header::RANGE, format!("bytes={tail}-{tail}"))
                .send()
                .await
                .ok()?;
            if !tail_resp.status().is_success() {
                return None;
            }
        }

        Some(content_length)
    }
}

pub(crate) fn parse_content_range_total(header: &str) -> Option<u64> {
    let (_, total_part) = header.trim().rsplit_once('/')?;
    total_part.trim().parse::<u64>().ok().filter(|n| *n > 0)
}

fn select_best_audio_url(
    streams: &[rustypipe::model::AudioStream],
) -> Option<(String, Option<u64>, Option<&'static str>)> {
    let m4a = streams
        .iter()
        .filter(|s| s.drm_track_type.is_none() && s.format == AudioFormat::M4a)
        .max_by_key(|s| s.bitrate);
    if let Some(stream) = m4a {
        return Some((
            stream.url.clone(),
            (stream.size > 0).then_some(stream.size),
            Some("m4a"),
        ));
    }

    let fallback = streams
        .iter()
        .filter(|s| s.drm_track_type.is_none())
        .max_by_key(|s| s.bitrate);
    fallback.map(|stream| {
        (
            stream.url.clone(),
            (stream.size > 0).then_some(stream.size),
            None,
        )
    })
}

pub fn upgrade_artwork_url(url: &str, dim: u32) -> String {
    if !(url.contains("googleusercontent.com") || url.contains("ggpht.com")) {
        return url.to_string();
    }
    let Some(slash_idx) = url.rfind('/') else {
        return url.to_string();
    };
    let tail = &url[slash_idx + 1..];
    if let Some(eq_rel) = tail.find('=') {
        let param = &tail[eq_rel + 1..];
        if param.starts_with('w') || param.starts_with('s') {
            return format!("{}=w{dim}-h{dim}-l90-rj", &url[..slash_idx + 1 + eq_rel]);
        }
        return url.to_string();
    }
    format!("{url}=w{dim}-h{dim}-l90-rj")
}

fn best_thumbnail(thumbnails: &[Thumbnail]) -> Option<String> {
    thumbnails
        .iter()
        .max_by_key(|t| t.width.saturating_mul(t.height))
        .map(|t| t.url.clone())
}

fn map_track(item: RpTrack) -> Track {
    let artist = if item.artists.is_empty() {
        if item.by_va {
            "Various Artists".to_string()
        } else {
            "Unknown Artist".to_string()
        }
    } else {
        item.artists
            .iter()
            .map(|a| a.name.as_str())
            .collect::<Vec<_>>()
            .join(", ")
    };

    let artist_id = item
        .artist_id
        .or_else(|| item.artists.iter().find_map(|a| a.id.clone()));
    let (album, album_id) = match item.album {
        Some(a) => (Some(a.name), Some(a.id)),
        None => (None, None),
    };

    Track {
        id: item.id,
        title: item.name,
        artist,
        artist_id,
        album,
        album_id,
        year: None,
        duration_secs: item.duration.unwrap_or(0),
        thumbnail_url: best_thumbnail(&item.cover),
        is_video: false,
    }
}

fn map_ytm_video(item: RpTrack) -> Option<Track> {
    if item.duration.unwrap_or(0) == 0 {
        return None;
    }
    let mut track = map_track(item);
    track.is_video = true;
    Some(track)
}

pub(crate) fn is_playable_yt_video(
    is_live: bool,
    is_upcoming: bool,
    is_short: bool,
    duration: Option<u32>,
) -> bool {
    !is_live
        && !is_upcoming
        && !is_short
        && duration.is_some_and(|d| {
            (MIN_YT_VIDEO_DURATION_SECS..=MAX_YT_VIDEO_DURATION_SECS).contains(&d)
        })
}

fn map_yt_video(item: RpVideo, fallback_channel: Option<(&str, &str)>) -> Option<Track> {
    if !is_playable_yt_video(item.is_live, item.is_upcoming, item.is_short, item.duration) {
        return None;
    }

    let (artist, artist_id) = match item.channel {
        Some(ch) => (ch.name, Some(ch.id)),
        None => match fallback_channel {
            Some((name, id)) => (name.to_string(), Some(id.to_string())),
            None => ("Unknown Artist".to_string(), None),
        },
    };

    Some(Track {
        id: item.id,
        title: item.name,
        artist,
        artist_id,
        album: None,
        album_id: None,
        year: item.publish_date.map(|d| d.year().to_string()),
        duration_secs: item.duration.unwrap_or(0),
        thumbnail_url: best_thumbnail(&item.thumbnail),
        is_video: true,
    })
}

pub(crate) fn merge_and_dedup_videos(
    songs: &[Track],
    ytm_videos: Vec<Track>,
    yt_videos: Vec<Track>,
) -> Vec<Track> {
    let mut seen: std::collections::HashSet<String> =
        songs.iter().map(|t| t.id.clone()).collect();
    let mut out = Vec::with_capacity(ytm_videos.len() + yt_videos.len());
    for track in ytm_videos.into_iter().chain(yt_videos) {
        if seen.insert(track.id.clone()) {
            out.push(track);
        }
    }
    out
}

fn map_album(item: RpAlbum) -> AlbumItem {
    let artist_line = item
        .artists
        .iter()
        .map(|a| a.name.as_str())
        .collect::<Vec<_>>()
        .join(", ");
    let subtitle = match (artist_line.is_empty(), item.year) {
        (false, Some(year)) => format!("{artist_line} - {year}"),
        (false, None) => artist_line,
        (true, Some(year)) => year.to_string(),
        (true, None) => "Album".to_string(),
    };

    AlbumItem {
        id: item.id,
        title: item.name,
        subtitle,
        thumbnail_url: best_thumbnail(&item.cover),
        is_playlist: false,
    }
}

fn map_playlist_item(item: MusicPlaylistItem) -> AlbumItem {
    let subtitle = item
        .channel
        .map(|c| c.name)
        .or_else(|| item.track_count.map(|n| format!("{n} tracks")))
        .unwrap_or_else(|| "Playlist".to_string());

    AlbumItem {
        id: item.id,
        title: item.name,
        subtitle,
        thumbnail_url: best_thumbnail(&item.thumbnail),
        is_playlist: true,
    }
}

fn map_artist(item: RpArtist) -> ArtistItem {
    ArtistItem {
        id: item.id,
        name: item.name,
        thumbnail_url: best_thumbnail(&item.avatar),
    }
}

fn map_channel_item(item: RpChannel) -> ArtistItem {
    ArtistItem {
        id: item.id,
        name: item.name,
        thumbnail_url: best_thumbnail(&item.avatar),
    }
}

fn merge_and_dedup_artists(
    ytm_artists: Vec<ArtistItem>,
    yt_channels: Vec<ArtistItem>,
) -> Vec<ArtistItem> {
    let mut seen = std::collections::HashSet::with_capacity(ytm_artists.len() + yt_channels.len());
    let mut out = Vec::with_capacity(ytm_artists.len() + yt_channels.len());
    for artist in ytm_artists.into_iter().chain(yt_channels) {
        if !artist.id.is_empty() && seen.insert(artist.id.clone()) {
            out.push(artist);
        }
    }
    out
}

fn dedup_tracks(tracks: &mut Vec<Track>) {
    let mut seen = std::collections::HashSet::with_capacity(tracks.len());
    tracks.retain(|t| seen.insert(t.id.clone()));
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct VisitorIdResp {
    response_context: Option<VisitorContext>,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct VisitorContext {
    visitor_data: Option<String>,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct VisionPlayerResp {
    streaming_data: Option<VisionStreamingData>,
    microformat: Option<VisionMicroformat>,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct VisionMicroformat {
    player_microformat_renderer: Option<VisionMicroformatRenderer>,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct VisionMicroformatRenderer {
    publish_date: Option<String>,
    upload_date: Option<String>,
}

pub(crate) fn extract_year(date: &str) -> Option<String> {
    let trimmed = date.trim();
    if trimmed.len() >= 4 && trimmed.as_bytes()[..4].iter().all(u8::is_ascii_digit) {
        Some(trimmed[..4].to_string())
    } else {
        None
    }
}

fn extract_year_anywhere(text: &str) -> Option<String> {
    text.split(|c: char| !c.is_ascii_digit())
        .find(|tok| tok.len() == 4 && (tok.starts_with("19") || tok.starts_with("20")))
        .map(ToString::to_string)
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct VisionStreamingData {
    #[serde(default)]
    adaptive_formats: Vec<VisionFormat>,
}

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
struct VisionFormat {
    itag: Option<u32>,
    url: Option<String>,
    mime_type: Option<String>,
    bitrate: Option<u64>,
    content_length: Option<String>,
}

pub(crate) fn extract_player_id(iframe_api_js: &str) -> Option<String> {
    for needle in ["\\/player\\/", "/player/"] {
        if let Some(pos) = iframe_api_js.find(needle) {
            let after = &iframe_api_js[pos + needle.len()..];
            let id: String = after
                .chars()
                .take_while(|c| c.is_ascii_hexdigit())
                .collect();
            if id.len() >= 6 {
                return Some(id);
            }
        }
    }
    None
}

pub(crate) fn extract_signature_timestamp(base_js: &str) -> Option<u64> {
    let needle = "signatureTimestamp:";
    let pos = base_js.find(needle)?;
    let digits: String = base_js[pos + needle.len()..]
        .chars()
        .take_while(|c| c.is_ascii_digit())
        .collect();
    digits.parse::<u64>().ok().filter(|n| *n > 0)
}

#[cfg(test)]
mod tests {
    use super::{
        MAX_SEARCH_QUERY_CHARS, MAX_YT_VIDEO_DURATION_SECS, MIN_YT_VIDEO_DURATION_SECS,
        extract_player_id, extract_signature_timestamp, extract_year, is_playable_yt_video,
        is_safe_video_id, map_yt_video, merge_and_dedup_artists, merge_and_dedup_videos,
        parse_content_range_total, sanitize_search_query, upgrade_artwork_url,
    };
    use crate::models::{ArtistItem, Track};
    use rustypipe::model::VideoItem as RpVideo;

    #[test]
    fn parses_content_range_total_bytes() {
        assert_eq!(parse_content_range_total("bytes 0-0/3620006"), Some(3_620_006));
        assert_eq!(parse_content_range_total("bytes 0-524287/3620006"), Some(3_620_006));
        assert_eq!(parse_content_range_total("bytes 0-0/*"), None);
        assert_eq!(parse_content_range_total("invalid"), None);
    }

    #[test]
    fn extracts_player_id_and_sts() {
        let iframe = r#"var scriptUrl = 'https:\/\/www.youtube.com\/s\/player\/b485e332\/www-widgetapi.vflset\/www-widgetapi.js';"#;
        assert_eq!(extract_player_id(iframe).as_deref(), Some("b485e332"));
        assert_eq!(
            extract_signature_timestamp("foo={signatureTimestamp:20779,bar:1}"),
            Some(20779)
        );
    }

    #[test]
    fn upgrades_google_artwork_dimensions() {
        assert_eq!(
            upgrade_artwork_url(
                "https://lh3.googleusercontent.com/abc123=w120-h120-l90-rj",
                600
            ),
            "https://lh3.googleusercontent.com/abc123=w600-h600-l90-rj"
        );
        assert_eq!(
            upgrade_artwork_url("https://yt3.ggpht.com/xyz=s120-c-k", 600),
            "https://yt3.ggpht.com/xyz=w600-h600-l90-rj"
        );
        assert_eq!(
            upgrade_artwork_url("https://i.ytimg.com/vi/6nJuUdc2qNg/hqdefault.jpg", 600),
            "https://i.ytimg.com/vi/6nJuUdc2qNg/hqdefault.jpg"
        );
    }

    #[test]
    fn extracts_release_year_from_iso_date() {
        assert_eq!(extract_year("2024-03-15").as_deref(), Some("2024"));
        assert_eq!(extract_year("2019").as_deref(), Some("2019"));
        assert_eq!(extract_year("unknown"), None);
    }

    #[test]
    fn sanitizes_search_queries_and_strips_injection_control_chars() {
        let sql_payload = "lofi'; DROP TABLE saved_tracks; --";
        assert_eq!(sanitize_search_query(sql_payload), sql_payload);

        let dirty = "  hello\0\u{202E}   world\n\t\u{FEFF}test  ";
        assert_eq!(sanitize_search_query(dirty), "hello world test");

        let long = "a".repeat(MAX_SEARCH_QUERY_CHARS + 50);
        let sanitized = sanitize_search_query(&long);
        assert_eq!(sanitized.chars().count(), MAX_SEARCH_QUERY_CHARS);
    }

    #[test]
    fn validates_video_ids() {
        assert!(is_safe_video_id("dQw4w9WgXcQ"));
        assert!(is_safe_video_id("abc_123-XYZ"));
        assert!(is_safe_video_id("-v1Y79kDwfo"));
        assert!(!is_safe_video_id(""));
        assert!(!is_safe_video_id("../etc/passwd"));
        assert!(!is_safe_video_id("abc&calc.exe"));
        assert!(!is_safe_video_id("abc def"));
        assert!(!is_safe_video_id(&"a".repeat(65)));
    }

    #[test]
    fn dedups_videos_against_songs_and_preserves_ytm_priority() {
        let mk = |id: &str, title: &str, is_video: bool| Track {
            id: id.to_string(),
            title: title.to_string(),
            artist: "Artist".to_string(),
            artist_id: None,
            album: None,
            album_id: None,
            year: None,
            duration_secs: 180,
            thumbnail_url: None,
            is_video,
        };
        let songs = vec![mk("s1", "Official Song", false)];
        let ytm_videos = vec![
            mk("s1", "Official Video Dup", true),
            mk("v1", "YTM Indie Video", true),
        ];
        let yt_videos = vec![
            mk("s1", "YT Song Dup", true),
            mk("v1", "YT Video Dup", true),
            mk("v2", "YT Bedroom Demo", true),
        ];

        let merged = merge_and_dedup_videos(&songs, ytm_videos, yt_videos);
        let ids: Vec<&str> = merged.iter().map(|t| t.id.as_str()).collect();
        assert_eq!(ids, vec!["v1", "v2"]);
        assert_eq!(merged[0].title, "YTM Indie Video");
        assert_eq!(merged[1].title, "YT Bedroom Demo");
    }

    #[test]
    fn filters_unplayable_shorts_and_out_of_range_yt_videos() {
        assert!(!is_playable_yt_video(true, false, false, Some(180)));
        assert!(!is_playable_yt_video(false, true, false, Some(180)));
        assert!(!is_playable_yt_video(false, false, true, Some(45)));
        assert!(!is_playable_yt_video(false, false, false, None));
        assert!(!is_playable_yt_video(
            false,
            false,
            false,
            Some(MIN_YT_VIDEO_DURATION_SECS - 1)
        ));
        assert!(!is_playable_yt_video(
            false,
            false,
            false,
            Some(MAX_YT_VIDEO_DURATION_SECS + 1)
        ));
        assert!(is_playable_yt_video(
            false,
            false,
            false,
            Some(MIN_YT_VIDEO_DURATION_SECS)
        ));
        assert!(is_playable_yt_video(
            false,
            false,
            false,
            Some(MAX_YT_VIDEO_DURATION_SECS)
        ));

        let raw_json = serde_json::json!({
            "id": "indie123",
            "name": "Bedroom Demo (Prod. Me)",
            "duration": 195,
            "thumbnail": [{ "url": "https://i.ytimg.com/vi/indie123/hqdefault.jpg", "width": 480, "height": 360 }],
            "channel": null,
            "publish_date": null,
            "publish_date_txt": null,
            "view_count": 420,
            "is_live": false,
            "is_short": false,
            "is_upcoming": false
        });
        let rp_video: RpVideo = serde_json::from_value(raw_json).expect("deserialize VideoItem");
        let mapped = map_yt_video(rp_video, Some(("Indie Artist", "UCindie1")))
            .expect("valid video should map");
        assert_eq!(mapped.id, "indie123");
        assert_eq!(mapped.artist, "Indie Artist");
        assert_eq!(mapped.artist_id.as_deref(), Some("UCindie1"));
        assert!(mapped.is_video);
        assert_eq!(mapped.duration_secs, 195);
    }

    #[test]
    fn merges_and_dedups_indie_youtube_channels_into_artists() {
        let ytm = vec![
            ArtistItem {
                id: "UC1".to_string(),
                name: "Official Artist".to_string(),
                thumbnail_url: Some("https://img/1.jpg".to_string()),
            },
        ];
        let channels = vec![
            ArtistItem {
                id: "UC1".to_string(),
                name: "Official Artist Duplicate".to_string(),
                thumbnail_url: None,
            },
            ArtistItem {
                id: "UC_INDIE".to_string(),
                name: "Bedroom Producer".to_string(),
                thumbnail_url: Some("https://img/indie.jpg".to_string()),
            },
        ];
        let merged = merge_and_dedup_artists(ytm, channels);
        let ids: Vec<&str> = merged.iter().map(|a| a.id.as_str()).collect();
        assert_eq!(ids, vec!["UC1", "UC_INDIE"]);
        assert_eq!(merged[0].name, "Official Artist");
        assert_eq!(merged[1].name, "Bedroom Producer");
    }
}
