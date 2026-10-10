package ru.voboost.clustermedia.ui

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
    fun latinAndChineseKeepStockFont() {
        assertFalse(StockCard.hasCyrillic("Shape of You"))
        assertFalse(StockCard.hasCyrillic("晴天"))
        assertFalse(StockCard.hasCyrillic(""))
    }
}
