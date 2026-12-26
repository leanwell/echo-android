use std::collections::HashSet;
use std::collections::hash_map::DefaultHasher;
use std::fs;
use std::hash::{Hash, Hasher};
use std::path::Path;
use std::time::{SystemTime, UNIX_EPOCH};

use image::{DynamicImage, GenericImageView};
use parking_lot::Mutex;
use reqwest::Client;
use rusqlite::{Connection, OptionalExtension, params};
use serde::{Deserialize, Serialize};

use crate::error::StorageError;
use crate::models::{
    AlbumItem, AmbientPalette, ArtistItem, CroppedArtworkInfo, CustomPlaylist, LyricsData, Track,
};
use crate::services::temp::{app_data_dir, artwork_cache_dir};

const HOME_FEEDS_CACHE_KEY: &str = "home_feeds_cache";
const DISCOVER_FEEDS_CACHE_KEY: &str = "discover_feeds_cache";
const MAX_ARTWORK_DIR_BYTES: u64 = 16 * 1024 * 1024;

#[derive(Serialize, Deserialize)]
struct CachedHomeFeeds {
    cached_at: i64,
    tracks: Vec<Track>,
    playlists: Vec<AlbumItem>,
}

#[derive(Serialize, Deserialize)]
struct CachedDiscoverFeeds {
    cached_at: i64,
    albums: Vec<AlbumItem>,
    artists: Vec<ArtistItem>,
}

#[derive(Clone, Debug, PartialEq)]
pub struct DownloadedTrackRecord {
    pub track: Track,
    pub file_path: String,
    pub total_len: u64,
    pub format_hint: Option<String>,
    pub downloaded_at: i64,
}

#[derive(Clone, Debug, PartialEq, Eq)]
pub enum MotionArtCacheEntry {
    Hit(String),
    Miss { checked_at: i64 },
}

/// Escapes SQLite `LIKE` wildcards (`\`, `%`, `_`) for queries using `ESCAPE '\'`.
#[allow(dead_code)]
pub fn escape_like_pattern(input: &str) -> String {
    let mut out = String::with_capacity(input.len());
    for ch in input.chars() {
        match ch {
            '\\' | '%' | '_' => {
                out.push('\\');
                out.push(ch);
            }
            _ => out.push(ch),
        }
    }
    out
}

pub struct LocalStore {
    conn: Mutex<Connection>,
}

impl LocalStore {
    pub fn open_at(data_dir: &Path) -> Result<Self, StorageError> {
        fs::create_dir_all(data_dir)?;
        let db_path = data_dir.join("echo.db");
        let conn = Connection::open(db_path)?;
        let store = Self {
            conn: Mutex::new(conn),
        };
        store.init_schema(true)?;
        Ok(store)
    }

    pub fn open_default() -> Result<Self, StorageError> {
        Self::open_at(&app_data_dir())
    }

    pub fn open_in_memory() -> Result<Self, StorageError> {
        let conn = Connection::open_in_memory()?;
        let store = Self {
            conn: Mutex::new(conn),
        };
        store.init_schema(false)?;
        Ok(store)
    }

    fn init_schema(&self, enable_wal: bool) -> Result<(), StorageError> {
        let conn = self.conn.lock();
        if enable_wal {
            let _ = conn.pragma_update(None, "journal_mode", "WAL");
        }
        conn.execute_batch(
            "
            CREATE TABLE IF NOT EXISTS saved_tracks (
                id TEXT PRIMARY KEY,
                json TEXT NOT NULL,
                saved_at INTEGER NOT NULL
            );
            CREATE TABLE IF NOT EXISTS saved_albums (
                id TEXT PRIMARY KEY,
                json TEXT NOT NULL,
                saved_at INTEGER NOT NULL
            );
            CREATE TABLE IF NOT EXISTS play_history (
                track_id TEXT PRIMARY KEY,
                json TEXT NOT NULL,
                play_count INTEGER NOT NULL,
                last_played INTEGER NOT NULL
            );
            CREATE TABLE IF NOT EXISTS lyrics_cache (
                video_id TEXT PRIMARY KEY,
                json TEXT NOT NULL,
                cached_at INTEGER NOT NULL
            );
            CREATE TABLE IF NOT EXISTS settings (
                key TEXT PRIMARY KEY,
                value TEXT NOT NULL
            );
            CREATE TABLE IF NOT EXISTS custom_playlists (
                id TEXT PRIMARY KEY,
                json TEXT NOT NULL,
                updated_at INTEGER NOT NULL
            );
            CREATE TABLE IF NOT EXISTS dismissed_home_tracks (
                track_id TEXT PRIMARY KEY,
                dismissed_at INTEGER NOT NULL
            );
            CREATE TABLE IF NOT EXISTS motion_art_cache (
                cache_key TEXT PRIMARY KEY,
                video_url TEXT,
                checked_at INTEGER NOT NULL
            );
            CREATE TABLE IF NOT EXISTS downloaded_tracks (
                track_id TEXT PRIMARY KEY,
                json TEXT NOT NULL,
                file_path TEXT NOT NULL,
                total_len INTEGER NOT NULL,
                format_hint TEXT,
                downloaded_at INTEGER NOT NULL
            );
            CREATE TABLE IF NOT EXISTS play_events (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                track_id TEXT NOT NULL,
                title TEXT NOT NULL,
                artist TEXT NOT NULL,
                thumbnail_url TEXT,
                played_ms INTEGER NOT NULL,
                timestamp INTEGER NOT NULL
            );
            ",
        )?;
        Ok(())
    }

    pub fn save_track(&self, track: &Track) -> Result<(), StorageError> {
        let json = serde_json::to_string(track)?;
        let now = unix_now();
        self.conn.lock().execute(
            "INSERT OR REPLACE INTO saved_tracks (id, json, saved_at) VALUES (?1, ?2, ?3)",
            params![track.id, json, now],
        )?;
        Ok(())
    }

    pub fn remove_saved_track(&self, track_id: &str) -> Result<(), StorageError> {
        self.conn
            .lock()
            .execute("DELETE FROM saved_tracks WHERE id = ?1", params![track_id])?;
        Ok(())
    }

