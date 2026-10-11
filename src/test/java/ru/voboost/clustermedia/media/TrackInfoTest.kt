package ru.voboost.clustermedia.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackInfoTest {
    private val track = TrackInfo("app", "Song", "Artist", "Album", playing = true)

    @Test
    fun sameTextIsNotDifferent() {
        assertFalse(track.textDiffers(track.copy()))
    }

    @Test
    fun playbackStateChangeIsDifferent() {
        assertTrue(track.textDiffers(track.copy(playing = false)))
    }

    @Test
    fun titleChangeIsDifferent() {
        assertTrue(track.textDiffers(track.copy(title = "Other")))
    }

    @Test
    fun nullIsDifferent() {
        assertTrue(track.textDiffers(null))
    }

    @Test
    fun progressUnknownWithoutDurationOrPosition() {
        assertNull(track.progress(0))
        assertNull(track.copy(durationMs = 1000).progress(0))
    }

    @Test
    fun progressMovesWhilePlaying() {
        val playing = track.copy(durationMs = 10_000, positionMs = 2_000, positionTime = 100)
        assertEquals(0.5f, playing.progress(3_100)!!, 0.001f)
    }

    @Test
    fun progressStaysWhilePausedAndIsClamped() {
        val paused = track.copy(playing = false, durationMs = 10_000, positionMs = 2_000, positionTime = 100)
        assertEquals(0.2f, paused.progress(50_000)!!, 0.001f)
        assertEquals(1f, paused.copy(playing = true).progress(50_000)!!, 0.001f)
    }

    @Test
    fun positionMovesWhilePlayingWithinDuration() {
        val playing = track.copy(durationMs = 10_000, positionMs = 2_000, positionTime = 100)
        assertEquals(5_000L, playing.position(3_100))
        assertEquals(10_000L, playing.position(50_000))
        assertNull(track.position(0))
    }
}
