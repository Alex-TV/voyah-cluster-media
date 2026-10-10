package ru.voboost.clustermedia.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ru.voboost.clustermedia.media.SessionSelector.Candidate

class SessionSelectorTest {
    @Test
    fun noCandidates() {
        assertNull(SessionSelector.select(emptyList(), "a"))
    }

    @Test
    fun playingSessionWins() {
        val candidates = listOf(Candidate("a", false), Candidate("b", true))
        assertEquals("b", SessionSelector.select(candidates, "a"))
    }

    @Test
    fun currentPlayingSessionIsKept() {
        val candidates = listOf(Candidate("a", true), Candidate("b", true))
        assertEquals("b", SessionSelector.select(candidates, "b"))
    }

    @Test
    fun pausedCurrentSessionIsKept() {
        val candidates = listOf(Candidate("a", false), Candidate("b", false))
        assertEquals("b", SessionSelector.select(candidates, "b"))
    }

    @Test
    fun mostRecentSessionWhenNothingPlays() {
        val candidates = listOf(Candidate("a", false), Candidate("b", false))
        assertEquals("a", SessionSelector.select(candidates, "gone"))
    }
}