    pub fn list_saved_tracks(&self) -> Result<Vec<Track>, StorageError> {
        let conn = self.conn.lock();
        let mut stmt = conn.prepare("SELECT json FROM saved_tracks ORDER BY saved_at DESC")?;
        let rows = stmt.query_map([], |row| row.get::<_, String>(0))?;
        let mut out = Vec::new();
        for json in rows.flatten() {
            if let Ok(track) = serde_json::from_str::<Track>(&json) {
                out.push(track);
            }
        }
        Ok(out)
    }

    pub fn save_album(&self, album: &AlbumItem) -> Result<(), StorageError> {
        let json = serde_json::to_string(album)?;
        let now = unix_now();
        self.conn.lock().execute(
            "INSERT OR REPLACE INTO saved_albums (id, json, saved_at) VALUES (?1, ?2, ?3)",
            params![album.id, json, now],
        )?;
        Ok(())
    }

    pub fn remove_saved_album(&self, album_id: &str) -> Result<(), StorageError> {
        self.conn
            .lock()
            .execute("DELETE FROM saved_albums WHERE id = ?1", params![album_id])?;
        Ok(())
    }

    pub fn list_saved_albums(&self) -> Result<Vec<AlbumItem>, StorageError> {
        let conn = self.conn.lock();
        let mut stmt = conn.prepare("SELECT json FROM saved_albums ORDER BY saved_at DESC")?;
        let rows = stmt.query_map([], |row| row.get::<_, String>(0))?;
        let mut out = Vec::new();
        for json in rows.flatten() {
            if let Ok(album) = serde_json::from_str::<AlbumItem>(&json) {
                out.push(album);
            }
        }
        Ok(out)
    }

    pub fn save_custom_playlist(&self, playlist: &CustomPlaylist) -> Result<(), StorageError> {
        let json = serde_json::to_string(playlist)?;
        self.conn.lock().execute(
            "INSERT OR REPLACE INTO custom_playlists (id, json, updated_at) VALUES (?1, ?2, ?3)",
            params![playlist.id, json, playlist.updated_at],
        )?;
        Ok(())
    }

    pub fn delete_custom_playlist(&self, playlist_id: &str) -> Result<(), StorageError> {
        self.conn.lock().execute(
            "DELETE FROM custom_playlists WHERE id = ?1",
            params![playlist_id],
        )?;
        Ok(())
    }

    pub fn list_custom_playlists(&self) -> Result<Vec<CustomPlaylist>, StorageError> {
        let conn = self.conn.lock();
        let mut stmt =
            conn.prepare("SELECT json FROM custom_playlists ORDER BY updated_at DESC")?;
        let rows = stmt.query_map([], |row| row.get::<_, String>(0))?;
        let mut out = Vec::new();
        for json in rows.flatten() {
            if let Ok(pl) = serde_json::from_str::<CustomPlaylist>(&json) {
                out.push(pl);
            }
        }
        Ok(out)
    }

    pub fn record_play(&self, track: &Track) -> Result<(), StorageError> {
        let json = serde_json::to_string(track)?;
        let now = unix_now();
        let conn = self.conn.lock();
        conn.execute(
            "INSERT INTO play_history (track_id, json, play_count, last_played)
             VALUES (?1, ?2, 1, ?3)
             ON CONFLICT(track_id) DO UPDATE SET
               json = excluded.json,
               play_count = play_history.play_count + 1,
               last_played = excluded.last_played",
            params![track.id, json, now],
        )?;
        let played_ms = i64::from(track.duration_secs) * 1000;
        let _ = conn.execute(
            "INSERT INTO play_events (track_id, title, artist, thumbnail_url, played_ms, timestamp)
             VALUES (?1, ?2, ?3, ?4, ?5, ?6)",
            params![track.id, track.title, track.artist, track.thumbnail_url, played_ms, now],
        );
        Ok(())
    }

    pub fn get_listening_stats(&self) -> Result<crate::models::ListeningStats, StorageError> {
        self.get_listening_stats_for_period(crate::models::StatsPeriod::Weekly)
    }

