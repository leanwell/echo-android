package com.leanwell.echo

import com.leanwell.echo.data.isValidYtmVideoId
import com.leanwell.echo.data.toUiAlbum
import com.leanwell.echo.data.toUiTrack
import com.leanwell.echo.model.Track as UiTrack
import com.leanwell.echo.state.applyDownloadsOrder
import com.leanwell.echo.ui.motion.CoverTransitionStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import uniffi.echo_core.AlbumItem
import uniffi.echo_core.Track

class EchoMappersTest {
    @Test
    fun isValidYtmVideoId_validates11CharYouTubeIds() {
        assertTrue(isValidYtmVideoId("dQw4w9WgXcQ"))
        assertTrue(isValidYtmVideoId("a1B2_c3-D4e"))
        assertFalse(isValidYtmVideoId("someday"))
        assertFalse(isValidYtmVideoId("roar_1"))
        assertFalse(isValidYtmVideoId(""))
    }

    @Test
    fun rustTrackToUiTrack_mapsFieldsAndSavedFlag() {
        val rustTrack = Track(
            id = "dQw4w9WgXcQ",
            title = "Test Song",
            artist = "Test Artist",
            artistId = "UC12345",
            album = "Test Album",
            albumId = "MPREb_123",
            year = "2024",
            durationSecs = 185u,
            thumbnailUrl = "https://lh3.googleusercontent.com/abc=w120-h120-l90-rj",
            isVideo = false,
            isExplicit = false,
        )
        val ui = rustTrack.toUiTrack(savedIds = setOf("dQw4w9WgXcQ"))
        assertEquals("Test Song", ui.title)
        assertEquals("Test Artist", ui.artist)
        assertEquals("UC12345", ui.artistId)
        assertEquals("MPREb_123", ui.albumId)
        assertEquals(185, ui.durationSecs)
        assertTrue(ui.isSaved)
    }

    @Test
    fun rustAlbumItemToUiAlbum_mapsSavedAndPlaylistFlags() {
        val rustAlbum = AlbumItem(
            id = "MPREb_abc",
            title = "Night Drive",
            subtitle = "Artist X",
            thumbnailUrl = "https://example.com/art.jpg",
            isPlaylist = false,
        )
        val ui = rustAlbum.toUiAlbum(savedAlbumIds = setOf("MPREb_abc"))
        assertEquals("Night Drive", ui.title)
        assertEquals("Artist X", ui.artist)
        assertTrue(ui.isSaved)
        assertFalse(ui.isPlaylist)
    }

    @Test
    fun applyDownloadsOrder_prependsNewTracksPreservesSavedOrderAndDropsMissing() {
        val t1 = UiTrack(id = "a", title = "A", artist = "X", durationSecs = 120)
        val t2 = UiTrack(id = "b", title = "B", artist = "X", durationSecs = 120)
        val t3 = UiTrack(id = "c", title = "C", artist = "X", durationSecs = 120)
        val t4 = UiTrack(id = "d", title = "D", artist = "X", durationSecs = 120)

        val ordered = applyDownloadsOrder(
            tracks = listOf(t4, t1, t2, t3),
            savedOrder = listOf("c", "deleted_id", "a", "b"),
        )
        assertEquals(listOf("d", "c", "a", "b"), ordered.map { it.id })
    }

    @Test
    fun coverTransitionStyle_respectsPerLayoutDefaults() {
        assertEquals(CoverTransitionStyle.CARD_SWAP, CoverTransitionStyle.fromKey(null, CoverTransitionStyle.CARD_SWAP))
        assertEquals(CoverTransitionStyle.CROSSFADE, CoverTransitionStyle.fromKey(null, CoverTransitionStyle.CROSSFADE))
        assertEquals(CoverTransitionStyle.SLIDE, CoverTransitionStyle.fromKey("unknown", CoverTransitionStyle.SLIDE))
        assertEquals(CoverTransitionStyle.STACK_DEPTH, CoverTransitionStyle.fromKey("stack_depth", CoverTransitionStyle.SLIDE))
    }
}
