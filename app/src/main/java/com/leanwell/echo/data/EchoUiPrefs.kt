package com.leanwell.echo.data

import android.content.Context

data class SavedArtistEntry(
    val id: String,
    val name: String,
    val thumbnailUrl: String? = null,
)

object EchoUiPrefs {
    private const val PREFS_NAME = "echo_ui_prefs"
    private const val KEY_ROTATE_MINI_ART = "rotate_mini_player_art"
    private const val KEY_SYNC_DEVICE_VOLUME = "sync_volume_with_device"
    private const val KEY_PROFILE_NAME = "profile_display_name"
    private const val KEY_PROFILE_AVATAR_URI = "profile_avatar_uri"
    private const val KEY_PROFILE_AVATAR_COLOR = "profile_avatar_color_idx"
    private const val KEY_PROFILE_EMOJI = "profile_emoji"
    private const val KEY_DUCK_INTENSITY = "audio_focus_duck_intensity"
    private const val KEY_SAVED_ARTIST_IDS = "saved_artist_ids"
    private const val KEY_SAVED_ARTIST_META = "saved_artist_meta_json"
    private const val KEY_LAST_BACKUP_TS = "last_backup_timestamp_ms"
    private const val KEY_LAST_BACKUP_ACTION = "last_backup_action"
    private const val KEY_ALLOW_EXPLICIT = "allow_explicit_content"

    fun loadRotateMiniPlayerArt(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_ROTATE_MINI_ART, true)