    pub fn get_listening_stats_for_period(
        &self,
        period: crate::models::StatsPeriod,
    ) -> Result<crate::models::ListeningStats, StorageError> {
        let now = unix_now();
        let cutoff: i64 = match period {
            crate::models::StatsPeriod::Daily => now - 86_400,
            crate::models::StatsPeriod::Weekly => now - 7 * 86_400,
            crate::models::StatsPeriod::Monthly => now - 28 * 86_400,
            crate::models::StatsPeriod::Yearly => now - 365 * 86_400,
        };

        let conn = self.conn.lock();
        let total_events_all: i64 = conn
            .query_row("SELECT COUNT(*) FROM play_events", [], |r| r.get(0))
            .unwrap_or(0);

        let (total_tracks_played, total_listening_ms): (i64, i64) = conn
            .query_row(
                "SELECT COUNT(*), COALESCE(SUM(played_ms), 0) FROM play_events WHERE timestamp >= ?1 AND played_ms >= 30000",
                params![cutoff],
                |row| Ok((row.get(0)?, row.get(1)?)),
            )
            .unwrap_or((0, 0));

        let mut top_tracks = Vec::new();
        if total_events_all > 0 {
            if let Ok(mut stmt) = conn.prepare(
                "SELECT track_id, title, artist, thumbnail_url, COUNT(*) as cnt, COALESCE(SUM(played_ms), 0) as ms
                 FROM play_events WHERE timestamp >= ?1 AND played_ms >= 30000
                 GROUP BY track_id ORDER BY cnt DESC, ms DESC LIMIT 10",
            ) {
                if let Ok(rows) = stmt.query_map(params![cutoff], |row| {
                    Ok((
                        row.get::<_, String>(0)?,
                        row.get::<_, String>(1)?,
                        row.get::<_, String>(2)?,
                        row.get::<_, Option<String>>(3)?,
                        row.get::<_, i64>(4)?,
                        row.get::<_, i64>(5)?,
                    ))
                }) {
                    for row in rows.flatten() {
                        let cnt = row.4.max(1) as u64;
                        let dur_secs = ((row.5.max(0) as u64) / cnt / 1000) as u32;
                        top_tracks.push(crate::models::TrackPlayStat {
                            track: Track {
                                id: row.0,
                                title: row.1,
                                artist: row.2,
                                artist_id: None,
                                album: None,
                                album_id: None,
                                year: None,
                                duration_secs: dur_secs,
                                thumbnail_url: row.3,
                                is_video: false,
                                is_explicit: false,
                            },
                            play_count: row.4.max(0) as u64,
                        });
                    }
                }
            }
        } else if let Ok(mut stmt) = conn.prepare(
            "SELECT json, play_count FROM play_history ORDER BY play_count DESC, last_played DESC LIMIT 10",
        ) {
            if let Ok(rows) = stmt.query_map([], |row| {
                Ok((row.get::<_, String>(0)?, row.get::<_, i64>(1)?))
            }) {
                for row in rows.flatten() {
                    if let Ok(track) = serde_json::from_str::<Track>(&row.0) {
                        top_tracks.push(crate::models::TrackPlayStat {
                            track,
                            play_count: row.1.max(0) as u64,
                        });
                    }
                }
            }
        }

        let mut top_artists = Vec::new();
        if let Ok(mut stmt) = conn.prepare(
            "SELECT artist, COUNT(*) as cnt, COALESCE(SUM(played_ms), 0) as ms
             FROM play_events WHERE timestamp >= ?1 AND played_ms >= 30000
             GROUP BY artist ORDER BY cnt DESC, ms DESC LIMIT 10",
        ) {
            if let Ok(rows) = stmt.query_map(params![cutoff], |row| {
                Ok((
                    row.get::<_, String>(0)?,
                    row.get::<_, i64>(1)?,
                    row.get::<_, i64>(2)?,
                ))
            }) {
                for row in rows.flatten() {
                    top_artists.push(crate::models::ArtistPlayStat {
                        artist: row.0,
                        play_count: row.1.max(0) as u64,
                        played_ms: row.2.max(0) as u64,
                    });
                }
            }
        }

        // Fall back to play_history totals only if play_events table is completely empty (existing installs).
        let (eff_plays, eff_ms) = if total_events_all == 0 && !top_tracks.is_empty() {
            let p: u64 = top_tracks.iter().map(|t| t.play_count).sum();
            let ms: u64 = top_tracks
                .iter()
                .map(|t| t.play_count * u64::from(t.track.duration_secs) * 1000)
                .sum();
            (p, ms)
        } else {
            (total_tracks_played.max(0) as u64, total_listening_ms.max(0) as u64)
        };

        let mut daily_activity = Vec::new();
        match period {
            crate::models::StatsPeriod::Daily => {
                let labels = ["12 AM", "4 AM", "8 AM", "12 PM", "4 PM", "8 PM"];
                let base = now - 86_400;
                for (i, label) in labels.iter().enumerate() {
                    let b_start = base + (i as i64) * 14_400;
                    let b_end = b_start + 14_400;
                    let (cnt, ms): (i64, i64) = conn
                        .query_row(
                            "SELECT COUNT(*), COALESCE(SUM(played_ms), 0)
                             FROM play_events WHERE timestamp >= ?1 AND timestamp < ?2 AND played_ms >= 30000",
                            params![b_start, b_end],
                            |row| Ok((row.get(0)?, row.get(1)?)),
                        )
                        .unwrap_or((0, 0));
                    daily_activity.push(crate::models::DailyPlayStat {
                        day_label: (*label).to_string(),
                        play_count: cnt.max(0) as u64,
                        played_ms: ms.max(0) as u64,
                    });
                }
            }
            crate::models::StatsPeriod::Weekly => {
                for days_ago in (0..7).rev() {
                    let day_start = ((now / 86_400) - days_ago) * 86_400;
                    let day_end = day_start + 86_400;
                    let (cnt, ms): (i64, i64) = conn
                        .query_row(
                            "SELECT COUNT(*), COALESCE(SUM(played_ms), 0)
                             FROM play_events WHERE timestamp >= ?1 AND timestamp < ?2 AND played_ms >= 30000",
                            params![day_start, day_end],
                            |row| Ok((row.get(0)?, row.get(1)?)),
                        )
                        .unwrap_or((0, 0));
                    let dow = ((day_start / 86_400) + 4).rem_euclid(7);
                    let label = match dow {
                        0 => "Sun",
                        1 => "Mon",
                        2 => "Tue",
                        3 => "Wed",
                        4 => "Thu",
                        5 => "Fri",
                        _ => "Sat",
                    };
                    daily_activity.push(crate::models::DailyPlayStat {
                        day_label: label.to_string(),
                        play_count: cnt.max(0) as u64,
                        played_ms: ms.max(0) as u64,
                    });
                }
            }
            crate::models::StatsPeriod::Monthly => {
                for wk in (0..4).rev() {
                    let b_end = now - wk * 7 * 86_400;
                    let b_start = b_end - 7 * 86_400;
                    let (cnt, ms): (i64, i64) = conn
                        .query_row(
                            "SELECT COUNT(*), COALESCE(SUM(played_ms), 0)
                             FROM play_events WHERE timestamp >= ?1 AND timestamp < ?2 AND played_ms >= 30000",
                            params![b_start, b_end],
                            |row| Ok((row.get(0)?, row.get(1)?)),
                        )
                        .unwrap_or((0, 0));
                    daily_activity.push(crate::models::DailyPlayStat {
                        day_label: format!("Wk {}", 4 - wk),
                        play_count: cnt.max(0) as u64,
                        played_ms: ms.max(0) as u64,
                    });
                }
            }
            crate::models::StatsPeriod::Yearly => {
                let months = [
                    "Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov",
                    "Dec",
                ];
                let approx_month_idx = ((now / (30 * 86_400)) % 12) as usize;
                for m_ago in (0..12).rev() {
                    let b_end = now - (m_ago as i64) * 30 * 86_400;
                    let b_start = b_end - 30 * 86_400;
                    let (cnt, ms): (i64, i64) = conn
                        .query_row(
                            "SELECT COUNT(*), COALESCE(SUM(played_ms), 0)
                             FROM play_events WHERE timestamp >= ?1 AND timestamp < ?2 AND played_ms >= 30000",
                            params![b_start, b_end],
                            |row| Ok((row.get(0)?, row.get(1)?)),
                        )
                        .unwrap_or((0, 0));
                    let label = months[(approx_month_idx + 12 - m_ago) % 12];
                    daily_activity.push(crate::models::DailyPlayStat {
                        day_label: label.to_string(),
                        play_count: cnt.max(0) as u64,
                        played_ms: ms.max(0) as u64,
                    });
                }
            }
        }

        Ok(crate::models::ListeningStats {
            total_tracks_played: eff_plays,
            total_listening_ms: eff_ms,
            top_tracks,
            top_artists,
            daily_activity,
        })
    }

