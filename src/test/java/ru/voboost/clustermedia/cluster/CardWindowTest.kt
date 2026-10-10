package ru.voboost.clustermedia.cluster

import org.junit.Assert.assertEquals
import org.junit.Test

class CardWindowTest {
    @Test
    fun knownThemes() {
        assertEquals(CardWindow.SIMPLE, CardWindow.forTheme(1))
        assertEquals(CardWindow.CLASSIC, CardWindow.forTheme(2))
        assertEquals(CardWindow.WHITE, CardWindow.forTheme(4))
        assertEquals(CardWindow.GOLDEN, CardWindow.forTheme(5))
    }

    @Test
    fun unknownThemeFallsBackToSimple() {
        assertEquals(CardWindow.SIMPLE, CardWindow.forTheme(-1))
        assertEquals(CardWindow.SIMPLE, CardWindow.forTheme(3))
    }
}