    fun saveRotateMiniPlayerArt(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ROTATE_MINI_ART, enabled)
            .apply()
    }

    fun loadSyncVolumeWithDevice(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_SYNC_DEVICE_VOLUME, true)

    fun saveSyncVolumeWithDevice(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_SYNC_DEVICE_VOLUME, enabled)
            .apply()
    }

    fun loadProfileName(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_PROFILE_NAME, "Echo Listener")
            ?.takeIf { it.isNotBlank() }
            ?: "Echo Listener"

    fun saveProfileName(context: Context, name: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PROFILE_NAME, name.trim().ifBlank { "Echo Listener" })
            .apply()
    }

    fun loadProfileAvatarUri(context: Context): String? =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_PROFILE_AVATAR_URI, null)
            ?.takeIf { it.isNotBlank() }

    fun saveProfileAvatarUri(context: Context, uri: String?) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .apply {
                if (uri.isNullOrBlank()) remove(KEY_PROFILE_AVATAR_URI) else putString(KEY_PROFILE_AVATAR_URI, uri)
            }
            .apply()
    }

    fun loadProfileAvatarColorIndex(context: Context): Int =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_PROFILE_AVATAR_COLOR, 0)

    fun saveProfileAvatarColorIndex(context: Context, index: Int) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_PROFILE_AVATAR_COLOR, index)
            .apply()
    }

    fun getProfileEmoji(context: Context): String? =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_PROFILE_EMOJI, null)
            ?.takeIf { it.isNotBlank() }

    fun saveProfileEmoji(context: Context, emoji: String?) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .apply {
                if (emoji.isNullOrBlank()) remove(KEY_PROFILE_EMOJI) else putString(KEY_PROFILE_EMOJI, emoji.trim())
            }
            .apply()
    }

    fun getDuckIntensity(context: Context): Float =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getFloat(KEY_DUCK_INTENSITY, 0.25f)
            .coerceIn(0.05f, 0.75f)

    fun saveDuckIntensity(context: Context, value: Float) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putFloat(KEY_DUCK_INTENSITY, value.coerceIn(0.05f, 0.75f))
            .apply()
    }

    fun getSavedArtistIds(context: Context): Set<String> =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getStringSet(KEY_SAVED_ARTIST_IDS, emptySet())
            ?.toSet()
            ?: emptySet()

    fun getSavedArtists(context: Context): List<SavedArtistEntry> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_SAVED_ARTIST_META, null) ?: return emptyList()
        return runCatching {
            val arr = org.json.JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").trim()
                    val name = obj.optString("name").trim()
                    if (id.isEmpty() || name.isEmpty()) continue
                    val thumb = obj.optString("thumbnailUrl").takeIf { it.isNotBlank() }
                    add(SavedArtistEntry(id = id, name = name, thumbnailUrl = thumb))
                }
            }
        }.getOrDefault(emptyList())
    }

    fun toggleSavedArtist(
        context: Context,
        artistId: String,
        artistName: String? = null,
        thumbnailUrl: String? = null,
    ): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val current = prefs.getStringSet(KEY_SAVED_ARTIST_IDS, emptySet())?.toMutableSet() ?: mutableSetOf()
        val entries = getSavedArtists(context).toMutableList()
        val nowSaved = if (current.contains(artistId)) {
            current.remove(artistId)
            entries.removeAll { it.id == artistId }
            false
        } else {
            current.add(artistId)
            entries.removeAll { it.id == artistId }
            val resolvedName = artistName?.trim().takeUnless { it.isNullOrBlank() } ?: artistId
            entries.add(SavedArtistEntry(id = artistId, name = resolvedName, thumbnailUrl = thumbnailUrl))
            true
        }
        val arr = org.json.JSONArray()
        entries.forEach { entry ->
            arr.put(
                org.json.JSONObject().apply {
                    put("id", entry.id)
                    put("name", entry.name)
                    if (!entry.thumbnailUrl.isNullOrBlank()) {
                        put("thumbnailUrl", entry.thumbnailUrl)
                    }
                },
            )
        }
        prefs.edit()
            .putStringSet(KEY_SAVED_ARTIST_IDS, current)
            .putString(KEY_SAVED_ARTIST_META, arr.toString())
            .apply()
        return nowSaved
    }

    fun getLastBackupTimestampMs(context: Context): Long =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_LAST_BACKUP_TS, 0L)

    fun getLastBackupAction(context: Context): String? =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LAST_BACKUP_ACTION, null)
            ?.takeIf { it.isNotBlank() }

    fun saveLastBackupEvent(
        context: Context,
        action: String,
        timestampMs: Long = System.currentTimeMillis(),
    ) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_LAST_BACKUP_TS, timestampMs)
            .putString(KEY_LAST_BACKUP_ACTION, action)
            .apply()
    }

    fun loadAllowExplicit(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_ALLOW_EXPLICIT, true)

    fun saveAllowExplicit(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ALLOW_EXPLICIT, enabled)
            .apply()
    }

    fun loadPlaylistTrackOrder(context: Context, playlistId: String): List<String> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString("playlist_order_$playlistId", null) ?: return emptyList()
        return runCatching {
            val arr = org.json.JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val id = arr.optString(i).trim()
                    if (id.isNotEmpty()) add(id)
                }
            }
        }.getOrDefault(emptyList())
    }

    fun savePlaylistTrackOrder(context: Context, playlistId: String, orderedIds: List<String>) {
        val arr = org.json.JSONArray()
        orderedIds.forEach { arr.put(it) }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString("playlist_order_$playlistId", arr.toString())
            .apply()
    }

    fun applyTrackOrder(
        tracks: List<com.leanwell.echo.model.Track>,
        orderedIds: List<String>,
    ): List<com.leanwell.echo.model.Track> {
        if (orderedIds.isEmpty() || tracks.size <= 1) return tracks
        val byId = tracks.associateBy { it.id }
        val result = ArrayList<com.leanwell.echo.model.Track>(tracks.size)
        val seen = HashSet<String>(tracks.size)
        orderedIds.forEach { id ->
            val t = byId[id]
            if (t != null && seen.add(id)) result.add(t)
        }
        tracks.forEach { t ->
            if (seen.add(t.id)) result.add(t)
        }
        return result
    }
}