    pub fn top_played_tracks(&self, limit: usize) -> Result<Vec<Track>, StorageError> {
        let conn = self.conn.lock();
        let mut stmt = conn.prepare(
            "SELECT json FROM play_history ORDER BY play_count DESC, last_played DESC LIMIT ?1",
        )?;
        let rows = stmt.query_map(params![limit as i64], |row| row.get::<_, String>(0))?;
        let mut out = Vec::new();
        for json in rows.flatten() {
            if let Ok(track) = serde_json::from_str::<Track>(&json) {
                out.push(track);
            }
        }
        Ok(out)
    }

    pub fn recently_played_tracks(&self, limit: usize) -> Result<Vec<Track>, StorageError> {
        let conn = self.conn.lock();
        let mut stmt = conn.prepare(
            "SELECT json FROM play_history ORDER BY last_played DESC, play_count DESC LIMIT ?1",
        )?;
        let rows = stmt.query_map(params![limit as i64], |row| row.get::<_, String>(0))?;
        let mut out = Vec::new();
        for json in rows.flatten() {
            if let Ok(track) = serde_json::from_str::<Track>(&json) {
                out.push(track);
            }
        }
        Ok(out)
    }

    pub fn get_cached_home_feeds(&self, max_age_secs: i64) -> Option<(Vec<Track>, Vec<AlbumItem>)> {
        let raw = self.get_setting(HOME_FEEDS_CACHE_KEY).ok().flatten()?;
        let cached: CachedHomeFeeds = serde_json::from_str(&raw).ok()?;
        let age = unix_now().saturating_sub(cached.cached_at);
        if age <= max_age_secs {
            Some((cached.tracks, cached.playlists))
        } else {
            None
        }
    }

    pub fn put_cached_home_feeds(
        &self,
        tracks: &[Track],
        playlists: &[AlbumItem],
    ) -> Result<(), StorageError> {
        let payload = CachedHomeFeeds {
            cached_at: unix_now(),
            tracks: tracks.to_vec(),
            playlists: playlists.to_vec(),
        };
        let json = serde_json::to_string(&payload)?;
        self.set_setting(HOME_FEEDS_CACHE_KEY, &json)
    }

    pub fn get_cached_discover_feeds(
        &self,
        max_age_secs: i64,
    ) -> Option<(Vec<AlbumItem>, Vec<ArtistItem>)> {
        let raw = self.get_setting(DISCOVER_FEEDS_CACHE_KEY).ok().flatten()?;
        let cached: CachedDiscoverFeeds = serde_json::from_str(&raw).ok()?;
        let age = unix_now().saturating_sub(cached.cached_at);
        if age <= max_age_secs {
            Some((cached.albums, cached.artists))
        } else {
            None
        }
    }

    pub fn put_cached_discover_feeds(
        &self,
        albums: &[AlbumItem],
        artists: &[ArtistItem],
    ) -> Result<(), StorageError> {
        let payload = CachedDiscoverFeeds {
            cached_at: unix_now(),
            albums: albums.to_vec(),
            artists: artists.to_vec(),
        };
        let json = serde_json::to_string(&payload)?;
        self.set_setting(DISCOVER_FEEDS_CACHE_KEY, &json)
    }

    pub fn save_downloaded_track(
        &self,
        track: &Track,
        file_path: &str,
        total_len: u64,
        format_hint: Option<&str>,
    ) -> Result<(), StorageError> {
        let json = serde_json::to_string(track)?;
        let now = unix_now();
        self.conn.lock().execute(
            "INSERT OR REPLACE INTO downloaded_tracks (track_id, json, file_path, total_len, format_hint, downloaded_at)
             VALUES (?1, ?2, ?3, ?4, ?5, ?6)",
            params![track.id, json, file_path, total_len as i64, format_hint, now],
        )?;
        Ok(())
    }

    pub fn remove_downloaded_track(&self, track_id: &str) -> Result<Option<String>, StorageError> {
        let conn = self.conn.lock();
        let path: Option<String> = conn
            .query_row(
                "SELECT file_path FROM downloaded_tracks WHERE track_id = ?1",
                params![track_id],
                |row| row.get(0),
            )
            .optional()?;
        conn.execute(
            "DELETE FROM downloaded_tracks WHERE track_id = ?1",
            params![track_id],
        )?;
        Ok(path)
    }

    pub fn get_downloaded_track(
        &self,
        track_id: &str,
    ) -> Result<Option<DownloadedTrackRecord>, StorageError> {
        let conn = self.conn.lock();
        let row: Option<(String, String, i64, Option<String>, i64)> = conn
            .query_row(
                "SELECT json, file_path, total_len, format_hint, downloaded_at
                 FROM downloaded_tracks WHERE track_id = ?1",
                params![track_id],
                |row| Ok((row.get(0)?, row.get(1)?, row.get(2)?, row.get(3)?, row.get(4)?)),
            )
            .optional()?;
        let Some((json, file_path, total_len, format_hint, downloaded_at)) = row else {
            return Ok(None);
        };
        let track: Track = serde_json::from_str(&json)?;
        Ok(Some(DownloadedTrackRecord {
            track,
            file_path,
            total_len: total_len.max(0) as u64,
            format_hint,
            downloaded_at,
        }))
    }

