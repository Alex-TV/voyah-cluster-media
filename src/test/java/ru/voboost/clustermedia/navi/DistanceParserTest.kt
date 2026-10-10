package ru.voboost.clustermedia.navi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DistanceParserTest {
    @Test
    fun meters() {
        assertEquals(310, DistanceParser.meters("310 м"))
        assertEquals(50, DistanceParser.meters("50 m"))
    }

    @Test
    fun kilometersWithCommaOrDot() {
        assertEquals(1200, DistanceParser.meters("1,2 км"))
        assertEquals(1500, DistanceParser.meters("1.5 km"))
        assertEquals(16000, DistanceParser.meters("16 км"))
    }

    @Test
    fun notADistance() {
        assertNull(DistanceParser.meters("Навигатор запущен"))
        assertNull(DistanceParser.meters("25 мин"))
        assertNull(DistanceParser.meters(null))
    }
}
