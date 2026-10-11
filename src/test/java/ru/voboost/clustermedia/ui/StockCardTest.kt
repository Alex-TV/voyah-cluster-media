package ru.voboost.clustermedia.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StockCardTest {
    @Test
    fun detectsCyrillic() {
        assertTrue(StockCard.hasCyrillic("Асфальт"))
        assertTrue(StockCard.hasCyrillic("Song (Ремикс)"))
    }

    @Test
    fun formatsTimeLikeStockCard() {
        assertEquals("00:00", StockCard.formatTime(0))
        assertEquals("03:25", StockCard.formatTime(205_999))
        assertEquals("59:59", StockCard.formatTime(3_599_000))
        assertEquals("01:02:05", StockCard.formatTime(3_725_000))
    }

    @Test
    fun latinAndChineseKeepStockFont() {
        assertFalse(StockCard.hasCyrillic("Shape of You"))
        assertFalse(StockCard.hasCyrillic("晴天"))
        assertFalse(StockCard.hasCyrillic(""))
    }
}