    pub fn list_downloaded_tracks(&self) -> Result<Vec<DownloadedTrackRecord>, StorageError> {
        let conn = self.conn.lock();
        let mut stmt = conn.prepare(
            "SELECT json, file_path, total_len, format_hint, downloaded_at
             FROM downloaded_tracks ORDER BY downloaded_at DESC",
        )?;
        let rows = stmt.query_map([], |row| {
            Ok((
                row.get::<_, String>(0)?,
                row.get::<_, String>(1)?,
                row.get::<_, i64>(2)?,
                row.get::<_, Option<String>>(3)?,
                row.get::<_, i64>(4)?,
            ))
        })?;
        let mut out = Vec::new();
        for row in rows.flatten() {
            if let Ok(track) = serde_json::from_str::<Track>(&row.0) {
                out.push(DownloadedTrackRecord {
                    track,
                    file_path: row.1,
                    total_len: row.2.max(0) as u64,
                    format_hint: row.3,
                    downloaded_at: row.4,
                });
            }
        }
        Ok(out)
    }

    pub fn remove_play_history(&self, track_id: &str) -> Result<(), StorageError> {
        self.conn
            .lock()
            .execute("DELETE FROM play_history WHERE track_id = ?1", params![track_id])?;
        Ok(())
    }

    pub fn dismiss_home_track(&self, track_id: &str) -> Result<(), StorageError> {
        let now = unix_now();
        self.conn.lock().execute(
            "INSERT OR REPLACE INTO dismissed_home_tracks (track_id, dismissed_at) VALUES (?1, ?2)",
            params![track_id, now],
        )?;
        Ok(())
    }

    pub fn list_dismissed_home_tracks(&self) -> Result<HashSet<String>, StorageError> {
        let conn = self.conn.lock();
        let mut stmt = conn.prepare("SELECT track_id FROM dismissed_home_tracks")?;
        let rows = stmt.query_map([], |row| row.get::<_, String>(0))?;
        let mut out = HashSet::new();
        for id in rows.flatten() {
            out.insert(id);
        }
        Ok(out)
    }

    pub fn get_cached_lyrics(&self, video_id: &str) -> Result<Option<LyricsData>, StorageError> {
        let conn = self.conn.lock();
        let raw: Option<String> = conn
            .query_row(
                "SELECT json FROM lyrics_cache WHERE video_id = ?1",
                params![video_id],
                |row| row.get(0),
            )
            .optional()?;
        Ok(raw.and_then(|s| serde_json::from_str::<LyricsData>(&s).ok()))
    }

    pub fn put_cached_lyrics(&self, video_id: &str, data: &LyricsData) -> Result<(), StorageError> {
        let json = serde_json::to_string(data)?;
        let now = unix_now();
        self.conn.lock().execute(
            "INSERT OR REPLACE INTO lyrics_cache (video_id, json, cached_at) VALUES (?1, ?2, ?3)",
            params![video_id, json, now],
        )?;
        Ok(())
    }

    pub fn get_setting(&self, key: &str) -> Result<Option<String>, StorageError> {
        let conn = self.conn.lock();
        let val = conn
            .query_row(
                "SELECT value FROM settings WHERE key = ?1",
                params![key],
                |row| row.get(0),
            )
            .optional()?;
        Ok(val)
    }

    pub fn set_setting(&self, key: &str, value: &str) -> Result<(), StorageError> {
        self.conn.lock().execute(
            "INSERT OR REPLACE INTO settings (key, value) VALUES (?1, ?2)",
            params![key, value],
        )?;
        Ok(())
    }

    pub fn get_motion_art_cache(
        &self,
        key: &str,
    ) -> Result<Option<MotionArtCacheEntry>, StorageError> {
        let conn = self.conn.lock();
        let row: Option<(Option<String>, i64)> = conn
            .query_row(
                "SELECT video_url, checked_at FROM motion_art_cache WHERE cache_key = ?1",
                params![key],
                |r| Ok((r.get(0)?, r.get(1)?)),
            )
            .optional()?;
        Ok(row.map(|(video_url, checked_at)| match video_url {
            Some(url) => MotionArtCacheEntry::Hit(url),
            None => MotionArtCacheEntry::Miss { checked_at },
        }))
    }

    pub fn put_motion_art_cache(
        &self,
        key: &str,
        video_url: Option<&str>,
    ) -> Result<(), StorageError> {
        let now = unix_now();
        self.conn.lock().execute(
            "INSERT OR REPLACE INTO motion_art_cache (cache_key, video_url, checked_at) VALUES (?1, ?2, ?3)",
            params![key, video_url, now],
        )?;
        Ok(())
    }

    pub fn clear_motion_art_cache(&self) -> Result<(), StorageError> {
        self.conn.lock().execute("DELETE FROM motion_art_cache", [])?;
        Ok(())
    }
}

