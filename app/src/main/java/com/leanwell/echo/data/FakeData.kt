package com.leanwell.echo.data

import com.leanwell.echo.R
import com.leanwell.echo.model.Album
import com.leanwell.echo.model.AudioDevice
import com.leanwell.echo.model.AudioDeviceKind
import com.leanwell.echo.model.LyricLine
import com.leanwell.echo.model.LyricSyllable
import com.leanwell.echo.model.SettingsSection
import com.leanwell.echo.model.Track

object FakeData {
    val somedayTrack = Track(
        id = "someday",
        title = "Someday",
        artist = "One Republic",
        album = "Human",
        year = "2017",
        durationSecs = 210, // 03:30
        coverRes = R.drawable.art_onerepublic_human,
    )

    val topPicks: List<Track> = listOf(
        Track(
            id = "your_playlist",
            title = "Your Playlist",
            artist = "",
            durationSecs = 1852, // 30:52
            isPurpleCard = false,
            isPlaylist = true,
        ),
        Track(
            id = "drivers_license",
            title = "Drivers License",
            artist = "Olivia Rodrigo",
            album = "Sour",
            year = "2020",
            durationSecs = 142, // 02:22
            isPurpleCard = true,
        ),
        somedayTrack,
    )

    val roarTrack = Track(
        id = "roar_1",
        title = "Roar",
        artist = "Katy Perry",
        album = "Prism",
        year = "2013",
        durationSecs = 223,
    )

    val recentlyPlayedRow1: List<Track> = listOf(
        roarTrack,
        roarTrack.copy(id = "roar_2"),
        somedayTrack,
    )

    val recentlyPlayedRow2: List<Track> = listOf(
        roarTrack.copy(id = "roar_3"),
        roarTrack.copy(id = "roar_4"),
        Track(
            id = "drivers_license_recent",
            title = "Drivers License",
            artist = "Olivia Rodrigo",
            album = "Sour",
            year = "2020",
            durationSecs = 142,
        ),
    )

    val humanAlbum = Album(
        id = "human_2017",
        title = "Human",
        artist = "One Republic",
        year = "2017",
        coverRes = R.drawable.art_onerepublic_human,
        tracks = listOf(
            Track("song_1", "Song 1", "One Republic", "Human", "2017", 210, R.drawable.art_onerepublic_human),
            Track("song_2", "Song 2", "One Republic", "Human", "2017", 198, R.drawable.art_onerepublic_human),
            Track("song_3", "Song 3", "One Republic", "Human", "2017", 225, R.drawable.art_onerepublic_human),
            Track("song_4", "Song 4", "One Republic", "Human", "2017", 242, R.drawable.art_onerepublic_human),
        ),
    )

    val lyricsLines: List<LyricLine> = listOf(
        LyricLine(
            id = "l1",
            startMs = 5_000L,
            isPast = true,
            blurDp = 4.5f,
            syllables = listOf(
                LyricSyllable("뭔가를 ", "mwon ga reul"),
                LyricSyllable("본", "bon"),
                LyricSyllable("것", "geot"),
                LyricSyllable("같아", "ga ta"),
            ),
        ),
        LyricLine(
            id = "l2",
            startMs = 15_000L,
            isPast = true,
            blurDp = 3f,
            syllables = listOf(LyricSyllable("Sparkle, sparkle")),
        ),
        LyricLine(
            id = "l3",
            startMs = 25_000L,
            isActive = true,
            blurDp = 0f,
            syllables = listOf(
                LyricSyllable("뭔가를 ", "mwon ga reul", sweepFraction = 0.84f),
                LyricSyllable("본", "bon", sweepFraction = 0f),
                LyricSyllable("것", "geot", sweepFraction = 0f),
                LyricSyllable("같아", "ga ta", sweepFraction = 0f),
            ),
        ),
        LyricLine(
            id = "l4",
            startMs = 40_000L,
            blurDp = 2f,
            syllables = listOf(LyricSyllable("Hop")),
        ),
        LyricLine(
            id = "l5",
            startMs = 55_000L,
            blurDp = 3f,
            syllables = listOf(
                LyricSyllable("내", "nae"),
                LyricSyllable("내 모험의", "moheom ui"),
            ),
        ),
        LyricLine(
            id = "l6",
            startMs = 70_000L,
            blurDp = 3f,
            syllables = listOf(LyricSyllable("첫걸음을", "cheosgeol-eum-eul")),
        ),
    )

    val audioDevices: List<AudioDevice> = listOf(
        AudioDevice("airpods", "Air Pods Max", AudioDeviceKind.Headphones, isSelected = true),
        AudioDevice("phone", "Phone Speaker", AudioDeviceKind.Phone),
        AudioDevice("macbook", "John's MacBook Pro", AudioDeviceKind.Laptop),
    )

    val settingsSections: List<SettingsSection> = listOf(
        SettingsSection("general", "General", toggleLabel = "Shaders", toggleValue = true, expandedByDefault = true),
        SettingsSection("look", "Look", toggleLabel = "Vibrant Glass", toggleValue = true),
        SettingsSection("motion", "Motion", toggleLabel = "Fluid Spring Curves", toggleValue = true),
        SettingsSection("audio", "Audio", toggleLabel = "Crossfade", toggleValue = false),
        SettingsSection("eq", "EQ", toggleLabel = "10-Band Equalizer", toggleValue = false),
        SettingsSection("karaoke", "Karaoke", toggleLabel = "Vocal Removal", toggleValue = false),
        SettingsSection("lyrics", "Lyrics", toggleLabel = "Word-by-Word Sync", toggleValue = true),
        SettingsSection("display", "Display", toggleLabel = "Edge-to-Edge Backdrop", toggleValue = true),
        SettingsSection("about", "About", toggleLabel = "Echo Android UI v0.1.2", toggleValue = true),
    )
}