/// Strips symmetric black letterbox bars from 4:3 YouTube video thumbnails (e.g. 480x360
/// `hqdefault.jpg`) while leaving square album covers, clean 16:9 art, and dark covers intact.
pub fn crop_video_letterbox(img: DynamicImage) -> DynamicImage {
    let (w, h) = img.dimensions();
    if w == 0 || h == 0 || w <= h {
        return img;
    }
    let ratio = w as f32 / h as f32;
    if !(1.25..=1.45).contains(&ratio) {
        return img;
    }

    let rgb = img.to_rgb8();
    let step_x = (w / 64).max(1) as usize;
    let is_black_row = |y: u32| -> bool {
        let mut total = 0usize;
        let mut black = 0usize;
        for x in (0..w).step_by(step_x) {
            let p = rgb.get_pixel(x, y).0;
            total += 1;
            if p[0] <= 14 && p[1] <= 14 && p[2] <= 14 {
                black += 1;
            }
        }
        total > 0 && black * 100 >= total * 98
    };

    let max_scan = h / 4;
    let mut top = 0u32;
    while top < max_scan && is_black_row(top) {
        top += 1;
    }

    let mut bottom = 0u32;
    while bottom < max_scan && is_black_row(h - 1 - bottom) {
        bottom += 1;
    }

    let min_bar = (h / 16).max(8);
    if top < min_bar || bottom < min_bar {
        return img;
    }
    if top.abs_diff(bottom) > (h / 20).max(4) {
        return img;
    }

    let new_h = h.saturating_sub(top + bottom);
    if new_h < h / 2 {
        return img;
    }

    let step_y = (new_h / 16).max(1) as usize;
    let mut has_non_black_center = false;
    'center: for y in (top..(h - bottom)).step_by(step_y) {
        for x in (0..w).step_by(step_x) {
            let p = rgb.get_pixel(x, y).0;
            if p[0] > 24 || p[1] > 24 || p[2] > 24 {
                has_non_black_center = true;
                break 'center;
            }
        }
    }
    if !has_non_black_center {
        return img;
    }

    img.crop_imm(0, top, w, new_h)
}

pub fn compute_cover_luminance(img: &DynamicImage) -> f32 {
    let thumb = img.thumbnail(16, 16);
    let mut sum = 0.0f32;
    let mut count = 0u32;
    for (_, _, px) in thumb.pixels() {
        let r = f32::from(px[0]) / 255.0;
        let g = f32::from(px[1]) / 255.0;
        let b = f32::from(px[2]) / 255.0;
        sum += 0.2126 * r + 0.7152 * g + 0.0722 * b;
        count += 1;
    }
    if count == 0 { 0.0 } else { sum / count as f32 }
}

/// Sample a thumbnail at 32x32 and clamp HSL lightness to [0.12, 0.22] so foreground text passes WCAG AA.
pub fn extract_ambient_palette(img: &DynamicImage) -> AmbientPalette {
    let small = img.thumbnail(32, 32);
    let mut hue_bins = [0u32; 12];
    let mut total_sat = 0.0f32;
    let mut count = 0u32;

    for (_, _, px) in small.pixels() {
        let r = f32::from(px[0]) / 255.0;
        let g = f32::from(px[1]) / 255.0;
        let b = f32::from(px[2]) / 255.0;
        let (h, s, l) = rgb_to_hsl(r, g, b);
        if s > 0.12 && l > 0.08 && l < 0.92 {
            let bin = ((h * 12.0).floor() as usize).min(11);
            hue_bins[bin] += 1;
            total_sat += s;
            count += 1;
        }
    }

    if count == 0 {
        return AmbientPalette::default();
    }

    let (primary_bin, _) = hue_bins
        .iter()
        .enumerate()
        .max_by_key(|(_, c)| *c)
        .unwrap_or((8, &0));

    let secondary_bin = hue_bins
        .iter()
        .enumerate()
        .filter(|(idx, _)| {
            let dist = idx.abs_diff(primary_bin);
            dist.min(12 - dist) >= 2
        })
        .max_by_key(|(_, c)| *c)
        .map(|(idx, _)| idx)
        .unwrap_or((primary_bin + 3) % 12);

    let avg_sat = (total_sat / count as f32).clamp(0.35, 0.65);

    AmbientPalette {
        primary_hsl: [(primary_bin as f32 + 0.5) / 12.0, avg_sat, 0.18],
        secondary_hsl: [
            (secondary_bin as f32 + 0.5) / 12.0,
            (avg_sat * 0.9).clamp(0.35, 0.65),
            0.14,
        ],
    }
}

pub async fn prepare_cropped_artwork(
    client: &Client,
    track_id: &str,
    url: &str,
) -> Option<CroppedArtworkInfo> {
    let hi_url = if url.starts_with("http://") || url.starts_with("https://") {
        crate::services::ytm::upgrade_artwork_url(url, 600)
    } else {
        url.to_string()
    };

    let bytes = if hi_url.starts_with("http://") || hi_url.starts_with("https://") {
        match client.get(&hi_url).send().await {
            Ok(resp) if resp.status().is_success() => resp.bytes().await.ok()?.to_vec(),
            _ => {
                let fallback = client.get(url).send().await.ok()?;
                if !fallback.status().is_success() {
                    return None;
                }
                fallback.bytes().await.ok()?.to_vec()
            }
        }
    } else {
        let local = hi_url
            .strip_prefix("file:///")
            .or_else(|| hi_url.strip_prefix("file://"))
            .unwrap_or(&hi_url);
        tokio::fs::read(local).await.ok()?
    };

    let track_id_owned = track_id.to_string();
    let url_hash = hash_str(&hi_url);

    tokio::task::spawn_blocking(move || {
        let raw_img = image::load_from_memory(&bytes).ok()?;
        let raw_dims = raw_img.dimensions();
        let dyn_img = crop_video_letterbox(raw_img);
        let cropped_changed = dyn_img.dimensions() != raw_dims;
        let cover_luminance = compute_cover_luminance(&dyn_img);
        let palette = extract_ambient_palette(&dyn_img);

        let art_dir = artwork_cache_dir();
        let _ = fs::create_dir_all(&art_dir);
        let sanitized_id: String = track_id_owned
            .chars()
            .map(|c| {
                if c.is_ascii_alphanumeric() || c == '-' || c == '_' {
                    c
                } else {
                    '_'
                }
            })
            .collect();

        let out_path = if !cropped_changed && bytes.starts_with(&[0xFF, 0xD8, 0xFF]) {
            let p = art_dir.join(format!("{sanitized_id}_{url_hash:016x}.jpg"));
            if !p.exists() && fs::write(&p, &bytes).is_err() {
                return None;
            }
            p
        } else if !cropped_changed && bytes.starts_with(&[0x89, b'P', b'N', b'G']) {
            let p = art_dir.join(format!("{sanitized_id}_{url_hash:016x}.png"));
            if !p.exists() && fs::write(&p, &bytes).is_err() {
                return None;
            }
            p
        } else {
            let p = art_dir.join(format!("{sanitized_id}_{url_hash:016x}.png"));
            if !p.exists() {
                let thumb = if dyn_img.width() > 320 || dyn_img.height() > 320 {
                    dyn_img.thumbnail(320, 320)
                } else {
                    dyn_img.clone()
                };
                if thumb.save_with_format(&p, image::ImageFormat::Png).is_err() {
                    return None;
                }
            }
            p
        };

        let _ = crate::services::temp::enforce_dir_size_cap(&art_dir, MAX_ARTWORK_DIR_BYTES);

        Some(CroppedArtworkInfo {
            local_file_path: out_path.to_string_lossy().into_owned(),
            cover_luminance,
            palette: palette.into(),
        })
    })
    .await
    .ok()
    .flatten()
}

#[cfg(test)]
pub fn hsl_to_rgb(h: f32, s: f32, l: f32) -> [f32; 3] {
    if s <= 0.0 {
        return [l, l, l];
    }
    let q = if l < 0.5 {
        l * (1.0 + s)
    } else {
        l + s - l * s
    };
    let p = 2.0 * l - q;
    [
        hue_to_rgb(p, q, h + 1.0 / 3.0),
        hue_to_rgb(p, q, h),
        hue_to_rgb(p, q, h - 1.0 / 3.0),
    ]
}

#[cfg(test)]
fn hue_to_rgb(p: f32, q: f32, mut t: f32) -> f32 {
    if t < 0.0 {
        t += 1.0;
    }
    if t > 1.0 {
        t -= 1.0;
    }
    if t < 1.0 / 6.0 {
        return p + (q - p) * 6.0 * t;
    }
    if t < 0.5 {
        return q;
    }
    if t < 2.0 / 3.0 {
        return p + (q - p) * (2.0 / 3.0 - t) * 6.0;
    }
    p
}

fn rgb_to_hsl(r: f32, g: f32, b: f32) -> (f32, f32, f32) {
    let max = r.max(g).max(b);
    let min = r.min(g).min(b);
    let l = (max + min) * 0.5;
    if (max - min).abs() < f32::EPSILON {
        return (0.0, 0.0, l);
    }
    let d = max - min;
    let s = if l > 0.5 {
        d / (2.0 - max - min)
    } else {
        d / (max + min)
    };
    let h = if (max - r).abs() < f32::EPSILON {
        (g - b) / d + if g < b { 6.0 } else { 0.0 }
    } else if (max - g).abs() < f32::EPSILON {
        (b - r) / d + 2.0
    } else {
        (r - g) / d + 4.0
    };
    (h / 6.0, s, l)
}

fn hash_str(value: &str) -> u64 {
    let mut hasher = DefaultHasher::new();
    value.hash(&mut hasher);
    hasher.finish()
}

pub fn unix_now() -> i64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_secs() as i64)
        .unwrap_or(0)
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::models::{LyricsSource, SyncKind};
    use image::{Rgba, RgbaImage};

    fn rel_luminance(rgb: [f32; 3]) -> f32 {
        let lin = |c: f32| {
            if c <= 0.03928 {
                c / 12.92
            } else {
                ((c + 0.055) / 1.055).powf(2.4)
            }
        };
        0.2126 * lin(rgb[0]) + 0.7152 * lin(rgb[1]) + 0.0722 * lin(rgb[2])
    }

    fn contrast_ratio(fg: [f32; 3], bg: [f32; 3]) -> f32 {
        let l1 = rel_luminance(fg);
        let l2 = rel_luminance(bg);
        let (hi, lo) = if l1 > l2 { (l1, l2) } else { (l2, l1) };
        (hi + 0.05) / (lo + 0.05)
    }

    #[test]
    fn sqlite_crud_roundtrip() {
        let store = LocalStore::open_in_memory().expect("in-memory sqlite");
        let track = Track {
            id: "vid123".to_string(),
            title: "Test Song".to_string(),
            artist: "Test Artist".to_string(),
            artist_id: Some("art123".to_string()),
            album: Some("Test Album".to_string()),
            album_id: Some("alb123".to_string()),
            year: Some("2025".to_string()),
            duration_secs: 210,
            thumbnail_url: None,
            is_video: false,
            is_explicit: false,
        };
        store.save_track(&track).expect("save track");
        assert_eq!(store.list_saved_tracks().expect("list").len(), 1);
        store.remove_saved_track("vid123").expect("remove track");
        assert!(store.list_saved_tracks().expect("list").is_empty());

        let album = AlbumItem {
            id: "alb123".to_string(),
            title: "Test Album".to_string(),
            subtitle: "2025".to_string(),
            thumbnail_url: None,
            is_playlist: false,
        };
        store.save_album(&album).expect("save album");
        assert_eq!(store.list_saved_albums().expect("list albums").len(), 1);

        store.record_play(&track).expect("record play 1");
        store.record_play(&track).expect("record play 2");
        assert_eq!(store.top_played_tracks(5).expect("top played").len(), 1);

        let lyrics = LyricsData {
            source: LyricsSource::BetterLyricsUnison,
            sync_kind: SyncKind::Line,
            lines: Vec::new(),
        };
        store.put_cached_lyrics("vid123", &lyrics).expect("put lyrics");
        assert_eq!(
            store.get_cached_lyrics("vid123").expect("get lyrics"),
            Some(lyrics)
        );
    }

    #[test]
    fn ambient_palette_guarantees_wcag_aa_contrast() {
        let bright_samples = [
            Rgba([255, 255, 255, 255]),
            Rgba([255, 240, 0, 255]),
            Rgba([0, 255, 210, 255]),
            Rgba([10, 10, 10, 255]),
        ];
        let white = [1.0, 1.0, 1.0];
        let muted = [194.0 / 255.0, 194.0 / 255.0, 194.0 / 255.0];

        for color in bright_samples {
            let img = DynamicImage::ImageRgba8(RgbaImage::from_pixel(32, 32, color));
            let palette = extract_ambient_palette(&img);
            for hsl in [palette.primary_hsl, palette.secondary_hsl] {
                assert!(hsl[2] >= 0.12 && hsl[2] <= 0.22);
                let rgb = hsl_to_rgb(hsl[0], hsl[1], hsl[2]);
                assert!(contrast_ratio(white, rgb) >= 4.5);
                assert!(contrast_ratio(muted, rgb) >= 4.5);
            }
        }
    }

    #[test]
    fn escapes_sqlite_like_wildcards() {
        assert_eq!(escape_like_pattern(r"100%_a\b"), r"100\%\_a\\b");
    }

    #[test]
    fn dismiss_home_track_and_remove_history_roundtrip() {
        let store = LocalStore::open_in_memory().expect("in-memory sqlite");
        let track = Track {
            id: "vid_rm".to_string(),
            title: "Song To Remove".to_string(),
            artist: "Artist".to_string(),
            artist_id: None,
            album: None,
            album_id: None,
            year: None,
            duration_secs: 180,
            thumbnail_url: None,
            is_video: false,
            is_explicit: false,
        };
        store.record_play(&track).expect("record play");
        assert_eq!(store.top_played_tracks(5).expect("top played").len(), 1);

        store.remove_play_history("vid_rm").expect("remove play history");
        assert!(store.top_played_tracks(5).expect("top played").is_empty());

        store.dismiss_home_track("vid_rm").expect("dismiss home track");
        let dismissed = store
            .list_dismissed_home_tracks()
            .expect("list dismissed home tracks");
        assert!(dismissed.contains("vid_rm"));
    }

    #[test]
    fn recently_played_and_home_feed_cache_work() {
        let store = LocalStore::open_in_memory().expect("in-memory sqlite");
        let t1 = Track {
            id: "r1".to_string(),
            title: "First".to_string(),
            artist: "Artist".to_string(),
            artist_id: None,
            album: None,
            album_id: None,
            year: None,
            duration_secs: 120,
            thumbnail_url: None,
            is_video: false,
            is_explicit: false,
        };
        let t2 = Track {
            id: "r2".to_string(),
            title: "Second".to_string(),
            ..t1.clone()
        };
        store.record_play(&t1).expect("record t1");
        store.record_play(&t2).expect("record t2");
        let recent = store.recently_played_tracks(5).expect("recent");
        assert_eq!(recent.len(), 2);

        let pl = AlbumItem {
            id: "pl1".to_string(),
            title: "Top Mix".to_string(),
            subtitle: "Mix".to_string(),
            thumbnail_url: None,
            is_playlist: true,
        };
        store
            .put_cached_home_feeds(&[t1, t2], &[pl.clone()])
            .expect("put home cache");
        let (tracks, playlists) = store
            .get_cached_home_feeds(900)
            .expect("cached home feeds should hit");
        assert_eq!(tracks.len(), 2);
        assert_eq!(playlists, vec![pl]);
    }

    #[test]
    fn crops_symmetric_4_3_letterbox_bars() {
        let mut rgba = RgbaImage::from_pixel(480, 360, Rgba([0, 0, 0, 255]));
        for y in 45..315 {
            for x in 0..480 {
                rgba.put_pixel(x, y, Rgba([180, 90, 210, 255]));
            }
        }
        let cropped = crop_video_letterbox(DynamicImage::ImageRgba8(rgba));
        assert_eq!(cropped.dimensions(), (480, 270));
    }

    #[test]
    fn preserves_square_and_dark_album_art() {
        let mut square = RgbaImage::from_pixel(300, 300, Rgba([0, 0, 0, 255]));
        for y in 45..255 {
            for x in 0..300 {
                square.put_pixel(x, y, Rgba([220, 40, 40, 255]));
            }
        }
        let square_out = crop_video_letterbox(DynamicImage::ImageRgba8(square));
        assert_eq!(square_out.dimensions(), (300, 300));

        let black = RgbaImage::from_pixel(480, 360, Rgba([4, 4, 4, 255]));
        let black_out = crop_video_letterbox(DynamicImage::ImageRgba8(black));
        assert_eq!(black_out.dimensions(), (480, 360));
    }

    #[test]
    fn downloaded_tracks_and_discover_cache_roundtrip() {
        let store = LocalStore::open_in_memory().expect("in-memory db");
        let track = Track {
            id: "dl1".to_string(),
            title: "Offline Track".to_string(),
            artist: "Indie Artist".to_string(),
            artist_id: Some("UCindie".to_string()),
            album: Some("EP".to_string()),
            album_id: Some("MPRE1".to_string()),
            year: Some("2025".to_string()),
            duration_secs: 201,
            thumbnail_url: None,
            is_video: false,
            is_explicit: false,
        };
        store
            .save_downloaded_track(&track, "/data/downloads/dl1.audio", 4096, Some("m4a"))
            .expect("save download");
        let fetched = store
            .get_downloaded_track("dl1")
            .expect("get download")
            .expect("present");
        assert_eq!(fetched.track.title, "Offline Track");
        assert_eq!(fetched.total_len, 4096);
        assert_eq!(fetched.format_hint.as_deref(), Some("m4a"));

        let listed = store.list_downloaded_tracks().expect("list downloads");
        assert_eq!(listed.len(), 1);

        let removed_path = store.remove_downloaded_track("dl1").expect("remove");
        assert_eq!(removed_path.as_deref(), Some("/data/downloads/dl1.audio"));
        assert!(store.list_downloaded_tracks().expect("list after").is_empty());

        let alb = AlbumItem {
            id: "a1".to_string(),
            title: "Fresh Album".to_string(),
            subtitle: "2025".to_string(),
            thumbnail_url: None,
            is_playlist: false,
        };
        let art = ArtistItem {
            id: "UC1".to_string(),
            name: "Fresh Artist".to_string(),
            thumbnail_url: None,
        };
        store
            .put_cached_discover_feeds(&[alb.clone()], &[art.clone()])
            .expect("put discover");
        let (albs, arts) = store
            .get_cached_discover_feeds(900)
            .expect("discover cache hit");
        assert_eq!(albs, vec![alb]);
        assert_eq!(arts, vec![art]);
    }
}
